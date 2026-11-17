package com.yourname.radaraddon.mixin.cbc;

import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;

/**
 * SFX-HIT-1 card 3.2-1: the single call site of calculateBlockPenetration in clipAndDamage (CBC 5.8.2: one call, :308).
 * The redirect calls the real (possibly overridden) method and hands its FINAL result to radaraddon's HitSfxBridge, so it
 * covers every AbstractCannonProjectile subclass, our HEAD early exits and MixinOwnCannonDestruction's RETURN rewrite.
 * Server side only; the result is returned unchanged. Bridge found by name (external mixins do not link our classes).
 */
// R1: priority 500 (below the default 1000) so another mod's @Redirect on the same call wins and ours is skipped quietly
@Mixin(value = AbstractCannonProjectile.class, remap = false, priority = 500)
public abstract class MixinCannonProjectileHitSfx {
    @Unique private static Method radar$hsfxHitBegin, radar$hsfxHitHit;
    @Unique private static boolean radar$hsfxHitLooked, radar$hsfxHitWarned;

    @Shadow(remap = false)
    protected abstract AbstractCannonProjectile.ImpactResult calculateBlockPenetration(ProjectileContext ctx, BlockState state, BlockHitResult hit);

    @Redirect(require = 0, method = "clipAndDamage", remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lrbasamoyai/createbigcannons/munitions/AbstractCannonProjectile;calculateBlockPenetration(Lrbasamoyai/createbigcannons/munitions/ProjectileContext;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/phys/BlockHitResult;)Lrbasamoyai/createbigcannons/munitions/AbstractCannonProjectile$ImpactResult;"))
    private AbstractCannonProjectile.ImpactResult radar$hsfxHitHitSfx(AbstractCannonProjectile self, ProjectileContext ctx, BlockState state, BlockHitResult hit) {
        Level level = self.level();
        boolean server = level != null && !level.isClientSide && radar$hsfxHitBridge();
        Object before = null;
        if (server) {
            try {
                BlockPos pos = hit == null ? null : hit.getBlockPos();
                before = pos != null && level.isLoaded(pos) ? level.getBlockState(pos) : null;
                radar$hsfxHitBegin.invoke(null, self);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                radar$hsfxHitWarn(ex);
                server = false;
            }
        }
        AbstractCannonProjectile.ImpactResult result = this.calculateBlockPenetration(ctx, state, hit);
        if (server && result != null) {
            try {
                radar$hsfxHitHit.invoke(null, self, state, hit, result.kinematics().name(), before);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                radar$hsfxHitWarn(ex);
            }
        }
        return result;
    }

    @Unique
    private static boolean radar$hsfxHitBridge() {
        if (!radar$hsfxHitLooked) {
            radar$hsfxHitLooked = true;
            org.slf4j.LoggerFactory.getLogger("radaraddon").info("[HITSFX] call-site redirect clipAndDamage active (SFX-HIT-1; require = 0: absent line = not applied on this CBC)");
            try {
                Object mod = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon").orElseThrow().getMod();
                Class<?> c = Class.forName("com.yourname.radaraddon.sfx.hit.HitSfxBridge", true, mod.getClass().getClassLoader());
                radar$hsfxHitBegin = c.getMethod("begin", Object.class);
                radar$hsfxHitHit = c.getMethod("cbcBlock", Object.class, Object.class, Object.class, String.class, Object.class);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                radar$hsfxHitWarn(ex);
            }
        }
        return radar$hsfxHitBegin != null && radar$hsfxHitHit != null && !radar$hsfxHitWarned;
    }

    @Unique
    private static void radar$hsfxHitWarn(Exception ex) {
        if (!radar$hsfxHitWarned) {
            radar$hsfxHitWarned = true;
            org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[HITSFX] CBC hit bridge unavailable; hit sounds from radaraddon are off", ex);
        }
    }
}
