package com.yourname.radaraddon.campaign.front;

import java.util.ArrayList;
import java.util.List;

/** Sunken scenery built in the same soil as the approach. Every occupied
 * column starts at -1. Walkable columns explicitly remove the old topsoil. */
public final class FrontShelter {
    public record Cell(int x, int y, int z, String state) {}
    // Read north to south. h/H are low and raised sections of one continuous
    // interior, # wall, v/V opening, d path, ! light, o/s/, successive banks.
    private static final String[] TIMBER = {
        ".............",
        "....,..,.....",
        "..,oosoo,....",
        ".,o#vv##os,..",
        ".o#hhhh##oo,.",
        ",oVhhhhhh#o,.",
        ".o#hhhhhhVoo,",
        ".s#hhhh##so,.",
        ".o#v#hh#o,...",
        ",ooos#d#oo,..",
        "..,oo!dso,...",
        "....,sdo,....",
        ".....,d,....."
    };
    private static final String[] STONE = {
        "....,ooo,....",
        "..,oo#v#os,..",
        ".,o##HHH##o,.",
        ".o#HHHHHHVo,.",
        ",oVHHHHHH#o,.",
        "o#hhhHHHH##o,",
        "sVhhhHHHhhh#o",
        "o#hh#HHHhhhVs",
        ",o##o#hh#hh#o",
        ".,so,#d#o#v#o",
        "...oo!dsoooo,",
        "....,sdo,,...",
        ".....,d,....."
    };

    private static final int WIDTH = 13;
    private final String[] blocks = new String[WIDTH * WIDTH * 6];
    private final String[] plan;
    private final boolean stone, mirrored;
    private final String timber;
    private final long seed;

    public static List<Cell> design(int stage, long seed) {
        if (stage != 3 && stage != 4) return List.of();
        return new FrontShelter(stage, seed).build();
    }

    private FrontShelter(int stage, long seed) {
        this.seed = seed;
        stone = stage == 4;
        mirrored = pattern(1, 0, 0) < 50;
        plan = stone ? STONE : TIMBER;
        timber = pattern(2, 1, 3) < 60 ? "spruce" : "dark_oak";
    }

    private int pattern(int x, int y, int z) {
        long h = seed + x * 73428767L + y * 912931L + z * 571L;
        h = (h ^ (h >>> 30)) * 0xbf58476d1ce4e5b9L;
        h = (h ^ (h >>> 27)) * 0x94d049bb133111ebL;
        return (int) Long.remainderUnsigned(h ^ (h >>> 31), 100);
    }

    private static int index(int x, int y, int z) {
        return ((y + 1) * WIDTH + z + 6) * WIDTH + x + 6;
    }

    private void put(int x, int y, int z, String state) {
        blocks[index(x, y, z)] = state;
    }

    private char at(int x, int z) {
        return Math.abs(x) > 6 || Math.abs(z) > 6 ? '.' : plan[z + 6].charAt(x + 6);
    }

    private boolean near(int x, int z, String marks) {
        return marks.indexOf(at(x - 1, z)) >= 0 || marks.indexOf(at(x + 1, z)) >= 0
                || marks.indexOf(at(x, z - 1)) >= 0 || marks.indexOf(at(x, z + 1)) >= 0;
    }

    private String rubble(int x, int y, int z) {
        int n = pattern(x, y, z);
        if (n < 19) return "tuff";
        if (n < 30) return "andesite";
        if (n < 45) return "cracked_stone_bricks";
        if (n < 54) return "mossy_cobblestone";
        if (n < 65) return "cobblestone";
        return "stone_bricks";
    }

    private String soil(int x, int y, int z) {
        int n = pattern(x, y, z);
        if (n < 22) return "packed_mud";
        if (n < 42) return "rooted_dirt";
        if (n < 58) return "mud";
        return "coarse_dirt";
    }

    private String beam(String axis) {
        return timber + "_log[axis=" + axis + "]";
    }

    private String inward(int x, int z) {
        if (Math.abs(z) >= Math.abs(x)) return z > 0 ? "north" : "south";
        return (x > 0) == mirrored ? "east" : "west";
    }

    private List<Cell> build() {
        for (int z = -6; z <= 6; z++) for (int x = -6; x <= 6; x++) {
            char c = at(x, z);
            if (c == '.') continue;
            if (c == ',' || c == 'o' || c == 's' || c == '!') bank(x, z, c);
            else if (c == 'd' || c == 'h' || c == 'H') room(x, z, c);
            else wall(x, z, c);
        }
        // Two small inlaid cloth patches on one timber end, no freestanding mast.
        put(-1, 1, 3, "red_wool");
        put(-1, 2, 3, "yellow_wool");
        put(-2, 0, -2, "lantern");
        List<Cell> out = new ArrayList<>(stone ? 600 : 420);
        for (int y = -1; y <= 4; y++) for (int z = -6; z <= 6; z++) for (int x = -6; x <= 6; x++) {
            String state = blocks[index(x, y, z)];
            if (state != null) out.add(new Cell(mirrored ? -x : x, y, z, state));
        }
        return List.copyOf(out);
    }

    private void room(int x, int z, char c) {
        boolean walk = x == 0 || c == 'd';
        put(x, -1, z, walk ? (z % 3 == 0 ? "packed_mud" : "spruce_planks") :
                (stone ? rubble(x, -1, z) : timber + "_planks"));
        put(x, 0, z, "air");
        put(x, 1, z, "air");
        if (c == 'd' && z > 3) return;
        int y = c == 'H' ? 3 : 2;
        if (y == 3) put(x, 2, z, "air");
        put(x, y, z, z % 3 == 0 ? beam("x") : stone ? "deepslate_bricks" : beam("z"));
        if (c != 'd') cover(x, y + 1, z, false);
    }

    private void wall(int x, int z, char c) {
        boolean opening = c == 'v' || c == 'V';
        boolean post = !opening && (near(x, z, "vVd") || pattern(x, 1, z) < 30);
        boolean high = stone && near(x, z, "H");
        String run = beam(Math.abs(x) > Math.abs(z) ? "z" : "x");
        put(x, -1, z, stone ? "cobblestone" : "packed_mud");
        put(x, 0, z, stone ? rubble(x, 0, z) : post ? beam("y") : run);
        if (opening) put(x, 1, z, c == 'v' ? "air" :
                stone ? "stone_brick_slab[type=top]" : "spruce_slab[type=top]");
        else put(x, 1, z, stone ? rubble(x, 1, z) : post ? beam("y") : run);
        put(x, 2, z, !stone ? post ? beam("y") : run :
                high ? rubble(x, 2, z) : "cobbled_deepslate");
        if (high) put(x, 3, z, "stone");
        if (z != 3 || Math.abs(x) > 1) cover(x, high ? 4 : 3, z, true);
    }

    private void cover(int x, int y, int z, boolean edge) {
        // A few continuous patches of turf taper into split planks and bare beams.
        int n = pattern(x, y, z);
        if (edge) {
            if (n < 30) return;
            if (n < 55) put(x, y, z, stone ? "cobblestone_slab" : "spruce_slab");
            else put(x, y, z, (n > 80 ? "mud_brick_stairs" : stone ? "stone_stairs" : "spruce_stairs") + "[facing=" + inward(x, z) + "]");
            return;
        }
        int hummock = pattern((x + 5) / 3, 7, (z + 5) / 3);
        if (n < 12) put(x, y, z, "spruce_slab");
        else if (hummock + n / 2 > 82) put(x, y, z, n > 60 ? "moss_block" : "grass_block");
        else if (n > 29) put(x, y, z, soil(x, y, z));
        else put(x, y, z, "mud_brick_slab");
    }

    private void bank(int x, int z, char c) {
        int n = pattern(x, 1, z);
        if (c == ',' && n < 35) return;
        put(x, -1, z, "dirt");
        put(x, 0, z, c == '!' ? beam("y") : soil(x, 0, z));
        if (c == '!') { put(x, 1, z, "lantern"); return; }
        if (c == ',') return;
        if (c == 's' || near(x, z, "vV") || n < 19) {
            put(x, 1, z, n < 55 ? "mud_brick_slab" : "sandstone_slab");
        } else if (near(x, z, "#") && n > 49) {
            put(x, 1, z, n > 78 ? "mud_bricks" : soil(x, 1, z));
            put(x, 2, z, stone && n > 70 ? "cobblestone_slab" : "mud_brick_slab");
        } else {
            put(x, 1, z, "mud_brick_stairs[facing=" + inward(x, z) + "]");
        }
    }
}
