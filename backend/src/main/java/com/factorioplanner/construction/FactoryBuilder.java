package com.factorioplanner.construction;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalysis;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.power.ElectricPole;
import com.factorioplanner.production.ProductionPlan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lays a planned factory out on the game's grid. Machines stand in rows. Items enter from the north, move between
 * rows on vertical belts in the west and leave in the south. Fluids use pipes in the east.
 */
public final class FactoryBuilder {

    /** More buildings than this would freeze the game when pasting. */
    private static final int LARGEST_FACTORY = 20_000;
    private static final int EDGE = 4;

    private final LayoutAnalyzer analyzer;

    public FactoryBuilder(LayoutAnalyzer analyzer) {
        this.analyzer = analyzer;
    }

    public ConstructedFactory build(GameDataset dataset, ProductionPlan plan, FactoryLayout layout) {
        LayoutAnalysis analysis = analyzer.analyze(dataset, plan, layout);
        PlanReader reader = new PlanReader(dataset, plan, layout, analysis);
        if (reader.tasks.isEmpty()) {
            throw invalid("Na schemacie nie ma maszyn, które da się ułożyć. Kopalnie, pompy, elektrownie i receptury z bardzo wieloma składnikami stawia się w grze ręcznie.");
        }
        if (reader.tasks.values().stream().mapToInt(RowTask::machines).sum() > LARGEST_FACTORY / 4) {
            throw invalid("Ta fabryka jest za duża na jeden blueprint. Zmniejsz cele albo podziel plan na części.");
        }
        checkDataset(dataset, reader.nets);
        RowDesigner designer = new RowDesigner(dataset, new LogisticsCalculator(dataset, plan.logistics()));
        List<MachineRow> rows = new RowPlanner(reader.tasks, reader.nets).rows(designer);
        List<ItemNet> solids = reader.nets.stream().filter(n -> n.belt != null).toList();
        TrackPlanner tracks = new TrackPlanner(rows, designer);
        tracks.plan(solids);

        BuildingSite site = new BuildingSite();
        ElectricPole pole = pole(dataset);
        Map<ItemNet, Integer> bands = placeRows(rows, solids, tracks);
        int north = Math.min(rows.getFirst().top() + rows.getFirst().design().top(),
                Math.min(rows.getFirst().entries().min().orElse(0), bands.values().stream().min(Comparator.naturalOrder()).orElse(0))) - EDGE;
        int south = Math.max(rows.getLast().top() + rows.getLast().design().bottom(), lastEntry(rows)) + EDGE;

        RowBuilder builder = new RowBuilder(site, pole.id());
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
        if (site.entities().size() > LARGEST_FACTORY) {
            throw invalid("Ta fabryka ma ponad " + LARGEST_FACTORY + " budynków, za dużo na jeden blueprint. Podziel plan na części.");
        }

        List<Port> ports = new ArrayList<>(belts.ports());
        ports.addAll(pipes.ports());
        ports.sort(Comparator.comparing(Port::isInput).reversed().thenComparingInt(Port::x));
        for (Port port : ports) {
            site.add(PlacedEntity.SIGN, new Tile(port.x() + 1, port.y()), Direction.NORTH, new PlacedEntity.Sign(port.itemId(),
                    dataset.item(port.itemId()).isFluid(), port.isInput() ? "Wejście" : "Wyjście"));
        }
        return new ConstructedFactory(List.copyOf(site.entities()), power.wires(), ports, List.copyOf(reader.omissions),
                new BuildWarnings(dataset, rows, reader.nets, tracks).list(analysis));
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

    private static ElectricPole pole(GameDataset dataset) {
        return dataset.content().electricPoles().stream().filter(p -> p.size() == 1 && p.supplyDistance() >= 3.5 && p.wireReach() >= 9)
                .findFirst().orElseThrow(() -> invalid("Ten zestaw danych nie opisuje średniego słupa, więc nie da się ułożyć fabryki."));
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
