package com.factorioplanner.blueprint;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.PlacedEntity;
import com.factorioplanner.gamedata.GameDataset;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Structural checks on the final, transformed factory, before encoding any pages. */
final class BlueprintPreflight {
    private BlueprintPreflight() {
    }

    private record Point(int x, int y) {
    }

    static void check(GameDataset dataset, ConstructedFactory factory, List<PlacedEntity> written) {
        int size = factory.entities().size();
        if (factory.copies() < 1) throw invalid("Nieprawidłowa liczba kopii.");
        factory.wires().forEach(w -> endpoints(w.from(), w.to(), size));
        factory.signalWires().forEach(w -> endpoints(w.from(), w.to(), size));
        if (factory.ports().isEmpty()) return;

        Map<Point, Port> missing = new HashMap<>();
        for (Port port : factory.ports()) {
            Point point = new Point(port.x(), port.y());
            // A starter port (for example Kovarex) can legitimately have no ongoing demand.
            if (port.edge() == null || !Double.isFinite(port.perSecond()) || port.perSecond() < 0
                    || missing.putIfAbsent(point, port) != null) {
                throw invalid("Nieprawidłowy lub powtórzony port " + port.itemId() + " (" + port.x() + ", " + port.y() + ").");
            }
        }
        Set<String> belts = new HashSet<>();
        dataset.content().belts().forEach(b -> {
            belts.add(b.id());
            belts.add(b.undergroundId());
            belts.add(b.splitterId());
        });
        // Only index requested coordinates. Rails and rolling stock can overlap by design.
        for (PlacedEntity entity : written) {
            boolean fluid = entity.name().equals("pipe") || entity.name().equals("pipe-to-ground");
            if (!fluid && !belts.contains(entity.name())) continue;
            for (int dx = 0; dx < entity.width(); dx++) {
                for (int dy = 0; dy < entity.height(); dy++) {
                    Point point = new Point(entity.left() + dx, entity.top() + dy);
                    Port port = missing.get(point);
                    if (port != null && dataset.item(port.itemId()).isFluid() == fluid) missing.remove(point);
                }
            }
            if (missing.isEmpty()) return;
        }
        for (Port port : factory.ports()) {
            if (missing.containsKey(new Point(port.x(), port.y()))) {
                throw invalid("Brak taśmy lub rury dla " + port.itemId() + " (" + port.x() + ", " + port.y() + ").");
            }
        }
    }

    private static void endpoints(int from, int to, int size) {
        if (from < 0 || from >= size || to < 0 || to >= size) throw invalid("Przewód wskazuje nieistniejący budynek.");
    }

    private static InvalidRequestException invalid(String reason) {
        return new InvalidRequestException("Nie można wyeksportować blueprintu. " + reason, List.of());
    }
}
