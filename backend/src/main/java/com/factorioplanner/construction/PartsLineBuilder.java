package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Omission;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalysis;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.LaboratoryPlace;
import com.factorioplanner.production.ProductionTarget;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Builds the line of building parts from its drawing. */
final class PartsLineBuilder {

    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final LayoutAnalysis analysis;
    private final Pole pole;

    PartsLineBuilder(GameDataset dataset, ProductionPlan plan, LayoutAnalysis analysis, Pole pole) {
        this.dataset = dataset;
        this.plan = plan;
        this.analysis = analysis;
        this.pole = pole;
    }

    /**
     * The line keeps its furnaces whatever part of the factory is built, and it is always packed tightly. A section that is
     * too large to arrange at once is made of equal parts, which count as sections here.
     *
     * @return {@code null} when nothing in it can be built
     */
    PartsLine build(FactoryLayout layout, boolean oneSided) {
        LogisticsCalculator logistics = new LogisticsCalculator(dataset, plan.logistics());
        RowDesigner designer = new RowDesigner(dataset, logistics);
        List<CompactBuilder.Result> sections = new ArrayList<>();
        List<Omission> omissions = new ArrayList<>();
        Set<String> warnings = new LinkedHashSet<>();
        for (FactoryLayout drawing : PartsLine.sections(layout)) {
            PlanReader reader = new PlanReader(dataset, plan, drawing, analysis, FactoryPart.ALL, 0);
            reader.addMachines(designer);
            BuildTask task = reader.task().reinforced(plan.reinforcement());
            omissions.addAll(task.omissions());
            if (task.tasks().isEmpty()) {
                continue;
            }
            FactoryBuilder.checkDataset(dataset, task.nets());
            CompactBuilder builder = new CompactBuilder(designer, task.tasks().values(), task.nets(), pole,
                    dataset.content().pipeline().undergroundDistance(), CompactBuilder.NARROWEST, plan.logistics().compactness(), null);
            int parts = builder.modules();
            CompactBuilder.Result bare = builder.part(parts);
            if (bare == null) {
                throw FactoryBuilder.invalid("Linii części nie da się ułożyć z wybranymi słupami. Wybierz średnie słupy albo mniej rodzajów części.");
            }
            List<String> notes = new BuildWarnings(dataset, bare.stations(), task.nets(), bare.scarce()).listSupplies();
            new FactoryOutfitter(dataset, pole, plan).crackLast(bare, notes);
            List<ProductionTarget> stocks = plan.targets().stream()
                    .map(t -> t.stock() == null ? t : new ProductionTarget(t.itemId(), t.amount(), t.unit(), Math.ceilDiv(t.stock(), parts), t.nonstop())).toList();
            List<Port> ports = new StockChests(dataset, bare.site(), pole, new InserterChooser(dataset, logistics)).build(bare.ports(), stocks, notes);
            warnings.addAll(notes);
            sections.addAll(Collections.nCopies(parts, new CompactBuilder.Result(bare.site(), ports, bare.stations(), bare.scarce())));
        }
        if (sections.isEmpty()) {
            return null;
        }
        LaboratoryPlace.Side side = plan.partsLineSide();
        boolean wideFrontage = side == null || side == LaboratoryPlace.Side.BOTTOM || side == LaboratoryPlace.Side.TOP;
        CompactBuilder.Result block = new SectionPacker(dataset, pole).pack(sections, oneSided, wideFrontage);
        if (block == null) {
            throw FactoryBuilder.invalid("Wybrane słupy nie połączą sekcji linii części. Wybierz słupy o większym zasięgu.");
        }
        return new PartsLine(block, omissions, new ArrayList<>(warnings));
    }
}
