package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.PlacedEntity.MachineWork;
import com.factorioplanner.construction.PlacedEntity.OfferChest;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.recipe.Product;
import com.factorioplanner.recipe.Recipe;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Chests with a little of everything that a finished factory makes or gets, from which robots take. A machine or a
 * few of each kind also fill a chest on free ground beside them. Once the chest is full, the factory works as if it were not there.
 */
final class ItemOffers {

    /** One place is a whole stack: enough for the workshop and the player, and quickly filled. */
    private static final int SLOTS = 1;
    /** How far from the edge of the factory a chest may stand beside an incoming belt. */
    private static final int LONGEST_WAY = 12;

    /** Items per second that all chests of a kind together should get, as long as the machines beside them make that much. */
    private static final double WANTED_RATE = 1;
    private static final int MOST_CHESTS = 4;

    /**
     * @param source the machine or the belt
     * @param rate   how much of the item comes there per second
     * @param away   from the source
     */
    private record Spot(PlacedEntity source, double rate, Tile inserter, Direction away) {

        Tile chest() {
            return inserter.next(away);
        }

        PlacedEntity arm() {
            // The game's direction of an inserter points to where it picks up.
            return PlacedEntity.small(DefenceRing.LOADER, inserter, away.opposite(), PlacedEntity.PLAIN);
        }
    }

    private final GameDataset dataset;
    private final BuildingSite site;
    private final Pole pole;
    private final List<PlacedEntity> poles;

    ItemOffers(GameDataset dataset, BuildingSite site, Pole pole) {
        this.dataset = dataset;
        this.site = site;
        this.pole = pole;
        this.poles = site.entities().stream().filter(e -> e.name().equals(pole.id())).toList();
    }

    /** @return items that the chests have; without those for which there is no room */
    List<String> build(List<Port> ports) {
        Area factory = Area.around(site.entities());
        site.reserve(ports.stream().flatMap(p -> p.wayOut(Math.max(factory.width(), factory.height()))).toList());
        site.reserveRooms();
        Map<String, List<Spot>> spots = new LinkedHashMap<>();
        for (PlacedEntity entity : site.entities()) {
            if (entity.details() instanceof MachineWork work) {
                Recipe recipe = dataset.recipe(work.recipeId());
                product(recipe).ifPresent(item -> spots.computeIfAbsent(item, i -> new ArrayList<>()).addAll(around(entity, rate(recipe, item, entity))));
            }
        }
        ports.stream().filter(p -> p.isInput() && isKept(p.itemId())).forEach(p -> spots.computeIfAbsent(p.itemId(), i -> new ArrayList<>()).addAll(beside(p)));

        List<String> offers = new ArrayList<>();
        List<PlacedEntity> arms = new ArrayList<>();
        spots.forEach((item, places) -> {
            List<Spot> chosen = choose(places);
            chosen.forEach(spot -> arms.add(spot.arm()));
            if (!chosen.isEmpty()) {
                offers.add(item);
            }
        });
        boolean isPowered = new PowerGrid(site, pole).supply(arms);
        site.releaseReserved();
        if (!isPowered) {
            throw FactoryBuilder.invalid("Wybrane słupy nie dosięgną podajników przy skrzyniach dla robotów. Wybierz średnie słupy albo stacje.");
        }
        return offers;
    }

    /** With several products the chest would fill up with one of them. */
    private Optional<String> product(Recipe recipe) {
        List<String> solids = recipe.products().stream().map(Product::item).filter(this::isKept).toList();
        return solids.size() == 1 && recipe.products().stream().filter(p -> !dataset.item(p.item()).isFluid()).count() == 1 ? Optional.of(solids.getFirst())
                : Optional.empty();
    }

    /** What spoils would only rot in a chest. */
    private boolean isKept(String itemId) {
        return !dataset.item(itemId).isFluid() && dataset.item(itemId).spoilSeconds() == null;
    }

    private double rate(Recipe recipe, String item, PlacedEntity machine) {
        double amount = recipe.products().stream().filter(p -> p.item().equals(item)).mapToDouble(Product::amount).sum();
        return amount * dataset.machine(machine.name()).speed() / recipe.seconds();
    }

    private static List<Spot> around(PlacedEntity machine, double rate) {
        return Stream.concat(
                IntStream.range(machine.left(), machine.left() + machine.width()).boxed().flatMap(x -> Stream.of(
                        new Spot(machine, rate, new Tile(x, machine.top() - 1), Direction.NORTH), new Spot(machine, rate, new Tile(x, machine.top() + machine.height()), Direction.SOUTH))),
                IntStream.range(machine.top(), machine.top() + machine.height()).boxed().flatMap(y -> Stream.of(
                        new Spot(machine, rate, new Tile(machine.left() - 1, y), Direction.WEST), new Spot(machine, rate, new Tile(machine.left() + machine.width(), y), Direction.EAST)))).toList();
    }

    /** Along the belt as far as it runs straight on, but not at its very end, where the player continues it. */
    private List<Spot> beside(Port port) {
        Direction inward = Direction.values()[port.edge().ordinal()].opposite();
        List<Spot> spots = new ArrayList<>();
        Tile tile = new Tile(port.x(), port.y()).next(inward);
        for (int i = 0; i < LONGEST_WAY && isBelt(tile, inward); i++) {
            PlacedEntity belt = site.at(tile).orElseThrow();
            for (Direction away : List.of(inward.turned(1), inward.turned(3))) {
                spots.add(new Spot(belt, WANTED_RATE, tile.next(away), away));
            }
            tile = tile.next(inward);
        }
        return spots;
    }

    private boolean isBelt(Tile tile, Direction direction) {
        return site.at(tile).filter(e -> dataset.findBelt(e.name()).isPresent() && e.direction() == direction).isPresent();
    }

    /** Builds chests where there is power already, or else where a pole fits, each at another machine. */
    private List<Spot> choose(List<Spot> spots) {
        List<Spot> chosen = new ArrayList<>();
        Predicate<Spot> isPowered = s -> poles.stream().anyMatch(p -> pole.powers(new Tile(p.left(), p.top()), s.arm()));
        while (chosen.size() < MOST_CHESTS && chosen.stream().mapToDouble(Spot::rate).sum() < WANTED_RATE) {
            List<Spot> free = spots.stream().filter(s -> chosen.stream().noneMatch(c -> c.source() == s.source())
                    && site.isFree(s.inserter()) && site.isFree(s.chest())).toList();
            Optional<Spot> spot = free.stream().filter(isPowered).findFirst().or(() -> free.stream().filter(this::takesPole).findFirst());
            if (spot.isEmpty()) {
                break;
            }
            site.add(spot.get().arm());
            site.add(LogisticChests.offering(dataset), spot.get().chest(), Direction.NORTH, new OfferChest(SLOTS));
            chosen.add(spot.get());
        }
        return chosen;
    }

    private boolean takesPole(Spot spot) {
        Tile at = spot.inserter();
        return IntStream.rangeClosed(at.x() - pole.size(), at.x() + 1).boxed()
                .flatMap(x -> IntStream.rangeClosed(at.y() - pole.size(), at.y() + 1).mapToObj(y -> new Tile(x, y)))
                .map(t -> pole.at(t).tiles()).anyMatch(tiles -> !tiles.contains(at) && !tiles.contains(spot.chest()) && tiles.stream().allMatch(site::isFree));
    }
}
