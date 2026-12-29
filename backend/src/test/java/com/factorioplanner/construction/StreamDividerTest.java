package com.factorioplanner.construction;

import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.factory.LayoutGenerator;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.support.Plans;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

class StreamDividerTest {

    private static final RowDesigner DESIGNER = new RowDesigner(SPACE_AGE, new LogisticsCalculator(SPACE_AGE, plan(SPACE_AGE).build().logistics()));
    private static final Pole POLE = Pole.create(SPACE_AGE.content().electricPoles().stream().filter(p -> p.id().equals("medium-electric-pole"))
            .findFirst().orElseThrow(), SPACE_AGE.findQuality(null).orElseThrow());

    /** A furnace too few on one belt once left the last gear machine, and through it chemical science, without iron. */
    @Test
    void everyPartOfTheMakersCoversWhatItsUsersTake() {
        PlanReader reader = sixPacks(60);

        StreamDivider streams = divided(reader);

        Map<String, RowTask> tasks = streams.tasks().stream().collect(Collectors.toMap(RowTask::nodeId, Function.identity()));
        assertThat(streams.nets()).hasSizeGreaterThan(reader.nets.size());
        assertThat(streams.nets()).filteredOn(n -> n.belt != null && !n.isSupplied).allSatisfy(net -> {
            double made = net.producers.stream().map(tasks::get).mapToDouble(t -> t.machines() * t.fullRate(net.item, true)).sum();
            double used = sum(net.consumers, tasks, net.item) + net.delivery;
            assertThat(made).as(net.item).isGreaterThanOrEqualTo(used * 0.9999);
        });
    }

    /** Machines take more than planned until all belts are full. Full belts once left the last plastic machines without coal and red circuits short. */
    @Test
    void beltsCarryMoreThanTheirUsersNeed() {
        StreamDivider streams = divided(sixPacks(200));
        BlockDivider divider = new BlockDivider(DESIGNER, streams.tasks(), streams.nets(), POLE, true, 300);
        List<BeltLine> lines = divider.solids().flatMap(n -> BeltLinePlanner.plan(n, divider.blocks()).stream()).toList();

        assertThat(lines).filteredOn(l -> l.users.size() > 1).hasSizeGreaterThan(20)
                .allSatisfy(line -> assertThat(line.demand).as(line.net.item).isLessThanOrEqualTo(most(line.net) * (line.net.isSupplied ? 1 : 1 + RowTask.SPARE)));
    }

    /** Cracking took so much heavy oil that lubricant, electric engines and utility science stayed at 72% of the plan. */
    @Test
    void lubricantGetsItsShareOfOilBesideCracking() {
        RowTask lubricant = sixPacks(200).tasks.values().stream().filter(t -> t.process().recipe().id().equals("lubricant")).findFirst().orElseThrow();
        assertThat(lubricant.utilization()).isLessThanOrEqualTo(0.6 + 1e-6);
    }

    private static double most(ItemNet net) {
        return net.belt.itemsPerSecond() * TrackPlanner.USABLE_SHARE / (1 + RowTask.SPARE) * 1.001;
    }

    private static PlanReader sixPacks(double perMinute) {
        Plans plans = plan(SPACE_AGE);
        for (String pack : List.of("automation", "logistic", "military", "chemical", "production", "utility")) {
            plans = plans.perMinute(pack + "-science-pack", perMinute);
        }
        ProductionPlan plan = plans.build();
        FactoryLayout layout = new LayoutGenerator().generate(SPACE_AGE, plan, new ProductionCalculator().calculate(SPACE_AGE, plan), LayoutArrangement.CHAIN);
        return new PlanReader(SPACE_AGE, plan, layout, new LayoutAnalyzer().analyze(SPACE_AGE, plan, layout), FactoryPart.ALL, false);
    }

    private static StreamDivider divided(PlanReader reader) {
        return new StreamDivider(DESIGNER, reader.tasks.values(), reader.nets, POLE);
    }

    private static double sum(Set<String> users, Map<String, RowTask> tasks, String item) {
        return users.stream().map(tasks::get).mapToDouble(t -> t.machines() * t.plannedRate(item, false)).sum();
    }
}
