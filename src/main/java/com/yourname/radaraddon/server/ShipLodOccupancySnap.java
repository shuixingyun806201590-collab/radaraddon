package com.yourname.radaraddon.server;

import com.yourname.radaraddon.network.ShipLodOccupancyPacket;

/**
 * 船 LOD 占用缓存条目。必须是独立顶层类：挂在 {@code @EventBusSubscriber} 上的
 * 内部 record 会在 Forge {@code ModuleClassLoader} 下变成 {@code ClassNotFoundException}
 *（{@code ShipLodOccupancyServer$CachedSnap}），直接打崩服务端 tick。
 */
final class ShipLodOccupancySnap {
    final long yardSig;
    final int solidCount;
    final ShipLodOccupancyPacket packet;
    final long builtAtMs;

    ShipLodOccupancySnap(long yardSig, int solidCount, ShipLodOccupancyPacket packet, long builtAtMs) {
        this.yardSig = yardSig;
        this.solidCount = solidCount;
        this.packet = packet;
        this.builtAtMs = builtAtMs;
    }
}
