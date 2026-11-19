package com.yourname.radaraddon.crew.backend;

import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * CREW-P3T (card 3.2): the breech the crew loads one round at a time ({@link CrewAmmoPort}) - a CBC mount's (P3) or a turret
 * trunnion gun's ({@code TurretGroundPort}). CBC's own dry run / insert: the very same stack handed back = refused. Server
 * thread. Top-level.
 */
public interface CrewBreech {
    /** The ship the gun stands on; null: none now. */
    @Nullable
    Object ship();

    long shipId();

    /** One given round / cartridge through the breech ({@code simulate}: CBC's dry run); the same stack back = refused. */
    ItemStack insertItem(ItemStack stack, boolean simulate);
}
