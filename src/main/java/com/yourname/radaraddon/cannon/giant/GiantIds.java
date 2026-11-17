package com.yourname.radaraddon.cannon.giant;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * ROT-2b: other mods' blocks the gun is built from or stands on, by id only (no hard dependency): CBCMS steel single-cannon
 * barrels (thin / wide / large), CBC's cannon mount. Top-level class.
 */
public final class GiantIds {
    public static final String CBCMS = "cbcmoreshells";
    public static final ResourceLocation[] BARRELS = {
            new ResourceLocation(CBCMS, "steel_single_cannon_barrel"),
            new ResourceLocation(CBCMS, "wide_steel_single_cannon_barrel"),
            new ResourceLocation(CBCMS, "large_steel_single_cannon_barrel")};
    public static final ResourceLocation CBC_MOUNT = new ResourceLocation("createbigcannons", "cannon_mount");

    private GiantIds() {}

    /** 0 thin / 1 wide / 2 large, or -1. */
    public static int barrelKind(BlockState state) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        if (id == null) return -1;
        for (int i = 0; i < BARRELS.length; i++) if (BARRELS[i].equals(id)) return i;
        return -1;
    }

    public static boolean isCbcMount(BlockState state) {
        return CBC_MOUNT.equals(ForgeRegistries.BLOCKS.getKey(state.getBlock()));
    }

    public static ResourceLocation id(Block b) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(b);
        return id == null ? new ResourceLocation("minecraft", "air") : id;
    }
}
