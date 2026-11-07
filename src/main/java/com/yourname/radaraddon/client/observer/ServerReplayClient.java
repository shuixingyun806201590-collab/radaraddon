package com.yourname.radaraddon.client.observer;

import com.yourname.radaraddon.client.observer.replay.ReplayDownload;
import com.yourname.radaraddon.client.observer.replay.ReplayClip;
import com.yourname.radaraddon.client.worldmap.WorldMapSurveyFocus;
import com.yourname.radaraddon.client.worldmap.GpsClientWorldKey;
import com.yourname.radaraddon.client.worldmap.WorldMapEngine;
import com.yourname.radaraddon.observer.net.ObserverArchiveChunkPacket;
import com.yourname.radaraddon.observer.net.ObserverArchiveEntry;
import com.yourname.radaraddon.observer.net.ObserverArchiveListPacket;
import com.yourname.radaraddon.observer.net.ObserverArchiveRequestPacket;
import com.yourname.radaraddon.observer.net.ObserverArchiveSegment;
import com.yourname.radaraddon.observer.net.ObserverClientBridge;
import com.yourname.radaraddon.observer.net.ObserverNetwork;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Locale;

/**
 * OBS-07 client side of server recordings: the operator's listing and one segment download at a time. A finished download is checked
 * by the replay codec and saved as a local recording (ReplayIO.importAsync, srv-*.rarpl); it plays from the title screen like any local
 * recording (the replay screen never runs inside a live world). Client thread only. Top-level class.
 */
public final class ServerReplayClient {
    private static List<ObserverArchiveEntry> entries = List.of();
    private static String status = "";
    private static ReplayDownload download;
    private static long version;

    static {
        ObserverClientBridge.installArchive(ServerReplayClient::acceptList, ServerReplayClient::acceptChunk);
    }

    private ServerReplayClient() {
    }

    /** Loads this class (installs the receivers); call from client setup or before the first request. */
    public static void init() {
    }

    public static List<ObserverArchiveEntry> entries() { return entries; }
    public static String status() { return status; }
    public static long version() { return version; }
    public static boolean downloading() { return download != null; }

    public static void requestList() {
        status = "正在向服务器请求录像列表…";
        version++;
        ObserverNetwork.send(new ObserverArchiveRequestPacket(ObserverArchiveRequestPacket.LIST, "", ""));
    }

    public static void fetch(ObserverArchiveEntry entry, ObserverArchiveSegment segment) {
        if (download != null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null) return;
        String mapKey = mc.getSingleplayerServer() != null ? WorldMapEngine.replayMapKey(mc) : GpsClientWorldKey.get(mc);
        download = new ReplayDownload(entry.id(), segment.file(), segment.dimension(), mapKey);
        status = String.format(Locale.ROOT, "正在下载「%s」%s（%.1f MiB）…", entry.name(), segment.file(), segment.bytes() / 1048576.0);
        version++;
        ObserverNetwork.send(new ObserverArchiveRequestPacket(ObserverArchiveRequestPacket.FETCH, entry.id(), segment.file()));
    }

    public static void cancel() {
        if (download == null) return;
        download = null;
        status = "已取消下载";
        version++;
        ObserverNetwork.send(new ObserverArchiveRequestPacket(ObserverArchiveRequestPacket.CANCEL, "", ""));
    }

    public static void disconnected() {
        download = null;
        entries = List.of();
        status = "";
        version++;
    }

    static void acceptList(ObserverArchiveListPacket p) {
        if (p.ok()) entries = p.entries();
        else download = null;   // a refusal or failure also ends a pending download
        status = p.message();
        version++;
    }

    static void acceptChunk(ObserverArchiveChunkPacket c) {
        ReplayDownload d = download;
        if (d == null) return;
        ReplayDownload.State state = d.accept(c.ticket(), c.recordingId(), c.file(), c.index(), c.count(), c.total(), c.data());
        switch (state) {
            case IGNORED -> { return; }
            case PROGRESS -> {
                if (d.received() % 16 != 1) return;
                status = String.format(Locale.ROOT, "下载中 %d%%", d.received() * 100 / Math.max(1, d.count()));
            }
            case ABORTED -> {
                download = null;
                status = d.error();
                ObserverNetwork.send(new ObserverArchiveRequestPacket(ObserverArchiveRequestPacket.CANCEL, "", ""));
            }
            case DONE -> {
                download = null;
                status = "下载完成，正在校验…";
                Minecraft mc = Minecraft.getInstance();
                var connection = mc.getConnection();
                var route=new java.util.concurrent.atomic.AtomicReference<List<Long>>(List.of());
                d.save(mc.gameDirectory.toPath(),clip->{
                    // Choose occupied areas on the IO worker. Only the bounded route and
                    // source strings cross back to the client, never the decoded clip.
                    if(clip.mapKey().isEmpty()||!clip.mapKey().equals(d.mapKey()))return;
                    route.set(surveyRoute(clip));
                }).whenComplete((path, failure) -> mc.execute(() -> {
                    if (mc.getConnection() != connection) return;
                    boolean surveying=failure==null&&WorldMapEngine.INSTANCE.surveyRecording(mc,d.mapKey(),d.dimension(),route.get());
                    status = failure != null ? "保存失败：" + message(failure)
                            : "已保存为本地录像 " + path.getFileName() + (surveying?" · 正在补绘航迹地图，保持连接可继续取图":"：返回标题画面后在 战场录像 中打开");
                    version++;
                }));
            }
        }
        version++;
    }

    /** Sample across the whole timeline, prioritising area crossings over parked hulls. */
    private static List<Long> surveyRoute(ReplayClip clip) {
        var moving=new java.util.LinkedHashSet<Long>();
        var shots=new java.util.LinkedHashSet<Long>();
        var visited=new java.util.LinkedHashSet<Long>();
        var previous=new java.util.HashMap<Long,Long>();
        var frames=clip.frames();
        int slices=Math.min(128,frames.size());
        for(int i=0;i<slices&&moving.size()<128;i++){
            var frame=frames.get(i*(frames.size()-1)/Math.max(1,slices-1));
            for(var pose:frame.poses()){
                var p=pose.position();
                if(!WorldMapSurveyFocus.valid(p.x(),p.z()))continue;
                long area=WorldMapSurveyFocus.area(p.x(),p.z());
                Long prior=previous.put(pose.id(),area);
                if(prior!=null&&prior!=area){moving.add(prior);if(moving.size()<128)moving.add(area);}
                if(visited.size()<128)visited.add(area);
                if(moving.size()>=128)break;
            }
            for(var shot:frame.projectiles()){
                if(shots.size()>=128)break;
                var p=shot.position();
                if(WorldMapSurveyFocus.valid(p.x(),p.z()))shots.add(WorldMapSurveyFocus.area(p.x(),p.z()));
            }
        }
        for(long area:shots){if(moving.size()>=128)break;moving.add(area);}
        for(long area:visited){if(moving.size()>=128)break;moving.add(area);}
        return List.copyOf(moving);
    }

    private static String message(Throwable t) {
        while (t.getCause() != null) t = t.getCause();
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }
}
