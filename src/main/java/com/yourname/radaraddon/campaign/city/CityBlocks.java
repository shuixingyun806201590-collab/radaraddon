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
    /**
     * CITY-17 / RAIL-1: a mod block's stand-in from another mod, tried before {@link #fallback}: Steam 'n' Rails' wood tracks are
     * Create track blocks with other sleepers, so Create's own track (same shapes) where Steam 'n' Rails is missing; null when none.
     */
    public static String alternative(String id) {
        int b = id.indexOf('[');
        String base = b < 0 ? id : id.substring(0, b);
        if (base.startsWith("railways:track_") && !base.startsWith("railways:track_switch") && !base.equals("railways:track_coupler")) return "create:track" + (b < 0 ? "" : id.substring(b));
        return null;
    }

    public static String fallback(String id) {
        int b = id.indexOf('[');
        String base = b < 0 ? id : id.substring(0, b);
        if (base.startsWith("minecraft:")) return id;
        String props = b < 0 ? "" : id.substring(b);
        // CITY-6 Rotterdam templates: Create's framed windows and cut limestone (their shapes keep their orientation)
        if (base.startsWith("create:") && (base.endsWith("_window_pane") || base.endsWith("framed_glass_pane"))) return "minecraft:glass_pane";
        // CITY-17 / RAIL-1: without Create no track and no buffer stop (nothing in their place, {@link #alternative} first), the
        // station's block a stone in the platform's face
        if (base.startsWith("railways:track_") || base.equals("create:track") || (base.startsWith("railways:") && base.contains("buffer"))) return "minecraft:air";
        if (base.equals("create:track_station")) return "minecraft:stone_bricks";
        switch (base) {
            case "create:cut_limestone": return "minecraft:calcite";
            case "create:cut_limestone_stairs": return "minecraft:polished_diorite_stairs" + props;
            case "create:cut_limestone_slab": return "minecraft:polished_diorite_slab" + props;
            case "create:cut_limestone_wall": return "minecraft:diorite_wall";
            default: break;
        }
        switch (base) {
            case GIRDER: return "minecraft:iron_bars";
            case PULLEY: return "minecraft:dark_oak_planks";
            case ROPE: return "minecraft:chain";
            case MAGNET: return "minecraft:iron_trapdoor";
            case MOUNT: return "minecraft:smooth_stone";
            case BREECH: case CHAMBER: return "minecraft:iron_block";
            case BARREL: return "minecraft:polished_basalt";
            case SHELL: case CARTRIDGE: return "minecraft:barrel";
            // CITY-25: the anti-aircraft guns (CityFlak), pointing up
            case "createbigcannons:steel_quickfiring_breech": case "createbigcannons:steel_cannon_chamber": case "createbigcannons:steel_autocannon_breech": return "minecraft:iron_block";
            case "createbigcannons:steel_cannon_barrel": return "minecraft:polished_basalt";
            case "createbigcannons:steel_autocannon_recoil_spring": return "minecraft:chain";
            case "createbigcannons:steel_autocannon_barrel": return "minecraft:iron_bars";
            default: return "minecraft:stone_bricks";
        }
    }

    /** {@code id} with a facing property ("north"...), for the cannon parts. */
    static String facing(String id, String dir) {
        return id + "[facing=" + dir + "]";
    }
}
