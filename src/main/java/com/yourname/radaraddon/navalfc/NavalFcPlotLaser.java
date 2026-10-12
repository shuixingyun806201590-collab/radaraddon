package com.yourname.radaraddon.navalfc;

import net.minecraft.network.FriendlyByteBuf;

/**
 * 地面/吊舱激光照射。独立顶层类：挂在包 / Screen 上会 CNF。
 */
public final class NavalFcPlotLaser {
    public static final byte KIND_HAND = 0;
    public static final byte KIND_POD = 1;

    public float ox, oy, oz;
    public float ax, ay, az;
    public byte kind;
    public int iff;

    public void encode(FriendlyByteBuf buf) {
        buf.writeFloat(ox);
        buf.writeFloat(oy);
        buf.writeFloat(oz);
        buf.writeFloat(ax);
        buf.writeFloat(ay);
        buf.writeFloat(az);
        buf.writeByte(kind);
        buf.writeVarInt(iff);
    }

    public static NavalFcPlotLaser decode(FriendlyByteBuf buf) {
        NavalFcPlotLaser l = new NavalFcPlotLaser();
        l.ox = buf.readFloat();
        l.oy = buf.readFloat();
        l.oz = buf.readFloat();
        l.ax = buf.readFloat();
        l.ay = buf.readFloat();
        l.az = buf.readFloat();
        l.kind = buf.readByte();
        l.iff = buf.readVarInt();
        return l;
    }
}
