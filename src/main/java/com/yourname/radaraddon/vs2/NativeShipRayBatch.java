package com.yourname.radaraddon.vs2;

import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import org.valkyrienskies.core.api.ships.PhysShip;

/** Only the fingerprinted VS physics-phase bridge calls drain. Never reads Minecraft blocks. */
public final class NativeShipRayBatch {
    private static final ArrayBlockingQueue<NativeShipRayTask> QUEUE = new ArrayBlockingQueue<>(64);
    private static volatile boolean available;
    private NativeShipRayBatch() {}
    static boolean available() { return available; }
    static NativeShipRayRequest submit(String dimension, long target, double ax, double ay, double az,
                                       double bx, double by, double bz) {
        var request = new NativeShipRayRequest(target, ax, ay, az, bx, by, bz);
        return submit(dimension,request);
    }
    static NativeShipRayRequest submit(String dimension, NativeShipRayRequest request) {
        long target=request.targetShip;
        if (dimension == null || target <= 0) { request.fail("invalid-target"); return request; }
        for (double v : new double[]{request.ax,request.ay,request.az,request.bx,request.by,request.bz}) {
            if (!Double.isFinite(v) || Math.abs(v)>100_000_000) {
                request.fail("invalid-segment"); return request;
            }
        }
        QUEUE.removeIf(task -> task.request().inactive());
        if (!QUEUE.offer(new NativeShipRayTask(dimension, request))) request.fail("queue-full");
        return request;
    }
    /** VS has applied queued topology updates and pose snapshots, but has not started async simulation. */
    public static void drain(Map<?, ?> dimensions) {
        available = true;
        if (QUEUE.isEmpty()) return;
        long start = System.nanoTime();
        for (int count=0; count<4 && System.nanoTime()-start<2_000_000L; count++) {
            var task = QUEUE.poll();
            if (task == null) return;
            var request = task.request();
            if (request.inactive()) { request.fail("expired"); continue; }
            Object entries = dimensions.get(task.dimension());
            Object target = entries instanceof Map<?,?> ships ? ships.get(request.targetShip) : null;
            if (!(target instanceof PhysShip ship)) { request.fail("target-absent"); continue; }
            NativeShipRayInducer.read(request, ship);
        }
    }
    static void clear() {
        available = false;
        NativeShipRayTask task;
        while ((task = QUEUE.poll()) != null) task.request().cancel();
    }
}
