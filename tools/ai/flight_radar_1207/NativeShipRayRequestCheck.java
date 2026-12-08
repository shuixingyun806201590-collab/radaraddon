package com.yourname.radaraddon.vs2;

import java.util.concurrent.CountDownLatch;

/** Exercises publication/cancellation races without starting Minecraft or native physics. */
public final class NativeShipRayRequestCheck {
    private static int checks;
    private static NativeShipRayRequest request() {
        return new NativeShipRayRequest(7, 0, 0, 0, 10, 0, 0);
    }
    private static void check(boolean value) {
        checks++;
        if (!value) throw new AssertionError("check " + checks);
    }
    private static NativeShipRayResult hit() {
        return new NativeShipRayResult("hit", new NativeVoxelRayHit(.25, 2, 0, 0, true), 2.5, 0, 0);
    }
    public static void main(String[] args) throws Exception {
        var pending = request();
        check(pending.result() == null);
        pending.complete(hit());
        check(pending.result().hit());
        pending.cancel();
        check(!pending.result().hit() && pending.inactive());
        pending.complete(hit()); // Physics finishes after the entity was removed.
        check("cancelled".equals(pending.result().status()));

        var expired = request();
        var deadline = NativeShipRayRequest.class.getDeclaredField("deadline");
        deadline.setAccessible(true);
        deadline.setLong(expired, System.nanoTime() - 1);
        expired.complete(hit()); // Physics may not publish a new hit after its deadline.
        check(expired.inactive());
        check("expired".equals(expired.result().status()));

        var delayedConsumer = request();
        delayedConsumer.complete(hit());
        deadline.setLong(delayedConsumer, System.nanoTime() - 1);
        check(delayedConsumer.result().hit()); // Computed before the server stalled.
        delayedConsumer.fail("expired");
        check(delayedConsumer.result().hit()); // A late failure cannot overwrite success.
        delayedConsumer.cancel();
        check("cancelled".equals(delayedConsumer.result().status()));

        var unknown = request();
        unknown.fail("incomplete");
        check(!unknown.result().hit() && !"miss".equals(unknown.result().status()));

        var concurrent = request();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        Thread physics = new Thread(() -> {
            started.countDown();
            try { release.await(); } catch (InterruptedException e) { throw new AssertionError(e); }
            concurrent.complete(hit());
        });
        physics.start();
        started.await();
        concurrent.cancel();
        release.countDown();
        physics.join();
        check("cancelled".equals(concurrent.result().status()));
        System.out.println("NativeShipRayRequestCheck PASS " + checks);
    }
}
