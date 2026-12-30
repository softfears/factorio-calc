package com.factorioplanner.simulation;

import java.util.HashMap;
import java.util.Map;

/** Users outside the blueprint: what they still want, and what they have got since the warm-up. */
final class Surroundings {

    private static final double MOST_WAITING = 4;

    private final Map<String, Double> usedPerSecond = new HashMap<>();
    /** Items that they would take at this moment. */
    private final Map<String, Double> wanted = new HashMap<>();
    private final Map<String, Double> delivered = new HashMap<>();
    private boolean isCounting;

    void limitUse(String item, double perSecond) {
        usedPerSecond.put(item, perSecond);
    }

    void step() {
        usedPerSecond.forEach((item, rate) -> wanted.merge(item, rate / GameSimulation.STEPS_PER_SECOND,
                (had, more) -> Math.min(had + more, Math.max(MOST_WAITING, 2 * more))));
    }

    boolean wants(String item) {
        return !usedPerSecond.containsKey(item) || wanted.getOrDefault(item, 0.0) >= 1;
    }

    void take(String item) {
        if (usedPerSecond.containsKey(item)) {
            wanted.merge(item, -1.0, Double::sum);
        }
        count(item, 1);
    }

    /** @return how much of the fluid they take out of so much */
    double drain(String fluid, double amount) {
        double taken = usedPerSecond.containsKey(fluid) ? Math.min(amount, wanted.getOrDefault(fluid, 0.0)) : amount;
        wanted.computeIfPresent(fluid, (f, waiting) -> waiting - taken);
        count(fluid, taken);
        return taken;
    }

    void count(String item, double amount) {
        if (isCounting) {
            delivered.merge(item, amount, Double::sum);
        }
    }

    void stopCounting() {
        isCounting = false;
    }

    void startCounting() {
        delivered.clear();
        isCounting = true;
    }

    boolean isCounting() {
        return isCounting;
    }

    Map<String, Double> deliveredPerSecond(int seconds) {
        Map<String, Double> rates = new HashMap<>();
        delivered.forEach((item, amount) -> rates.put(item, amount / seconds));
        return rates;
    }
}
