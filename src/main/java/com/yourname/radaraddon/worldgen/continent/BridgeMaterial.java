package com.yourname.radaraddon.worldgen.continent;

/** Shared, registry-free bridge palette. City plans store these exact states for the line builder. */
public enum BridgeMaterial {
    ASPHALT("deepslate_tiles"), WHITE("white_concrete"), GUARD("smooth_stone"),
    GREY("light_gray_concrete"), POLISHED("polished_andesite"), MASONRY("stone_bricks"), TUFF("tuff"),
    STEEL("deepslate_bricks"), CAP("polished_deepslate"), WEB("deepslate_tiles"),
    BRACE("polished_andesite"), BALLAST("gravel"), WARM("lantern"), RED("redstone_torch"),
    CABLE("light_gray_stained_glass_pane"), GLASS("red_stained_glass"),
    POST("andesite_wall[up=true]"), ROD("end_rod"),
    CORBEL_N("polished_andesite_stairs[half=top,facing=north]"),
    CORBEL_E("polished_andesite_stairs[half=top,facing=east]"),
    CORBEL_S("polished_andesite_stairs[half=top,facing=south]"),
    CORBEL_W("polished_andesite_stairs[half=top,facing=west]"), SLAB("stone_slab[type=top]");

    public final String state;
    private static final BridgeMaterial[] ALL = values();

    BridgeMaterial(String path) { state = "minecraft:" + path; }

    public static BridgeMaterial at(int index) { return ALL[index]; }
    static BridgeMaterial corbel(int facing) { return at(CORBEL_N.ordinal() + (facing & 3)); }
    /** Keep all historic campaign op numbers; append the same material range to the two palettes. */
    public static String[] append(String[] previous, boolean states) {
        String[] result = java.util.Arrays.copyOf(previous, previous.length + ALL.length);
        for (BridgeMaterial m : ALL) result[previous.length + m.ordinal()] = states ? m.state : m.name();
        return result;
    }
}
