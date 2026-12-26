package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundColours;
import com.yourname.radaraddon.dhground.DhGroundTile;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.LongFunction;

/** Synthetic, immutable FarMesh inputs only. No biome registry, world, GL or campaign plan needed. */
public final class ForestGeometryChecks {
    private static int checks;
    private static final int X = -1701, Z = 333;
    private static final DhGroundForest.Reserved FREE = (x,z) -> false;
    private static final DhGroundLook GRASS = DhGroundLook.UNKNOWN;

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }

    private static DhGroundLook look(int rgb, String material, int lift) throws ReflectiveOperationException {
        var ctor = DhGroundLook.class.getDeclaredConstructor(int.class, String.class, int.class, int.class);
        ctor.setAccessible(true);
        return ctor.newInstance(rgb, material, lift, 0);
    }

    private static LongFunction<DhGroundTile> terrain(int base, int kind, int truth, boolean river, boolean ridge) {
        int size = DhGroundTile.LATTICE * DhGroundTile.LATTICE;
        short[] y = new short[size], wet = new short[size], biome = new short[64];
        Arrays.fill(y, (short)base);
        Arrays.fill(wet, DhGroundTile.NO_WATER);
        // Tier 2 has 32 m cells. Dry banks on both sides of the raised, two-cell river.
        for (int i = -1; i <= 8; i++) for (int j = -1; j <= 8; j++) {
            int a = DhGroundTile.at(i, j);
            if (river && (i == 3 || i == 4)) wet[a] = (short)(base + 5);
            if (ridge) y[a] += (short)(3 * Math.min(i, 7-i));
        }
        int side = DhGroundColours.SIDE;
        byte[] colours = new byte[side*side];
        int[] actual = new int[colours.length];
        Arrays.fill(colours, DhGroundColours.code(0, kind));
        Arrays.fill(actual, truth);
        short[] palette = {2};
        return key -> DhGroundTile.keyTier(key) != 2 ? null :
                new DhGroundTile(2, DhGroundTile.keyX(key), DhGroundTile.keyZ(key), (short)63, (short)-64,
                        y, biome, palette, colours, actual, null, null, null, null, null, river ? wet : null);
    }

    private record Crown(int x, int z, double y, int rx, int rz, int h, int rgb, int style) {}
    private static final class Pass implements DhGroundForest.Sink {
        private int samples, calls, styleBits, quadrants, total, limit = Integer.MAX_VALUE;
        private boolean missing;
        private final Set<Crown> crowns = new HashSet<>();

        Pass run(int cx, int cz, LongFunction<DhGroundTile> tiles, DhGroundLook look, DhGroundForest.Reserved reserve) {
            missing = DhGroundForest.emit(cx, cz, key -> { calls++; return tiles.apply(key); },
                    id -> { samples++; return id == 2 ? look : null; }, reserve, this);
            check(samples <= DhGroundForest.CHECKS && calls <= 9 * DhGroundForest.CHECKS, "tile budget");
            check(total <= DhGroundForest.LIMIT, "instance budget");
            return this;
        }

        @Override public boolean crown(int x, int z, double y, int rx, int rz, int h, int rgb, int style) {
            total++;
            quadrants |= 1 << ((x > X ? 1 : 0) + (z > Z ? 2 : 0));
            styleBits |= 1 << style;
            crowns.add(new Crown(x, z, y, rx, rz, h, rgb, style));
            return total < limit;
        }
    }

    private static Pass sample(LongFunction<DhGroundTile> terrain, DhGroundLook look) {
        return new Pass().run(X, Z, terrain, look, FREE);
    }

    public static void main(String[] args) throws Exception {
        var forest = look(0x436a35, "LEAVES", 4);
        var snow = look(0xf0f5f5, "SNOW", 4);
        var land = terrain(93, 0, 0, false, false);
        var dense = sample(land, forest);
        check(!dense.missing && dense.total >= 5000 && dense.styleBits == 15 && dense.quadrants == 15, "dense forest all directions");
        check(dense.crowns.stream().allMatch(c -> Math.hypot(c.x-X, c.z-Z) <= 7168 && c.y < 94 && c.y + c.h > 94
                && c.rx > 0 && c.rz > 0 && c.rgb > 0 && c.rgb <= 0xffffff
                && (c.rgb >> 8 & 255) > (c.rgb >> 16)), "anchored dark green crowns");
        check(dense.crowns.equals(sample(land, forest).crowns), "stationary repeat");
        var next = new Pass().run(X+384, Z, land, forest, FREE);
        long stable = dense.crowns.stream().filter(c -> Math.hypot(c.x-X, c.z-Z) < 800).filter(next.crowns::contains).count();
        long near = dense.crowns.stream().filter(c -> Math.hypot(c.x-X, c.z-Z) < 800).count();
        check(near > 100 && stable > 0.9 * near, "camera translation keeps inner world positions");
        short[] corners = new short[DhGroundTile.CORNERS * DhGroundTile.CORNERS];
        Arrays.fill(corners, (short)83);
        var fans = sample(key -> {
            var t = land.apply(key);
            return t == null ? null : new DhGroundTile(t.tier, t.tx, t.tz, t.sea, t.floor, t.heights,
                    t.biomes, t.palette, t.colours, t.truth, corners);
        }, forest);
        check(fans.total > 0 && fans.crowns.stream().allMatch(c -> {
            int radius = Math.max(Math.abs(Math.floorMod(c.x, 32) - 16), Math.abs(Math.floorMod(c.z, 32) - 16));
            return Math.abs(c.y + 3 - (94 - 10 * radius / 16.0)) < 1e-6;
        }), "root height follows triangles at raised cell centres");
        var pasture = sample(land, GRASS);
        var banks = sample(terrain(93, 0, 0, true, false), GRASS);
        var ridge = sample(terrain(93, 0, 0, false, true), GRASS);
        check(pasture.total < dense.total / 5 && banks.total > pasture.total && ridge.total > pasture.total, "banks and ridges favoured");
        check(banks.crowns.stream().noneMatch(c -> Math.floorMod(c.x, 256) / 32 == 3 || Math.floorMod(c.x, 256) / 32 == 4),
                "no raised river crowns");
        check(sample(terrain(46, 0, 0, false, false), forest).total == 0, "sea");
        check(sample(terrain(93, DhGroundColours.WATER, 0, false, false), forest).total == 0, "water texels");
        check(sample(terrain(93, DhGroundColours.SNOW, 0, false, false), snow).total > 0, "snowy taiga");
        check(sample(terrain(93, DhGroundColours.SAND, 0, false, false), forest).total == 0, "sand");
        check(sample(terrain(93, 0, DhGroundTile.TRUTH_RGB | 0xabcdef, false, false), forest).total == 0, "known non-leaf surface");
        check(sample(terrain(93, 0, DhGroundTile.TRUTH_LEAVES, false, false), GRASS).total > 5000, "known leaves beat grass biome");
        var protectedLand = new Pass().run(X, Z, land, forest, (x,z) -> x < 300);
        check(protectedLand.total > 0 && protectedLand.crowns.stream().allMatch(c -> c.x - c.rx >= 300), "protected city");
        var empty = sample(key -> null, forest);
        check(empty.missing && empty.total == 0, "no invented tiles");
        var uncached = sample(land, null);
        check(uncached.missing && uncached.total == 0, "no invented biomes");
        var cut = new Pass();
        cut.limit = 4;
        cut.run(X, Z, land, forest, FREE);
        check(cut.total == 4 && cut.samples < 200, "immediate sink stop");
        System.out.println("PASS forest " + checks + " checks, forest=" + dense.total + " pasture=" + pasture.total
                + " river=" + banks.total + " ridge=" + ridge.total + " stable=" + stable + "/" + near
                + " samples=" + dense.samples + " lookups=" + dense.calls);
    }
}
