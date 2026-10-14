package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * 同目标多弹错峰：后发弹推迟 pitbull / 末段开机，减少互抢同一预测点。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AamSalvoCoordinator {

    public static final String NBT_SALVO_INDEX = "radaraddon_salvo_idx";
    public static final String NBT_PITBULL_DELAY = "radaraddon_pitbull_delay";

    /** 每发相对前一发推迟的 tick */
    public static final int STAGGER_TICKS = 12;

    private AamSalvoCoordinator() {}

    private static String key(ServerLevel level, long shipId) {
        return level.dimension().location() + "|" + shipId;
    }

    /** 发射/注册制导时调用：分配齐射序号与 pitbull 延迟。 */
    public static void assign(ServerLevel level, Entity missile, long shipId) {
        if (level == null || missile == null || shipId == 0L) return;
        String k = key(level, shipId);
        int idx = AamSalvoBook.note(k, missile.getUUID());
        missile.getPersistentData().putInt(NBT_SALVO_INDEX, idx);
        missile.getPersistentData().putInt(NBT_PITBULL_DELAY, idx * STAGGER_TICKS);
    }

    public static int pitbullDelayTicks(Entity missile) {
        return missile == null ? 0 : Math.max(0, missile.getPersistentData().getInt(NBT_PITBULL_DELAY));
    }

    public static int salvoIndex(Entity missile) {
        return missile == null ? 0 : Math.max(0, missile.getPersistentData().getInt(NBT_SALVO_INDEX));
    }

    /** 是否已过齐射延迟、允许进入末段/pitbull */
    public static boolean staggerReady(Entity missile, int ageTicks) {
        return ageTicks >= pitbullDelayTicks(missile);
    }

    public static int active(String counterKey) {
        return AamSalvoBook.active(counterKey);
    }

    public static void clearDimension(String dimPrefix) {
        AamSalvoBook.clearPrefix(dimPrefix);
    }

    /** 按 shot 减计数；重复调用幂等。区块卸载不走这里。 */
    public static void onMissileDone(UUID id) {
        AamSalvoBook.done(id);
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event == null || event.getLevel() == null || event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();
        if (entity == null || !entity.getPersistentData().contains(NBT_SALVO_INDEX)) return;
        Entity.RemovalReason reason = entity.getRemovalReason();
        if (reason != Entity.RemovalReason.KILLED && reason != Entity.RemovalReason.DISCARDED) return;
        onMissileDone(entity.getUUID());
    }

    public static void resetForTest() {
        AamSalvoBook.reset();
    }
}
