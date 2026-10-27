package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 搜索→火控交接回执。协议 356 起红外回执带挂架、请求序号和会话代次。 */
public class HandoffAckPacket {
    public final BlockPos searchPos;
    public final long shipId;
    public final boolean ok;
    public final String message;
    public final int irCode;
    public final BlockPos rack;
    public final int requestSeq;
    public final int sessionEpoch;

    public HandoffAckPacket(BlockPos searchPos, long shipId, boolean ok, String message) {
        this(searchPos, shipId, ok, message, -1, BlockPos.ZERO, 0, 0);
    }

    public HandoffAckPacket(BlockPos searchPos, long shipId, boolean ok, String message, int irCode, BlockPos rack) {
        this(searchPos, shipId, ok, message, irCode, rack, 0, 0);
    }

    public HandoffAckPacket(BlockPos searchPos, long shipId, boolean ok, String message, int irCode, BlockPos rack, int requestSeq) {
        this(searchPos, shipId, ok, message, irCode, rack, requestSeq, 0);
    }

    public HandoffAckPacket(BlockPos searchPos, long shipId, boolean ok, String message, int irCode, BlockPos rack,
                            int requestSeq, int sessionEpoch) {
        this.searchPos = searchPos == null ? BlockPos.ZERO : searchPos;
        this.shipId = shipId;
        this.ok = ok;
        this.message = message != null ? message : "";
        this.irCode = irCode;
        this.rack = rack == null ? BlockPos.ZERO : rack;
        this.requestSeq = requestSeq;
        this.sessionEpoch = sessionEpoch;
    }

    public static void encode(HandoffAckPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.searchPos);
        buf.writeLong(pkt.shipId);
        buf.writeBoolean(pkt.ok);
        buf.writeUtf(pkt.message, 64);
        buf.writeVarInt(pkt.irCode);
        buf.writeBlockPos(pkt.rack);
        buf.writeVarInt(pkt.requestSeq);
        buf.writeVarInt(pkt.sessionEpoch);
    }

    public static HandoffAckPacket decode(FriendlyByteBuf buf) {
        return new HandoffAckPacket(buf.readBlockPos(), buf.readLong(), buf.readBoolean(), buf.readUtf(64),
                buf.readVarInt(), buf.readBlockPos(), buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(HandoffAckPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("handoffAck", HandoffAckPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
