package com.yourname.radaraddon.mixin.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.yourname.radaraddon.client.perf.DynamicVertexUpload;
import com.yourname.radaraddon.debug.CombatPerfProbe;
import com.yourname.radaraddon.client.perf.FrameCostLog;
import com.yourname.radaraddon.client.perf.UploadBackoff;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL15;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

@Mixin(value = VertexBuffer.class, priority = 400)
public abstract class MixinDynamicVertexUpload {
    // Both format setup and reuse bind this field before the vertex upload.
    @Shadow(aliases = "f_231217_", remap = false) private int vertexBufferId;

    @WrapOperation(method = {
            "uploadVertexBuffer(Lcom/mojang/blaze3d/vertex/BufferBuilder$DrawState;Ljava/nio/ByteBuffer;)Lcom/mojang/blaze3d/vertex/VertexFormat;",
            "m_231218_(Lcom/mojang/blaze3d/vertex/BufferBuilder$DrawState;Ljava/nio/ByteBuffer;)Lcom/mojang/blaze3d/vertex/VertexFormat;"
    }, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;glBufferData(ILjava/nio/ByteBuffer;I)V"),
            require = 0, remap = false)
    private void radaraddon$upload(int target, ByteBuffer data, int usage, Operation<Void> original) {
        boolean dynamic = usage == GL15.GL_DYNAMIC_DRAW;
        if (dynamic) RenderSystem.assertOnRenderThreadOrInit();
        long start = dynamic ? CombatPerfProbe.start() : 0;
        long frameStart = dynamic ? FrameCostLog.start() : 0;
        var lane = RenderSystem.isOnRenderThreadOrInit() ? DynamicVertexUpload.lane(target, data, usage) : null;
        long begin = lane == null ? 0 : System.nanoTime();
        boolean trial = lane != null && (dynamic ? UploadBackoff.choose(lane, data.remaining(), begin) : lane.chooseAt(begin));
        boolean named = trial && DynamicVertexUpload.tryUpload(vertexBufferId, target, data, usage);
        if (!named) original.call(target, data, usage);
        if (lane != null) {
            long end = System.nanoTime();
            if (trial && !named) lane.unavailable();
            else lane.record(named, data.remaining(), end - begin);
            if (!dynamic) lane.staticResult(named, end - begin, end);
            if (dynamic) {
                if (end - begin >= 1_000_000L)
                    com.yourname.radaraddon.world.TerrainPacing.upload(end - begin);
                UploadBackoff.observe(data.remaining(), named, end - begin, end);
            }
        }
        if (dynamic && named) FrameCostLog.uploaded(frameStart,data.remaining(),false);
        if (dynamic && !named) FrameCostLog.plain(frameStart,data.remaining());
        if (start != 0) CombatPerfProbe.upload(named, data.remaining(), System.nanoTime() - start);
    }
}
