package com.yourname.radaraddon.economy;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/** 虚拟仓：只用券，不碰真货 */
public final class VirtualPosition {

    public final UUID id;
    public final String itemId;
    public final boolean isLong;
    public final int lots;
    public final int entryPrice;
    public final int marginPaid;
    public final long openedAtMs;

    public VirtualPosition(UUID id, String itemId, boolean isLong, int lots, int entryPrice, int marginPaid, long openedAtMs) {
        this.id = id;
        this.itemId = itemId;
        this.isLong = isLong;
        this.lots = lots;
        this.entryPrice = entryPrice;
        this.marginPaid = marginPaid;
        this.openedAtMs = openedAtMs;
    }

    public int unrealized(int mark) {
        int delta = isLong ? (mark - entryPrice) : (entryPrice - mark);
        return delta * lots;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putString("item", itemId);
        t.putBoolean("long", isLong);
        t.putInt("lots", lots);
        t.putInt("entry", entryPrice);
        t.putInt("margin", marginPaid);
        t.putLong("at", openedAtMs);
        return t;
    }

    public static VirtualPosition load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        return new VirtualPosition(
                t.getUUID("id"), t.getString("item"), t.getBoolean("long"),
                t.getInt("lots"), t.getInt("entry"), t.getInt("margin"), t.getLong("at"));
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(id);
        buf.writeUtf(itemId, 128);
        buf.writeBoolean(isLong);
        buf.writeVarInt(lots);
        buf.writeVarInt(entryPrice);
        buf.writeVarInt(marginPaid);
        buf.writeLong(openedAtMs);
    }

    public static VirtualPosition read(FriendlyByteBuf buf) {
        return new VirtualPosition(
                buf.readUUID(), buf.readUtf(128), buf.readBoolean(),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readLong());
    }
}
