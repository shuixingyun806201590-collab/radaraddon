package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C：服务端采样的船体占用快照，供远距玩家（从未靠近过船坞）也能画真实 LOD。
 * 不直接引用 client 类，避免专用服加载时报错。
 */
public final class ShipLodOccupancyPacket {

    public final long shipId;
    public final int minX, minY, minZ;
    public final int step;
    public final int nx, ny, nz;
    public final long yardSig;
    public final byte[] solidBytes;
    /** 与 solid 同位；未占用格可为 0 */
    public final int[] rgb;
    public final int solidCount;
    public final int detailCount;
    public final byte[] detailBytes;

    public ShipLodOccupancyPacket(
            long shipId, int minX, int minY, int minZ, int step, int nx, int ny, int nz,
            long yardSig, byte[] solidBytes, byte[] detailBytes, int[] rgb,
            int solidCount, int detailCount) {
        this.shipId = shipId;
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.step = step;
        this.nx = nx;
        this.ny = ny;
        this.nz = nz;
        this.yardSig = yardSig;
        this.solidBytes = solidBytes != null ? solidBytes : new byte[0];
        this.detailBytes = detailBytes != null ? detailBytes : new byte[0];
        this.rgb = rgb != null ? rgb : new int[0];
        this.solidCount = solidCount;
        this.detailCount = detailCount;
    }

    public static void encode(ShipLodOccupancyPacket p, FriendlyByteBuf buf) {
        buf.writeLong(p.shipId);
        buf.writeVarInt(p.minX);
        buf.writeVarInt(p.minY);
        buf.writeVarInt(p.minZ);
        buf.writeVarInt(p.step);
        buf.writeVarInt(p.nx);
        buf.writeVarInt(p.ny);
        buf.writeVarInt(p.nz);
        buf.writeLong(p.yardSig);
        buf.writeVarInt(p.solidCount);
        buf.writeVarInt(p.detailCount);
        buf.writeByteArray(p.solidBytes);
        buf.writeByteArray(p.detailBytes);
        buf.writeVarInt(p.rgb.length);
        for (int c : p.rgb) {
            buf.writeMedium(c & 0xFFFFFF);
        }
    }

    public static ShipLodOccupancyPacket decode(FriendlyByteBuf buf) {
        long shipId = buf.readLong();
        int minX = buf.readVarInt();
        int minY = buf.readVarInt();
        int minZ = buf.readVarInt();
        int step = buf.readVarInt();
        int nx = buf.readVarInt();
        int ny = buf.readVarInt();
        int nz = buf.readVarInt();
        long yardSig = buf.readLong();
        int solidCount = buf.readVarInt();
        int detailCount = buf.readVarInt();
        byte[] solidBytes = buf.readByteArray();
        byte[] detailBytes = buf.readByteArray();
        int nRgb = buf.readVarInt();
        // 每个颜色 3 字节；长度不可超过剩余字节，防伪造长度分配大数组
        if (nRgb < 0 || nRgb > buf.readableBytes() / 3) {
            throw new io.netty.handler.codec.DecoderException("ShipLodOccupancyPacket rgb length " + nRgb
                    + " exceeds readable " + buf.readableBytes());
        }
        int[] rgb = new int[nRgb];
        for (int i = 0; i < nRgb; i++) {
            rgb[i] = buf.readMedium() & 0xFFFFFF;
        }
        return new ShipLodOccupancyPacket(
                shipId, minX, minY, minZ, step, nx, ny, nz, yardSig,
                solidBytes, detailBytes, rgb, solidCount, detailCount);
    }

    public static void handle(ShipLodOccupancyPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("shipLodOccupancy", ShipLodOccupancyPacket.class, p));
        ctx.get().setPacketHandled(true);
    }
}
