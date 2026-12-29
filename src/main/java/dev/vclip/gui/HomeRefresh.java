package dev.vclip.gui;

import java.util.ArrayDeque;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * The game thread owns this object. Only a passive Home raster is lent to the
 * painter. Its future publishes all new hit targets together with the pixels.
 * The first real input ends passive mode for this screen, so editor sessions,
 * callbacks, dialogs and GPU resources are never handed to the worker.
 */
final class HomeRefresh {
    private static final Executor WORKER = new ThreadPoolExecutor(0, 1, 5, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1), Thread.ofPlatform().daemon().name("VClip Home refresh").factory());
    private final Executor worker;
    private final ArrayDeque<Runnable> pending = new ArrayDeque<>();
    private CompletableFuture<int[]> frame;
    private boolean passive = true;
    private long started;

    HomeRefresh() { this(WORKER); }
    HomeRefresh(Executor worker) { this.worker = worker; }
    boolean allowed() { return passive && frame == null; }
    boolean busy() { return frame != null; }
    boolean finished() { return frame != null && frame.isDone(); }
    long started() { return started; }

    void start(Supplier<int[]> paint) {
        if (!allowed()) throw new IllegalStateException("Home is already painting or interactive");
        started = System.nanoTime();
        try {
            frame = CompletableFuture.supplyAsync(paint, worker);
        } catch (RejectedExecutionException busy) {
            // Rapid screen changes may leave a retiring task and one waiting.
            frame = CompletableFuture.failedFuture(busy);
        }
    }

    boolean defer(Runnable input) {
        passive = false;
        if (!busy()) return false;
        if (pending.size() < 32) pending.addLast(input);
        else if (pending.size() == 32) pending.addLast(() ->
                System.getLogger("VClip").log(System.Logger.Level.WARNING, "Home input overflow during paint"));
        return true;
    }

    int[] take() {
        if (!finished()) throw new IllegalStateException("Home is still painting");
        var done = frame;
        frame = null;
        try {
            return done.join();
        } catch (RuntimeException failure) {
            passive = false;
            // The paint may have failed halfway through rebuilding its hit map.
            pending.clear();
            throw failure;
        }
    }

    void deliver() {
        if (busy()) throw new IllegalStateException("Input during Home paint");
        while (!pending.isEmpty()) pending.removeFirst().run();
    }

    void close() {
        passive = false;
        pending.clear();
        if (frame != null) frame.cancel(false);
        frame = null;
    }
}
