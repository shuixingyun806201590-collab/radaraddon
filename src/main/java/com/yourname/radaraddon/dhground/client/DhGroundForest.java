package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundColours;
import com.yourname.radaraddon.dhground.DhGroundMaterial;
import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.dhground.DhGroundWater;
import java.util.Arrays;
import java.util.function.IntFunction;
import java.util.function.LongFunction;

/** One worker build from cached tile data. No camera orientation, clock, campaign or level reads. */
final class DhGroundForest {
    static final int LIMIT = 8192, CHECKS = 24576, RANGE = 7168;
    private static final int[] STEP = {64, 120, 200};
    private static final int[] INNER = {0, 1408, 3136}, OUTER = {1664, 3520, RANGE};
    private static final double MAX_SLOPE = 0.7;
    // Both rotations of the six lower vertices in far_mesh.vsh, at full visibility.
    private static final double[] RIM = {1, 0.866025, 0.5, 0, -0.5, -0.866025, -1, -0.866025, -0.5, 0, 0.5, 0.866025};

    @FunctionalInterface interface Reserved { boolean reserved(int x, int z); }
    @FunctionalInterface interface Sink {
        /** Bottom includes the buried skirt. False stops the build immediately. */
        boolean crown(int x, int z, double bottom, int rx, int rz, int height, int rgb, int style);
    }

    private final int cx, cz;
    private final LongFunction<DhGroundTile> lookup;
    private final IntFunction<DhGroundLook> looks;
    private final Reserved reserved;
    private final Sink sink;
    // Cache hits and misses, including negative tile coordinates, only until this build returns.
    private final long[] keys = new long[64 * DhGroundTile.TIERS];
    private final DhGroundTile[] tiles = new DhGroundTile[keys.length];
    private boolean missing;
    private int samples, emitted;

    private DhGroundForest(int cx, int cz, LongFunction<DhGroundTile> lookup, IntFunction<DhGroundLook> looks,
                           Reserved reserved, Sink sink) {
        this.cx = cx;
        this.cz = cz;
        this.lookup = lookup;
        this.looks = looks;
        this.reserved = reserved;
        this.sink = sink;
        Arrays.fill(keys, DhGroundTile.NONE_KEY);
    }

    /** True when the builder should recheck after the tile / biome cache warms up. */
    static boolean emit(int cx, int cz, LongFunction<DhGroundTile> lookup, IntFunction<DhGroundLook> looks,
                        Reserved reserved, Sink sink) {
        var pass = new DhGroundForest(cx, cz, lookup, looks, reserved, sink);
        pass.build();
        return pass.missing;
    }

    private boolean full() { return emitted >= LIMIT || samples >= CHECKS; }

    private void build() {
        // Cover every bearing with primary groups first. Extra lobes use a world hash for priority:
        // even a solid taiga that fills the page cannot lose a compass sector to traversal order.
        long[] groups = new long[LIMIT];
        int count = 0;
        for (int band = 0; band < STEP.length; band++) {
            int step = STEP[band], outer = OUTER[band];
            int x1 = Math.floorDiv(cx + outer, step), z1 = Math.floorDiv(cz + outer, step);
            for (int i = Math.floorDiv(cx - outer, step); i <= x1; i++) {
                for (int j = Math.floorDiv(cz - outer, step); j <= z1; j++) {
                    long bits = hash(i, j, band + 1);
                    int x = i * step + step / 2 + (int)(((bits & 255) - 128) * step / 324);
                    int z = j * step + step / 2 + (int)((((bits >>> 8) & 255) - 128) * step / 324);
                    int dx = x - cx, dz = z - cz, d2 = dx * dx + dz * dz;
                    // Stagger the handoffs. Positions, sizes and colours stay fixed as the player moves.
                    int lo = INNER[band], hi = outer;
                    if (band > 0) lo += (int)((bits >>> 16 & 255) * (OUTER[band - 1] - lo) / 256);
                    int edge = band + 1 < STEP.length ? INNER[band + 1] : RANGE - 512;
                    hi -= (int)((bits >>> 24 & 255) * (outer - edge) / 256);
                    if (d2 < lo * lo || d2 > hi * hi) continue;
                    if (place(x, z, band, false)) {
                        groups[count++] = (bits & 0xffffffff00000000L) | ((long)band << 28)
                                | ((dz + 8192) << 14) | (dx + 8192);
                    }
                    if (full()) return;
                }
            }
        }
        Arrays.sort(groups, 0, count);
        for (int side = 1; side >= -1; side -= 2) {
            for (int k = 0; k < count; k++) {
                long g = groups[k];
                int band = (int)(g >>> 28 & 3);
                int x = cx + (int)(g & 16383) - 8192, z = cz + (int)(g >>> 14 & 16383) - 8192;
                int along = side * (20 + 12 * band + (int)(g >>> 35 & 7));
                int cross = (int)(g >>> (side > 0 ? 38 : 43) & 31) - 16;
                x += (g & 1L << 32) != 0 ? along : cross;
                z += (g & 1L << 32) != 0 ? cross : along;
                if ((x - cx) * (x - cx) + (z - cz) * (z - cz) <= RANGE * RANGE) place(x, z, band, true);
                if (full()) return;
            }
        }
    }

    private DhGroundTile tile(int x, int z) {
        for (int tier = 0; tier < DhGroundTile.TIERS; tier++) {
            int span = DhGroundTile.size(tier);
            int i = Math.floorDiv(x, span), j = Math.floorDiv(z, span);
            int slot = tier * 64 + (i & 7) * 8 + (j & 7);
            long key = DhGroundTile.key(tier, i, j);
            if (keys[slot] != key) {
                keys[slot] = key;
                tiles[slot] = lookup.apply(key);
            }
            if (tiles[slot] != null) return tiles[slot];
        }
        missing = true;
        return null;
    }

    private boolean place(int x, int z, int band, boolean lobe) {
        samples++;
        DhGroundTile t = tile(x, z);
        if (t == null) return false;
        int cell = t.cell();
        double fx = (double)Math.floorMod(x, t.size()) / cell, fz = (double)Math.floorMod(z, t.size()) / cell;
        int i = (int)fx, j = (int)fz;
        int p = (int)(fx * DhGroundColours.SUB) * DhGroundColours.SIDE + (int)(fz * DhGroundColours.SUB);
        int truth = t.truth == null ? 0 : t.truth[p];
        boolean leaves = truth == DhGroundTile.TRUTH_LEAVES;
        if (truth != 0 && !leaves) return false;
        int id = t.biome(i, j), kind = DhGroundColours.GROUND;
        if (t.colours != null) {
            int index = DhGroundColours.palette(t.colours, p);
            if (index < t.palette.length) id = t.palette[index];
            kind = DhGroundColours.kind(t.colours, p);
        }
        // V9's second material plane distinguishes meadow, moss and woodland even
        // where the first plane says plains. Roads, exposed rock and water stay clear.
        boolean canopy = kind == DhGroundMaterial.LEAF || kind == DhGroundMaterial.CANOPY
                || kind == DhGroundMaterial.NEEDLES || kind == DhGroundMaterial.AZALEA;
        boolean meadow = kind == DhGroundMaterial.GRASS || kind == DhGroundMaterial.MOSS
                || kind == DhGroundMaterial.BLUE_FLOWERS || kind == DhGroundMaterial.YELLOW_FLOWERS
                || kind == DhGroundMaterial.HEATHER;
        if (!canopy && !meadow && kind != DhGroundColours.GROUND && kind != DhGroundColours.SNOW) return false;
        DhGroundLook look = id < 0 ? null : looks.apply(id);
        if (look == null && id >= 0) missing = true;
        if (look == null && !leaves && !canopy && !meadow) return false;
        if (look == null) look = DhGroundLook.UNKNOWN;
        boolean woods = canopy || look.lift > 0, snow = kind == DhGroundColours.SNOW || "SNOW".equals(look.material);
        if (!leaves && !woods && (snow || !"GRASS".equals(look.material))) return false;

        int y = t.height(i, j);
        if (y == DhGroundTile.NONE || DhGroundWater.middleTop(t, i, j) != DhGroundTile.NO_WATER) return false;
        int w = t.height(i - 1, j), e = t.height(i + 1, j), n = t.height(i, j - 1), s = t.height(i, j + 1);
        int rise = Math.max(Math.max(Math.abs(y - w), Math.abs(y - e)), Math.max(Math.abs(y - n), Math.abs(y - s)));
        if (rise > cell * MAX_SLOPE) return false;
        boolean bank = DhGroundWater.middleTop(t, i - 1, j) != DhGroundTile.NO_WATER
                || DhGroundWater.middleTop(t, i + 1, j) != DhGroundTile.NO_WATER
                || DhGroundWater.middleTop(t, i, j - 1) != DhGroundTile.NO_WATER
                || DhGroundWater.middleTop(t, i, j + 1) != DhGroundTile.NO_WATER;
        boolean ridge = y > t.sea + 14 && rise > cell * 0.045 && 4 * y - w - e - n - s >= 0;
        // Share the palette's 400 m clearings and copses. Outside those, keep flat pasture open.
        double patch = DhGroundPalette.noise(x, z, 400, 16);
        // A low floor gives even a flat 400 m clearing a few isolated groups. Retain
        // broad openings and put the bulk of the crowns on the darker woodland patches.
        double density = leaves ? 1 : woods && patch > -0.45 ? 0.86 : bank ? 0.52 : ridge ? 0.34
                : patch > 0.55 ? 0.4 : patch > 0.18 ? 0.2 : 0.05;
        long bits = hash(x, z, 91);
        // Build out both sides of selected groups, even where the next sample
        // just misses the ridge. Leave isolated grassland candidates sparse.
        if (lobe) density = Math.max(density, 0.71);
        if ((bits & 1023) >= density * 1024) return false;

        // Match the drawn triangles, including cell-centre fans and adaptive terrain.
        double ground = DhGroundColours.height(t, fx, fz) + 1;
        if (!Double.isFinite(ground) || ground < DhGroundColours.waterFace(t.sea)
                || DhGroundWater.local(t) && Double.isFinite(DhGroundWater.surface(t, fx, fz))) return false;
        int scale = 12 + 9 * band + (woods ? 3 : 0) - (lobe ? 4 : 0);
        int rx = scale + (int)(bits >>> 10 & 7), rz = scale + (int)(bits >>> 13 & 7);
        if (reserved.reserved(x, z) || reserved.reserved(x - rx, z) || reserved.reserved(x + rx, z)
                || reserved.reserved(x, z - rz) || reserved.reserved(x, z + rz)) return false;
        int height = 10 + 3 * band + (int)(bits >>> 16 & 7) + (woods ? 3 : 0) - (lobe ? 4 : 0);
        int bury = skirtDepth(x, z, ground, rx, rz, height);
        if (bury < 0) return false;
        int rgb = snow ? DhGroundPalette.mix(DhGroundPalette.SPRUCE, DhGroundPalette.SNOW, 0.23)
                : DhGroundPalette.woods(look);
        rgb = DhGroundLook.scale(rgb, 86 + (int)(bits >>> 19 & 31));
        emitted++;
        if (!sink.crown(x, z, ground - bury, rx, rz, height + bury, rgb, (int)(bits >>> 24 & 3))) emitted = LIMIT;
        return true;
    }

    private int skirtDepth(int x, int z, double ground, int rx, int rz, int height) {
        // A clump spans several cells. Neighbouring cell middles alone miss cliffs
        // on a diagonal, on adaptive triangles and across tile boundaries.
        double low = ground;
        for (int k = 0; k < RIM.length; k++) {
            double dx = rx * RIM[k], dz = rz * RIM[(k + 3) % RIM.length];
            int ix = (int)Math.floor(dx), iz = (int)Math.floor(dz);
            DhGroundTile t = tile(x + ix, z + iz);
            if (t == null) return -1;
            double fx = (Math.floorMod(x + ix, t.size()) + (dx - ix)) / t.cell();
            double fz = (Math.floorMod(z + iz, t.size()) + (dz - iz)) / t.cell();
            double edge = DhGroundColours.height(t, fx, fz) + 1;
            if (!Double.isFinite(edge) || edge < DhGroundColours.waterFace(t.sea)
                    || Math.abs(edge - ground) > MAX_SLOPE * Math.sqrt(dx * dx + dz * dz)
                    || edge - ground > height * 0.7) return -1;
            low = Math.min(low, edge);
        }
        // Leave one block below the low side for terrain blending and 1/4-block packing.
        // Keep the original 3..12 block skirt and the top relative to the centre.
        int depth = Math.max(3, (int)Math.ceil(ground - low) + 1);
        return depth <= 12 ? depth : -1;
    }

    private static long hash(int x, int z, int salt) {
        long h = x * 0x9e3779b97f4a7c15L + z * 0xd1b54a32d192ed03L + salt * 0x94d049bb133111ebL;
        h = (h ^ h >>> 30) * 0xbf58476d1ce4e5b9L;
        h = (h ^ h >>> 27) * 0x94d049bb133111ebL;
        return h ^ h >>> 31;
    }
}
