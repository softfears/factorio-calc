package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Furnaces that together fill one belt: ore comes from the west and plates leave to the east. Where the furnaces need
 * plates themselves, as for steel, the ones that make those stand in front.
 */
final class SmeltingLine {

    /** Free columns between furnaces for ore and those behind them, where the belt from one to the other can turn. */
    private static final int BETWEEN = 1;

    /** Where ore or fuel comes in. */
    record Entry(Port port, Belt belt) {
    }

    /**
     * How one kind of furnaces stands, and how many a belt can serve.
     *
     * @param task working without a break
     */
    record Plan(RowTask task, BlockDesign design, int most) {

        /** @return {@code null} when the machines need pipes or more belts than one for the ore and one for the plates */
        static Plan create(RowTask planned, RowDesigner designer) {
            RowTask task = planned.part(planned.nodeId(), planned.machines(), 1);
            if (!task.fluids().isEmpty() || task.outputs().size() != 1 || task.inputs().isEmpty() || task.inputs().size() > 2) {
                return null;
            }
            return designer.compactDesigns(task).stream().filter(d -> d.lines().size() == 2 && d.longestRow() > 0).findFirst()
                    .map(d -> new Plan(task, d, d.longestRow() * d.rows().size())).orElse(null);
        }

        String made() {
            return task.outputs().keySet().iterator().next();
        }

        /** Most plates that one side of their belt takes from these furnaces; more than the belt carries when they fill both sides. */
        double mostOnOneSide() {
            BlockDesign.Line plates = design.lines().stream().filter(BlockDesign.Line::isOutput).findFirst().orElseThrow();
            return plates.lanes().size() > 1 ? Double.MAX_VALUE : plates.belt().itemsPerSecond() / 2 * TrackPlanner.USABLE_SHARE;
        }

        /** Units per second of one furnace. */
        double speed() {
            return task.fullRate(made(), true) * Math.min(1, design.share());
        }
    }

    private final Block furnaces;
    /** In front of them; {@code null} without such furnaces. */
    private final Block first;
    private final List<Block.Lane> inputs = new ArrayList<>();
    final int height;
    final int width;
    /** Units per second that all furnaces make together. */
    final double perSecond;
    /** Whether the belt takes the plates over to its other side before it joins the ones of other lines. */
    boolean changesSides;

    /** @param before makes what these furnaces take; {@code null} when that comes from outside */
    SmeltingLine(Plan plan, int machines, Plan before, Pole pole) {
        furnaces = block(plan, machines, pole);
        perSecond = machines * plan.speed();
        if (before == null) {
            first = null;
            furnaces.left = furnaces.paddingWest();
        } else {
            double needed = machines * plan.task().fullRate(before.made(), false);
            first = block(before, Math.min(before.most(), (int) Math.ceil(needed / before.speed() - 1e-6)), pole);
            first.left = first.paddingWest();
            Block.Lane taking = lane(furnaces, false);
            Tile start = taking.start();
            furnaces.left = first.left + first.width + BETWEEN - start.x();
            // The plates come straight on, or from above when the other lane is for fuel.
            furnaces.top = lane(first, true).end().y() + (taking.line.isShared() ? 1 : 0) - start.y();
            int top = Math.min(0, furnaces.top);
            first.top -= top;
            furnaces.top -= top;
            inputs.add(lane(first, false));
        }
        inputs.add(lane(furnaces, false));
        int bottom = blocks().mapToInt(b -> b.top + b.height).max().orElseThrow();
        height = bottom + (first != null && lane(furnaces, false).line.isShared() ? 1 : 0);
        width = furnaces.left + furnaces.width;
    }

    private static Block block(Plan plan, int machines, Pole pole) {
        Block block = Block.of(plan.design(), machines, pole);
        block.lanes.forEach(l -> l.moveEast(true));
        return block;
    }

    private static Block.Lane lane(Block block, boolean isOutput) {
        return block.lanes.stream().filter(l -> l.line.isOutput() == isOutput).findFirst().orElseThrow();
    }

    private Stream<Block> blocks() {
        return Stream.of(first, furnaces).filter(b -> b != null);
    }

    Stream<BuildWarnings.Station> stations() {
        return blocks().flatMap(b -> b.stations().stream());
    }

    Belt belt() {
        return lane(furnaces, true).line.belt();
    }

    /** Last tile of the plates' belt beside the furnaces. */
    Tile exit() {
        return lane(furnaces, true).end();
    }

    void moveTo(int left, int top) {
        blocks().forEach(b -> {
            b.left += left;
            b.top += top;
        });
    }

    /** @param edge column where ore and fuel come in */
    List<Entry> build(BuildingSite site, int edge) {
        blocks().forEach(b -> b.build(site));
        List<Entry> entries = new ArrayList<>();
        int bottom = blocks().mapToInt(b -> b.top + b.height).max().orElseThrow();
        for (Block.Lane lane : inputs) {
            Belt belt = lane.line.belt();
            Tile start = lane.start();
            boolean isBehind = first != null && lane.block == furnaces;
            String handedOn = isBehind ? lane(first, true).line.items().getFirst() : null;
            if (handedOn != null) {
                Tile from = lane(first, true).end().next(Direction.EAST);
                if (lane.line.isShared()) {
                    turn(site, belt, from, new Tile(start.x(), from.y()), new Tile(start.x(), start.y() - 1));
                } else {
                    straight(site, belt, from, start.next(Direction.WEST), Direction.EAST);
                }
            }
            List<String> fromOutside = lane.line.items().stream().filter(i -> !i.equals(handedOn)).toList();
            for (int i = 0; i < fromOutside.size(); i++) {
                String item = fromOutside.get(i);
                Tile port;
                if (isBehind) {
                    port = new Tile(edge, bottom);
                    site.belt(belt, port, new Tile(start.x(), bottom), start.next(Direction.SOUTH));
                } else if (lane.line.isShared()) {
                    // Each item keeps to the side of the belt from which it comes.
                    Direction side = i == 0 ? Direction.NORTH : Direction.SOUTH;
                    Tile corner = start.next(side);
                    port = new Tile(edge, corner.y());
                    straight(site, belt, port, corner.next(Direction.WEST), Direction.EAST);
                    site.beltTile(belt, corner, side.opposite());
                } else {
                    port = new Tile(edge, start.y());
                    straight(site, belt, port, start.next(Direction.WEST), Direction.EAST);
                }
                entries.add(new Entry(new Port(item, true, lane.task.fullRate(item, false) * lane.machines, port.x(), port.y(), Edge.WEST), belt));
            }
        }
        return entries;
    }

    private static void turn(BuildingSite site, Belt belt, Tile from, Tile corner, Tile to) {
        straight(site, belt, from, corner.next(Direction.WEST), Direction.EAST);
        straight(site, belt, corner, to, Direction.SOUTH);
    }

    /** Nothing when the end lies before the start. */
    static void straight(BuildingSite site, Belt belt, Tile from, Tile to, Direction direction) {
        int length = (to.x() - from.x()) * direction.dx + (to.y() - from.y()) * direction.dy;
        Tile tile = from;
        for (int i = 0; i <= length; i++) {
            site.beltTile(belt, tile, direction);
            tile = tile.next(direction);
        }
    }
}
