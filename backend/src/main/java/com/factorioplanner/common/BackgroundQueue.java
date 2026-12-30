package com.factorioplanner.common;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Does long work one after another on a thread of its own. What waits takes memory or disk, so only so much may wait. */
public final class BackgroundQueue implements AutoCloseable {

    private final ThreadPoolExecutor worker;

    /** @param longest how many tasks may wait beside the one being done */
    public BackgroundQueue(String name, int longest) {
        worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(longest),
                task -> Thread.ofPlatform().name(name).daemon().unstarted(task));
    }

    /** @throws BusyException when too many tasks are waiting */
    public Future<?> submit(Runnable task) {
        // Cancelled tasks would keep their places until their turn came.
        worker.purge();
        try {
            return worker.submit(task);
        } catch (RejectedExecutionException e) {
            throw new BusyException("Za dużo zadań czeka już w kolejce. Poczekaj, aż któreś się skończy, i spróbuj ponownie.");
        }
    }

    /** Interrupts the work and drops what is waiting. */
    @Override
    public void close() {
        for (Runnable discarded : worker.shutdownNow()) {
            // submit wraps the task in a Future. Tasks that never run must still reach a terminal state.
            if (discarded instanceof Future<?> pending) {
                pending.cancel(false);
            }
        }
    }
}
