package com.factorioplanner.construction;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.RobotService;
import com.factorioplanner.construction.ConstructedFactory.SparePart;
import com.factorioplanner.construction.PlacedEntity.LaboratoryWork;
import com.factorioplanner.construction.PlacedEntity.MachineWork;
import com.factorioplanner.construction.PlacedEntity.PoleKind;
import com.factorioplanner.construction.PlacedEntity.RobotRequest;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Roboport;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.RobotNetwork;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Adds robots to a finished factory: roboports on free tiles, chests with spare parts and poles for both. In the game,
 * robots then repair damaged buildings and replace destroyed ones without the player.
 */
final class RobotStation {

    private static final String REPAIR_PACK = "repair-pack";
    private static final int CHESTS = 4;
    /** How far from its roboport a chest may stand. */
    private static final int STORE_DISTANCE = 12;
    private static final int ROBOTS_PER_ROBOPORT = 10;
    private static final int REPAIR_PACKS_PER_ROBOPORT = 10;
    private static final int FEWEST_REPAIR_PACKS = 50;
    /** One in so many buildings waits in the store, but at least a few of each kind. Of belts and the like, a single bite takes several. */
    private static final int BUILDINGS_PER_SPARE = 50;
    private static final int FEWEST_SPARES = 2;
    private static final int FEWEST_SMALL_SPARES = 20;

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

    /** @param ports belts and pipes that the player continues; the way in front of them stays free */
    RobotService build(List<Port> ports) {
        Area factory = Area.around(site.entities());
        site.reserve(ports.stream().flatMap(p -> wayOut(p, factory)).toList());
        RoboportPlacer placer = new RoboportPlacer(roboport, network, site, factory, roboport.size());
        List<Tile> places = placer.place();
        if (places.isEmpty()) {
            throw invalid("W tej fabryce nie ma miejsca na roboporty.");
        }
        int logisticRobots = network == RobotNetwork.TRANSPORT ? ROBOTS_PER_ROBOPORT : 0;
        List<PlacedEntity> roboports = places.stream().map(t -> new PlacedEntity(roboport.id(), t.x(), t.y(), roboport.size(), roboport.size(),
                Direction.NORTH, new RobotRequest(ROBOTS_PER_ROBOPORT, logisticRobots))).toList();
        roboports.forEach(site::add);
        List<Tile> store = addStore(roboports, factory);
        supplyPower(roboports);
        site.releaseReserved();
        return new RobotService(roboports.stream().map(r -> Area.around(List.of(r))).toList(),
                store.stream().map(t -> new Area(t.x(), t.y(), 1, 1)).toList(),
                ROBOTS_PER_ROBOPORT * places.size(), logisticRobots * places.size(), spareParts(places.size()),
                placer.share(roboport.constructionDistance()), placer.share(roboport.logisticDistance()));
    }

    /** Three tiles wide, so that the sign beside the belt also has room. */
    private Stream<Tile> wayOut(Port port, Area factory) {
        Direction direction = Direction.values()[port.edge().ordinal()];
        int length = Math.max(factory.width(), factory.height()) + roboport.size();
        return IntStream.rangeClosed(0, length).boxed().flatMap(i -> IntStream.rangeClosed(-1, 1)
                .mapToObj(side -> new Tile(port.x() + direction.dx * i + direction.dy * side, port.y() + direction.dy * i + direction.dx * side)));
    }

    /**
     * Chests in a row where two roboports reach them, so that the loss of one does not cut the robots off from the parts.
     * If there is no such place, they stand around the most central roboport.
     */
    private List<Tile> addStore(List<PlacedEntity> roboports, Area factory) {
        double x = factory.x() + factory.width() / 2.0;
        double y = factory.y() + factory.height() / 2.0;
        List<Area> areas = roboports.stream().map(this::logisticArea).toList();
        List<Tile> chests = IntStream.range(0, areas.size()).boxed()
                .flatMap(i -> areas.subList(i + 1, areas.size()).stream().flatMap(second -> rows(areas.get(i), second)))
                .filter(row -> row.stream().allMatch(site::isFree))
                .min(Comparator.comparingDouble(row -> Math.hypot(row.getFirst().x() - x, row.getFirst().y() - y)))
                .orElseGet(() -> nearest(roboports.stream().min(Comparator.comparingDouble(r -> Math.hypot(r.centreX() - x, r.centreY() - y))).orElseThrow()));
        chests.forEach(t -> site.add(roboport.storeId(), t, Direction.NORTH, PlacedEntity.PLAIN));
        chests.stream().flatMap(t -> Stream.of(Direction.values()).map(t::next)).filter(site::isFree).findFirst().ifPresent(t ->
                site.add(PlacedEntity.SIGN, t, Direction.NORTH, new PlacedEntity.Sign(REPAIR_PACK, false, "Magazyn części dla robotów")));
        return chests;
    }

    private Area logisticArea(PlacedEntity r) {
        int side = 2 * roboport.logisticDistance();
        return new Area((int) r.centreX() - roboport.logisticDistance(), (int) r.centreY() - roboport.logisticDistance(), side, side);
    }

    /** Every row of chests that lies in both areas. */
    private static Stream<List<Tile>> rows(Area first, Area second) {
        int left = Math.max(first.x(), second.x());
        int right = Math.min(first.right(), second.right());
        int top = Math.max(first.y(), second.y());
        int bottom = Math.min(first.bottom(), second.bottom());
        return IntStream.range(top, bottom).boxed().flatMap(y -> IntStream.range(left, right).boxed().flatMap(x -> Stream.concat(
                x + CHESTS <= right ? Stream.of(row(x, y, 1, 0)) : Stream.empty(), y + CHESTS <= bottom ? Stream.of(row(x, y, 0, 1)) : Stream.empty())));
    }

    private static List<Tile> row(int x, int y, int dx, int dy) {
        return IntStream.range(0, CHESTS).mapToObj(i -> new Tile(x + dx * i, y + dy * i)).toList();
    }

    private List<Tile> nearest(PlacedEntity r) {
        return IntStream.rangeClosed(r.left() - STORE_DISTANCE, r.left() + r.width() + STORE_DISTANCE).boxed()
                .flatMap(x -> IntStream.rangeClosed(r.top() - STORE_DISTANCE, r.top() + r.height() + STORE_DISTANCE).mapToObj(y -> new Tile(x, y)))
                .filter(site::isFree).sorted(Comparator.comparingDouble(t -> Math.hypot(t.x() + 0.5 - r.centreX(), t.y() + 0.5 - r.centreY())))
                .limit(CHESTS).toList();
    }

    private void supplyPower(List<PlacedEntity> roboports) {
        List<PlacedEntity> poles = poles();
        List<PlacedEntity> dark = roboports.stream().filter(r -> poles.stream().noneMatch(p -> pole.powers(new Tile(p.left(), p.top()), r))).toList();
        PowerGrid grid = new PowerGrid(site, pole);
        boolean isPowered = new FieldPoles(site, pole).cover(dark);
        List<PlacedEntity> joined = new ArrayList<>(poles);
        for (PlacedEntity added : poles().stream().filter(p -> !poles.contains(p)).toList()) {
            isPowered = isPowered && grid.join(added, joined);
            joined.add(added);
        }
        if (!isPowered) {
            throw invalid("Wybrane słupy nie dosięgną wszystkich roboportów. Wybierz średnie słupy albo stacje.");
        }
    }

    private List<PlacedEntity> poles() {
        return site.entities().stream().filter(e -> e.name().equals(pole.id())).toList();
    }

    private record Kind(String itemId, String qualityId) {
    }

    /** Robots replace a building only with the same one, quality and modules included. */
    private List<SparePart> spareParts(int roboports) {
        Map<Kind, Integer> built = new LinkedHashMap<>();
        Set<String> small = new HashSet<>();
        for (PlacedEntity entity : site.entities()) {
            MachineSetup setup = switch (entity.details()) {
                case MachineWork work -> work.setup();
                case LaboratoryWork work -> work.setup();
                default -> null;
            };
            String quality = entity.details() instanceof PoleKind(String qualityId) ? qualityId : setup == null ? null : setup.qualityId();
            built.merge(new Kind(entity.name(), quality), 1, Integer::sum);
            if (entity.width() * entity.height() == 1) {
                small.add(entity.name());
            }
            if (setup != null) {
                setup.modules().forEach(m -> built.merge(new Kind(m.moduleId(), m.qualityId()), m.count(), Integer::sum));
            }
        }
        List<SparePart> parts = new ArrayList<>();
        parts.add(new SparePart(REPAIR_PACK, null, Math.max(FEWEST_REPAIR_PACKS, REPAIR_PACKS_PER_ROBOPORT * roboports)));
        built.entrySet().stream().filter(e -> dataset.findItem(e.getKey().itemId()).isPresent())
                .map(e -> new SparePart(e.getKey().itemId(), e.getKey().qualityId(),
                        Math.min(e.getValue(), Math.max(small.contains(e.getKey().itemId()) ? FEWEST_SMALL_SPARES : FEWEST_SPARES, Math.ceilDiv(e.getValue(), BUILDINGS_PER_SPARE)))))
                .sorted(Comparator.comparingInt(SparePart::count).reversed().thenComparing(SparePart::itemId)).forEach(parts::add);
        return parts;
    }

    private static InvalidRequestException invalid(String message) {
        return new InvalidRequestException(message, List.of());
    }
}
