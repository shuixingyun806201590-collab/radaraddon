package com.yourname.radaraddon.firecontrol;

/** 弹道模拟最近点。必须独立顶层类，禁止 {@code FireControlSolver$SimHit}。 */
public record FireControlSimHit(double miss, int ticks, double yawUsed) {
}
