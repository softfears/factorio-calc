package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/** A production area beside the main bus: machines that hand items to each other without using the bus. */
final class BusModule {

    final List<RowTask> tasks;
    /** The streams of these machines alone, so what comes from the bus counts as supplied. */
    final List<ItemNet> nets;
    CompactBuilder.Result result;

    BusModule(List<RowTask> tasks, List<ItemNet> nets) {
        this.tasks = tasks;
        this.nets = nets;
    }

    /** Equal keys mean equal areas. */
    String key() {
        return tasks.stream().map(t -> t.nodeId() + "*" + t.machines()).collect(Collectors.joining("\n")) + "\n\n"
                + nets.stream().filter(n -> n.isSupplied || n.isDelivered).map(n -> n.item).sorted().collect(Collectors.joining("\n"));
    }

    boolean makes(ItemNet net) {
        return local(net).isDelivered;
    }

    boolean uses(ItemNet net) {
        return local(net).isSupplied;
    }

    boolean touches(ItemNet net) {
        return tasks.stream().anyMatch(t -> net.producers.contains(t.nodeId()) || net.consumers.contains(t.nodeId()));
    }

    ItemNet local(ItemNet net) {
        return nets.stream().filter(n -> n.item.equals(net.item) && isPart(n, net)).findFirst().orElse(NONE);
    }

    private static final ItemNet NONE = new ItemNet("");

    private static boolean isPart(ItemNet local, ItemNet whole) {
        return whole.producers.containsAll(local.producers) && whole.consumers.containsAll(local.consumers);
    }

    /** From west to east. */
    List<Port> ports(boolean isInput) {
        List<Port> ports = new ArrayList<>(result.ports().stream().filter(p -> p.isInput() == isInput).toList());
        ports.sort(Comparator.comparingInt(Port::x));
        return ports;
    }
}
