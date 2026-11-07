package com.yourname.radaraddon.observer.record;

import com.yourname.radaraddon.observer.ObserverFeedShot;
import com.yourname.radaraddon.observer.ReplayCombatBatch;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One running server recording (OBS-07): frame cadence (FRAME_TICKS), the uncrewed-hull rate (AI_EVERY_FRAMES) and its degrade switch,
 * one open segment per dimension (rolled when full), the 2-hour and size stops, and the IO events. The server thread owns it; every
 * disk operation goes to ReplayRecordWriter. Pure Java.
 */
public final class ReplayRecordSession {
    final String id, name, startedBy;
    final long startedAtEpochMs, startTick;
    final Path root;
    private final ReplayRecordWriter writer;
    private final String mapKey;
    private final Map<String, ReplayRecordSegment> open = new LinkedHashMap<>();
    private final Map<String, Integer> nextIndex = new HashMap<>();
    private final Map<String,Long> combatCursors=new HashMap<>();
    private long frameNo = -1, lastFrameTick = Long.MIN_VALUE / 2;
    private long dropped, bytesOnDisk, framesWritten;
    private int segmentsSaved, overBudget, lastHulls, lastCrewed, lastShots, hullsNow, crewedNow, shotsNow;
    private long degradeUntilFrame = -1, lastNanos, maxNanos, sumNanos, samples;
    private String failure = "";
    private boolean stopped;

    public ReplayRecordSession(ReplayRecordWriter writer, Path root, String id, String name, String startedBy, long startedAtEpochMs, long startTick) {
        this(writer, root, id, name, startedBy, startedAtEpochMs, startTick, "");
    }

    public ReplayRecordSession(ReplayRecordWriter writer, Path root, String id, String name, String startedBy, long startedAtEpochMs, long startTick, String mapKey) {
        this.mapKey = mapKey;
        this.writer = writer;
        this.root = root;
        this.id = id;
        this.name = name;
        this.startedBy = startedBy;
        this.startedAtEpochMs = startedAtEpochMs;
        this.startTick = startTick;
        writer.begin(root, new ReplayRecordManifest(id, name, startedBy, startedAtEpochMs, false, "", 0, List.of()));
    }

    public String id() {
        return id;
    }

    public boolean stopped() {
        return stopped;
    }

    public long elapsedTicks(long tick) {
        return Math.max(0, tick - startTick);
    }

    /** A frame is due every FRAME_TICKS ticks from the start. */
    public boolean due(long tick) {
        return !stopped && tick - lastFrameTick >= ReplayRecordLimits.FRAME_TICKS;
    }

    /** Starts a frame (call once per due tick, before frame(...) for each dimension). */
    public void beginFrame(long tick) {
        lastFrameTick = tick;
        frameNo++;
        hullsNow = crewedNow = shotsNow = 0;
    }

    /** The IO thread is behind: this due frame is skipped (counted), nothing is sampled. */
    public void drop(long tick) {
        lastFrameTick = tick;
        frameNo++;
        dropped++;
    }

    /** Uncrewed hulls far from crew this frame (1 Hz), unless degraded. Uncrewed hulls near crew: every frame unless degraded. */
    public boolean uncrewedDue() {
        return !degraded() && frameNo % ReplayRecordLimits.AI_EVERY_FRAMES == 0;
    }

    public boolean degraded() {
        return frameNo < degradeUntilFrame;
    }

    public boolean knows(String dimension, long shipId) {
        ReplayRecordSegment s = open.get(dimension);
        return s != null && s.knows(shipId);
    }

    /** Encodes one dimension's frame and hands its bytes to the IO thread; a full segment is closed and the frame goes to a new one. */
    public void frame(long tick, String dimension, List<ReplayRecordHull> hulls, List<ObserverFeedShot> shots) {
        frame(tick,dimension,hulls,shots,null);
    }
    long combatCursor(String dimension){return combatCursors.getOrDefault(dimension,-1L);}
    void recordCombat(long tick,String dimension,ReplayCombatBatch batch){
        if(batch==null)return;
        combatCursors.put(dimension,batch.cursor());
        ReplayRecordSegment seg=open.get(dimension);
        if(seg==null&&(!batch.changes().isEmpty()||!batch.locks().isEmpty()))
            seg=openSegment(dimension,firstCombatTick(tick,batch));
        if(seg!=null)seg.combat.sample(batch,Math.min(ReplayRecordLimits.SEGMENT_MAX_MS,(tick-seg.startTick)*50));
    }
    private long firstCombatTick(long tick,ReplayCombatBatch batch){
        if(batch==null||batch.changes().isEmpty())return tick;
        return Math.max(startTick,Math.min(tick,batch.changes().get(0).timeMillis()/50));
    }
    public void frame(long tick,String dimension,List<ReplayRecordHull> hulls,List<ObserverFeedShot> shots,ReplayCombatBatch batch){
        if (stopped) return;
        ReplayRecordSegment seg = open.get(dimension);
        if (seg == null && hulls.isEmpty() && shots.isEmpty() && (batch==null || batch.locks().isEmpty()&&batch.changes().isEmpty())) {
            if(batch!=null)combatCursors.put(dimension,batch.cursor());
            return;
        }
        if (seg == null) seg = openSegment(dimension, firstCombatTick(tick,batch));
        byte[] bytes = seg.frame(tick, hulls, shots);
        if (bytes == ReplayRecordSegment.ROLL) {
            closeSegment(seg, "分段已满，下一段继续");
            seg = openSegment(dimension, firstCombatTick(tick,batch));
            bytes = seg.frame(tick, hulls, shots);
        }
        if (bytes == null || bytes == ReplayRecordSegment.ROLL) return;
        recordCombat(tick,dimension,batch);
        writer.append(root, id, ReplayRecordStore.segmentFile(dimension, seg.index), bytes);
        framesWritten++;
        // counts of this frame over every dimension (status)
        for (ReplayRecordHull h : hulls) if (h.crewed()) crewedNow++;
        hullsNow += hulls.size();
        shotsNow += shots.size();
        lastHulls = hullsNow;
        lastCrewed = crewedNow;
        lastShots = shotsNow;
    }

    /** Sampling time of the last frame (all dimensions): three frames over SAMPLE_BUDGET_NANOS skip uncrewed hulls for a while. */
    public void sampled(long nanos) {
        lastNanos = nanos;
        maxNanos = Math.max(maxNanos, nanos);
        sumNanos += nanos;
        samples++;
        if (nanos > ReplayRecordLimits.SAMPLE_BUDGET_NANOS) {
            if (++overBudget >= ReplayRecordLimits.DEGRADE_AFTER) {
                degradeUntilFrame = frameNo + ReplayRecordLimits.DEGRADE_FRAMES;
                overBudget = 0;
            }
        } else overBudget = 0;
    }

    /** Why the recording must stop now, or null: two hours, the per-recording size limit, or an IO failure. */
    public String autoStopReason(long tick) {
        if (elapsedTicks(tick) >= ReplayRecordLimits.MAX_TICKS) return "已录满 2 小时，自动停止";
        if (bytesOnDisk >= ReplayRecordLimits.MAX_RECORDING_BYTES) return "单场录像达到 768 MiB 上限，自动停止";
        if (!failure.isEmpty()) return "写盘失败，已停止：" + failure;
        return null;
    }

    /** Closes every open segment and finishes the manifest; idempotent. */
    public void stop(long tick, String reason) {
        if (stopped) return;
        for (ReplayRecordSegment seg : new ArrayList<>(open.values())) closeSegment(seg, reason);
        writer.finish(root, id, reason, elapsedTicks(tick) * 50L);
        stopped = true;
    }

    /** An IO event for this recording (polled by the server). */
    public void accept(ReplayRecordEvent e) {
        if (e == null || !id.equals(e.recordingId())) return;
        if (e.kind() == ReplayRecordEvent.Kind.SEGMENT_SAVED) {
            segmentsSaved++;
            bytesOnDisk = e.bytes();
        } else if (e.kind() == ReplayRecordEvent.Kind.FAILED && e.ticket() == 0 && failure.isEmpty()) {
            failure = e.message();
        }
    }

    public String status(long tick) {
        long s = elapsedTicks(tick) / 20;
        long pendingOpen = 0;
        for (ReplayRecordSegment seg : open.values()) pendingOpen += seg.encodedBytes();
        double avg = samples == 0 ? 0 : sumNanos / (double) samples / 1e6;
        return String.format(Locale.ROOT,
                "录制中「%s」%d:%02d:%02d / 2:00:00 · 载具 %d（玩家 %d）· 弹药/干扰 %d · 已存 %d 段 %.1f MiB · 当前段 %.1f MiB 未压缩 · 丢帧 %d · 采样 %.2f/%.2f ms（均/峰）%s",
                name, s / 3600, s / 60 % 60, s % 60, lastHulls, lastCrewed, lastShots, segmentsSaved, bytesOnDisk / 1048576.0,
                pendingOpen / 1048576.0, dropped, avg, maxNanos / 1e6, degraded() ? " · 降级：暂不录无人载具" : "");
    }

    long framesWritten() {
        return framesWritten;
    }

    long dropped() {
        return dropped;
    }

    long bytesOnDisk() {
        return bytesOnDisk;
    }

    private ReplayRecordSegment openSegment(String dimension, long tick) {
        int index = nextIndex.getOrDefault(dimension, 0);
        nextIndex.put(dimension, index + 1);
        ReplayRecordSegment seg = new ReplayRecordSegment(dimension, index, tick, startedAtEpochMs + elapsedTicks(tick) * 50L, mapKey);
        open.put(dimension, seg);
        return seg;
    }

    private void closeSegment(ReplayRecordSegment seg, String reason) {
        open.remove(seg.dimension);
        if (seg.frames() == 0 && seg.combat.size()==0) return;
        writer.closeSegment(root, id, ReplayRecordStore.segmentFile(seg.dimension, seg.index), seg.header(reason), elapsedTicks(seg.startTick) * 50L);
    }
}
