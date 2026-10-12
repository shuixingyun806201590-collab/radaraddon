package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 天线与 PPI 共用的转盘运动：SCAN 匀速圆周，TWS/SCR 绕选定方位左右扇扫。
 */
public final class RadarAntennaMotion {

    /** 无 Create 轴时的搜索转速（度/tick），约 15s 一圈 */
    public static final float SPIN_DEG_PER_TICK = 1.2f;
    /** 扇扫单程 tick（去或回） */
    public static final int SECTOR_HALF_PERIOD_TICKS = 40;
    public static final float SERVO_MAX_DEG_PER_TICK = 6.0f;
    /** 火控接管：从搜索高转速刹停并盯上目标 */
    public static final float SERVO_STARE_DEG_PER_TICK = 36.0f;

    private RadarAntennaMotion() {}

    public static float wrap360(double deg) {
        double x = deg % 360.0;
        if (x < 0.0) x += 360.0;
        return (float) x;
    }

    /** 锁定目标的世界相对方位（PPI / AZ）；无相对坐标时回退扫角。 */
    public static float bearingOf(@Nullable Vec3 rel, float fallbackDeg) {
        if (rel != null && (rel.x * rel.x + rel.z * rel.z) > 0.25) {
            return (float) Math.toDegrees(Math.atan2(rel.z, rel.x));
        }
        return (float) ScanContext.normalizeAngle(fallbackDeg);
    }

    public static float spinHeading(long gameTime) {
        return wrap360(gameTime * SPIN_DEG_PER_TICK);
    }

    /** 三角波：center ± half，与天线伺服目标一致。 */
    public static float sectorHeading(float centerDeg, float halfDeg, long gameTime) {
        int period = SECTOR_HALF_PERIOD_TICKS * 2;
        long c = Math.floorMod(gameTime, (long) period);
        float t = c < SECTOR_HALF_PERIOD_TICKS
                ? c / (float) SECTOR_HALF_PERIOD_TICKS
                : (period - c) / (float) SECTOR_HALF_PERIOD_TICKS;
        float offset = (t * 2.0f - 1.0f) * halfDeg;
        return wrap360(centerDeg + offset);
    }

    /** 客户端优先读已加载的天线朝向，保证扫线与转盘同速同向。PPI 用世界方位。 */
    public static float liveOrPacket(@Nullable Level level, @Nullable BlockPos radarPos, float packetHeading) {
        return liveOrPacket(level, radarPos, packetHeading, 0f);
    }

    public static float liveOrPacket(@Nullable Level level, @Nullable BlockPos radarPos, float packetHeading, float partialTicks) {
        if (level != null && radarPos != null) {
            RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, radarPos);
            if (ant != null) {
                if (level.isClientSide && partialTicks > 0f) {
                    return wrap360(ant.headingDegWorld(ant.getInterpolatedAngle(partialTicks)));
                }
                return wrap360(ant.headingDegWorld());
            }
        }
        return wrap360(packetHeading);
    }

    /**
     * TWS/SCR 扫线：跟碟的世界方位，但不得画出扇区。碟还在转圈或盯视残留时改画三角波。
     */
    public static float liveInSector(@Nullable Level level, @Nullable BlockPos radarPos,
                                     float centerDeg, float halfDeg, float packetHeading, float partialTicks) {
        float center = wrap360(centerDeg);
        float half = Math.max(1.0f, halfDeg);
        float live = liveOrPacket(level, radarPos, Float.NaN, partialTicks);
        if (!Float.isNaN(live) && absDelta(live, center) <= half + 1.5f) {
            return live;
        }
        long t = 0L;
        if (level != null) t = level.getGameTime();
        float fallback = sectorHeading(center, half, t);
        if (!Float.isNaN(packetHeading)) {
            float pkt = wrap360(packetHeading);
            if (absDelta(pkt, center) <= half + 1.5f) return pkt;
        }
        return fallback;
    }

    public static float liveRateDegPerTick(@Nullable Level level, @Nullable BlockPos radarPos) {
        if (level != null && radarPos != null) {
            RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, radarPos);
            if (ant != null) return ant.headingRateDegPerTick();
        }
        return SPIN_DEG_PER_TICK;
    }

    public static boolean isStaring(@Nullable Level level, @Nullable BlockPos radarPos) {
        if (level == null || radarPos == null) return false;
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, radarPos);
        return ant != null && ant.driveMode() == RadarAntennaBlockEntity.Drive.STARE;
    }

    public static float absDelta(float from, float to) {
        return (float) Math.abs(ScanContext.normalizeAngle(to - from));
    }

    /**
     * 本帧扫过的弧（from→to，最短方向）是否盖住该方位。
     * 一帧转过近半圈时视为整圈都扫到，避免高转速漏点。
     */
    public static boolean onSweptArc(double bearing, float from, float to, float padDeg) {
        float span = (float) ScanContext.normalizeAngle(to - from);
        if (Math.abs(span) >= 170f) return true;
        if (Math.abs(span) < 0.35f) {
            return Math.abs(ScanContext.normalizeAngle(bearing - to)) <= padDeg;
        }
        float rel = (float) ScanContext.normalizeAngle(bearing - from);
        if (span > 0) return rel >= -padDeg && rel <= span + padDeg;
        return rel <= padDeg && rel >= span - padDeg;
    }

    /** 余晖宽度随转速变长：快转时 PPI 看起来是一片余辉而不是一根细线。 */
    public static float trailForRate(float baseTrail, float degPerTick) {
        float dps = Math.abs(degPerTick) * 20.0f;
        float extra = Math.max(0f, (dps - 24.0f) * 0.4f);
        return Math.min(170.0f, Math.max(baseTrail, baseTrail * 0.5f + extra));
    }

    public static long sweepPeriodMs(float degPerTick) {
        float dps = Math.max(8.0f, Math.abs(degPerTick) * 20.0f);
        long rev = (long) (360.0f / dps * 1000.0f);
        return Math.max(280L, Math.min(3000L, rev));
    }

    /** 余晖画在扫线后方；heading 递减时 trail 取负。 */
    public static float signedTrail(float headingNow, float headingPrev, float trailAbs) {
        double d = ScanContext.normalizeAngle(headingNow - headingPrev);
        return d >= 0 ? Math.abs(trailAbs) : -Math.abs(trailAbs);
    }
}
