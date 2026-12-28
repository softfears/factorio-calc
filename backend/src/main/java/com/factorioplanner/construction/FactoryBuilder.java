package com.factorioplanner.construction;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalysis;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.power.ElectricPole;
import com.factorioplanner.production.ProductionPlan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Lays a planned factory out on the game's grid. Items enter from the north and leave in the south. The machines are
 * packed into blocks; only if belts cannot reach all of them that way, they stand in rows with room for every belt.
 * With a main bus, areas packed the same way stand beside it.
 */
public final class FactoryBuilder {

    /** More buildings than this would freeze the game when pasting. */
    private static final int LARGEST_FACTORY = 60_000;
    private static final int EDGE = 4;
    private static final String ROOMY_LAYOUT_POLE = "medium-electric-pole";

    private final LayoutAnalyzer analyzer;

    public FactoryBuilder(LayoutAnalyzer analyzer) {
        this.analyzer = analyzer;
    }

    /**
     * The player's choice of electric poles.
     *
     * @param poleId    {@code null} for medium ones
     * @param qualityId {@code null} for normal quality
     */
    public record PoleChoice(String poleId, String qualityId) {

        public static final PoleChoice DEFAULT = new PoleChoice(null, null);
    }

    public ConstructedFactory build(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, PoleChoice poles, FactoryPart part,
                                    FactoryStyle style) {
        LayoutAnalysis analysis = analyzer.analyze(dataset, plan, layout);
        PlanReader reader = new PlanReader(dataset, plan, layout, analysis, part);
        if (reader.tasks.isEmpty() && part == FactoryPart.SMELTING) {
            throw invalid("Na schemacie nie ma pieców, więc nie ma osobnego blueprintu przepalania.");
        }
        if (reader.tasks.isEmpty() && reader.laboratories.isEmpty() && part == FactoryPart.WITHOUT_SMELTING) {
            throw invalid("Poza piecami nie ma tu maszyn, które da się ułożyć. Wybierz same piece.");
        }
        if (reader.tasks.isEmpty() && reader.laboratories.isEmpty()) {
            throw invalid("Na schemacie nie ma maszyn, które da się ułożyć. Kopalnie, pompy, elektrownie i receptury z bardzo wieloma składnikami stawia się w grze ręcznie.");
        }
        if (reader.tasks.values().stream().mapToInt(RowTask::machines).sum() > LARGEST_FACTORY / 4) {
            throw invalid("Ta fabryka jest za duża na jeden blueprint. Zmniejsz cele albo podziel plan na części.");
        }
        checkDataset(dataset, reader.nets);
        RowDesigner designer = new RowDesigner(dataset, new LogisticsCalculator(dataset, plan.logistics()));
        Pole pole = pole(dataset, poles);
        if (reader.tasks.isEmpty()) {
            return finish(dataset, reader, analysis, designer, pole, new CompactBuilder.Result(new BuildingSite(), List.of(), List.of(), Set.of()));
        }
        if (style == FactoryStyle.MAIN_BUS) {
            CompactBuilder.Result bus = new BusBuilder(designer, reader.tasks, reader.nets, reader.laboratories.lines(), pole,
                    dataset.content().pipeline().undergroundDistance()).build();
            if (bus == null) {
                throw invalid("Tej fabryki nie da się ustawić przy main busie z wybranymi słupami. Wybierz słupy o większym zasięgu albo zwartą fabrykę.");
            }
            checkSize(bus.site());
            return finish(dataset, reader, analysis, designer, pole, bus);
        }
        CompactBuilder.Result compact = new CompactBuilder(designer, reader.tasks.values(), reader.nets, pole,
                dataset.content().pipeline().undergroundDistance()).build();
        if (compact != null) {
            checkSize(compact.site());
            return finish(dataset, reader, analysis, designer, pole, compact);
        }
        if (poles.poleId() != null && !poles.poleId().equals(ROOMY_LAYOUT_POLE)) {
            throw invalid("Tej fabryki nie da się ułożyć ciasno, a luźny układ działa tylko ze średnimi słupami. Wybierz średnie słupy.");
        }
        return buildRows(dataset, reader, analysis, designer, pole);
    }

    private static ConstructedFactory finish(GameDataset dataset, PlanReader reader, LayoutAnalysis analysis, RowDesigner designer, Pole pole,
                                             CompactBuilder.Result factory) {
        List<String> overloads = new ArrayList<>();
        CompactBuilder.Result result = reader.laboratories.isEmpty() ? factory
                : withLaboratories(dataset, reader, designer, pole, factory, overloads);
        List<Port> ports = result.ports().stream().sorted(Comparator.comparing(Port::isInput).reversed().thenComparingInt(Port::x)).toList();
        addSigns(dataset, result.site(), ports);
        return new ConstructedFactory(List.copyOf(result.site().entities()), new PowerGrid(result.site(), pole).wires(), ports,
                List.copyOf(reader.omissions), Stream.concat(new BuildWarnings(dataset, result.stations(), reader.nets, result.scarce()).list(analysis).stream(),
                overloads.stream()).toList());
    }

    /** @param overloads gets a warning when more packs are made than their belts can carry */
    private static CompactBuilder.Result withLaboratories(GameDataset dataset, PlanReader reader, RowDesigner designer, Pole pole,
                                                          CompactBuilder.Result factory, List<String> overloads) {
        LaboratoryField field = new LaboratoryField(designer.inserters(), pole, dataset.content().pipeline().undergroundDistance(), reader.laboratories);
        CompactBuilder.Result result = field.attach(factory, item -> reader.nets.stream().filter(n -> n.item.equals(item)).map(n -> n.belt)
                .filter(Objects::nonNull).max(Comparator.comparingDouble(Belt::itemsPerSecond)).orElse(null));
        if (result == null) {
            throw invalid("Wybrane słupy nie dosięgną wszystkich laboratoriów i ich podajników. Wybierz średnie słupy albo stacje.");
        }
        checkSize(result.site());
        List<PackLine> overloaded = field.overloaded(pack -> Math.max(reader.laboratories.use(pack),
                reader.nets.stream().filter(n -> n.item.equals(pack)).mapToDouble(n -> n.delivery).sum()));
        if (!overloaded.isEmpty()) {
            overloads.add("Każdy pakiet jedzie do laboratoriów jednym pasem taśmy. " + overloaded.getFirst().belt().name() + " przewiezie najwyżej "
                    + Math.round(overloaded.getFirst().capacity() * 60) + " sztuk każdego pakietu na minutę. Wybierz szybsze taśmy albo podziel fabrykę.");
        }
        return result;
    }

    private static void checkSize(BuildingSite site) {
        if (site.entities().size() > LARGEST_FACTORY) {
            throw invalid("Ta fabryka ma ponad " + LARGEST_FACTORY + " budynków, za dużo na jeden blueprint. Podziel plan na części.");
        }
    }

    private static void addSigns(GameDataset dataset, BuildingSite site, List<Port> ports) {
        for (Port port : ports) {
            // Beside the belt, never where the player continues it.
            Tile end = new Tile(port.x(), port.y());
            boolean isSideways = site.at(end).filter(e -> e.direction() == Direction.EAST || e.direction() == Direction.WEST).isPresent();
            Stream.of(1, -1).map(side -> isSideways ? new Tile(end.x(), end.y() - side) : new Tile(end.x() + side, end.y())).filter(site::isFree).findFirst().ifPresent(tile ->
                    site.add(PlacedEntity.SIGN, tile, Direction.NORTH, new PlacedEntity.Sign(port.itemId(),
                            dataset.item(port.itemId()).isFluid(), port.isInput() ? "Wejście" : "Wyjście")));
        }
    }

    /** The roomy layout, in which every belt is sure to find its place. */
    private static ConstructedFactory buildRows(GameDataset dataset, PlanReader reader, LayoutAnalysis analysis, RowDesigner designer, Pole pole) {
        List<MachineRow> rows = new RowPlanner(reader.tasks, reader.nets).rows(designer);
        List<ItemNet> solids = reader.nets.stream().filter(n -> n.belt != null).toList();
        TrackPlanner tracks = new TrackPlanner(rows, designer);
        tracks.plan(solids);

        BuildingSite site = new BuildingSite();
        Map<ItemNet, Integer> bands = placeRows(rows, solids, tracks);
        int north = Math.min(rows.getFirst().top() + rows.getFirst().design().top(),
                Math.min(rows.getFirst().entries().min().orElse(0), bands.values().stream().min(Comparator.naturalOrder()).orElse(0))) - EDGE;
        int south = Math.max(rows.getLast().top() + rows.getLast().design().bottom(), lastEntry(rows)) + EDGE;

        RowBuilder builder = new RowBuilder(site, pole);
        rows.forEach(builder::build);
        BeltChannel belts = new BeltChannel(site, north, south, bands);
        solids.forEach(n -> belts.add(n, tracks.isLoop(n)));
        belts.assignColumns();
        belts.build();
        int right = rows.stream().mapToInt(MachineRow::right).max().orElseThrow();
        PipeChannel pipes = new PipeChannel(site, right + 2, north, south, dataset.content().pipeline().undergroundDistance());
        reader.nets.stream().filter(n -> n.belt == null).forEach(n -> pipes.add(n, rows));
        pipes.build();
        PowerGrid power = new PowerGrid(site, pole);
        power.connectRows(rows);
        checkSize(site);

        List<Port> ports = new ArrayList<>(belts.ports());
        ports.addAll(pipes.ports());
        return finish(dataset, reader, analysis, designer, pole,
                new CompactBuilder.Result(site, ports, BuildWarnings.stations(rows), BuildWarnings.scarce(reader.nets)));
    }

    /** @return first free row of the band by net, for nets that need one */
    private static Map<ItemNet, Integer> placeRows(List<MachineRow> rows, List<ItemNet> solids, TrackPlanner tracks) {
        Map<ItemNet, Integer> bands = new HashMap<>();
        int lastEntry = 0;
        int lastBody = 0;
        Set<ItemNet> open = new LinkedHashSet<>(solids);
        for (MachineRow row : rows) {
            int band = 0;
            for (ItemNet net : List.copyOf(open)) {
                boolean isLoop = tracks.isLoop(net);
                // A loop is brought up above everything that belongs to it, other nets only need room above their users.
                if (net.consumers.contains(row.task.nodeId()) || isLoop && net.producers.contains(row.task.nodeId())) {
                    open.remove(net);
                    int height = BeltChannel.bandHeight(net, isLoop);
                    if (height > 0) {
                        bands.put(net, lastEntry + 2);
                        band = Math.max(band, height);
                    }
                }
            }
            RowDesign design = row.design();
            int top = lastBody + 2 - design.top();
            if (design.entries().findAny().isPresent()) {
                top = Math.max(top, lastEntry + RowBelt.ENTRY_SPACING + band - design.entries().min().orElseThrow());
            }
            row.setTop(top);
            lastBody = top + design.bottom();
            lastEntry = Math.max(lastEntry, row.entries().max().orElse(lastEntry));
        }
        return bands;
    }

    private static int lastEntry(List<MachineRow> rows) {
        return rows.stream().flatMapToInt(MachineRow::entries).max().orElse(0);
    }

    private static Pole pole(GameDataset dataset, PoleChoice choice) {
        String id = choice.poleId() == null ? ROOMY_LAYOUT_POLE : choice.poleId();
        ElectricPole kind = dataset.content().electricPoles().stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow(() -> invalid("Ten zestaw danych nie opisuje wybranego słupa, więc nie da się ułożyć fabryki."));
        return Pole.create(kind, dataset.findQuality(choice.qualityId())
                .orElseThrow(() -> invalid("Ten zestaw danych nie ma wybranej jakości słupów.")));
    }

    private static void checkDataset(GameDataset dataset, List<ItemNet> nets) {
        for (ItemNet net : nets) {
            if (net.belt != null && (net.belt.undergroundId() == null || net.belt.splitterId() == null)) {
                throw invalid("Zestaw danych nie opisuje podziemnej taśmy lub rozdzielacza dla: " + net.belt.name() + ".");
            }
            if (net.belt == null && dataset.content().pipeline().undergroundDistance() < 10) {
                throw invalid("Zestaw danych nie opisuje rur podziemnych, więc nie da się ułożyć fabryki.");
            }
        }
    }

    private static InvalidRequestException invalid(String message) {
        return new InvalidRequestException(message, List.of());
    }
}
