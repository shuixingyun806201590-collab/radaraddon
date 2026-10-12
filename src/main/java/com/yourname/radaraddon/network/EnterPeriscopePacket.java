package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 进入潜望镜模式（服务端 → 客户端）
 */
public class EnterPeriscopePacket {

    public final BlockPos periscopePos;
    public final double viewX, viewY, viewZ;
    public final float viewDirX, viewDirY, viewDirZ;
    public final float zoom;

    public EnterPeriscopePacket(BlockPos periscopePos, double viewX, double viewY, double viewZ,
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

    public static void encode(EnterPeriscopePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.periscopePos);
        buf.writeDouble(pkt.viewX);
        buf.writeDouble(pkt.viewY);
        buf.writeDouble(pkt.viewZ);
        buf.writeFloat(pkt.viewDirX);
        buf.writeFloat(pkt.viewDirY);
        buf.writeFloat(pkt.viewDirZ);
        buf.writeFloat(pkt.zoom);
    }

    public static EnterPeriscopePacket decode(FriendlyByteBuf buf) {
        return new EnterPeriscopePacket(
                buf.readBlockPos(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat()
        );
    }

    public static void handle(EnterPeriscopePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("enterPeriscope", EnterPeriscopePacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
