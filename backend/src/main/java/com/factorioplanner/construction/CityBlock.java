package com.factorioplanner.construction;

import com.factorioplanner.construction.CityStop.Kind;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * What stands in one block of a city, before anybody knows where the block is. Trains bring items to the stations in the
 * north and take others away from those in the south. The machines stand between them.
 */
final class CityBlock {

    enum Use {
        /** Belts and pipes from outside come here, and trains take their items away. */
        ARRIVAL,
        FACTORY,
        LABORATORIES,
        /** Trains bring finished products, which leave the city. */
        DEPARTURE
    }

    /**
     * What one station handles.
     *
     * @param belt {@code null} for a fluid
     * @param end  where its line meets the machines, in their coordinates; {@code null} without machines
     */
    record Haul(Kind kind, String item, double perSecond, Belt belt, Tile end) {
    }

    /** Tiles from the middle of a street that belong to it. */
    static final int STREET = 6;
    /** Rows in which two packs meet on their common belt. */
    private static final int MEETING = 3;
    /** Rows that a line needs to pass the pipes below the last tanks. */
    private static final int BELOW_TANKS = 2;

    final Use use;
    /** From west to east. */
    final List<Haul> brought;
    /** From east to west. */
    final List<Haul> taken;
    /** {@code null} without machines. */
    final CompactBuilder.Result factory;
    private final Laboratories laboratories;
    private final LaboratoryLayout layout;
    /** Where the upper left corner of the coordinates of the machines goes. */
    private Tile shift = new Tile(0, 0);

    private CityBlock(Use use, List<Haul> brought, List<Haul> taken, CompactBuilder.Result factory, Laboratories laboratories, LaboratoryLayout layout) {
        this.use = use;
        this.brought = brought;
        this.taken = taken;
        this.factory = factory;
        this.laboratories = laboratories;
        this.layout = layout;
    }

    static CityBlock arrival(List<Haul> hauls) {
        return new CityBlock(Use.ARRIVAL, List.of(), hauls, null, null, null);
    }

    static CityBlock departure(List<Haul> hauls) {
        return new CityBlock(Use.DEPARTURE, hauls, List.of(), null, null, null);
    }

    /** @param pace how many times faster than planned the factory was built for */
    static CityBlock factory(CompactBuilder.Result factory, double pace) {
        return new CityBlock(Use.FACTORY, hauls(factory, true, pace, Comparator.comparingInt(Port::x)), hauls(factory, false, pace, Comparator.comparingInt(Port::x).reversed()),
                factory, null, null);
    }

    private static List<Haul> hauls(CompactBuilder.Result factory, boolean isInput, double pace, Comparator<Port> order) {
        return factory.ports().stream().filter(p -> p.isInput() == isInput).sorted(order)
                .map(p -> new Haul(isInput ? Kind.UNLOAD : Kind.LOAD, p.itemId(), p.perSecond() / pace, factory.site().at(new Tile(p.x(), p.y())).map(PlacedEntity::name)
                        .filter(n -> n.startsWith(BuildingSite.PIPE)).isPresent() ? null : beltOf(factory, p.itemId()), new Tile(p.x(), p.y()))).toList();
    }

    private static Belt beltOf(CompactBuilder.Result factory, String item) {
        return factory.stations().stream().map(s -> s.task().belts().get(item)).filter(b -> b != null).max(Comparator.comparingDouble(Belt::itemsPerSecond)).orElseThrow();
    }

    static CityBlock laboratories(Laboratories laboratories, LaboratoryLayout layout) {
        List<Haul> packs = laboratories.lines().stream().flatMap(l -> Stream.of(l.west(), l.east()).filter(p -> p != null)
                .map(p -> new Haul(Kind.UNLOAD, p, laboratories.use(p), l.belt(), null))).toList();
        return new CityBlock(Use.LABORATORIES, packs, List.of(), null, laboratories, layout);
    }

    Stream<Haul> hauls() {
        return Stream.concat(brought.stream(), taken.stream());
    }

    List<BuildWarnings.Station> stations() {
        return factory != null ? factory.stations() : layout != null ? layout.stations() : List.of();
    }

    // --- building --------------------------------------------------------------------------------

    /** Where the streets around the block go and what its buildings are made of. */
    record Ground(BuildingSite site, RailNet rails, int left, int top, int size, Pole pole, int pipeReach, CityFlow flow) {

        CityFrame frame(boolean isTurned) {
            return new CityFrame(site, left, top, size, isTurned);
        }
    }

    /** Lines of the stations in the north and in the south. */
    private record Yards(List<CityLine> north, List<CityLine> south) {
    }

    private Yards yards(Ground ground) {
        // Where items come from outside, the trains turn their back on the edge of the city and drive straight to the blocks.
        return new Yards(yard(ground, atNorth(), false).build(), yard(ground, atSouth(), true).build());
    }

    /** Stations in the north, which the trains reach from the south and leave to the south. */
    List<Haul> atNorth() {
        return use == Use.ARRIVAL ? taken : use == Use.DEPARTURE ? List.of() : brought;
    }

    /** Stations in the south, which the trains reach from the north and leave to the north. */
    List<Haul> atSouth() {
        return use == Use.ARRIVAL ? List.of() : use == Use.DEPARTURE ? brought : taken;
    }

    private CityYard yard(Ground ground, List<Haul> hauls, boolean isTurned) {
        List<CityStop> stops = hauls.stream().map(h -> h.kind() == Kind.FUEL ? ground.flow().fuelStop(h.perSecond())
                : ground.flow().stop(h.kind(), h.item(), h.perSecond(), h.belt())).toList();
        return new CityYard(ground.frame(isTurned), ground.rails(), stops, column(hauls, 0, ground.size()), isAtEdge(), ground.pole(), ground.pipeReach());
    }

    private boolean isAtEdge() {
        return use == Use.ARRIVAL || use == Use.DEPARTURE;
    }

    /** Looks for a place for the machines between the stations. @return whether there is one */
    boolean fits(Ground ground) {
        if (Math.max(brought.size(), taken.size()) > CityYard.mostStations(ground.size())
                || !brought.isEmpty() && !taken.isEmpty() && CityYard.track(brought.size()) + CityYard.track(taken.size()) > ground.size()) {
            return false;
        }
        yards(ground);
        return use == Use.FACTORY ? placeFactory(ground) : use != Use.LABORATORIES || placeLaboratories(ground);
    }

    private boolean placeFactory(Ground ground) {
        Area area = Area.around(factory.site().entities());
        int size = ground.size();
        List<PlacedEntity> entities = factory.site().entities();
        int least = STREET - area.x();
        int most = size - STREET - area.right();
        // Straight lines from the stations to the machines are the shortest.
        double wished = Stream.concat(IntStream.range(0, brought.size()).mapToObj(i -> column(brought, i, size) - brought.get(i).end().x()),
                IntStream.range(0, taken.size()).mapToObj(i -> size - 1 - column(taken, i, size) - taken.get(i).end().x())).mapToInt(i -> i).average().orElse(0);
        for (int x : IntStream.rangeClosed(least, most).boxed().sorted(Comparator.comparingDouble(x -> Math.abs(x - wished))).toList()) {
            shift = new Tile(x, 0);
            int first = brought.isEmpty() ? STREET : below(brought) + rows(channel(brought, false, size));
            int last = size - (taken.isEmpty() ? STREET : below(taken) + rows(channel(taken, true, size)));
            int slack = last - first - area.height();
            if (slack < 0) {
                continue;
            }
            for (int above : new int[]{slack / 2, 0, slack}) {
                shift = new Tile(x, first + above - area.y());
                if (areFree(ground, brought, false) && areFree(ground, taken, true) && entities.stream().flatMap(e -> e.moved(shift.x(), shift.y()).tiles().stream())
                        .allMatch(t -> ground.site().isFree(new Tile(ground.left() + t.x(), ground.top() + t.y())))) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean placeLaboratories(Ground ground) {
        int left = column(brought, brought.size(), ground.size()) + 1;
        int top = below(brought) + MEETING;
        int right = left + layout.width();
        int bottom = top + layout.height();
        shift = new Tile(left, Math.max(top, (top + ground.size() - STREET - layout.height()) / 2));
        // Below the bends of the last track the block is free up to the street.
        return bottom <= ground.size() - STREET && right <= ground.size() - (shift.y() < below(brought) + RailShape.TURN ? RailNet.CROSSING + 2 : STREET);
    }

    /** Buildings that need electricity and have none yet. */
    void build(Ground ground) {
        Yards yards = yards(ground);
        switch (use) {
            case FACTORY -> {
                factory.site().entities().forEach(e -> ground.site().add(e.moved(ground.left() + shift.x(), ground.top() + shift.y())));
                connect(yards.north(), brought, false, ground.size());
                connect(yards.south(), taken, true, ground.size());
            }
            case ARRIVAL -> passStreet(yards.north(), ground.size());
            case DEPARTURE -> passStreet(yards.south(), ground.size());
            case LABORATORIES -> buildLaboratories(ground, yards.north());
        }
    }

    // --- from the stations to the machines -------------------------------------------------------

    /** Column of a line at the stations. Those to laboratories are in the west, because the laboratories take the rest of the block. */
    private int column(List<Haul> hauls, int number, int size) {
        return (use == Use.LABORATORIES ? CityYard.FIRST_COLUMN : CityYard.firstColumn(hauls.size(), size)) + CityYard.COLUMN_PITCH * number;
    }

    /** First row of the lines, counted from the street at the stations. */
    private static int below(List<Haul> hauls) {
        return CityYard.height(hauls.size()) + (hauls.getLast().belt() == null ? BELOW_TANKS : 0);
    }

    private Tile end(Haul haul, boolean isTurned, int size) {
        Tile tile = new Tile(haul.end().x() + shift.x(), haul.end().y() + shift.y());
        return isTurned ? new Tile(size - 1 - tile.x(), size - 1 - tile.y()) : tile;
    }

    /**
     * Rows in which the lines run sideways, counted from the first one. The stations stand in the order of the machines' ends,
     * so the lines never have to cross: of those that go to the east, the easternmost one turns first.
     */
    private int[] channel(List<Haul> hauls, boolean isTurned, int size) {
        int[] rows = new int[hauls.size()];
        int[] ends = hauls.stream().mapToInt(h -> end(h, isTurned, size).x()).toArray();
        for (int i = hauls.size() - 1; i >= 0; i--) {
            for (int other = i + 1; other < hauls.size() && ends[i] > column(hauls, i, size); other++) {
                if (column(hauls, other, size) <= ends[i] + 1) {
                    rows[i] = Math.max(rows[i], rows[other] + spacing(hauls.get(i), hauls.get(other)));
                }
            }
        }
        for (int i = 0; i < hauls.size(); i++) {
            for (int other = 0; other < i && ends[i] < column(hauls, i, size); other++) {
                if (column(hauls, other, size) >= ends[i] - 1) {
                    rows[i] = Math.max(rows[i], rows[other] + spacing(hauls.get(i), hauls.get(other)));
                }
            }
        }
        return rows;
    }

    private static int spacing(Haul first, Haul second) {
        return first.belt() == null || second.belt() == null ? 2 : 1;
    }

    /** With one more, in which nothing turns any more. */
    private static int rows(int[] channel) {
        return IntStream.of(channel).max().orElse(-1) + 2;
    }

    private void connect(List<CityLine> lines, List<Haul> hauls, boolean isTurned, int size) {
        List<List<Tile>> ways = ways(hauls, isTurned, size);
        for (int i = 0; i < lines.size(); i++) {
            lines.get(i).lay(ways.get(i));
        }
    }

    /** The corners of all lines from the stations to the machines. */
    private List<List<Tile>> ways(List<Haul> hauls, boolean isTurned, int size) {
        int[] rows = channel(hauls, isTurned, size);
        List<List<Tile>> ways = new ArrayList<>();
        for (int i = 0; i < hauls.size(); i++) {
            Tile end = end(hauls.get(i), isTurned, size);
            int column = column(hauls, i, size);
            List<Tile> corners = new ArrayList<>(List.of(new Tile(column, CityYard.height(hauls.size()))));
            if (end.x() != column) {
                int row = below(hauls) + rows[i];
                corners.add(new Tile(column, row));
                corners.add(new Tile(end.x(), row));
            }
            corners.add(new Tile(end.x(), end.y() - 1));
            ways.add(corners);
        }
        return ways;
    }

    /** Whether nothing stands in the way of the lines, such as the bends of the last track. */
    private boolean areFree(Ground ground, List<Haul> hauls, boolean isTurned) {
        CityFrame frame = ground.frame(isTurned);
        return ways(hauls, isTurned, ground.size()).stream().allMatch(way -> IntStream.range(1, way.size())
                .allMatch(i -> new Area(Math.min(way.get(i - 1).x(), way.get(i).x()), Math.min(way.get(i - 1).y(), way.get(i).y()),
                        Math.abs(way.get(i).x() - way.get(i - 1).x()) + 1, Math.abs(way.get(i).y() - way.get(i - 1).y()) + 1).tiles().allMatch(frame::isFree)));
    }

    // --- in and out of the city ------------------------------------------------------------------

    /** Where the line of a station meets the world outside. */
    static Tile outside(int number, int stations, int size) {
        return new Tile(CityYard.outwardColumn(number, stations, size), -STREET);
    }

    /** Below both tracks of the street in the north. Between them the line comes up, since slow belts do not reach farther. */
    private static void passStreet(List<CityLine> lines, int size) {
        for (int i = 0; i < lines.size(); i++) {
            CityLine line = lines.get(i);
            Tile end = outside(i, lines.size(), size);
            int column = end.x();
            Tile last = new Tile(column, CityYard.track(0) - 2);
            Tile entrance = new Tile(column, STREET - 2);
            if (line.isPipe()) {
                line.pipeBetween(last, entrance, Direction.NORTH);
            } else {
                for (int row = last.y() - 1; row > entrance.y(); row--) {
                    straight(line, new Tile(column, row));
                }
            }
            line.dive(entrance, new Tile(column, 1));
            straight(line, new Tile(column, 0));
            straight(line, new Tile(column, -1));
            line.dive(new Tile(column, -2), new Tile(column, 1 - STREET));
            straight(line, end);
        }
    }

    private static void straight(CityLine line, Tile tile) {
        if (line.isPipe()) {
            line.pipe(tile);
        } else {
            line.belt(tile, Direction.NORTH);
        }
    }

    // --- laboratories ----------------------------------------------------------------------------

    /** Two packs meet head-on, so that each of them fills one lane of a common belt. */
    private void buildLaboratories(Ground ground, List<CityLine> lines) {
        BuildingSite site = ground.site();
        int row = CityYard.height(brought.size());
        List<PackLine> order = new ArrayList<>();
        int number = 0;
        for (PackLine pair : laboratories.lines()) {
            CityLine west = lines.get(number);
            int column = column(brought, number, ground.size());
            int below = shift.y() + LaboratoryField.HEADER * (laboratories.lines().size() - 1 - order.size());
            Tile start = new Tile(ground.left() + shift.x(), ground.top() + below);
            int common = pair.east() == null ? column : column + 1;
            if (pair.east() == null) {
                west.lay(List.of(new Tile(column, row), new Tile(column, row + 1)));
            } else {
                west.belt(new Tile(column, row), Direction.EAST);
                CityLine east = lines.get(number + 1);
                east.belt(new Tile(column + 3, row), Direction.WEST);
                east.belt(new Tile(column + 2, row), Direction.WEST);
                west.belt(new Tile(common, row), Direction.SOUTH);
                west.belt(new Tile(common, row + 1), Direction.SOUTH);
            }
            site.belt(pair.belt(), new Tile(ground.left() + common, ground.top() + row + 2), new Tile(ground.left() + common, start.y()), new Tile(start.x() - 1, start.y()));
            order.addFirst(pair);
            number += pair.east() == null ? 1 : 2;
        }
        layout.build(order);
        layout.site().entities().forEach(e -> site.add(e.moved(ground.left() + shift.x(), ground.top() + shift.y())));
    }

    /** Those of the laboratories, which have no poles of their own yet. */
    List<PlacedEntity> consumers(Ground ground) {
        return layout == null ? List.of() : layout.consumers().stream().map(e -> e.moved(ground.left() + shift.x(), ground.top() + shift.y())).toList();
    }
}
