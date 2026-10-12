package com.yourname.radaraddon.display;

import net.minecraft.network.FriendlyByteBuf;

/**
 * 战略桌 MOVE 示意。独立顶层类。
 */
public final class TacOsStratOrder {

    public long shipId;
    public int fromX;
    public int fromZ;
    public int destX;
    public int destZ;
    public String by = "";
    public long untilMs;

    public TacOsStratOrder() {}

    public TacOsStratOrder(long shipId, int fromX, int fromZ, int destX, int destZ, String by, long untilMs) {
        this.shipId = shipId;
        this.fromX = fromX;
        this.fromZ = fromZ;
        this.destX = destX;
        this.destZ = destZ;
        this.by = by == null ? "" : by;
        this.untilMs = untilMs;
    }

    public static void write(FriendlyByteBuf buf, TacOsStratOrder o) {
        if (o == null) o = new TacOsStratOrder();
        buf.writeLong(o.shipId);
        buf.writeInt(o.fromX);
        buf.writeInt(o.fromZ);
        buf.writeInt(o.destX);
        buf.writeInt(o.destZ);
        String n = o.by == null ? "" : o.by;
        if (n.length() > 16) n = n.substring(0, 16);
        buf.writeUtf(n, 16);
        buf.writeVarLong(o.untilMs);
    }

    public static TacOsStratOrder read(FriendlyByteBuf buf) {
        TacOsStratOrder o = new TacOsStratOrder();
        o.shipId = buf.readLong();
        o.fromX = buf.readInt();
        o.fromZ = buf.readInt();
        o.destX = buf.readInt();
        o.destZ = buf.readInt();
        o.by = buf.readUtf(16);
        o.untilMs = buf.readVarLong();
        return o;
    }
}
