package com.factorioplanner.construction;

import com.factorioplanner.common.MessageNumbers;
import com.factorioplanner.factory.LayoutAnalysis;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.MachineSetup;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** Tells the player what will not work as planned after pasting. */
final class BuildWarnings {

    private static final double NEARLY = 0.999;

    private final GameDataset dataset;
    private final List<MachineRow> rows;
    private final List<ItemNet> nets;
    private final TrackPlanner tracks;
    private final List<String> warnings = new ArrayList<>();

    BuildWarnings(GameDataset dataset, List<MachineRow> rows, List<ItemNet> nets, TrackPlanner tracks) {
        this.dataset = dataset;
        this.rows = rows;
        this.nets = nets;
        this.tracks = tracks;
    }

    List<String> list(LayoutAnalysis analysis) {
        if (analysis.targets().stream().anyMatch(t -> t.delivered() < t.demanded() * NEARLY)) {
            warnings.add("Narysowana fabryka nie osiąga wszystkich celów, więc blueprint też ich nie osiągnie. Najpierw użyj „Optymalizuj”.");
        }
        add("Podajniki lub taśmy przy maszynach nie nadążą za planem. Pomogą szybsze taśmy albo badania podajników w Ustawieniach",
                rows.stream().filter(r -> share(r) < NEARLY).map(r -> name(r) + " (" + MessageNumbers.percent(share(r)) + ")"));
        add("Maszyny wytwarzają mniej, niż potrzebują odbiorcy", items(n -> n.belt != null && !n.isSupplied
                && n.tracks.stream().mapToDouble(t -> t.demand).sum() > n.tracks.stream().mapToDouble(t -> t.supply).sum() / NEARLY));
        add("Obieg zamknięty. Na start wrzuć trochę tych przedmiotów na taśmę lub do maszyn", items(n -> n.belt != null && tracks.isLoop(n)));
        add("Beaconów nie ma w blueprincie, więc te maszyny będą wolniejsze niż w planie", names(r -> !setup(r).beacons().isEmpty()));
        add("Lepsza jakość trafi na tę samą taśmę co zwykła. Oddziel ją rozdzielaczem z filtrem",
                names(r -> r.task.process().performance().qualityChance() > 0));
        add("Te przedmioty się psują, a blueprint nie usuwa zepsutych z taśm. Dodaj ich odbiór",
                items(n -> dataset.item(n.item).spoilSeconds() != null));
        return warnings;
    }

    private void add(String message, Stream<String> names) {
        Collection<String> distinct = names.distinct().toList();
        if (!distinct.isEmpty()) {
            warnings.add(message + ": " + String.join(", ", distinct) + ".");
        }
    }

    private Stream<String> names(Predicate<MachineRow> filter) {
        return rows.stream().filter(filter).map(BuildWarnings::name);
    }

    private Stream<String> items(Predicate<ItemNet> filter) {
        return nets.stream().filter(filter).map(n -> dataset.item(n.item).name());
    }

    private static String name(MachineRow row) {
        return row.task.process().recipe().name();
    }

    private static MachineSetup setup(MachineRow row) {
        return row.task.process().performance().setup();
    }

    /** Part of the planned rate that the row can keep up with. */
    private static double share(MachineRow row) {
        double share = row.design().inserterShare();
        for (RowBelt belt : row.design().belts()) {
            for (String item : belt.items()) {
                share = Math.min(share, belt.itemLimit() / (row.task.fullRate(item, belt.isOutput()) * row.machines));
            }
        }
        return Math.min(1, share / row.task.utilization());
    }
}
