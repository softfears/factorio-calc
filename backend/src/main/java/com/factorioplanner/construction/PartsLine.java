package com.factorioplanner.construction;

import com.factorioplanner.construction.CompactBuilder.Result;
import com.factorioplanner.construction.ConstructedFactory.Omission;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutEdge;
import com.factorioplanner.factory.LayoutNode;
import com.factorioplanner.factory.LayoutGroup;
import com.factorioplanner.factory.NodeType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * A line of building parts beside the factory, with inputs and furnaces of its own. It shares nothing with the factory but
 * power, so its full chests can never stop the factory, and taking everything out of them never slows it down.
 *
 * @param line     its machines with their chests
 * @param nets     what they need and make
 * @param warnings about what is slower than planned
 */
record PartsLine(Result line, List<ItemNet> nets, List<Omission> omissions, List<String> warnings) {

    /** Groups of the drawing whose elements are such a line. The client names them. */
    private static final String GROUP = "group/parts-line";
    /** Free columns beside the factory, to walk to the chests. */
    private static final int GAP = 5;
    /** The factory's belts leave through free land this far out. */
    private static final int WAY_OUT = 12;

    /** @param line {@code null} when the drawing has none, or nothing else */
    record Split(FactoryLayout factory, FactoryLayout line) {

        /** Items that the line makes for the player. */
        Set<String> products() {
            return line == null ? Set.of() : line.nodes().stream().filter(n -> n.type() == NodeType.SINK).map(LayoutNode::itemId).collect(Collectors.toSet());
        }
    }

    static Split split(FactoryLayout layout) {
        Set<String> members = members(layout);
        if (members.isEmpty()) {
            return new Split(layout, null);
        }
        FactoryLayout factory = part(layout, members, false);
        return factory.nodes().isEmpty() ? new Split(layout, null) : new Split(factory, part(layout, members, true));
    }

    /** Elements of all lines in the drawing. */
    static Set<String> members(FactoryLayout layout) {
        Set<String> members = layout.groups().stream().filter(g -> g.id().startsWith(GROUP)).map(LayoutGroup::nodeIds).flatMap(Collection::stream)
                .collect(Collectors.toCollection(HashSet::new));
        // What was drawn later belongs to whatever it is connected with.
        while (members.addAll(layout.edges().stream().filter(e -> members.contains(e.source()) || members.contains(e.target()))
                .flatMap(e -> Stream.of(e.source(), e.target())).toList())) {
            // Follows the connections until nothing new comes up.
        }
        return members;
    }

    private static FactoryLayout part(FactoryLayout layout, Set<String> members, boolean isLine) {
        List<LayoutEdge> edges = layout.edges().stream().filter(e -> members.contains(e.source()) == isLine).toList();
        return new FactoryLayout(layout.nodes().stream().filter(n -> members.contains(n.id()) == isLine).toList(), edges,
                isLine ? layout.groups() : List.of());
    }

    /** Both on one site. The line stands beside the factory, as far up as the belts that the player continues allow. */
    Result beside(Result factory, Pole pole, List<String> warnings) {
        Area ground = Area.around(factory.site().entities());
        Area own = Area.around(line.site().entities());
        int west = ground.x() - GAP - own.width();
        int east = ground.right() + GAP;
        int lowest = Math.max(ground.bottom(), factory.ports().stream().mapToInt(Port::y).max().orElse(0)) + GAP;
        Area place = IntStream.rangeClosed(ground.y(), lowest).boxed().flatMap(y -> Stream.of(own.at(east, y), own.at(west, y)))
                .filter(a -> isClear(a, factory.ports()) && isClear(ground, moved(a.x() - own.x(), a.y() - own.y())))
                .findFirst().orElse(own.at(east, lowest));
        int right = place.x() - own.x();
        int down = place.y() - own.y();

        BuildingSite site = new BuildingSite();
        Stream.concat(factory.site().rooms().stream(), line.site().rooms().stream().map(r -> r.moved(right, down))).forEach(site.rooms()::add);
        factory.site().entities().forEach(site::add);
        line.site().entities().forEach(e -> site.add(new PlacedEntity(e.name(), e.left() + right, e.top() + down, e.width(), e.height(), e.direction(), e.details())));
        List<Port> ports = new ArrayList<>(factory.ports());
        ports.addAll(moved(right, down));
        site.reserveRooms();
        site.reserve(ports.stream().flatMap(p -> p.wayOut(WAY_OUT)).toList());
        if (!new PowerGrid(site, pole).connect()) {
            warnings.add("Słupy linii części nie sięgają słupów fabryki. Połącz je w grze.");
        }
        site.releaseReserved();
        return new Result(site, ports, Stream.concat(factory.stations().stream(), line.stations().stream()).toList(),
                Stream.concat(factory.scarce().stream(), line.scarce().stream()).collect(Collectors.toSet()));
    }

    private List<Port> moved(int right, int down) {
        return line.ports().stream().map(p -> p.moved(right, down)).toList();
    }

    private static boolean isClear(Area area, List<Port> ports) {
        return ports.stream().noneMatch(p -> p.isBlockedBy(area, 1));
    }
}
