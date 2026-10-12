package com.yourname.radaraddon.display;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;

/**
 * TAC-OS 一扇窗。独立顶层类：包字段 / tick 路径禁止内部 record。
 */
public final class TacOsWinSnap {

    public int app;
    public boolean open;
    public boolean offlineStub;
    public int x;
    public int y;
    public int w;
    public int h;
    public int z;

    public TacOsWinSnap() {}

    public TacOsWinSnap(int app, boolean open, boolean offlineStub, int x, int y, int w, int h, int z) {
        this.app = app;
        this.open = open;
        this.offlineStub = offlineStub;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.z = z;
    }

    public static void writeOne(FriendlyByteBuf buf, TacOsWinSnap w) {
        if (w == null) w = new TacOsWinSnap();
        buf.writeByte(Mth.clamp(w.app, 0, 127));
        buf.writeByte((w.open ? 1 : 0) | (w.offlineStub ? 2 : 0));
        buf.writeShort(Mth.clamp(w.x, -32, 2048));
        buf.writeShort(Mth.clamp(w.y, -32, 2048));
        buf.writeShort(Mth.clamp(w.w, 8, 2048));
        buf.writeShort(Mth.clamp(w.h, 8, 2048));
        buf.writeShort(Mth.clamp(w.z, 0, 4096));
    }

    public static TacOsWinSnap readOne(FriendlyByteBuf buf) {
        int app = buf.readUnsignedByte();
        int flags = buf.readUnsignedByte();
        return new TacOsWinSnap(
                app,
                (flags & 1) != 0,
                (flags & 2) != 0,
                buf.readShort(),
                buf.readShort(),
                buf.readShort(),
                buf.readShort(),
                buf.readShort());
    }
}
