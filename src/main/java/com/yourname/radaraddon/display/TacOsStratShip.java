package com.yourname.radaraddon.display;

import net.minecraft.network.FriendlyByteBuf;

/**
 * 战略桌上一艘 IFF 友舰。独立顶层类。
 */
public final class TacOsStratShip {

    public long id;
    public float x;
    public float y;
    public float z;
    public float yaw;
    public float span;
    public String name = "";
    public boolean own;

    public TacOsStratShip() {}

    public TacOsStratShip(long id, float x, float y, float z, float yaw, float span, String name, boolean own) {
        this.id = id;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.span = span;
        this.name = name == null ? "" : name;
        this.own = own;
    }

    public static void write(FriendlyByteBuf buf, TacOsStratShip s) {
        if (s == null) s = new TacOsStratShip();
        buf.writeLong(s.id);
        buf.writeFloat(s.x);
        buf.writeFloat(s.y);
        buf.writeFloat(s.z);
        buf.writeFloat(s.yaw);
        buf.writeFloat(s.span);
        String n = s.name == null ? "" : s.name;
        if (n.length() > 16) n = n.substring(0, 16);
        buf.writeUtf(n, 16);
        buf.writeBoolean(s.own);
    }

    public static TacOsStratShip read(FriendlyByteBuf buf) {
        TacOsStratShip s = new TacOsStratShip();
        s.id = buf.readLong();
        s.x = buf.readFloat();
        s.y = buf.readFloat();
        s.z = buf.readFloat();
        s.yaw = buf.readFloat();
        s.span = buf.readFloat();
        s.name = buf.readUtf(16);
        s.own = buf.readBoolean();
        return s;
    }
}
