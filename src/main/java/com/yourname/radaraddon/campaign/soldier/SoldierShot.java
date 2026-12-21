package com.yourname.radaraddon.campaign.soldier;

import java.util.List;
import java.util.Random;

/**
 * PL-016 S8: this mod's own small-arms shot (no projectile entity): a ray from the muzzle along the aim, scattered by the kind's
 * sigma (doubled while walking), out to the kind's range. The runtime casts it against blocks and VS hulls (WorldShipRayClip) and
 * bodies; {@link #judge} decides what the round met first, so a wall in front of the target stops it (line of sight). Pure Java
 * (vectors as double[3]), top-level.
 */
public final class SoldierShot {
    public static final int MISS = 0, BODY = 1, BLOCK = 2, HULL = 3;

    private SoldierShot() {}

    public static final int PELLETS=7;
    public static float pelletScale(double distance){
        if(distance>75 || distance<0)return 0;
        return (float)(Math.max(.12,3.4-.078*Math.max(0,distance-10))/PELLETS);
    }
    /** Rotate six samples around one central pellet. A single aim error moves the entire pattern. */
    public static double[] pellet(double[] axis,int index,double rotation){
        if(index==0)return axis;
        double[] a=unit(cross(axis,Math.abs(axis[1])>.95?new double[]{1,0,0}:new double[]{0,1,0}));
        double[] b=cross(a,axis);
        double angle=rotation+(index-1)*2*Math.PI/(PELLETS-1);
        double u=.027*Math.cos(angle),v=.027*Math.sin(angle);
        return unit(new double[]{axis[0]+a[0]*u+b[0]*v,axis[1]+a[1]*u+b[1]*v,axis[2]+a[2]*u+b[2]*v});
    }

    /**
     * SOLDIER-4D2a: is any of pts (x, y, z) within radius of the segment eye -> aim, between half a block past the eye and the aim
     * (the line-of-fire check: a friend in the way).
     */
    public static boolean nearLine(double[] eye, double[] aim, List<double[]> pts, double radius) {
        double dx = aim[0] - eye[0], dy = aim[1] - eye[1], dz = aim[2] - eye[2], len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1) return false;
        double ux = dx / len, uy = dy / len, uz = dz / len;
        for (double[] p : pts) {
            double rx = p[0] - eye[0], ry = p[1] - eye[1], rz = p[2] - eye[2];
            double along = rx * ux + ry * uy + rz * uz;
            if (along < 0.5 || along > len) continue;
            double ox = rx - ux * along, oy = ry - uy * along, oz = rz - uz * along;
            if (ox * ox + oy * oy + oz * oz < radius * radius) return true;
        }
        return false;
    }

    /** SOLDIER-4D2a: a cell's state for {@link #march}: not loaded (stop), solid, or free. */
    public static final int CELL_UNLOADED = -1, CELL_FREE = 0, CELL_SOLID = 1;

    /**
     * SOLDIER-4D2a: walks from (x, y, z) along unit dir in steps of {@code step} up to {@code max} blocks; returns the last free
     * cell {x, y, z} before the first solid one (so a wall's side never puts the point inside the wall), or null when an unloaded
     * cell comes first or nothing solid is met. cell(x, y, z) answers from loaded chunks only.
     */
    public static int[] march(double x, double y, double z, double[] dir, double step, double max, SoldierCells cell) {
        int[] last = null;
        for (double t = 0; t <= max; t += step) {
            int cx = (int) Math.floor(x + dir[0] * t), cy = (int) Math.floor(y + dir[1] * t), cz = (int) Math.floor(z + dir[2] * t);
            int c = cell.at(cx, cy, cz);
            if (c == CELL_UNLOADED) return null;
            if (c == CELL_SOLID) return last;
            last = new int[]{cx, cy, cz};
        }
        return null;
    }

    /** Unit aim direction from muzzle to target point, scattered by sigma degrees (Gaussian, each axis across the line). */
    public static double[] scatter(double[] muzzle, double[] target, double sigmaDeg, Random rng) {
        double[] d = unit(sub(target, muzzle));
        if (sigmaDeg <= 0) return d;
        // two axes across the line of fire
        double[] up = Math.abs(d[1]) > 0.95 ? new double[]{1, 0, 0} : new double[]{0, 1, 0};
        double[] a = unit(cross(d, up)), b = cross(a, d);
        double s = Math.tan(Math.toRadians(sigmaDeg));
        double ga = rng.nextGaussian() * s, gb = rng.nextGaussian() * s;
        return unit(new double[]{d[0] + a[0] * ga + b[0] * gb, d[1] + a[1] * ga + b[1] * gb, d[2] + a[2] * ga + b[2] * gb});
    }

    /** Ticks after first seeing a target during which aim is looser (SOLDIER-2: bots, not aimbots). */
    public static final int SETTLE = 20;
    public static final double SETTLE_MUL = 1.6;

    /**
     * SOLDIER-2 (user 11-09 "精度保持机器人水平：远距离散布大，移动中更散，近距离才准"): the kind's sigma x a distance factor
     * (gunners clamp(d/30, 0.5, 2.2), the marksman clamp(d/60, 0.6, 1.5)) x 2 while walking x 1.6 in the first second on a target.
     */
    public static double sigma(int kind, boolean walking, double dist, int onTarget) {
        int k = SoldierKind.clamp(kind);
        double f = k == SoldierKind.SNIPER ? clamp(dist / 60, 0.6, 1.5) : clamp(dist / 30, 0.5, 2.2);
        return sigma(k, walking) * f * (onTarget < SETTLE ? SETTLE_MUL : 1);
    }

    static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Sigma for this shot: the kind's, doubled while the shooter walks. */
    public static double sigma(int kind, boolean walking) {
        double s = SoldierKind.SIGMA_DEG[SoldierKind.clamp(kind)];
        return walking ? s * 2 : s;
    }

    /**
     * What a round met first along its ray. Distances from the muzzle, negative = nothing of that sort on the ray (within range).
     * A body behind a block or hull is not hit; a hull block in front of a body takes the round.
     */
    public static int judge(double bodyAt, double blockAt, boolean blockIsHull) {
        boolean body = bodyAt >= 0, block = blockAt >= 0;
        if (body && (!block || bodyAt <= blockAt)) return BODY;
        if (block) return blockIsHull ? HULL : BLOCK;
        return MISS;
    }

    /** Distance along the ray (origin o, unit dir d) to where it enters the box {minX,minY,minZ,maxX,maxY,maxZ}; -1 if it misses within range. */
    public static double enter(double[] o, double[] d, double[] box, double range) {
        double t0 = 0, t1 = range;
        for (int a = 0; a < 3; a++) {
            if (Math.abs(d[a]) < 1e-12) {
                if (o[a] < box[a] || o[a] > box[a + 3]) return -1;
                continue;
            }
            double ta = (box[a] - o[a]) / d[a], tb = (box[a + 3] - o[a]) / d[a];
            if (ta > tb) { double t = ta; ta = tb; tb = t; }
            t0 = Math.max(t0, ta);
            t1 = Math.min(t1, tb);
            if (t0 > t1) return -1;
        }
        return t0;
    }

    static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static double[] unit(double[] a) {
        double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return l < 1e-12 ? new double[]{0, 0, 1} : new double[]{a[0] / l, a[1] / l, a[2] / l};
    }
}
