package com.yourname.radaraddon.navalfc;

import net.minecraft.network.FriendlyByteBuf;

/**
 * 在飞炮弹/远火箭。必须是独立顶层类：挂在网络包 / Screen 上会 CNF。
 */
public final class NavalFcPlotShell {
    public static final int MAX_TRAIL = 12;
    public static final byte KIND_SHELL = 0;
    public static final byte KIND_ROCKET = 1;
    public static final byte KIND_MSL = 2;

    public int id;
    public float x, y, z;
    public float vx, vy, vz;
    public float[] trailX = new float[0];
    public float[] trailY = new float[0];
    public float[] trailZ = new float[0];
    public short age, maxAge;
    public byte kind;

    public int trailN() {
        return trailX == null ? 0 : trailX.length;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeInt(id);
        buf.writeFloat(x);
        buf.writeFloat(y);
        buf.writeFloat(z);
        buf.writeFloat(vx);
        buf.writeFloat(vy);
        buf.writeFloat(vz);
        int n = Math.min(MAX_TRAIL, trailN());
        buf.writeByte(n);
        for (int i = 0; i < n; i++) {
            buf.writeFloat(trailX[i]);
            buf.writeFloat(trailY[i]);
            buf.writeFloat(trailZ[i]);
        }
        buf.writeShort(age);
        buf.writeShort(maxAge);
        buf.writeByte(kind);
    }

    public static NavalFcPlotShell decode(FriendlyByteBuf buf) {
        NavalFcPlotShell s = new NavalFcPlotShell();
        s.id = buf.readInt();
        s.x = buf.readFloat();
        s.y = buf.readFloat();
        s.z = buf.readFloat();
        s.vx = buf.readFloat();
        s.vy = buf.readFloat();
        s.vz = buf.readFloat();
        int n = Math.min(MAX_TRAIL, buf.readUnsignedByte());
        s.trailX = new float[n];
        s.trailY = new float[n];
        s.trailZ = new float[n];
        for (int i = 0; i < n; i++) {
            s.trailX[i] = buf.readFloat();
            s.trailY[i] = buf.readFloat();
            s.trailZ[i] = buf.readFloat();
        }
        s.age = buf.readShort();
        s.maxAge = buf.readShort();
        s.kind = buf.readByte();
        return s;
    }
}
