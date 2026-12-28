package com.yourname.radaraddon.ew;

import com.yourname.radaraddon.radar.SearchEchoQuality;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 烧穿：近距 + 高接近速度且没做 39，EP/GST 变差；EA 也会衰减，但不一刀切 100m。
 */
public final class EwBurnThrough {
    public static final double CLOSE_M = 280.0;
    public static final double FAST_CLOSING = 8.0;

    private EwBurnThrough() {}

    public static boolean man39(@Nullable Vec3 ownVel) {
        return SearchEchoQuality.maneuverMul(ownVel) < 0.55f;
    }

    public static double closing(@Nullable Vec3 from, @Nullable Vec3 to,
                                 @Nullable Vec3 fromVel, @Nullable Vec3 toVel) {
        if (from == null || to == null) return 0;
        Vec3 los = to.subtract(from);
        double len = los.length();
        if (len < 1e-4) return 0;
        Vec3 n = los.scale(1.0 / len);
        Vec3 rel = (toVel != null ? toVel : Vec3.ZERO).subtract(fromVel != null ? fromVel : Vec3.ZERO);
        return -n.dot(rel);
    }

    public static float epGst(double range, double closing, boolean man39) {
        float e = 1f;
        if (range < 80.0) {
            e *= 0.55f + 0.45f * (float) Mth.clamp(range / 80.0, 0, 1);
        }
        boolean close = range < CLOSE_M;
        boolean fast = closing > FAST_CLOSING;
        if (close && fast && !man39) {
            e *= 0.12f + 0.18f * (float) Mth.clamp(range / CLOSE_M, 0, 1);
        }
        return Mth.clamp(e, 0.08f, 1f);
    }

    public static float ea(double range, double closing, boolean man39) {
        float e = 1f;
        if (range < 120.0) {
            e *= 0.40f + 0.60f * (float) Mth.clamp(range / 120.0, 0, 1);
        }
        boolean close = range < CLOSE_M;
        boolean fast = closing > FAST_CLOSING;
        if (close && fast && !man39) {
            e *= 0.35f + 0.30f * (float) Mth.clamp(range / CLOSE_M, 0, 1);
        }
        return Mth.clamp(e, 0.12f, 1f);
    }

    /** Fraction of jammer noise at this receiver. The receiver-specific burn radius only
     * changes the close-in transition. Existing fast closure and manoeuvre rules still apply. */
    public static double radarNoise(Vec3 origin, Vec3 point, @Nullable Vec3 velocity, double radius) {
        double range = origin.distanceTo(point);
        if (range <= radius || lockBurn(origin,point,velocity)) return 0;
        double transition = Mth.clamp((range-radius)/Math.max(1,radius),0,1);
        return transition * ea(range,closing(origin,point,Vec3.ZERO,velocity),man39(velocity));
    }

    public static double decoyOffsetM(float effect) {
        return 40.0 + 120.0 * Mth.clamp(effect, 0f, 1f);
    }

    /** Lock-path burn-through. Display lamps that pass closing 0 never reach this threshold. */
    public static boolean lockBurn(Vec3 radarPos, Vec3 targetPos, Vec3 targetVel) {
        if (radarPos == null || targetPos == null) return false;
        double distance = radarPos.distanceTo(targetPos);
        return epGst(distance, closing(radarPos, targetPos, Vec3.ZERO, targetVel), man39(targetVel)) < 0.28f;
    }
}
