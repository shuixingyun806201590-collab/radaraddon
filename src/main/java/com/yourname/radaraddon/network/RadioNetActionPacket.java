package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radionet.RadioNetOps;
import com.yourname.radaraddon.radionet.RadioStationSnap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class RadioNetActionPacket {

    public final byte op;
    public final BlockPos radio;
    public final BlockPos target;
    public final int intArg;
    public final String strArg;
    public final double x;
    public final double y;
    public final double z;

    public RadioNetActionPacket(byte op, BlockPos radio, BlockPos target, int intArg, String strArg,
                                 double x, double y, double z) {
        this.op = op;
        this.radio = radio == null ? BlockPos.ZERO : radio.immutable();
        this.target = target == null ? BlockPos.ZERO : target.immutable();
        this.intArg = intArg;
        this.strArg = strArg == null ? "" : strArg;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static RadioNetActionPacket open(BlockPos radio) {
        return new RadioNetActionPacket(RadioNetOps.OP_OPEN, radio, BlockPos.ZERO, 0, "", 0, 0, 0);
    }

    public static RadioNetActionPacket setIff(BlockPos radio, int code) {
        return new RadioNetActionPacket(RadioNetOps.OP_SET_IFF, radio, BlockPos.ZERO, code, "", 0, 0, 0);
    }

    public static RadioNetActionPacket setCallsign(BlockPos radio, String name) {
        return new RadioNetActionPacket(RadioNetOps.OP_SET_CALLSIGN, radio, BlockPos.ZERO, 0, name, 0, 0, 0);
    }

    public static RadioNetActionPacket mark(BlockPos radio, double x, double y, double z) {
        return mark(radio, x, y, z, 0);
    }

    public static RadioNetActionPacket mark(BlockPos radio, double x, double y, double z, int meta) {
        return new RadioNetActionPacket(RadioNetOps.OP_MARK, radio, BlockPos.ZERO, meta, "", x, y, z);
    }

    public static RadioNetActionPacket markAt(BlockPos radio, double x, double y, double z, int meta) {
        return new RadioNetActionPacket(RadioNetOps.OP_MARK_AT, radio, BlockPos.ZERO, meta, "", x, y, z);
    }

    public static RadioNetActionPacket clear(BlockPos radio) {
        return new RadioNetActionPacket(RadioNetOps.OP_CLEAR, radio, BlockPos.ZERO, 0, "", 0, 0, 0);
    }

    public static RadioNetActionPacket call(BlockPos from, BlockPos to, int mission, String phrases, String remark) {
        String s = (phrases == null ? "" : phrases) + "\n" + (remark == null ? "" : remark);
        return new RadioNetActionPacket(RadioNetOps.OP_CALL, from, to, mission, s, 0, 0, 0);
    }

    public static RadioNetActionPacket ack(BlockPos radio) {
        return ack(radio, 0, "");
    }

    public static RadioNetActionPacket ack(BlockPos radio, int callId, String phrase) {
        return new RadioNetActionPacket(RadioNetOps.OP_ACK, radio, BlockPos.ZERO, callId, phrase, 0, 0, 0);
    }

    public static RadioNetActionPacket readback(BlockPos radio, int callId) {
        return new RadioNetActionPacket(RadioNetOps.OP_READBACK, radio, BlockPos.ZERO, callId, "", 0, 0, 0);
    }

    public static RadioNetActionPacket mto(BlockPos radio, int callId) {
        return new RadioNetActionPacket(RadioNetOps.OP_MTO, radio, BlockPos.ZERO, callId, "", 0, 0, 0);
    }

    public static RadioNetActionPacket gui(BlockPos radio) {
        return new RadioNetActionPacket(RadioNetOps.OP_GUI, radio, BlockPos.ZERO, 0, "", 0, 0, 0);
    }

    public static RadioNetActionPacket handoff(BlockPos radio, int dest, double x, double y, double z) {
        return new RadioNetActionPacket(RadioNetOps.OP_HANDOFF, radio, BlockPos.ZERO, dest, "", x, y, z);
    }

    public static RadioNetActionPacket unmark(BlockPos radio, int code) {
        return new RadioNetActionPacket(RadioNetOps.OP_UNMARK, radio, BlockPos.ZERO, code, "", 0, 0, 0);
    }

    public static RadioNetActionPacket patch(BlockPos radio, int code, int meta) {
        int packed = (code & 0xFF) | ((meta & 0xFFFFFF) << 8);
        return new RadioNetActionPacket(RadioNetOps.OP_PATCH, radio, BlockPos.ZERO, packed, "", 0, 0, 0);
    }

    public static void encode(RadioNetActionPacket pkt, FriendlyByteBuf buf) {
        buf.writeByte(pkt.op);
        buf.writeBlockPos(pkt.radio);
        buf.writeBlockPos(pkt.target);
        buf.writeVarInt(pkt.intArg);
        buf.writeUtf(pkt.strArg, 280);
        buf.writeDouble(pkt.x);
        buf.writeDouble(pkt.y);
        buf.writeDouble(pkt.z);
    }

    public static RadioNetActionPacket decode(FriendlyByteBuf buf) {
        return new RadioNetActionPacket(buf.readByte(), buf.readBlockPos(), buf.readBlockPos(),
                buf.readVarInt(), buf.readUtf(280), buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(RadioNetActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            String msg = switch (pkt.op) {
                case RadioNetOps.OP_OPEN -> {
                    BlockPos at = pkt.radio;
                    if (at != null && !at.equals(BlockPos.ZERO) && RadioNetOps.nearRadio(player, at)) {
                        RadioNetOps.sendSync(player, at);
                        yield null;
                    }
                    RadioStationSnap near = RadioNetOps.findNear(player);
                    if (near == null) {
                        yield "§c附近 10 格没有电台或机载火控，也没背背负电台";
                    }
                    RadioNetOps.sendSync(player, near.pos);
                    yield null;
                }
                case RadioNetOps.OP_GUI -> RadioNetOps.openCop(player, pkt.radio);
                case RadioNetOps.OP_HANDOFF -> RadioNetOps.handoff(player, pkt.radio, pkt.intArg, pkt.x, pkt.y, pkt.z);
                case RadioNetOps.OP_SET_IFF -> RadioNetOps.setIff(player, pkt.radio, pkt.intArg);
                case RadioNetOps.OP_SET_CALLSIGN -> RadioNetOps.setCallsign(player, pkt.radio, pkt.strArg);
                case RadioNetOps.OP_MARK -> RadioNetOps.mark(player, pkt.radio, pkt.x, pkt.y, pkt.z, pkt.intArg);
                case RadioNetOps.OP_MARK_AT -> RadioNetOps.markAt(player, pkt.radio, pkt.x, pkt.y, pkt.z, pkt.intArg);
                case RadioNetOps.OP_UNMARK -> RadioNetOps.unmark(player, pkt.radio, pkt.intArg);
                case RadioNetOps.OP_PATCH -> RadioNetOps.patch(player, pkt.radio, pkt.intArg);
                case RadioNetOps.OP_CLEAR -> RadioNetOps.clearMarks(player, pkt.radio);
                case RadioNetOps.OP_CALL -> {
                    String phrases = pkt.strArg;
                    String remark = "";
                    int nl = pkt.strArg == null ? -1 : pkt.strArg.indexOf('\n');
                    if (nl >= 0) {
                        phrases = pkt.strArg.substring(0, nl);
                        remark = pkt.strArg.substring(nl + 1);
                    }
                    yield RadioNetOps.call(player, pkt.radio, pkt.target, pkt.intArg, phrases, remark);
                }
                case RadioNetOps.OP_ACK -> RadioNetOps.ack(player, pkt.radio, pkt.intArg, pkt.strArg);
                case RadioNetOps.OP_READBACK -> RadioNetOps.readback(player, pkt.radio, pkt.intArg);
                case RadioNetOps.OP_MTO -> RadioNetOps.mto(player, pkt.radio, pkt.intArg);
                default -> "§c未知电台操作";
            };
            if (msg != null && !msg.isEmpty()) {
                player.displayClientMessage(Component.literal(msg), true);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
