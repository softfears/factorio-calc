package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.PlacedEntity.StockChest;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.production.ProductionTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;

/**
 * Chests at the ends of the outgoing belts, for products that the player comes to collect. A chest takes only as many
 * stacks as the player wants to have in stock. Then the belt fills up, and the machines stop using ingredients.
 */
final class StockChests {

    /** The cheapest one that holds enough. */
    private static final String CHEST = "iron-chest";
    private static final int CHEST_SLOTS = 32;
    /** Tiles in front of other belts that stay free. */
    private static final int WAY_OUT = 12;
    /** Tiles by which a belt may go on between its chests. */
    private static final int LONGEST_END = 9;
    private static final int MOST_CHESTS = 8;

    private final GameDataset dataset;
    private final BuildingSite site;
    private final Pole pole;
    private final InserterChooser inserters;

    StockChests(GameDataset dataset, BuildingSite site, Pole pole, InserterChooser inserters) {
        this.dataset = dataset;
        this.site = site;
        this.pole = pole;
        this.inserters = inserters;
    }

    /** @return the ends that the player still connects */
    List<Port> build(List<Port> ports, List<ProductionTarget> targets, List<String> warnings) {
        Map<String, Integer> stocks = new LinkedHashMap<>();
        targets.stream().filter(t -> t.stock() != null).forEach(t -> stocks.put(t.itemId(), t.stock()));
        List<Port> open = new ArrayList<>(ports);
        List<End> ends = new ArrayList<>();
        for (Port port : ports) {
            Integer stock = port.isInput() || dataset.item(port.itemId()).isFluid() ? null : stocks.get(port.itemId());
            if (stock != null && site.isFree(port.ahead(1)) && site.isFree(port.ahead(2))) {
                int belts = (int) ports.stream().filter(p -> !p.isInput() && p.itemId().equals(port.itemId())).count();
                ends.add(end(port, Math.ceilDiv(stock, belts)));
                open.remove(port);
            }
        }
        // Where one chest is enough, the land behind it is free for the chests of the belts beside it.
        ends.sort(Comparator.comparingInt(End::count));
        List<PlacedEntity> arms = new ArrayList<>();
        List<Tile> openWays = open.stream().flatMap(p -> p.wayOut(WAY_OUT)).toList();
        for (int i = 0; i < ends.size(); i++) {
            End end = ends.get(i);
            // Neither the belts that the player continues nor those that still wait for their chests may be blocked.
            site.reserve(openWays);
            site.reserve(ends.subList(i + 1, ends.size()).stream().flatMap(e -> IntStream.rangeClosed(1, WAY_OUT).mapToObj(e.port()::ahead)).toList());
            arms.addAll(place(end, warnings));
            site.releaseReserved();
        }
        site.reserve(openWays);
        boolean isPowered = new PowerGrid(site, pole).supply(arms);
        site.releaseReserved();
        if (!isPowered) {
            throw FactoryBuilder.invalid("Wybrane słupy nie dosięgną podajników przy skrzyniach na gotowe części. Wybierz średnie słupy albo stacje.");
        }
        return open;
    }

    /**
     * @param inserter for all chests
     * @param count    how many inserters keep up with the belt
     */
    private record End(Port port, int stock, String inserter, int count) {
    }

    /** An inserter and its chest at a tile of the belt. @param side 0 for behind its end */
    private record Spot(int row, int side) {

        Tile arm(Port port) {
            return side == 0 ? port.ahead(row + 1) : port.beside(row, side);
        }

        Tile chest(Port port) {
            return side == 0 ? port.ahead(row + 2) : port.beside(row, 2 * side);
        }

        Direction towardsBelt(Port port) {
            return arm(port).towards(port.ahead(row));
        }
    }

    private End end(Port port, int stock) {
        // The slowest inserter that is enough alone, or the fastest one that the player has.
        InserterChooser.Choice best = inserters.choose(port.perSecond(), 0, 1, false);
        return new End(port, stock, best.near().id(), Math.min(MOST_CHESTS, (int) Math.ceil(1 / best.share() - 1e-9)));
    }

    /** One chest behind the end of the belt. If a single inserter is too slow, the belt goes on between more chests. */
    private List<PlacedEntity> place(End end, List<String> warnings) {
        Port port = end.port();
        List<Spot> spots = spots(end);
        int length = spots.stream().mapToInt(Spot::row).max().orElse(0);
        if (length > 0) {
            PlacedEntity last = site.at(new Tile(port.x(), port.y())).orElseThrow();
            for (int row = 1; row <= length; row++) {
                site.beltTile(belt(last), port.ahead(row), Direction.values()[port.edge().ordinal()]);
            }
        }
        List<PlacedEntity> arms = new ArrayList<>();
        int perChest = Math.ceilDiv(end.stock(), spots.size());
        for (Spot spot : spots) {
            // The game's direction of an inserter points to where it picks up.
            PlacedEntity arm = PlacedEntity.small(end.inserter(), spot.arm(port), spot.towardsBelt(port), PlacedEntity.PLAIN);
            site.add(arm);
            arms.add(arm);
            addChest(port.itemId(), spot.chest(port), perChest, warnings);
        }
        if (inserters.choose(port.perSecond(), 0, spots.size(), false).share() < 1) {
            warnings.add(dataset.item(port.itemId()).name() + ": podajniki nie nadążą wkładać tylu sztuk do skrzyń, więc zapas zbierze się wolniej.");
        }
        return arms;
    }

    private Belt belt(PlacedEntity last) {
        return dataset.content().belts().stream().filter(b -> last.name().equals(b.id()) || last.name().equals(b.undergroundId()) || last.name().equals(b.splitterId()))
                .findFirst().orElseThrow();
    }

    /** The shortest way out that has room for all chests, or for as many as possible. */
    private List<Spot> spots(End end) {
        Port port = end.port();
        List<Spot> best = List.of(new Spot(0, 0));
        List<Spot> beside = new ArrayList<>();
        for (int row = 1; row <= LONGEST_END && best.size() < end.count(); row++) {
            if (!site.isFree(port.ahead(row)) || !site.isFree(port.ahead(row + 1)) || !site.isFree(port.ahead(row + 2))) {
                break;
            }
            for (int side : new int[]{-1, 1}) {
                Spot spot = new Spot(row, side);
                if (beside.size() + 1 < end.count() && site.isFree(spot.arm(port)) && site.isFree(spot.chest(port))) {
                    beside.add(spot);
                }
            }
            if (beside.size() + 1 > best.size()) {
                best = new ArrayList<>(beside);
                best.add(new Spot(row, 0));
            }
        }
        return best;
    }

    private void addChest(String item, Tile tile, int stock, List<String> warnings) {
        int stackSize = Objects.requireNonNullElse(dataset.item(item).stackSize(), 1);
        int slots = Math.ceilDiv(stock, stackSize);
        if (slots > CHEST_SLOTS) {
            warnings.add(dataset.item(item).name() + ": w skrzyni zmieści się tylko " + CHEST_SLOTS * stackSize + " sztuk.");
        }
        int used = Math.min(slots, CHEST_SLOTS);
        site.add(CHEST, tile, Direction.NORTH, new StockChest(item, used * stackSize, used));
    }
}
