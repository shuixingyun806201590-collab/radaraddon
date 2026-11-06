package com.yourname.radaraddon.client.observer.replay;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Bounded per-object interpolation: OBS-07 distant uncrewed hulls are sampled at 1 Hz, not 5 Hz. */
public final class ReplayPoseSampler {
    public static final long MAX_GAP_MILLIS = 1200;
    public static final double MAX_STEP = 512;
    public static final int MAX_FRAMES_EACH_SIDE = 32, MAX_VISITS = 8192;
    private ReplayClip cachedClip;
    private int cachedFrame = -2;
    private List<ReplayPoseSample> spans = List.of();
    private int visits;

    /** Stable header order. Outside a valid observation pair only an exact recorded sample is shown. */
    public Map<Long, ReplayPoseSample> sample(ReplayClip clip, double timeMillis) {
        if (clip == null || !Double.isFinite(timeMillis) || timeMillis < 0 || timeMillis > clip.durationMillis())
            return Map.of();
        int frame = clip.floorFrame((long) timeMillis);
        if (frame < 0 || clip.frames().get(frame).timeMillis() > timeMillis) return Map.of();
        if (clip != cachedClip || frame != cachedFrame) {
            rebuild(clip, frame);
            cachedClip = clip;
            cachedFrame = frame;
        }
        Map<Long, ReplayPoseSample> result = new LinkedHashMap<>();
        for (ReplayPoseSample span : spans) {
            // A missing/late next observation is unknown, not permission to keep an object alive.
            if (span.next() == null && timeMillis != span.fromMillis()) continue;
            if (timeMillis < span.fromMillis() || timeMillis > span.toMillis()) continue;
            float fraction = span.next() == null ? 0 : (float) ((timeMillis - span.fromMillis())
                    / (span.toMillis() - span.fromMillis()));
            result.put(span.id(), new ReplayPoseSample(span.previous(), span.next(), span.fromMillis(),
                    span.toMillis(), fraction));
        }
        return Collections.unmodifiableMap(result);
    }

    /** Number of pose visits for the last cache rebuild (unchanged for render frames in one sample). */
    public int visits() { return visits; }

    private void rebuild(ReplayClip clip, int frame) {
        visits = 0;
        long at = clip.frames().get(frame).timeMillis();
        Set<Long> known = new HashSet<>();
        for (ReplayBody body : clip.bodies()) {
            if (known.size() >= ReplayLimits.MAX_BODIES) break;
            known.add(body.id());
        }
        Map<Long, ReplayPoseSample> previous = new HashMap<>();
        for (int i = frame; i >= 0 && frame - i < MAX_FRAMES_EACH_SIDE && visits < MAX_VISITS; i--) {
            ReplayFrame f = clip.frames().get(i);
            if (at - f.timeMillis() > MAX_GAP_MILLIS) break;
            for (ReplayPose pose : f.poses()) {
                if (visits >= MAX_VISITS) break;
                visits++;
                if (known.contains(pose.id())) previous.putIfAbsent(pose.id(),
                        new ReplayPoseSample(pose, null, f.timeMillis(), f.timeMillis(), 0));
            }
        }
        Set<Long> seenNext = new HashSet<>();
        for (int i = frame + 1; i < clip.frames().size() && i - frame <= MAX_FRAMES_EACH_SIDE
                && visits < MAX_VISITS; i++) {
            ReplayFrame f = clip.frames().get(i);
            if (f.timeMillis() - at > MAX_GAP_MILLIS) break;
            for (ReplayPose pose : f.poses()) {
                if (visits >= MAX_VISITS) break;
                visits++;
                ReplayPoseSample before = previous.get(pose.id());
                if (before == null || !seenNext.add(pose.id())) continue;
                long delta = f.timeMillis() - before.fromMillis();
                if (delta <= 0 || delta > MAX_GAP_MILLIS || !finite(before.previous()) || !finite(pose)
                        || ReplayPoseSample.distance(before.previous().position(), pose.position()) > MAX_STEP) continue;
                previous.put(pose.id(), new ReplayPoseSample(before.previous(), pose,
                        before.fromMillis(), f.timeMillis(), 0));
            }
        }
        List<ReplayPoseSample> ordered = new ArrayList<>();
        for (ReplayBody body : clip.bodies()) {
            ReplayPoseSample span = previous.get(body.id());
            if (span != null && finite(span.previous())) ordered.add(span);
        }
        spans = List.copyOf(ordered);
    }

    private static boolean finite(ReplayPose pose) {
        return pose != null && finite(pose.position()) && finite(pose.axisX())
                && finite(pose.axisY()) && finite(pose.axisZ());
    }
    private static boolean finite(ReplayVec3 v) { return v != null && v.finite(); }
}
