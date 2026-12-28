package com.factorioplanner.world;

import com.factorioplanner.world.SurfaceState.Worker;
import com.factorioplanner.world.WorldCensus.Place;
import com.factorioplanner.world.WorldReview.OreField;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Joins drills standing close together into ore fields and says how long each will last. */
final class OreFields {

    /** Drills of one field stand no further apart than this many tiles. */
    private static final int CLOSE = 12;

    private record Cell(String recipe, int x, int y) {
    }

    private OreFields() {
    }

    static List<OreField> find(SurfaceState state, double hours) {
        Map<Cell, List<Worker>> open = new HashMap<>();
        for (Worker worker : state.workers) {
            if (worker.seen().type().equals("mining-drill") && worker.recipe() != null) {
                open.computeIfAbsent(cell(worker), c -> new ArrayList<>()).add(worker);
            }
        }
        List<OreField> fields = new ArrayList<>();
        while (!open.isEmpty()) {
            Cell first = open.keySet().iterator().next();
            Deque<Cell> next = new ArrayDeque<>(List.of(first));
            List<Worker> drills = new ArrayList<>(open.remove(first));
            while (!next.isEmpty()) {
                Cell at = next.poll();
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        Cell near = new Cell(at.recipe(), at.x() + dx, at.y() + dy);
                        List<Worker> more = open.remove(near);
                        if (more != null) {
                            drills.addAll(more);
                            next.add(near);
                        }
                    }
                }
            }
            fields.add(field(drills, hours));
        }
        return fields.stream().sorted(Comparator.comparing((OreField f) -> f.hoursLeft() == null ? Double.MAX_VALUE : f.hoursLeft())
                .thenComparing(OreField::recipeId).thenComparingDouble(OreField::left)).toList();
    }

    private static Cell cell(Worker worker) {
        return new Cell(worker.seen().recipe(), (int) Math.floor(worker.seen().centreX() / CLOSE), (int) Math.floor(worker.seen().centreY() / CLOSE));
    }

    private static OreField field(List<Worker> drills, double hours) {
        double left = drills.stream().mapToDouble(w -> w.seen().oreLeft()).sum();
        double mined = drills.stream().mapToDouble(w -> w.seen().oreMined()).sum();
        boolean infinite = drills.stream().anyMatch(w -> w.seen().infinite());
        Place place = new Place(drills.stream().mapToDouble(w -> w.seen().centreX()).average().orElse(0),
                drills.stream().mapToDouble(w -> w.seen().centreY()).average().orElse(0));
        return new OreField(drills.getFirst().seen().recipe(), drills.size(), left, hours <= 0 ? 0 : mined / hours / 60,
                infinite || mined <= 0 || hours <= 0 ? null : left / (mined / hours),
                infinite ? drills.stream().mapToDouble(w -> w.seen().yield()).average().orElse(0) : null, place);
    }
}
