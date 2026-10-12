package com.yourname.radaraddon.radio;

import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RadioPresencePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.yourname.radaraddon.network.RadioPresenceMember;

/**
 * 服务端电台枢纽（电报 + Voice Chat PTT 查询）。
 */
public final class RadioCommsHub {

    public static final int MIN_FREQ = 1;
    public static final int MAX_FREQ = 99;
    public static final double MAX_LINK_RANGE = 256.0;
    public static final int LOG_CAP = 48;
    /** PTT 松开防抖（毫秒） */
    public static final int PTT_RELEASE_DEBOUNCE_MS = 80;

    private static final ConcurrentHashMap<UUID, RadioSession> SESSIONS = new ConcurrentHashMap<>();
    private static final java.util.ArrayDeque<RadioLogEntry> GLOBAL_LOG = new java.util.ArrayDeque<>(LOG_CAP);

    private RadioCommsHub() {}

    public static int clampFreq(int f) {
        return Math.max(MIN_FREQ, Math.min(MAX_FREQ, f));
    }

    public static RadioSession open(ServerPlayer player, BlockPos display, boolean fromWall) {
        RadioSession s = SESSIONS.computeIfAbsent(player.getUUID(),
                id -> new RadioSession(id, display));
        s.displayPos = display.immutable();
        if (fromWall) s.wallListen = true;
        else s.crtOpen = true;
        return s;
    }

    public static void closeCrt(UUID playerId) {
        RadioSession s = SESSIONS.get(playerId);
        if (s == null) return;
        s.crtOpen = false;
        forcePttOff(playerId);
        if (!s.listening()) SESSIONS.remove(playerId);
    }

    public static void closeWall(UUID playerId) {
        RadioSession s = SESSIONS.get(playerId);
        if (s == null) return;
        s.wallListen = false;
        if (!s.crtOpen) forcePttOff(playerId);
        if (!s.listening()) SESSIONS.remove(playerId);
    }

    public static void close(UUID playerId) {
        SESSIONS.remove(playerId);
    }

    @Nullable
    public static RadioSession get(UUID playerId) {
        return SESSIONS.get(playerId);
    }

    public static void tune(ServerPlayer player, int freq) {
        RadioSession s = SESSIONS.get(player.getUUID());
        if (s == null) return;
        s.freq = clampFreq(freq);
    }

    public static void setPtt(ServerPlayer player, boolean on) {
        RadioSession s = SESSIONS.get(player.getUUID());
        if (s == null || !s.listening()) return;
        long now = System.currentTimeMillis();
        if (!on) {
            // 松开防抖：记录时间，tick 后再真正关闭
            s.pttReleaseAtMs = now + PTT_RELEASE_DEBOUNCE_MS;
            return;
        }
        s.pttReleaseAtMs = 0;
        s.ptt = true;
    }

    /** 强制关 PTT（关台/断线，不做防抖） */
    public static void forcePttOff(UUID playerId) {
        RadioSession s = SESSIONS.get(playerId);
        if (s == null) return;
        s.ptt = false;
        s.pttReleaseAtMs = 0;
    }

    /** 服务端 tick：落地防抖松开 */
    public static void tickDebounce(ServerLevel level) {
        long now = System.currentTimeMillis();
        for (RadioSession s : SESSIONS.values()) {
            if (s.pttReleaseAtMs <= 0) continue;
            if (now < s.pttReleaseAtMs) continue;
            boolean was = s.ptt;
            s.ptt = false;
            s.pttReleaseAtMs = 0;
            if (was && s.displayPos != null) {
                RadioBlockSfx.playPtt(level, s.displayPos, false);
                ServerPlayer p = level.getServer().getPlayerList().getPlayer(s.playerId);
                if (p != null) syncPresence(p);
            }
        }
    }

    public static boolean isPtt(UUID playerId) {
        RadioSession s = SESSIONS.get(playerId);
        return s != null && s.ptt && s.listening();
    }

    @Nullable
    public static BlockPos displayOf(UUID playerId) {
        RadioSession s = SESSIONS.get(playerId);
        return s == null ? null : s.displayPos;
    }

    public static int freqOf(UUID playerId) {
        RadioSession s = SESSIONS.get(playerId);
        return s == null ? 0 : s.freq;
    }

    public static java.util.Collection<RadioSession> sessions() {
        return SESSIONS.values();
    }

    public static void pushLog(RadioLogEntry e) {
        GLOBAL_LOG.addLast(e);
        while (GLOBAL_LOG.size() > LOG_CAP) GLOBAL_LOG.removeFirst();
    }

    public static java.util.List<RadioLogEntry> recentLog() {
        return new java.util.ArrayList<>(GLOBAL_LOG);
    }

    public static String callsign(ServerPlayer p) {
        String n = p.getGameProfile().getName();
        if (n == null || n.isEmpty()) return "OP";
        return n.length() > 10 ? n.substring(0, 10) : n;
    }

    public static void syncPresence(ServerPlayer to) {
        RadioSession self = get(to.getUUID());
        if (self == null || !self.listening()) {
            RadarAddonNetwork.sendToClient(to, new RadioPresencePacket(0, List.of()));
            return;
        }
        ServerLevel level = to.serverLevel();
        List<RadioPresenceMember> members = new ArrayList<>();
        for (RadioSession s : SESSIONS.values()) {
            if (!s.listening() || s.freq != self.freq) continue;
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(s.playerId);
            if (p == null || p.level() != level) continue;
            members.add(new RadioPresenceMember(callsign(p), s.ptt));
        }
        RadarAddonNetwork.sendToClient(to, new RadioPresencePacket(self.freq, members));
    }

    public static void syncPresenceFreq(ServerLevel level, int freq) {
        for (RadioSession s : SESSIONS.values()) {
            if (!s.listening() || s.freq != freq) continue;
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(s.playerId);
            if (p != null) syncPresence(p);
        }
    }
}
