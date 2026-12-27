package com.factorioplanner.construction;

import java.util.Arrays;

/** Priority queue of states with the cheapest estimate first. It avoids the objects of the general one, for speed. */
final class StateQueue {

    private int[] states = new int[1024];
    private double[] costs = new double[1024];
    private double[] estimates = new double[1024];
    private int size;

    void clear() {
        size = 0;
    }

    boolean isEmpty() {
        return size == 0;
    }

    int state() {
        return states[0];
    }

    /** Cost at which the first state was added. */
    double cost() {
        return costs[0];
    }

    double estimate() {
        return estimates[0];
    }

    void add(int state, double cost, double estimate) {
        if (size == states.length) {
            states = Arrays.copyOf(states, 2 * size);
            costs = Arrays.copyOf(costs, 2 * size);
            estimates = Arrays.copyOf(estimates, 2 * size);
        }
        int place = size++;
        while (place > 0) {
            int parent = (place - 1) / 2;
            if (!isBefore(estimate, state, parent)) {
                break;
            }
            move(parent, place);
            place = parent;
        }
        put(place, state, cost, estimate);
    }

    void removeFirst() {
        size--;
        int state = states[size];
        double cost = costs[size];
        double estimate = estimates[size];
        int place = 0;
        while (2 * place + 1 < size) {
            int child = 2 * place + 1;
            if (child + 1 < size && isBefore(estimates[child + 1], states[child + 1], child)) {
                child++;
            }
            if (isBefore(estimate, state, child)) {
                break;
            }
            move(child, place);
            place = child;
        }
        put(place, state, cost, estimate);
    }

    /** Equal estimates are ordered by state, so that the result never depends on chance. */
    private boolean isBefore(double estimate, int state, int place) {
        return estimate < estimates[place] || estimate == estimates[place] && state < states[place];
    }

    private void move(int from, int to) {
        put(to, states[from], costs[from], estimates[from]);
    }

    private void put(int place, int state, double cost, double estimate) {
        states[place] = state;
        costs[place] = cost;
        estimates[place] = estimate;
    }
}
