package com.yourname.radaraddon.campaign.soldier;

import java.util.List;

/**
 * PL-016 S8 (D7): who a soldier shoots. The shoulder SAM only ever takes player aircraft within its seeker's lock range; the
 * gunners take players on foot first, then a player's ground vehicle (small damage only, a little closer in), never aircraft;
 * nobody shoots the campaign's own side or an exempt player. A target still valid is kept unless a person on foot comes in at
 * under half its distance. Pure Java, top-level.
 */
public final class SoldierTargets {
    /** Gunners take a ground vehicle only inside this share of their range. */
    public static final double VEHICLE_SHARE = 0.8;

    private SoldierTargets() {}

    /** Index into contacts of the target to shoot, or -1. keep: id of the current target (0 = none). */
    public static int pick(int kind, List<SoldierContact> contacts, long keep) {
        kind = SoldierKind.clamp(kind);
        return pick(kind,contacts,keep,SoldierKind.RANGE[kind]);
    }
    public static int pick(int kind,List<SoldierContact> contacts,long keep,double range){
        kind=SoldierKind.clamp(kind);
        int best = -1, kept = -1;
        double bestScore = Double.MAX_VALUE;
        for (int i = 0; i < contacts.size(); i++) {
            SoldierContact c = contacts.get(i);
            if (!allowed(kind, c, range)) continue;
            if (keep != 0 && c.id == keep) kept = i;
            double score = score(kind, c);
            if (score < bestScore) { bestScore = score; best = i; }
        }
        if (kept >= 0) {
            SoldierContact k = contacts.get(kept), b = best >= 0 ? contacts.get(best) : null;
            // SOLDIER-4D2a: another side's soldier counts as a person here
            boolean personMuchCloser = b != null && person(b) && !person(k) || b != null && person(b) && b.dist * 2 < k.dist;
            return personMuchCloser ? best : kept;
        }
        return best;
    }

    /** May this kind shoot this contact at all. */
    public static boolean allowed(int kind, SoldierContact c, double range) {
        if (c == null || c.protectedSide || !c.visible || c.dist > range) return false;
        if (SoldierKind.antiAir(kind)) return c.type == SoldierContact.AIR;
        if (SoldierKind.antiArmor(kind)) return c.type == SoldierContact.GROUND && c.dist >= SoldierRocket.MIN_RANGE;
        if (c.type == SoldierContact.AIR) return false;
        if (c.type == SoldierContact.SOLDIER) return true;   // SOLDIER-4D2a: gunners only (launchers returned above)
        return c.type == SoldierContact.PERSON || c.dist <= range * VEHICLE_SHARE;
    }

    /** SOLDIER-4D2a: a person on foot or another side's soldier. */
    static boolean person(SoldierContact c) {
        return c.type == SoldierContact.PERSON || c.type == SoldierContact.SOLDIER;
    }

    /** SOLDIER-4D2a: the id of the target to keep - the person's, else the soldier's, else the hull's (0 = none). */
    public static long keepId(long personBits, long npcBits, long ship) {
        return personBits != 0 ? personBits : npcBits != 0 ? npcBits : ship;
    }

    /** Lower is better: people before vehicles for gunners, then nearest. */
    static double score(int kind, SoldierContact c) {
        double bias = !SoldierKind.launcher(kind) && c.type == SoldierContact.GROUND ? 10_000 : 0;
        return bias + c.dist;
    }

    /** SOLDIER-4D2a: indices of the nearest {@code max} distances within range, nearest first (SoldierBodies' NPC candidates). */
    public static int[] nearest(double[] dist, double range, int max) {
        Integer[] idx = new Integer[dist.length];
        int n = 0;
        for (int i = 0; i < dist.length; i++) if (dist[i] <= range) idx[n++] = i;
        Integer[] in = java.util.Arrays.copyOf(idx, n);
        java.util.Arrays.sort(in, (a, b) -> Double.compare(dist[a], dist[b]));
        int k = Math.min(Math.max(0, max), in.length);
        int[] out = new int[k];
        for (int i = 0; i < k; i++) out[i] = in[i];
        return out;
    }
}
