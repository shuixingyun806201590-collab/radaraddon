package com.yourname.radaraddon.client.observer.replay;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One recorded projectile's samples, for following it in the replay. Between two adjacent samples (≤250 ms, ≤512 blocks
 * apart, as the trails use) the path is a cubic Hermite through both samples whose tangents are the stored v3 velocities,
 * or Catmull-Rom tangents from the neighbouring samples for v1/v2 files. Across a gap it holds the earlier sample: nothing
 * is invented while the projectile was not seen. The end is the last disappearance event (v3) or the last sample.
 */
public final class ReplayMunitionTrack {
    public static final long MAX_GAP_MS = 250;
    private final UUID id;
    private final String kind;
    private final long[] times;
    private final ReplayVec3[] positions, velocities;
    private final long endTime;
    private final ReplayVec3 end;

    private ReplayMunitionTrack(UUID id, String kind, long[] times, ReplayVec3[] positions, ReplayVec3[] velocities, long endTime, ReplayVec3 end) {
        this.id = id; this.kind = kind; this.times = times; this.positions = positions; this.velocities = velocities;
        this.endTime = endTime; this.end = end;
    }

    /** Null when the clip never saw this projectile. */
    public static ReplayMunitionTrack of(ReplayClip clip, UUID id) {
        List<Long> times = new ArrayList<>();
        List<ReplayVec3> positions = new ArrayList<>(), stored = new ArrayList<>();
        String kind = null;
        long vanishTime = -1;
        ReplayVec3 vanishAt = null;
        for (ReplayFrame frame : clip.frames()) {
            for (ReplayProjectile p : frame.projectiles()) if (p.id().equals(id)) {
                times.add(frame.timeMillis()); positions.add(p.position()); stored.add(p.velocity()); kind = p.kind();
                break;
            }
            for (ReplayVanish v : frame.vanished()) if (v.id().equals(id)) {
                vanishTime = frame.timeMillis(); vanishAt = v.position(); kind = kind == null ? v.kind() : kind;
                break;
            }
        }
        if (times.isEmpty()) return null;
        int n = times.size();
        long[] t = new long[n];
        for (int i = 0; i < n; i++) t[i] = times.get(i);
        ReplayVec3[] p = positions.toArray(new ReplayVec3[0]), v = new ReplayVec3[n];
        for (int i = 0; i < n; i++) v[i] = stored.get(i) != null ? stored.get(i) : tangent(t, p, i);
        boolean vanishedLast = vanishAt != null && vanishTime > t[n - 1];
        return new ReplayMunitionTrack(id, kind, t, p, v, vanishedLast ? vanishTime : t[n - 1], vanishedLast ? vanishAt : p[n - 1]);
    }

    public UUID id() { return id; }
    public String kind() { return kind; }
    public long startTime() { return times[0]; }
    public long endTime() { return endTime; }
    public ReplayVec3 end() { return end; }
    public ReplayVec3 first() { return positions[0]; }
    public int samples() { return times.length; }

    /** Position at a replay time, clamped to the first sample before launch and to the end point after it. */
    public ReplayVec3 position(double timeMs) {
        if (timeMs >= endTime) return end;
        int i = floor(timeMs);
        if (i < 0) return positions[0];
        if (!joined(i)) return positions[i];
        double h = (times[i + 1] - times[i]) / 1000.0, s = (timeMs - times[i]) / (times[i + 1] - times[i]);
        double s2 = s * s, s3 = s2 * s;
        double a = 2 * s3 - 3 * s2 + 1, b = (s3 - 2 * s2 + s) * h, c = -2 * s3 + 3 * s2, d = (s3 - s2) * h;
        ReplayVec3 p0 = positions[i], p1 = positions[i + 1], m0 = velocities[i], m1 = velocities[i + 1];
        return new ReplayVec3(a * p0.x() + b * m0.x() + c * p1.x() + d * m1.x(),
                a * p0.y() + b * m0.y() + c * p1.y() + d * m1.y(),
                a * p0.z() + b * m0.z() + c * p1.z() + d * m1.z());
    }

    /** Velocity (blocks per second) of the same curve; zero while holding across a gap or after the end. */
    public ReplayVec3 velocity(double timeMs) {
        if (timeMs >= endTime) return new ReplayVec3(0, 0, 0);
        int i = floor(timeMs);
        if (i < 0) return velocities[0];
        if (!joined(i)) return i == times.length - 1 ? velocities[i] : new ReplayVec3(0, 0, 0);
        double h = (times[i + 1] - times[i]) / 1000.0, s = (timeMs - times[i]) / (times[i + 1] - times[i]);
        double s2 = s * s;
        double a = (6 * s2 - 6 * s) / h, b = 3 * s2 - 4 * s + 1, c = (-6 * s2 + 6 * s) / h, d = 3 * s2 - 2 * s;
        ReplayVec3 p0 = positions[i], p1 = positions[i + 1], m0 = velocities[i], m1 = velocities[i + 1];
        return new ReplayVec3(a * p0.x() + b * m0.x() + c * p1.x() + d * m1.x(),
                a * p0.y() + b * m0.y() + c * p1.y() + d * m1.y(),
                a * p0.z() + b * m0.z() + c * p1.z() + d * m1.z());
    }

    /** Recorded samples in [from, to] (for the trail), oldest first. */
    public List<ReplayVec3> samples(double from, double to) {
        List<ReplayVec3> out = new ArrayList<>();
        for (int i = 0; i < times.length; i++) if (times[i] >= from && times[i] <= to) out.add(positions[i]);
        return out;
    }

    private int floor(double timeMs) {
        int lo = 0, hi = times.length - 1;
        if (timeMs < times[0]) return -1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (times[mid] <= timeMs) lo = mid; else hi = mid - 1;
        }
        return lo;
    }

    private boolean joined(int i) {
        return i + 1 < times.length && times[i + 1] - times[i] <= MAX_GAP_MS && times[i + 1] > times[i]
                && ReplayTrailWindow.continuous(positions[i], positions[i + 1]);
    }

    /** Catmull-Rom tangent from joined neighbours (one-sided at a track end); zero for a lone sample. */
    private static ReplayVec3 tangent(long[] t, ReplayVec3[] p, int i) {
        boolean before = i > 0 && t[i] - t[i - 1] <= MAX_GAP_MS && ReplayTrailWindow.continuous(p[i - 1], p[i]);
        boolean after = i + 1 < t.length && t[i + 1] - t[i] <= MAX_GAP_MS && ReplayTrailWindow.continuous(p[i], p[i + 1]);
        int a = before ? i - 1 : i, b = after ? i + 1 : i;
        if (a == b || t[b] <= t[a]) return new ReplayVec3(0, 0, 0);
        double h = (t[b] - t[a]) / 1000.0;
        return new ReplayVec3((p[b].x() - p[a].x()) / h, (p[b].y() - p[a].y()) / h, (p[b].z() - p[a].z()) / h);
    }
}
