package com.yourname.radaraddon.worldgen.continent;

import java.util.Arrays;
import java.util.SplittableRandom;
import java.util.function.IntPredicate;

/** Scratch for one decoration worker. Negative cells are the axis of a log, positive cells
 * are leaf distance. The one-cell empty border keeps the support flood inside the array. */
final class ForestCrown {
    enum Form {
        OAK, OLD_OAK, BIRCH, CHERRY, DARK_OAK, AZALEA, ACACIA, JUNGLE, EMERGENT, BUSH,
        SPRUCE, PINE, GIANT_SPRUCE, GIANT_PINE, MANGROVE, SWAMP
    }
    static final byte X = -1, Y = -2, Z = -3;
    private static final byte BUD = 7;
    private static final int SIDE = 19, SLICE = SIDE * SIDE;
    private static final int[] NEIGHBOURS = {-1, 1, -SIDE, SIDE, -SLICE, SLICE};
    private static final double TURN = 2.399963229728653; // golden angle between successive shoots
    final byte[] cells = new byte[SLICE * 30];
    // 23 levels of up to four logs, six arms with at most 11 steps apiece.
    private static final int MAX_LEAVES = 384;
    final int[] order = new int[23 * 4 + 6 * 11 + MAX_LEAVES];
    int logs, size;
    private SplittableRandom random;
    private int skirt;
    private int bend, leanX, leanZ;

    static int index(int x, int y, int z) { return (y + 1) * SLICE + (z + 9) * SIDE + x + 9; }
    static int x(int p) { return p % SIDE - 9; }
    static int y(int p) { return p / SLICE - 1; }
    static int z(int p) { return p / SIDE % SIDE - 9; }

    void grow(Form form, int nativeHeight, boolean wide, long seed) {
        Arrays.fill(cells, (byte) 0);
        logs = size = 0;
        random = new SplittableRandom(seed);
        skirt = wide ? 4 : 2;
        int age = random.nextInt(3);
        int h = switch (form) {
            case BUSH -> 2;
            case AZALEA -> 5 + age;
            case OAK, SWAMP -> nativeHeight + 2 + age;
            case OLD_OAK -> 9 + nativeHeight / 3 + age;
            case BIRCH -> nativeHeight + 3 + age;
            case CHERRY, ACACIA -> nativeHeight + age;
            case DARK_OAK -> nativeHeight + 4 + age;
            case MANGROVE -> nativeHeight + 5 + age;
            case JUNGLE -> nativeHeight + 4 + age;
            case EMERGENT, GIANT_SPRUCE, GIANT_PINE -> 14 + nativeHeight / 4 + age;
            case PINE, SPRUCE -> nativeHeight + 4 + age;
        };
        h = Math.min(23, h);
        bend = h;
        leanX = leanZ = 0;
        boolean windswept = switch (form) {
            case ACACIA, MANGROVE, AZALEA, CHERRY -> true;
            case OAK, OLD_OAK, SWAMP, JUNGLE -> random.nextBoolean();
            case BIRCH -> random.nextInt(4) == 0;
            default -> false;
        };
        if (windswept && !wide) {
            bend = Math.max(3, h / 2 - random.nextInt(2));
            int tilt = random.nextBoolean() ? 1 : -1;
            if (random.nextBoolean()) leanX = tilt;
            else leanZ = tilt;
        }
        // All trees have a compact, unbranched foot. Old trunks taper above the first fork.
        for (int y = 0; y < h; y++) {
            if (y == bend) shoot(0, y, 0, leanX, y, leanZ);
            if (y <= bend) wood(0, y, 0, Y);
            else wood(leanX, y, leanZ, Y);
            if (wide) {
                if (y < h * 3 / 5) wood(1, y, 1, Y);
                if (y < h * 4 / 5) wood(1, y, 0, Y);
                if (y < h * 7 / 10) wood(0, y, 1, Y);
            }
        }
        switch (form) {
            case BUSH -> {
                skirt = 0;
                tuft(0, 1, 0, 2.0, 1.35, false);
                tuft(random.nextBoolean() ? 1 : -1, 1, 1, 1.5, 1.1, false);
            }
            case SPRUCE, PINE, GIANT_SPRUCE, GIANT_PINE -> conifer(h, wide, form == Form.PINE || form == Form.GIANT_PINE);
            default -> hardwood(form, h, wide);
        }
    }

    private void hardwood(Form form, int h, boolean wide) {
        boolean slim = form == Form.BIRCH;
        boolean flat = form == Form.ACACIA;
        boolean tropical = form == Form.JUNGLE || form == Form.EMERGENT;
        boolean trailing = form == Form.CHERRY || form == Form.MANGROVE || form == Form.SWAMP;
        boolean old = wide || form == Form.OLD_OAK || form == Form.EMERGENT || form == Form.DARK_OAK;
        double span = flat ? 2.65 : slim ? 1.58 : tropical ? 2.48 : old || trailing ? 2.32 : 1.93;
        double rise = flat ? 1.12 : slim ? 2.3 : tropical ? 1.55 : trailing ? 1.63 : 1.95;
        int forks = (old ? 5 : flat || h <= 6 ? 2 : 3) + random.nextInt(2);
        double angle = random.nextDouble(Math.PI * 2);
        int low = Math.max(wide ? 5 : 3, h * (tropical ? 7 : slim ? 6 : 5) / 10);
        for (int i = 0; i < forks; i++) {
            angle += TURN + random.nextDouble(-0.42, 0.42);
            double t = (double) i / forks;
            int start = Math.min(h - 2, low + (int) ((h - 2 - low) * t));
            double reach = (flat ? 3.8 : slim ? 2.25 : old ? 3.9 : 2.95)
                    * random.nextDouble(0.78, 1.13) * (1.0 - t * 0.25);
            int ax = start >= bend ? leanX : 0, az = start >= bend ? leanZ : 0;
            int x = ax + (int) Math.round(Math.cos(angle) * reach);
            int z = az + (int) Math.round(Math.sin(angle) * reach);
            int lift = flat ? 1 + random.nextInt(2) : slim ? 2 : 1 + random.nextInt(old ? 3 : 2);
            int end = Math.min(h, start + lift);
            shoot(ax, start, az, x, end, z);
            // A smaller offshoot breaks the silhouette of long arms and occasionally leaves
            // a window between the outer pad and the central crown.
            if (Math.abs(x) + Math.abs(z) >= 4 && random.nextBoolean()) {
                int dx = Math.abs(x) < Math.abs(z) ? (x > 0 ? -1 : 1) : 0;
                int dz = dx == 0 ? (z > 0 ? -1 : 1) : 0;
                shoot(x, end, z, x + dx, end + 1, z + dz);
                tuft(x + dx, end + 1, z + dz, span * 0.72, rise * 0.84, false);
            }
            tuft(x, end, z, span * random.nextDouble(0.8, 1.1), rise * random.nextDouble(0.8, 1.12), trailing);
        }
        tuft(leanX, h, leanZ, span + (old ? 0.4 : 0.15), rise + (flat ? 0 : 0.3), false);
    }

    private void conifer(int h, boolean wide, boolean pine) {
        int low = Math.max(wide ? 6 : 4, pine ? h * 3 / 5 : h / 3);
        double angle = random.nextDouble(Math.PI * 2);
        for (int y = low; y < h - 1; y += random.nextInt(2, 4)) {
            double t = (double) (h - y) / (h - low);
            double spread = (wide ? 3.2 : 2.32) * t + 0.46;
            int boughs = (wide ? 5 : 4) + random.nextInt(2);
            for (int i = 0; i < boughs; i++) {
                angle += TURN + random.nextDouble(-0.28, 0.28);
                double length = spread * random.nextDouble(0.65, 1.05);
                int x = (int) Math.round(Math.cos(angle) * length);
                int z = (int) Math.round(Math.sin(angle) * length);
                int level = y + random.nextInt(2);
                // Needles hang from short woody spurs. Most of a spray is soft foliage.
                if (i < 2 && length >= 1.7)
                    shoot(0, level, 0, Integer.signum(x), level, Integer.signum(z));
                tuft(x / 2, level, z / 2, 1.35, 1.2, false);
                tuft(x, level, z, 1.21 + t * 0.38, 1.22, !pine);
            }
        }
        tuft(0, h - 2, 0, pine ? 2.0 : 1.55, 2.15, false);
        tuft(0, h, 0, 1.05, 1.55, false);
        bud(0, h, 0);
        bud(0, h + 1, 0);
    }

    // Rasterise a sloping branch in face-connected steps. The axis follows each step.
    private void shoot(int x, int y, int z, int ex, int ey, int ez) {
        int dx = Math.abs(ex - x), dz = Math.abs(ez - z);
        int n = dx + dz, dy = ey - y;
        int ix = 0, iy = 0;
        for (int step = 1; step <= n; step++) {
            if (ix * n < step * dx - n / 2) {
                x += Integer.signum(ex - x);
                ix++;
                wood(x, y, z, X);
            } else {
                z += Integer.signum(ez - z);
                wood(x, y, z, Z);
            }
            while (iy * n < step * dy - n / 2) {
                wood(x, ++y, z, Y);
                iy++;
            }
        }
    }

    // Logs expose cut ends even at a right-angle fork. Wrap visible ends in bark.
    boolean bark(int p) {
        int step = cells[p] == X ? 1 : cells[p] == Z ? SIDE : SLICE;
        return cells[p + step] >= 0 || (y(p) > 0 && cells[p - step] >= 0);
    }

    private void wood(int x, int y, int z, byte axis) {
        int p = index(x, y, z);
        if (cells[p] < 0) return;
        cells[p] = axis;
        order[logs++] = p;
    }

    private void tuft(int cx, int cy, int cz, double radius, double height, boolean fringe) {
        double rx = radius * random.nextDouble(0.86, 1.13);
        double rz = radius * random.nextDouble(0.86, 1.13);
        int rxMax = (int) (rx * 1.14), rzMax = (int) (rz * 1.14), ryMax = (int) (height * 1.14);
        for (int z = -rzMax; z <= rzMax; z++) for (int x = -rxMax; x <= rxMax; x++) {
            double edge = x * x / (rx * rx) + z * z / (rz * rz);
            if (edge > 1.28) continue;
            int bottom = Integer.MAX_VALUE;
            for (int y = -ryMax; y <= ryMax; y++) {
                double d = edge + y * y / (height * height);
                if (d < 0.68 || d < 1.28 && random.nextDouble(0.68, 1.28) > d) {
                    bud(cx + x, cy + y, cz + z);
                    bottom = Math.min(bottom, cy + y);
                }
            }
            if (fringe && edge > 0.40 && bottom != Integer.MAX_VALUE && random.nextInt(4) == 0) {
                bud(cx + x, bottom - 1, cz + z);
                if (random.nextBoolean()) bud(cx + x, bottom - 2, cz + z);
            }
        }
    }

    private void bud(int x, int y, int z) {
        if (y < skirt) return;
        int p = index(x, y, z);
        if (cells[p] == 0) cells[p] = BUD;
    }

    /** Multi-source six-neighbour fill *after* obstruction checks. Only attached, short-path
     * leaves enter the write list. A blocked lobe cannot strand an unsupported tuft. */
    void connect(IntPredicate open) {
        size = logs;
        for (int i = 0; i < size && size - logs < MAX_LEAVES; i++) {
            int p = order[i];
            if (cells[p] == 6) break;
            byte distance = (byte) (i < logs ? 1 : cells[p] + 1);
            for (int step : NEIGHBOURS) {
                int q = p + step;
                if (cells[q] != BUD) continue;
                if (!open.test(q)) { cells[q] = 0; continue; }
                cells[q] = distance;
                order[size++] = q;
                if (size - logs == MAX_LEAVES) break;
            }
        }
    }
}
