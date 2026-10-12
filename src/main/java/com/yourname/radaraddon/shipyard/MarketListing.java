package com.yourname.radaraddon.shipyard;

import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

/** 市场商品 */
public final class MarketListing {

    public final UUID listingId;
    public UUID sellerId;
    public String sellerName;
    public UUID storageId; // 指向卖家保管库中的船
    public String title;
    public String description;
    public int price; // cheque 点数
    public long listedAtMs;

    public MarketListing(UUID listingId, UUID sellerId, String sellerName, UUID storageId,
                         String title, String description, int price) {
        this.listingId = listingId == null ? UUID.randomUUID() : listingId;
        this.sellerId = sellerId;
        this.sellerName = sellerName == null ? "?" : sellerName;
        this.storageId = storageId;
        this.title = title == null || title.isBlank() ? "船只" : title;
        this.description = description == null ? "" : description;
        this.price = price;
        this.listedAtMs = System.currentTimeMillis();
    }

    public long expiresAtMs() {
        return listedAtMs + ShipYardConfig.MARKET_EXPIRE_MS;
    }

    public boolean expired(long now) {
        return now >= expiresAtMs();
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", listingId);
        t.putUUID("seller", sellerId);
        t.putString("sellerName", sellerName);
        t.putUUID("storage", storageId);
        t.putString("title", title);
        t.putString("desc", description);
        t.putInt("price", price);
        t.putLong("at", listedAtMs);
        return t;
    }

    public static MarketListing load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        MarketListing m = new MarketListing(
                t.getUUID("id"),
                t.getUUID("seller"),
                t.getString("sellerName"),
                t.getUUID("storage"),
                t.getString("title"),
                t.getString("desc"),
                t.getInt("price"));
        m.listedAtMs = t.getLong("at");
        return m;
    }
}
