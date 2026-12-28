package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.PlacedEntity.StockChest;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ProductionTarget;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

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
        List<Port> open = new ArrayList<>();
        List<PlacedEntity> arms = new ArrayList<>();
        for (Port port : ports) {
            Integer stock = port.isInput() || dataset.item(port.itemId()).isFluid() ? null : stocks.get(port.itemId());
            if (stock == null || !site.isFree(port.ahead(1)) || !site.isFree(port.ahead(2))) {
                open.add(port);
                continue;
            }
            int belts = (int) ports.stream().filter(p -> !p.isInput() && p.itemId().equals(port.itemId())).count();
            InserterChooser.Choice choice = inserters.choose(port.perSecond(), 0, 1, false);
            // The game's direction of an inserter points to where it picks up.
            Direction inward = Direction.values()[port.edge().ordinal()].opposite();
            PlacedEntity arm = PlacedEntity.small(choice.near().id(), port.ahead(1), inward, PlacedEntity.PLAIN);
            site.add(arm);
            arms.add(arm);
            addChest(port, Math.ceilDiv(stock, belts), warnings);
            if (choice.share() < 1) {
                warnings.add(dataset.item(port.itemId()).name() + ": jeden podajnik nie nadąży wkładać tylu sztuk do skrzyni, więc zapas zbierze się wolniej.");
            }
        }
        // Belts that the player continues must not get a pole in front of them.
        site.reserve(open.stream().flatMap(p -> p.wayOut(WAY_OUT)).toList());
        boolean isPowered = new PowerGrid(site, pole).supply(arms);
        site.releaseReserved();
        if (!isPowered) {
            throw FactoryBuilder.invalid("Wybrane słupy nie dosięgną podajników przy skrzyniach na gotowe części. Wybierz średnie słupy albo stacje.");
        }
        return open;
    }

    private void addChest(Port port, int stock, List<String> warnings) {
        int stackSize = Objects.requireNonNullElse(dataset.item(port.itemId()).stackSize(), 1);
        int slots = Math.ceilDiv(stock, stackSize);
        if (slots > CHEST_SLOTS) {
            warnings.add(dataset.item(port.itemId()).name() + ": w skrzyni zmieści się tylko " + CHEST_SLOTS * stackSize + " sztuk.");
        }
        int used = Math.min(slots, CHEST_SLOTS);
        site.add(CHEST, port.ahead(2), Direction.NORTH, new StockChest(port.itemId(), used * stackSize, used));
    }
}
