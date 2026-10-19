package com.yourname.radaraddon.strike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 单个炸战区。顶层类，禁止塞进 EventBus / Screen。
 */
public final class StrikeZoneState {

	public int id;
	public double x;
	public double z;
	public int y = 64;
	public float radius = StrikeZoneOps.RADIUS_MIN;
	public float hp;
	public float maxHp = StrikeZoneOps.MAX_HP;
	public long startTick;
	public long lastDamageTick;
	public final Map<UUID, Float> damage = new LinkedHashMap<>();
	public final List<Long> interceptIds = new ArrayList<>();
	/** Campaign strike node this zone belongs to, or -1 for a standalone (random) strike zone. */
	public int campaignNode = -1;

	public boolean campaign() { return campaignNode >= 0; }

	public StrikeZoneSnap snap(long gameTime) {
		int remain = StrikeZoneOps.idleRemainSec(this, gameTime);
		return new StrikeZoneSnap(true, id, x, y, z, radius, hp, maxHp, remain);
	}

	public void addDamage(UUID who, float amount) {
		if (who == null || amount <= 0f) return;
		damage.merge(who, amount, Float::sum);
	}

	public void rememberIntercept(long shipId) {
		if (shipId <= 0L) return;
		if (!interceptIds.contains(shipId)) interceptIds.add(shipId);
	}

	public CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putInt("ID", id);
		tag.putDouble("X", x);
		tag.putDouble("Z", z);
		tag.putInt("Y", y);
		tag.putFloat("R", radius);
		tag.putFloat("HP", hp);
		tag.putFloat("MHP", maxHp);
		tag.putLong("ST", startTick);
		tag.putLong("LDT", lastDamageTick);
		ListTag dmg = new ListTag();
		for (Map.Entry<UUID, Float> e : damage.entrySet()) {
			CompoundTag row = new CompoundTag();
			row.putUUID("U", e.getKey());
			row.putFloat("V", e.getValue());
			dmg.add(row);
		}
		tag.put("D", dmg);
		long[] ids = new long[interceptIds.size()];
		for (int i = 0; i < interceptIds.size(); i++) {
			Long v = interceptIds.get(i);
			ids[i] = v == null ? 0L : v;
		}
		tag.putLongArray("I", ids);
		if (campaignNode >= 0) tag.putInt("CN", campaignNode);
		return tag;
	}

	public static StrikeZoneState load(CompoundTag tag) {
		StrikeZoneState z = new StrikeZoneState();
		z.id = tag.getInt("ID");
		z.x = tag.getDouble("X");
		z.z = tag.getDouble("Z");
		z.y = tag.contains("Y") ? tag.getInt("Y") : 64;
		z.radius = tag.contains("R") ? tag.getFloat("R") : StrikeZoneOps.RADIUS_MIN;
		z.hp = tag.getFloat("HP");
		z.maxHp = tag.contains("MHP") ? tag.getFloat("MHP") : StrikeZoneOps.MAX_HP;
		z.startTick = tag.getLong("ST");
		z.lastDamageTick = tag.contains("LDT") ? tag.getLong("LDT") : z.startTick;
		ListTag dmg = tag.getList("D", Tag.TAG_COMPOUND);
		for (int i = 0; i < dmg.size(); i++) {
			CompoundTag row = dmg.getCompound(i);
			try {
				z.damage.put(row.getUUID("U"), row.getFloat("V"));
			} catch (Throwable ignored) {}
		}
		z.campaignNode = tag.contains("CN") ? tag.getInt("CN") : -1;
		if (tag.contains("I")) {
			for (long id : tag.getLongArray("I")) {
				z.interceptIds.add(id);
			}
		}
		return z;
	}
}
