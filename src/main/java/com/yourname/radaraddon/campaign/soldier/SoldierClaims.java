package com.yourname.radaraddon.campaign.soldier;

import java.util.HashMap;
import java.util.Map;

/**
 * SOLDIER-4B3 (B5): a squad's claimed cover / firing cells, one per member, at least SPACING apart. free() only reads (searches
 * use it); take() claims the chosen cell (replacing the member's old claim); refresh() (once a second) marks the member arrived
 * when within ARRIVE and renews the claim while it stays; once arrived and LEAVE away it is released - on the way there it is
 * kept. A claim not renewed for EXPIRE ticks is gone. Not saved. Pure Java, top-level.
 */
public final class SoldierClaims {
    public static final double SPACING = 2, ARRIVE = 1, LEAVE = 3;
    public static final int EXPIRE = 200;
    /** member -> {x, z, renewed tick, arrived (0 / 1), floor} */
    private final Map<Integer, double[]> claims = new HashMap<>();

    public boolean free(double x, double z, int member, long now) {
        return free(x, Double.NaN, z, member, now);
    }

    public boolean free(double x, double y, double z, int member, long now) {
        for (Map.Entry<Integer, double[]> e : claims.entrySet()) {
            if (e.getKey() == member) continue;
            double[] c = e.getValue();
            if (now - (long) c[2] > EXPIRE) continue;
            if (Math.abs(c[4] - y) >= 2) continue;
            if (Math.hypot(c[0] - x, c[1] - z) < SPACING) return false;
        }
        return true;
    }

    public void take(double x, double z, int member, long now) {
        claims.put(member, new double[]{x, z, now, 0, Double.NaN});
    }

    /** take() only when the member's claim is elsewhere (or none): a claim kept as it is keeps its arrival and renewal. */
    public void claim(double x, double z, int member, long now) {
        claim(x, Double.NaN, z, member, now);
    }

    public void claim(double x, double y, double z, int member, long now) {
        double[] c = claims.get(member);
        if (c == null || c[0] != x || c[1] != z || Double.compare(c[4], y) != 0 || now - (long)c[2] > EXPIRE)
            claims.put(member, new double[]{x, z, now, 0, y});
    }

    public void refresh(int member, double px, double pz, long now) {
        refresh(member, px, Double.NaN, pz, now);
    }

    public void refresh(int member, double px, double py, double pz, long now) {
        double[] c = claims.get(member);
        if (c == null) return;
        if (now - (long) c[2] > EXPIRE) { claims.remove(member); return; }
        double d = Math.hypot(c[0] - px, c[1] - pz);
        if (Math.abs(c[4] - py) >= 2) d = Double.POSITIVE_INFINITY;
        if (d <= ARRIVE) { c[3] = 1; c[2] = now; }
        else if (c[3] > 0 && d > LEAVE) claims.remove(member);
    }

    public void release(int member) {
        claims.remove(member);
    }

    /** The ground as a cover search for this member sees it (SoldierClaimView: a squad mate's claimed cell is not standable). */
    public SoldierGround view(SoldierGround g, int member, long now) {
        return new SoldierClaimView(g, this, member, now);
    }

    /** The member's claim {x, z} or null. */
    public double[] of(int member) {
        double[] c = claims.get(member);
        return c == null ? null : new double[]{c[0], c[1]};
    }
}
