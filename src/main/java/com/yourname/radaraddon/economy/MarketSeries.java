package com.yourname.radaraddon.economy;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/** 单品种价格序列 + 全服多空情绪 */
public final class MarketSeries {

    public final String itemId;
    /** 环形缓冲：最近 HISTORY_LEN 个收盘价 */
    public final int[] closes = new int[MarketConfig.HISTORY_LEN];
    public int count;
    public int writeIdx;
    public int lastPrice;
    public int openInterestLong;
    public int openInterestShort;
    /** 无港湾时的潜在价（均值回归用） */
    public double latent;

    public MarketSeries(String itemId) {
        this.itemId = itemId;
    }

    public void push(int price) {
        if (price < 1) price = 1;
        closes[writeIdx] = price;
        writeIdx = (writeIdx + 1) % MarketConfig.HISTORY_LEN;
        if (count < MarketConfig.HISTORY_LEN) count++;
        lastPrice = price;
    }

    /** 按时间顺序的收盘价（旧→新） */
    public int[] orderedCloses() {
        int n = count;
        int[] out = new int[n];
        int start = count < MarketConfig.HISTORY_LEN ? 0 : writeIdx;
        for (int i = 0; i < n; i++) {
            out[i] = closes[(start + i) % MarketConfig.HISTORY_LEN];
        }
        return out;
    }

    public int changeFromPrev() {
        if (count < 2) return 0;
        int[] o = orderedCloses();
        return o[o.length - 1] - o[o.length - 2];
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("id", itemId);
        t.putInt("last", lastPrice);
        t.putInt("cnt", count);
        t.putInt("w", writeIdx);
        t.putInt("ol", openInterestLong);
        t.putInt("os", openInterestShort);
        t.putDouble("lat", latent);
        t.putIntArray("c", closes);
        return t;
    }

    public static MarketSeries load(CompoundTag t) {
        if (t == null) return null;
        MarketSeries s = new MarketSeries(t.getString("id"));
        s.lastPrice = t.getInt("last");
        s.count = Math.min(MarketConfig.HISTORY_LEN, t.getInt("cnt"));
        s.writeIdx = t.getInt("w") % MarketConfig.HISTORY_LEN;
        s.openInterestLong = t.getInt("ol");
        s.openInterestShort = t.getInt("os");
        s.latent = t.getDouble("lat");
        int[] arr = t.getIntArray("c");
        System.arraycopy(arr, 0, s.closes, 0, Math.min(arr.length, MarketConfig.HISTORY_LEN));
        return s;
    }

    public void writeNet(FriendlyByteBuf buf) {
        buf.writeUtf(itemId, 128);
        buf.writeVarInt(lastPrice);
        buf.writeVarInt(changeFromPrev());
        buf.writeVarInt(openInterestLong);
        buf.writeVarInt(openInterestShort);
        int[] o = orderedCloses();
        buf.writeVarInt(o.length);
        for (int v : o) buf.writeVarInt(v);
    }

    public static TickerView readNet(FriendlyByteBuf buf) {
        String id = buf.readUtf(128);
        int last = buf.readVarInt();
        int ch = buf.readVarInt();
        int ol = buf.readVarInt();
        int os = buf.readVarInt();
        int n = buf.readVarInt();
        int[] hist = new int[n];
        for (int i = 0; i < n; i++) hist[i] = buf.readVarInt();
        return new TickerView(id, CommodityIds.displayName(id), last, ch, ol, os, hist);
    }

    public record TickerView(String itemId, String name, int price, int change, int oiLong, int oiShort, int[] history) {}
}
