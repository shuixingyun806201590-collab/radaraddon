package com.yourname.radaraddon.aam;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 无 BE 的混合挂架：用船坞格坐标记住冷发射设置。 */
public final class RackTuneStorage extends SavedData {

	public static final String KEY = "radaraddon_rack_tune";

	private final Map<Long, AamRackSettings.Data> map = new ConcurrentHashMap<>();
	private final Map<Long, String> calls = new ConcurrentHashMap<>();

	public RackTuneStorage() {}

	public static RackTuneStorage get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(RackTuneStorage::load, RackTuneStorage::new, KEY);
	}

	public AamRackSettings.Data get(BlockPos pos) {
		if (pos == null) return null;
		return map.get(pos.asLong());
	}

	public void put(BlockPos pos, AamRackSettings.Data data) {
		if (pos == null || data == null) return;
		map.put(pos.asLong(), data.sanitized());
		setDirty();
	}

	public String callOf(BlockPos pos) {
		if (pos == null) return "";
		String s = calls.get(pos.asLong());
		return s == null ? "" : s;
	}

	public void putCall(BlockPos pos, String call) {
		if (pos == null) return;
		String s = AamRackSettings.sanitizeCall(call);
		if (s.isEmpty()) calls.remove(pos.asLong());
		else calls.put(pos.asLong(), s);
		setDirty();
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		ListTag list = new ListTag();
		for (Map.Entry<Long, AamRackSettings.Data> e : map.entrySet()) {
			CompoundTag row = new CompoundTag();
			row.putLong("P", e.getKey());
			AamRackSettings.Data d = e.getValue();
			row.putInt("I", d.igniteTicks());
			row.putFloat("Y", d.pitchDeg());
			row.putInt("F", d.fuseTicks());
			row.putInt("A", d.scatterAgl());
			row.putInt("U", d.uncageTicks());
			row.putFloat("V", d.finalFovDeg());
			String call = calls.get(e.getKey());
			if (call != null && !call.isEmpty()) row.putString("N", call);
			list.add(row);
		}
		tag.put("T", list);
		return tag;
	}

	public static RackTuneStorage load(CompoundTag tag) {
		RackTuneStorage s = new RackTuneStorage();
		ListTag list = tag.getList("T", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag row = list.getCompound(i);
			s.map.put(row.getLong("P"), new AamRackSettings.Data(
					row.getInt("I"), row.getFloat("Y"), row.getInt("F"),
					row.contains("A") ? row.getInt("A") : com.yourname.radaraddon.minefield.GhostMineServer.AGL_DEFAULT,
					row.contains("U") ? row.getInt("U") : AamRackSettings.UNCAGE_DEFAULT,
					row.contains("V") ? row.getFloat("V") : AamRackSettings.FINAL_FOV_DEFAULT).sanitized());
			if (row.contains("N")) {
				String call = AamRackSettings.sanitizeCall(row.getString("N"));
				if (!call.isEmpty()) s.calls.put(row.getLong("P"), call);
			}
		}
		return s;
	}
}
