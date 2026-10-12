package com.yourname.radaraddon.shipyard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 玩家船只设计局档案（名字 / 简介 / 介绍 + 舰船目录）。 */
public final class DesignBureau {

    public final UUID id;
    public UUID ownerId;
    public String ownerName = "";
    public String name = "设计局";
    public String tagline = "";
    public String intro = "";
    public long createdAtMs;
    public final List<DesignCatalogEntry> catalog = new ArrayList<>();

    public DesignBureau(UUID id, UUID ownerId, String ownerName) {
        this.id = id == null ? UUID.randomUUID() : id;
        this.ownerId = ownerId;
        this.ownerName = ownerName == null ? "?" : ownerName;
        this.createdAtMs = System.currentTimeMillis();
    }

    public DesignCatalogEntry find(UUID catalogId) {
        if (catalogId == null) return null;
        for (DesignCatalogEntry e : catalog) {
            if (e != null && catalogId.equals(e.id)) return e;
        }
        return null;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        if (ownerId != null) t.putUUID("owner", ownerId);
        t.putString("ownerName", ownerName == null ? "" : ownerName);
        t.putString("name", name == null ? "" : name);
        t.putString("tagline", tagline == null ? "" : tagline);
        t.putString("intro", intro == null ? "" : intro);
        t.putLong("at", createdAtMs);
        ListTag list = new ListTag();
        for (DesignCatalogEntry e : catalog) {
            if (e != null) list.add(e.save());
        }
        t.put("catalog", list);
        return t;
    }

    public static DesignBureau load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        UUID owner = t.hasUUID("owner") ? t.getUUID("owner") : new UUID(0, 0);
        DesignBureau b = new DesignBureau(t.getUUID("id"), owner, t.getString("ownerName"));
        b.name = t.getString("name");
        b.tagline = t.getString("tagline");
        b.intro = t.getString("intro");
        b.createdAtMs = t.getLong("at");
        ListTag list = t.getList("catalog", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            DesignCatalogEntry e = DesignCatalogEntry.load(list.getCompound(i));
            if (e != null) {
                e.bureauId = b.id;
                b.catalog.add(e);
            }
        }
        return b;
    }
}
