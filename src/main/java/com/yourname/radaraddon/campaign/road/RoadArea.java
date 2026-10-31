package com.yourname.radaraddon.campaign.road;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a zone's roads may go: inside the control-zone polygon (grown by a margin so a road can hug the border) and outside the
 * no-go circles (campaign exclusions: spawn, beds, deny zones; fallout). Pure data captured on the server thread, read anywhere.
 */
public final class RoadArea {
    public final double[] px, pz;
    /** x, z, radius per circle. */
    public final List<double[]> circles = new ArrayList<>();
    /** Already placed weapon/fortification clearances: expanded access aprons and local node connectors. */
    public final List<double[]> nodeObstacles = new ArrayList<>();
    public final double margin;

    public RoadArea(double[] px, double[] pz, double margin) {
        this.px = px.clone();
        this.pz = pz.clone();
        this.margin = margin;
    }

    /** Everything allowed (offline scenes without a polygon). */
    public static RoadArea open() {
        return new RoadArea(new double[0], new double[0], 0);
    }

    public RoadArea circle(double x, double z, double r) {
        circles.add(new double[]{x, z, r});
        return this;
    }

    public boolean blocked(double x, double z) {
        for (double[] c : circles) if (Math.hypot(x - c[0], z - c[1]) < c[2]) return true;
        if (px.length < 3) return false;
        if (inside(x, z)) return false;
        return distanceToEdge(x, z) > margin;
    }

    boolean inside(double x, double z) {
        boolean in = false;
        for (int i = 0, j = px.length - 1; i < px.length; j = i++)
            if ((pz[i] > z) != (pz[j] > z) && x < (px[j] - px[i]) * (z - pz[i]) / (pz[j] - pz[i]) + px[i]) in = !in;
        return in;
    }

    double distanceToEdge(double x, double z) {
        double best = Double.MAX_VALUE;
        for (int i = 0, j = px.length - 1; i < px.length; j = i++) {
            double ax = px[j], az = pz[j], bx = px[i], bz = pz[i], dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz;
            double t = l2 <= 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / l2));
            best = Math.min(best, Math.hypot(x - (ax + t * dx), z - (az + t * dz)));
        }
        return best;
    }
}
