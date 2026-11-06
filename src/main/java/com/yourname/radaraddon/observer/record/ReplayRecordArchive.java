package com.yourname.radaraddon.observer.record;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.observer.net.ObserverArchiveChunkPacket;
import com.yourname.radaraddon.observer.net.ObserverArchiveEntry;
import com.yourname.radaraddon.observer.net.ObserverArchiveListPacket;
import com.yourname.radaraddon.observer.net.ObserverArchiveRequestPacket;
import com.yourname.radaraddon.observer.net.ObserverArchiveSegment;
import com.yourname.radaraddon.observer.net.ObserverNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * OBS-07 download of server recordings to an operator's client, on the observer channel (v4). LIST and FETCH run on the recorder's IO
 * thread (ReplayRecordWriter.list / read: the id and the file must be in that recording's manifest); the answer comes back as a
 * ReplayRecordEvent with the request's ticket. A fetched segment is then sent CHUNKS_PER_TICK pieces per tick, in order. Operators
 * (permission 2) only; one download per player, MAX_TRANSFERS at once, one request per REQUEST_GAP ticks. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ReplayRecordArchive {
    static final int CHUNKS_PER_TICK = 2, MAX_TRANSFERS = 2, REQUEST_GAP = 10;
    private static final Map<Integer, UUID> TICKETS = new HashMap<>();
    private static final Map<UUID, ReplayRecordTransfer> TRANSFERS = new LinkedHashMap<>();
    private static final Map<UUID, Long> LAST_REQUEST = new HashMap<>();
    private static int nextTicket = 1;

    private ReplayRecordArchive() {
    }

    public static void request(ServerPlayer p, ObserverArchiveRequestPacket r) {
        if (!p.hasPermissions(2)) {
            ObserverNetwork.sendArchive(p, new ObserverArchiveListPacket(false, "服务器战局仅限管理员（权限 2）", List.of()));
            return;
        }
        long now = p.server.getTickCount();
        if (r.action() == ObserverArchiveRequestPacket.CANCEL) {
            TRANSFERS.remove(p.getUUID());
            TICKETS.values().removeIf(p.getUUID()::equals);
            return;
        }
        Long last = LAST_REQUEST.get(p.getUUID());
        if (last != null && now - last < REQUEST_GAP) return;
        LAST_REQUEST.put(p.getUUID(), now);
        int ticket = nextTicket++;
        if (nextTicket <= 0) nextTicket = 1;
        if (r.action() == ObserverArchiveRequestPacket.LIST) {
            TICKETS.put(ticket, p.getUUID());
            ReplayRecordServer.writer().list(ReplayRecordServer.root(p.server), ticket);
            return;
        }
        if (TRANSFERS.containsKey(p.getUUID()) || TICKETS.containsValue(p.getUUID())) {
            ObserverNetwork.sendArchive(p, new ObserverArchiveListPacket(false, "已有下载在进行，请等它完成", List.of()));
            return;
        }
        if (TRANSFERS.size() >= MAX_TRANSFERS) {
            ObserverNetwork.sendArchive(p, new ObserverArchiveListPacket(false, "服务器同时下载数已满，请稍后再试", List.of()));
            return;
        }
        if (!ReplayRecordStore.validId(r.recordingId())) {
            ObserverNetwork.sendArchive(p, new ObserverArchiveListPacket(false, "无效的录像编号", List.of()));
            return;
        }
        TICKETS.put(ticket, p.getUUID());
        ReplayRecordServer.writer().read(ReplayRecordServer.root(p.server), r.recordingId(), r.file(), ticket);
    }

    /** An IO answer carrying a ticket (from ReplayRecordServer's event poll). */
    static void accept(MinecraftServer server, ReplayRecordEvent e) {
        UUID who = TICKETS.remove((int) e.ticket());
        ServerPlayer p = who == null ? null : server.getPlayerList().getPlayer(who);
        if (p == null || !p.hasPermissions(2)) return;
        switch (e.kind()) {
            case LISTING -> ObserverNetwork.sendArchive(p, listing(e.listing(), ReplayRecordServer.recording() ? "（有一场正在录制，结束后可下载最后一段）" : ""));
            case SEGMENT_DATA -> {
                if (TRANSFERS.size() >= MAX_TRANSFERS) {
                    ObserverNetwork.sendArchive(p, new ObserverArchiveListPacket(false, "服务器同时下载数已满，请稍后再试", List.of()));
                    return;
                }
                TRANSFERS.put(who, new ReplayRecordTransfer(who, (int) e.ticket(), e.recordingId(), e.message(), e.data()));
            }
            case FAILED -> ObserverNetwork.sendArchive(p, new ObserverArchiveListPacket(false, clip("读取失败：" + e.message()), List.of()));
            default -> {
            }
        }
    }

    static ObserverArchiveListPacket listing(List<ReplayRecordManifest> all, String note) {
        List<ObserverArchiveEntry> entries = new ArrayList<>();
        for (ReplayRecordManifest m : all) {
            if (entries.size() >= ObserverArchiveListPacket.MAX_ENTRIES) break;
            List<ObserverArchiveSegment> segs = new ArrayList<>();
            for (ReplayRecordSegmentInfo s : m.segments()) {
                if (segs.size() >= ObserverArchiveEntry.MAX_SEGMENTS) break;
                ObserverArchiveSegment a = new ObserverArchiveSegment(s.dimension(), s.index(), s.file(), s.bytes(), s.startMs(), s.durationMs());
                if (a.valid()) segs.add(a);
            }
            ObserverArchiveEntry entry = new ObserverArchiveEntry(m.id(), clip(m.name(), ObserverArchiveEntry.MAX_NAME), clip(m.startedBy(), ObserverArchiveEntry.MAX_BY),
                    Math.max(0, m.startedAtEpochMs()), Math.max(0, m.durationMs()), m.finished(), Math.max(0, m.bytes()), segs);
            if (entry.valid()) entries.add(entry);
        }
        String msg = entries.isEmpty() ? "服务器上还没有录像：/radar_replay record start [名字]" : "服务器录像 " + entries.size() + " 场" + note;
        return new ObserverArchiveListPacket(true, clip(msg), entries);
    }

    private static String clip(String s) {
        return clip(s, ObserverArchiveListPacket.MAX_MESSAGE);
    }

    private static String clip(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) : s;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || TRANSFERS.isEmpty()) return;
        MinecraftServer server = event.getServer();
        for (Iterator<ReplayRecordTransfer> it = TRANSFERS.values().iterator(); it.hasNext(); ) {
            ReplayRecordTransfer t = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(t.player);
            if (p == null || !p.hasPermissions(2)) {
                it.remove();
                continue;
            }
            int count = ObserverArchiveChunkPacket.count(t.data.length);
            for (int i = 0; i < CHUNKS_PER_TICK && t.next < count; i++, t.next++) {
                int from = t.next * ObserverArchiveChunkPacket.CHUNK, to = Math.min(t.data.length, from + ObserverArchiveChunkPacket.CHUNK);
                ObserverNetwork.sendChunk(p, new ObserverArchiveChunkPacket(t.ticket, t.recordingId, t.file, t.next, count, t.data.length,
                        Arrays.copyOfRange(t.data, from, to)));
            }
            if (t.next >= count) it.remove();
        }
    }

    static void clear() {
        TICKETS.clear();
        TRANSFERS.clear();
        LAST_REQUEST.clear();
    }
}
