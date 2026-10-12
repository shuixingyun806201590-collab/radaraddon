package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 设计局目录中的一型船：已有船即时出库，或蓝图下单后建造 CD。 */
public final class DesignCatalogEntry {

    public static final byte KIND_INSTANT = 0;
    public static final byte KIND_BUILD = 1;

    public final UUID id;
    public UUID bureauId;
    public UUID ownerId;
    public String displayName = "舰船";
    public byte kind = KIND_BUILD;
    public int price;
    public long buildCdMs;
    public int sortOrder;
    public boolean freeUnlock;
    public String manual = "";
    public final List<UUID> prereqIds = new ArrayList<>();
    public AircraftBlueprint blueprint;
    public long createdAtMs;

    public DesignCatalogEntry(UUID id, UUID bureauId, UUID ownerId, String displayName) {
        this.id = id == null ? UUID.randomUUID() : id;
        this.bureauId = bureauId;
        this.ownerId = ownerId;
        this.displayName = displayName == null || displayName.isBlank() ? "舰船" : displayName;
        this.createdAtMs = System.currentTimeMillis();
    }

    public boolean instant() {
        return kind == KIND_INSTANT || buildCdMs <= 0;
    }

    public int blocks() {
        return blueprint == null ? 0 : blueprint.blockCount;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        if (bureauId != null) t.putUUID("bureau", bureauId);
        if (ownerId != null) t.putUUID("owner", ownerId);
        t.putString("name", displayName == null ? "" : displayName);
        t.putByte("kind", kind);
        t.putInt("price", price);
        t.putLong("cd", buildCdMs);
        t.putInt("ord", sortOrder);
        t.putBoolean("free", freeUnlock);
        t.putString("manual", manual == null ? "" : manual);
        t.putLong("at", createdAtMs);
        ListTag pre = new ListTag();
        for (UUID u : prereqIds) {
            if (u == null) continue;
            CompoundTag c = new CompoundTag();
            c.putUUID("id", u);
            pre.add(c);
        }
        t.put("pre", pre);
        if (blueprint != null) t.put("bp", blueprint.save());
        return t;
    }

    public static DesignCatalogEntry load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        UUID bureau = t.hasUUID("bureau") ? t.getUUID("bureau") : null;
        UUID owner = t.hasUUID("owner") ? t.getUUID("owner") : null;
        DesignCatalogEntry e = new DesignCatalogEntry(t.getUUID("id"), bureau, owner, t.getString("name"));
        e.kind = t.getByte("kind");
        e.price = t.getInt("price");
        e.buildCdMs = t.getLong("cd");
        e.sortOrder = t.getInt("ord");
        e.freeUnlock = t.getBoolean("free");
        e.manual = t.getString("manual");
        e.createdAtMs = t.getLong("at");
        ListTag pre = t.getList("pre", Tag.TAG_COMPOUND);
        for (int i = 0; i < pre.size(); i++) {
            CompoundTag c = pre.getCompound(i);
            if (c.hasUUID("id")) e.prereqIds.add(c.getUUID("id"));
        }
        if (t.contains("bp", Tag.TAG_COMPOUND)) {
            e.blueprint = AircraftBlueprint.load(t.getCompound("bp"));
        }
        return e;
    }
}
