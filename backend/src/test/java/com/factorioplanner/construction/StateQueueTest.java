package com.factorioplanner.construction;

import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.Random;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class StateQueueTest {

    @Test
    void improvingAnEstimateMovesTheExistingEntryAndKeepsTiesInStateOrder() {
        int count = 2048;
        StateQueue queue = new StateQueue(count);
        Random random = new Random(83);
        double[] estimates = new double[count];
        for (int state = 0; state < count; state++) {
            estimates[state] = random.nextInt(64);
            queue.addOrDecrease(state, estimates[state]);
        }
        for (int i = 0; i < count * 2; i++) {
            int state = random.nextInt(count);
            estimates[state] -= 0.5;
            queue.addOrDecrease(state, estimates[state]);
        }

        var expected = IntStream.range(0, count).boxed()
                .sorted(Comparator.comparingDouble((Integer s) -> estimates[s]).thenComparingInt(s -> s)).toList();
        for (int state : expected) {
            assertThat(queue.state()).isEqualTo(state);
            assertThat(queue.estimate()).isEqualTo(estimates[state]);
            queue.removeFirst();
        }
        assertThat(queue.isEmpty()).isTrue();
    }

    @Test
    void removedAndClearedStatesCanBeQueuedAgain() {
        StateQueue queue = new StateQueue(3);
        queue.addOrDecrease(1, 1);
        queue.addOrDecrease(2, 2);
        queue.removeFirst();
        queue.addOrDecrease(1, 3);
        assertThat(queue.state()).isEqualTo(2);
        queue.clear();

        queue.addOrDecrease(1, 4);
        queue.addOrDecrease(2, 5);
        assertThat(queue.state()).isEqualTo(1);
        queue.removeFirst();
        assertThat(queue.state()).isEqualTo(2);
        queue.removeFirst();
        assertThat(queue.isEmpty()).isTrue();
    }
}
