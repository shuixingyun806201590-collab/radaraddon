package com.yourname.radaraddon.company.strike;

/** 一次计入轰炸合同的爆炸：世界水平坐标、威力（WarheadDestructionProfile.power，≤40）、游戏 tick。 */
public final class StrikeHit {

    public final double x, z;
    public final double power;
    public final long tick;

    public StrikeHit(double x, double z, double power, long tick) {
        this.x = x;
        this.z = z;
        this.power = power;
        this.tick = tick;
    }
}
