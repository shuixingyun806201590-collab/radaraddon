package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 旧进炮包。武器站不再从机载雷达或火控进入，包仍然收掉，避免把通道读乱。 */
public class RequestEnterCannonTurretPacket {

    public final BlockPos seat;

    public RequestEnterCannonTurretPacket(BlockPos seat) {
        this.seat = seat == null ? BlockPos.ZERO : seat;
    }

    public static void encode(RequestEnterCannonTurretPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.seat);
    }

    public static RequestEnterCannonTurretPacket decode(FriendlyByteBuf buf) {
        return new RequestEnterCannonTurretPacket(buf.readBlockPos());
    }

    public static void handle(RequestEnterCannonTurretPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().setPacketHandled(true);
    }
}
