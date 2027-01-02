package com.factorioplanner.construction;

import com.factorioplanner.common.MessageNumbers;
import com.factorioplanner.factory.LayoutAnalysis;
import com.factorioplanner.gamedata.GameDataset;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Tells the player what will not work as planned after pasting. */
final class BuildWarnings {

    private static final double NEARLY = 0.999;

    /**
     * @param share      part of their full speed that machines standing together can reach
     * @param hasBeacons whether their beacons are in the blueprint
     */
    record Station(RowTask task, double share, boolean hasBeacons) {

        Station(RowTask task, double share) {
            this(task, share, false);
        }

        double plannedShare() {
            return Math.min(1, share / task.utilization());
        }
    }

    private final GameDataset dataset;
    private final List<Station> stations;
    private final List<ItemNet> nets;
    private final Set<ItemNet> scarce;
    private final List<String> warnings = new ArrayList<>();

    /** @param scarce items that the machines in the blueprint make less of than they use */
    BuildWarnings(GameDataset dataset, List<Station> stations, List<ItemNet> nets, Set<ItemNet> scarce) {
        this.dataset = dataset;
        this.stations = stations;
        this.nets = nets;
        this.scarce = scarce;
    }

    static List<Station> stations(List<MachineRow> rows) {
        return rows.stream().map(r -> new Station(r.task, share(r))).toList();
    }

    static Set<ItemNet> scarce(List<ItemNet> nets) {
        return nets.stream().filter(n -> n.belt != null && !n.isSupplied
                && n.tracks.stream().mapToDouble(t -> t.demand).sum() > n.tracks.stream().mapToDouble(t -> t.supply).sum() / NEARLY).collect(Collectors.toSet());
    }

    List<String> list(LayoutAnalysis analysis) {
        if (analysis.targets().stream().anyMatch(t -> t.delivered() < t.demanded() * NEARLY)) {
            warnings.add("Narysowana fabryka nie osiąga wszystkich celów, więc blueprint też ich nie osiągnie. Najpierw użyj „Dopasuj ilości”.");
        }
        return listSupplies();
    }

    /** Without what concerns the whole drawing. */
    List<String> listSupplies() {
        add("Podajniki lub taśmy przy maszynach nie nadążą za planem. Pomogą szybsze taśmy albo badania podajników w Ustawieniach",
                stations.stream().filter(this::isSlow).map(s -> name(s) + " (" + MessageNumbers.percent(s.plannedShare()) + ")"));
        add("Maszyny wytwarzają mniej, niż potrzebują odbiorcy", items(scarce::contains));
        add("Obieg zamknięty. Na start wrzuć trochę tych przedmiotów na taśmę lub do maszyn", items(n -> n.belt != null && !n.isSupplied && isLoop(n)));
        add("Brakuje miejsca lub zasilania dla części beaconów. Wydajność może odbiegać od planu", stations.stream().filter(s -> !s.hasBeacons()
                && !s.task().process().performance().setup().beacons().isEmpty()).map(BuildWarnings::name));
        add("Na taśmach wewnętrznych poziomy jakości są wymieszane. Sprawdź odbiór przy maszynach i na wyjściach bez sortownika",
                names(t -> t.process().performance().qualityChance() > 0));
        add("Te przedmioty się psują, a blueprint nie usuwa zepsutych z taśm. Dodaj ich odbiór",
                items(n -> dataset.item(n.item).spoilSeconds() != null));
        return warnings;
    }

    private boolean isSlow(Station station) {
        boolean isNonstop = nets.stream().anyMatch(n -> n.isNonstop(station.task().nodeId()));
        return station.share() * (isNonstop ? DesignedPace.FASTEST_INSERTERS : 1) < station.task().utilization() * NEARLY;
    }

    private void add(String message, Stream<String> names) {
        Collection<String> distinct = names.distinct().toList();
        if (!distinct.isEmpty()) {
            warnings.add(message + ": " + String.join(", ", distinct) + ".");
        }
    }

    private Stream<String> names(Predicate<RowTask> filter) {
        return stations.stream().filter(s -> filter.test(s.task())).map(BuildWarnings::name);
    }

    private Stream<String> items(Predicate<ItemNet> filter) {
        return nets.stream().filter(filter).map(n -> dataset.item(n.item).name());
    }

    private static String name(Station station) {
        return station.task().process().recipe().name();
    }

    /** Whether machines need the item to make the item again. */
    private boolean isLoop(ItemNet net) {
        Set<String> reached = new HashSet<>(net.consumers);
        while (reached.addAll(nets.stream().filter(n -> n.producers.stream().anyMatch(reached::contains))
                .flatMap(n -> n.consumers.stream()).toList())) {
            // Follows the items from machine to machine until nothing new comes up.
        }
        return net.producers.stream().anyMatch(reached::contains);
    }

    /** Part of the full speed that the belts and inserters of a row allow. */
    private static double share(MachineRow row) {
        double share = row.design().inserterShare();
        for (RowBelt belt : row.design().belts()) {
            for (String item : belt.items()) {
                share = Math.min(share, belt.itemLimit() / (row.task.fullRate(item, belt.isOutput()) * row.machines));
            }
        }
        return share;
    }
}
