package com.github.tartaricacid.touhoulittlemaid.block;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.annotation.Nullable;

/** Search immutable board snapshots away from the server tick. Busy boards retry on a later tick. */
public final class BoardSearchQueue {
    private static final ThreadPoolExecutor WORKERS = new ThreadPoolExecutor(0, 1, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(8), task -> {
                Thread thread = new Thread(task, "Touhou Little Maid chess search");
                thread.setDaemon(true);
                return thread;
            });

    private BoardSearchQueue() {}

    @Nullable
    public static Future<Integer> submit(Callable<Integer> search) {
        try {
            return WORKERS.submit(search);
        } catch (RejectedExecutionException busy) {
            return null;
        }
    }
}
