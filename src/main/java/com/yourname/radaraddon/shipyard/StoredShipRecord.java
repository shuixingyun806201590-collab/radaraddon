package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 玩家保管库中的一艘完整船 */
public final class StoredShipRecord {

    public final UUID storageId;
    public UUID ownerId;
    public String displayName;
    public AircraftBlueprint blueprint;
    public long storedAtMs;
    public boolean listed; // 是否在市场上架

    public StoredShipRecord(UUID storageId, UUID ownerId, String displayName, AircraftBlueprint bp) {
        this.storageId = storageId == null ? UUID.randomUUID() : storageId;
        this.ownerId = ownerId;
        this.displayName = displayName == null ? "Ship" : displayName;
        this.blueprint = bp;
        this.storedAtMs = System.currentTimeMillis();
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", storageId);
        t.putUUID("owner", ownerId);
        t.putString("name", displayName);
        t.putLong("at", storedAtMs);
        t.putBoolean("listed", listed);
        if (blueprint != null) t.put("bp", blueprint.save());
        return t;
    }

    public static StoredShipRecord load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        AircraftBlueprint bp = t.contains("bp", Tag.TAG_COMPOUND)
                ? AircraftBlueprint.load(t.getCompound("bp")) : null;
        if (bp == null) return null;
        StoredShipRecord r = new StoredShipRecord(t.getUUID("id"),
                t.hasUUID("owner") ? t.getUUID("owner") : new UUID(0, 0),
                t.getString("name"), bp);
        r.storedAtMs = t.getLong("at");
        r.listed = t.getBoolean("listed");
        return r;
    }

    public CompoundTag saveMeta() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", storageId);
        t.putUUID("owner", ownerId);
        t.putString("name", displayName);
        t.putLong("at", storedAtMs);
        t.putBoolean("listed", listed);
        if (blueprint != null) {
            t.putInt("blocks", blueprint.blockCount);
            t.put("meta", blueprint.saveMeta());
        }
        return t;
    }
}
