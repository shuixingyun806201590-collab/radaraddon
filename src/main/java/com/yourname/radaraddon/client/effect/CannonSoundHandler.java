package com.yourname.radaraddon.client.effect;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.init.ModSounds;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;

/**
 * CBC 大炮音效包：检测 Create Big Cannons / CBCMoreShells 开火时播放真实音效。
 *
 * 触发逻辑：
 *  1. 监听 EntityJoinLevelEvent（实体加入世界）
 *  2. 检查实体类型是否属于 createbigcannons 或 cbcmoreshells 命名空间
 *  3. 排除 radaraddon 自己的炮弹（避免重复）
 *  4. 检查速度：速度 > 5.0 认为是刚发射的炮弹
 *  5. 检查同一位置 2 秒内是否已播放过音效（避免密集发射时音效重叠）
 *  6. 播放对应音效：大口径用 CANNON_FIRE，机炮用 AUTO_CANNON_FIRE
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class CannonSoundHandler {

    /** 同一位置 0.15 秒内不重复播放（机炮连射需要更短冷却） */
    private static final long COOLDOWN_MS = 150;
    /** 最小发射速度阈值 */
    private static final double MIN_FIRE_SPEED = 5.0;
    /** 大口径炮弹最小尺寸（用于区分机炮和主炮） */
    private static final double BIG_CANNON_SIZE = 0.5;

    /** 位置-时间冷却记录（X, Z 坐标） */
    private static final Map<String, Long> lastFireTime = new HashMap<>();

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getEntity().level().isClientSide()) return;

        Entity entity = event.getEntity();
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (id == null) return;

        String namespace = id.getNamespace();

        // 只监听 createbigcannons / cbcmoreshells / cbc_at 的炮弹
        if (!"createbigcannons".equals(namespace)
                && !"cbcmoreshells".equals(namespace)
                && !"cbc_at".equals(namespace)) {
            return;
        }

        // 排除我们自己的炮弹（避免重复触发）
        if (entity.getPersistentData().contains("radaraddon_sound_played")) {
            return;
        }

        // 检查速度：只有刚发射的炮弹速度才足够大
        Vec3 vel = entity.getDeltaMovement();
        double speed = vel.length();
        if (speed < MIN_FIRE_SPEED) {
            return;
        }

        // 坐标取整到 4 格网格，用于冷却判断
        int gx = ((int) entity.getX()) >> 2;
        int gz = ((int) entity.getZ()) >> 2;
        String key = gx + "," + gz;

        long now = System.currentTimeMillis();
        Long last = lastFireTime.get(key);
        if (last != null && (now - last) < COOLDOWN_MS) {
            return; // 冷却中
        }
        lastFireTime.put(key, now);

        // 根据实体大小判断是大口径还是机炮
        boolean isBigCannon = entity.getBbWidth() >= BIG_CANNON_SIZE || entity.getBbHeight() >= BIG_CANNON_SIZE;

        // 播放音效
        var sound = isBigCannon ? ModSounds.CANNON_FIRE.get() : ModSounds.AUTO_CANNON_FIRE.get();
        float volume = isBigCannon ? 4.0f : 2.5f;
        float pitch = 0.8f + entity.level().random.nextFloat() * 0.4f;

        entity.level().playSound(
            null,
            entity.getX(), entity.getY(), entity.getZ(),
            sound,
            SoundSource.BLOCKS,
            volume,
            pitch
        );

        // 标记已播放，避免同一实体再次触发
        entity.getPersistentData().putBoolean("radaraddon_sound_played", true);
    }
}
