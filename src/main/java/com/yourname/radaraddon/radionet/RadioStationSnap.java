package com.yourname.radaraddon.radionet;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

/** 战术电台索引快照（顶层，禁止塞进 Screen/BE）。 */
public final class RadioStationSnap {

    public BlockPos pos = BlockPos.ZERO;
    public int iff;
    public String callsign = "";
    public long shipId;
    public String shipSlug = "";
    public double wx;
    public double wy;
    public double wz;

    public RadioStationSnap() {}

    public RadioStationSnap copy() {
        RadioStationSnap s = new RadioStationSnap();
        s.pos = pos == null ? BlockPos.ZERO : pos.immutable();
        s.iff = iff;
        s.callsign = callsign == null ? "" : callsign;
        s.shipId = shipId;
        s.shipSlug = shipSlug == null ? "" : shipSlug;
        s.wx = wx;
        s.wy = wy;
        s.wz = wz;
        return s;
    }

    public String shortCall() {
        return callsign == null || callsign.isBlank() ? "??" : callsign;
    }

    public String slugOrId() {
        if (shipId == 0L) return "";
        return shipSlug == null || shipSlug.isBlank() ? Long.toUnsignedString(shipId) : shipSlug;
    }

    public String label() {
        String cs = shortCall().equals("??") ? "未命名" : shortCall();
        if (RadioWornKey.isKey(pos)) return cs + " 背负";
        if (shipId != 0L) {
            return cs + " 舰:" + slugOrId();
        }
        return cs + " 地面";
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos == null ? BlockPos.ZERO : pos);
        buf.writeVarInt(iff);
        buf.writeUtf(callsign == null ? "" : callsign, 32);
        buf.writeLong(shipId);
        buf.writeUtf(shipSlug == null ? "" : shipSlug, 48);
        buf.writeDouble(wx);
        buf.writeDouble(wy);
        buf.writeDouble(wz);
    }

    public static RadioStationSnap read(FriendlyByteBuf buf) {
        RadioStationSnap s = new RadioStationSnap();
        s.pos = buf.readBlockPos();
        s.iff = buf.readVarInt();
        s.callsign = buf.readUtf(32);
        s.shipId = buf.readLong();
        s.shipSlug = buf.readUtf(48);
        s.wx = buf.readDouble();
        s.wy = buf.readDouble();
        s.wz = buf.readDouble();
        return s;
    }
}
