package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.MissileDynamics;
import com.yourname.radaraddon.MissileFlightProfile;
import com.yourname.radaraddon.MissileFlightProfiles;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.flight.FlightAeroCoeff;
import com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * PN 过载钳：g ≈ v · ω。允许 g 跟 {@code maxTurnDegPerTick} 同一套数，饱和灯才跟得上转向。
 */
public final class SeekerGLimit {

    /** 模块弹 SAM 的 lerp 0.24–0.30 折合。 */
    public static final double SAM_TURN_DEG = 5.5;
    /** AI 弹过载相对玩家弹。躲开后不该再拧 180° 回来。 */
    public static final double AI_G_MUL = 0.92;
    public static final double AI_OVERSHOOT_DEG = 80.0;
    public static final double PLAYER_OVERSHOOT_DEG = 90.0;
    public static final String NBT_AI = "ai_controlled";
    public static final String NBT_OVERSHOOT = "radaraddon_overshoot";

    private SeekerGLimit() {}

    /** v[m/s]·ω[rad/s]，单位块/秒²。 */
    public static double fromTurn(double speedBpt, double maxTurnDegPerTick) {
        double v = Math.max(0.05, speedBpt) * 20.0;
        double omega = Math.toRadians(Math.max(0.05, maxTurnDegPerTick)) * 20.0;
        return v * omega;
    }

    /** 结构过载（块/秒²）。高速时 ω=g/v 变小，不能再按 7°/tick 拧头。 */
    public static double structG(@Nullable AamKind kind, boolean terminal) {
        return structG(kind, terminal, false);
    }

    public static double structG(@Nullable AamKind kind, boolean terminal, boolean ai) {
        double g;
        if (kind == null || kind == AamKind.NONE) {
            g = 180.0;
        } else {
            g = switch (kind) {
                case IR_FOX2, AA_IR_RADAR -> 380.0;
                case VLS_SAM -> 320.0;
                case SARH_FOX1 -> terminal ? FlightAeroCoeff.AAM_MED_G_TERM : FlightAeroCoeff.AAM_MED_G_MID;
                case ARH_FOX3_MED -> terminal ? FlightAeroCoeff.AAM_RADAR_A_G_TERM : FlightAeroCoeff.AAM_RADAR_A_G_MID;
                case ARH_FOX3_MED_2 -> terminal ? FlightAeroCoeff.AAM_RADAR_D_G_TERM : FlightAeroCoeff.AAM_RADAR_D_G_MID;
                case ARH_FOX3_FAR -> terminal ? FlightAeroCoeff.AAM_FAR_G_TERM : FlightAeroCoeff.AAM_FAR_G_MID;
                default -> 220.0;
            };
        }
        if (ai) g *= AI_G_MUL;
        return g;
    }

    public static double gMax(double speedBpt, double maxTurnDegPerTick, @Nullable AamKind kind, boolean terminal) {
        return gMax(speedBpt, maxTurnDegPerTick, kind, terminal, false);
    }

    public static double gMax(double speedBpt, double maxTurnDegPerTick, @Nullable AamKind kind, boolean terminal, boolean ai) {
        return structG(kind, terminal, ai);
    }

    public static double gMax(@Nullable Entity missile, double speedBpt, boolean terminal, boolean ai) {
        MissileFlightProfile profile = MissileFlightProfiles.forEntity(missile);
        return MissileDynamics.availableG(missile, profile, speedBpt, terminal, ai);
    }

    public static double turnDegCap(double speedBpt, double profileMaxDeg, @Nullable AamKind kind, boolean terminal) {
        return turnDegCap(speedBpt, profileMaxDeg, kind, terminal, false);
    }

    public static double turnDegCap(double speedBpt, double profileMaxDeg, @Nullable AamKind kind, boolean terminal, boolean ai) {
        double v = Math.max(8.0, speedBpt * 20.0);
        double degFromG = Math.toDegrees(structG(kind, terminal, ai) / v) / 20.0;
        return Math.min(Math.max(0.15, profileMaxDeg), degFromG);
    }

    public static boolean isAi(@Nullable Entity e) {
        return e != null && e.getPersistentData().getBoolean(NBT_AI);
    }

    public static boolean overshot(@Nullable Entity e) {
        return e != null && e.getPersistentData().getBoolean(NBT_OVERSHOOT);
    }

    public static void markOvershoot(@Nullable Entity e) {
        if (e == null) return;
        if (isAi(e) && AamKind.fromEntity(e) == AamKind.IR_FOX2) {
            return;
        }
        e.getPersistentData().putBoolean(NBT_OVERSHOOT, true);
        e.getPersistentData().remove("target_ship");
        e.getPersistentData().remove("ai_target_ship");
        e.getPersistentData().remove("target");
        e.getPersistentData().putBoolean("radaraddon_guided", false);
        e.getPersistentData().putBoolean(GuidanceContract.NBT_OWNS, false);
        e.getPersistentData().remove(GuidanceContract.NBT_CONTRACT);
    }

    public static double overshootRad(boolean ai) {
        return Math.toRadians(ai ? AI_OVERSHOOT_DEG : PLAYER_OVERSHOOT_DEG);
    }

    public static double kindMul(@Nullable AamKind kind, boolean terminal) {
        if (kind == null || kind == AamKind.NONE) {
            return 0.90;
        }
        return switch (kind) {
            case IR_FOX2, AA_IR_RADAR -> 1.00;
            case VLS_SAM -> 0.92;
            case SARH_FOX1 -> 0.85;
            case ARH_FOX3_MED, ARH_FOX3_MED_2 -> terminal ? 0.90 : 0.70;
            case ARH_FOX3_FAR -> terminal ? 0.85 : 0.55;
            default -> 0.90;
        };
    }

    /** 高空弹道：速度快则每 tick 能转的角度更小。 */
    public static double highTurnDegPerTick(double speedBpt) {
        double v = Math.max(1.0, speedBpt) * 20.0;
        double cap = OrdinanceBallisticFlight.HIGH_MAX * 20.0;
        double frac = Math.min(1.0, v / Math.max(8.0, cap));
        return 4.2 * (1.0 - frac) + 1.6 * frac;
    }

    /** lerp 系数对照 SAM 0.24 ≈ 5.5°。 */
    public static double lerpToTurnDeg(double lerp) {
        return Math.abs(lerp) * (SAM_TURN_DEG / 0.24);
    }

    public static double gMaxOrdinanceHigh(double speedBpt) {
        return fromTurn(speedBpt, highTurnDegPerTick(speedBpt));
    }

    public static double gMaxOrdinanceHigh(Entity missile, double speedBpt) {
        return MissileDynamics.availableG(missile, MissileFlightProfiles.ordinanceHigh(), speedBpt, false, false);
    }

    public static double gMaxOrdinanceSam(double speedBpt) {
        return fromTurn(speedBpt, SAM_TURN_DEG);
    }

    public static double gMaxOrdinanceSam(Entity missile, double speedBpt, boolean terminal) {
        return MissileDynamics.availableG(missile, MissileFlightProfiles.ordinanceSam(), speedBpt, terminal, false);
    }

    public static ProportionalNavCmd clamp(ProportionalNavCmd cmd, Vec3 velBpt, double gMax) {
        if (cmd == null || cmd.accelMps2() == null) {
            return cmd;
        }
        Vec3 a = cmd.accelMps2();
        double mag = a.length();
        if (mag < 1.0e-6 || mag <= gMax) {
            return cmd;
        }
        Vec3 scaled = a.scale(gMax / mag);
        Vec3 vm = (velBpt != null && velBpt.lengthSqr() > 1.0e-8)
                ? velBpt.scale(20.0)
                : (cmd.desiredDir() != null && cmd.desiredDir().lengthSqr() > 1.0e-8
                        ? cmd.desiredDir() : Vec3.ZERO);
        Vec3 vDesire = vm.add(scaled.scale(0.05 * ProportionalNav.CMD_GAIN));
        Vec3 dir = vDesire.lengthSqr() > 1.0e-8 ? vDesire.normalize() : cmd.desiredDir();
        return new ProportionalNavCmd(dir, scaled, cmd.closingMps(), cmd.omegaRadPerSec(), cmd.leadAhead());
    }

    public static ProportionalNavCmd clamp(ProportionalNavCmd cmd, double speedBpt, double gMax) {
        Vec3 fallback = (cmd != null && cmd.desiredDir() != null && cmd.desiredDir().lengthSqr() > 1.0e-8)
                ? cmd.desiredDir().scale(Math.max(speedBpt, 0.05)) : Vec3.ZERO;
        return clamp(cmd, fallback, gMax);
    }

    public static boolean saturated(ProportionalNavCmd raw, double gMax) {
        if (raw == null || raw.accelMps2() == null) {
            return false;
        }
        return raw.accelMps2().length() > gMax + 1.0e-3;
    }
}
