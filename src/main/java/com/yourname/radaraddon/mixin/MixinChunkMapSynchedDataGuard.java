package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 专用服 2026-09-04 03:48 / 08:28：区块加载实体时 {@code SynchedEntityData.DataItem.value}
 * 为 null，{@code ServerEntity} 构造里 {@code getNonDefaultValues} NPE 打崩世界 tick。
 * 先探测同一调用，坏实体丢掉并打日志，不要让整服跟着死。
 */
@Mixin(ChunkMap.class)
public abstract class MixinChunkMapSynchedDataGuard {

    @Inject(method = {"addEntity", "m_140199_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radaraddon$skipNullSynched(Entity entity, CallbackInfo ci) {
        if (entity == null || entity.level() == null || entity.level().isClientSide()) {
            return;
        }
        try {
            entity.getEntityData().getNonDefaultValues();
        } catch (RuntimeException ex) {
            RadarAddonMod.LOGGER.error(
                    "[radaraddon] discard entity with broken SynchedEntityData class={} type={} uuid={} pos=[{}, {}, {}]",
                    entity.getClass().getName(),
                    String.valueOf(EntityType.getKey(entity.getType())),
                    entity.getUUID(),
                    entity.getX(),
                    entity.getY(),
                    entity.getZ(),
                    ex);
            try {
                entity.discard();
            } catch (RuntimeException ignored) {
            }
            ci.cancel();
        }
    }
}
