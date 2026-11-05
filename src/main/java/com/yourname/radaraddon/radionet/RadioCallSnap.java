package com.yourname.radaraddon.radionet;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/** 支援呼叫收件。status 0=待收 1=已收到 2=已回读。末尾 phase/mto 为协议 316。 */
public final class RadioCallSnap {

    public static final int PENDING = 0;
    public static final int ACKED = 1;
    public static final int READBACK = 2;
    /** D7：收件站标记"已完成"。 */
    public static final int DONE = 3;
    /** D7：发起人撤销。 */
    public static final int CANCELLED = 4;

    public static final int FIRE = 0;
    public static final int AIR = 1;
    public static final int SPOT = 2;

    public int id;
    public int iff;
    public UUID from = new UUID(0, 0);
    public String fromName = "";
    public String fromCallsign = "";
    public BlockPos fromRadio = BlockPos.ZERO;
    public BlockPos toRadio = BlockPos.ZERO;
    public String toCallsign = "";
    public int mission;
    public String phrases = "";
    public String remark = "";
    public String markCodes = "";
    public int status;
    public long createdTick;
    public int phase;
    public String mto = "";
    /** Optional server-only mission state; wire fields and their meanings stay unchanged. */
    public RadioJointTask joint;

    public String missionLabel() {
        return switch (mission) {
            case AIR -> "空中支援";
            case SPOT -> "发现敌方";
            default -> "火力支援";
        };
    }

    /** 已完成或已撤销：不能再回复，也不占"未结呼叫"名额。 */
    public boolean closed() {
        return status == DONE || status == CANCELLED;
    }

    public String statusLabel() {
        int st = phase != 0 ? phase : status;
        return switch (st) {
            case ACKED -> "已收到";
            case READBACK -> "已回读";
            case DONE -> "已完成";
            case CANCELLED -> "已撤销";
            default -> "待收";
        };
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(id);
        buf.writeVarInt(iff);
        buf.writeUUID(from == null ? new UUID(0, 0) : from);
        buf.writeUtf(fromName == null ? "" : fromName, 32);
        buf.writeUtf(fromCallsign == null ? "" : fromCallsign, 32);
        buf.writeBlockPos(fromRadio == null ? BlockPos.ZERO : fromRadio);
        buf.writeBlockPos(toRadio == null ? BlockPos.ZERO : toRadio);
        buf.writeUtf(toCallsign == null ? "" : toCallsign, 32);
        buf.writeVarInt(mission);
        buf.writeUtf(phrases == null ? "" : phrases, 240);
        buf.writeUtf(remark == null ? "" : remark, 48);
        buf.writeUtf(markCodes == null ? "" : markCodes, 32);
        buf.writeVarInt(status);
        buf.writeLong(createdTick);
        buf.writeVarInt(phase);
        buf.writeUtf(mto == null ? "" : mto, 48);
    }

    public static RadioCallSnap read(FriendlyByteBuf buf) {
        RadioCallSnap s = new RadioCallSnap();
        s.id = buf.readVarInt();
        s.iff = buf.readVarInt();
        s.from = buf.readUUID();
        s.fromName = buf.readUtf(32);
        s.fromCallsign = buf.readUtf(32);
        s.fromRadio = buf.readBlockPos();
        s.toRadio = buf.readBlockPos();
        s.toCallsign = buf.readUtf(32);
        s.mission = buf.readVarInt();
        s.phrases = buf.readUtf(240);
        s.remark = buf.readUtf(48);
        s.markCodes = buf.readUtf(32);
        s.status = buf.readVarInt();
        s.createdTick = buf.readLong();
        s.phase = buf.readVarInt();
        s.mto = buf.readUtf(48);
        return s;
    }
}
