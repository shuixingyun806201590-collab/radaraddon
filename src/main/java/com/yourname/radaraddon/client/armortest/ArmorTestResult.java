package com.yourname.radaraddon.client.armortest;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 多层穿甲模拟结果（CBC 大口径公式）。
 */
public final class ArmorTestResult {

    public enum Outcome {
        PENETRATE,
        STOP,
        BOUNCE,
        SHATTER,
        MISS
    }

    public record Layer(
            int cellIndex,
            int x, int y, int z,
            BlockState state,
            String blockLabel,
            double hardness,
            double toughness,
            double incidenceDeg,
            double momentum,
            double hardnessPenalty,
            float massBefore,
            float massAfter,
            Outcome outcome,
            double bounceChance,
            boolean forcePen,
            float overPenPower,
            boolean shattered
    ) {}

    /** 被破坏/后效波及的格 */
    public record BrokenCell(int cellIndex, int x, int y, int z, boolean fromExplosion) {}

    public final ArmorShellSpec shell;
    public final float charge;
    public final float muzzleSpeed;
    public final Vec3 origin;
    public final Vec3 direction;
    public final List<Layer> layers;
    public final List<BrokenCell> broken;
    public final Outcome finalOutcome;
    public final float remainingMass;
    public final float behindArmorExplosive;
    public final int penetratedCount;
    public final String summary;
    /** 跳弹撞击点；非跳弹为 null */
    public final Vec3 bouncePoint;
    /** 跳弹后反射方向（单位向量）；非跳弹为 null */
    public final Vec3 bounceDirection;
    /** 跳弹后示意飞出距离（方块单位） */
    public final float bounceFlyDist;

    public ArmorTestResult(ArmorShellSpec shell, float charge, float muzzleSpeed,
                           Vec3 origin, Vec3 direction, List<Layer> layers,
                           List<BrokenCell> broken,
                           Outcome finalOutcome, float remainingMass,
                           float behindArmorExplosive, int penetratedCount, String summary) {
        this(shell, charge, muzzleSpeed, origin, direction, layers, broken,
                finalOutcome, remainingMass, behindArmorExplosive, penetratedCount, summary,
                null, null, 0f);
    }

    public ArmorTestResult(ArmorShellSpec shell, float charge, float muzzleSpeed,
                           Vec3 origin, Vec3 direction, List<Layer> layers,
                           List<BrokenCell> broken,
                           Outcome finalOutcome, float remainingMass,
                           float behindArmorExplosive, int penetratedCount, String summary,
                           Vec3 bouncePoint, Vec3 bounceDirection, float bounceFlyDist) {
        this.shell = shell;
        this.charge = charge;
        this.muzzleSpeed = muzzleSpeed;
        this.origin = origin;
        this.direction = direction;
        this.layers = layers == null ? List.of() : layers;
        this.broken = broken == null ? List.of() : broken;
        this.finalOutcome = finalOutcome;
        this.remainingMass = remainingMass;
        this.behindArmorExplosive = behindArmorExplosive;
        this.penetratedCount = penetratedCount;
        this.summary = summary;
        this.bouncePoint = bouncePoint;
        this.bounceDirection = bounceDirection;
        this.bounceFlyDist = bounceFlyDist;
    }

    public boolean hasBounceTrail() {
        return finalOutcome == Outcome.BOUNCE
                && bouncePoint != null
                && bounceDirection != null
                && bounceFlyDist > 0.1f;
    }

    public boolean hitSomething() {
        return layers != null && !layers.isEmpty();
    }

    public boolean isBrokenCell(int cellIndex) {
        if (broken == null) return false;
        for (BrokenCell b : broken) {
            if (b.cellIndex() == cellIndex) return true;
        }
        return false;
    }
}
