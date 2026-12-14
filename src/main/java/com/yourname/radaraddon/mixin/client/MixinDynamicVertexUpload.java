package com.yourname.radaraddon.mixin.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.yourname.radaraddon.client.perf.DynamicVertexUpload;
import com.yourname.radaraddon.debug.CombatPerfProbe;
import com.yourname.radaraddon.client.perf.FrameCostLog;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL15;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = VertexBuffer.class, priority = 900)
public abstract class MixinDynamicVertexUpload {
    // In 1.20.1 uploadVertexBuffer binds this buffer on both format paths.
    @org.spongepowered.asm.mixin.Shadow(aliases = "f_231217_", remap = false) private int vertexBufferId;

    @Redirect(method = {
            "uploadVertexBuffer(Lcom/mojang/blaze3d/vertex/BufferBuilder$DrawState;Ljava/nio/ByteBuffer;)Lcom/mojang/blaze3d/vertex/VertexFormat;",
            "m_231218_(Lcom/mojang/blaze3d/vertex/BufferBuilder$DrawState;Ljava/nio/ByteBuffer;)Lcom/mojang/blaze3d/vertex/VertexFormat;"
    }, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;glBufferData(ILjava/nio/ByteBuffer;I)V"),
            require = 0, remap = false)
    private void radaraddon$upload(int target, ByteBuffer data, int usage) {
        boolean dynamic = usage == GL15.GL_DYNAMIC_DRAW;
        if (dynamic) RenderSystem.assertOnRenderThreadOrInit();
        long start = dynamic ? CombatPerfProbe.start() : 0;
        long frameStart = dynamic ? FrameCostLog.start() : 0;
        var lane = RenderSystem.isOnRenderThreadOrInit() ? DynamicVertexUpload.lane(target, data, usage) : null;
        boolean trial = lane != null && lane.choose();
        long begin = lane == null ? 0 : System.nanoTime();
        boolean named = trial && DynamicVertexUpload.tryUpload(vertexBufferId, target, data, usage);
        if (!named) RenderSystem.glBufferData(target, data, usage);
        if (lane != null) {
            if (trial && !named) lane.unavailable();
            else lane.record(named, data.remaining(), System.nanoTime() - begin);
        }
        if (dynamic && named) FrameCostLog.uploaded(frameStart,data.remaining(),false);
        if (start != 0) CombatPerfProbe.upload(named, data.remaining(), System.nanoTime() - start);
    }
}
