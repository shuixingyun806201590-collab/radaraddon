package com.yourname.radaraddon.ops;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/** 运维刷怪加速 / 清扫阈值，挂主世界 SavedData。 */
public final class ServerOpsSavedData extends SavedData {

	public static final String NAME = "radaraddon_server_ops";
	public static final int BIN_CAP = 128;

	/** 仅允许 ≥100：100=原版间隔，200=两倍尝试频率 */
	public int aiSpawnBoost = 100;
	public int vanillaSpawnPercent = 100;
	public boolean autoClearItems = false;
	public boolean autoClearMobs = false;
	/** &lt;1 时启动会关掉自动清扫（旧档一次性迁移） */
	public int vsphysAutoRev = 0;
	public int itemMaxAgeTicks = 2400;
	/** 刚掉落的保护时间：短于此不进清扫。 */
	public int itemMinAgeTicks = 400;
	public int itemChunkCap = 48;
	public int itemWorldCap = 200;
	public int mobWorldCap = 80;
	/** 刚刷出的实体保护时间。 */
	public int mobMinAgeTicks = 600;
	public int sweepIntervalTicks = 2400;
	public int hotScanIntervalTicks = 100;
	/** 击沉 AI 船后在海底留残骸。缺省开。 */
	public boolean aiWreckEnabled = true;
	/** /radarsight mode echo 总闸。缺省开。关了只停透视回波，不关搜索。 */
	public boolean echoSightEnabled = true;
	public final List<String> mobFilters = new ArrayList<>();
	public final List<RecycleSweepItem> sweepItems = new ArrayList<>();
	public long lastSweepAtMs;

	public static ServerOpsSavedData get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(
				ServerOpsSavedData::load, ServerOpsSavedData::new, NAME);
	}

	public static ServerOpsSavedData get(ServerLevel level) {
		return get(level.getServer());
	}

	public static ServerOpsSavedData load(CompoundTag tag) {
		ServerOpsSavedData d = new ServerOpsSavedData();
		if (tag.contains("aiSpawnBoost")) {
			d.aiSpawnBoost = clampBoost(tag.getInt("aiSpawnBoost"));
		} else if (tag.contains("aiSpawnPercent")) {
			d.aiSpawnBoost = Math.max(100, tag.getInt("aiSpawnPercent"));
		}
		d.vanillaSpawnPercent = clampPct(tag.getInt("vanillaSpawnPercent"));
		if (!tag.contains("vanillaSpawnPercent")) d.vanillaSpawnPercent = 100;
		if (tag.contains("autoClearItems")) d.autoClearItems = tag.getBoolean("autoClearItems");
		if (tag.contains("autoClearMobs")) d.autoClearMobs = tag.getBoolean("autoClearMobs");
		if (tag.contains("vsphysAutoRev")) d.vsphysAutoRev = tag.getInt("vsphysAutoRev");
		if (tag.contains("itemMaxAgeTicks")) d.itemMaxAgeTicks = Math.max(200, tag.getInt("itemMaxAgeTicks"));
		if (tag.contains("itemMinAgeTicks")) d.itemMinAgeTicks = Math.max(40, tag.getInt("itemMinAgeTicks"));
		if (tag.contains("itemChunkCap")) d.itemChunkCap = Math.max(8, tag.getInt("itemChunkCap"));
		if (tag.contains("itemWorldCap")) d.itemWorldCap = Math.max(16, tag.getInt("itemWorldCap"));
		if (tag.contains("mobWorldCap")) d.mobWorldCap = Math.max(8, tag.getInt("mobWorldCap"));
		if (tag.contains("mobMinAgeTicks")) d.mobMinAgeTicks = Math.max(40, tag.getInt("mobMinAgeTicks"));
		if (tag.contains("sweepIntervalTicks")) d.sweepIntervalTicks = Math.max(200, tag.getInt("sweepIntervalTicks"));
		if (tag.contains("hotScanIntervalTicks")) d.hotScanIntervalTicks = Math.max(40, tag.getInt("hotScanIntervalTicks"));
		if (tag.contains("aiWreckEnabled")) d.aiWreckEnabled = tag.getBoolean("aiWreckEnabled");
		if (tag.contains("echoSightEnabled")) d.echoSightEnabled = tag.getBoolean("echoSightEnabled");
		d.lastSweepAtMs = tag.getLong("lastSweepAtMs");
		ListTag filters = tag.getList("mobFilters", Tag.TAG_STRING);
		for (int i = 0; i < filters.size(); i++) {
			String s = filters.getString(i).trim();
			if (!s.isEmpty() && d.mobFilters.size() < 24) d.mobFilters.add(s);
		}
		ListTag items = tag.getList("sweepItems", Tag.TAG_COMPOUND);
		long now = System.currentTimeMillis();
		for (int i = 0; i < items.size() && d.sweepItems.size() < BIN_CAP; i++) {
			RecycleSweepItem it = RecycleSweepItem.load(items.getCompound(i));
			if (it != null && !it.expired(now)) d.sweepItems.add(it);
		}
		return d;
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		tag.putInt("aiSpawnBoost", aiSpawnBoost);
		tag.putInt("vanillaSpawnPercent", vanillaSpawnPercent);
		tag.putBoolean("autoClearItems", autoClearItems);
		tag.putBoolean("autoClearMobs", autoClearMobs);
		tag.putInt("vsphysAutoRev", vsphysAutoRev);
		tag.putInt("itemMaxAgeTicks", itemMaxAgeTicks);
		tag.putInt("itemMinAgeTicks", itemMinAgeTicks);
		tag.putInt("itemChunkCap", itemChunkCap);
		tag.putInt("itemWorldCap", itemWorldCap);
		tag.putInt("mobWorldCap", mobWorldCap);
		tag.putInt("mobMinAgeTicks", mobMinAgeTicks);
		tag.putInt("sweepIntervalTicks", sweepIntervalTicks);
		tag.putInt("hotScanIntervalTicks", hotScanIntervalTicks);
		tag.putBoolean("aiWreckEnabled", aiWreckEnabled);
		tag.putBoolean("echoSightEnabled", echoSightEnabled);
		tag.putLong("lastSweepAtMs", lastSweepAtMs);
		ListTag filters = new ListTag();
		for (String s : mobFilters) filters.add(StringTag.valueOf(s));
		tag.put("mobFilters", filters);
		ListTag items = new ListTag();
		for (RecycleSweepItem it : sweepItems) items.add(it.save());
		tag.put("sweepItems", items);
		return tag;
	}

	public int pruneSweepItems(long now) {
		int before = sweepItems.size();
		sweepItems.removeIf(it -> it.expired(now));
		return before - sweepItems.size();
	}

	public RecycleSweepItem findSweep(UUID id) {
		if (id == null) return null;
		for (RecycleSweepItem it : sweepItems) {
			if (it.id.equals(id)) return it;
		}
		return null;
	}

	public boolean removeSweep(UUID id) {
		Iterator<RecycleSweepItem> it = sweepItems.iterator();
		while (it.hasNext()) {
			if (it.next().id.equals(id)) {
				it.remove();
				setDirty();
				return true;
			}
		}
		return false;
	}

	static int clampBoost(int v) {
		if (v < 100) return 100;
		if (v > 400) return 400;
		return v;
	}

	static int clampPct(int v) {
		if (v < 0) return 0;
		if (v > 100) return 100;
		return v;
	}
}
