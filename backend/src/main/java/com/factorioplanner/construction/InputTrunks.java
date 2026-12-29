package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Belts and pipes above factories that stand side by side. Each brings one item to all of them, so the player has
 * fewer belts to bring. A trunk runs from west to east and gives a part to every input on its way; what comes from
 * trunks above it passes underneath.
 */
final class InputTrunks {

    /** Rows of a trunk: the belt, its branches, then two for the exit of an underground belt and the entrance of the next one. */
    private static final int ROWS = 4;
    private static final int EXIT = 2;
    private static final int ENTRANCE = 3;
    /** A splitter and the branch behind it. */
    private static final int BRANCH_WIDTH = 2;
    /** Each makes the block higher, and those that join the most inputs save the most work. The other inputs stay as they are. */
    private static final int MOST_TRUNKS = 2;
    /** The last factory on a completely full belt would run short. */
    private static final double USABLE = 0.95;

    /** @param ports from west to east, at least two */
    private record Trunk(Belt belt, List<Port> ports, int start, int row) {

        int end() {
            return ports.getLast().x();
        }

        boolean covers(int column) {
            return column >= start && column <= end();
        }
    }

    private final GameDataset dataset;
    private final BuildingSite site;
    private final int pipeReach;
    private List<Trunk> trunks = List.of();
    private int top;

    InputTrunks(GameDataset dataset, BuildingSite site) {
        this.dataset = dataset;
        this.site = site;
        this.pipeReach = dataset.content().pipeline().undergroundDistance();
    }

    /** @return the ends that the player connects, or the given ones when the trunks would change nothing or have no room */
    List<Port> build(List<Port> ports) {
        List<Port> inputs = ports.stream().filter(p -> p.isInput() && p.edge() == Edge.NORTH).toList();
        Map<String, List<Port>> byItem = new LinkedHashMap<>();
        inputs.forEach(p -> byItem.computeIfAbsent(p.itemId(), i -> new ArrayList<>()).add(p));
        List<List<Port>> shared = byItem.values().stream().flatMap(p -> shares(p).stream()).filter(p -> p.size() > 1)
                .sorted(Comparator.comparingInt((List<Port> p) -> p.size()).reversed()).limit(MOST_TRUNKS).toList();
        int ground = Area.around(site.entities()).y();
        if (shared.isEmpty() || !inputs.stream().allMatch(p -> hasFreeColumn(p, ground))) {
            return ports;
        }
        int first = ground - 1 - ROWS * shared.size();
        int west = inputs.stream().mapToInt(Port::x).min().orElseThrow() - BRANCH_WIDTH;
        List<Trunk> planned = new ArrayList<>();
        for (int i = 0; i < shared.size(); i++) {
            // Lower trunks come down farther west. A free column between them keeps different fluids apart.
            planned.add(new Trunk(belt(shared.get(i)), shared.get(i), west - 2 * i, first + ROWS * i));
        }
        trunks = planned;
        top = first - 1;

        List<Port> open = new ArrayList<>(ports.stream().filter(p -> !inputs.contains(p)).toList());
        for (Trunk trunk : trunks) {
            open.add(buildTrunk(trunk));
        }
        for (Port port : inputs) {
            if (trunks.stream().noneMatch(t -> t.ports().contains(port))) {
                lead(port, top);
                open.add(new Port(port.itemId(), true, port.perSecond(), port.x(), top));
            }
        }
        return open;
    }

    private boolean hasFreeColumn(Port port, int ground) {
        return Stream.iterate(port.y() - 1, y -> y >= ground, y -> y - 1).allMatch(y -> site.isFree(new Tile(port.x(), y)));
    }

    /** Inputs of one item divided among as few trunks as can carry them. */
    private List<List<Port>> shares(List<Port> ports) {
        boolean isFluid = isFluid(ports.getFirst());
        double capacity = isFluid ? Double.MAX_VALUE : belt(ports).itemsPerSecond() * USABLE;
        List<List<Port>> shares = new ArrayList<>();
        for (Port port : ports.stream().sorted(Comparator.comparingDouble(Port::perSecond).reversed().thenComparingInt(Port::x)).toList()) {
            List<Port> share = shares.stream().filter(s -> s.stream().mapToDouble(Port::perSecond).sum() + port.perSecond() <= capacity
                    && s.stream().allMatch(p -> Math.abs(p.x() - port.x()) >= BRANCH_WIDTH)).findFirst().orElse(null);
            if (share == null) {
                share = new ArrayList<>();
                shares.add(share);
            }
            share.add(port);
        }
        shares.forEach(s -> s.sort(Comparator.comparingInt(Port::x)));
        return shares;
    }

    private Port buildTrunk(Trunk trunk) {
        Port last = trunk.ports().getLast();
        double perSecond = trunk.ports().stream().mapToDouble(Port::perSecond).sum();
        if (trunk.belt() == null) {
            for (int y = top; y < trunk.row(); y++) {
                site.pipe(new Tile(trunk.start(), y));
            }
            for (int x = trunk.start(); x <= trunk.end(); x++) {
                site.pipe(new Tile(x, trunk.row()));
            }
            trunk.ports().forEach(p -> site.pipe(new Tile(p.x(), trunk.row() + 1)));
        } else {
            for (int y = top; y < trunk.row(); y++) {
                site.beltTile(trunk.belt(), new Tile(trunk.start(), y), Direction.SOUTH);
            }
            for (int x = trunk.start(); x < trunk.end(); x++) {
                int column = x;
                Tile tile = new Tile(x, trunk.row());
                if (trunk.ports().stream().anyMatch(p -> p != last && p.x() == column + 1)) {
                    site.splitter(trunk.belt(), tile, tile.next(Direction.SOUTH), Direction.EAST, null);
                } else {
                    site.beltTile(trunk.belt(), tile, Direction.EAST);
                }
            }
            site.beltTile(trunk.belt(), new Tile(trunk.end(), trunk.row()), Direction.SOUTH);
            trunk.ports().forEach(p -> site.beltTile(trunk.belt(), new Tile(p.x(), trunk.row() + 1), Direction.SOUTH));
        }
        trunk.ports().forEach(p -> lead(p, trunk.row() + EXIT));
        return new Port(last.itemId(), true, perSecond, trunk.start(), top);
    }

    /** Down to the factory, underneath every trunk in between. */
    private void lead(Port port, int from) {
        List<Integer> crossed = trunks.stream().filter(t -> t.row() > from && t.covers(port.x())).map(Trunk::row).toList();
        if (isFluid(port)) {
            leadPipe(port, from, crossed);
            return;
        }
        Belt belt = belt(List.of(port));
        int y = from;
        for (int row : crossed) {
            // The row above a trunk is the entrance row of the one before.
            for (; y < row - 1; y++) {
                site.beltTile(belt, new Tile(port.x(), y), Direction.SOUTH);
            }
            site.undergroundBelt(belt, new Tile(port.x(), row - 1), new Tile(port.x(), row + EXIT));
            y = row + ENTRANCE;
        }
        for (; y < port.y(); y++) {
            site.beltTile(belt, new Tile(port.x(), y), Direction.SOUTH);
        }
    }

    /** Always underground, so that it touches no other pipe. Its ends are in rows that no trunk uses. */
    private void leadPipe(Port port, int from, List<Integer> crossed) {
        int y = from;
        while (y < port.y()) {
            int last = port.y() - 1;
            int end = Math.min(last, y + pipeReach);
            while (end < last && !isBetweenTrunks(end)) {
                end--;
            }
            if (end == last - 1 && end - 1 > y) {
                // A pair needs two tiles, so one tile alone must not be left.
                end -= 1;
                while (!isBetweenTrunks(end)) {
                    end--;
                }
            }
            if (end <= y) {
                site.pipe(new Tile(port.x(), y));
                y++;
                continue;
            }
            site.undergroundPipe(new Tile(port.x(), y), new Tile(port.x(), end));
            y = end + 1;
        }
    }

    /** Whether a pipe can end here and the next one begin in the row below. */
    private boolean isBetweenTrunks(int row) {
        return trunks.stream().noneMatch(t -> row >= t.row() - 1 && row < t.row() + EXIT);
    }

    private boolean isFluid(Port port) {
        return dataset.item(port.itemId()).isFluid();
    }

    /** The fastest one at these inputs; {@code null} for pipes. */
    private Belt belt(List<Port> ports) {
        if (isFluid(ports.getFirst())) {
            return null;
        }
        return ports.stream().map(p -> SideExits.beltAt(dataset, site, p)).max(Comparator.comparingDouble(Belt::itemsPerSecond)).orElseThrow();
    }
}
