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

    static CityBlock factory(CompactBuilder.Result factory) {
        return new CityBlock(Use.FACTORY, hauls(factory, true, Comparator.comparingInt(Port::x)), hauls(factory, false, Comparator.comparingInt(Port::x).reversed()),
                factory, null, null);
    }

    private static List<Haul> hauls(CompactBuilder.Result factory, boolean isInput, Comparator<Port> order) {
        return factory.ports().stream().filter(p -> p.isInput() == isInput).sorted(order)
                .map(p -> new Haul(isInput ? Kind.UNLOAD : Kind.LOAD, p.itemId(), p.perSecond(), factory.site().at(new Tile(p.x(), p.y())).map(PlacedEntity::name)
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
        return new Yards(yard(ground, brought, false).build(), yard(ground, taken, true).build());
    }

    private static CityYard yard(Ground ground, List<Haul> hauls, boolean isTurned) {
        List<CityStop> stops = hauls.stream().map(h -> h.kind() == Kind.FUEL ? ground.flow().fuelStop(h.perSecond())
                : ground.flow().stop(h.kind(), h.item(), h.perSecond(), h.belt())).toList();
        return new CityYard(ground.frame(isTurned), ground.rails(), stops, ground.pole(), ground.pipeReach());
    }

    /** Looks for a place for the machines between the stations. @return whether there is one */
    boolean fits(Ground ground) {
        if (Math.max(brought.size(), taken.size()) > CityYard.mostStations(ground.size())) {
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
        double wished = Stream.concat(IntStream.range(0, brought.size()).mapToObj(i -> CityYard.column(i) - brought.get(i).end().x()),
                IntStream.range(0, taken.size()).mapToObj(i -> size - 1 - CityYard.column(i) - taken.get(i).end().x())).mapToInt(i -> i).average().orElse(0);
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
                if (entities.stream().flatMap(e -> e.moved(shift.x(), shift.y()).tiles().stream())
                        .allMatch(t -> ground.site().isFree(new Tile(ground.left() + t.x(), ground.top() + t.y())))) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean placeLaboratories(Ground ground) {
        int left = CityYard.column(brought.size()) + 1;
        int top = below(brought) + 1;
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
            case ARRIVAL -> passStreet(yards.south(), ground.size());
            case DEPARTURE -> passStreet(yards.north(), ground.size());
            case LABORATORIES -> buildLaboratories(ground, yards.north());
        }
    }

    // --- from the stations to the machines -------------------------------------------------------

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
            for (int other = i + 1; other < hauls.size() && ends[i] > CityYard.column(i); other++) {
                if (CityYard.column(other) <= ends[i] + 1) {
                    rows[i] = Math.max(rows[i], rows[other] + spacing(hauls.get(i), hauls.get(other)));
                }
            }
        }
        for (int i = 0; i < hauls.size(); i++) {
            for (int other = 0; other < i && ends[i] < CityYard.column(i); other++) {
                if (CityYard.column(other) >= ends[i] - 1) {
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
        if (hauls.isEmpty()) {
            return;
        }
        int[] rows = channel(hauls, isTurned, size);
        for (int i = 0; i < hauls.size(); i++) {
            Tile end = end(hauls.get(i), isTurned, size);
            int row = below(hauls) + rows[i];
            int column = CityYard.column(i);
            List<Tile> corners = new ArrayList<>(List.of(new Tile(column, CityYard.height(hauls.size()))));
            if (end.x() != column) {
                corners.add(new Tile(column, row));
                corners.add(new Tile(end.x(), row));
            }
            corners.add(new Tile(end.x(), end.y() - 1));
            lines.get(i).lay(corners);
        }
    }

    // --- in and out of the city ------------------------------------------------------------------

    /** Rows behind the street in which a line ends, counted from the other side of the block. */
    static final int OUTSIDE = STREET - 1;

    /** Below both tracks of the street behind the block. Between them the line comes up, since slow belts do not reach farther. */
    private static void passStreet(List<CityLine> lines, int size) {
        for (int i = 0; i < lines.size(); i++) {
            CityLine line = lines.get(i);
            int column = CityYard.column(i);
            line.lay(List.of(new Tile(column, CityYard.height(lines.size())), new Tile(column, size - STREET)));
            line.dive(new Tile(column, size - 5), new Tile(column, size - 2));
            straight(line, new Tile(column, size - 1));
            straight(line, new Tile(column, size));
            line.dive(new Tile(column, size + 1), new Tile(column, size + 4));
            straight(line, new Tile(column, size + OUTSIDE));
        }
    }

    private static void straight(CityLine line, Tile tile) {
        if (line.isPipe()) {
            line.pipe(tile);
        } else {
            line.belt(tile, Direction.SOUTH);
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
            int column = CityYard.column(number);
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
