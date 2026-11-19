package com.yourname.radaraddon.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.crew.client.CrewSightHide;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * User 11-19: in an open crew sight this client does not draw its own turret's live block models / the CBC mount's
 * ({@link CrewSightHide}). Runtime name is SRG ({@code render} = {@code m_112267_}); {@code require = 0}: a mapping miss only
 * loses the hiding, never the game.
 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class MixinBlockEntityRenderDispatcherCrewSight {
    @Inject(method = "m_112267_", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private <E extends BlockEntity> void radaraddon$crewSightHide(E be, float partialTick, PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        if (CrewSightHide.hidesBlockEntity(be)) ci.cancel();
    }
}
