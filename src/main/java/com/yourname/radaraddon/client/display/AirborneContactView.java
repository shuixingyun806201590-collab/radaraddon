package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import com.yourname.radaraddon.radar.AirborneTrackFile;
import com.yourname.radaraddon.radar.AirborneTrackQuality;
import net.minecraft.world.phys.Vec3;

/** Adapts the server's observation to a display. RF targets never query client ships here. */
public final class AirborneContactView {
    private AirborneContactView() {}

    public static int profileId(SensorFeedCache.AirborneFeed feed) {
        int id = feed != null && feed.scan != null ? feed.scan.profileId : 0;
        return AirborneRadarProfile.isKnownId(id) ? id : 0;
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
        return target != null && !target.iffFriend() && !eo(target, feed)
                && AirborneContactStyle.degraded(target.trackState(), target.quality(), target.jammed());
    }

    public static float opacity(AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed, long now) {
        if (target == null || (target.shipId() == 0L && !target.iffFriend())) return 0f;
        if (target.iffFriend() || eo(target, feed)) return 1f;
        return AirborneContactStyle.opacity(target.shipId(), target.trackState(), target.quality(), target.jammed(),
                target.memoryAge(), elapsed(feed, now), now, AirborneTrackQuality.FADE_START_TICKS, AirborneTrackFile.MEMORY_TICKS);
    }

    public static String label(AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed) {
        return degraded(target, feed)
                ? AirborneContactStyle.label(target.trackState(), target.quality(), target.jammed()) : "";
    }

    public static boolean selectable(AirborneRadarTarget target, SensorFeedCache.AirborneFeed feed) {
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
        if (feed.scan == null || !feed.scan.rfReady) return model + " NO ANT";
        if (feed.scan.eoLockId != 0L) return model + " EO";
        if (feed.scan.interleaved) return model + (feed.scan.following ? " TWS TRK" : " TWS SEARCH");
        return model + (feed.primaryLockedId != 0L ? " TRACK" : " SEARCH");
    }
}
