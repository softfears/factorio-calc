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

    /** A furnace too few on one belt once left the last gear machine, and through it chemical science, without iron. */
    @Test
    void everyPartOfTheMakersCoversWhatItsUsersTake() {
        Plans plans = plan(SPACE_AGE);
        for (String pack : List.of("automation", "logistic", "military", "chemical", "production", "utility")) {
            plans = plans.perMinute(pack + "-science-pack", 60);
        }
        ProductionPlan plan = plans.build();
        FactoryLayout layout = new LayoutGenerator().generate(SPACE_AGE, plan, new ProductionCalculator().calculate(SPACE_AGE, plan), LayoutArrangement.CHAIN);
        PlanReader reader = new PlanReader(SPACE_AGE, plan, layout, new LayoutAnalyzer().analyze(SPACE_AGE, plan, layout), FactoryPart.ALL, false);
        Pole pole = Pole.create(SPACE_AGE.content().electricPoles().stream().filter(p -> p.id().equals("medium-electric-pole")).findFirst().orElseThrow(),
                SPACE_AGE.findQuality(null).orElseThrow());

        StreamDivider streams = new StreamDivider(new RowDesigner(SPACE_AGE, new LogisticsCalculator(SPACE_AGE, plan.logistics())), reader.tasks.values(), reader.nets, pole);

        Map<String, RowTask> tasks = streams.tasks().stream().collect(Collectors.toMap(RowTask::nodeId, Function.identity()));
        assertThat(streams.nets()).hasSizeGreaterThan(reader.nets.size());
        assertThat(streams.nets()).filteredOn(n -> n.belt != null && !n.isSupplied).allSatisfy(net -> {
            double made = net.producers.stream().map(tasks::get).mapToDouble(t -> t.machines() * t.fullRate(net.item, true)).sum();
            double used = sum(net.consumers, tasks, net.item) + net.delivery;
            assertThat(made).as(net.item).isGreaterThanOrEqualTo(used * 0.9999);
        });
    }

    private static double sum(Set<String> users, Map<String, RowTask> tasks, String item) {
        return users.stream().map(tasks::get).mapToDouble(t -> t.machines() * t.plannedRate(item, false)).sum();
    }
}
