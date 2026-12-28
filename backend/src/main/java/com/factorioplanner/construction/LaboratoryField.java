package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.LaboratoryBlock;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.production.LaboratoryPlace;
import com.factorioplanner.production.LaboratoryPlace.Side;

import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/**
 * Laboratories beside a finished factory. They are laid out on a site of their own, with the belts entering at the top from
 * the west, and then set down as one block where {@link PackRoute} leads the belts, turned over if need be.
 *
 * <p>How they stand among their belts is up to the {@link LaboratoryLayout}.
 */
final class LaboratoryField {

    /** A line above the laboratories: the belt, the other half of its splitters, and a free row for belts that dive. */
    static final int HEADER = 3;

    /** @param block where the laboratories and the factory without them stand */
    record Attached(CompactBuilder.Result factory, LaboratoryBlock block) {
    }

    private final LaboratoryLayout layout;
    private final Pole pole;
    private final Laboratories laboratories;

    private LaboratoryField(LaboratoryLayout layout, Pole pole, Laboratories laboratories) {
        this.layout = layout;
        this.pole = pole;
        this.laboratories = laboratories;
    }

    /**
     * @param beltOf belt of an item that leaves the factory, {@code null} for fluids
     * @return the factory with its laboratories, or {@code null} when these poles cannot power them
     */
    static Attached attach(GameDataset dataset, CompactBuilder.Result factory, Function<String, Belt> beltOf, Laboratories laboratories,
                           InserterChooser inserters, Pole pole, int pipeReach) {
        for (int room = 0; room <= LaboratoryLayout.mostRoom(laboratories); room++) {
            CompactBuilder.Result copy = new CompactBuilder.Result(factory.site().copy(), factory.ports(), factory.stations(), factory.scarce(), factory.packLines());
            Attached attached = attach(dataset, copy, beltOf, laboratories, inserters, pole, pipeReach, room);
            if (attached != null) {
                return attached;
            }
        }
        return null;
    }

    private static Attached attach(GameDataset dataset, CompactBuilder.Result factory, Function<String, Belt> beltOf, Laboratories laboratories,
                                   InserterChooser inserters, Pole pole, int pipeReach, int room) {
        LaboratoryPlace place = laboratories.place();
        Area area = Area.around(factory.site().entities());
        LaboratoryLayout layout = LaboratoryLayout.create(dataset, laboratories, inserters, pole, area.width(), room);
        Area size = new Area(0, 0, layout.width(), layout.height());
        Side side = PackRoute.side(place, area, size.width(), size.height());
        Area wanted = place.hasOwnPlace() ? size.at(area.x() + place.x(), area.y() + place.y()) : size;
        if (side != Side.LEFT) {
            return new LaboratoryField(layout, pole, laboratories).build(factory, beltOf, side, wanted, place.hasOwnPlace(), area, pipeReach);
        }
        Laboratories turned = laboratories.mirrored();
        Attached mirrored = new LaboratoryField(LaboratoryLayout.create(dataset, turned, inserters, pole, area.width(), room), pole, turned)
                .build(factory.mirrored(), beltOf, Side.RIGHT, wanted.mirrored(), place.hasOwnPlace(), area.mirrored(), pipeReach);
        return mirrored == null ? null : new Attached(mirrored.factory().mirrored(), mirrored.block().mirrored());
    }

    private Attached build(CompactBuilder.Result factory, Function<String, Belt> beltOf, Side side, Area wanted, boolean isMoved,
                           Area area, int pipeReach) {
        BuildingSite whole = factory.site();
        PackChannel channel = new PackChannel(whole, pipeReach);
        int row = channel.build(factory, laboratories, beltOf, side == Side.TOP);
        // The easternmost belt is the first one to turn, so the ones west of it pass below.
        List<PackLine> order = laboratories.lines().stream().sorted(Comparator.comparingInt((PackLine l) -> -channel.column(l))).toList();
        PackRoute route = PackRoute.find(side, wanted, isMoved, Area.around(whole.entities()),
                order.stream().map(l -> new Tile(channel.column(l), channel.firstRow(l))).toList(), row);
        for (int i = 0; i < order.size(); i++) {
            whole.belt(order.get(i).belt(), route.paths().get(i).stream().distinct().toArray(Tile[]::new));
        }

        layout.build(route.isReversed() ? order.reversed() : order);
        Area field = route.field();
        UnaryOperator<PlacedEntity> setDown = e -> e.flipped(route.isAcross(), route.isDown())
                .moved(route.isAcross() ? field.right() : field.x(), route.isDown() ? field.bottom() : field.y());
        layout.site().entities().forEach(e -> whole.add(setDown.apply(e)));
        if (!new FieldPoles(whole, pole).cover(layout.consumers().stream().map(setDown).toList()) || !new PowerGrid(whole, pole).connect()) {
            return null;
        }
        return new Attached(new CompactBuilder.Result(whole, channel.ports(), Stream.concat(factory.stations().stream(), layout.stations().stream()).toList(), factory.scarce()),
                new LaboratoryBlock(field, area));
    }
}
