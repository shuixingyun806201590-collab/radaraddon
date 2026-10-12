package com.yourname.radaraddon.economy;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 已登记港湾采样点 */
public final class HarborSample {

    public final UUID id;
    public String name;
    public ResourceKey<Level> dim;
    public BlockPos pos;
    public long registeredAtMs;
    /** 登记者；旧档无主时为 null（仅 OP 可改/删） */
    public UUID ownerId;

    public HarborSample(UUID id, String name, ResourceKey<Level> dim, BlockPos pos, long registeredAtMs) {
        this(id, name, dim, pos, registeredAtMs, null);
    }

    public HarborSample(UUID id, String name, ResourceKey<Level> dim, BlockPos pos, long registeredAtMs, UUID ownerId) {
        this.id = id;
        this.name = name == null ? "港湾" : name;
        this.dim = dim;
        this.pos = pos.immutable();
        this.registeredAtMs = registeredAtMs;
        this.ownerId = ownerId;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putString("name", name);
        t.putString("dim", dim.location().toString());
        t.putLong("pos", pos.asLong());
        t.putLong("at", registeredAtMs);
        if (ownerId != null) t.putUUID("owner", ownerId);
        return t;
    }

    public static HarborSample load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        ResourceLocation dimLoc = ResourceLocation.tryParse(t.getString("dim"));
        if (dimLoc == null) dimLoc = Level.OVERWORLD.location();
        ResourceKey<Level> dim = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dimLoc);
        UUID owner = t.hasUUID("owner") ? t.getUUID("owner") : null;
        return new HarborSample(
                t.getUUID("id"),
                t.getString("name"),
                dim,
                BlockPos.of(t.getLong("pos")),
                t.getLong("at"),
                owner
        );
    }

    public static ListTag saveList(List<HarborSample> list) {
        ListTag out = new ListTag();
        for (HarborSample h : list) out.add(h.save());
        return out;
    }

    public static List<HarborSample> loadList(ListTag tag) {
        List<HarborSample> out = new ArrayList<>();
        if (tag == null) return out;
        for (int i = 0; i < tag.size(); i++) {
            HarborSample h = load(tag.getCompound(i));
            if (h != null) out.add(h);
        }
        return out;
    }
}
