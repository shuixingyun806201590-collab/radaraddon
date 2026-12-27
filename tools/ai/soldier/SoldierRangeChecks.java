package com.yourname.radaraddon.campaign.soldier;

/** Offline geometry and tracking budget checks. No Minecraft bootstrap required. */
public final class SoldierRangeChecks {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        check(SoldierLod.TRACKING_CHUNKS == 24, "tracking budget");
        check(SoldierLod.TRACKING_CHUNKS * 16 == SoldierLod.MAX, "range mismatch");
        check(SoldierLod.level(19 * 19) == 0 && SoldierLod.level(20 * 20) == 1, "near band");
        check(SoldierLod.level(39 * 39) == 1 && SoldierLod.level(40 * 40) == 2, "mid band");
        for (double distance : new double[] {67, 96, 160, 300, 320, 384}) {
            double squared = distance * distance;
            check(SoldierLod.drawn(squared), "culled at " + distance);
            check(SoldierLod.level(squared) == 2, "unexpected detail at " + distance);
        }
        check(!SoldierLod.drawn(Math.nextUp(384.0 * 384)), "uncapped distance");
        check(!SoldierLod.drawn(Double.NaN), "invalid position");
        System.out.println("PASS soldier distance 67/96/160/300/320/384, LOD bands and tracking budget");
    }
}
