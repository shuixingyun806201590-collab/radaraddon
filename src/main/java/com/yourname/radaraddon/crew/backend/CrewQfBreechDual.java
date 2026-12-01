package com.yourname.radaraddon.crew.backend;

import com.cainiao1053.cbcmoreshells.cannons.dual_cannon.DualCannonBlock;
import com.cainiao1053.cbcmoreshells.cannons.dual_cannon.IDualCannonBlockEntity;
import com.cainiao1053.cbcmoreshells.cannons.dual_cannon.breeches.quick_firing_breech.DualCannonQuickfiringBreechBlockEntity;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.DualCannonProjectileBlock;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBehavior;

import java.util.Set;

/**
 * LOADER-COMPAT-1 (user 12-02 "要适配所有炮弹"): CBC More Shells' dual cannon quick-firing breech for {@link CrewQfBreech}.
 * Its breech block entity has the same API as CBC's (toggleOpening / getOpenProgress / getOpenDirection / isOpen /
 * tickAnimation; opening time per instance), its cannon cells carry a CBC BigCannonBehavior, the chamber is the cell in
 * front of the breech as in CBC. Only called when cbcmoreshells is loaded ({@link #present}), so its classes are never
 * loaded without it. Server thread. Top-level.
 */
final class CrewQfBreechDual {
    private CrewQfBreechDual() {}

    private static Boolean present;

    static boolean present() {
        if (present == null) present = net.minecraftforge.fml.ModList.get() != null && net.minecraftforge.fml.ModList.get().isLoaded("cbcmoreshells");
        return present;
    }

    static boolean isBreech(@Nullable Object be) {
        return be instanceof DualCannonQuickfiringBreechBlockEntity;
    }

    private static DualCannonQuickfiringBreechBlockEntity b(Object be) {
        return (DualCannonQuickfiringBreechBlockEntity) be;
    }

    static int openProgress(Object be) { return b(be).getOpenProgress(); }
    static int openingTime(Object be) { return b(be).getOpeningTime(); }
    static int openDirection(Object be) { return b(be).getOpenDirection(); }
    static boolean isOpen(Object be) { return b(be).isOpen(); }
    static void toggle(Object be) { b(be).toggleOpening(); }
    static void tickAnimation(Object be) { b(be).tickAnimation(); }

    @Nullable
    static BigCannonBehavior behavior(@Nullable Object be) {
        return be instanceof IDualCannonBlockEntity d ? d.cannonBehavior() : null;
    }

    /** A dual-cannon projectile block (the dual cannon's round, not a CBC big-cannon ProjectileBlock). */
    static boolean isProjectile(Block block) {
        return block instanceof DualCannonProjectileBlock;
    }

    static void sync(Set<BlockPos> changed, AbstractContraptionEntity poce, Contraption cannon) {
        DualCannonBlock.writeAndSyncMultipleBlockData(changed, poce, cannon);
    }
}
