package com.yourname.radaraddon.strike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 主世界一份：同时最多 {@link StrikeZoneOps#MAX_ZONES} 个炸战区。 */
public final class StrikeZoneSavedData extends SavedData {

	public static final String NAME = "radaraddon_strike_zone";

	/** vsphys 总闸；缺 NBT=关，默认不自动刷圈。 */
	public boolean enabled;
	public long nextSpawnTick;
	public int gen;
	/** >0 时新圈与现圈用指令血量。0=默认 50。收益另按开服日历天算，不跟血量绑。 */
	public float hpOverride;
	/** 开服日历天起点（毫秒）。缺省=第一次读档时刻，当天算第 1 天。 */
	public long seasonStartMs;
	/** 玩家第一次进过主世界的时刻，用来算「玩了几天」。 */
	public final Map<UUID, Long> firstSeenMs = new HashMap<>();
	public final List<StrikeZoneState> zones = new ArrayList<>();

	public static StrikeZoneSavedData get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(StrikeZoneSavedData::load, StrikeZoneSavedData::new, NAME);
	}

	public static StrikeZoneSavedData load(CompoundTag tag) {
		StrikeZoneSavedData d = new StrikeZoneSavedData();
		d.enabled = tag.contains("EN") && tag.getBoolean("EN");
		d.nextSpawnTick = tag.getLong("NST");
		d.gen = tag.getInt("G");
		d.hpOverride = tag.contains("HP0") ? tag.getFloat("HP0") : 0f;
		d.seasonStartMs = tag.contains("SS") ? tag.getLong("SS") : 0L;
		if (tag.contains("FS", Tag.TAG_LIST)) {
			ListTag seen = tag.getList("FS", Tag.TAG_COMPOUND);
			for (int i = 0; i < seen.size(); i++) {
				CompoundTag row = seen.getCompound(i);
				try {
					d.firstSeenMs.put(row.getUUID("U"), row.getLong("T"));
				} catch (Throwable ignored) {}
			}
		}
		if (tag.contains("ZONES", Tag.TAG_LIST)) {
			ListTag list = tag.getList("ZONES", Tag.TAG_COMPOUND);
			int standalone = 0;
			for (int i = 0; i < list.size(); i++) {
				try {
					StrikeZoneState z = StrikeZoneState.load(list.getCompound(i));
					if (!z.campaign() && standalone++ >= StrikeZoneOps.MAX_ZONES) continue;
					if (z.campaign() && d.zones.stream().anyMatch(o -> o.campaignNode == z.campaignNode)) continue;
					d.zones.add(z);
				} catch (Throwable ignored) {}
			}
		} else if (tag.getBoolean("A")) {
			StrikeZoneState z = new StrikeZoneState();
			z.id = Math.max(1, d.gen);
			z.x = tag.getDouble("X");
			z.z = tag.getDouble("Z");
			z.y = tag.contains("Y") ? tag.getInt("Y") : 64;
			z.radius = tag.contains("R") ? tag.getFloat("R") : StrikeZoneOps.RADIUS_MIN;
			z.hp = tag.getFloat("HP");
			z.maxHp = tag.contains("MHP") ? tag.getFloat("MHP") : StrikeZoneOps.MAX_HP;
			z.startTick = tag.getLong("ST");
			z.lastDamageTick = z.startTick;
			ListTag dmg = tag.getList("D", Tag.TAG_COMPOUND);
			for (int i = 0; i < dmg.size(); i++) {
				CompoundTag row = dmg.getCompound(i);
				try {
					z.damage.put(row.getUUID("U"), row.getFloat("V"));
				} catch (Throwable ignored) {}
			}
			if (tag.contains("I")) {
				for (long id : tag.getLongArray("I")) {
					z.interceptIds.add(id);
				}
			}
			d.zones.add(z);
		}
		return d;
	}

	@Override
	public CompoundTag save(CompoundTag tag) {
		tag.putBoolean("EN", enabled);
		tag.putLong("NST", nextSpawnTick);
		tag.putInt("G", gen);
		tag.putFloat("HP0", hpOverride);
		tag.putLong("SS", seasonStartMs);
		ListTag seen = new ListTag();
		for (Map.Entry<UUID, Long> e : firstSeenMs.entrySet()) {
			if (e == null || e.getKey() == null || e.getValue() == null) continue;
			CompoundTag row = new CompoundTag();
			row.putUUID("U", e.getKey());
			row.putLong("T", e.getValue());
			seen.add(row);
		}
		tag.put("FS", seen);
		ListTag list = new ListTag();
		for (StrikeZoneState z : zones) {
			if (z != null) list.add(z.save());
		}
		tag.put("ZONES", list);
		return tag;
	}

	public List<StrikeZoneSnap> snaps(long gameTime) {
		List<StrikeZoneSnap> out = new ArrayList<>(zones.size());
		for (StrikeZoneState z : zones) {
			// Campaign strike nodes are drawn by the campaign map (plain node icon), not as standalone strike zones.
			if (z != null && !z.campaign()) out.add(z.snap(gameTime));
		}
		return out;
	}

	public boolean isFull() {
		return zones.stream().filter(z -> z != null && !z.campaign()).count() >= StrikeZoneOps.MAX_ZONES;
	}

	public void ensureSeason(long nowMs) {
		if (seasonStartMs > 0L) return;
		seasonStartMs = nowMs > 0L ? nowMs : System.currentTimeMillis();
		setDirty();
	}

	public boolean noteFirstSeen(UUID id, long nowMs) {
		if (id == null) return false;
		if (firstSeenMs.containsKey(id)) return false;
		firstSeenMs.put(id, nowMs > 0L ? nowMs : System.currentTimeMillis());
		return true;
	}
}
