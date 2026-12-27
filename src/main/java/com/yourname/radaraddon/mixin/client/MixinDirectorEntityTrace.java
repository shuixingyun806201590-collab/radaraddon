package com.yourname.radaraddon.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.client.director.DirectorTrace;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderDispatcher.class)
abstract class MixinDirectorEntityTrace {
    @Inject(method={"render", "m_114384_"}, at=@At("HEAD"), cancellable=true, remap=false, require=0)
    private void director$debris(Entity e, double x, double y, double z, float yaw, float tick, PoseStack p,
                                  MultiBufferSource b, int light, CallbackInfo ci) {
        if (e == net.minecraft.client.Minecraft.getInstance().player
                && com.yourname.radaraddon.client.director.DirectorClient.ownsCamera()
                && !com.yourname.radaraddon.client.CameraOwnership.feedCapturing()) ci.cancel();
        else if ((e instanceof com.yourname.radaraddon.limb.damage.LimbDebrisEntity
                || e instanceof com.yourname.radaraddon.ai.ground.debris.ThrownTurretEntity)
                && com.yourname.radaraddon.client.director.DirectorClient.hideDebris(e)) ci.cancel();
    }
    @Inject(method={"render", "m_114384_"}, at=@At("RETURN"), remap=false, require=0)
    private void director$entity(Entity e, double x, double y, double z, float yaw, float tick, PoseStack p,
                                  MultiBufferSource b, int light, CallbackInfo ci) {
        DirectorTrace.rendered(e);
    }
}
