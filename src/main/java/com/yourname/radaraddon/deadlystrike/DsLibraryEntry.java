package com.yourname.radaraddon.deadlystrike;

import net.minecraft.nbt.CompoundTag;

/**
 * 命名作战程序。顶层类，禁止做成内部 record。
 */
public final class DsLibraryEntry implements DsNamedRow {

	public static final int SRC_SAVED = 0;
	public static final int SRC_LIVE = 1;
	public static final int SRC_TAOV = 2;
	public static final int SRC_LOCAL = 3;
	public static final int SRC_GROUP = 4;

	public String name = "";
	public boolean bomber;
	public boolean air = true;
	public long time;
	public boolean local;
	public String note = "";
	public int source;
	public long shipId;
	public DsGraphProgram program;
	public DsEngagePolicy policy = DsEngagePolicy.fromDifficulty(2);

	public CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putString("name", name == null ? "" : name);
		tag.putBoolean("bomber", bomber);
		tag.putBoolean("air", air);
		tag.putLong("time", time);
		tag.putString("note", note == null ? "" : note);
		if (program != null) {
			tag.put("prog", program.save());
		}
		if (policy != null) {
			tag.put("pol", policy.save());
		}
		return tag;
	}

	public static DsLibraryEntry load(CompoundTag tag) {
		DsLibraryEntry e = new DsLibraryEntry();
		if (tag == null) {
			return e;
		}
		e.name = tag.getString("name");
		e.bomber = tag.getBoolean("bomber");
		e.air = !tag.contains("air") || tag.getBoolean("air");
		e.time = tag.getLong("time");
		e.note = tag.getString("note");
		e.program = tag.contains("prog") ? DsGraphProgram.load(tag.getCompound("prog")) : DsGraphProgram.starter();
		e.policy = tag.contains("pol") ? DsEngagePolicy.load(tag.getCompound("pol")) : DsEngagePolicy.fromDifficulty(2);
		if (e.program != null && DsGraphProgram.looksLikeBomber(e.program)) {
			e.bomber = true;
		}
		return e;
	}

	public DsLibraryEntry copyMeta() {
		DsLibraryEntry e = new DsLibraryEntry();
		e.name = name;
		e.bomber = bomber;
		e.air = air;
		e.time = time;
		e.local = local;
		e.note = note;
		e.source = source;
		e.shipId = shipId;
		return e;
	}

	public String sourceLabel() {
		if (source == SRC_LIVE) {
			return note != null && !note.isBlank() ? note : "在场";
		}
		if (source == SRC_TAOV) {
			return "TAOV池";
		}
		if (source == SRC_LOCAL || local) {
			return "本地";
		}
		if (source == SRC_GROUP) {
			return "积木群";
		}
		return "已存";
	}

	public String kindLabel() {
		if (source == SRC_GROUP) {
			return "积木群";
		}
		if (bomber) {
			return "轰炸机";
		}
		return air ? "战斗机" : "水面";
	}

	@Override
	public String dsName() {
		return name;
	}

	@Override
	public int dsSource() {
		return source;
	}

	@Override
	public void dsMarkLocal() {
		source = SRC_LOCAL;
		local = true;
	}
}
