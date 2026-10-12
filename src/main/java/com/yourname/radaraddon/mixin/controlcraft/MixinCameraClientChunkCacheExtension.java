package com.yourname.radaraddon.mixin.controlcraft;

import com.verr1.controlcraft.foundation.camera.CameraClientChunkCacheExtension;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 控制学摄像头额外 chunk 缓存是静态的。重连后仍返回上一份 ClientLevel 的区块，
 * 实体渲染读空列表 → 看不见任何实体。摸摄像头会 {@code clear()} 所以能恢复。
 */
@Mixin(value = CameraClientChunkCacheExtension.class, remap = false)
public abstract class MixinCameraClientChunkCacheExtension {

    @Inject(method = "getChunk", at = @At("RETURN"), remap = false, cancellable = true, require = 0)
    private static void radaraddon$dropStaleCameraChunks(int x, int z, CallbackInfoReturnable<LevelChunk> cir) {
        LevelChunk chunk = cir.getReturnValue();
        if (chunk == null) return;
        Minecraft mc = Minecraft.getInstance();
        Level live = mc != null ? mc.level : null;
        Level stored = chunk.getLevel();
        if (live == null || stored != live) {
            CameraClientChunkCacheExtension.clear();
            cir.setReturnValue(null);
        }
    }
}
