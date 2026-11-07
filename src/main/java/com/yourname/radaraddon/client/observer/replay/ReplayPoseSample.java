package com.yourname.radaraddon.client.observer.replay;

/** Two recorded observations, never a predicted/extrapolated pose. Times are recording-relative. */
public record ReplayPoseSample(ReplayPose previous, ReplayPose next, long fromMillis, long toMillis,
                               float fraction) {
    public long id() { return previous.id(); }
    public double speed() {
        if (next == null || toMillis <= fromMillis) return Double.NaN;
        return distance(previous.position(), next.position()) * 1000 / (toMillis - fromMillis);
    }
    static double distance(ReplayVec3 a, ReplayVec3 b) {
        return Math.hypot(Math.hypot(a.x() - b.x(), a.y() - b.y()), a.z() - b.z());
    }
}
