package com.factorioplanner.construction;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.CompactBuilder.Result;
import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.gamedata.GameDataset;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/** Each centrifuge has its own catalyst reserve. The shared factory only sees net isotope flows. */
final class KovarexDistrict {
    static final String RECIPE = "kovarex-enrichment-process";
    private static final String RARE = "uranium-235";
    private static final String COMMON = "uranium-238";
    private static final int COMPACT_GAP = 10;
    private static final int ROUTING_GAP = 18;
    private final Belt belt;
    private final GameDataset dataset;
    private final Pole pole;
    private final List<RowTask> tasks;

    KovarexDistrict(GameDataset dataset, BuildTask fuel, Belt belt, Pole pole) {
        this.dataset = dataset;
        this.belt = belt;
        this.pole = pole;
        tasks = fuel.tasks().values().stream().filter(t -> t.process().id().equals(RECIPE)).toList();
        if (tasks.isEmpty()) throw FactoryBuilder.invalid("Brakuje wirówek Kovarexa w schemacie. Przelicz plan elektrowni.");
    }

    BuildTask remainder(BuildTask fuel) {
        var remaining = new LinkedHashMap<>(fuel.tasks());
        tasks.forEach(t -> remaining.remove(t.nodeId()));
        List<ItemNet> nets = new ArrayList<>();
        for (ItemNet original : fuel.nets()) {
            ItemNet net = original.copy();
            double change = 0;
            for (RowTask task : tasks) {
                if (net.producers.remove(task.nodeId())) change += PlanReader.rate(task, net.item, true);
                if (net.consumers.remove(task.nodeId())) change -= PlanReader.rate(task, net.item, false);
            }
            if (change > 1e-9) {
                net.isSupplied = true;
                net.supply += change;
            } else if (change < -1e-9) {
                net.isDelivered = true;
                net.delivery -= change;
            }
            if (!net.producers.isEmpty() || !net.consumers.isEmpty()) nets.add(net);
        }
        return new BuildTask(remaining, nets, fuel.laboratories(), fuel.omissions(), fuel.copies());
    }

    Result attach(Result production, List<String> warnings, PowerAttachment attachment, int copies) {
        List<Result> cells = new ArrayList<>();
        for (RowTask task : tasks) {
            for (int i = 0; i < task.machines(); i++) cells.add(cell(task));
        }
        production = extendReactorPorts(production);
        Area base = Area.around(production.site().entities());
        InvalidRequestException failure = null;
        // First try the short service corridor; retain the proven wider alignments for complicated routes.
        for (int[] position : new int[][]{{1, 0, COMPACT_GAP}, {-1, 0, COMPACT_GAP},
                {1, 0, ROUTING_GAP}, {-1, 0, ROUTING_GAP}, {1, 1, ROUTING_GAP}, {-1, 1, ROUTING_GAP},
                {1, -1, ROUTING_GAP}, {-1, -1, ROUTING_GAP}}) {
            boolean east = position[0] > 0;
            List<Result> sections = new ArrayList<>(List.of(production));
            int y = base.y() + position[1] * (base.height() + 14);
            int gap = position[2];
            int nextX = east ? base.right() + gap : base.x() - gap;
            for (Result cell : cells) {
                Area a = Area.around(cell.site().entities());
                int x = east ? nextX : nextX - a.width();
                sections.add(SectionPacker.moved(cell, x - a.x(), y - a.y()));
                nextX = east ? x + a.width() + gap : x - gap;
            }
            Result together = SectionPacker.merged(sections);
            List<Port> open = new ArrayList<>(together.ports());
            var router = new PlantBelts(together.site(), sections.stream().map(s -> Area.around(s.site().entities())).toList(), open);
            List<Port> inputs = sections.stream().skip(1).flatMap(s -> s.ports().stream()).filter(p -> p.isInput() && p.itemId().equals(COMMON)).toList();
            List<Port> outputs = sections.stream().skip(1).flatMap(s -> s.ports().stream()).filter(p -> !p.isInput()).toList();
            List<Port> sources = new ArrayList<>(production.ports().stream().filter(p -> !p.isInput() && p.itemId().equals(COMMON)).toList());
            List<Port> targets = new ArrayList<>(production.ports().stream().filter(p -> p.isInput() && p.itemId().equals(RARE)).toList());
            if (sources.isEmpty() || targets.isEmpty()) continue;
            // Keep any stochastic excess available without stealing U-238 from enrichment.
            Port source = sources.getFirst();
            List<Port> priority = router.split(source, belt, true);
            if (priority.isEmpty()) continue;
            sources.set(0, priority.getFirst());
            open.remove(source);
            open.add(priority.getFirst());
            Port overflow = priority.getLast();
            double remaining = Math.max(0, sources.stream().mapToDouble(Port::perSecond).sum()
                    - inputs.stream().mapToDouble(Port::perSecond).sum());
            open.add(new Port(COMMON, false, remaining, overflow.x(), overflow.y(), overflow.edge()));
            if (!expand(sources, inputs.size(), router, open, true)
                    || !expand(targets, outputs.size(), router, open, false)
                    || !route(inputs, sources, router, open, true)
                    || !route(outputs, targets, router, open, false)) continue;
            together.site().reserve(open.stream().flatMap(p -> p.wayOut(3)).toList());
            if (!new PowerGrid(together.site(), pole).connect()) continue;
            together.site().releaseReserved();
            List<String> attemptWarnings = new ArrayList<>();
            attemptWarnings.add("Kovarex: każda z " + cells.size() + " wirówek wzbogacania ma własną linię rozruchową zwykłego uranu. "
                    + "Podłącz oznaczone wejścia rudy uranu. Automatyka zbiera 40 szt. U-235 i zatrzymuje podawanie rudy; "
                    + "U-238 jest buforowany i wraca z priorytetem do wzbogacania. Rozruch jest losowy i może trwać kilka godzin.");
            attemptWarnings.add("Dodatkowe wirówki rozruchowe i ich ruda nie są częścią obliczeń ciągłej produkcji; "
                    + "możesz też przyspieszyć rozruch, wkładając 40 szt. U-235 ręcznie.");
            List<Area> blocks = new ArrayList<>(sections.stream().map(s -> Area.around(s.site().entities())).toList());
            blocks.addAll(router.undergroundAreas());
            try {
                Result result = attachment.attach(new Result(together.site(), List.copyOf(open), together.stations(), together.scarce()), copies, attemptWarnings, blocks);
                warnings.addAll(attemptWarnings);
                return result;
            } catch (InvalidRequestException failed) {
                // The isotope network may fit but block a reactor inlet: try another alignment.
                failure = failed;
            }
        }
        if (failure != null) throw failure;
        throw FactoryBuilder.invalid("Nie udało się połączyć obiegu Kovarexa z produkcją paliwa. Zmień ustawienia układu lub słupów.");
    }

    /** Leave the reactor fuel/return manifolds clear of the adjacent isotope outlets. */
    private Result extendReactorPorts(Result production) {
        BuildingSite site = production.site().copy();
        List<Port> ports = new ArrayList<>(production.ports());
        for (Port port : production.ports()) {
            if (!port.itemId().equals("uranium-fuel-cell") && !port.itemId().equals("depleted-uranium-fuel-cell")) continue;
            Direction direction = Direction.values()[port.edge().ordinal()];
            if (port.isInput()) direction = direction.opposite();
            int length = 0;
            for (int step = 1; step <= 8 && site.isFree(port.ahead(step)); step++) {
                site.beltTile(belt, port.ahead(step), direction);
                length = step;
            }
            if (length > 0) {
                Tile end = port.ahead(length);
                ports.set(ports.indexOf(port), new Port(port.itemId(), port.isInput(), port.perSecond(), end.x(), end.y(), port.edge()));
            }
        }
        return new Result(site, List.copyOf(ports), production.stations(), production.scarce());
    }

    private boolean expand(List<Port> ports, int count, PlantBelts router, List<Port> open, boolean source) {
        while (ports.size() < count) {
            Port original = ports.getFirst();
            List<Port> branches = source ? router.split(original, belt) : router.mergeInputs(original, belt);
            if (branches.isEmpty()) return false;
            ports.remove(original);
            open.remove(original);
            ports.addAll(branches);
            open.addAll(branches);
        }
        return true;
    }

    private boolean route(List<Port> ends, List<Port> available, PlantBelts router, List<Port> open, boolean supplying) {
        for (Port end : ends) {
            Port match = available.stream().sorted(Comparator.comparingInt(p -> Math.abs(p.x() - end.x()) + Math.abs(p.y() - end.y())))
                    .filter(p -> supplying ? router.connect(p, end, belt) : router.connect(end, p, belt)).findFirst().orElse(null);
            if (match == null) return false;
            available.remove(match);
            open.remove(match);
            open.remove(end);
        }
        return true;
    }

    private Result cell(RowTask task) {
        if (!task.machine().id().equals("centrifuge") || task.width() != 3 || task.height() != 3
                || task.process().performance().qualityChance() > 0
                || task.process().performance().setup().beacons() != null && !task.process().performance().setup().beacons().isEmpty()) {
            throw FactoryBuilder.invalid("Automatyczny Kovarex wymaga standardowej wirówki bez beaconów i modułów jakości.");
        }
        BuildingSite site = new BuildingSite();
        PlacedEntity machine = new PlacedEntity(task.machine().id(), 3, 3, 3, 3, Direction.NORTH,
                new PlacedEntity.MachineWork(RECIPE, false, task.process().performance().setup(), true));
        site.add(machine);
        PlacedEntity a = PlacedEntity.small("steel-chest", new Tile(1, 3), Direction.NORTH, PlacedEntity.PLAIN);
        PlacedEntity b = PlacedEntity.small("steel-chest", new Tile(1, 5), Direction.NORTH, PlacedEntity.PLAIN);
        site.add(a);
        site.add(b);
        site.add("fast-inserter", new Tile(2, 3), Direction.EAST, new PlacedEntity.InserterFilter(List.of(RARE)));
        site.add("fast-inserter", new Tile(1, 4), Direction.NORTH, PlacedEntity.PLAIN);
        site.add("fast-inserter", new Tile(2, 5), Direction.WEST, PlacedEntity.PLAIN);
        PlacedEntity surplus = PlacedEntity.small("fast-inserter", new Tile(0, 5), Direction.EAST, new PlacedEntity.KovarexSurplus());
        site.add(surplus);
        site.redWire(machine, false, a, false);
        site.redWire(a, false, b, false);
        site.redWire(b, false, surplus, false);
        site.beltTile(belt, new Tile(-1, 5), Direction.WEST);
        site.add("fast-inserter", new Tile(6, 3), Direction.EAST, PlacedEntity.PLAIN);
        site.add("fast-inserter", new Tile(6, 5), Direction.WEST, new PlacedEntity.InserterFilter(List.of(COMMON)));
        site.prioritySplitter(belt, new Tile(7, 4), new Tile(8, 4), Direction.NORTH, new PlacedEntity.SplitterPriority("left", "left"));
        for (Tile t : List.of(new Tile(7, 3), new Tile(7, 5), new Tile(8, 5), new Tile(8, 6))) site.beltTile(belt, t, Direction.NORTH);
        Port ore = new KovarexSeedBank(dataset, belt).add(site, a);
        List<Port> ports = List.of(
                new Port(RARE, false, task.plannedRate(RARE, true) - task.plannedRate(RARE, false), -13, 5, Edge.WEST),
                new Port(COMMON, true, task.plannedRate(COMMON, false) - task.plannedRate(COMMON, true), 8, 10, Edge.SOUTH),
                ore);
        site.reserve(ports.stream().flatMap(p -> p.wayOut(3)).toList());
        if (!new PowerGrid(site, pole).supply(site.entities().stream().filter(e -> e.name().equals("centrifuge") || e.name().equals("fast-inserter") || e.name().equals("decider-combinator")).toList())) {
            throw FactoryBuilder.invalid("Brak zasilania obiegu Kovarexa. Wybierz inne słupy.");
        }
        site.releaseReserved();
        return new Result(site, ports, List.of(), Set.of());
    }
}
