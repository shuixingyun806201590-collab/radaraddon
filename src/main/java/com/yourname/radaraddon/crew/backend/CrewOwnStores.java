package com.yourname.radaraddon.crew.backend;

import net.minecraft.world.item.ItemStack;

/**
 * CREW-P3T (card 3.2): stores a gun carries itself (a turret's mounted containers), taken from before the vehicle's
 * ({@link TurretCrewRules#source}). Kinds are {@code CrewAmmoRules.AP / HE / CARTRIDGE} as {@code CrewAmmoStore.kind} sorts
 * them. Server thread. Top-level.
 */
public interface CrewOwnStores {
    /** {ap, he, carts} in these stores now. */
    int[] counts();

    /** A copy of one item of {@code kind} (nothing taken); empty if none. */
    ItemStack peek(int kind);

    /** One item of {@code kind} taken out; empty if none. */
    ItemStack take(int kind);
}
