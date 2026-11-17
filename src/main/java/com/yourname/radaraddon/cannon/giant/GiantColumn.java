package com.yourname.radaraddon.cannon.giant;

import net.minecraft.resources.ResourceLocation;

/**
 * ROT-2b: one barrel column of a formed gun: slot index (GiantRules.SLOTS), barrel kind (0 thin / 1 wide / 2 large), number
 * of barrel blocks and the barrel block's id (drawn with that block's own model). Top-level record (render / tick data).
 */
public record GiantColumn(int slot, int kind, int length, ResourceLocation barrel) {
}
