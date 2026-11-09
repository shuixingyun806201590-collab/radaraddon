package com.yourname.radaraddon.campaign.city;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * CITY-33 (user 11-09 "城市会缓慢的修复 大概就是玩家离开之后 过了24小时就会修好（路面）被炸烂的房子会有脚手架装饰 48小时后就完全修好
 * 拆除脚手架"): the rules a built town mends itself by, pure; the game side is campaign.CampaignCityRepair.
 * <ul>
 * <li>A block an explosion breaks in a built town is recorded with the state it had and what it belonged to: open ground (a street,
 * a square, a quay, the fill under them) or a building ({@link #kind}).</li>
 * <li>Once nobody has been near the town for {@link #STREETS_AFTER} (24 Minecraft hours) since the damage, the ground goes back and
 * scaffolding goes up beside the buildings' broken blocks ({@link #scaffold}); after {@link #HOUSES_AFTER} (48 hours) the scaffolding
 * comes down and the buildings go back ({@link #due}). Somebody near the town starts the count again.</li>
 * <li>A block goes back only into an empty cell (air, fire, fluid), and only the town's own block as the town placed it, or common
 * ground ({@link #restore}): a player's block broken in a town is not given back.</li>
 * </ul>
 */
public final class CityRepair {
    private CityRepair() {}

    /** A Minecraft hour in ticks (a day is 24000). */
    public static final long HOUR = 1000;
    /** Quiet time after which the ground is mended and scaffolding goes up; after which the buildings are mended and it comes down. */
    public static final long STREETS_AFTER = 24 * HOUR, HOUSES_AFTER = 48 * HOUR;
    /** What a broken block belongs to. */
    public static final int GROUND = 0, BUILDING = 1;
    /** A record's stage: waiting; ground mended and scaffolding up; all mended and scaffolding down. */
    public static final int WAITING = 0, CREW = 1, MENDED = 2;
    /** A player within the town's radius plus NEAR keeps it from mending; damage is recorded within its radius plus MARGIN. */
    public static final int NEAR = 64, MARGIN = 16;
    /** Scaffold columns round one building's damage (a 16×16 column of chunks) and in one town at most. */
    public static final int SCAFFOLD_PER_CHUNK = 24, SCAFFOLD_PER_TOWN = 600;

    /** The stage due to damage done at {@code t} when the town has had nobody near since {@code quiet}. */
    public static int due(long now, long quiet, long t) {
        long d = now - Math.max(quiet, t);
        return d >= HOUSES_AFTER ? MENDED : d >= STREETS_AFTER ? CREW : WAITING;
    }

    /** The world as it stands (or stood), read-only. */
    public interface World {
        /** y of the highest block that stops movement (or holds a fluid) in the column, Integer.MIN_VALUE when unknown. */
        int top(int x, int z);

        boolean solid(int x, int y, int z);

        boolean air(int x, int y, int z);

        /** A cell to leave empty: other damage still to go back there (a crater in the street beside the house). */
        default boolean keep(int x, int y, int z) {
            return false;
        }
    }

    /**
     * GROUND or BUILDING for a block about to be broken (the world still whole). Ground: only solid blocks stand over it up to its
     * column's top, that top is within 2 of the lowest top in the 5×5 round it, and 3 solid blocks lie under it - a street, a square,
     * a quay, the fill under them. A wall, a floor under a ceiling, a roof, a lamp post, a bridge deck: a building's.
     */
    public static int kind(World w, int x, int y, int z) {
        int top = w.top(x, z);
        if (top == Integer.MIN_VALUE || top < y) return BUILDING;
        int low = top;
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) {
                int t = w.top(x + dx, z + dz);
                if (t != Integer.MIN_VALUE) low = Math.min(low, t);
            }
        if (top - low > 2) return BUILDING;
        for (int k = y + 1; k <= top; k++) if (!w.solid(x, k, z)) return BUILDING;
        for (int k = y - 1; k >= y - 3; k--) if (!w.solid(x, k, z)) return BUILDING;   // a flat roof, a deck over water: hollow under
        return GROUND;
    }

    /**
     * Whether a recorded block goes back: only into an empty cell ({@code empty}: air, fire, a fluid); a block of the town's journal
     * ({@code placed} its state id there, -1 when the town never placed one) only as the town placed it; any other only when it is
     * common ground ({@code ground}: dirt, stone, sand...). So a player's block broken in a town is not given back, nor one the town
     * placed and a player changed before the blast.
     */
    public static boolean restore(int recorded, int placed, boolean empty, boolean ground) {
        if (!empty) return false;
        if (placed >= 0) return placed == recorded;
        return ground;
    }

    /** Common ground (by block id, the path of its registry name): what an explosion's crater in the town is filled back with. */
    public static boolean ground(String id) {
        return GROUND_IDS.contains(id);
    }

    private static final Set<String> GROUND_IDS = Set.of("dirt", "coarse_dirt", "grass_block", "podzol", "rooted_dirt", "mud", "clay", "gravel",
            "sand", "red_sand", "sandstone", "red_sandstone", "stone", "cobblestone", "deepslate", "cobbled_deepslate", "tuff", "andesite",
            "diorite", "granite", "calcite", "terracotta", "snow_block", "moss_block", "dirt_path", "mycelium");

    /**
     * Scaffolding round a building's broken blocks ({x, y, z} each), the world as it stands now: columns {x, z, y0, y1} (y0..y1
     * inclusive) on the cells beside a broken block, standing on the first solid block under it and rising to one above the highest
     * broken block beside that cell - cut short under anything in the way, never on a broken block or other damage still to go back
     * ({@link World#keep}). Columns stand
     * at least 2 apart (no two in touching cells), tallest first; at most {@code max}.
     */
    public static List<int[]> scaffold(World w, List<int[]> broken, int max) {
        Set<Long> holes = new HashSet<>();
        for (int[] b : broken) holes.add(key(b[0], b[1], b[2]));
        Map<Long, Integer> want = new HashMap<>();   // column beside the damage -> highest broken block beside it
        for (int[] b : broken)
            for (int[] d : SIDES) {
                int x = b[0] + d[0], z = b[2] + d[1];
                if (holes.contains(key(x, b[1], z)) || w.keep(x, b[1], z) || !w.air(x, b[1], z)) continue;
                want.merge(col(x, z), b[1], Math::max);
            }
        List<int[]> cand = new ArrayList<>();
        for (Map.Entry<Long, Integer> en : want.entrySet()) {
            int x = (int) (en.getKey() >> 32), z = (int) (long) en.getKey(), hi = en.getValue() + 1;
            int floor = Integer.MIN_VALUE;
            for (int k = en.getValue(); k >= en.getValue() - 32; k--) if (w.solid(x, k, z)) { floor = k; break; }
            if (floor == Integer.MIN_VALUE) continue;
            int y0 = floor + 1, y1 = y0 - 1;
            for (int k = y0; k <= hi; k++) {
                if (!w.air(x, k, z) || holes.contains(key(x, k, z)) || w.keep(x, k, z)) break;
                y1 = k;
            }
            if (y1 >= y0) cand.add(new int[]{x, z, y0, y1});
        }
        cand.sort(Comparator.comparingInt((int[] c) -> -(c[3] - c[2])).thenComparingInt(c -> c[0]).thenComparingInt(c -> c[1]));
        List<int[]> out = new ArrayList<>();
        for (int[] c : cand) {
            if (out.size() >= max) break;
            boolean close = false;
            for (int[] o : out) if (Math.abs(o[0] - c[0]) <= 1 && Math.abs(o[1] - c[1]) <= 1) { close = true; break; }
            if (!close) out.add(c);
        }
        return out;
    }

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    static long col(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }
}
