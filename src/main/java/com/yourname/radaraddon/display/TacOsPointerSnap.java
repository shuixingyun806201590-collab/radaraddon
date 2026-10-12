package com.yourname.radaraddon.display;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;

/**
 * 墙屏上另一名操作员的准星。独立顶层类。
 */
public final class TacOsPointerSnap {

    public UUID uuid;
    public String name;
    public float u;
    public float v;
    public long lastMs;
    /** {@link TacOsGrabLock} KIND_* */
    public byte grabKind;
    /** {@link TacOsGrabLock} slot，255=无 */
    public int grabSlot = TacOsGrabLock.SLOT_NONE;

    public TacOsPointerSnap() {}

    public TacOsPointerSnap(UUID uuid, String name, float u, float v, long lastMs) {
        this(uuid, name, u, v, lastMs, TacOsGrabLock.KIND_NONE, TacOsGrabLock.SLOT_NONE);
    }

    public TacOsPointerSnap(UUID uuid, String name, float u, float v, long lastMs, byte grabKind, int grabSlot) {
        this.uuid = uuid;
        this.name = name == null ? "" : name;
        this.u = u;
        this.v = v;
        this.lastMs = lastMs;
        this.grabKind = grabKind;
        this.grabSlot = grabSlot;
    }

    public static void write(FriendlyByteBuf buf, TacOsPointerSnap p) {
        buf.writeUUID(p.uuid != null ? p.uuid : new UUID(0L, 0L));
        String n = p.name == null ? "" : p.name;
        if (n.length() > 16) n = n.substring(0, 16);
        buf.writeUtf(n, 16);
        buf.writeFloat(p.u);
        buf.writeFloat(p.v);
        buf.writeByte(p.grabKind);
        buf.writeByte(p.grabSlot & 0xFF);
    }

    public static TacOsPointerSnap read(FriendlyByteBuf buf) {
        TacOsPointerSnap p = new TacOsPointerSnap();
        p.uuid = buf.readUUID();
        p.name = buf.readUtf(16);
        p.u = Mth.clamp(buf.readFloat(), 0f, 1f);
        p.v = Mth.clamp(buf.readFloat(), 0f, 1f);
        p.grabKind = buf.readByte();
        p.grabSlot = buf.readUnsignedByte();
        p.lastMs = System.currentTimeMillis();
        return p;
    }
}
