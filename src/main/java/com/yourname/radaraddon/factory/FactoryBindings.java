package com.yourname.radaraddon.factory;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Per-save defaults. A production job retains its own immutable copy of the address. */
final class FactoryBindings extends SavedData {
    private final Map<UUID, Address> ports = new HashMap<>();

    record Address(ResourceLocation dim, BlockPos pos, UUID id, String name) {
        static Address of(ServerLevel level, DispatchTerminalEntity port) {
            return new Address(level.dimension().location(), port.getBlockPos(), port.id(), port.name());
        }

        boolean matches(ServerLevel level, DispatchTerminalEntity port) {
            return dim.equals(level.dimension().location()) && pos.equals(port.getBlockPos()) && id.equals(port.id());
        }

        CompoundTag tag(boolean loaded) {
            CompoundTag tag = new CompoundTag();
            tag.putString("dim", dim.toString());
            tag.putLong("pos", pos.asLong());
            tag.putUUID("id", id);
            tag.putString("name", name);
            tag.putBoolean("loaded", loaded);
            return tag;
        }

        static Address read(CompoundTag tag) {
            if (tag == null || !tag.hasUUID("id") || !tag.contains("pos", Tag.TAG_LONG)) return null;
            ResourceLocation dim = ResourceLocation.tryParse(tag.getString("dim"));
            if (dim == null || !tag.getString("dim").equals(dim.toString())) return null;
            return new Address(dim, BlockPos.of(tag.getLong("pos")), tag.getUUID("id"), tag.getString("name"));
        }
    }

    static FactoryBindings get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FactoryBindings::read,
                FactoryBindings::new, "radaraddon_dispatch_defaults");
    }

    Address lookup(UUID owner) { return ports.get(owner); }

    void select(ServerLevel level, DispatchTerminalEntity port) {
        ports.put(port.owner(), Address.of(level, port));
        setDirty();
    }

    void forget(ServerLevel level, DispatchTerminalEntity port) {
        Address selected = ports.get(port.owner());
        if (selected == null || !selected.matches(level, port)) return;
        ports.remove(port.owner());
        setDirty();
    }

    @Override public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        ports.forEach((owner, address) -> {
            CompoundTag entry = address.tag(false);
            entry.putUUID("owner", owner);
            list.add(entry);
        });
        tag.put("ports", list);
        return tag;
    }

    private static FactoryBindings read(CompoundTag tag) {
        FactoryBindings result = new FactoryBindings();
        ListTag list = tag.getList("ports", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            Address address = Address.read(entry);
            if (entry.hasUUID("owner") && address != null) result.ports.put(entry.getUUID("owner"), address);
        }
        return result;
    }
}
