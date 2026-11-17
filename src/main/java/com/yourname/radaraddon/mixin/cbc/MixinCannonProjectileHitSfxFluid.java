package com.yourname.radaraddon.mixin.cbc;

import java.lang.reflect.Method;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;

/** SFX-HIT-1 card 3.2-3: water entry of any CBC round (our naval shells call super, so they come here too). Server only. */
@Mixin(value = AbstractCannonProjectile.class, remap = false)
public abstract class MixinCannonProjectileHitSfxFluid {
    @Unique private static Method radar$hsfxFluidFluid;
    @Unique private static boolean radar$hsfxFluidLooked, radar$hsfxFluidWarned;

    @Inject(require = 0, method = "onImpactFluid", at = @At("RETURN"), remap = false)
    private void radar$hsfxFluidWaterSfx(ProjectileContext ctx, BlockState state, FluidState fluid, Vec3 at, BlockHitResult hit,
                                CallbackInfoReturnable<Boolean> cir) {
        AbstractCannonProjectile self = (AbstractCannonProjectile) (Object) this;
        if (self.level() == null || self.level().isClientSide) return;
        try {
            if (!radar$hsfxFluidLooked) {
                radar$hsfxFluidLooked = true;
                org.slf4j.LoggerFactory.getLogger("radaraddon").info("[HITSFX] water inject onImpactFluid active (SFX-HIT-1; require = 0: absent line = not applied on this CBC)");
                Object mod = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon").orElseThrow().getMod();
                radar$hsfxFluidFluid = Class.forName("com.yourname.radaraddon.sfx.hit.HitSfxBridge", true, mod.getClass().getClassLoader())
                        .getMethod("cbcFluid", Object.class, Object.class, Object.class, boolean.class);
            }
            if (radar$hsfxFluidFluid != null) radar$hsfxFluidFluid.invoke(null, self, fluid, at, cir.getReturnValueZ());
        } catch (ReflectiveOperationException | RuntimeException ex) {
            if (!radar$hsfxFluidWarned) {
                radar$hsfxFluidWarned = true;
                org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[HITSFX] CBC water bridge unavailable", ex);
            }
        }
    }
}
