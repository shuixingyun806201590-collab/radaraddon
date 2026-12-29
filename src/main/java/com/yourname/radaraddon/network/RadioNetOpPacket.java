package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radionet.RadioNetOps;
import com.yourname.radaraddon.radionet.RadioNetRules;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S 电台新操作（通道 {@code radaraddon:radionet} v3）：D7 选点呼叫、收件站标完成、发起人撤销；
 * R6 召唤队友机（mission=机型序号，xyz=召唤点）、呼叫队友机打击（callId=标记代号，mission=进入方向钟点 1..12 / 0 不指定，radionet 4）、解散自己的队友机。
 * 旧操作仍走主通道 {@code RadioNetActionPacket}，编号与字段不变。服务端只把这些字段当请求，权限全由 {@link RadioNetOps} 按服务端数据判。
 */
public class RadioNetOpPacket {

    public static final byte OP_CALL_MARKS = 0;
    public static final byte OP_COMPLETE = 1;
    public static final byte OP_CANCEL = 2;
    public static final byte OP_SUMMON = 3;
    public static final byte OP_SUPPORT_STRIKE = 4;
    public static final byte OP_SUPPORT_DISMISS = 5;
    /** PA-4: mission = 0 for N90M or paratroopers 1..12, x/y/z = the drop point. */
    public static final byte OP_LIFT = 7;
    public static RadioNetOpPacket lift(int action,double x,double z){
        return new RadioNetOpPacket(OP_LIFT,BlockPos.ZERO,BlockPos.ZERO,action,0,null,"","",x,0,z);
    }
    public static final byte OP_AIRDROP = 6;

    public final byte op;
    public final BlockPos radio;
    public final BlockPos target;
    public final int mission;
    public final int callId;
    public final int[] marks;
    public final String phrases;
    public final String remark;
    public final double x, y, z;

    public RadioNetOpPacket(byte op, BlockPos radio, BlockPos target, int mission, int callId, int[] marks,
                            String phrases, String remark) {
        this(op, radio, target, mission, callId, marks, phrases, remark, 0, 0, 0);
    }

    public RadioNetOpPacket(byte op, BlockPos radio, BlockPos target, int mission, int callId, int[] marks,
                            String phrases, String remark, double x, double y, double z) {
        this.op = op;
        this.radio = radio == null ? BlockPos.ZERO : radio.immutable();
        this.target = target == null ? BlockPos.ZERO : target.immutable();
        this.mission = mission;
        this.callId = callId;
        this.marks = marks == null ? new int[0] : marks;
        this.phrases = phrases == null ? "" : phrases;
        this.remark = remark == null ? "" : remark;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static RadioNetOpPacket callMarks(BlockPos radio, BlockPos to, int mission, int[] marks) {
        return new RadioNetOpPacket(OP_CALL_MARKS, radio, to, mission, 0, marks, "", "");
    }

    public static RadioNetOpPacket complete(BlockPos radio, int callId) {
        return new RadioNetOpPacket(OP_COMPLETE, radio, BlockPos.ZERO, 0, callId, null, "", "");
    }

    public static RadioNetOpPacket cancel(BlockPos radio, int callId) {
        return new RadioNetOpPacket(OP_CANCEL, radio, BlockPos.ZERO, 0, callId, null, "", "");
    }

    public static RadioNetOpPacket summon(BlockPos radio, int type, double x, double y, double z) {
        return new RadioNetOpPacket(OP_SUMMON, radio, BlockPos.ZERO, type, 0, null, "", "", x, y, z);
    }

    public static RadioNetOpPacket shuttle(BlockPos radio, double x, double z, String groups) {
        return new RadioNetOpPacket(OP_SUMMON,radio,BlockPos.ZERO,
                com.yourname.radaraddon.radionet.AirSupportCatalog.SHUTTLE,0,null,groups,"",x,0,z);
    }

    public static RadioNetOpPacket supportStrike(BlockPos radio, int markCode) {
        return supportStrike(radio, markCode, 0);
    }

    /** RW-3（radionet 4）：mission = 进入方向钟点（1..12，12 = 北；0 = 不指定）。 */
    public static RadioNetOpPacket supportStrike(BlockPos radio, int markCode, int hour) {
        return supportStrike(radio, markCode, hour, "");
    }

    /** OP_SUPPORT_STRIKE uses the existing phrases field as an optional loadout filter. */
    public static RadioNetOpPacket supportStrike(BlockPos radio, int markCode, int hour, String loadout) {
        return new RadioNetOpPacket(OP_SUPPORT_STRIKE, radio, BlockPos.ZERO, hour, markCode, null, loadout, "");
    }

    public static RadioNetOpPacket supportDismiss() {
        return new RadioNetOpPacket(OP_SUPPORT_DISMISS, BlockPos.ZERO, BlockPos.ZERO, 0, 0, null, "", "");
    }

    /** PA-4: n paratroopers (mission) onto x, y, z. */
    public static RadioNetOpPacket airdrop(BlockPos radio, int n, double x, double y, double z) {
        return new RadioNetOpPacket(OP_AIRDROP, radio, BlockPos.ZERO, n, 0, null, "", "", x, y, z);
    }

    public static void encode(RadioNetOpPacket p, FriendlyByteBuf buf) {
        buf.writeByte(p.op);
        buf.writeBlockPos(p.radio);
        buf.writeBlockPos(p.target);
        buf.writeVarInt(p.mission);
        buf.writeVarInt(p.callId);
        int n = Math.min(p.marks.length, RadioNetRules.MAX_CALL_MARKS);
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) buf.writeVarInt(p.marks[i]);
        buf.writeUtf(p.phrases, 240);
        buf.writeUtf(p.remark, 48);
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
    }

    public static RadioNetOpPacket decode(FriendlyByteBuf buf) {
        byte op = buf.readByte();
        BlockPos radio = buf.readBlockPos();
        BlockPos target = buf.readBlockPos();
        int mission = buf.readVarInt();
        int callId = buf.readVarInt();
        int n = buf.readVarInt();
        if (n < 0 || n > RadioNetRules.MAX_CALL_MARKS) throw new IllegalArgumentException("radio op mark count " + n);
        int[] marks = new int[n];
        for (int i = 0; i < n; i++) marks[i] = buf.readVarInt();
        String phrases = buf.readUtf(240);
        String remark = buf.readUtf(48);
        double x = buf.readDouble(), y = buf.readDouble(), z = buf.readDouble();
        return new RadioNetOpPacket(op, radio, target, mission, callId, marks, phrases, remark, x, y, z);
    }

    public static void handle(RadioNetOpPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            String msg = switch (pkt.op) {
                case OP_CALL_MARKS -> RadioNetOps.callMarks(player, pkt.radio, pkt.target, pkt.mission, pkt.marks,
                        pkt.phrases, pkt.remark);
                case OP_COMPLETE -> RadioNetOps.complete(player, pkt.radio, pkt.callId);
                case OP_CANCEL -> RadioNetOps.cancel(player, pkt.radio, pkt.callId);
                case OP_SUMMON -> pkt.mission==com.yourname.radaraddon.radionet.AirSupportCatalog.SHUTTLE
                        ? com.yourname.radaraddon.radionet.AirSupportOps.shuttle(player,pkt.radio,pkt.x,pkt.z,pkt.phrases)
                        : com.yourname.radaraddon.radionet.AirSupportOps.summon(player, pkt.radio, pkt.mission,
                        new net.minecraft.world.phys.Vec3(pkt.x, pkt.y, pkt.z));
                case OP_SUPPORT_STRIKE -> com.yourname.radaraddon.radionet.AirSupportOps.strike(player, pkt.radio, pkt.callId, pkt.mission, pkt.phrases);
                case OP_LIFT -> com.yourname.radaraddon.campaign.AirTaxi.command(player,pkt.mission,pkt.x,pkt.z);
                case OP_SUPPORT_DISMISS -> com.yourname.radaraddon.radionet.AirSupportOps.dismiss(player);
                case OP_AIRDROP -> com.yourname.radaraddon.radionet.AirdropOps.summon(player, pkt.radio,
                        new net.minecraft.world.phys.Vec3(pkt.x, pkt.y, pkt.z), pkt.mission);
                default -> "§c未知电台操作";
            };
            if (msg != null && !msg.isEmpty()) player.displayClientMessage(Component.literal(msg), true);
        });
        ctx.get().setPacketHandled(true);
    }
}
