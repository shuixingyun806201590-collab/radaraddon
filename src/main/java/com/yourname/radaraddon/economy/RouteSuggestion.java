package com.yourname.radaraddon.economy;

import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/** 航线建议 DTO（服务端算好下发） */
public final class RouteSuggestion {

    public final String itemId;
    public final String itemName;
    public final UUID buyHarborId;
    public final String buyName;
    public final int buyX, buyZ;
    public final UUID sellHarborId;
    public final String sellName;
    public final int sellX, sellZ;
    public final int buyPrice;
    public final int sellPrice;
    public final int spread;
    public final float confidence; // 0..1
    public final boolean volatileRoute;
    public final boolean stale; // TAOV 行情已刷新
    public final int tier; // 相对档位 1低~5高 spread

    public RouteSuggestion(String itemId, String itemName,
                           UUID buyHarborId, String buyName, int buyX, int buyZ, int buyPrice,
                           UUID sellHarborId, String sellName, int sellX, int sellZ, int sellPrice,
                           int spread, float confidence, boolean volatileRoute, boolean stale, int tier) {
        this.itemId = itemId;
        this.itemName = itemName;
        this.buyHarborId = buyHarborId;
        this.buyName = buyName;
        this.buyX = buyX;
        this.buyZ = buyZ;
        this.buyPrice = buyPrice;
        this.sellHarborId = sellHarborId;
        this.sellName = sellName;
        this.sellX = sellX;
        this.sellZ = sellZ;
        this.sellPrice = sellPrice;
        this.spread = spread;
        this.confidence = confidence;
        this.volatileRoute = volatileRoute;
        this.stale = stale;
        this.tier = tier;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(itemId == null ? "" : itemId, 128);
        buf.writeUtf(itemName == null ? "" : itemName, 64);
        buf.writeUUID(buyHarborId);
        buf.writeUtf(buyName == null ? "" : buyName, 64);
        buf.writeVarInt(buyX);
        buf.writeVarInt(buyZ);
        buf.writeVarInt(buyPrice);
        buf.writeUUID(sellHarborId);
        buf.writeUtf(sellName == null ? "" : sellName, 64);
        buf.writeVarInt(sellX);
        buf.writeVarInt(sellZ);
        buf.writeVarInt(sellPrice);
        buf.writeVarInt(spread);
        buf.writeFloat(confidence);
        buf.writeBoolean(volatileRoute);
        buf.writeBoolean(stale);
        buf.writeVarInt(tier);
    }

    public static RouteSuggestion read(FriendlyByteBuf buf) {
        return new RouteSuggestion(
                buf.readUtf(128), buf.readUtf(64),
                buf.readUUID(), buf.readUtf(64), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readUUID(), buf.readUtf(64), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readFloat(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt()
        );
    }
}
