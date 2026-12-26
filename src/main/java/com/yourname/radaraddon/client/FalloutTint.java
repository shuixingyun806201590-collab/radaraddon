package com.yourname.radaraddon.client;

import com.yourname.radaraddon.campaign.FalloutZone;
import java.util.List;

/** Read-only immutable disc snapshots on terrain workers. Never query a level or mutate a biome cache. */
public final class FalloutTint {
    static final FalloutZone[] NONE = new FalloutZone[0];
    static volatile FalloutZone[] current = NONE;
    private FalloutTint() {}

    // The packet is applied on the client thread. A uniform upload on that
    // thread can read individual immutable discs without exposing the array.
    public static int zoneCount() { return current.length; }
    public static FalloutZone zone(int index) { return current[index]; }

    static FalloutZone[] publish(List<FalloutZone> zones) {
        FalloutZone[] old = current;
        current = zones.isEmpty() ? NONE : zones.toArray(FalloutZone[]::new);
        return old;
    }

    /** Match the exact public map disc, never a neighbouring overlapping strike.
     * Zero means no matching timer in this heartbeat. The campaign snapshot owns the phase. */
    public static int remaining(double x, double z, double radius) {
        for (FalloutZone zone : current) {
            if (zone.x() == x && zone.z() == z && zone.radius() == radius) return zone.left();
        }
        return 0;
    }

    static double strength(FalloutZone[] zones, double x, double z) {
        double max = 0;
        for (FalloutZone d : zones) {
            if (d.contains(x,z)) max = Math.max(max,d.strength(x,z));
        }
        return max;
    }

    /** 0 grass, 1 leaves, 2 water. Both paths operate on ARGB before any ABGR conversion. */
    public static int tint(int rgb, int kind, int x, int z) {
        FalloutZone[] zones = current;
        if (zones.length == 0) return rgb;
        double s = strength(zones,x+.5,z+.5);
        if (s <= 0) return rgb;
        int dest = kind == 2 ? 0x4c4926 : kind == 1 ? 0x48362c : 0x60452f;
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        double blend = s * .97;
        int red = (int)Math.round(r + ((dest >> 16) - r) * blend);
        int green = (int)Math.round(g + ((dest >> 8 & 255) - g) * blend);
        int blue = (int)Math.round(b + ((dest & 255) - b) * blend);
        return (rgb & 0xff000000) | red << 16 | green << 8 | blue;
    }

    // Quantise only expensive rebuilds. Freshly built meshes and the atmosphere use the exact strength.
    static boolean sameMesh(FalloutZone[] old, FalloutZone[] next) {
        if (old.length != next.length) return false;
        for (int i=0; i<old.length; i++) {
            FalloutZone a=old[i], b=next[i];
            if (a.x()!=b.x() || a.z()!=b.z() || a.radius()!=b.radius()
                    || Math.round(20*a.strength(a.x(),a.z()))!=Math.round(20*b.strength(b.x(),b.z()))) return false;
        }
        return true;
    }
}
