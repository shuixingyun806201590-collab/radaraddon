package com.yourname.radaraddon.campaign.road;

import java.util.HashMap;
import java.util.Map;

/**
 * Cross-section of {@link #SECTION} centerline samples turned into block ops against the real ground: pavement (edge columns
 * sometimes broken for a worn look), shoulders, fill under the road (a retaining wall where the fill is tall), cut and
 * clearance above, bridge deck with rails and piers (GV-INT: the deck is the road width plus one column a side, pavement 5 +
 * shoulders 2 + 2 = 9, and the rails stand on the next column out, so the 5 m T-72 hull keeps 2 m a side between them; GV-2 plans with a
 * 0.75 m margin and the GV-1 driver holds a straight run within about 0.7 m). Ops are collected first and emitted only when no column touches a
 * block that must be kept (player build, block entity, protected), so a section is all-or-nothing: {@link #ops} returns false
 * and the builder marks the section blocked instead of leaving half a road through somebody's yard.
 */
public final class RoadSection {
    public static final int SECTION = 16;

    private RoadSection() {}

    /** @return false when the section must not be built (a KEEP block in its footprint); then nothing was emitted. */
    public static boolean ops(RoadLine line, int section, RoadParams p, RoadGroundProbe ground, long salt, RoadOps out) {
        int from = section * SECTION, to = Math.min(line.n, from + SECTION);
        if (from >= to) return true;
        int hw = p.halfWidth;
        // column -> {lateral, y, kind, sampleIndex}
        Map<Long, int[]> cols = new HashMap<>();
        for (int i = from; i < to; i++) {
            byte k = line.kind[i];
            if (!RoadKind.built(k)) continue;
            double nx = -line.dz[i], nz = line.dx[i];
            int reach = RoadKind.elevated(k) ? hw + 3 : hw + 1;   // bridges: 9-wide deck + a rail column each side
            for (int l = -reach; l <= reach; l++) {
                int x = (int) Math.round(line.x[i] + nx * l), z = (int) Math.round(line.z[i] + nz * l);
                put(cols, x, z, Math.abs(l), line.y[i], k, i);
            }
        }
        // close gaps on curves: a pavement column's 4-neighbours become at least shoulder
        for (int[] c : cols.values().toArray(new int[0][])) {
            if (c[0] > hw) continue;
            int x = c[4], z = c[5];
            put(cols, x + 1, z, c[0] + 1, c[1], (byte) c[2], c[3]);
            put(cols, x - 1, z, c[0] + 1, c[1], (byte) c[2], c[3]);
            put(cols, x, z + 1, c[0] + 1, c[1], (byte) c[2], c[3]);
            put(cols, x, z - 1, c[0] + 1, c[1], (byte) c[2], c[3]);
        }
        int[] buf = new int[64 * 5];
        int n = 0;
        for (int[] c : cols.values()) {
            int lateral = c[0], y = c[1], x = c[4], z = c[5];
            byte k = (byte) c[2];
            int i = c[3];
            int fr = ground.floor(x, z);
            boolean elevated = RoadKind.elevated(k);
            int top = Math.max(y + p.clearance - 1, elevated ? y : Math.min(fr - 1, y + 2 * p.cutLimit + p.clearance));
            if (elevated && lateral > hw) {
                // bridge shoulders and one more column are decked (9-wide deck); the outermost column carries the rail
                if (lateral > hw + 3) continue;
                int cls = ground.classify(x, y - 1, z);
                if (cls == RoadGroundProbe.KEEP) return false;
                buf = add(buf, n++, x, y - 1, z, RoadKind.OP_DECK, lateral);
                if (lateral == hw + 3) {
                    cls = ground.classify(x, y, z);
                    if (cls == RoadGroundProbe.KEEP) return false;
                    buf = add(buf, n++, x, y, z, RoadKind.OP_RAIL, lateral);
                } else {
                    for (int yy = y; yy <= top; yy++) {
                        cls = ground.classify(x, yy, z);
                        if (cls == RoadGroundProbe.KEEP) return false;
                        if (cls != RoadGroundProbe.AIR) buf = add(buf, n++, x, yy, z, RoadKind.OP_CLEAR, lateral);
                    }
                }
            } else if (lateral <= hw) {
                // clearance and cut above the pavement
                for (int yy = y; yy <= top; yy++) {
                    int cls = ground.classify(x, yy, z);
                    if (cls == RoadGroundProbe.KEEP) return false;
                    if (cls != RoadGroundProbe.AIR) buf = add(buf, n++, x, yy, z, RoadKind.OP_CLEAR, lateral);
                }
                if (elevated) {
                    buf = add(buf, n++, x, y - 1, z, RoadKind.OP_DECK, lateral);
                    if (lateral == hw - 1 && i % p.pierSpacing == 0)
                        for (int yy = y - 2; yy >= Math.max(ground.minY(), fr - 1) && yy >= y - 2 - 40; yy--) {
                            int cls = ground.classify(x, yy, z);
                            if (cls == RoadGroundProbe.KEEP) return false;
                            buf = add(buf, n++, x, yy, z, RoadKind.OP_PIER, lateral);
                            if (cls == RoadGroundProbe.NATURAL) break; // reached solid ground
                        }
                } else {
                    // fill from the real ground up to under the pavement
                    for (int yy = Math.max(ground.minY(), fr); yy <= y - 2; yy++) {
                        int cls = ground.classify(x, yy, z);
                        if (cls == RoadGroundProbe.KEEP) return false;
                        buf = add(buf, n++, x, yy, z, RoadKind.OP_FILL, lateral);
                    }
                    int cls = ground.classify(x, y - 1, z);
                    if (cls == RoadGroundProbe.KEEP) return false;
                    boolean edge = lateral == hw ? hash(x, z, salt) % 10 < 4 : lateral == hw - 1 && hash(x, z, salt) % 10 == 0;
                    buf = add(buf, n++, x, y - 1, z, edge ? RoadKind.OP_SURFACE_EDGE : RoadKind.OP_SURFACE, lateral);
                }
            } else if (!elevated) {
                // shoulder column: vegetation cleared, a step cut into a bank, fill or wall below when the road stands proud
                int shoulderTop = Math.min(top, y + 1);
                for (int yy = y; yy <= shoulderTop; yy++) {
                    int cls = ground.classify(x, yy, z);
                    if (cls == RoadGroundProbe.KEEP) return false;
                    if (cls == RoadGroundProbe.PLANT || (cls == RoadGroundProbe.NATURAL && yy == y)) buf = add(buf, n++, x, yy, z, RoadKind.OP_CLEAR, lateral);
                }
                if (fr <= y) {
                    int fillHeight = y - 1 - fr;
                    int op = fillHeight >= 3 ? RoadKind.OP_WALL : RoadKind.OP_FILL;
                    for (int yy = Math.max(ground.minY(), fr); yy <= y - 2; yy++) {
                        int cls = ground.classify(x, yy, z);
                        if (cls == RoadGroundProbe.KEEP) return false;
                        buf = add(buf, n++, x, yy, z, op, lateral);
                    }
                    int cls = ground.classify(x, y - 1, z);
                    if (cls == RoadGroundProbe.KEEP) return false;
                    if (cls != RoadGroundProbe.KEEP) buf = add(buf, n++, x, y - 1, z, fillHeight >= 3 ? RoadKind.OP_WALL : RoadKind.OP_SHOULDER, lateral);
                } else if (fr > y + 1) {
                    // cut bank beside the road: a drain at road level keeps the face tidy
                    int cls = ground.classify(x, y - 1, z);
                    if (cls == RoadGroundProbe.KEEP) return false;
                    buf = add(buf, n++, x, y - 1, z, RoadKind.OP_DRAIN, lateral);
                }
            }
        }
        for (int k = 0; k < n; k++) out.op(buf[k * 5], buf[k * 5 + 1], buf[k * 5 + 2], buf[k * 5 + 3], buf[k * 5 + 4]);
        return true;
    }

    private static void put(Map<Long, int[]> cols, int x, int z, int lateral, int y, byte kind, int i) {
        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        int[] c = cols.get(key);
        if (c == null) cols.put(key, new int[]{lateral, y, kind, i, x, z});
        else if (lateral < c[0]) { c[0] = lateral; c[1] = y; c[2] = kind; c[3] = i; }
    }

    private static int[] add(int[] buf, int n, int x, int y, int z, int kind, int lateral) {
        if ((n + 1) * 5 > buf.length) buf = java.util.Arrays.copyOf(buf, buf.length * 2);
        buf[n * 5] = x; buf[n * 5 + 1] = y; buf[n * 5 + 2] = z; buf[n * 5 + 3] = kind; buf[n * 5 + 4] = lateral;
        return buf;
    }

    static int hash(int x, int z, long salt) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ salt;
        h ^= h >>> 31; h *= 0x7FB5D329728EA185L; h ^= h >>> 27;
        return (int) (h & 0x7fffffff);
    }
}
