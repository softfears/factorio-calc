package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.gamedata.GameDataset;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Display panels in front of a finished factory, one for each belt and pipe that the player connects. It says which item
 * goes there and how much of it. The text above a panel is wider than a belt, so the panels of neighbouring belts stand at
 * different distances.
 */
final class Signs {

    /** Leaves a tile for the end of an underground belt, so the player can connect the belt without removing the panel. */
    private static final int NEAREST = 2;
    /** Tiles that the text above a panel takes. */
    private static final int TEXT_WIDTH = 4;
    /** Rows for a panel with its text. */
    private static final int TEXT_HEIGHT = 2;
    private static final int FARTHEST = 12;

    private Signs() {
    }

    static ConstructedFactory add(GameDataset dataset, ConstructedFactory factory) {
        Set<Tile> taken = new HashSet<>();
        factory.entities().forEach(e -> taken.addAll(new Area(e.left(), e.top(), e.width(), e.height()).tiles().toList()));
        List<PlacedEntity> entities = new ArrayList<>(factory.entities());
        for (Edge edge : Edge.values()) {
            boolean isUpright = edge == Edge.NORTH || edge == Edge.SOUTH;
            // Upright belts have their texts side by side, others one above another.
            int slots = isUpright ? TEXT_WIDTH : TEXT_HEIGHT;
            int step = isUpright ? TEXT_HEIGHT : TEXT_WIDTH;
            int slot = 0;
            int previous = Integer.MIN_VALUE / 2;
            for (Port port : factory.ports().stream().filter(p -> p.edge() == edge).sorted(Comparator.comparingInt(p -> along(p, isUpright))).toList()) {
                slot = along(port, isUpright) - previous < slots ? (slot + 1) % slots : 0;
                previous = along(port, isUpright);
                Tile tile = Stream.concat(Stream.of(NEAREST + slot * step), IntStream.rangeClosed(1, FARTHEST).boxed()).map(port::ahead)
                        .filter(t -> !taken.contains(t)).findFirst().orElse(null);
                if (tile != null) {
                    taken.add(tile);
                    boolean isFluid = dataset.item(port.itemId()).isFluid();
                    entities.add(new PlacedEntity(PlacedEntity.SIGN, tile.x(), tile.y(), 1, 1, Direction.NORTH, new PlacedEntity.Sign(port.itemId(), isFluid, text(port, isFluid))));
                }
            }
        }
        return factory.with(entities);
    }

    private static int along(Port port, boolean isUpright) {
        return isUpright ? port.x() : port.y();
    }

    /** The game shows the picture of the item instead of its tag. */
    private static String text(Port port, boolean isFluid) {
        double perMinute = port.perSecond() * 60;
        String amount = perMinute < 10 ? String.format(Locale.ROOT, "%.1f", perMinute).replace('.', ',') : String.valueOf((long) Math.ceil(perMinute - 1e-6));
        String what = (port.isInput() ? "Wejście" : "Wyjście") + " [" + (isFluid ? "fluid" : "item") + "=" + port.itemId() + "]";
        return port.perSecond() == 0 ? what : what + " " + amount + "/min";
    }
}
