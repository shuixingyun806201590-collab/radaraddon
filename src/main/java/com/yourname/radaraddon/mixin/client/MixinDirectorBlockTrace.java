package com.yourname.radaraddon.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.client.director.DirectorTrace;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntityRenderDispatcher.class)
abstract class MixinDirectorBlockTrace {
    @Inject(method={"render", "m_112267_"}, at=@At("HEAD"), remap=false, require=0)
    private void director$listed(BlockEntity be, float tick, PoseStack p, MultiBufferSource b, CallbackInfo ci) {
        DirectorTrace.listed(be);
    }

    @Inject(method={"setupAndRender", "m_112284_"}, at=@At("RETURN"), remap=false, require=0)
    private static void director$ber(BlockEntityRenderer<?> renderer, BlockEntity be, float tick, PoseStack p,
                                     MultiBufferSource b, CallbackInfo ci) {
        DirectorTrace.rendered(be);
    }
}
