package com.yourname.radaraddon.shipyard;

import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

/** 蓝图舰订单：付款后等建造 CD，再提船出库。 */
public final class DesignOrder {

    public final UUID id;
    public UUID buyerId;
    public UUID catalogId;
    public UUID bureauId;
    public String shipName = "";
    public int price;
    public long paidAtMs;
    public long readyAtMs;
    public boolean claimed;

    public DesignOrder(UUID id, UUID buyerId, UUID catalogId, UUID bureauId, String shipName, int price, long readyAtMs) {
        this.id = id == null ? UUID.randomUUID() : id;
        this.buyerId = buyerId;
        this.catalogId = catalogId;
        this.bureauId = bureauId;
        this.shipName = shipName == null ? "" : shipName;
        this.price = price;
        this.paidAtMs = System.currentTimeMillis();
        this.readyAtMs = readyAtMs;
    }

    public boolean ready(long now) {
        return !claimed && now >= readyAtMs;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        if (buyerId != null) t.putUUID("buyer", buyerId);
        if (catalogId != null) t.putUUID("cat", catalogId);
        if (bureauId != null) t.putUUID("bureau", bureauId);
        t.putString("name", shipName == null ? "" : shipName);
        t.putInt("price", price);
        t.putLong("paid", paidAtMs);
        t.putLong("ready", readyAtMs);
        t.putBoolean("claimed", claimed);
        return t;
    }

    public static DesignOrder load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        DesignOrder o = new DesignOrder(
                t.getUUID("id"),
                t.hasUUID("buyer") ? t.getUUID("buyer") : null,
                t.hasUUID("cat") ? t.getUUID("cat") : null,
                t.hasUUID("bureau") ? t.getUUID("bureau") : null,
                t.getString("name"),
                t.getInt("price"),
                t.getLong("ready"));
        o.paidAtMs = t.getLong("paid");
        o.claimed = t.getBoolean("claimed");
        return o;
    }
}
