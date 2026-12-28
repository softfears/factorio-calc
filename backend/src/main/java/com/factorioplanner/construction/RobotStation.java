package com.factorioplanner.construction;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory.BuiltDefence;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.RobotService;
import com.factorioplanner.construction.ConstructedFactory.RobotSupplies;
import com.factorioplanner.construction.ConstructedFactory.SparePart;
import com.factorioplanner.construction.PlacedEntity.ChestOrder;
import com.factorioplanner.construction.PlacedEntity.OfferChest;
import com.factorioplanner.construction.PlacedEntity.RobotRequest;
import com.factorioplanner.construction.PlacedEntity.StockLimit;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Roboport;
import com.factorioplanner.production.RobotNetwork;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Adds robots to a finished factory: roboports on free tiles, chests with spare parts and poles for both. In the game,
 * robots then repair damaged buildings and replace destroyed ones without the player.
 */
final class RobotStation {

    private static final int FEWEST_CHESTS = 4;
    /** A chest has 48 places, but several kinds and what robots bring back need some to spare. */
    private static final int STACKS_IN_CHEST = 40;
    /** How far from its roboport a chest may stand. */
    private static final int STORE_DISTANCE = 12;
    private static final int ROBOTS_PER_ROBOPORT = 10;

    private final GameDataset dataset;
    private final RobotNetwork network;
    private final BuildingSite site;
    private final Pole pole;
    private final Roboport roboport;

    RobotStation(GameDataset dataset, RobotNetwork network, BuildingSite site, Pole pole) {
        this.dataset = dataset;
        this.network = network;
        this.site = site;
        this.pole = pole;
        this.roboport = dataset.content().roboport();
    }

    /**
     * @param ports    belts and pipes that the player continues; the way in front of them stays free
     * @param defence  what surrounds the factory, with the robots inside; {@code null} when nothing does
     * @param supplies what the network gets from the factory; {@code null} when nothing does
     * @param warnings gets what the robots cannot do
     */
    RobotService build(List<Port> ports, BuiltDefence defence, RobotSupplies supplies, List<String> warnings) {
        Area factory = Area.around(site.entities());
        site.reserve(ports.stream().flatMap(p -> p.wayOut(Math.max(factory.width(), factory.height()) + roboport.size())).toList());
        List<PlacedEntity> served = site.entities().stream().filter(e -> e.details() instanceof ChestOrder || e.details() instanceof OfferChest || e.details() instanceof StockLimit).toList();
        if (defence != null) {
            site.reserve(site.entities().stream().filter(e -> e.name().equals(DefenceRing.GATE)).flatMap(g -> wayIn(g, defence.factory())).toList());
        }
        RoboportPlacer placer = new RoboportPlacer(roboport, network, site, factory, defence == null ? roboport.size() : 0,
                served.stream().map(o -> new Tile(o.left(), o.top())).toList());
        List<Tile> places = placer.place();
        if (places.isEmpty()) {
            throw invalid(defence == null ? "W tej fabryce nie ma miejsca na roboporty."
                    : "W tej fabryce nie ma miejsca na roboporty. Zwiększ odstęp między fabryką a obroną.");
        }
        long unreached = served.stream().filter(o -> !placer.isDelivered(new Tile(o.left(), o.top()))).count();
        if (unreached > 0) {
            warnings.add("Roboty nie sięgną do części skrzyń (" + unreached + "), bo zabrakło miejsca na roboporty."
                    + (defence == null ? "" : " Zwiększ odstęp między fabryką a obroną."));
        }
        int logisticRobots = network.carriesItems() ? ROBOTS_PER_ROBOPORT : 0;
        List<PlacedEntity> roboports = places.stream().map(t -> new PlacedEntity(roboport.id(), t.x(), t.y(), roboport.size(), roboport.size(),
                Direction.NORTH, new RobotRequest(ROBOTS_PER_ROBOPORT, logisticRobots))).toList();
        roboports.forEach(site::add);
        List<SparePart> parts = new SpareParts(dataset, site).list(places.size());
        int stacks = parts.stream().mapToInt(this::stacks).sum();
        List<Tile> store = addStore(roboports, factory, Math.max(FEWEST_CHESTS, Math.ceilDiv(stacks, STACKS_IN_CHEST)));
        if (!new PowerGrid(site, pole).supply(roboports)) {
            throw invalid("Wybrane słupy nie dosięgną wszystkich roboportów. Wybierz średnie słupy albo stacje.");
        }
        site.releaseReserved();
        return new RobotService(roboports.stream().map(r -> Area.around(List.of(r))).toList(),
                store.stream().map(t -> new Area(t.x(), t.y(), 1, 1)).toList(),
                ROBOTS_PER_ROBOPORT * places.size(), logisticRobots * places.size(), new SpareParts(dataset, site).list(places.size()),
                placer.share(roboport.constructionDistance()), placer.share(roboport.logisticDistance()), supplies);
    }

    private int stacks(SparePart part) {
        return Math.ceilDiv(part.count(), Objects.requireNonNullElse(dataset.item(part.itemId()).stackSize(), 1));
    }

    /** People walk from the gate to the factory. */
    private static Stream<Tile> wayIn(PlacedEntity gate, Area factory) {
        int x = gate.left();
        int y = gate.top();
        if (y < factory.y() || y >= factory.bottom()) {
            return IntStream.range(y < factory.y() ? y + 1 : factory.bottom(), y < factory.y() ? factory.y() : y).mapToObj(at -> new Tile(x, at));
        }
        return IntStream.range(x < factory.x() ? x + 1 : factory.right(), x < factory.x() ? factory.x() : x).mapToObj(at -> new Tile(at, y));
    }

    /**
     * Chests in a row where two roboports reach them, so that the loss of one does not cut the robots off from the parts.
     * If there is no such place, they stand around the most central roboport.
     */
    private List<Tile> addStore(List<PlacedEntity> roboports, Area factory, int count) {
        double x = factory.x() + factory.width() / 2.0;
        double y = factory.y() + factory.height() / 2.0;
        List<Area> areas = roboports.stream().map(this::logisticArea).toList();
        List<Tile> chests = IntStream.range(0, areas.size()).boxed()
                .flatMap(i -> areas.subList(i + 1, areas.size()).stream().flatMap(second -> rows(areas.get(i), second, count)))
                .filter(row -> row.stream().allMatch(site::isFree))
                .min(Comparator.comparingDouble(row -> Math.hypot(row.getFirst().x() - x, row.getFirst().y() - y)))
                .orElseGet(() -> nearest(count, roboports.stream().min(Comparator.comparingDouble(r -> Math.hypot(r.centreX() - x, r.centreY() - y))).orElseThrow()));
        chests.forEach(t -> site.add(roboport.storeId(), t, Direction.NORTH, PlacedEntity.PLAIN));
        chests.stream().flatMap(t -> Stream.of(Direction.values()).map(t::next)).filter(site::isFree).findFirst()
                .or(() -> nearest(1, PlacedEntity.small(roboport.storeId(), chests.getFirst(), Direction.NORTH, PlacedEntity.PLAIN)).stream().findFirst()).ifPresent(t ->
                site.add(PlacedEntity.SIGN, t, Direction.NORTH, new PlacedEntity.Sign(SpareParts.REPAIR_PACK, false, "Magazyn części dla robotów")));
        return chests;
    }

    private Area logisticArea(PlacedEntity r) {
        int side = 2 * roboport.logisticDistance();
        return new Area((int) r.centreX() - roboport.logisticDistance(), (int) r.centreY() - roboport.logisticDistance(), side, side);
    }

    /** Every row of chests that lies in both areas. */
    private static Stream<List<Tile>> rows(Area first, Area second, int count) {
        int left = Math.max(first.x(), second.x());
        int right = Math.min(first.right(), second.right());
        int top = Math.max(first.y(), second.y());
        int bottom = Math.min(first.bottom(), second.bottom());
        return IntStream.range(top, bottom).boxed().flatMap(y -> IntStream.range(left, right).boxed().flatMap(x -> Stream.concat(
                x + count <= right ? Stream.of(row(count, x, y, 1, 0)) : Stream.empty(), y + count <= bottom ? Stream.of(row(count, x, y, 0, 1)) : Stream.empty())));
    }

    private static List<Tile> row(int count, int x, int y, int dx, int dy) {
        return IntStream.range(0, count).mapToObj(i -> new Tile(x + dx * i, y + dy * i)).toList();
    }

    private List<Tile> nearest(int count, PlacedEntity r) {
        return IntStream.rangeClosed(r.left() - STORE_DISTANCE, r.left() + r.width() + STORE_DISTANCE).boxed()
                .flatMap(x -> IntStream.rangeClosed(r.top() - STORE_DISTANCE, r.top() + r.height() + STORE_DISTANCE).mapToObj(y -> new Tile(x, y)))
                .filter(site::isFree).sorted(Comparator.comparingDouble(t -> Math.hypot(t.x() + 0.5 - r.centreX(), t.y() + 0.5 - r.centreY())))
                .limit(count).toList();
    }

    private static InvalidRequestException invalid(String message) {
        return new InvalidRequestException(message, List.of());
    }
}
