package com.yourname.radaraddon.worldgen.continent;

import java.util.Arrays;
import java.util.EnumSet;

import static com.yourname.radaraddon.worldgen.continent.ContinentCountryside.*;

/** Run the production V8 bank and outcrop writers on synthetic surveys, without Minecraft. */
public final class BankChecks {
    private static final int WIDTH = 8192;
    private static final long SEED = 1234567;

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class Bank implements Output {
        final int[] claimed = new int[38];
        final EnumSet<Material> wet = EnumSet.noneOf(Material.class);
        final EnumSet<Material> dry = EnumSet.noneOf(Material.class);
        int x, y, z, depth, writes, highReeds, lowReeds;
        boolean lower, reed, marine, clear;
        Material expectedTop;
        long hash;

        // Cross the river at both source-height and one-block-higher banks. Include
        // brackish water, obstructed surfaces and shores without adjacent sources.
        long sample(boolean reverse) {
            long sum = 0;
            for (int n = 0; n < WIDTH; n++) {
                x = (reverse ? WIDTH - n - 1 : n) - WIDTH / 2;
                lower = (x & 2) == 0;
                clear = (x & 8) == 0;
                marine = (x & 16) == 0;
                boolean sand = (x & 64) == 0;
                boolean soil = !sand && (x & 32) != 0;
                boolean cut = (x & 128) == 0;
                for (z = -10; z < claimed.length; z++) {
                    writes = 0;
                    hash = 0;
                    depth = -z;
                    if (depth > 0) {
                        y = 64 - depth;
                        shallows(this, SEED, x, y, z, depth, marine, clear);
                    } else {
                        y = cut ? 66 : lower ? 65 : 64;
                        reed = !cut && (soil || sand) && z == 0 && (x & 1) != 0;
                        if (floodplain(this, SEED, x, y, z, z, soil, sand, reed, cut, reed && lower))
                            claimed[z]++;
                        else check(writes == 0, "Already decorated a column returned to the meadow");
                        check(expectedTop == null, "Orphan lower half");
                    }
                    sum += hash;
                }
            }
            for (int i = 0; i < claimed.length; i++) {
                double t = Math.min(1, i / 32.);
                double expected = 1 - t * t * (3 - 2 * t);
                check(Math.abs(claimed[i] / (double) WIDTH - expected) < .03, "Abrupt bank transition at " + i);
                if (i >= 32) check(claimed[i] == 0, "Bank reaches beyond 32 blocks");
            }
            check(claimed[0] == WIDTH && claimed[31] > 0, "Missing shoreline or outer transition");
            check(lowReeds > 0 && highReeds > 0, "Check both reed rooting heights");
            check(dry.containsAll(EnumSet.of(Material.SILT, Material.SAND, Material.LANE, Material.TRAIL,
                    Material.MOSSY, Material.GRASS, Material.FERN, Material.TALL_GRASS, Material.LARGE_FERN,
                    Material.CORNFLOWER, Material.BLUET, Material.DAISY)), "Missing bank materials: " + dry);
            check(wet.containsAll(EnumSet.of(Material.LILY, Material.WATER_GRASS, Material.SAND, Material.SILT)),
                    "Missing aquatic materials: " + wet);
            return sum;
        }

        @Override public void put(int wx, int wy, int wz, Material m) {
            check(wx == x && wz == z, "Bank writer crossed a column");
            hash = Long.rotateLeft(hash, 8) ^ mix(m.ordinal() + wy * 10000L, x, z);
            if (depth > 0) {
                wet.add(m);
                check(wy == y && (m == Material.SILT || m == Material.SAND)
                        || wy == y + 1 && depth >= 2 && depth <= 6 && m == Material.WATER_GRASS
                        || wy == y + depth + 1 && m == Material.LILY && !marine && clear && depth <= 3,
                        "Blocked source, unsuitable lily or invalid bed");
            } else {
                dry.add(m);
                check(m != Material.MUD && m != Material.BUSH && m != Material.SHRUB && m != Material.PEBBLE,
                        "Legacy mud, hedge or rubble on bank");
                check(wy >= y && wy <= y + 3, "Dry bank exceeded clearance");
                if (m == Material.SEDGE) {
                    check(reed && wy == 65 + writes, "Reed lacks adjacent water or continuous stem");
                    if (lower) lowReeds++;
                    else highReeds++;
                }
                if (m == Material.TALL_GRASS || m == Material.LARGE_FERN) {
                    check(expectedTop == null && wy == y + 1, "Invalid plant base");
                    expectedTop = m == Material.TALL_GRASS ? Material.TALL_GRASS_TOP : Material.LARGE_FERN_TOP;
                } else if (m == Material.TALL_GRASS_TOP || m == Material.LARGE_FERN_TOP) {
                    check(expectedTop == m && wy == y + 2, "Orphan or mismatched plant top");
                    expectedTop = null;
                }
            }
            writes++;
        }
    }

    private enum Terrain { FLAT, RIPPLE, SLOPE }

    private static long outcrops(Terrain terrain, boolean reverse) {
        long sum = 0;
        var materials = EnumSet.noneOf(Material.class);
        for (int seed = 0; seed < 32; seed++) {
            Site site = new Site(Use.QUARRY, -104, -136, 48, 48, mix(seed, 41, 88));
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
                int bx = site.x() - 8 + (reverse ? -dx : dx) * 16;
                int bz = site.z() - 8 + (reverse ? -dz : dz) * 16;
                int[] surface = new int[256];
                boolean[] reserved = new boolean[256], written = new boolean[256];
                long[] hash = {0};
                var plan = new ContinentCountryside(site, bx, bz, (x, y, z, m) -> {
                    check(terrain == Terrain.SLOPE, "Quarry generated on level grassland");
                    check((x & ~15) == bx && (z & ~15) == bz, "Cross-chunk quarry");
                    int i = (x & 15) + 16 * (z & 15);
                    check(surface[i] != BLOCKED && !reserved[i], "Protected or wet column overwritten");
                    check(y == surface[i] || y == surface[i] + 1 && m == Material.PEBBLE, "Artificial cliff");
                    written[i] = true;
                    materials.add(m);
                    hash[0] = Long.rotateLeft(hash[0], 8) ^ mix(m.ordinal() + y * 10000L, x, z);
                });
                for (int i = 0; i < 256; i++) {
                    int x = bx + (i & 15), z = bz + (i >> 4);
                    // Keep seed zero fully clear to catch the legacy central derrick.
                    int height = switch (terrain) {
                        case FLAT -> 74;
                        case RIPPLE -> 74 + (x & 1);
                        case SLOPE -> 120 + Math.floorDiv(x + z, 3);
                    };
                    surface[i] = plan.h[i] = seed != 0 && (mix(seed, x, z) & 63) == 0 ? BLOCKED : height;
                    reserved[i] = plan.bank[i] = seed != 0 && (mix(~seed, x, z) & 31) == 0;
                    plan.soil[i] = true;
                }
                plan.decorate(true);
                check(Arrays.equals(written, plan.used), "Incorrect footprint for meadow pass");
                sum += hash[0];
            }
        }
        if (terrain == Terrain.SLOPE)
            check(materials.containsAll(EnumSet.of(Material.ROCK, Material.ASH, Material.MOSSY, Material.LANE,
                    Material.PEBBLE, Material.TRAIL, Material.MOSS)), "Missing outcrop materials: " + materials);
        return sum;
    }

    public static void main(String[] args) {
        int plains = 0, hills = 0;
        for (int seed = 0; seed < 50000; seed++) {
            Site old = site(seed, 176, 176, .35, -.1, 900);
            Site current = site(seed, 176, 176, .35, -.1, 900, true);
            check(current.use() != Use.QUARRY, "V8 assigned quarry on plain");
            if (old.use() == Use.QUARRY) plains++;
            else check(old.equals(current), "Unrelated district changed");
            if (site(seed, 176, 176, .1, -.1, 900, true).use() == Use.QUARRY) hills++;
        }
        check(plains > 0 && hills > 0, "Missing legacy plain or modern hill fixtures");
        Bank bank = new Bank();
        check(bank.sample(false) == new Bank().sample(true), "Bank depends on traversal order");
        outcrops(Terrain.FLAT, false);
        outcrops(Terrain.RIPPLE, false);
        check(outcrops(Terrain.SLOPE, false) == outcrops(Terrain.SLOPE, true), "Outcrop depends on chunk order");
        System.out.printf("PASS V8 banks: %d/%d columns at 16 m, %d at 32 m. Quarries per 50000: legacy plains %d,"
                + " V8 plains 0, hills %d. Footprints and chunk order stable.%n",
                bank.claimed[16], WIDTH, bank.claimed[32], plains, hills);
    }
}
