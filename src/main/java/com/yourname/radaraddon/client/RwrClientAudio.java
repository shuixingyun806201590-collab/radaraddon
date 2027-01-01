package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.screen.AIESMScreen;
import com.yourname.radaraddon.client.screen.AirborneFcrScreen;
import com.yourname.radaraddon.client.screen.AirborneRadarScreen;
import com.yourname.radaraddon.client.screen.ESMScreen;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.network.AirborneRadarDataPacket;
import com.yourname.radaraddon.network.ESMDataPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * RWR 只在本机正在用的那台雷达上响：机载/火控 HUD、HMD，或坐在 ESM 控制台。
 * 搜索嘀 / 跟踪加速 / SARH 连续 / ARH pitbull 最急。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class RwrClientAudio {

    private static final long SEARCH_INTERVAL_MS = 2000L;
    private static final long TRACK_INTERVAL_MS = 700L;
    private static final long SARH_INTERVAL_MS = 180L;
    private static final long PITBULL_INTERVAL_MS = 90L;
    private static final long MISSILE_INTERVAL_MS = 900L;
    private static final long SRC_TTL_MS = 2800L;

    private static final Map<BlockPos, RwrAudioSnap> SRC = new ConcurrentHashMap<>();
    private static RwrBand playing = RwrBand.NONE;
    private static long nextPlayMs;

    private RwrClientAudio() {}

    /** The same receiver selection and timeout as the cockpit warning. */
    public static boolean warning() { return playing != RwrBand.NONE; }

    public static void onEsm(ESMDataPacket pkt) {
        if (pkt == null || !pkt.powered) return;
        if (!hearsEsm(pkt.pos)) return;
        RwrBand b = band(pkt.missileActive, pkt.rwrKind, pkt.isLocked, pkt.threatLevel, pkt.threatDirection);
        SRC.put(pkt.pos.immutable(), new RwrAudioSnap(b, System.currentTimeMillis() + SRC_TTL_MS));
    }

    public static void onAirborne(AirborneRadarDataPacket pkt) {
        if (pkt == null || !pkt.powered) return;
        if (!hearsAirborne(pkt.pos)) return;
        byte kind = 0;
        if (pkt.missileThreatActive) kind = 0;
        else if (pkt.isLocked) kind = 3;
        else if (pkt.threatDirection >= 0) kind = 1;
        RwrBand b = band(pkt.missileThreatActive, kind, pkt.isLocked, pkt.isLocked ? 2 : (pkt.threatDirection >= 0 ? 1 : 0),
                pkt.threatDirection);
        SRC.put(pkt.pos.immutable(), new RwrAudioSnap(b, System.currentTimeMillis() + SRC_TTL_MS));
    }

    private static boolean hearsAirborne(BlockPos pos) {
        if (pos == null) return false;
        if (HeadTrackRenderer.isActive(pos) || HeadTrackRenderer.isFcrActive(pos)) return true;
        Screen s = Minecraft.getInstance().screen;
        if (s instanceof AirborneRadarScreen air && pos.equals(air.getMenu().getBlockPos())) return true;
        if (s instanceof AirborneFcrScreen fcr && pos.equals(fcr.getMenu().getBlockPos())) return true;
        return false;
    }

    private static boolean hearsEsm(BlockPos pos) {
        if (pos == null) return false;
        Screen s = Minecraft.getInstance().screen;
        if (s instanceof ESMScreen esm && pos.equals(esm.getMenu().getBlockPos())) return true;
        if (s instanceof AIESMScreen ai && pos.equals(ai.getMenu().getBlockPos())) return true;
        return false;
    }

    private static RwrBand band(boolean missile, byte rwrKind, boolean locked, int threatLevel, int dir) {
        if (missile) return RwrBand.MISSILE;
        if (rwrKind == 4) return RwrBand.PITBULL;
        if (rwrKind == 3) return RwrBand.SARH;
        if (rwrKind == 2 || locked || threatLevel >= 2) return RwrBand.TRACK;
        if (rwrKind == 1 || threatLevel == 1 || dir >= 0) return RwrBand.SEARCH;
        return RwrBand.NONE;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        Player p = mc.player;
        if (p == null || mc.level == null) {
            SRC.clear();
            playing = RwrBand.NONE;
            return;
        }
        long now = System.currentTimeMillis();
        SRC.entrySet().removeIf(e -> now > e.getValue().untilMs || !stillListening(e.getKey()));
        RwrBand best = RwrBand.NONE;
        for (RwrAudioSnap s : SRC.values()) {
            if (s.band.ordinal() > best.ordinal()) best = s.band;
        }
        if (best == RwrBand.NONE) {
            playing = RwrBand.NONE;
            return;
        }
        if (best != playing) {
            playing = best;
            nextPlayMs = 0L;
        }
        if (now < nextPlayMs) return;
        SoundEvent snd = soundOf(best);
        if (snd != null) {
            p.playNotifySound(snd, SoundSource.PLAYERS, volumeOf(best), pitchOf(best));
        }
        nextPlayMs = now + intervalOf(best);
    }

    private static SoundEvent soundOf(RwrBand b) {
        if (b == RwrBand.SEARCH) return ModSounds.RWR_SEARCH.get();
        if (b == RwrBand.TRACK || b == RwrBand.SARH) return ModSounds.RWR_LOCK.get();
        if (b == RwrBand.PITBULL || b == RwrBand.MISSILE) return ModSounds.RWR_WARN.get();
        return null;
    }

    private static float volumeOf(RwrBand b) {
        if (b == RwrBand.SEARCH) return 0.55f;
        if (b == RwrBand.TRACK) return 0.75f;
        if (b == RwrBand.SARH) return 0.9f;
        if (b == RwrBand.PITBULL || b == RwrBand.MISSILE) return 1.0f;
        return 0.5f;
    }

    private static float pitchOf(RwrBand b) {
        if (b == RwrBand.TRACK) return 1.15f;
        if (b == RwrBand.SARH) return 1.35f;
        if (b == RwrBand.PITBULL) return 1.55f;
        return 1.0f;
    }

    private static long intervalOf(RwrBand b) {
        if (b == RwrBand.SEARCH) return SEARCH_INTERVAL_MS;
        if (b == RwrBand.TRACK) return TRACK_INTERVAL_MS;
        if (b == RwrBand.SARH) return SARH_INTERVAL_MS;
        if (b == RwrBand.PITBULL) return PITBULL_INTERVAL_MS;
        if (b == RwrBand.MISSILE) return MISSILE_INTERVAL_MS;
        return 5000L;
    }

    private static boolean stillListening(BlockPos pos) {
        return hearsAirborne(pos) || hearsEsm(pos);
    }
}
