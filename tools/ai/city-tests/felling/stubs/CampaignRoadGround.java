package com.yourname.radaraddon.campaign;

import net.minecraft.world.level.block.state.BlockState;

/** Offline stand-in: the tree-by-name rule of CampaignNatural.treeName (block tags are not bound offline). */
final class CampaignRoadGround {
    static boolean treeName(BlockState s) {
        var key = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock());
        if (key == null) return false;
        String id = key.getPath();
        if (id.contains("stripped") || id.contains("plank") || id.contains("door") || id.contains("fence") || id.contains("sign") || id.contains("stairs") || id.contains("slab")) return false;
        return id.endsWith("leaves") || id.endsWith("_log") || id.endsWith("_stem") || id.contains("branch") || id.contains("rooty");
    }
}
