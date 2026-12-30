package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Machines in rows with room between them, in which every belt is sure to find its place. For when they cannot be packed tightly. */
final class RoomyLayout {

    private static final int EDGE = 4;

    private final RowDesigner designer;
    private final Pole pole;
    private final int pipeReach;

    RoomyLayout(RowDesigner designer, Pole pole, int pipeReach) {
        this.designer = designer;
        this.pole = pole;
        this.pipeReach = pipeReach;
    }

    CompactBuilder.Result build(BuildTask task) {
        List<MachineRow> rows = new RowPlanner(task.tasks(), task.nets()).rows(designer);
        List<ItemNet> solids = task.nets().stream().filter(n -> n.belt != null).toList();
        TrackPlanner tracks = new TrackPlanner(rows, designer);
        tracks.plan(solids);

        BuildingSite site = new BuildingSite();
        Map<ItemNet, Integer> bands = placeRows(rows, solids, tracks);
        int north = Math.min(rows.getFirst().top() + rows.getFirst().design().top(),
                Math.min(rows.getFirst().entries().min().orElse(0), bands.values().stream().min(Comparator.naturalOrder()).orElse(0))) - EDGE;
        int south = Math.max(rows.getLast().top() + rows.getLast().design().bottom(), lastEntry(rows)) + EDGE;

        RowBuilder builder = new RowBuilder(site, pole);
        rows.forEach(builder::build);
        BeltChannel belts = new BeltChannel(site, north, south, bands);
        solids.forEach(n -> belts.add(n, tracks.isLoop(n)));
        belts.assignColumns();
        belts.build();
        int right = rows.stream().mapToInt(MachineRow::right).max().orElseThrow();
        PipeChannel pipes = new PipeChannel(site, right + 2, north, south, pipeReach);
        task.nets().stream().filter(n -> n.belt == null).forEach(n -> pipes.add(n, rows));
        pipes.build();
        PowerGrid power = new PowerGrid(site, pole);
        power.connectRows(rows);

        List<Port> ports = new ArrayList<>(belts.ports());
        ports.addAll(pipes.ports());
        return new CompactBuilder.Result(site, ports, BuildWarnings.stations(rows), BuildWarnings.scarce(task.nets()));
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
}
