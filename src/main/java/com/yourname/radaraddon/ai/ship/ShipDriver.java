package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignAiPilots;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Flies the campaign's warships (SH-1, user 10-27 "只做只接管战役里面的船"): CampaignAiPilots {@link #adopt}s a live campaign SHIP and
 * {@link #disown}s it when the campaign is done with it; nothing else is ever taken (other TAOV ships sail as TAOV made them). Once a tick
 * in its own dimension every pilot sails and fights (ShipPilot); every FLEET_EVERY ticks the hulls of one stronghold form a fleet
 * (ShipFleet). A hull whose helm is gone (ShipPilot.dead) or that left the world is handed back and not taken again until restart;
 * {@code /radar_ai ship off} keeps a hull off for the session. Server stop gives every helm back first. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShipDriver {
	static final long FLEET_EVERY = 20;
	/** Sorted by ship id: a flagship (the lowest id of its fleet) sails before its wingmen, so their stations are this tick's. */
	private static final Map<Long, ShipPilot> PILOTS = new TreeMap<>();
	private static final Map<Long, String> WORLD = new HashMap<>();
	private static final Set<Long> DOWN = new HashSet<>();
	private static final Set<Long> OFF = new HashSet<>();

	private ShipDriver() {
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent e) {
		if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l) || PILOTS.isEmpty()) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(l)) return;
		String world = TaovAirFlightBridge.worldKey(l);
		if (l.getGameTime() % FLEET_EVERY == 0) fleets(world);
		for (Iterator<Map.Entry<Long, ShipPilot>> it = PILOTS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Long, ShipPilot> row = it.next();
			long sid = row.getKey();
			if (!world.equals(WORLD.get(sid))) continue;
			ShipPilot p = row.getValue();
			Object ship = VsPhysics.shipById(l, sid);
			if (ship == null || !VS2ReflectionHelper.isShipInDimension(ship, l)) {
				p.release(l, null, "船不在");
				WORLD.remove(sid);
				it.remove();
				CampaignAiPilots.letGo(sid);
				continue;
			}
			p.tick(l, ship);
			if (p.dead) {
				p.release(l, ship, "舵机不可写");
				RadarAddonMod.LOGGER.info("Ship AI lost the helm of ship {}: back to the campaign / TAOV", sid);
				DOWN.add(sid);
				WORLD.remove(sid);
				it.remove();
				CampaignAiPilots.letGo(sid);
			}
		}
	}

	/**
	 * Take the campaign warship {@code sid}: its loadout, the stronghold it fights for ({@code home}) and the unit's contact (its shells'
	 * CampaignSource). Returns why not, or null (also when already flown).
	 */
	public static String adopt(ServerLevel l, long sid, ShipLoadout loadout, Vec3 home, long source) {
		if (PILOTS.containsKey(sid)) return null;
		Object ship = VsPhysics.shipById(l, sid);
		if (ship == null || !VS2ReflectionHelper.isShipInDimension(ship, l)) return "船未加载或不在本维度";
		if (DOWN.contains(sid)) return "舵机已失效（重启前不再接管）";
		if (OFF.contains(sid)) return "已用指令关闭";
		if (ShipHelm.bow(l, ship, sid) == null) return "船上没有舵机（ship_ai_core 或 TAOV ai_helm）";
		ShipPilot p = new ShipPilot(sid, loadout, home, source);
		p.note(l.getGameTime(), "接管");
		PILOTS.put(sid, p);
		WORLD.put(sid, TaovAirFlightBridge.worldKey(l));
		RadarAddonMod.LOGGER.info("Ship AI takes campaign ship {} ({})", sid, ShipHelm.core(l, sid) ? "ship_ai_core" : "TAOV ai_helm");
		return null;
	}

	/** Hand the hull back (its navigator ticks again); nothing for a hull this driver does not fly. */
	public static void disown(ServerLevel l, long sid, Object ship, String why) {
		ShipPilot p = PILOTS.remove(sid);
		WORLD.remove(sid);
		if (p != null) p.release(l, ship == null ? VsPhysics.shipById(l, sid) : ship, why);
	}

	/** Campaign state of a flown hull this tick: hit points left (0..1) and whether the campaign sends it home. */
	public static void campaign(long sid, double hp, boolean recall) {
		ShipPilot p = PILOTS.get(sid);
		if (p == null) return;
		p.hp = Math.max(0, Math.min(1, hp));
		p.recall = recall;
	}

	public static boolean flies(long sid) {
		return sid > 0 && PILOTS.containsKey(sid);
	}

	public static boolean hasTarget(long sid) {
		ShipPilot p = PILOTS.get(sid);
		return p != null && p.hasTarget();
	}

	public static ShipPilot pilot(long sid) {
		return PILOTS.get(sid);
	}

	public static List<Long> active() {
		return new ArrayList<>(new TreeMap<>(PILOTS).keySet());
	}

	/** /radar_ai ship off: hand the hull back to TAOV and keep it off until on or restart. */
	public static void off(ServerLevel l, long sid) {
		OFF.add(sid);
		CampaignAiPilots.release(l, sid, VsPhysics.shipById(l, sid), "指令关闭");
		disown(l, sid, null, "指令关闭");
	}

	/** /radar_ai ship on: the campaign may take the hull again (next tick). */
	public static boolean on(long sid) {
		return OFF.remove(sid);
	}

	/**
	 * The fleets of this world: flown hulls grouped by the stronghold they fight for (CampaignAiPilots.zone), lowest ship id that is not
	 * retreating leads, the next ShipFleet.MAX - 1 follow in its slots; the rest (and hulls of no stronghold) sail alone.
	 */
	static void fleets(String world) {
		Map<String, List<ShipPilot>> zones = new TreeMap<>();
		for (Map.Entry<Long, ShipPilot> row : new TreeMap<>(PILOTS).entrySet()) {
			ShipPilot p = row.getValue();
			p.lead = null;
			p.slotIndex = 0;
			p.followers = 0;
			p.wings.clear();
			p.fleet = null;
			if (!world.equals(WORLD.get(row.getKey()))) continue;
			String zone = CampaignAiPilots.zone(row.getKey());
			if (zone == null || p.mem.retreating || p.recall) continue;
			List<ShipPilot> list = zones.get(zone);
			if (list == null) {
				list = new ArrayList<>();
				zones.put(zone, list);
			}
			list.add(p);
		}
		for (List<ShipPilot> list : zones.values()) {
			ShipPilot lead = list.get(0);
			List<Long> ids = new ArrayList<>();
			for (int i = 0; i < list.size() && i < ShipFleet.MAX; i++) ids.add(list.get(i).sid);
			lead.fleet = ids;
			for (int i = 1; i < list.size() && i < ShipFleet.MAX; i++) {
				ShipPilot w = list.get(i);
				w.lead = lead;
				w.slotIndex = i;
				w.fleet = ids;
				lead.wings.add(w);
				lead.followers++;
			}
		}
	}

	@SubscribeEvent
	public static void onStop(ServerStoppingEvent e) {
		MinecraftServer server = e.getServer();
		for (Map.Entry<Long, ShipPilot> row : PILOTS.entrySet()) {
			for (ServerLevel l : server.getAllLevels()) {
				if (!TaovAirFlightBridge.worldKey(l).equals(WORLD.get(row.getKey()))) continue;
				Object ship = VsPhysics.shipById(l, row.getKey());
				if (ship != null) row.getValue().release(l, ship, "服务器关闭");
				break;
			}
		}
		PILOTS.clear();
		WORLD.clear();
		DOWN.clear();
		OFF.clear();
		ShipDepth.clear();
		com.yourname.radaraddon.ai.ship.core.ShipCores.clear();
	}
}
