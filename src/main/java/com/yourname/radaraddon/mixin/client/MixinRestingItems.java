package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.perf.ClientVisualBudget;
import com.yourname.radaraddon.debug.CombatPerfProbe;
import com.yourname.radaraddon.world.FlightFramePressure;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
public abstract class MixinRestingItems {
    @Inject(method = {"tick()V", "m_8119_()V"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radaraddon$resting(CallbackInfo ci) {
        ItemEntity item = (ItemEntity)(Object)this;
        if (!item.level().isClientSide || item.getClass() != ItemEntity.class) return;
        int tier = FlightFramePressure.local();
        if (tier == 0 || item.tickCount < 20 || !item.onGround() || item.isPassenger() || item.isInWater()
                || item.isInLava() || item.isOnFire() || item.hasCustomName() || item.hasImpulse) return;
        var camera = Minecraft.getInstance().getCameraEntity();
        var player = Minecraft.getInstance().player;
        if (camera == null || player == null || player.distanceToSqr(item) <= 576) return;
        if (ClientVisualBudget.defer(tier, item.getId(), item.tickCount,
                camera.distanceToSqr(item), item.getDeltaMovement().lengthSqr())) {
            CombatPerfProbe.count(CombatPerfProbe.ITEM_DEFER);
            ci.cancel();
        }
    }
}
