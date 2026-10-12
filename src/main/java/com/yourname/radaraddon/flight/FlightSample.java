package com.yourname.radaraddon.flight;

/**
 * 一枚弹在某一 tick 的纯数字样本。积分器只读它，不碰世界。
 */
public final class FlightSample {

    public int entityId;
    public long uuidMost;
    public long uuidLeast;
    public long gameTime;
    public double px;
    public double py;
    public double pz;
    public double vx;
    public double vy;
    public double vz;
    /** 弹轴，第一版与速度同向，留给下一步三力模型。 */
    public double bodyX;
    public double bodyY;
    public double bodyZ;
    public double desiredX;
    public double desiredY;
    public double desiredZ;
    public int engineTicks;
    public boolean powered;
    public double thrustPerTick;
    public int boostTicks;
    public int burnTicks;
    public double boostThrustMultiplier;
    public double maxSpeed;
    public double minSpeed;
    public double speedStack;
    public double poweredDrag;
    public double coastDrag;
    public double coastCap;
    public double turnEnergyLoss;
    public double structG;
    public double minControlSpeed;
    public double maxTurnDegPerTick;
    public double turnScale;
    public double maxDiveAngleDeg;
    public double overshootRad;
    public boolean terminal;
    public boolean ai;
    public boolean aam;
    public boolean gravity;
    public double distAim;
    /** 三力积分。点质量弹保持 false。 */
    public boolean aero;
    public double maxAoADeg;
    /** 满迎角时一 tick 的速度保留损失，对齐 turnEnergyLoss。 */
    public double inducedK;

    public double thrustAt() {
        if (burnTicks <= 0 || engineTicks >= burnTicks) return 0.0;
        double mul = engineTicks < Math.max(0, boostTicks) ? Math.max(1.0, boostThrustMultiplier) : 1.0;
        return Math.max(0.0, thrustPerTick) * mul;
    }
}
