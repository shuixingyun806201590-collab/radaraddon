package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 搜索→火控交接回执，供 GUI 闪提示。 */
public class HandoffAckPacket {
    public final BlockPos searchPos;
    public final long shipId;
    public final boolean ok;
    public final String message;

    public HandoffAckPacket(BlockPos searchPos, long shipId, boolean ok, String message) {
        this.searchPos = searchPos;
        this.shipId = shipId;
        this.ok = ok;
        this.message = message != null ? message : "";
    }

    public static void encode(HandoffAckPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.searchPos);
        buf.writeLong(pkt.shipId);
        buf.writeBoolean(pkt.ok);
        buf.writeUtf(pkt.message, 64);
    }

    public static HandoffAckPacket decode(FriendlyByteBuf buf) {
        return new HandoffAckPacket(buf.readBlockPos(), buf.readLong(), buf.readBoolean(), buf.readUtf(64));
    }

    public static void handle(HandoffAckPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("handoffAck", HandoffAckPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
