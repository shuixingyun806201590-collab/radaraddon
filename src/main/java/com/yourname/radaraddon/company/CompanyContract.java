package com.yourname.radaraddon.company;

import com.yourname.radaraddon.company.strike.StrikeContractData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 公司合同：货运 / 清剿 / 驻守 / 轰炸（STRIKE-1）。 */
public final class CompanyContract {

    /** 只在尾部追加：NBT 存名字，网络按序号。 */
    public enum Kind { CARGO, SWEEP, HOLD, BOMB }

    public final UUID id;
    public final Kind kind;
    public final long fromIsland;
    public final long toIsland;
    public final long islandKey;
    public final long factionId;
    public final String itemId;
    public final int count;
    public final int bonusCheque;
    public final int required;
    public final long createdAtMs;
    public final long expiresAtMs;
    public final String fromName;
    public final String toName;
    public final String islandName;
    public final boolean risk;

    public boolean completed;
    public boolean claimed;
    public boolean failed;
    public int progress;
    public int presenceTicks;
    /** STRIKE-1：轰炸合同状态（NBT 键 strike，旧档无此键为 null）。 */
    public StrikeContractData strike;

    public CompanyContract(UUID id, Kind kind, long fromIsland, long toIsland, long islandKey, long factionId,
                           String itemId, int count, int bonusCheque, int required,
                           long createdAtMs, long expiresAtMs,
                           String fromName, String toName, String islandName, boolean risk,
                           boolean completed, boolean claimed, boolean failed, int progress, int presenceTicks) {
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
        this.createdAtMs = createdAtMs;
        this.expiresAtMs = expiresAtMs;
        this.fromName = fromName == null ? "" : fromName;
        this.toName = toName == null ? "" : toName;
        this.islandName = islandName == null ? "" : islandName;
        this.risk = risk;
        this.completed = completed;
        this.claimed = claimed;
        this.failed = failed;
        this.progress = progress;
        this.presenceTicks = presenceTicks;
    }

    public boolean active() {
        return !completed && !claimed && !failed;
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
        t.putLong("at", createdAtMs);
        t.putLong("exp", expiresAtMs);
        t.putString("fn", fromName);
        t.putString("tn", toName);
        t.putString("in", islandName);
        t.putBoolean("risk", risk);
        t.putBoolean("done", completed);
        t.putBoolean("claimed", claimed);
        t.putBoolean("fail", failed);
        t.putInt("prog", progress);
        t.putInt("pres", presenceTicks);
        if (strike != null) t.put("strike", strike.save());
        return t;
    }

    public static CompanyContract load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        Kind kind;
        try {
            kind = Kind.valueOf(t.getString("kind"));
        } catch (Exception e) {
            return null;
        }
        CompanyContract c = new CompanyContract(
                t.getUUID("id"), kind, t.getLong("from"), t.getLong("to"), t.getLong("island"), t.getLong("fac"),
                t.getString("item"), t.getInt("count"), t.getInt("bonus"), t.getInt("req"),
                t.getLong("at"), t.getLong("exp"),
                t.getString("fn"), t.getString("tn"), t.getString("in"), t.getBoolean("risk"),
                t.getBoolean("done"), t.getBoolean("claimed"), t.getBoolean("fail"),
                t.getInt("prog"), t.getInt("pres"));
        if (t.contains("strike")) c.strike = StrikeContractData.load(t.getCompound("strike"));
        return c;
    }

    public void write(FriendlyByteBuf buf) {
        write(buf, true);
    }

    /** @param withPhoto 轰炸合同是否带照片字节（轻量同步不带）。 */
    public void write(FriendlyByteBuf buf, boolean withPhoto) {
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
        buf.writeLong(createdAtMs);
        buf.writeLong(expiresAtMs);
        buf.writeUtf(fromName, 80);
        buf.writeUtf(toName, 80);
        buf.writeUtf(islandName, 80);
        buf.writeBoolean(risk);
        buf.writeBoolean(completed);
        buf.writeBoolean(claimed);
        buf.writeBoolean(failed);
        buf.writeVarInt(progress);
        buf.writeVarInt(presenceTicks);
        buf.writeBoolean(strike != null);
        if (strike != null) strike.write(buf, withPhoto);
    }

    public static CompanyContract read(FriendlyByteBuf buf) {
        CompanyContract c = new CompanyContract(
                buf.readUUID(), buf.readEnum(Kind.class), buf.readLong(), buf.readLong(), buf.readLong(), buf.readLong(),
                buf.readUtf(128), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readLong(), buf.readLong(),
                buf.readUtf(80), buf.readUtf(80), buf.readUtf(80), buf.readBoolean(),
                buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                buf.readVarInt(), buf.readVarInt());
        if (buf.readBoolean()) c.strike = StrikeContractData.read(buf);
        return c;
    }

    public static ListTag saveList(List<CompanyContract> list) {
        ListTag out = new ListTag();
        if (list == null) return out;
        for (CompanyContract c : list) out.add(c.save());
        return out;
    }

    public static List<CompanyContract> loadList(ListTag tag) {
        List<CompanyContract> out = new ArrayList<>();
        if (tag == null) return out;
        for (int i = 0; i < tag.size(); i++) {
            CompanyContract c = load(tag.getCompound(i));
            if (c != null) out.add(c);
        }
        return out;
    }
}
