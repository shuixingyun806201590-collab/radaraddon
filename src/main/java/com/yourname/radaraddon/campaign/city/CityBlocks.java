package com.yourname.radaraddon.campaign.city;

/**
 * CITY-4: Create and Create Big Cannons blocks the harbour uses (decoration only: nothing assembled or powered), each with a
 * vanilla stand-in for packs without the mod or a block state the mod does not accept. The game parses the plan's string, then
 * this fallback, then stone bricks.
 */
public final class CityBlocks {
    private CityBlocks() {}

    public static final String GIRDER = "create:metal_girder", PULLEY = "create:rope_pulley", ROPE = "create:rope", MAGNET = "create:pulley_magnet",
            MOUNT = "createbigcannons:cannon_mount", BREECH = "createbigcannons:steel_screw_breech", CHAMBER = "createbigcannons:built_up_steel_cannon_chamber",
            BARREL = "createbigcannons:built_up_steel_cannon_barrel", SHELL = "createbigcannons:he_shell", CARTRIDGE = "createbigcannons:big_cartridge";

    /** A vanilla block for a mod block (properties dropped), or the id itself when it is vanilla already. */
    public static String fallback(String id) {
        int b = id.indexOf('[');
        String base = b < 0 ? id : id.substring(0, b);
        if (base.startsWith("minecraft:")) return id;
        switch (base) {
            case GIRDER: return "minecraft:iron_bars";
            case PULLEY: return "minecraft:dark_oak_planks";
            case ROPE: return "minecraft:chain";
            case MAGNET: return "minecraft:iron_trapdoor";
            case MOUNT: return "minecraft:smooth_stone";
            case BREECH: case CHAMBER: return "minecraft:iron_block";
            case BARREL: return "minecraft:polished_basalt";
            case SHELL: case CARTRIDGE: return "minecraft:barrel";
            default: return "minecraft:stone_bricks";
        }
    }

    /** {@code id} with a facing property ("north"...), for the cannon parts. */
    static String facing(String id, String dir) {
        return id + "[facing=" + dir + "]";
    }
}
