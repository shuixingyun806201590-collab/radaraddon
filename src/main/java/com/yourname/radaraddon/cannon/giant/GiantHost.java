package com.yourname.radaraddon.cannon.giant;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * ROT-2b: where a formed gun lives while its rotor runs — placed blocks in the world ({@link GiantWorldHost}) or a CBC
 * cannon mount's contraption ({@link GiantMountHost}). Points are in the gun frame's coordinates (world for placed blocks,
 * contraption-local on a mount). Top-level interface (tick path).
 */
public interface GiantHost {
    /** The next shell from the magazine, or EMPTY. */
    ItemStack takeShell();

    /** Fires shell out of the muzzle at frame point muzzle along the frame's forward; false = not fired (shell kept). */
    boolean fire(Vec3 muzzle, Vec3 forward, ItemStack shell);

    /** A round left column slot (effects / bookkeeping). */
    void shot(int slot);

    /** The trigger is on but the magazine is empty: a column passed the firing point with nothing in it (at = the breech there). */
    void dry(Vec3 at);
}
