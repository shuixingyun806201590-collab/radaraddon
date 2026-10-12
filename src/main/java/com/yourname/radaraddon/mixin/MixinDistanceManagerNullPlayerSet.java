package com.yourname.radaraddon.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;

/**
 * 专用服 2026-09-04 16:41：玩家退出时 DistanceManager.removePlayer
 * 的 per-chunk ObjectSet 为 null（C2ME / ServerWarashi / VS 票表不同步）。
 */
@Mixin(DistanceManager.class)
public abstract class MixinDistanceManagerNullPlayerSet {

    @Unique
    private static Field radaraddon$playersPerChunkField;

    @Inject(
            method = {
                    "removePlayer(Lnet/minecraft/core/SectionPos;Lnet/minecraft/server/level/ServerPlayer;)V",
                    "m_140828_(Lnet/minecraft/core/SectionPos;Lnet/minecraft/server/level/ServerPlayer;)V"
            },
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void radaraddon$skipNullPlayerSet(SectionPos pos, ServerPlayer player, CallbackInfo ci) {
        if (pos == null) {
            ci.cancel();
            return;
        }
        Long2ObjectMap<?> map = radaraddon$playersPerChunk();
        if (map == null) {
            return;
        }
        if (map.get(pos.chunk().toLong()) == null) {
            ci.cancel();
        }
    }

    @Unique
    private Long2ObjectMap<?> radaraddon$playersPerChunk() {
        try {
            Field f = radaraddon$playersPerChunkField;
            if (f == null) {
                try {
                    f = DistanceManager.class.getDeclaredField("playersPerChunk");
                } catch (NoSuchFieldException ignored) {
                    f = DistanceManager.class.getDeclaredField("f_140760_");
                }
                f.setAccessible(true);
                radaraddon$playersPerChunkField = f;
            }
            Object v = f.get(this);
            return v instanceof Long2ObjectMap<?> map ? map : null;
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }
}
