package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.campaign.soldier.SiegeAtmosphere;
import com.yourname.radaraddon.campaign.soldier.SoldierMusket;
import com.yourname.radaraddon.destruction.ImpactSnapshots;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * FX-02: record this mod's projectiles at {@code onHit} HEAD, before AbstractArrow's onHitEntity (refused hurt:
 * velocity x -0.1) or onHitBlock (velocity := location - position) rewrite it. Only collects; behaviour unchanged.
 * Delegated infantry rounds only report the actual impact. Runtime method name is {@code m_6532_} (see
 * MixinAbstractArrowMunitionLife on the mapping).
 */
@Mixin(Projectile.class)
public abstract class MixinProjectileImpactSnapshot {

    @Inject(method = {"onHit", "m_6532_"}, at = @At("HEAD"), remap = false, require = 0)
    private void radaraddon$impactSnapshot(HitResult hit, CallbackInfo ci) {
        Projectile self = (Projectile) (Object) this;
        if (self.level().isClientSide()) return;
        String type = self.getClass().getName();
        if (type.startsWith("com.yourname.radaraddon.")) ImpactSnapshots.fromProjectile(self, hit);
        else if (type.equals(SoldierMusket.ROUND_TYPE)) SiegeAtmosphere.contact(self, hit);
    }
}
