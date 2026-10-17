package com.yourname.radaraddon.bench;

/**
 * PL-008 A0：一枚空空弹进世界时的快照（发射钩子交给 {@link BenchAcmGate}，BenchRunner 在 FIGHT 拍里取走）。
 * launcherShip/targetShip 为 0 表示进世界那一刻 NBT 里还没有，取走时再读一次。
 */
public record BenchAcmLaunch(String missileId, long launcherShip, long targetShip, String entityType,
                             double x, double y, double z) {
}
