package com.yourname.radaraddon;

import com.yourname.radaraddon.munition.MissileBurnout;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 可重复的简化空气动力学。让高度降低阻力，同时让低速/稀薄空气降低舵效。
 */
public final class MissileDynamics {

    private MissileDynamics() {}

    /** Minecraft 可用高度较短，密度变化故意温和，避免旧弹道突然失效。 */
    public static double density(Entity missile) {
        if (missile == null) return 1.0;
        double aboveSea = Math.max(0.0, missile.getY() - 63.0);
        return Mth.clamp(1.0 - aboveSea / 2300.0, 0.58, 1.0);
    }

    public static double effectiveDrag(Entity missile, double seaLevelDrag) {
        double base = Mth.clamp(seaLevelDrag, 0.75, 1.0);
        return 1.0 - (1.0 - base) * density(missile);
    }

    /**
     * 动压舵效：结构 G 只是硬上限，低速或高空时达不到该上限。
     */
    public static double controlAuthority(Entity missile, MissileFlightProfile profile, double speedBpt) {
        if (profile == null) return 0.0;
        double ref = Math.max(1.0e-3, profile.minControlSpeed());
        double speedRatio = Math.max(0.0, speedBpt) / ref;
        double dynamic = density(missile) * speedRatio * speedRatio;
        return Mth.clamp(dynamic, 0.0, 1.0);
    }

    public static double availableG(Entity missile, MissileFlightProfile profile, double speedBpt,
                                    boolean terminal, boolean ai) {
        if (profile == null) return 0.0;
        double g = profile.structG(terminal) * controlAuthority(missile, profile, speedBpt)
                * com.yourname.radaraddon.flight.MissileTuning.irGScale(missile);
        boolean aam = com.yourname.radaraddon.guidance.aam.AamKind.fromEntity(missile).isAam();
        if (ai && aam) {
            g *= com.yourname.radaraddon.guidance.SeekerGLimit.AI_G_MUL;
        }
        g = Math.max(0.0, g);
        // #region agent log
        if (ai && aam && missile != null && (missile.tickCount % 20) == 0) {
            double turn = 0.0;
            double vBps = Math.max(0.0, speedBpt) * 20.0;
            if (vBps > 1.0e-3 && g > 0.0) {
                turn = Math.min(profile.maxTurnDegPerTick(), Math.toDegrees(g / vBps) / 20.0);
            }
            com.yourname.radaraddon.deadlystrike.FoxGuideLog.emit("H1", "MissileDynamics.availableG", "g",
                    "{\"id\":\"" + missile.getUUID() + "\",\"g\":" + (int) g
                            + ",\"turn\":" + String.format(java.util.Locale.ROOT, "%.2f", turn)
                            + ",\"spd\":" + String.format(java.util.Locale.ROOT, "%.2f", speedBpt)
                            + ",\"term\":" + terminal + "}");
        }
        // #endregion
        return g;
    }

    public static double turnDegCap(Entity missile, MissileFlightProfile profile, double speedBpt,
                                    boolean terminal, boolean ai) {
        if (profile == null) return 0.0;
        double g = availableG(missile, profile, speedBpt, terminal, ai);
        double vBps = Math.max(0.0, speedBpt) * 20.0;
        if (vBps < 1.0e-3 || g <= 0.0) return 0.0;
        double fromG = Math.toDegrees(g / vBps) / 20.0;
        return Math.min(Math.max(0.0, profile.maxTurnDegPerTick()), Math.max(0.0, fromG));
    }

    /** 每实体 tick 只调用一次；动力不再依赖中制导分频。 */
    public static void applyPoweredFlight(Entity missile, MissileFlightProfile profile) {
        if (missile == null || profile == null || !MissileBurnout.engineOn(missile)) return;
        Vec3 velocity = missile.getDeltaMovement();
        if (velocity == null || velocity.lengthSqr() < 1.0e-8) return;
        double speed = velocity.length();
        var tuning = com.yourname.radaraddon.flight.MissileTuning.get(missile);
        double next = speed * effectiveDrag(missile, tuning.linearDrag(profile.poweredDrag()))
                + tuning.acceleration() * profile.thrustAt(MissileBurnout.engineTicks(missile));
        double cap = profile.maxSpeed() * tuning.speed();
        com.yourname.radaraddon.guidance.aam.AamKind kind =
                com.yourname.radaraddon.guidance.aam.AamKind.fromEntity(missile);
        if (kind.isAam() && kind != com.yourname.radaraddon.guidance.aam.AamKind.VLS_SAM) {
            cap += BreadMissileVsSafety.launchSpeedStackBpt(missile);
        }
        if (cap > 0.0) next = Math.min(next, cap);
        if (!Double.isFinite(next)) return;
        missile.setDeltaMovement(velocity.scale(next / speed));
    }

    /**
     * 推力、空气阻力及转弯能量损失合并在一个位置，避免 trail 与 MGS 各自灌速。
     */
    public static double nextSpeed(Entity missile, MissileFlightProfile profile, double speedBpt,
                                   double usedTurnFraction, double poweredSpeedCap) {
        if (profile == null) return Math.max(0.05, speedBpt);
        double speed = Math.max(0.0, speedBpt);
        boolean powered = MissileBurnout.engineOn(missile);
        if (powered) {
            if (poweredSpeedCap > 0.0) speed = Math.min(speed, poweredSpeedCap);
        } else speed = Math.min(speed, MissileBurnout.coastSpeedCap(missile));
        double u = Mth.clamp(usedTurnFraction, 0.0, 1.0);
        if (u > 0.02) {
            double loss = profile.turnEnergyLoss() * u * u;
            if (com.yourname.radaraddon.guidance.aam.AamKind.fromEntity(missile).isAam()) {
                loss *= 1.35;
            }
            speed *= 1.0 - Math.min(0.22, loss);
        }
        return Double.isFinite(speed) ? Math.max(0.0, speed) : 0.0;
    }
}
