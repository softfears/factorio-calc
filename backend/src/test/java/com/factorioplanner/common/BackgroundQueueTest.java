package com.factorioplanner.common;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(20)
class BackgroundQueueTest {

    private static final Runnable NOTHING = () -> { };

    private final CountDownLatch started = new CountDownLatch(1);
    private final CountDownLatch gate = new CountDownLatch(1);

    private void hold() {
        started.countDown();
        try {
            gate.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void refusesWorkThatWouldWaitBehindTooMuch() throws Exception {
        try (BackgroundQueue queue = new BackgroundQueue("test", 2)) {
            queue.submit(this::hold);
            started.await();
            queue.submit(NOTHING);
            Future<?> last = queue.submit(NOTHING);
            assertThatThrownBy(() -> queue.submit(NOTHING)).isInstanceOf(BusyException.class);

            last.cancel(true);
            Future<?> instead = queue.submit(NOTHING);
            gate.countDown();
            instead.get();
        }
    }

    @Test
    void closingCancelsWaitingWork() throws Exception {
        Future<?> waiting;
        try (BackgroundQueue queue = new BackgroundQueue("test", 2)) {
            queue.submit(this::hold);
            started.await();
            waiting = queue.submit(() -> {
                throw new AssertionError("Waiting task must not run");
            });
        }
        assertThat(waiting.isDone()).isTrue();
        assertThat(waiting.isCancelled()).isTrue();
        assertThatThrownBy(waiting::get).isInstanceOf(CancellationException.class);
    }

    @Test
    void worksInOrderAndGoesOnAfterAnError() throws Exception {
        List<Integer> done = new CopyOnWriteArrayList<>();
        try (BackgroundQueue queue = new BackgroundQueue("test", 5)) {
            queue.submit(() -> done.add(1));
            queue.submit(() -> {
                throw new StackOverflowError();
            });
            queue.submit(() -> done.add(2)).get();
        }
        assertThat(done).containsExactly(1, 2);
    }
}
