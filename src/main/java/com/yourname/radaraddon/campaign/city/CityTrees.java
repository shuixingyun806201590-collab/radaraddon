package com.yourname.radaraddon.campaign.city;

import java.util.Random;
import java.util.function.LongPredicate;

/** CITY-12 (user 11-03 "继续多样化升级"): street and garden trees (CityIdentity.TREES) and the separate wild fringe. */
final class CityTrees {
    private CityTrees() {
    }

    private static final String[] WOOD = {"oak", "dark_oak", "birch", "cherry"};
    private static final int[] TRUNK = {4, 5, 8, 3};
    private static final double[] VASE = {0, 0, 0, 0, 1.6, 2.4, 2.9, 2.6, 1.6};

    /**
     * A tree whose trunk stands on (x, y - 1, z), persistent leaves: a lime's round crown (linde), an elm's vase wider at the top
     * (iep), a poplar's slim column (populier), a flowering cherry's low cloud (sierkers). Leaves only on columns {@code allowed}
     * takes, into air, and 5 clear over a carriageway at its own level (on a slope it may stand higher than the tree).
     */
    static void tree(CityPlan plan, int x, int y, int z, int kind, LongPredicate allowed) {
        int trunk = TRUNK[kind];
        for (int k = 0; k < trunk; k++) plan.set(x, y + k, z, "minecraft:" + WOOD[kind] + "_log[axis=y]");
        String leaves = "minecraft:" + WOOD[kind] + "_leaves[distance=1,persistent=true]";
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++)
                for (int dy = 1; dy <= 10; dy++) {
                    int r2 = dx * dx + dz * dz;
                    if (r2 == 0 && dy < trunk) continue;
                    boolean in;
                    switch (kind) {
                        case CityIdentity.IEP: in = dy < VASE.length && r2 <= VASE[dy] * VASE[dy]; break;
                        case CityIdentity.POPULIER: in = dy >= 2 && (dy <= 8 ? r2 <= 1 : r2 == 0); break;
                        case CityIdentity.SIERKERS: in = dy >= 2 && dy <= 5 && r2 + (dy - 3) * (dy - 3) * 2 <= 6; break;
                        default: in = dy >= 3 && dy <= 6 && r2 + (dy - 4) * (dy - 4) <= 6 && !(r2 == 0 && dy < 5);
                    }
                    if (!in) continue;
                    long c = CityPlan.cell(x + dx, z + dz);
                    Integer sl = plan.street.get(c);
                    if (sl != null && plan.streetKind.get(c) != 1 && y + dy <= sl + 5) continue;
                    if (!allowed.test(c)) continue;
                    String cur = plan.get(x + dx, y + dy, z + dz);
                    if (cur == null || CityPlan.AIR.equals(cur)) plan.set(x + dx, y + dy, z + dz, leaves);
                }
    }

    // Wild trees have a live crown from the lower boughs to the leader. Radii in eighths
    // of a block, from bottom to top. Narrow waists separate successive needle whorls.
    private record Tier(int radius, int lean) {}

    private static final class Profile {
        final int trunk;
        final Tier[][] crowns = new Tier[3][];

        Profile(int trunk, int... radii) {
            this.trunk = trunk;
            // Resample once for saplings, mature trees and old trees.
            for (int age = -1; age <= 1; age++) {
                int layers = radii.length + age;
                Tier[] crown = crowns[age + 1] = new Tier[layers];
                for (int k = 0; k < layers; k++) {
                    int index = (k * (radii.length - 1) + (layers - 1) / 2) / (layers - 1);
                    int radius = radii[index] * (age < 0 ? 6 : 8 + age) / 8;
                    crown[k] = new Tier(radius, k * 8 / (layers - 1) - 2);
                }
            }
        }
    }

    private static final Profile OAK = new Profile(5, 12, 18, 20, 15, 6);
    private static final Profile BIRCH = new Profile(6, 8, 12, 15, 13, 9, 4);
    private static final Profile SPRUCE = new Profile(8, 18, 13, 16, 10, 13, 7, 9, 3);
    private static final Profile PINE = new Profile(9, 13, 16, 11, 14, 8, 3);
    private static final Profile DARK_OAK = new Profile(6, 14, 23, 26, 21, 14, 6);
    private static final Profile ACACIA = new Profile(5, 14, 23, 20, 9);
    private static final Profile JUNGLE = new Profile(9, 14, 20, 23, 21, 15, 8);
    private static final Profile WILLOW = new Profile(5, 18, 24, 22, 16, 7);
    private static final Profile CHERRY = new Profile(4, 15, 21, 22, 15, 6);

    /** Caller validates the stem. Neighbouring boughs stay inside the ungraded fringe and above local soil. */
    static void wild(CityPlan plan, String[] sp, int x, int y, int z, Random rng, LongPredicate ok,
                     CityColumns.SetView crown, CityTerrain u) {
        Profile shape = switch (sp[2]) {
            case CityNature.SLIM -> BIRCH;
            case CityNature.CONE -> SPRUCE;
            case CityNature.PINE -> PINE;
            case CityNature.BROAD -> DARK_OAK;
            case CityNature.FLAT -> ACACIA;
            case CityNature.TALL -> JUNGLE;
            case CityNature.WILLOW_SHAPE -> WILLOW;
            case CityNature.CLOUD -> CHERRY;
            default -> OAK;
        };
        int roll = rng.nextInt(100), age = roll < 22 ? -1 : roll < 84 ? 0 : 1;
        int trunk = shape.trunk + (age < 0 ? -2 : age > 0 ? (shape == WILLOW ? 1 : 3) : 0) + rng.nextInt(2);
        String log = "minecraft:" + sp[0] + "[axis=y]";
        String leaves = "minecraft:" + sp[1] + "[distance=1,persistent=true]";
        for (int k = 0; k < trunk; k++) plan.set(x, y + k, z, log);

        int[] wind = CityNature.EIGHT[rng.nextInt(8)];
        int salt = rng.nextInt();
        Tier[] tiers = shape.crowns[age + 1];
        int bottom = y + trunk + 2 - tiers.length;
        boolean needle = shape == SPRUCE || shape == PINE;
        int reach = age < 0 ? 3 : 4;
        int scale = wind[0] * wind[1] == 0 ? 8 : 6;
        for (int dx = -reach; dx <= reach; dx++)
            for (int dz = -reach; dz <= reach; dz++) {
                boolean centre = dx == 0 && dz == 0;
                // Lean into the leading bough and shorten the opposite shoulder. Split
                // the two side lobes in height to keep a distinct fork in silhouette.
                int along = (dx * wind[0] + dz * wind[1]) * scale;
                int across = (dz * wind[0] - dx * wind[1]) * scale;
                int lift = needle ? 0 : across >= 12 ? 1 : along <= -12 ? -1 : 0;
                int hash = salt ^ dx * 0x9E3779B9 ^ dz * 0x6C8E9CF5;
                hash = (hash ^ (hash >>> 16)) * 0x85EBCA6B;
                int edge = hash >>> 31;
                int px = x + dx, pz = z + dz;
                long cell = CityPlan.cell(px, pz);
                int floor = Integer.MIN_VALUE, first = Integer.MAX_VALUE;
                for (int k = 0; k < tiers.length; k++) {
                    int yy = bottom + k + lift;
                    if (centre) {
                        if (yy < y + trunk) continue;
                    } else {
                        int radius = tiers[k].radius + edge;
                        int a = needle ? along : along - tiers[k].lean;
                        if (a * a + across * across > radius * radius) continue;
                        if (floor == Integer.MIN_VALUE) {
                            if (!ok.test(cell)) break;
                            floor = u.ground(px, pz);
                        }
                        if (yy <= floor) continue;
                    }
                    String old = plan.get(px, yy, pz);
                    if (old != null && !CityPlan.AIR.equals(old)) continue;
                    plan.set(px, yy, pz, leaves);
                    if (yy < first) first = yy;
                }
                if (!centre && first == Integer.MAX_VALUE) continue;
                crown.add(cell);
                plan.natureCells.add(cell);
                // Uneven fringes of foliage with a single supported vine at their tip.
                if (shape != WILLOW || centre || dx * dx + dz * dz < 4 || (hash & 3) == 0) continue;
                int length = 1 + ((hash >>> 4) & 3);
                for (int k = 1; k <= length && first - k > floor; k++) {
                    if (plan.get(px, first - k, pz) != null) break;
                    plan.set(px, first - k, pz, k == length ? "minecraft:vine[up=true]" : leaves);
                }
            }
    }
}
