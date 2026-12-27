package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundCover;
import com.yourname.radaraddon.dhground.DhGroundRings;
import com.yourname.radaraddon.dhground.DhGroundTile;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Arrays;
import java.util.Random;

/** Stand-alone CPU checks for the render-thread handoff. No Forge or GL context. */
public final class FarMesh109Test {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    private static void finish(DhGroundRingPlanner p) throws Exception {
        long until = System.nanoTime() + 5_000_000_000L;
        while (!p.ready() && System.nanoTime() < until) Thread.sleep(1);
        check(p.ready());
    }

    public static void main(String[] args) throws Exception {
        var planner = new DhGroundRingPlanner();
        var empty = new LongOpenHashSet();
        planner.submit(0, 128, 0, 0, 0, 1, 0, 8, 48, true, null, empty);
        planner.invalidate();
        finish(planner);
        check(planner.poll() == null && !planner.busy());
        planner.submit(-127, 128, 1, 20, 400, 2, 0, 8, 48, true, null, empty);
        planner.submit(999, 128, 1, 20, 400, 3, 0, 8, 48, true, null, empty);
        finish(planner);
        var plan = planner.poll();
        check(plan.x() == -127 && plan.sampled() == 2 && !planner.busy());
        var still = DhGroundRingPlanner.build(-127,128,1,20,400,4,0,8,48,true,plan,null);
        check(still.keys() == plan.keys() && still.split() == plan.split() && still.order() == plan.order());
        var h = new DhGroundHorizon();
        Random random = new Random(109);
        for (int i=0; i<64; i++) {
            double x = i * 145.3 - 3072, z = 512 - i * 83.7;
            int from = i % 4, top = 8;
            var next = DhGroundRingPlanner.build(x,125,z,400,52,i,from,top,48,true,plan,empty);
            double[] radii = DhGroundRings.radii(top + 1, from, 48);
            long[] keys = DhGroundRings.tiers(x,z,radii);
            check(Arrays.equals(keys, next.keys()));
            double lead = Math.min(3, radii[from+2] / Math.hypot(400,52));
            check(Arrays.equals(DhGroundCover.byWay(keys,x,z,400,52,lead,from+1),next.order()));
            var have = new LongOpenHashSet();
            var pending = new LongOpenHashSet();
            for (long k : keys) {
                if (random.nextBoolean()) have.add(k);
                else if (random.nextBoolean()) pending.add(k);
                if (DhGroundTile.keyTier(k)<top && random.nextBoolean()) have.add(DhGroundTile.parent(k));
            }
            for (int limit : new int[]{1,8,48}) {
                long[] legacy = DhGroundCover.askOrder(next.order(),next.wanted(),next.split(),
                        have::contains,pending::contains,top,limit);
                check(h.askUntil(next.order(),next.split(),have::contains,pending::contains,top,limit,
                        System.nanoTime()-1).length == 0);
                long[] actual = h.askUntil(next.order(),next.split(),have::contains,pending::contains,top,limit,Long.MAX_VALUE);
                check(Arrays.equals(legacy,actual));
            }
            plan = next;
        }
        var b = new DhGroundFrameBudget();
        b.begin();
        check(b.remaining() == 1_500_000L && b.askAllowance() == 250_000L);
        b.charge(230_000L);
        check(b.uploadAllowance() == 270_000L);
        b.charge(250_000L);
        check(b.remaining() == 1_020_000L);
        b.ground(147_000_000L);
        check(b.remaining() == 0 && b.uploadAllowance() == 0);
        b.begin();
        check(b.uploadAllowance() >= 450_000L && b.uploadAllowance() <= 500_000L);
        for(int i=0;i<12;i++){
            boolean expected=(i&3)==3;
            check(b.allowPreviewUpload()==expected);
            check(b.allowPreviewUpload()==expected);
            b.ground(2_000_000L);
            b.begin();
        }
        System.out.println("PASS world invalidation, one outstanding, reuse, 64 cuts, 192 packet comparisons and 1.5 ms accounting");
    }
}
