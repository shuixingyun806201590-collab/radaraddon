package com.yourname.radaraddon.navalfc;

import net.minecraft.network.FriendlyByteBuf;

/**
 * 一门炮组的解算弹道采样。必须是独立顶层类：挂在网络包 / Screen 上会 CNF。
 */
public final class NavalFcPlotArc {
    public static final int MAX_PTS = 32;

    public float[] x = new float[0];
    public float[] y = new float[0];
    public float[] z = new float[0];
    public float splashX, splashY, splashZ;
    public float muzzleX, muzzleY, muzzleZ;
    public float tofSec, pitchDeg, rangeM;
    public boolean green;
    public boolean maxRange;

    public int n() {
        return x == null ? 0 : x.length;
    }

    public void encode(FriendlyByteBuf buf) {
        int n = Math.min(MAX_PTS, n());
        buf.writeByte(n);
        for (int i = 0; i < n; i++) {
            buf.writeFloat(x[i]);
            buf.writeFloat(y[i]);
            buf.writeFloat(z[i]);
        }
        buf.writeFloat(splashX);
        buf.writeFloat(splashY);
        buf.writeFloat(splashZ);
        buf.writeFloat(muzzleX);
        buf.writeFloat(muzzleY);
        buf.writeFloat(muzzleZ);
        buf.writeFloat(tofSec);
        buf.writeFloat(pitchDeg);
        buf.writeFloat(rangeM);
        buf.writeBoolean(green);
        buf.writeBoolean(maxRange);
    }

    public static NavalFcPlotArc decode(FriendlyByteBuf buf) {
        NavalFcPlotArc a = new NavalFcPlotArc();
        int n = Math.min(MAX_PTS, buf.readUnsignedByte());
        a.x = new float[n];
        a.y = new float[n];
        a.z = new float[n];
        for (int i = 0; i < n; i++) {
            a.x[i] = buf.readFloat();
            a.y[i] = buf.readFloat();
            a.z[i] = buf.readFloat();
        }
        a.splashX = buf.readFloat();
        a.splashY = buf.readFloat();
        a.splashZ = buf.readFloat();
        a.muzzleX = buf.readFloat();
        a.muzzleY = buf.readFloat();
        a.muzzleZ = buf.readFloat();
        a.tofSec = buf.readFloat();
        a.pitchDeg = buf.readFloat();
        a.rangeM = buf.readFloat();
        a.green = buf.readBoolean();
        a.maxRange = buf.readBoolean();
        return a;
    }
}
