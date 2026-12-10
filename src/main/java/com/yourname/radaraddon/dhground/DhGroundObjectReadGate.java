package com.yourname.radaraddon.dhground;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** One physical worker and no waiting work backlog; an interrupt-ignoring DH call quarantines this gate. */
public final class DhGroundObjectReadGate {
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile boolean failed;
    private final ThreadPoolExecutor worker;
    public DhGroundObjectReadGate(String name) {
        worker = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1), r -> {
            Thread thread = new Thread(r, name); thread.setDaemon(true); return thread;
        });
        worker.allowCoreThreadTimeOut(true);
    }
    public <T> DhGroundObjectReadTask<T> start(Callable<T> read) {
        if (failed || !busy.compareAndSet(false, true)) return null;
        DhGroundObjectReadTask<T> task = new DhGroundObjectReadTask<>();
        try {
            worker.execute(() -> {
                task.runner = Thread.currentThread();
                try { if (!task.cancelled) task.result.complete(read.call()); }
                catch (Exception | LinkageError failure) { task.result.completeExceptionally(failure); }
                catch (Error fatal) { failed = true; task.result.completeExceptionally(fatal); throw fatal; }
                finally { task.runner = null; Thread.interrupted(); busy.set(false); }
            });
        } catch (RuntimeException rejected) { busy.set(false); task.result.completeExceptionally(rejected); }
        return task;
    }
    public boolean physicallyBusy() { return busy.get(); }
}
