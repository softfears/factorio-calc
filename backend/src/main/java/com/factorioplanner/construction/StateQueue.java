package com.factorioplanner.construction;

import java.util.Arrays;

/** Priority queue of states with the cheapest estimate first. It avoids the objects of the general one, for speed. */
final class StateQueue {

    private int[] states = new int[1024];
    /** Heap index of each queued state, or -1 if absent. */
    private final int[] positions;
    private double[] estimates = new double[1024];
    private int size;

    StateQueue(int stateCount) {
        positions = new int[stateCount];
        Arrays.fill(positions, -1);
    }

    void clear() {
        for (int i = 0; i < size; i++) {
            positions[states[i]] = -1;
        }
        size = 0;
    }

    boolean isEmpty() {
        return size == 0;
    }

    int state() {
        return states[0];
    }

    double estimate() {
        return estimates[0];
    }

    /** The caller only offers a state when its cost improves. Its remaining distance is unchanged. */
    void addOrDecrease(int state, double estimate) {
        int place = positions[state];
        if (place < 0) {
            if (size == states.length) {
                states = Arrays.copyOf(states, 2 * size);
                estimates = Arrays.copyOf(estimates, 2 * size);
            }
            place = size++;
        }
        while (place > 0) {
            int parent = (place - 1) / 2;
            if (!isBefore(estimate, state, parent)) {
                break;
            }
            move(parent, place);
            place = parent;
        }
        put(place, state, estimate);
    }

    void removeFirst() {
        positions[states[0]] = -1;
        if (--size == 0) {
            return;
        }
        int state = states[size];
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
        put(place, state, estimate);
    }

    /** Equal estimates are ordered by state, so that the result never depends on chance. */
    private boolean isBefore(double estimate, int state, int place) {
        return estimate < estimates[place] || estimate == estimates[place] && state < states[place];
    }

    private void move(int from, int to) {
        put(to, states[from], estimates[from]);
    }

    private void put(int place, int state, double estimate) {
        states[place] = state;
        positions[state] = place;
        estimates[place] = estimate;
    }
}
