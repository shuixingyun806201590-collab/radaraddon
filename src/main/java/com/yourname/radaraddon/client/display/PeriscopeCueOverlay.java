package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarContact;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * Finds active periscope optical cue (from sonar feed) for PPI overlays.
 */
public final class PeriscopeCueOverlay {

    public static final class Cue {
        public final double x, y, z;
        public final float bearing;
        public final float dist;

        public Cue(double x, double y, double z, float bearing, float dist) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.bearing = bearing;
            this.dist = dist;
        }
    }

    private PeriscopeCueOverlay() {}

    @Nullable
    public static Cue find(@Nullable BlockPos primary, @Nullable BlockPos secondary) {
        Cue c = fromFeed(primary);
        if (c != null) return c;
        c = fromFeed(secondary);
        if (c != null) return c;
        // Any live sonar feed on client (same-ship mark may sync via nearby sonar)
        for (var entry : SensorFeedCache.sonarEntries()) {
            Cue hit = fromContacts(entry.getValue());
            if (hit != null) return hit;
        }
        return null;
    }

    @Nullable
    private static Cue fromFeed(@Nullable BlockPos pos) {
        if (pos == null) return null;
        return fromContacts(SensorFeedCache.getSonar(pos));
    }

    @Nullable
    private static Cue fromContacts(@Nullable SensorFeedCache.SonarFeed f) {
        if (f == null || f.contacts == null) return null;
        for (SonarContact ct : f.contacts) {
            if (ct.shipId() != SonarBlockEntity.PERISCOPE_CUE_ID) continue;
            return new Cue(ct.x(), ct.y(), ct.z(), ct.bearingDeg(), (float) ct.dist());
        }
        return null;
    }

    /** Draw OPT bearing ray + diamond on a PPI centered at radar world origin. */
    public static void drawOnPpi(PixelCanvas c, int cx, int cy, int R,
                                 double originX, double originZ, double maxRange,
                                 Cue cue, int color) {
        if (cue == null || maxRange < 1) return;
        double relX = cue.x - originX;
        double relZ = cue.z - originZ;
        double dist = Math.hypot(relX, relZ);
        double nd = Math.min(1.0, dist / maxRange);
        double ang = Math.atan2(relZ, relX);
        int px = cx + (int) (Math.cos(ang) * nd * (R - 6));
        int py = cy + (int) (Math.sin(ang) * nd * (R - 6));

        int rgb = color & 0x00FFFFFF;
        // bearing ray
        c.blendLine(cx, cy, px, py, (0x55 << 24) | rgb);
        // dashed outer ring tick at cue range
        c.circle(cx, cy, Math.max(2, (int) (nd * (R - 6))), (0x44 << 24) | rgb);

        // diamond OPT mark
        int d = 6;
        int col = 0xFF000000 | rgb;
        c.line(px, py - d, px + d, py, col);
        c.line(px + d, py, px, py + d, col);
        c.line(px, py + d, px - d, py, col);
        c.line(px - d, py, px, py - d, col);
        c.softDisk(px, py, 5, (0x55 << 24) | rgb);
        c.fill(px - 1, py - 1, px + 2, py + 2, col);
        PpiText.drawTiny(c, "OPT", px + 8, py - 4, col);
        PpiText.drawTiny(c, String.format("%.0fM", cue.dist), px + 8, py + 4, 0xFFB8F0D0);
    }
}
