package com.yourname.radaraddon.radio;

import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.RegistryObject;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 电台短音效：声源在墙屏方块世界坐标（非舰重心）。
 * <p>
 * 刻意不用 stream 长循环，避免声纳 ambient 那类停不干净的问题。
 */
public final class RadioBlockSfx {

    public static final double DEFAULT_HEAR = 18.0;

    private static final Map<String, Long> COOLDOWN = new ConcurrentHashMap<>();

    private RadioBlockSfx() {}

    public static void playNearBlock(ServerLevel level, BlockPos displayPos,
                                     RegistryObject<SoundEvent> sound,
                                     double hearRange, float pitch,
                                     String cooldownKey, int cooldownMs) {
        if (sound == null) return;
        playNearBlock(level, displayPos, sound.getHolder().orElseGet(() -> Holder.direct(sound.get())),
                hearRange, pitch, cooldownKey, cooldownMs);
    }

    public static void playNearBlock(ServerLevel level, BlockPos displayPos,
                                     Holder<SoundEvent> holder,
                                     double hearRange, float pitch,
                                     String cooldownKey, int cooldownMs) {
        if (level == null || displayPos == null || holder == null) return;
        long now = System.currentTimeMillis();
        if (cooldownKey != null && cooldownMs > 0) {
            Long last = COOLDOWN.get(cooldownKey);
            if (last != null && now - last < cooldownMs) return;
            COOLDOWN.put(cooldownKey, now);
        }

        Vec3 origin = VsShipCache.getBlockWorldPos(level, displayPos);
        double rangeSq = hearRange * hearRange;
        float baseVol = (float) (hearRange / 16.0);
        long seed = level.getRandom().nextLong();

        for (ServerPlayer player : level.players()) {
            if (!player.isAlive()) continue;
            double dSq = player.distanceToSqr(origin);
            if (dSq > rangeSq) continue;
            double dist = Math.sqrt(dSq);
            float vol = baseVol * (float) Math.max(0.25, 1.0 - dist / (hearRange * 1.2));
            player.connection.send(new ClientboundSoundPacket(
                    holder, SoundSource.BLOCKS,
                    origin.x, origin.y, origin.z,
                    vol, pitch, seed));
        }
    }

    public static void playKey(ServerLevel level, BlockPos display, UUID playerId) {
        playNearBlock(level, display, com.yourname.radaraddon.init.ModSounds.RADIO_KEY,
                12.0, 0.9f + level.getRandom().nextFloat() * 0.25f,
                "key:" + playerId, 35);
    }

    public static void playTx(ServerLevel level, BlockPos display) {
        playNearBlock(level, display, com.yourname.radaraddon.init.ModSounds.RADIO_TX,
                DEFAULT_HEAR, 1.0f, "tx:" + display.asLong(), 120);
    }

    public static void playRx(ServerLevel level, BlockPos display) {
        playNearBlock(level, display, com.yourname.radaraddon.init.ModSounds.RADIO_RX,
                DEFAULT_HEAR, 1.05f, "rx:" + display.asLong(), 80);
    }

    public static void playTune(ServerLevel level, BlockPos display) {
        playNearBlock(level, display, com.yourname.radaraddon.init.ModSounds.RADIO_TUNE,
                14.0, 1.0f, "tune:" + display.asLong(), 100);
    }

    /**
     * 军用/民用对讲机风格：按下开机咔嗒，松开 Roger beep。
     * 素材来自 BigSoundBank CC0（Midland G7 start + 短 beep）。
     */
    public static void playPtt(ServerLevel level, BlockPos display, boolean on) {
        String key = "ptt:" + display.asLong() + ":" + on;
        playNearBlock(level, display,
                on ? com.yourname.radaraddon.init.ModSounds.RADIO_PTT_ON
                        : com.yourname.radaraddon.init.ModSounds.RADIO_PTT_OFF,
                18.0, 1.0f, key, 50);
    }
}
