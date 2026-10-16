package com.yourname.radaraddon.bench;

/** 场景一侧的一种舰船目标：TAOV 原理图键（ns-name，见 /radar_bench ships）与数量。 */
public record BenchShipSpec(String key, int count) {}
