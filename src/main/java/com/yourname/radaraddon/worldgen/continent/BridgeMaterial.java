package com.yourname.radaraddon.worldgen.continent;

/** Shared, registry-free bridge palette. City plans store these exact states for the Create line builder. */
public enum BridgeMaterial {
    ASPHALT("deepslate_tiles"), WHITE("white_concrete"), GUARD("smooth_stone"),
    GREY("light_gray_concrete"), POLISHED("polished_andesite"), MASONRY("stone_bricks"), TUFF("tuff"),
    STEEL("deepslate_bricks"), CAP("polished_deepslate"), COPPER("oxidized_copper"),
    WEATHERED("waxed_weathered_copper"), BALLAST("gravel"), WARM("lantern"), RED("redstone_torch"),
    CABLE("chain[axis=y]"), BARS("iron_bars"),
    BARS_X("iron_bars[east=true,west=true]"), BARS_Z("iron_bars[north=true,south=true]"),
    CORBEL_N("polished_andesite_stairs[half=top,facing=north]"),
    CORBEL_E("polished_andesite_stairs[half=top,facing=east]"),
    CORBEL_S("polished_andesite_stairs[half=top,facing=south]"),
    CORBEL_W("polished_andesite_stairs[half=top,facing=west]");

    public final String state;
    private static final BridgeMaterial[] ALL = values();

    BridgeMaterial(String path) { state = "minecraft:" + path; }

    public static BridgeMaterial at(int index) { return ALL[index]; }
    static BridgeMaterial corbel(int facing) { return at(CORBEL_N.ordinal() + (facing & 3)); }
    static BridgeMaterial bars(int facing) { return (facing & 1) == 0 ? BARS_Z : BARS_X; }

    /** Keep all historic campaign op numbers; append the same material range to the two palettes. */
    public static String[] append(String[] previous, boolean states) {
        String[] result = java.util.Arrays.copyOf(previous, previous.length + ALL.length);
        for (BridgeMaterial m : ALL) result[previous.length + m.ordinal()] = states ? m.state : m.name();
        return result;
    }
}
