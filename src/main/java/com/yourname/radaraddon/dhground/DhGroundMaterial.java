package com.yourname.radaraddon.dhground;

/** Stable V2 material IDs. The original 0..7 ground and water classes are unchanged. */
public final class DhGroundMaterial {
    private DhGroundMaterial() {}

    public static final int ANDESITE = 8;
    public static final int BLACKSTONE = 9;
    public static final int BASALT = 10;
    public static final int SLATE = 11;
    public static final int ASH = 12;
    public static final int TUFF = 13;
    public static final int CALCITE = 14;
    public static final int CHALK = 15;
    public static final int ICE = 16;
    public static final int BLUE_ICE = 17;
    public static final int SNOWFIELD = 18;
    public static final int RUST = 19;
    public static final int OCHRE = 20;
    public static final int DANXIA = 21;
    public static final int GOLD = 22;
    public static final int SALT = 23;
    public static final int CLAY = 24;
    public static final int SANDSTONE = 25;
    public static final int GRANITE = 26;
    public static final int MAGMA = 27;
    public static final int MOSS = 28;
    public static final int LICHEN = 29;
    public static final int GRASS = 30;
    public static final int ROOTS = 31;
    public static final int MUD = 32;
    public static final int BARK = 33;
    public static final int LEAF = 34;
    public static final int CANOPY = 35;
    public static final int NEEDLES = 36;
    public static final int AZALEA = 37;
    public static final int AMETHYST = 38;
    public static final int PRISMARINE = 39;
    public static final int PEARL = 40;
    public static final int OBSIDIAN = 41;
    public static final int ROSE = 42;
    public static final int KARST = 43;
    public static final int MORAINE = 44;
    public static final int CAPE = 45;
    public static final int DELTA = 46;
    public static final int BLUE_FLOWERS = 47;
    public static final int YELLOW_FLOWERS = 48;
    public static final int HEATHER = 49;
    public static final int ASPHALT = 50;
    public static final int BALLAST = 51;
    /** 64..127 carry the vanilla road block's six-bit MapColor ID in the existing material byte.
     * Predictions never occupy the separately observed RGB plane. */
    public static final int RURAL_BASE = 64;

    public static boolean rural(int material) {
        return material >= RURAL_BASE && material < RURAL_BASE + 64;
    }

    /** Use the same column exposure/strata branch as WonderMesh without an RGB prediction overlay. */
    static int rock(int rgb, int family, int fallback) {
        return switch (rgb) {
            case 0x898989 -> ANDESITE;
            case 0x2f2334 -> BLACKSTONE;
            case 0x494658 -> BASALT;
            case 0x51485a -> SLATE;
            case 0x48494f -> ASH;
            case 0x6d7066 -> TUFF;
            case 0xe2e0d8 -> CALCITE;
            case 0xbebdbd -> CHALK;
            case 0x93b9fa -> ICE;
            case 0x729ffe -> BLUE_ICE;
            case 0xf4f9fa -> SNOWFIELD;
            case 0xba6321 -> RUST;
            case 0xa35425 -> OCHRE;
            case 0x985e43 -> DANXIA;
            case 0xba8523 -> GOLD;
            case 0xd2b2a1 -> SALT;
            case 0x4d3324 -> CLAY;
            case 0xd8ca93 -> SANDSTONE;
            case 0x966856 -> GRANITE;
            case 0x913f18 -> MAGMA;
            case 0x596e2d -> MOSS;
            case 0x70785a -> LICHEN;
            case 0x73a349 -> GRASS;
            case 0x926748 -> ROOTS;
            case 0x403b3f -> MUD;
            case 0x3c2e1a, 0x43321f, 0x735634 -> BARK;
            case 0x587c32 -> LEAF;
            case 0x345525 -> CANOPY;
            case 0x386049 -> NEEDLES;
            case 0x817051, 0xe6a9bd -> AZALEA;
            case 0x8964bf -> AMETHYST;
            case 0x335b4b, 0x63a396 -> PRISMARINE;
            case 0xb7dbd6, 0xe99543 -> PEARL;
            case 0x201a2d -> OBSIDIAN;
            case 0xa14e4e -> ROSE;
            case 0x807f7e -> family == 4 ? KARST : family == 0 ? MORAINE : DhGroundColours.STONE;
            case 0xdbcfa3 -> DhGroundColours.SAND;
            default -> fallback;
        };
    }
}
