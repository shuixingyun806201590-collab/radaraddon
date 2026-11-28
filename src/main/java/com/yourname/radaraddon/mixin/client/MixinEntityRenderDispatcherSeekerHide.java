package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.SeekerViewHide;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Do not draw the weapon a warhead view looks out of. Runtime names are SRG (shouldRender = m_114397_);
 * require = 0 so a mapping miss only loses the hiding, never the game. The eye is also placed ahead of the nose.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class MixinEntityRenderDispatcherSeekerHide {
    @Inject(method = "m_114384_", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;m_85837_(DDD)V", ordinal = 0,
            shift = At.Shift.AFTER), remap = false, require = 0)
    private void radaraddon$drawRackDrop(Entity e, double x, double y, double z, float yaw, float partial,
            com.mojang.blaze3d.vertex.PoseStack stack, net.minecraft.client.renderer.MultiBufferSource buffers,
            int light, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        var offset = com.yourname.radaraddon.client.MunitionSmoothing.renderOffset(e,partial);
        if (offset != null) {
            stack.translate(offset.x,offset.y,offset.z);
        }
        com.yourname.radaraddon.client.MunitionSmoothing.noteDraw(e,offset,partial);
    }

    @Inject(method = "m_114397_", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void radaraddon$checkDrawnDrop(Entity e, Frustum frustum, double x, double y, double z,
            CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() || com.yourname.radaraddon.client.MunitionDisplay.finished(e.getUUID())
                || !com.yourname.radaraddon.client.MunitionSmoothing.hasDrawPosition(e)) return;
        float partial = net.minecraft.client.Minecraft.getInstance().getFrameTime();
        var offset = com.yourname.radaraddon.client.MunitionSmoothing.renderOffset(e,partial);
        if (offset != null && !SeekerViewHide.hides(e) && frustum.isVisible(e.getBoundingBox().move(
                offset.x + (e.xOld-e.getX())*(1-partial), offset.y + (e.yOld-e.getY())*(1-partial),
                offset.z + (e.zOld-e.getZ())*(1-partial)))) result.setReturnValue(true);
    }

	@Inject(method = "m_114397_", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$hideSeekerBody(Entity entity, Frustum frustum, double x, double y, double z,
			CallbackInfoReturnable<Boolean> cir) {
		if (SeekerViewHide.hides(entity) || com.yourname.radaraddon.client.MunitionDisplay.finished(entity.getUUID()))
            cir.setReturnValue(false);
	}
}
