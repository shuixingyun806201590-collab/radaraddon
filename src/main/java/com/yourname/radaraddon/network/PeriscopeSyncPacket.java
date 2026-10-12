package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 潜望镜视角同步（服务端 → 客户端）
 *
 * 每 5 tick 发送一次，更新 ship 移动/旋转后的视角位置与方向。
 */
public class PeriscopeSyncPacket {

    public final BlockPos periscopePos;
    public final double viewX, viewY, viewZ;
    public final float viewDirX, viewDirY, viewDirZ;
    public final float zoom;

    public PeriscopeSyncPacket(BlockPos periscopePos, double viewX, double viewY, double viewZ,
                                float viewDirX, float viewDirY, float viewDirZ, float zoom) {
        this.periscopePos = periscopePos;
        this.viewX = viewX;
        this.viewY = viewY;
        this.viewZ = viewZ;
        this.viewDirX = viewDirX;
        this.viewDirY = viewDirY;
        this.viewDirZ = viewDirZ;
        this.zoom = zoom;
    }

    public static void encode(PeriscopeSyncPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.periscopePos);
        buf.writeDouble(pkt.viewX);
        buf.writeDouble(pkt.viewY);
        buf.writeDouble(pkt.viewZ);
        buf.writeFloat(pkt.viewDirX);
        buf.writeFloat(pkt.viewDirY);
        buf.writeFloat(pkt.viewDirZ);
        buf.writeFloat(pkt.zoom);
    }

    public static PeriscopeSyncPacket decode(FriendlyByteBuf buf) {
        return new PeriscopeSyncPacket(
                buf.readBlockPos(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat()
        );
    }

    public static void handle(PeriscopeSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("periscopeSync", PeriscopeSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
