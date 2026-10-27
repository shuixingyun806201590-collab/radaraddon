package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.display.SensorDisplayMode;
import com.yourname.radaraddon.vs2.ShipScanResult;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight rolling PPI snapshots for replay scrubbing (no full textures).
 */
public final class PpiReplayBuffer {

    public static final class SearchBlip {
        public final long shipId;
        public final double relX;
        public final double relZ;
        public final int color;

        public SearchBlip(long shipId, double relX, double relZ, int color) {
            this.shipId = shipId;
            this.relX = relX;
            this.relZ = relZ;
            this.color = color;
        }
    }

    public static final class SonarContact {
        public final long shipId;
        public final double x;
        public final double z;
        public final float snr;
        public final float dist;

        public SonarContact(long shipId, double x, double z, float snr, float dist) {
            this.shipId = shipId;
            this.x = x;
            this.z = z;
            this.snr = snr;
            this.dist = dist;
        }
    }

    public static final class Frame {
        public final long capturedAtMs;
        public final List<SearchBlip> searchBlips = new ArrayList<>();
        public final List<SonarContact> sonarContacts = new ArrayList<>();
        public int searchRadius;

        public Frame(long capturedAtMs) {
            this.capturedAtMs = capturedAtMs;
        }
    }

    private static final int CAPTURE_INTERVAL_MS = 200;
    private static final int MAX_FRAMES = 25;

    private static final Map<BlockPos, Deque<Frame>> FRAMES = new ConcurrentHashMap<>();
    private static final Map<BlockPos, Long> LAST_CAPTURE = new ConcurrentHashMap<>();

    private static volatile boolean replaying;
    private static volatile float scrubPos = 1f;

    private PpiReplayBuffer() {}

    public static void tickCapture(BlockPos source, SensorDisplayMode mode) {
        if (source == null) return;
        long now = System.currentTimeMillis();
        BlockPos key = source.immutable();
        Long last = LAST_CAPTURE.get(key);
        if (last != null && now - last < CAPTURE_INTERVAL_MS) return;
        LAST_CAPTURE.put(key, now);

        Frame frame = new Frame(now);
        switch (mode) {
            case SONAR -> captureSonar(source, frame);
            case SEARCH, AUTO, SPLIT -> captureSearch(source, frame);
            default -> {}
        }

        Deque<Frame> deque = FRAMES.computeIfAbsent(key, k -> new ArrayDeque<>());
        deque.addLast(frame);
        while (deque.size() > MAX_FRAMES) deque.removeFirst();
    }

    private static void captureSearch(BlockPos source, Frame frame) {
        SensorFeedCache.SearchFeed f = SensorFeedCache.getSearch(source);
        if (f == null) return;
        frame.searchRadius = f.radius;
        var radarPos = f.radarWorldPos;
        for (ShipScanResult ship : f.results) {
            double relX = ship.center.x - radarPos.x;
            double relZ = ship.center.z - radarPos.z;
            if (Math.hypot(relX, relZ) > f.radius) continue;
            frame.searchBlips.add(new SearchBlip(ship.shipId, relX, relZ, ship.getColor()));
        }
    }

    private static void captureSonar(BlockPos source, Frame frame) {
        SensorFeedCache.SonarFeed f = SensorFeedCache.getSonar(source);
        if (f == null) return;
        for (com.yourname.radaraddon.block.entity.SonarContact ct : f.contacts) {
            if (f.ownShipId > 0 && ct.shipId() == f.ownShipId) continue;
            frame.sonarContacts.add(new SonarContact(
                    ct.shipId(), ct.x(), ct.z(), ct.snr(), (float) ct.dist()));
        }
    }

    @Nullable
    public static Frame getFrame(BlockPos source, int ageIndex) {
        if (source == null) return null;
        Deque<Frame> deque = FRAMES.get(source.immutable());
        if (deque == null || deque.isEmpty()) return null;
        int idx = deque.size() - 1 - ageIndex;
        if (idx < 0) return deque.peekFirst();
        int i = 0;
        for (Frame f : deque) {
            if (i == idx) return f;
            i++;
        }
        return deque.peekLast();
    }

    public static Frame scrub(BlockPos source, float t) {
        scrubPos = Math.max(0f, Math.min(1f, t));
        if (source == null) return null;
        Deque<Frame> deque = FRAMES.get(source.immutable());
        if (deque == null || deque.isEmpty()) return null;
        int idx = Math.round(scrubPos * (deque.size() - 1));
        return getFrame(source, deque.size() - 1 - idx);
    }

    public static void setReplaying(boolean active) {
        replaying = active;
        if (!active) scrubPos = 1f;
    }

    public static void setActive(boolean active) {
        setReplaying(active);
    }

    /** 断线/退档：BlockPos 键在新存档无意义，全部丢弃并退出回放。 */
    public static void clearAll() {
        FRAMES.clear();
        LAST_CAPTURE.clear();
        replaying = false;
        scrubPos = 1f;
    }

    public static boolean isReplaying() {
        return replaying;
    }

    public static float getScrubPos() {
        return scrubPos;
    }

    public static int frameCount(@Nullable BlockPos source) {
        if (source == null) return 0;
        Deque<Frame> deque = FRAMES.get(source.immutable());
        return deque == null ? 0 : deque.size();
    }

    /** 0-based index into buffer for current scrub (oldest=0). */
    public static int scrubIndex(@Nullable BlockPos source) {
        int n = frameCount(source);
        if (n <= 1) return 0;
        return Math.round(scrubPos * (n - 1));
    }
}
