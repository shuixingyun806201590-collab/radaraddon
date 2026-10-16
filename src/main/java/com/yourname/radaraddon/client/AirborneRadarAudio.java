package com.yourname.radaraddon.client;

import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.network.AirborneRadarDataPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 机载雷达电源 / 新锁提示。RWR 三档音交给 {@link RwrClientAudio}。 */
public final class AirborneRadarAudio {

    private static final class Snap {
        boolean powered = true;
        int locks;
    }

    private static final Map<BlockPos, Snap> LAST = new ConcurrentHashMap<>();

    private AirborneRadarAudio() {}

    /** 断线/退档：BlockPos 键在新存档无意义，全部丢弃。 */
    public static void clearAll() {
        LAST.clear();
    }

    public static void onPacket(AirborneRadarDataPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        Player p = mc.player;
        if (p == null || mc.level == null) return;
        RwrClientAudio.onAirborne(pkt);
        Snap prev = LAST.computeIfAbsent(pkt.pos.immutable(), k -> {
            Snap s = new Snap();
            s.powered = pkt.powered;
            s.locks = pkt.lockedShipIds.size();
            return s;
        });
        if (prev.powered != pkt.powered) {
            play(p, pkt.powered ? ModSounds.RADIO_TUNE.get() : ModSounds.RADIO_KEY.get(), 0.55f, pkt.powered ? 1.15f : 0.85f);
        }
        if (pkt.lockedShipIds.size() > prev.locks) {
            play(p, ModSounds.PERISCOPE_MARK.get(), 0.7f, 1.25f);
        }
        prev.powered = pkt.powered;
        prev.locks = pkt.lockedShipIds.size();
    }

    private static void play(Player p, net.minecraft.sounds.SoundEvent snd, float vol, float pitch) {
        if (snd == null) return;
        p.playNotifySound(snd, SoundSource.PLAYERS, vol, pitch);
    }
}
