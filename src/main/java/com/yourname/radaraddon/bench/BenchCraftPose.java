package com.yourname.radaraddon.bench;

/**
 * 一轮里一架/一艘的位置与航向。headingDeg 0 = 朝 +Z。
 * ship=true 时 unit 是 TAOV 原理图键（BenchShipSpec.key），否则是 EW-11 的飞机单位名。
 */
public record BenchCraftPose(String team, String unit, double x, double y, double z, double headingDeg, boolean ship) {
    public BenchCraftPose(String team, String unit, double x, double y, double z, double headingDeg) {
        this(team, unit, x, y, z, headingDeg, false);
    }
}
