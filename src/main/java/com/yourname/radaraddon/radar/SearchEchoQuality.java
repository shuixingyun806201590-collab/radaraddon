package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.vs2.ShipScanResult;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 搜索/机载回波质量：切向凹口 / 贴海杂波 / 距离 RCS / 地物掩体 / 高机动（39·下高）只压亮度，不删航迹。
 * 低于 {@link #GUIDE_MIN} 时雷达弹中制导不稳；FOX-3 改走惯导膨胀而不是立刻 LOST。
 */
public final class SearchEchoQuality {

    public static final String TAG_BEAM = "BEAM";
    public static final String TAG_SEA = "SEA";
    public static final String TAG_FADE = "FADE";
    public static final String TAG_MASK = RadarTerrainLos.TAG_MASK;
    public static final String TAG_MANEUVER = "MAN";

    /** |Vr|/Vh 低于此视为波束切向。 */
    public static final double NOTCH_MIN_SPEED = 4.0;
    public static final double NOTCH_RADIAL_RATIO = 0.28;

    /** 低于此：导弹精度开始掉（易脱锁 / FOX-3 改惯导）。 */
    public static final float GUIDE_MIN = 0.48f;

    public record Echo(float snr, String tag, boolean beam, boolean seaClutter, boolean mask, boolean maneuver) {
        public int alpha(int minA, int maxA) {
            float s = Mth.clamp(snr, 0f, 1f);
            return minA + Math.round((maxA - minA) * s);
        }

        /** 发波质量已经折成乘数。友军回波不要走这里。 */
        public Echo scaled(float mul) {
            float m = Mth.clamp(mul, 0.12f, 1f);
            return new Echo(Mth.clamp(snr * m, 0.08f, 1f), tag, beam, seaClutter, mask, maneuver);
        }
    }

    private SearchEchoQuality() {}

    public static Echo of(Vec3 radarPos, ShipScanResult ship, @Nullable Level level,
                          @Nullable RadarBand band, double rangeMeters,
                          boolean jammed, boolean nearChaff) {
        if (ship == null || radarPos == null) {
            return new Echo(0.2f, TAG_FADE, false, false, false, false);
        }
        if (ship.iffFriend) {
            return new Echo(1f, "", false, false, false, false);
        }

        Vec3 toShip = ship.center.subtract(radarPos);
        double horiz = Math.hypot(toShip.x, toShip.z);
        double speed = Math.hypot(ship.velocity.x, ship.velocity.z);
        double radial = 0.0;
        if (toShip.lengthSqr() > 1e-6) {
            Vec3 n = toShip.normalize();
            radial = Math.abs(n.dot(ship.velocity));
        }

        boolean beam = speed >= NOTCH_MIN_SPEED && (speed < 1e-4 || radial / speed < NOTCH_RADIAL_RATIO);

        int sea = level != null ? RadarSeaMask.seaLevel(level, ship.center) : RadarSeaMask.FALLBACK_SEA_LEVEL;
        boolean seaClutter = ship.center.y < sea + 8 && radial < 2.2;

        boolean fadeRcs = false;
        float snr = 0.82f;
        if (band != null) {
            boolean large = ship.volume > 5000.0;
            boolean medium = ship.volume > 500.0 && !large;
            snr = band.getRcsChance(large, medium) / 100f;
            fadeRcs = !large && ship.distance > Math.max(400.0, rangeMeters * 0.55);
        }
        double cap = Math.max(1.0, rangeMeters);
        snr *= (float) Mth.clamp(1.0 - 0.38 * (ship.distance / cap), 0.35, 1.0);

        if (horiz > 1.0 && Math.abs(toShip.y) / horiz > 2.4 && ship.distance < 80.0) {
            snr *= 0.45f;
            fadeRcs = true;
        }
        if (beam) snr *= 0.32f;
        if (seaClutter) snr *= 0.42f;
        if (nearChaff) snr *= 0.35f;
        if (jammed) snr *= 0.08f;

        float man = maneuverMul(ship.velocity);
        boolean maneuver = man < 0.92f;
        snr *= man;

        float losQ;
        if (level instanceof net.minecraft.server.level.ServerLevel sl) {
            losQ = SensorRf.clarity(sl, radarPos, ship.center, SensorRf.lambdaOf(band));
        } else {
            losQ = RadarTerrainLos.clarity(level, radarPos, ship.center);
        }
        boolean mask = losQ < 0.72f;
        if (mask) snr *= Math.max(0.18f, losQ);
        snr = Mth.clamp(snr, 0.14f, 1f);

        String tag = "";
        if (mask) tag = TAG_MASK;
        else if (maneuver && man < 0.55f) tag = TAG_MANEUVER;
        else if (beam) tag = TAG_BEAM;
        else if (seaClutter) tag = TAG_SEA;
        else if (fadeRcs || snr < 0.46f) tag = TAG_FADE;
        return new Echo(snr, tag, beam, seaClutter, mask, maneuver);
    }

    public static Echo of(Vec3 radarPos, ShipScanResult ship, @Nullable Level level,
                          @Nullable RadarBand band, double rangeMeters) {
        return of(radarPos, ship, level, band, rangeMeters, false, false);
    }

    /**
     * 机载接触 / 导弹导引头：按小型空中目标估 SNR（X 波段）。
     */
    public static Echo ofAir(@Nullable Vec3 radarPos, @Nullable Vec3 tgtPos, @Nullable Vec3 tgtVel,
                             double dist, boolean jammed, @Nullable Level level) {
        if (radarPos == null || tgtPos == null) {
            return new Echo(0.2f, TAG_FADE, false, false, false, false);
        }
        Vec3 vel = tgtVel != null ? tgtVel : Vec3.ZERO;
        ShipScanResult fake = new ShipScanResult(0L, tgtPos, vel, 10, 4, 10, 480, 12, dist, "小型目标", false);
        return of(radarPos, fake, level, RadarBand.X, Math.max(dist, 800.0), jammed, false);
    }

    /** Kernel span SNR (0–1) for PPI brightness. Does not add nested types. */
    public static Echo ofSpan(@Nullable com.yourname.radaraddon.sensor.RadarSpan s) {
        if (s == null) {
            return new Echo(0.2f, TAG_FADE, false, false, false, false);
        }
        if (s.friend) {
            return new Echo(1f, "", false, false, false, false);
        }
        float snr = Mth.clamp(s.snr, 0.08f, 1f);
        boolean sea = s.clutterMasked;
        boolean fade = !s.pdPass && s.pd < 0.46f;
        String tag = "";
        if (sea) tag = TAG_SEA;
        else if (fade || snr < 0.46f) tag = TAG_FADE;
        return new Echo(snr, tag, false, sea, s.clutterMasked, false);
    }

    /**
     * 39 机动 / 急剧下高：前向速度塌掉、垂直分量很大，或大俯冲。比值判定，不绑速度单位。
     */
    public static float maneuverMul(@Nullable Vec3 vel) {
        if (vel == null) return 1f;
        double sp = vel.length();
        if (sp < 0.25) return 1f;
        double h = Math.hypot(vel.x, vel.z);
        double vy = vel.y;
        double pitch = Math.abs(vy) / sp;
        float mul = 1f;
        if (vy < 0 && pitch > 0.40) {
            mul = Math.min(mul, 0.50f);
        }
        if (pitch > 0.58) {
            mul = Math.min(mul, 0.40f);
        }
        if (h < sp * 0.38 && Math.abs(vy) > sp * 0.32) {
            mul = Math.min(mul, 0.34f);
        }
        return mul;
    }

    /** 低 SNR 时呼吸更深；BEAM/SEA/MASK/机动再加一档。 */
    public static float flicker(Echo q, long nowMs, long shipId) {
        float s = q == null ? 0.4f : q.snr;
        double depth = 0.14 + 0.52 * (1.0 - Mth.clamp(s, 0f, 1f));
        if (q != null && (q.beam || q.seaClutter || q.mask || q.maneuver)) {
            depth = Math.max(depth, 0.44);
        }
        double w = Math.sin(nowMs / (72.0 + (1.0 - s) * 48.0) + (shipId & 1023) * 0.017);
        float lo = s * (1f - (float) depth);
        float hi = Math.max(s, lo + 0.04f);
        s = (float) (lo + (hi - lo) * (0.5 + 0.5 * w));
        return Mth.clamp(s, 0.08f, 1f);
    }

    public static float visorPulse(@Nullable Vec3 radarPos, @Nullable Vec3 tgtPos, @Nullable Vec3 tgtVel,
                                   double dist, boolean jammed, boolean iffFriend,
                                   @Nullable Level level, long nowMs, long shipId) {
        if (iffFriend) return 1f;
        Echo q = ofAir(radarPos, tgtPos, tgtVel, dist, jammed, level);
        return flicker(q, nowMs, shipId);
    }

    /**
     * 每 tick 脱锁概率。FOX-3 主动段用更低系数（惯导/弹载雷达）；半主动/红外用满系数。
     */
    public static double breakChance(float snr, boolean arhOnboard) {
        if (snr >= GUIDE_MIN) return 0;
        double t = (GUIDE_MIN - Mth.clamp(snr, 0f, GUIDE_MIN)) / GUIDE_MIN;
        return t * t * (arhOnboard ? 0.012 : 0.026);
    }

    public static String listType(ShipScanResult ship, Echo q) {
        if (ship == null) return "UNK";
        if (ship.iffFriend) return ship.typeCode();
        if (q != null && q.tag != null && !q.tag.isEmpty()) return q.tag;
        return "MED";
    }
}
