package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.campaign.soldier.SoldierMusket;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The server sends the actual contact. Leave player rounds, water and flybys to the original client. */
@Pseudo
@Mixin(targets = SoldierMusket.ROUND_TYPE, remap = false)
public abstract class MixinInfantryImpactSound {
    @Inject(method = "playHitSound", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void radaraddon$infantryImpact(SoundEvent sound, Vec3 point, CallbackInfo ci) {
        Projectile round = (Projectile)(Object)this;
        if (!round.level().isClientSide() || sound.getLocation().getPath().equals("bullet_water_hit")) return;
        var owner = round.getOwner();
        if (owner == null) return;
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(owner.getType());
        if (id != null && id.getNamespace().equals("radaraddon")
                && (id.getPath().equals("siege_soldier") || id.getPath().equals("friendly_soldier"))) ci.cancel();
    }
}
