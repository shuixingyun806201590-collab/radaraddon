package com.yourname.radaraddon.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.client.embeddium.ShipPartCull;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pose already contains VS ship transform and the BE origin; never compare raw shipyard coordinates to a world frustum. */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class MixinBlockEntityRenderDispatcherPartCull {
    @Inject(method = "m_112267_", at = @At("HEAD"), cancellable = true, remap = false)
    private <E extends BlockEntity> void radaraddon$cullHiddenPart(E be, float partialTick, PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        if (ShipPartCull.shouldSkip(be, pose)) ci.cancel();
    }
}
