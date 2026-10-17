package com.yourname.radaraddon.bench;

/** {@code /radar_bench duel} 参数：每队 perSide 架（1v1 → 1，2v2 → 2）；rounds/seed 为 null 时照场景文件。 */
public record BenchDuelArgs(String blueUnit, String redUnit, int perSide, Integer rounds, Long seed) {}
