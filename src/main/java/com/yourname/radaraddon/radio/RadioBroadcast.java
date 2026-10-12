package com.yourname.radaraddon.radio;

import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RadioLogSyncPacket;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * 电报广播与收听端分发。
 */
public final class RadioBroadcast {

    private RadioBroadcast() {}

    public static void sendText(ServerPlayer from, String rawText) {
        sendText(from, rawText, false);
    }

    public static void sendText(ServerPlayer from, String rawText, boolean urgent) {
        if (from == null || rawText == null) return;
        String text = sanitize(rawText);
        if (text.isEmpty()) return;

        RadioSession tx = RadioCommsHub.get(from.getUUID());
        if (tx == null || !tx.listening()) return;
        ServerLevel level = from.serverLevel();
        if (!ShipBlockAccess.isPlayerNear(from, level, tx.displayPos, 16.0)) return;

        long now = System.currentTimeMillis();
        if (now - tx.lastTxMs < 400) return;
        tx.lastTxMs = now;

        String call = RadioCommsHub.callsign(from);
        boolean red = urgent || looksUrgent(text);
        RadioLogEntry entry = new RadioLogEntry(tx.freq, call, text, now, red);
        RadioCommsHub.pushLog(entry);

        RadioBlockSfx.playTx(level, tx.displayPos);
        Vec3 txWorld = VsShipCache.getBlockWorldPos(level, tx.displayPos);

        List<ServerPlayer> delivered = new ArrayList<>();
        for (RadioSession rx : RadioCommsHub.sessions()) {
            if (!rx.listening()) continue;
            if (rx.freq != tx.freq) continue;
            ServerPlayer rp = level.getServer().getPlayerList().getPlayer(rx.playerId);
            if (rp == null || !rp.isAlive()) continue;
            if (rp.level() != level) continue;
            Vec3 rxWorld = VsShipCache.getBlockWorldPos(level, rx.displayPos);
            if (rxWorld.distanceToSqr(txWorld) > RadioCommsHub.MAX_LINK_RANGE * RadioCommsHub.MAX_LINK_RANGE) {
                continue;
            }
            if (!rx.playerId.equals(from.getUUID())) {
                RadioBlockSfx.playRx(level, rx.displayPos);
            }
            delivered.add(rp);
        }

        RadioLogSyncPacket pkt = RadioLogSyncPacket.single(entry);
        for (ServerPlayer rp : delivered) {
            RadarAddonNetwork.sendToClient(rp, pkt);
        }
        if (delivered.stream().noneMatch(p -> p.getUUID().equals(from.getUUID()))) {
            RadarAddonNetwork.sendToClient(from, pkt);
        }
    }

    private static boolean looksUrgent(String text) {
        String t = text.toLowerCase();
        return t.contains("请求支援") || t.contains("遇敌") || t.contains("mayday")
                || t.contains("sos") || t.contains("撤离") || t.contains("正在接敌")
                || t.startsWith("!");
    }

    public static void syncFullLog(ServerPlayer player) {
        List<RadioLogEntry> all = RadioCommsHub.recentLog();
        RadioSession s = RadioCommsHub.get(player.getUUID());
        int freq = s != null ? s.freq : 0;
        List<RadioLogEntry> filtered = new ArrayList<>();
        for (RadioLogEntry e : all) {
            if (freq == 0 || e.freq == freq) filtered.add(e);
        }
        RadarAddonNetwork.sendToClient(player, RadioLogSyncPacket.full(filtered));
    }

    private static String sanitize(String raw) {
        String t = raw.replace('\n', ' ').replace('\r', ' ').trim();
        if (t.length() > 80) t = t.substring(0, 80);
        // 去掉格式码
        t = t.replaceAll("§.", "");
        return t;
    }
}
