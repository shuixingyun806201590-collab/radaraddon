package com.yourname.radaraddon;

/**
 * 弹种飞行包线（块/tick）。必须顶层类，禁止做成 {@code MissileGuidanceSystem} 内部 record。
 */
public record MissileFlightProfile(
        double maxTurnDegPerTick,
        double thrustPerTick,
        double maxSpeed,
        double minSpeed,
        double maxDiveAngleDeg,
        boolean useGravity,
        boolean topAttack,
        int boostTicks,
        int burnTicks,
        double boostThrustMultiplier,
        double poweredDrag,
        double coastDrag,
        double turnEnergyLoss,
        double structGMid,
        double structGTerminal,
        double minControlSpeed,
        double dragCoeff,
        double inducedCoeff
) {
    public double thrustAt(int engineTicks) {
        if (burnTicks <= 0 || engineTicks >= burnTicks) return 0.0;
        double mul = engineTicks < Math.max(0, boostTicks) ? Math.max(1.0, boostThrustMultiplier) : 1.0;
        return Math.max(0.0, thrustPerTick) * mul;
    }

    public double structG(boolean terminal) {
        return terminal ? structGTerminal : structGMid;
    }
}
