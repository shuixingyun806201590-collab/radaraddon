package com.yourname.radaraddon.mixin.create;

import com.jozufozu.flywheel.core.virtual.VirtualRenderWorld;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.render.ContraptionMatrices;
import com.simibubi.create.content.contraptions.render.ContraptionRenderDispatcher;
import com.yourname.radaraddon.client.CannonScopeContraptionRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 组装炮：炮镜跟 Create 结构体同一套 MVP。
 */
@Mixin(value = ContraptionRenderDispatcher.class, remap = false)
public class MixinContraptionRenderDispatcherScope {
    @Inject(method="renderLayer", at=@At("RETURN"), require=0)
    private static void director$layer(CallbackInfo ci) {
        com.yourname.radaraddon.client.director.DirectorTrace.flywheelPass();
    }

    @Inject(
            method = "renderBlockEntities(Lnet/minecraft/world/level/Level;Lcom/jozufozu/flywheel/core/virtual/VirtualRenderWorld;Lcom/simibubi/create/content/contraptions/Contraption;Lcom/simibubi/create/content/contraptions/render/ContraptionMatrices;Lnet/minecraft/client/renderer/MultiBufferSource;)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private static void radaraddon$renderCannonScope(
            Level world,
            VirtualRenderWorld renderWorld,
            Contraption contraption,
            ContraptionMatrices matrices,
            MultiBufferSource bufferSource,
            CallbackInfo ci) {
        if (contraption == null || contraption.entity == null) return;
        CannonScopeContraptionRenderer.renderAttached(contraption.entity, matrices, bufferSource);
    }
}
