package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import com.yourname.radaraddon.radar.AirborneTrackFile;
import com.yourname.radaraddon.radar.AirborneTrackQuality;
import com.yourname.radaraddon.radar.AirborneCaptureState;
import net.minecraft.world.phys.Vec3;

/** Adapts the server's observation to a display. RF targets never query client ships here. */
public final class AirborneContactView {
    private AirborneContactView() {}

    public static int profileId(SensorFeedCache.AirborneFeed feed) {
        int id = feed != null && feed.scan != null ? feed.scan.profileId : 0;
        return AirborneRadarProfile.isKnownId(id) ? id : 0;
    }

    /** Only the server's HMS body may provide this close-range visual observation. No client ship lookup. */
    static void applyHmsObservation(SensorFeedCache.AirborneFeed feed) {
        feed.hmsLockId = 0L;
        if (!feed.fromRadar || !feed.powered || feed.mode != AirborneRadarBlockEntity.AirborneMode.HMS
                || feed.primaryLockedId == 0L || feed.scan != null && feed.scan.eoLockId == feed.primaryLockedId
                || !Double.isFinite(feed.targetDistance) || feed.targetDistance <= 0
                || !finite(feed.targetPos) || !finite(feed.targetVel)) return;
        // The server validates the 500 m eye-origin cone; radar-origin distance is not the same measurement.
        feed.hmsLockId = feed.primaryLockedId;
        AirborneRadarTarget observed = primary(feed);
        feed.targets.removeIf(target -> target != null && target.shipId() == feed.hmsLockId);
        feed.targets.add(0, new AirborneRadarTarget(feed.hmsLockId, feed.targetPos, feed.targetVel,
                feed.targetDistance, false, false).withClassification(
                        observed != null ? observed.targetDomain : 0, observed != null ? observed.sizeClass : 0));
    }

    private static boolean finite(Vec3 point) {
        return point != null && Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z);
    }

    private static boolean hmsSnapshot(AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed) {
        return target != null && feed != null && feed.fromRadar
                && feed.mode == AirborneRadarBlockEntity.AirborneMode.HMS
                && feed.hmsLockId != 0L && feed.hmsLockId == feed.primaryLockedId && target.shipId() == feed.hmsLockId;
    }

    public static boolean hms(AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed) {
        return hms(target, feed, System.currentTimeMillis());
    }

    public static boolean hms(AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed, long now) {
        return hmsSnapshot(target, feed) && feed.powered && AirborneContactStyle.freshForStable(0, elapsed(feed, now));
    }

    /** Available display scales depend on server budget/received plots, never on a model's nominal range. */
    public static double rangeExtent(SensorFeedCache.AirborneFeed feed) {
        if (feed == null) return 0.0;
        double extent = Double.isFinite(feed.displayRange) ? Math.max(0.0, feed.displayRange) : 0.0;
        if (feed.scan != null && Float.isFinite(feed.scan.queryEnvelopeMeters))
            extent = Math.max(extent, feed.scan.queryEnvelopeMeters);
        long now = System.currentTimeMillis();
        if (feed.targets != null) for (AirborneRadarTarget target : feed.targets) {
            if (target == null || target.shipId() == 0L || target.pos() == null
                    || !Double.isFinite(target.distance()) || opacity(target, feed, now) <= 0.01f) continue;
            extent = Math.max(extent, target.distance());
        }
        return extent;
    }

    public static long elapsed(SensorFeedCache.AirborneFeed feed, long now) {
        if (feed == null) return 0L;
        long observedAt = feed.observationUpdatedAtMs > 0L ? feed.observationUpdatedAtMs : feed.updatedAtMs;
        return observedAt <= 0L ? 0L : Math.max(0L, now - observedAt);
    }

    public static Vec3 position(AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed) {
        return position(target, feed, System.currentTimeMillis());
    }

    public static Vec3 position(AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed, long now) {
        if (target == null || target.pos() == null) return null;
        double seconds = AirborneContactStyle.extrapolationSeconds(target.trackState(), target.memoryAge(),
                elapsed(feed, now));
        return target.vel() == null || seconds <= 0 ? target.pos() : target.pos().add(target.vel().scale(seconds));
    }

    public static boolean eo(AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed) {
        return target != null && feed != null && feed.scan != null
                && feed.scan.eoLockId != 0L && target.shipId() == feed.scan.eoLockId;
    }

    public static boolean degraded(AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed) {
        return target != null && !target.iffFriend() && !eo(target, feed) && !hms(target, feed)
                && (target.captureState() >= AirborneCaptureState.MEMORY || target.captureState() < 0
                || AirborneContactStyle.degraded(target.trackState(), target.quality(), target.jammed()));
    }

    public static float opacity(AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed, long now) {
        if (target == null || (target.shipId() == 0L && !target.iffFriend())) return 0f;
        if (target.iffFriend() || eo(target, feed)) return 1f;
        if (hmsSnapshot(target, feed)) return hms(target, feed, now) ? 1f : 0f;
        return AirborneContactStyle.opacity(target.shipId(), target.trackState(), target.quality(), target.jammed(),
                target.memoryAge(), elapsed(feed, now), now, AirborneTrackQuality.FADE_START_TICKS, AirborneTrackFile.MEMORY_TICKS,
                target.captureState() >= AirborneCaptureState.MEMORY);
    }

    public static String label(AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed) {
        if (target == null) return "NO CONTACT";
        if (target.iffFriend()) return "IFF";
        if (eo(target, feed)) return "EO";
        if (hmsSnapshot(target, feed)) return hms(target, feed) ? "HMS LOK" : "HMS LOST";
        if (target.captureState() == AirborneCaptureState.TRACKING && !freshForStable(target, feed)) return "STALE";
        String capture = AirborneContactStyle.captureLabel(target.captureState(), target.captureProgress());
        String motion = AirborneContactStyle.label(target.trackState(), target.quality(), target.jammed());
        if (target.captureState() >= AirborneCaptureState.MEMORY || target.captureState() < 0)
            return target.jammed() && target.captureState() == AirborneCaptureState.MEMORY ? "JAM MEM" : capture;
        if (motion.equals("LOST")) return motion;
        if (motion.isEmpty()) return capture;
        if (target.captureState() == AirborneCaptureState.TRACKING || motion.equals(capture)) return motion;
        return motion + " " + capture;
    }

    /** Selection/primary IDs identify an operator request; only the server can declare a stable RF track. */
    public static boolean stable(AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed) {
        if (target == null || target.shipId() == 0L) return false;
        if (eo(target, feed)) return true;
        if (hmsSnapshot(target, feed)) return false; // A head-track designation never becomes an RF fire-control solution.
        return target.captureState() == AirborneCaptureState.TRACKING && freshForStable(target, feed) && !degraded(target, feed)
                && opacity(target, feed, System.currentTimeMillis()) > 0.01f;
    }

    private static boolean freshForStable(AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed) {
        return AirborneContactStyle.freshForStable(target.memoryAge(), elapsed(feed, System.currentTimeMillis()));
    }

    public static AirborneRadarTarget primary(SensorFeedCache.AirborneFeed feed) {
        if (feed == null || feed.primaryLockedId == 0L || feed.targets == null) return null;
        for (AirborneRadarTarget target : feed.targets)
            if (target != null && target.shipId() == feed.primaryLockedId) return target;
        return null;
    }

    public static String captureStatus(SensorFeedCache.AirborneFeed feed) {
        AirborneRadarTarget target = primary(feed);
        return target == null ? "SEARCH" : label(target, feed);
    }

    public static boolean selectable(AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed) {
        if (hmsSnapshot(target, feed)) return hms(target, feed);
        return target != null && target.shipId() != 0L && (target.iffFriend() || eo(target, feed)
                || AirborneContactStyle.selectable(target.trackState(), target.quality(),
                AirborneContactStyle.ageTicks(target.memoryAge(), elapsed(feed, System.currentTimeMillis())),
                AirborneTrackFile.MEMORY_TICKS));
    }

    /** PixelCanvas overwrites alpha; fade brightness as well as the ARGB alpha. */
    public static int pixelColor(int color, float opacity) {
        float f = Math.max(0f, Math.min(1f, opacity));
        int r = Math.round(((color >>> 16) & 255) * f);
        int g = Math.round(((color >>> 8) & 255) * f);
        int b = Math.round((color & 255) * f);
        return 0xff000000 | (r << 16) | (g << 8) | b;
    }

    public static String status(SensorFeedCache.AirborneFeed feed) {
        if (feed == null) return "NO SIGNAL";
        if (!feed.fromRadar && profileId(feed) == 0)
            return feed.powered ? "WSO DATA" : "WSO OFF";
        String model = AirborneRadarProfile.labelOf(profileId(feed));
        if (!feed.powered) return model + " OFF";
        if (feed.mode == AirborneRadarBlockEntity.AirborneMode.HMS)
            return model + (hms(primary(feed), feed) ? " HMS LOK" : " HMS")
                    + (feed.scan == null || !feed.scan.rfReady ? " NO RF" : "");
        if (feed.scan == null || !feed.scan.rfReady) return model + " NO ANT";
        if (feed.scan.eoLockId != 0L) return model + " EO";
        if (feed.scan.interleaved) return model + (feed.scan.following ? " TWS FOLLOW" : " TWS SEARCH")
                + (primary(feed) != null ? " " + captureStatus(feed) : "");
        return model + " " + captureStatus(feed);
    }

    public static String shortStatus(SensorFeedCache.AirborneFeed feed) {
        String value = status(feed);
        String model = AirborneRadarProfile.labelOf(profileId(feed));
        return value.startsWith(model) ? AirborneRadarProfile.shortLabelOf(profileId(feed)) + value.substring(model.length()) : value;
    }
}
