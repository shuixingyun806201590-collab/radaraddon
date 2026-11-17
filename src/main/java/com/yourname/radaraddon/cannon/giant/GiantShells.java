package com.yourname.radaraddon.cannon.giant;

import com.yourname.radaraddon.compat.cbcms.CbcMsGiantShell;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

/**
 * ROT-2b: the gun's ammunition = CBCMS standard shells. Everything that touches CBCMS classes is in
 * {@link CbcMsGiantShell}, only reached when CBCMS is loaded (compile-only dependency). Top-level class.
 */
public final class GiantShells {
    private static Boolean loaded;

    private GiantShells() {}

    static boolean cbcms() {
        if (loaded == null) loaded = ModList.get() != null && ModList.get().isLoaded(GiantIds.CBCMS);
        return loaded;
    }

    public static boolean isShell(ItemStack stack) {
        return !stack.isEmpty() && cbcms() && CbcMsGiantShell.isStandardShell(stack);
    }

    /** One shell out of the muzzle along dir; false if it could not be made (then it is not used up). */
    static boolean fire(ServerLevel level, ItemStack shell, Vec3 muzzle, Vec3 dir, float spread) {
        return cbcms() && CbcMsGiantShell.fire(level, shell, muzzle, dir, spread);
    }
}
