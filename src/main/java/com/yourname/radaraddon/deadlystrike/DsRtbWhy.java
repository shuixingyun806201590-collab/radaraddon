package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignRegion;
import com.yourname.radaraddon.campaign.CampaignSavedData;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * Why a fighter's program said RTB (user 10-25: noxes fighters /cai-spawned outside a campaign control zone "抽搐，过几秒就刷掉了";
 * the log showed DsRtbRefresh retiring each fresh hull a few seconds after it appeared). One line per hull per GAP ticks: the ammo the
 * default programs test first (IF_AMMO = rounds > 0, rounds from loaded rack slots), the rack slots seen and how many are loaded, the
 * hull's age since first seen, its position and the campaign control zone it is in. Diagnostic only. Top-level class.
 */
public final class DsRtbWhy {
	private DsRtbWhy() {}

	static final long GAP = 600;
	private static final Map<Long, Long> LAST = new HashMap<>();
	private static final Map<Long, Long> FIRST = new HashMap<>();

	/** Every fighter-AI tick: remembers when the hull was first flown (its age in the RTB line). */
	public static void seen(ServerLevel level, long shipId) {
		if (level == null || shipId <= 0L || FIRST.containsKey(shipId)) return;
		if (FIRST.size() > 512) FIRST.clear();
		FIRST.put(shipId, level.getGameTime());
	}

	public static void note(ServerLevel level, long shipId, Object ship, int rounds, String mode) {
		if (level == null || shipId <= 0L) return;
		long now = level.getGameTime();
		Long last = LAST.get(shipId);
		if (last != null && now - last < GAP && now >= last) return;
		if (LAST.size() > 512) LAST.clear();
		LAST.put(shipId, now);
		int slots = 0, loaded = 0, ammo = 0;
		try {
			for (DsWeaponSlot s : DsLoadoutScan.of(level, shipId).slots) {
				slots++;
				if (s.loaded) loaded++;
				if (s.loaded && s.ammunition > 0) ammo += s.ammunition;
			}
		} catch (Throwable ignored) {
		}
		Vec3 p = ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
		String zone = "-";
		if (p != null) {
			try {
				zone = "none";
				var regions = CampaignSavedData.get(level).regions;
				for (int i = 0; i < regions.size(); i++) {
					CampaignRegion r = regions.get(i);
					if (r.contains(p.x, p.z)) zone = "#" + i;
				}
			} catch (Throwable ignored) {
			}
		}
		Long first = FIRST.get(shipId);
		RadarAddonMod.LOGGER.info("RTB why: ship {} ({}, TAOV blueprint '{}'{}) program says RTB; mode {}, rounds {}, rack slots {} ({} loaded, {} rounds in them), age {} ticks, at {}, campaign zone {}",
				shipId, DsNoxesSpar.label(level, shipId), com.yourname.radaraddon.ai.AiInfoName.of(ship),
				com.yourname.radaraddon.arena.TaovAiBridge.pooled(shipId) ? ", pooled" : "", mode, rounds, slots, loaded, ammo,
				first == null ? -1 : now - first, p == null ? "-" : Math.round(p.x) + "," + Math.round(p.y) + "," + Math.round(p.z), zone);
	}
}
