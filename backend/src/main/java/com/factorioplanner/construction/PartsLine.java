package com.factorioplanner.construction;

import com.factorioplanner.construction.CompactBuilder.Result;
import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Omission;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutEdge;
import com.factorioplanner.factory.LayoutNode;
import com.factorioplanner.factory.NodeType;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.LaboratoryPlace;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A line of building parts beside the factory, with inputs and furnaces of its own. Every kind of parts has a section with
 * machines that work for nothing else, and all sections form one block. It shares nothing with the factory but
 * power, so its full chests can never stop the factory, and taking everything out of them never slows it down.
 *
 * @param line     its machines with their chests
 * @param warnings about what is slower than planned
 */
record PartsLine(Result line, List<Omission> omissions, List<String> warnings) {

    /** Free tiles between it and the factory, so that both are plainly seen as blocks of their own. */
    private static final int GAP = 10;
    /** The factory's belts leave through free land this far out. */
    private static final int WAY_OUT = 12;

    /** @param line {@code null} when the drawing has none */
    record Split(FactoryLayout factory, FactoryLayout line) {

        /** Items that the line makes for the player. */
        Set<String> products() {
            return line == null ? Set.of() : line.nodes().stream().filter(n -> n.type() == NodeType.SINK).map(LayoutNode::itemId).collect(Collectors.toSet());
        }
    }

    static Split split(FactoryLayout layout) {
        Set<String> members = layout.partsLine();
        if (members.isEmpty()) {
            return new Split(layout, null);
        }
        return new Split(part(layout, members, false), part(layout, members, true));
    }

    private static FactoryLayout part(FactoryLayout layout, Set<String> members, boolean isLine) {
        List<LayoutEdge> edges = layout.edges().stream().filter(e -> members.contains(e.source()) == isLine).toList();
        return new FactoryLayout(layout.nodes().stream().filter(n -> members.contains(n.id()) == isLine).toList(), edges,
                isLine ? layout.groups() : List.of());
    }

    /**
     * Drawings of parts of the line that share nothing: one for every kind of building parts. Lines drawn by earlier versions
     * have one for everything.
     */
    static List<FactoryLayout> sections(FactoryLayout line) {
        Map<String, List<LayoutEdge>> edges = new HashMap<>();
        line.edges().forEach(e -> Stream.of(e.source(), e.target()).distinct().forEach(id -> edges.computeIfAbsent(id, i -> new ArrayList<>()).add(e)));
        List<FactoryLayout> sections = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (LayoutNode start : line.nodes()) {
            if (!seen.add(start.id())) {
                continue;
            }
            Set<String> own = new HashSet<>(Set.of(start.id()));
            Deque<String> open = new ArrayDeque<>(own);
            while (!open.isEmpty()) {
                edges.getOrDefault(open.poll(), List.of()).stream().flatMap(e -> Stream.of(e.source(), e.target())).filter(own::add).forEach(open::add);
            }
            seen.addAll(own);
            sections.add(new FactoryLayout(line.nodes().stream().filter(n -> own.contains(n.id())).toList(),
                    line.edges().stream().filter(e -> own.contains(e.source())).toList(), line.groups()));
        }
        return sections;
    }

    /**
     * Both on one site. A left-to-right factory and its parts line share one intake direction.
     * Other orientations retain the upright, side-exit arrangement.
     *
     * @param side  of the factory on the map; {@code null} for the left or the right one, whichever has fewer of its belts
     * @param turns that the result will be turned afterwards, see {@link Orientation}
     */
    Result beside(GameDataset dataset, Result factory, LaboratoryPlace.Side side, int turns, Pole pole, List<String> warnings) {
        if (turns == 1) {
            return leftFrontage(factory, side, pole, warnings);
        }
        Edge edge = side == null ? emptier(SectionPacker.turned(factory, turns).ports()) : switch (side) {
            case TOP -> Edge.NORTH;
            case RIGHT -> Edge.EAST;
            case BOTTOM -> Edge.SOUTH;
            case LEFT -> Edge.WEST;
        };
        // Turned so that the line is in the north.
        int all = turns + edge.ordinal();
        Result below = SectionPacker.turned(factory, all);
        Result above = SectionPacker.turned(line, edge.ordinal());
        Area ground = Area.around(below.site().entities());
        Area own = Area.around(above.site().entities());
        above = SectionPacker.moved(above, ground.x() + (ground.width() - own.width()) / 2 - own.x(), 0);
        Area both = ground.with(Area.around(above.site().entities()));
        below = opened(dataset, below, both.x(), both.right() - 1);
        above = SectionPacker.turned(opened(dataset, SectionPacker.turned(above, 2), -both.right(), -1 - both.x()), 2);
        int up = Area.around(below.site().entities()).y() - GAP - Area.around(above.site().entities()).bottom();

        Result result = SectionPacker.merged(List.of(below, SectionPacker.moved(above, 0, up)));
        BuildingSite site = result.site();
        site.reserveRooms();
        site.reserve(result.ports().stream().flatMap(p -> p.wayOut(WAY_OUT)).toList());
        if (!new PowerGrid(site, pole).connect()) {
            warnings.add("Słupy linii części nie sięgają słupów fabryki. Połącz je w grze.");
        }
        site.releaseReserved();
        return SectionPacker.turned(result, -all);
    }

    /**
     * Before the common left turn, the north-facing sections and the main bus have the same
     * intake direction. Keep their access corridors disjoint even for an explicitly selected
     * upstream/downstream location. The default south-of-bus position leaves the north side
     * on the map for the nuclear district.
     */
    private Result leftFrontage(Result factory, LaboratoryPlace.Side side, Pole pole, List<String> warnings) {
        Area main = Area.around(factory.site().entities());
        Area parts = Area.around(line.site().entities());
        int east = side == LaboratoryPlace.Side.TOP ? main.right() + GAP - parts.x() : main.x() - GAP - parts.right();
        int down = switch (side == null ? LaboratoryPlace.Side.BOTTOM : side) {
            case LEFT -> main.y() - WAY_OUT - GAP - parts.bottom();
            case RIGHT -> main.bottom() + WAY_OUT + GAP - parts.y();
            default -> main.y() - parts.y();
        };
        Result result = SectionPacker.merged(List.of(factory, SectionPacker.moved(line, east, down)));
        BuildingSite site = result.site();
        site.reserveRooms();
        site.reserve(result.ports().stream().flatMap(p -> p.wayOut(WAY_OUT)).toList());
        if (!new PowerGrid(site, pole).connect()) {
            warnings.add("Słupy linii części nie sięgają słupów fabryki. Połącz je w grze.");
        }
        site.releaseReserved();
        return result;
    }

    private static Edge emptier(List<Port> ports) {
        return Stream.of(Edge.EAST, Edge.WEST).min(Comparator.comparingLong(e -> ports.stream().filter(p -> p.edge() == e).count())).orElseThrow();
    }

    /** With nothing left that needs room in the north. */
    private static Result opened(GameDataset dataset, Result factory, int west, int east) {
        return new Result(factory.site(), new SideExits(dataset, factory.site()).build(factory.ports(), west, east), factory.stations(), factory.scarce());
    }
}
