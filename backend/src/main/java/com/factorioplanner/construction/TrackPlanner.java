package com.factorioplanner.construction;

import com.factorioplanner.construction.ItemNet.Stop;
import com.factorioplanner.construction.ItemNet.Track;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Decides which rows share a vertical belt. Inserters fill only one lane, so two rows with outputs on opposite sides
 * make a full belt. When one belt is not enough, the next one takes what the users of the first leave.
 */
final class TrackPlanner {

    private static final double TOLERANCE = 1e-6;
    /** Inserters and splitters leave gaps, so a belt never gets completely full. */
    static final double USABLE_SHARE = 0.95;

    private final List<MachineRow> rows;
    private final RowDesigner designer;

    TrackPlanner(List<MachineRow> rows, RowDesigner designer) {
        this.rows = rows;
        this.designer = designer;
    }

    /** @param nets streams of solid items */
    void plan(List<ItemNet> nets) {
        for (MachineRow row : rows) {
            assignOutputs(row, nets.stream().filter(n -> n.producers.contains(row.task.nodeId()))
                    .collect(Collectors.toMap(n -> n.item, n -> n)));
        }
        for (ItemNet net : nets) {
            supplyFromOutside(net);
            assignUsers(net);
            deliver(net);
            linkOverflow(net);
            // Users may fit on fewer belts than the supply was divided into.
            net.tracks.removeIf(t -> t.sources.isEmpty() && t.users.isEmpty() && !t.overflows && !t.isDelivered);
        }
    }

    private static double capacity(ItemNet net) {
        return net.belt.itemsPerSecond() * USABLE_SHARE * (1 + TOLERANCE) / net.reserve;
    }

    // --- sources ---------------------------------------------------------------------------------

    private void assignOutputs(MachineRow row, Map<String, ItemNet> nets) {
        List<String> outputs = new ArrayList<>(row.task.outputs().keySet());
        RowSide side = outputs.isEmpty() ? RowSide.TOP : preferredSide(row, nets.get(outputs.getFirst()));
        row.setDesign(designer.design(row.task, side));
        for (String item : outputs) {
            ItemNet net = nets.get(item);
            int lane = row.design().belt(item, true).side().outputLane();
            double rate = row.plannedRate(item, true);
            Track track = net.tracks.stream().filter(t -> hasRoom(net, t, lane, rate)).findFirst().orElseGet(() -> addTrack(net));
            track.lanes[lane] += rate;
            track.supply += rate;
            track.sources.add(new Stop(row, true));
        }
    }

    private static RowSide preferredSide(MachineRow row, ItemNet net) {
        double rate = row.plannedRate(net.item, true);
        for (Track track : net.tracks) {
            for (RowSide side : RowSide.values()) {
                if (hasRoom(net, track, side.outputLane(), rate)) {
                    return side;
                }
            }
        }
        return RowSide.BOTTOM;
    }

    private static boolean hasRoom(ItemNet net, Track track, int lane, double rate) {
        return track.lanes[lane] + rate <= capacity(net) / 2;
    }

    private static Track addTrack(ItemNet net) {
        Track track = new Track();
        net.tracks.add(track);
        return track;
    }

    private static void supplyFromOutside(ItemNet net) {
        double missing = net.supply;
        if (!net.isSupplied || missing < TOLERANCE && !net.tracks.isEmpty()) {
            return;
        }
        if (!net.tracks.isEmpty()) {
            missing -= supply(net, net.tracks.getLast());
        }
        while (missing > TOLERANCE || net.tracks.isEmpty()) {
            missing -= supply(net, addTrack(net));
        }
    }

    /** A belt from outside is as full as the player can make it. */
    private static double supply(ItemNet net, Track track) {
        double room = Math.max(0, net.belt.itemsPerSecond() * USABLE_SHARE - track.supply);
        if (room > TOLERANCE) {
            track.isSupplied = true;
            track.supply += room;
        }
        return room;
    }

    // --- users -----------------------------------------------------------------------------------

    /** Every belt gets the largest users it can satisfy, and the rest of its items moves on to the next one. */
    private void assignUsers(ItemNet net) {
        List<MachineRow> waiting = new ArrayList<>(rows.stream().filter(r -> net.consumers.contains(r.task.nodeId()))
                .sorted(Comparator.comparingDouble((MachineRow r) -> r.plannedRate(net.item, false)).reversed()).toList());
        boolean isLoop = isLoop(net);
        double carried = 0;
        for (int i = 0; i < net.tracks.size() || !waiting.isEmpty(); i++) {
            if (i == net.tracks.size()) {
                Track added = new Track();
                if (net.isSupplied) {
                    supply(net, added);
                } else if (waiting.getLast().plannedRate(net.item, false) > carried + tolerance(net)) {
                    break;
                }
                net.tracks.add(added);
            }
            Track track = net.tracks.get(i);
            double available = Math.min(capacity(net), track.supply + (isLoop ? 0 : carried));
            for (MachineRow row : List.copyOf(waiting)) {
                double rate = row.plannedRate(net.item, false);
                if (rate <= available + tolerance(net)) {
                    assignUser(net, track, row);
                    waiting.remove(row);
                    available -= rate;
                }
            }
            carried = Math.max(0, available);
            if (net.isSupplied && track.users.isEmpty() && track.supply >= capacity(net) * 0.999) {
                break;
            }
        }
        // Not enough for everyone: the shortage is shared by the users of the fullest belts.
        waiting.forEach(row -> assignUser(net, net.tracks.stream().max(Comparator.comparingDouble(t -> t.supply - t.demand)).orElseThrow(), row));
    }

    private static double tolerance(ItemNet net) {
        return 1e-4 * net.belt.itemsPerSecond();
    }

    private static void assignUser(ItemNet net, Track track, MachineRow row) {
        track.demand += row.plannedRate(net.item, false);
        track.users.add(new Stop(row, false));
    }

    /** Whether some machines that use the item stand before some that make it. */
    boolean isLoop(ItemNet net) {
        int firstUser = Integer.MAX_VALUE;
        int lastSource = -1;
        for (int i = 0; i < rows.size(); i++) {
            String id = rows.get(i).task.nodeId();
            if (net.consumers.contains(id)) {
                firstUser = Math.min(firstUser, i);
            }
            if (net.producers.contains(id)) {
                lastSource = i;
            }
        }
        return firstUser <= lastSource;
    }

    private static int lastUsed(ItemNet net) {
        int last = 0;
        for (int i = 0; i < net.tracks.size(); i++) {
            if (!net.tracks.get(i).users.isEmpty()) {
                last = i;
            }
        }
        return last;
    }

    /** What leaves the blueprint comes from the last belts, after the machines inside have taken their part. */
    private static void deliver(ItemNet net) {
        if (net.isDelivered) {
            net.tracks.subList(lastUsed(net), net.tracks.size()).forEach(t -> t.isDelivered = true);
        }
    }

    private void linkOverflow(ItemNet net) {
        int last = lastUsed(net);
        if (last == 0 || isLoop(net)) {
            return;
        }
        int needing = 0;
        for (int i = 1; i <= last; i++) {
            Track track = net.tracks.get(i);
            if (track.supply < track.demand * (1 + TOLERANCE) || track.isDelivered && !track.isSupplied) {
                needing = i;
            }
        }
        net.tracks.subList(0, needing).forEach(t -> t.overflows = true);
    }
}
