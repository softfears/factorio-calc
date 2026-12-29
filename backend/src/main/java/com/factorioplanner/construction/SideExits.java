package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Belts and pipes that lead the northern ends of a factory out to its sides, for when something else stands to the north of it.
 * The western half goes west and the eastern half east. The outermost turns first, so nothing ever crosses.
 */
final class SideExits {

    private final GameDataset dataset;
    private final BuildingSite site;

    SideExits(GameDataset dataset, BuildingSite site) {
        this.dataset = dataset;
        this.site = site;
    }

    /**
     * @param west column in which the belts end in the west
     * @param east the same in the east
     * @return the ends that the player connects
     */
    List<Port> build(List<Port> ports, int west, int east) {
        List<Port> open = new ArrayList<>(ports.stream().filter(p -> p.edge() != Edge.NORTH).toList());
        List<Port> led = ports.stream().filter(p -> p.edge() == Edge.NORTH).sorted(Comparator.comparingInt(Port::x)).toList();
        int nearest = Area.around(site.entities()).y() - 1;
        int half = led.size() / 2;
        open.addAll(lead(led.subList(0, half), Direction.WEST, west, nearest));
        open.addAll(lead(led.subList(half, led.size()).reversed(), Direction.EAST, east, nearest));
        return open;
    }

    /** @param ports from the outermost */
    private List<Port> lead(List<Port> ports, Direction outwards, int end, int nearest) {
        List<Port> ends = new ArrayList<>();
        int row = nearest;
        boolean wasFluid = false;
        for (Port port : ports) {
            boolean isFluid = dataset.item(port.itemId()).isFluid();
            if (isFluid && wasFluid) {
                // Pipes side by side would mix.
                row--;
            }
            if (isFluid) {
                pipe(port, outwards, end, row);
            } else {
                belt(port, outwards, end, row);
            }
            ends.add(new Port(port.itemId(), port.isInput(), port.perSecond(), end, row, outwards == Direction.WEST ? Edge.WEST : Edge.EAST));
            wasFluid = isFluid;
            row--;
        }
        return ends;
    }

    private void belt(Port port, Direction outwards, int end, int row) {
        Belt belt = beltAt(dataset, site, port);
        for (int y = port.y() - 1; y > row; y--) {
            site.beltTile(belt, new Tile(port.x(), y), port.isInput() ? Direction.SOUTH : Direction.NORTH);
        }
        site.beltTile(belt, new Tile(port.x(), row), port.isInput() ? Direction.SOUTH : outwards);
        for (int x = port.x(); x != end; ) {
            x += outwards.dx;
            site.beltTile(belt, new Tile(x, row), port.isInput() ? outwards.opposite() : outwards);
        }
    }

    private void pipe(Port port, Direction outwards, int end, int row) {
        int reach = dataset.content().pipeline().undergroundDistance();
        for (int y = port.y() - 1; y > row; ) {
            int last = Math.max(row + 1, y - reach);
            if (last == row + 2) {
                // One tile left alone would need an open pipe, which joins its neighbours.
                last++;
            }
            if (last < y) {
                site.undergroundPipe(new Tile(port.x(), y), new Tile(port.x(), last));
            } else {
                last = y;
                site.pipe(new Tile(port.x(), y));
            }
            y = last - 1;
        }
        for (int x = port.x(); ; x += outwards.dx) {
            site.pipe(new Tile(x, row));
            if (x == end) {
                break;
            }
        }
    }

    /** The belt at one end of a factory. */
    static Belt beltAt(GameDataset dataset, BuildingSite site, Port port) {
        String name = site.at(new Tile(port.x(), port.y())).orElseThrow().name();
        return dataset.content().belts().stream().filter(b -> name.equals(b.id()) || name.equals(b.undergroundId()) || name.equals(b.splitterId())).findFirst().orElseThrow();
    }
}
