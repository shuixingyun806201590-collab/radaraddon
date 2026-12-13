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
    @Redirect(method = {
            "uploadVertexBuffer(Lcom/mojang/blaze3d/vertex/BufferBuilder$DrawState;Ljava/nio/ByteBuffer;)Lcom/mojang/blaze3d/vertex/VertexFormat;",
            "m_231218_(Lcom/mojang/blaze3d/vertex/BufferBuilder$DrawState;Ljava/nio/ByteBuffer;)Lcom/mojang/blaze3d/vertex/VertexFormat;"
    }, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;glBufferData(ILjava/nio/ByteBuffer;I)V"),
            require = 0, remap = false)
    private void radaraddon$upload(int target, ByteBuffer data, int usage) {
        if (usage != GL15.GL_DYNAMIC_DRAW) {
            // Static mesh data retains its original hint and is excluded from the dynamic CSV series.
            if (usage != GL15.GL_STATIC_DRAW || !RenderSystem.isOnRenderThreadOrInit()
                    || !DynamicVertexUpload.tryUpload(target, data, usage))
                RenderSystem.glBufferData(target, data, usage);
            return;
        }
        RenderSystem.assertOnRenderThreadOrInit();
        long start = CombatPerfProbe.start();
        long frameStart = FrameCostLog.start();
        boolean named = DynamicVertexUpload.tryUpload(target, data, usage);
        if (!named) RenderSystem.glBufferData(target, data, usage);
        else FrameCostLog.uploaded(frameStart,data.remaining(),false);
        if (start != 0) CombatPerfProbe.upload(named, data.remaining(), System.nanoTime() - start);
    }
}
