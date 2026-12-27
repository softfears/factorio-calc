package com.factorioplanner.calculation;

import com.factorioplanner.calculation.CalculationResult.ItemBalance;
import com.factorioplanner.calculation.CalculationResult.Step;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Bottleneck;
import com.factorioplanner.logistics.Bottleneck.Severity;
import com.factorioplanner.logistics.Bottleneck.Type;
import com.factorioplanner.logistics.ItemTransport;
import com.factorioplanner.machine.Machine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Points out where a calculated factory will be hard to build or has no reserve. */
final class BottleneckAnalyzer {

    private static final double NO_RESERVE = 0.98;

    private final GameDataset dataset;

    BottleneckAnalyzer(GameDataset dataset) {
        this.dataset = dataset;
    }

    List<Bottleneck> analyze(List<Step> steps, List<ItemBalance> items) {
        List<Bottleneck> found = new ArrayList<>();
        items.forEach(balance -> checkTransport(balance, found));
        steps.stream().filter(s -> s.machineId() != null).forEach(step -> checkStep(step, found));
        found.sort(Comparator.comparing(Bottleneck::severity).reversed()
                .thenComparing(Comparator.comparingDouble(Bottleneck::load).reversed()));
        return found;
    }

    private void checkTransport(ItemBalance balance, List<Bottleneck> found) {
        ItemTransport transport = balance.transport();
        if (transport.built() <= 1) {
            return;
        }
        String name = dataset.item(balance.itemId()).name();
        boolean belt = transport.kind() == ItemTransport.Kind.BELT;
        found.add(new Bottleneck(belt ? Type.BELT : Type.PIPE, Severity.WARNING, balance.itemId(), transport.required(),
                String.format(Locale.ROOT, belt
                        ? "%s: strumień wymaga %.2f taśmy, czyli %d równoległych linii."
                        : "%s: strumień wymaga %.2f rurociągu, czyli %d równoległych linii.",
                        name, transport.required(), transport.built())));
    }

    private void checkStep(Step step, List<Bottleneck> found) {
        Machine machine = dataset.machine(step.machineId());
        String name = dataset.recipe(step.recipeId()).name();
        int perMachine = step.inserters().inputPerMachine() + step.inserters().outputPerMachine();
        if (perMachine > machine.perimeter()) {
            found.add(new Bottleneck(Type.INSERTER, Severity.CRITICAL, step.recipeId(),
                    (double) perMachine / machine.perimeter(),
                    String.format("%s: jedna maszyna potrzebuje %d podajników, a wokół niej jest miejsce na %d.",
                            name, perMachine, machine.perimeter())));
        }
        if (step.utilization() > NO_RESERVE && step.machinesBuilt() > 0) {
            found.add(new Bottleneck(Type.MACHINE, Severity.INFO, step.recipeId(), step.utilization(),
                    String.format(Locale.ROOT, "%s: maszyny pracują na %.1f%% i nie mają zapasu mocy.",
                            name, step.utilization() * 100)));
        }
    }
}
