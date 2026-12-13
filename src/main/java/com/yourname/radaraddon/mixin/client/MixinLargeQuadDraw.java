package com.yourname.radaraddon.mixin.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.yourname.radaraddon.client.perf.LargeQuadDraw;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=BufferUploader.class,priority=900)
public abstract class MixinLargeQuadDraw {
    @Inject(method={"_drawWithShader(Lcom/mojang/blaze3d/vertex/BufferBuilder$RenderedBuffer;)V",
            "m_231211_(Lcom/mojang/blaze3d/vertex/BufferBuilder$RenderedBuffer;)V"},
            at=@At("HEAD"),remap=false,cancellable=true,require=0)
    private static void radaraddon$largeQuads(BufferBuilder.RenderedBuffer batch, CallbackInfo ci) {
        if (LargeQuadDraw.tryDraw(batch)) ci.cancel();
    }

    @Inject(method={"_drawWithShader(Lcom/mojang/blaze3d/vertex/BufferBuilder$RenderedBuffer;)V",
            "m_231211_(Lcom/mojang/blaze3d/vertex/BufferBuilder$RenderedBuffer;)V"},
            at=@At("RETURN"),remap=false,require=0)
    private static void radaraddon$normalQuads(BufferBuilder.RenderedBuffer batch, CallbackInfo ci) {
        LargeQuadDraw.finishBaseline(batch);
    }
}
