package com.yourname.radaraddon.vs2;

import net.minecraft.network.FriendlyByteBuf;

/**
 * {@link ShipAnchorPoint} 的通用包内编码，任何包可嵌入：shipId(varlong) 世界兜底 xyz(double)；shipId≠0 时再加船坞 xyz(double)。
 * 改这个格式 = 改所有嵌入它的通道协议，须一起升版本。
 */
public final class ShipAnchorCodec {
    private ShipAnchorCodec() {}

    public static void write(FriendlyByteBuf b, ShipAnchorPoint p) {
        b.writeVarLong(p.shipId);
        b.writeDouble(p.wx);
        b.writeDouble(p.wy);
        b.writeDouble(p.wz);
        if (p.onShip()) {
            b.writeDouble(p.lx);
            b.writeDouble(p.ly);
            b.writeDouble(p.lz);
        }
    }

    public static ShipAnchorPoint read(FriendlyByteBuf b) {
        long id = b.readVarLong();
        double wx = b.readDouble(), wy = b.readDouble(), wz = b.readDouble();
        if (id == 0L) return ShipAnchorPoint.world(wx, wy, wz);
        return new ShipAnchorPoint(id, b.readDouble(), b.readDouble(), b.readDouble(), wx, wy, wz);
    }
}
