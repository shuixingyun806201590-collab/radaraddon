package com.yourname.radaraddon.campaign;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Natural ground and plants of any mod, for campaign construction that may clear terrain but never a player's build (roads:
 * {@link CampaignRoadGround}; node pads: {@link CampaignBases#clearable}). Known by the worldgen tags and the vanilla plant base
 * classes, not by namespace: modpacks add their own stones, ores and vines (RD-3 round 11/12, log 10-31: create:limestone,
 * kaleidoscope_tavern:wild_grapevine, vintagedelight:salt), and a node pad on such ground used to fail as "obstructed" until the
 * node moved away (N-1, nodes relocating back and forth every 14 s).
 */
public final class CampaignNatural {
    private CampaignNatural() {}

    /** Untagged blocks a pack's world generation lays as ground (log 10-31: Vintage Delight's salt patch, salt blocks under salt layers). */
    private static final java.util.Set<String> DEPOSITS = java.util.Set.of("vintagedelight:salt_block");

    /** Stone, earth and sand that world generation lays (mods tag their natural stones for moss, azalea roots, dripstone and ores:
     *  Create's limestone, ochrum, veridium...); building blocks are in none of these tags. */
    public static boolean ground(BlockState s) {
        return s.is(BlockTags.MOSS_REPLACEABLE) || s.is(BlockTags.LUSH_GROUND_REPLACEABLE) || s.is(BlockTags.AZALEA_ROOT_REPLACEABLE)
                || s.is(BlockTags.DRIPSTONE_REPLACEABLE) || s.is(BlockTags.STONE_ORE_REPLACEABLES) || s.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)
                || s.is(BlockTags.BASE_STONE_NETHER) || s.is(net.minecraftforge.common.Tags.Blocks.STONE);
    }

    /** {@link #ground} or a known untagged deposit. */
    public static boolean groundOrDeposit(BlockState s) {
        return ground(s) || DEPOSITS.contains(name(s));
    }

    /** Plants of any mod by their vanilla base class: bushes, crops and wild crops, hanging and climbing vines, lichen, and layers
     *  lying on the ground like snow (Vintage Delight's salt). */
    public static boolean plant(BlockState s) {
        net.minecraft.world.level.block.Block b = s.getBlock();
        return b instanceof net.minecraft.world.level.block.BushBlock || b instanceof net.minecraft.world.level.block.GrowingPlantBlock
                || b instanceof net.minecraft.world.level.block.VineBlock || b instanceof net.minecraft.world.level.block.MultifaceBlock
                || b instanceof net.minecraft.world.level.block.SnowLayerBlock;
    }

    /** Leaves, logs, stems, branches and rooty soil by registry path (Dynamic Trees and the like keep no tags on some of them). */
    public static boolean treeName(BlockState s) {
        var key = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock());
        if (key == null) return false;
        String id = key.getPath();
        if (id.contains("stripped") || id.contains("plank") || id.contains("door") || id.contains("fence") || id.contains("sign") || id.contains("stairs") || id.contains("slab")) return false;
        return id.endsWith("leaves") || id.endsWith("_log") || id.endsWith("_stem") || id.contains("branch") || id.contains("rooty");
    }

    static String name(BlockState s) {
        var key = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock());
        return key == null ? "" : key.toString();
    }
}
