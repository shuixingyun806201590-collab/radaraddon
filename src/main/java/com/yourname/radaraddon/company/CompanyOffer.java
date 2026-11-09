package com.yourname.radaraddon.company;

import com.yourname.radaraddon.company.strike.StrikeTarget;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 当日可接合同（存在公司档案里，换日后刷新）。 */
public final class CompanyOffer {

    public final UUID id;
    public final CompanyContract.Kind kind;
    public final long fromIsland;
    public final long toIsland;
    public final long islandKey;
    public final long factionId;
    public final String itemId;
    public final int count;
    public final int bonusCheque;
    public final int required;
    public final int holdSec;
    public final String fromName;
    public final String toName;
    public final String islandName;
    public final boolean risk;
    /** STRIKE-1：轰炸目标（NBT 键 strike，旧档无此键为 null）。 */
    public StrikeTarget strike;

    public CompanyOffer(UUID id, CompanyContract.Kind kind, long fromIsland, long toIsland, long islandKey, long factionId,
                        String itemId, int count, int bonusCheque, int required, int holdSec,
                        String fromName, String toName, String islandName, boolean risk) {
        this.id = id;
        this.kind = kind;
        this.fromIsland = fromIsland;
        this.toIsland = toIsland;
        this.islandKey = islandKey;
        this.factionId = factionId;
        this.itemId = itemId == null ? "" : itemId;
        this.count = count;
        this.bonusCheque = bonusCheque;
        this.required = required;
        this.holdSec = holdSec;
        this.fromName = fromName == null ? "" : fromName;
        this.toName = toName == null ? "" : toName;
        this.islandName = islandName == null ? "" : islandName;
        this.risk = risk;
    }

    public String key() {
        return kind.name() + "|" + fromIsland + "|" + toIsland + "|" + islandKey + "|" + itemId;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putString("kind", kind.name());
        t.putLong("from", fromIsland);
        t.putLong("to", toIsland);
        t.putLong("island", islandKey);
        t.putLong("fac", factionId);
        t.putString("item", itemId);
        t.putInt("count", count);
        t.putInt("bonus", bonusCheque);
        t.putInt("req", required);
        t.putInt("hold", holdSec);
        t.putString("fn", fromName);
        t.putString("tn", toName);
        t.putString("in", islandName);
        t.putBoolean("risk", risk);
        if (strike != null) t.put("strike", strike.save());
        return t;
    }

    public static CompanyOffer load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        CompanyContract.Kind kind;
        try {
            kind = CompanyContract.Kind.valueOf(t.getString("kind"));
        } catch (Exception e) {
            return null;
        }
        CompanyOffer o = new CompanyOffer(
                t.getUUID("id"), kind, t.getLong("from"), t.getLong("to"), t.getLong("island"), t.getLong("fac"),
                t.getString("item"), t.getInt("count"), t.getInt("bonus"), t.getInt("req"), t.getInt("hold"),
                t.getString("fn"), t.getString("tn"), t.getString("in"), t.getBoolean("risk"));
        if (t.contains("strike")) o.strike = StrikeTarget.load(t.getCompound("strike"));
        if (o.kind == CompanyContract.Kind.BOMB && o.strike == null) return null;   // 坏轰炸单丢弃，换日重刷
        return o;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(id);
        buf.writeEnum(kind);
        buf.writeLong(fromIsland);
        buf.writeLong(toIsland);
        buf.writeLong(islandKey);
        buf.writeLong(factionId);
        buf.writeUtf(itemId, 128);
        buf.writeVarInt(count);
        buf.writeVarInt(bonusCheque);
        buf.writeVarInt(required);
        buf.writeVarInt(holdSec);
        buf.writeUtf(fromName, 80);
        buf.writeUtf(toName, 80);
        buf.writeUtf(islandName, 80);
        buf.writeBoolean(risk);
        buf.writeBoolean(strike != null);
        if (strike != null) strike.write(buf);
    }

    public static CompanyOffer read(FriendlyByteBuf buf) {
        CompanyOffer o = new CompanyOffer(
                buf.readUUID(), buf.readEnum(CompanyContract.Kind.class),
                buf.readLong(), buf.readLong(), buf.readLong(), buf.readLong(),
                buf.readUtf(128), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readUtf(80), buf.readUtf(80), buf.readUtf(80), buf.readBoolean());
        if (buf.readBoolean()) o.strike = StrikeTarget.read(buf);
        return o;
    }

    public static ListTag saveList(List<CompanyOffer> list) {
        ListTag out = new ListTag();
        if (list == null) return out;
        for (CompanyOffer o : list) out.add(o.save());
        return out;
    }

    public static List<CompanyOffer> loadList(ListTag tag) {
        List<CompanyOffer> out = new ArrayList<>();
        if (tag == null) return out;
        for (int i = 0; i < tag.size(); i++) {
            CompanyOffer o = load(tag.getCompound(i));
            if (o != null) out.add(o);
        }
        return out;
    }
}
