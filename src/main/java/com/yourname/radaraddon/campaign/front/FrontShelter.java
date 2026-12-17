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
        ".....,d,.....",
        "....,ods,....",
        "..,oosdo,....",
        ".,o#v#d#os,..",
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
        "....,odo,....",
        "..,oo#d#os,..",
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
    private final String[] blocks = new String[WIDTH * WIDTH * 9];
    private final String[] plan;
    private final boolean stone, mirrored;
    private final FrontRole role;
    private final String timber;
    private final long seed;

    public static List<Cell> design(int stage, long seed) {
        return design(stage, seed, stage == 3 ? FrontRole.LIGHT : FrontRole.HEAVY);
    }

    public static List<Cell> design(int stage, long seed, FrontRole role) {
        if (stage != 3 && stage != 4) return List.of();
        if ((stage == 3) != (role == FrontRole.LIGHT)) throw new IllegalArgumentException("Incompatible roof");
        return new FrontShelter(stage, seed, role).build();
    }

    public static int postHeight(FrontRole role) {
        return switch (role) { case LIGHT -> 5; case HEAVY -> 7; case GROUND -> 6; };
    }

    private FrontShelter(int stage, long seed, FrontRole role) {
        this.seed = seed;
        this.role = role;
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
        put(-3, 0, -2, "lantern");
        // Keep the entire centre passage open. The bench follows the timber
        // wall opposite a low shelf, a lamp and a few bound straw bales.
        for(int z=-1;z<=0;z++)
            put(stone?-4:-3,0,stone?z+1:z,"dark_oak_stairs[facing="+(mirrored?"east":"west")+"]");
        put(2, 0, -1, "stripped_spruce_log[axis=x]");
        put(2, 1, -1, "lantern");
        put(2, 0, 0, "hay_block[axis=x]");
        if (stone) {
            put(3, 0, 0, "brown_wool");
            put(4, 0, 2, "hay_block[axis=z]");
        }
        deck();
        List<Cell> out = new ArrayList<>(stone ? 600 : 420);
        for (int y = -1; y <= postHeight(role); y++) for (int z = -6; z <= 6; z++) for (int x = -6; x <= 6; x++) {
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
        if (c == 'd' && Math.abs(z) > 3) return;
        int y = c == 'H' ? 3 : 2;
        if (y == 3) put(x, 2, z, "air");
        put(x, y, z, z % 3 == 0 ? beam("x") : stone ? "deepslate_bricks" : beam("z"));
        if (c != 'd') cover(x, y + 1, z, false);
    }

    // Three small, solid plinths. A timber saddle, a stepped dark stone cap,
    // and a verdigris crossbeam all have a different outline from either side.
    private void deck() {
        int top = stone ? 4 : 3;
        for (int z = -1; z <= 1; z++) for (int x = -1; x <= 1; x++) {
            String material = switch (role) {
                case LIGHT -> x == 0 ? "spruce_planks" : beam("z");
                case HEAVY -> x*z == 0 ? "polished_andesite" : "polished_deepslate";
                case GROUND -> x*z == 0 ? "waxed_weathered_cut_copper" : "dark_oak_planks";
            };
            put(x, top, z, material);
        }
        if (role == FrontRole.HEAVY) {
            for (int x : new int[]{-2, 2}) for (int z = -1; z <= 1; z++) {
                put(x, 3, z, "stone_bricks");
                put(x, 4, z, z == 0 ? "polished_deepslate" : "polished_deepslate_slab");
            }
        } else if (role == FrontRole.GROUND) {
            for (int x = -1; x <= 1; x++) put(x, 4, -2, x == 0 ? "waxed_weathered_cut_copper" : "spruce_slab");
        }
        switch (role) {
            case LIGHT -> {
                put(0, 4, 0, "stripped_oak_log[axis=y]");
                put(0, 5, 0, "polished_basalt[axis=y]");
                put(-1, 4, 0, beam("x"));
                put(1, 4, 0, beam("x"));
                put(-1, 5, 0, "dark_oak_slab");
                put(1, 5, 0, "chain[axis=y]");
                put(0, 4, -1, "red_wool");
                put(0, 4, 1, "spruce_stairs[facing=north]");
            }
            case HEAVY -> {
                for (int x=-1;x<=1;x++) for (int z=-1;z<=1;z++)
                    put(x, 5, z, x*z==0 ? "polished_deepslate" : "deepslate_tile_slab");
                put(0, 6, 0, "polished_basalt[axis=y]");
                put(0, 7, 0, "chiseled_deepslate");
                for (int x : new int[]{-1,1}) {
                    put(x, 5, -1, "polished_blackstone");
                    put(x, 6, -1, "polished_blackstone_wall");
                    put(x, 7, -1, "chain[axis=y]");
                    put(x, 6, 0, "polished_deepslate_slab");
                }
                put(0, 5, 1, "red_wool");
                put(0, 6, 1, "yellow_wool");
            }
            case GROUND -> {
                put(0, 5, 0, "polished_basalt[axis=y]");
                put(0, 6, 0, "waxed_oxidized_cut_copper");
                for (int x : new int[]{-1,1}) {
                    put(x, 5, 0, "stripped_dark_oak_log[axis=y]");
                    put(x, 6, 0, "waxed_weathered_cut_copper_slab");
                }
                put(0, 5, -1, "waxed_weathered_cut_copper");
                put(0, 6, -1, "polished_basalt[axis=z]");
                for(int z=-2;z>=-4;z--) put(0,6,z,"chain[axis=z]");
                put(0, 5, 1, "red_wool");
            }
        }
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
