package com.yourname.radaraddon.cannon.giant;

import com.yourname.radaraddon.compat.cbcms.CbcMsGiantShell;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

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
    static boolean fire(ServerLevel level, ItemStack shell, @Nullable GiantSpace space, Vec3 muzzle, Vec3 forward) {
        if (space == null || !cbcms()) return false;
        Vec3 at = space.point(muzzle);
        Vec3 dir = space.direction(at, muzzle.add(forward));
        return dir != null && CbcMsGiantShell.fire(level, shell, at, dir, GiantMaster.SPREAD);
    }
}
