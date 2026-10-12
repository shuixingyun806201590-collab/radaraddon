package com.yourname.radaraddon.shipyard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/** 玩家可见的船只管理操作记录。 */
public final class YardAuditEntry {

    public static final long KEEP_MS = 14L * 24L * 60L * 60L * 1000L;
    public static final int MAX_PER_PLAYER = 64;

    public final long atMs;
    /** 短动作名：入库/出库/改名/过户… */
    public final String action;
    /** 详情一行 */
    public final String detail;
    public final String actorName;

    public YardAuditEntry(long atMs, String action, String detail, String actorName) {
        this.atMs = atMs;
        this.action = action == null || action.isEmpty() ? "?" : action;
        this.detail = detail == null ? "" : detail;
        this.actorName = actorName == null || actorName.isEmpty() ? "?" : actorName;
    }

    public static YardAuditEntry of(String action, String detail, String actorName) {
        return new YardAuditEntry(System.currentTimeMillis(), action, detail, actorName);
    }

    public boolean expired(long now) {
        return now >= atMs + KEEP_MS;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putLong("at", atMs);
        t.putString("act", action);
        t.putString("det", detail);
        t.putString("who", actorName);
        return t;
    }

    public static YardAuditEntry load(CompoundTag t) {
        if (t == null) return null;
        return new YardAuditEntry(t.getLong("at"), t.getString("act"), t.getString("det"), t.getString("who"));
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeLong(atMs);
        buf.writeUtf(action, 24);
        buf.writeUtf(detail, 120);
        buf.writeUtf(actorName, 32);
    }

    public static YardAuditEntry read(FriendlyByteBuf buf) {
        return new YardAuditEntry(buf.readLong(), buf.readUtf(24), buf.readUtf(120), buf.readUtf(32));
    }
}
