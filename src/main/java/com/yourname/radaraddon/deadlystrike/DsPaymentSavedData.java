package com.yourname.radaraddon.deadlystrike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Path;

/** World-saved workbench payments. Old files are imported once and never refunded from here. */
public final class DsPaymentSavedData extends SavedData {
	public static final String NAME = "radaraddon_ds_workbench_payments";
	public final DsPaymentBook book = new DsPaymentBook();
	private boolean migrated;
	private static DsPaymentSavedData memory;

	/** Drop the book used when no world storage is open, so the next world does not inherit it. */
	public static void forgetUnsaved() {
		memory = null;
	}

	private static DsPaymentSavedData held() {
		if (memory == null) memory = new DsPaymentSavedData();
		return memory;
	}

	public static DsPaymentSavedData get(MinecraftServer server) {
		if (server == null) return held();
		ServerLevel overworld;
		try {
			overworld = server.overworld();
		} catch (RuntimeException ex) {
			System.err.println("[DS payment] world " + ex.getClass().getName());
			return held();
		}
		if (overworld == null || overworld.getDataStorage() == null) return held();
		DsPaymentSavedData data = overworld.getDataStorage().computeIfAbsent(DsPaymentSavedData::load, DsPaymentSavedData::new, NAME);
		if (data.migrated) return data;
		try {
			Path root = server.getWorldPath(LevelResource.ROOT);
			DsPaymentFiles.importPayments(root.resolve("ds-ai-v2").resolve("payments"), data.book);
			data.migrated = true;
			data.setDirty();
		} catch (Exception ex) {
			System.err.println("[DS payment] import " + ex.getClass().getName());
			data.setDirty();
		}
		return data;
	}

	public static DsPaymentSavedData load(CompoundTag tag) {
		DsPaymentSavedData data = new DsPaymentSavedData();
		if (tag == null) return data;
		data.migrated = tag.getBoolean("migrated");
		ListTag list = tag.getList("rows", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag row = list.getCompound(i);
			DsPaymentRecord record = new DsPaymentRecord(row.getString("id"), row.getString("player"), row.getString("kind"));
			record.price = row.getInt("price");
			record.shipId = row.getLong("ship");
			record.oldShipId = row.getLong("old");
			record.phase = row.getString("phase");
			record.gameTime = row.getLong("time");
			record.note = row.getString("note");
			record.companions = row.getString("companions");
			record.hullHash = row.getString("hull");
			record.assetId = row.getString("asset");
			record.revision = row.getInt("rev");
			record.dimension = row.getString("dim");
			data.book.put(record);
		}
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		tag.putBoolean("migrated", migrated);
		ListTag list = new ListTag();
		for (DsPaymentRecord row : book.all()) {
			CompoundTag item = new CompoundTag();
			item.putString("id", row.requestId);
			item.putString("player", row.player);
			item.putString("kind", row.kind);
			item.putInt("price", row.price);
			item.putLong("ship", row.shipId);
			item.putLong("old", row.oldShipId);
			item.putString("phase", row.phase);
			item.putLong("time", row.gameTime);
			item.putString("note", row.note == null ? "" : row.note);
			item.putString("companions", row.companions == null ? "" : row.companions);
			item.putString("hull", row.hullHash == null ? "" : row.hullHash);
			item.putString("asset", row.assetId == null ? "" : row.assetId);
			item.putInt("rev", row.revision);
			item.putString("dim", row.dimension == null ? "" : row.dimension);
			list.add(item);
		}
		tag.put("rows", list);
		return tag;
	}
}
