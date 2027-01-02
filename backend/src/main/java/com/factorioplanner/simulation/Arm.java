package com.factorioplanner.simulation;

import java.util.Map;
import java.util.Set;

/** An inserter. It takes from exactly one belt, machine or chest and puts into exactly one. */
final class Arm {

    final End from;
    final End to;
    /** Side of the belt on which it puts items. */
    final int dropLane;
    /** Empty when it moves everything. */
    private final Set<String> filter;
    private final int hand;
    private final double halfTurnSteps;
    private double wait;
    private String held;
    private int count;
    private boolean isLoaded;

    /** Exactly one of them is there. */
    record End(BeltTile belt, Works works, Chest chest) {

        boolean isValid() {
            return (belt == null ? 0 : 1) + (works == null ? 0 : 1) + (chest == null ? 0 : 1) == 1;
        }
    }

    Arm(End from, End to, int dropLane, Set<String> filter, int hand, double halfTurnSteps) {
        this.from = from;
        this.to = to;
        this.dropLane = dropLane;
        this.filter = filter;
        this.hand = hand;
        this.halfTurnSteps = halfTurnSteps;
    }

    boolean lets(String item) {
        return filter.isEmpty() || filter.contains(item);
    }

    boolean joinsLaboratories() {
        return from.works != null && from.works.isLaboratory() && to.works != null && to.works.isLaboratory();
    }

    void step() {
        if (wait > 0) {
            wait--;
            return;
        }
        if (isLoaded) {
            unload();
        } else {
            load();
        }
    }

    /** Over a belt the hand waits until it is full, even if the machine then gets more than it asks for. From a machine it takes what is ready. */
    private void load() {
        while (count < hand) {
            String item = from.chest != null ? takeFromChest() : from.works != null ? takeProduct() : takeFromBelt();
            if (item == null) {
                break;
            }
            held = item;
            count++;
        }
        if (count == hand || count > 0 && from.belt == null) {
            isLoaded = true;
            wait += halfTurnSteps - 1;
        }
    }

    private void unload() {
        while (count > 0 && drop()) {
            count--;
        }
        if (count == 0) {
            held = null;
            isLoaded = false;
            wait += halfTurnSteps - 1;
        }
    }

    private String takeFromChest() {
        String item = from.chest.item();
        return from.chest.take() ? item : null;
    }

    private String takeProduct() {
        for (Map.Entry<String, Double> product : from.works.offers(to.works).entrySet()) {
            if (product.getValue() >= 1 - 1e-9 && lets(product.getKey()) && picks(product.getKey())) {
                product.setValue(product.getValue() - 1);
                announce(product.getKey());
                return product.getKey();
            }
        }
        return null;
    }

    private String takeFromBelt() {
        for (String[] side : from.belt.slots) {
            for (int i = side.length - 1; i >= 0; i--) {
                if (side[i] != null && picks(side[i])) {
                    String item = side[i];
                    side[i] = null;
                    announce(item);
                    return item;
                }
            }
        }
        return null;
    }

    /** A hand holds one kind of item. */
    private boolean picks(String item) {
        return held == null ? to.works == null || to.works.accepts(item) : held.equals(item);
    }

    private void announce(String item) {
        if (to.works != null) {
            to.works.expect(item);
        }
    }

    private boolean drop() {
        if (to.works != null) {
            to.works.receive(held);
            return true;
        }
        return to.chest != null ? to.chest.add(held) : to.belt.drop(dropLane, held);
    }
}
