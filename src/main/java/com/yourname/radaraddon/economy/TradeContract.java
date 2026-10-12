package com.yourname.radaraddon.economy;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 轻合同：侦察 / 交货 */
public final class TradeContract {

    public enum Kind { SCOUT, DELIVERY }

    public final UUID id;
    public final Kind kind;
    public final String itemId;
    public final UUID buyHarborId;
    public final UUID sellHarborId;
    public final long createdAtMs;
    public final int bonusCheque;
    public boolean completed;
    public boolean claimed;

    public TradeContract(UUID id, Kind kind, String itemId, UUID buyHarborId, UUID sellHarborId,
                         long createdAtMs, int bonusCheque, boolean completed, boolean claimed) {
        this.id = id;
        this.kind = kind;
        this.itemId = itemId;
        this.buyHarborId = buyHarborId;
        this.sellHarborId = sellHarborId;
        this.createdAtMs = createdAtMs;
        this.bonusCheque = bonusCheque;
        this.completed = completed;
        this.claimed = claimed;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putString("kind", kind.name());
        t.putString("item", itemId == null ? "" : itemId);
        if (buyHarborId != null) t.putUUID("buy", buyHarborId);
        if (sellHarborId != null) t.putUUID("sell", sellHarborId);
        t.putLong("at", createdAtMs);
        t.putInt("bonus", bonusCheque);
        t.putBoolean("done", completed);
        t.putBoolean("claimed", claimed);
        return t;
    }

    public static TradeContract load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        Kind kind;
        try {
            kind = Kind.valueOf(t.getString("kind"));
        } catch (Exception e) {
            return null;
        }
        return new TradeContract(
                t.getUUID("id"),
                kind,
                t.getString("item"),
                t.hasUUID("buy") ? t.getUUID("buy") : null,
                t.hasUUID("sell") ? t.getUUID("sell") : null,
                t.getLong("at"),
                t.getInt("bonus"),
                t.getBoolean("done"),
                t.getBoolean("claimed")
        );
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(id);
        buf.writeEnum(kind);
        buf.writeUtf(itemId == null ? "" : itemId, 128);
        buf.writeBoolean(buyHarborId != null);
        if (buyHarborId != null) buf.writeUUID(buyHarborId);
        buf.writeBoolean(sellHarborId != null);
        if (sellHarborId != null) buf.writeUUID(sellHarborId);
        buf.writeLong(createdAtMs);
        buf.writeVarInt(bonusCheque);
        buf.writeBoolean(completed);
        buf.writeBoolean(claimed);
    }

    public static TradeContract read(FriendlyByteBuf buf) {
        UUID id = buf.readUUID();
        Kind kind = buf.readEnum(Kind.class);
        String item = buf.readUtf(128);
        UUID buy = buf.readBoolean() ? buf.readUUID() : null;
        UUID sell = buf.readBoolean() ? buf.readUUID() : null;
        long at = buf.readLong();
        int bonus = buf.readVarInt();
        boolean done = buf.readBoolean();
        boolean claimed = buf.readBoolean();
        return new TradeContract(id, kind, item, buy, sell, at, bonus, done, claimed);
    }

    public static ListTag saveList(List<TradeContract> list) {
        ListTag out = new ListTag();
        for (TradeContract c : list) out.add(c.save());
        return out;
    }

    public static List<TradeContract> loadList(ListTag tag) {
        List<TradeContract> out = new ArrayList<>();
        if (tag == null) return out;
        for (int i = 0; i < tag.size(); i++) {
            TradeContract c = load(tag.getCompound(i));
            if (c != null) out.add(c);
        }
        return out;
    }
}
