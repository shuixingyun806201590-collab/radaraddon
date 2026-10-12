package com.yourname.radaraddon.debug;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.UUID;

/** 主世界 SavedData：存档级遥测 UUID，防 world.uuid 文件丢失。 */
public final class WorldTelemetryId extends SavedData {

	public static final String NAME = "radaraddon_world_telem";

	private UUID id;

	public WorldTelemetryId() {
		this.id = UUID.randomUUID();
		setDirty();
	}

	public UUID id() {
		return id;
	}

	public void setId(UUID id) {
		if (id == null) return;
		if (!id.equals(this.id)) {
			this.id = id;
			setDirty();
		}
	}

	public static WorldTelemetryId get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(
				WorldTelemetryId::load, WorldTelemetryId::new, NAME);
	}

	public static WorldTelemetryId load(CompoundTag tag) {
		WorldTelemetryId d = new WorldTelemetryId();
		if (tag.hasUUID("id")) {
			d.id = tag.getUUID("id");
		}
		return d;
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		if (id != null) {
			tag.putUUID("id", id);
		}
		return tag;
	}
}
