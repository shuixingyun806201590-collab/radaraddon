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

    /** The world as it stands (or stood), read-only; a cell in a chunk not loaded reads as neither solid nor air. */
    public interface World {
        /** Stops movement (blocksMotion). */
        boolean solid(int x, int y, int z);

        boolean air(int x, int y, int z);

        /** Covers what is under it: solid, and not leaves (a street under a tree's crown is still out of doors). */
        default boolean cover(int x, int y, int z) {
            return solid(x, y, z);
        }

        /** A cell to leave empty: other damage still to go back there (a crater in the street beside the house). */
        default boolean keep(int x, int y, int z) {
            return false;
        }
    }

    /** How far under a block a room makes it a building's (a flat roof 3 and 4 layers thick, its frieze, over the rooms). */
    public static final int ROOM_UNDER = 4;

    /** How high over a walking surface a roof still makes it indoors (a hall's ceiling; a cornice higher up does not). */
    public static final int COVER = 10;

    /**
     * GROUND or BUILDING for a block about to be broken (the world still whole). Ground - a street, a square, a quay, the fill under
     * them - when all of:
     * <ol>
     * <li>3 solid blocks under it: not a floor over a room, a roof, a deck over water;</li>
     * <li>the walking surface over it (the top of its solid run, however deep the fill: within 32) with 4 of the 9 cells of its 3×3
     * solid from under the surface down to the block (3 at least, 8 at most): not a post, a wall's top, standing up from the
     * ground;</li>
     * <li>no covered air (a room) in the 5×5 round it from its height up to its surface (6 rows at most), nor in the 3×3 under it
     * ({@link #ROOM_UNDER} rows): not a party wall between two houses however thick, nor a flat roof of slabs, tiles and a glazed
     * band over its rooms (a street over a lower terrace's houses beside it still ground);</li>
     * <li>out of doors: nothing covering the surface within {@link #COVER} (leaves do not), or 3 of its 8 neighbours so (the
     * pavement under an awning or a balcony beside the street) - a floor under a roof is a building's.</li>
     * </ol>
     * User 11-12 bench (CityBlastChecks, 13 towns on synthetic and real ground): the first rule (the column's top within 2 of the
     * lowest round it, solid up to it) made 11-29% of the street paving and its fill a building's - under cornices and balconies,
     * beside a terrace's drop, fill deeper than 4 on hills and quays.
     */
    public static int kind(World w, int x, int y, int z) {
        int top = y;
        while (top < y + 32 && w.solid(x, top + 1, z)) top++;
        if (w.solid(x, top + 1, z)) return BUILDING;
        for (int k = y - 1; k >= y - 3; k--) if (!w.solid(x, k, z)) return BUILDING;
        int held = 0, lowest = Math.max(Math.min(top - 3, y), top - 8);
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                boolean on = true;
                for (int k = top - 1; k >= lowest && on; k--) on = w.solid(x + dx, k, z + dz);
                if (on) held++;
            }
        if (held < 4) return BUILDING;
        for (int k = y - ROOM_UNDER; k < Math.min(top, y + 6); k++) { // a room beside it, or right under it (a flat roof): a building's
            int r = k < y ? 1 : 2;
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++)
                    if (w.air(x + dx, k, z + dz) && !open(w, x + dx, k, z + dz)) return BUILDING;
        }
        if (open(w, x, top, z)) return GROUND;
        int open = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if ((dx != 0 || dz != 0) && open(w, x + dx, top, z + dz)) open++;
        return open >= 3 ? GROUND : BUILDING;
    }

    /** Nothing covers (x, z) within COVER over y. */
    static boolean open(World w, int x, int y, int z) {
        for (int k = y + 1; k <= y + COVER; k++) if (w.cover(x, k, z)) return false;
        return true;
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
