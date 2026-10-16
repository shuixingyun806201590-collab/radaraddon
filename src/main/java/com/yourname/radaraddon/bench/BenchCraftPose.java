package com.yourname.radaraddon.bench;

/** 一轮里一架的位置与航向。headingDeg 0 = 朝 +Z。 */
public record BenchCraftPose(String team, String unit, double x, double y, double z, double headingDeg) {}
