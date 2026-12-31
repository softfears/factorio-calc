package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.LaboratoryBlock;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.PlacedEntity.BeaconWork;
import com.factorioplanner.construction.PlacedEntity.LaboratoryWork;
import com.factorioplanner.construction.PlacedEntity.MachineWork;
import com.factorioplanner.construction.PlacedEntity.SplitterPriority;
import com.factorioplanner.construction.PlacedEntity.UndergroundEnd;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.Inserter;
import com.factorioplanner.logistics.Roboport;
import com.factorioplanner.production.Compactness;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.RobotNetwork;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Presses the free space out of a finished factory without changing what is connected to what.
 *
 * <p>It looks for seams: lines that run through the whole factory over free ground and across straight belts. Everything
 * behind a seam moves up by one tile, and the belts that it crosses become one tile shorter. A seam may only change its row
 * where nothing holds the two sides together: no building, no inserter with its machine, no belt that leads across. Nor may
 * tiles come to lie side by side that would then pass something on to each other.
 */
final class FactoryPress {

    private static final int IMPOSSIBLE = Integer.MAX_VALUE / 2;
    /** Seams that are taken out together stay this far apart, so that they do not affect each other. */
    private static final int DISTANCE = 3;

    /** What stands on a tile, as far as its neighbours are concerned. */
    private static final int FREE = 0;
    private static final int SOLID = 1;
    /** A belt that others can feed. */
    private static final int BELT = 2;
    /** Something with a connection for pipes on any side. */
    private static final int PIPE = 3;
    /** A machine that a pipe beside it might join. */
    private static final int MACHINE = 4;

    /** Directions across the seams and along them, whichever way the factory is pressed. */
    private static final int NONE = 0;
    private static final int DOWN = 1;
    private static final int UP = 2;
    private static final int RIGHT = 3;
    private static final int LEFT = 4;

    private final Map<String, Integer> reach;
    private final Set<String> belts;
    private List<PlacedEntity> entities;
    private List<Port> ports;
    private final Area[] kept;

    /** Whether columns are taken out. Everything below is then seen in a mirror on the diagonal. */
    private boolean isAcross;
    private int width;
    private int height;
    private int left;
    private int top;
    private int[][] kind;
    /** Where a belt puts its items, seen from this tile. */
    private int[][] output;
    /** Whether the tile holds a straight piece of belt or pipe and nothing else. */
    private boolean[][] isPlain;
    /** Tiles that have to keep their distance to those above and below. */
    private boolean[][] isFixed;
    /** Whether a tile and the one to its right have to stay in one row. */
    private boolean[][] isTied;
    private boolean[][] isUsed;
    /** Rows of the seams found so far, by column. */
    private final List<int[]> seams = new ArrayList<>();

    /** @param kept squares that have to stay free */
    private FactoryPress(GameDataset dataset, List<PlacedEntity> entities, List<Port> ports, List<Area> kept) {
        this.entities = entities;
        this.ports = ports;
        this.kept = kept.toArray(Area[]::new);
        this.reach = dataset.content().inserters().stream().collect(Collectors.toMap(Inserter::id, Inserter::reach));
        this.belts = dataset.content().belts().stream().map(Belt::id).collect(Collectors.toSet());
    }

    /** The same factory without any space to spare. It may lack some electric poles. */
    static CompactBuilder.Result press(GameDataset dataset, CompactBuilder.Result factory) {
        return new FactoryPress(dataset, List.copyOf(factory.site().entities()), factory.ports(), List.of()).press(factory, true);
    }

    /**
     * Presses a factory as far as the player wants. Places for roboports stay free, and laboratories move as one block.
     *
     * @return the factory as it was if it cannot get power otherwise
     */
    static LaboratoryField.Attached press(GameDataset dataset, LaboratoryField.Attached whole, Pole pole, ProductionPlan plan) {
        Compactness compactness = plan.logistics().compactness();
        if (compactness.compareTo(Compactness.TIGHT) < 0) {
            return whole;
        }
        CompactBuilder.Result factory = whole.factory();
        LaboratoryBlock block = whole.block();
        List<Area> kept = new ArrayList<>();
        if (block != null) {
            kept.add(block.laboratories());
        }
        if (plan.robots() != RobotNetwork.NONE) {
            Roboport roboport = dataset.content().roboport();
            new RoboportPlacer(roboport, plan.robots(), factory.site(), Area.around(factory.site().entities()), 0, List.of()).place()
                    .forEach(t -> kept.add(new Area(t.x(), t.y(), roboport.size(), roboport.size())));
        }
        FactoryPress press = new FactoryPress(dataset, List.copyOf(factory.site().entities()), factory.ports(), kept);
        CompactBuilder.Result pressed = press.press(factory, compactness == Compactness.TIGHTEST);
        List<PlacedEntity> consumers = pressed.site().entities().stream().filter(e -> needsPower(dataset, e)).toList();
        PowerGrid power = new PowerGrid(pressed.site(), pole);
        pressed.site().reserve(pressed.ports().stream().flatMap(p -> Stream.of(p.ahead(1), p.ahead(2), p.ahead(3))).toList());
        boolean powered = power.supply(consumers) && power.connect();
        pressed.site().releaseReserved();
        if (!powered) {
            return whole;
        }
        return new LaboratoryField.Attached(pressed, block == null ? null : new LaboratoryBlock(press.kept[0], block.factory()));
    }

    private static boolean needsPower(GameDataset dataset, PlacedEntity entity) {
        return entity.details() instanceof LaboratoryWork || entity.details() instanceof BeaconWork || entity.name().equals(BuildingSite.PUMP)
                || dataset.findMachine(entity.name()).map(m -> m.energy().fuelCategories().isEmpty())
                .orElseGet(() -> dataset.content().inserters().stream().anyMatch(i -> i.id().equals(entity.name()) && i.activeWatts() > 0));
    }

    /** @param isNarrower whether it may also become narrower, not only shorter */
    private CompactBuilder.Result press(CompactBuilder.Result factory, boolean isNarrower) {
        do {
            pressAll(false);
            // Narrower parts may leave room for others to move up.
        } while (isNarrower && pressAll(true));
        BuildingSite site = new BuildingSite();
        entities.forEach(site::add);
        return new CompactBuilder.Result(site, ports, factory.stations(), factory.scarce());
    }

    /** @return whether anything has moved */
    private boolean pressAll(boolean across) {
        isAcross = across;
        boolean isSmaller = false;
        while (true) {
            read();
            seams.clear();
            for (int[] seam = find(); seam != null; seam = find()) {
                seams.add(seam);
                use(seam);
            }
            if (seams.isEmpty()) {
                return isSmaller;
            }
            move();
            isSmaller = true;
        }
    }

    // --- reading the factory ---------------------------------------------------------------------

    private int column(int x, int y) {
        return isAcross ? y - top : x - left;
    }

    private int row(int x, int y) {
        return isAcross ? x - left : y - top;
    }

    private int seen(Direction direction) {
        return switch (direction) {
            case SOUTH -> isAcross ? RIGHT : DOWN;
            case NORTH -> isAcross ? LEFT : UP;
            case EAST -> isAcross ? DOWN : RIGHT;
            case WEST -> isAcross ? UP : LEFT;
        };
    }

    private void read() {
        Area area = Stream.of(kept).reduce(Area.around(entities), Area::with);
        left = area.x();
        top = area.y();
        width = isAcross ? area.height() : area.width();
        height = isAcross ? area.width() : area.height();
        kind = new int[width][height];
        output = new int[width][height];
        isPlain = new boolean[width][height];
        isFixed = new boolean[width][height];
        isTied = new boolean[width][height];
        isUsed = new boolean[width][height];
        entities.forEach(this::read);
        for (Area square : kept) {
            for (int x = square.x(); x < square.right(); x++) {
                for (int y = square.y(); y < square.bottom(); y++) {
                    if (kind[column(x, y)][row(x, y)] == FREE) {
                        kind[column(x, y)][row(x, y)] = SOLID;
                    }
                }
            }
            tie(square.x(), square.y(), square.width(), square.height());
        }
        // The player continues these belts, so nothing may move in front of them.
        for (Port port : ports) {
            Direction direction = Direction.values()[port.edge().ordinal()];
            boolean isBelt = kind[column(port.x(), port.y())][row(port.x(), port.y())] == BELT;
            int clear = 0;
            for (Tile tile = new Tile(port.x(), port.y()).next(direction); area.contains(tile); tile = tile.next(direction)) {
                int u = column(tile.x(), tile.y());
                int v = row(tile.x(), tile.y());
                // Local outlets may face a laboratory belt further away. Never
                // overwrite the real building with the imagined continuation.
                if (kind[u][v] != FREE) {
                    break;
                }
                kind[u][v] = isBelt ? BELT : PIPE;
                output[u][v] = isBelt ? seen(port.isInput() ? direction.opposite() : direction) : NONE;
                isPlain[u][v] = true;
                clear++;
            }
            if (!isBelt && !port.isInput() && clear > 0) {
                // Keep the tap and enough space for its sign and a connection
                // together while the seams around the laboratories are removed.
                Tile end = port.ahead(Math.min(3, clear));
                tie(Math.min(port.x(), end.x()), Math.min(port.y(), end.y()),
                        Math.abs(port.x() - end.x()) + 1, Math.abs(port.y() - end.y()) + 1);
            }
        }
        joinUnderground();
        for (int u = 0; u + 1 < width; u++) {
            for (int v = 0; v < height; v++) {
                isTied[u][v] |= touch(u, v, u + 1, v, RIGHT, LEFT);
            }
        }
    }

    private void read(PlacedEntity e) {
        int direction = seen(e.direction());
        boolean isBelt = belts.contains(e.name());
        boolean isPipe = e.name().equals(BuildingSite.PIPE) || e.name().equals(BuildingSite.UNDERGROUND_PIPE) || e.name().equals(BuildingSite.PUMP);
        boolean isUnderground = e.details() instanceof UndergroundEnd;
        int what = isBelt || isUnderground || e.details() instanceof SplitterPriority ? BELT : isPipe ? PIPE : e.details() instanceof MachineWork ? MACHINE : SOLID;
        for (int x = e.left(); x < e.left() + e.width(); x++) {
            for (int y = e.top(); y < e.top() + e.height(); y++) {
                int u = column(x, y);
                int v = row(x, y);
                kind[u][v] = what;
                isPlain[u][v] = isBelt || e.name().equals(BuildingSite.PIPE);
                output[u][v] = what == BELT && !(e.details() instanceof UndergroundEnd end && end.isEntrance()) ? direction : NONE;
            }
        }
        tie(e.left(), e.top(), e.width(), e.height());
        Integer arm = reach.get(e.name());
        if (arm != null) {
            hold(column(e.left(), e.top()), row(e.left(), e.top()), direction, arm);
        }
    }

    private void tie(int x, int y, int wide, int high) {
        int u = column(x, y);
        int v = row(x, y);
        for (int i = u; i < u + (isAcross ? high : wide); i++) {
            for (int j = v; j < v + (isAcross ? wide : high); j++) {
                isFixed[i][j] = true;
                isTied[i][j] |= i + 1 < u + (isAcross ? high : wide);
            }
        }
        if (wide == 1 && high == 1 && isPlain[u][v]) {
            isFixed[u][v] = false;
        }
    }

    /** An inserter stays between the tiles that it takes from and puts to. */
    private void hold(int u, int v, int direction, int arm) {
        for (int i = -arm; i <= arm; i++) {
            if (direction == DOWN || direction == UP) {
                isFixed[u][v + i] = true;
            } else {
                isFixed[u + i][v] = true;
                isTied[u + i][v] |= i < arm;
            }
        }
    }

    /** Both ends of an underground belt or pipe stay in one row, if they lie in one. */
    private void joinUnderground() {
        Map<Tile, PlacedEntity> ends = new HashMap<>();
        for (PlacedEntity e : entities) {
            if (e.details() instanceof UndergroundEnd || e.name().equals(BuildingSite.UNDERGROUND_PIPE)) {
                ends.put(new Tile(e.left(), e.top()), e);
            }
        }
        for (PlacedEntity e : ends.values()) {
            boolean isPipe = e.name().equals(BuildingSite.UNDERGROUND_PIPE);
            if (!isPipe && !((UndergroundEnd) e.details()).isEntrance()) {
                continue;
            }
            // The direction of a pipe is that of its open end.
            Direction below = isPipe ? e.direction().opposite() : e.direction();
            if (seen(below) != RIGHT) {
                if (!isPipe && seen(below) == LEFT) {
                    tieUntilExit(e, below, ends, false);
                }
                continue;
            }
            tieUntilExit(e, below, ends, isPipe);
        }
    }

    private void tieUntilExit(PlacedEntity from, Direction below, Map<Tile, PlacedEntity> ends, boolean isPipe) {
        List<Tile> way = new ArrayList<>();
        for (Tile tile = new Tile(from.left(), from.top()); ; tile = tile.next(below)) {
            int u = column(tile.x(), tile.y());
            if (u < 0 || u >= width) {
                return;
            }
            way.add(tile);
            PlacedEntity end = ends.get(tile);
            if (end != null && end != from && end.name().equals(from.name()) && end.direction() == (isPipe ? below : from.direction())) {
                break;
            }
        }
        int first = way.stream().mapToInt(t -> column(t.x(), t.y())).min().orElseThrow();
        for (int u = first; u + 1 < first + way.size(); u++) {
            isTied[u][row(from.left(), from.top())] = true;
        }
    }

    /**
     * Whether something passes between two tiles if they are neighbours.
     *
     * @param towards direction from the first to the second
     * @param back    direction from the second to the first
     */
    private boolean touch(int u, int v, int otherU, int otherV, int towards, int back) {
        int first = kind[u][v];
        int second = kind[otherU][otherV];
        if (first == BELT && second == BELT) {
            return output[u][v] == towards || output[otherU][otherV] == back;
        }
        return first == PIPE && (second == PIPE || second == MACHINE) || first == MACHINE && second == PIPE;
    }

    // --- seams -----------------------------------------------------------------------------------

    /** Whether the column closes when this tile is taken out. */
    private boolean canTakeOut(int u, int v) {
        if (isFixed[u][v] || isUsed[u][v]) {
            return false;
        }
        boolean isInside = v > 0 && v + 1 < height;
        if (kind[u][v] == FREE) {
            return !isInside || !touch(u, v - 1, u, v + 1, DOWN, UP);
        }
        if (!isInside || !isPlain[u][v] || isTied[u][v] || u > 0 && isTied[u - 1][v]) {
            return false;
        }
        if (kind[u][v] == PIPE) {
            return isPlain[u][v - 1] && isPlain[u][v + 1] && kind[u][v - 1] == PIPE && kind[u][v + 1] == PIPE;
        }
        int before = output[u][v] == DOWN ? v - 1 : v + 1;
        int after = output[u][v] == DOWN ? v + 1 : v - 1;
        return (output[u][v] == DOWN || output[u][v] == UP) && kind[u][before] == BELT && output[u][before] == output[u][v] && kind[u][after] == BELT
                && output[u][after] != (output[u][v] == DOWN ? UP : DOWN);
    }

    /** Whether a seam that takes a tile out on the left can take out the next one below on the right. */
    private boolean canGoDown(int u, int v) {
        return !isTied[u][v] && !isTied[u][v + 1] && !touch(u, v + 1, u + 1, v, RIGHT, LEFT);
    }

    /** The same for the next one above. */
    private boolean canGoUp(int u, int v) {
        return !isTied[u][v] && !isTied[u][v - 1] && !touch(u, v - 1, u + 1, v, RIGHT, LEFT);
    }

    /** @return row by column of the straightest seam, or {@code null} */
    private int[] find() {
        int[][] from = new int[width][height];
        int[] cost = new int[height];
        for (int v = 0; v < height; v++) {
            cost[v] = canTakeOut(0, v) ? 0 : IMPOSSIBLE;
        }
        for (int u = 1; u < width; u++) {
            int[] next = cost.clone();
            int[] origin = from[u];
            Arrays.setAll(origin, v -> v);
            for (int v = 1; v < height; v++) {
                if (next[v - 1] + 1 < next[v] && !isUsed[u][v] && !isUsed[u - 1][v] && canGoDown(u - 1, v - 1)) {
                    next[v] = next[v - 1] + 1;
                    origin[v] = origin[v - 1];
                }
            }
            int[] upwards = cost.clone();
            int[] upOrigin = new int[height];
            Arrays.setAll(upOrigin, v -> v);
            for (int v = height - 2; v >= 0; v--) {
                if (upwards[v + 1] + 1 < upwards[v] && !isUsed[u][v] && !isUsed[u - 1][v] && canGoUp(u - 1, v + 1)) {
                    upwards[v] = upwards[v + 1] + 1;
                    upOrigin[v] = upOrigin[v + 1];
                }
            }
            for (int v = 0; v < height; v++) {
                if (upwards[v] < next[v]) {
                    next[v] = upwards[v];
                    origin[v] = upOrigin[v];
                }
                if (next[v] < IMPOSSIBLE && !canTakeOut(u, v)) {
                    next[v] = IMPOSSIBLE;
                }
            }
            cost = next;
        }
        int end = 0;
        for (int v = 1; v < height; v++) {
            end = cost[v] < cost[end] ? v : end;
        }
        if (cost[end] >= IMPOSSIBLE) {
            return null;
        }
        int[] seam = new int[width];
        for (int u = width - 1; u >= 0; u--) {
            seam[u] = end;
            end = u > 0 ? from[u][end] : end;
        }
        return seam;
    }

    /** Keeps other seams of the same round away from this one. */
    private void use(int[] seam) {
        for (int u = 0; u < width; u++) {
            int first = Math.min(seam[u], Math.min(seam[Math.max(0, u - 1)], seam[Math.min(width - 1, u + 1)]));
            int last = Math.max(seam[u], Math.max(seam[Math.max(0, u - 1)], seam[Math.min(width - 1, u + 1)]));
            for (int v = Math.max(0, first - DISTANCE); v <= Math.min(height - 1, last + DISTANCE); v++) {
                isUsed[u][v] = true;
            }
        }
    }

    // --- moving ----------------------------------------------------------------------------------

    /** Tiles that are taken out before the given one. */
    private int shift(int x, int y) {
        int u = column(x, y);
        int v = row(x, y);
        return (int) seams.stream().filter(s -> s[u] < v).count();
    }

    private void move() {
        Set<Tile> removed = new HashSet<>();
        for (int[] seam : seams) {
            for (int u = 0; u < width; u++) {
                removed.add(isAcross ? new Tile(left + seam[u], top + u) : new Tile(left + u, top + seam[u]));
            }
        }
        entities = entities.stream().filter(e -> !removed.contains(new Tile(e.left(), e.top()))).map(e -> {
            int shift = shift(e.left(), e.top());
            return isAcross ? e.moved(-shift, 0) : e.moved(0, -shift);
        }).toList();
        ports = ports.stream().map(p -> {
            int shift = shift(p.x(), p.y());
            return new Port(p.itemId(), p.isInput(), p.perSecond(), isAcross ? p.x() - shift : p.x(), isAcross ? p.y() : p.y() - shift, p.edge());
        }).toList();
        for (int i = 0; i < kept.length; i++) {
            int shift = shift(kept[i].x(), kept[i].y());
            kept[i] = kept[i].moved(isAcross ? -shift : 0, isAcross ? 0 : -shift);
        }
    }
}
