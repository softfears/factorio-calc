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

    /** @return position of the first product that is on the list, or -1 */
    int rank(List<String> items) {
        return tasks.stream().flatMap(t -> t.outputs().keySet().stream()).mapToInt(items::indexOf).filter(i -> i >= 0).min().orElse(-1);
    }

    boolean touches(ItemNet net) {
        return tasks.stream().anyMatch(t -> net.producers.contains(t.nodeId()) || net.consumers.contains(t.nodeId()));
    }

    /** How many times more than planned the machines make or use when none of them stops. */
    double rush(ItemNet net, boolean isOutput) {
        double peak = tasks.stream().filter(t -> (isOutput ? net.producers : net.consumers).contains(t.nodeId())).mapToDouble(t -> t.peakRate(net.item, isOutput)).sum();
        double planned = tasks.stream().filter(t -> (isOutput ? net.producers : net.consumers).contains(t.nodeId())).mapToDouble(t -> PlanReader.rate(t, net.item, isOutput)).sum();
        return planned > 0 ? peak / planned : 1;
    }

    ItemNet local(ItemNet net) {
        return nets.stream().filter(n -> n.item.equals(net.item) && isPart(n, net)).findFirst().orElse(NONE);
    }

    private static final ItemNet NONE = new ItemNet("");

    private static boolean isPart(ItemNet local, ItemNet whole) {
        return whole.producers.containsAll(local.producers) && whole.consumers.containsAll(local.consumers);
    }

    /** Position of the end that is nearest to the bus, in the area's own coordinates. */
    int first(BusEdge edge) {
        return result.site().entities().stream().mapToInt(edge::position).min().orElseThrow();
    }

    /** Position of the farthest end. */
    int last(BusEdge edge) {
        return result.site().entities().stream().mapToInt(e -> edge.position(e) + e.width() - 1).max().orElseThrow();
    }

    int width() {
        BusEdge edge = new BusEdge(true, 0);
        return last(edge) - first(edge) + 1;
    }

    /** Row in which the inputs begin, or the machines when nothing comes in. */
    int firstRow() {
        return result.ports().stream().filter(Port::isInput).mapToInt(Port::y).min()
                .orElseGet(() -> result.site().entities().stream().mapToInt(PlacedEntity::top).min().orElseThrow());
    }

    /** Rows between the inputs and the first machine. */
    int entrance() {
        return result.site().entities().stream().filter(e -> e.details() instanceof PlacedEntity.MachineWork).mapToInt(PlacedEntity::top).min().orElse(firstRow()) - firstRow();
    }

    int height() {
        return result.site().entities().stream().mapToInt(e -> e.top() + e.height()).max().orElse(0)
                - result.site().entities().stream().mapToInt(PlacedEntity::top).min().orElse(0);
    }

    /** From west to east. */
    List<Port> ports(boolean isInput) {
        List<Port> ports = new ArrayList<>(result.ports().stream().filter(p -> p.isInput() == isInput).toList());
        ports.sort(Comparator.comparingInt(Port::x));
        return ports;
    }
}
