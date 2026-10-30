package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiInfoName;
import com.yourname.radaraddon.ai.ship.core.ShipCoreBlockEntity;
import com.yourname.radaraddon.ai.ship.core.ShipCoreSpot;
import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.campaign.CampaignAiPilots;
import com.yourname.radaraddon.campaign.CampaignPlayerShip;
import com.yourname.radaraddon.campaign.CampaignRuntime;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.menu.ShipCoreData;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import java.util.UUID;

/**
 * Flies the warships of the ship AI. SH-1: CampaignAiPilots {@link #adopt}s a live campaign SHIP and {@link #disown}s it when the
 * campaign is done with it. SH-3 (user 10-29 "玩家放上就能当 AI 舰"): every OWNED_EVERY ticks the loaded ship AI cores a player placed
 * (ShipCores.owned) are looked at and the VS hull each sits on is taken ({@link #adoptOwned}: never a campaign hull, which the campaign
 * takes, never a TAOV AI hull, never a hull without a helm); a core switched off or removed hands the hull back and it may be taken again.
 * A hull with no core and no campaign unit is never touched. Once a tick in its own dimension every pilot sails and fights (ShipPilot);
 * every FLEET_EVERY ticks the hulls of one stronghold form a fleet (ShipFleet) and the FOLLOW hulls of one owner form up behind the
 * owner's hull ({@link #escorts}). A hull whose helm is gone (ShipPilot.dead) or that left the world is handed back (a campaign hull is
 * not taken again until restart); {@code /radar_ai ship off} keeps a hull off for the session. Server stop gives every helm back first.
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShipDriver {
	static final long FLEET_EVERY = 20, OWNED_EVERY = 20;
	/** Sorted by ship id: a flagship (the lowest id of its fleet) sails before its wingmen, so their stations are this tick's. */
	private static final Map<Long, ShipPilot> PILOTS = new TreeMap<>();
	private static final Map<Long, String> WORLD = new HashMap<>();
	private static final Set<Long> DOWN = new HashSet<>();
	private static final Set<Long> OFF = new HashSet<>();

	private ShipDriver() {
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent e) {
		if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l)) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(l)) return;
		if (l.getGameTime() % OWNED_EVERY == 0) owned(l);
		if (PILOTS.isEmpty()) return;
		String world = TaovAirFlightBridge.worldKey(l);
		if (l.getGameTime() % FLEET_EVERY == 0) fleets(world);
		escorts(l, world);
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
				if (p.owner == null) CampaignAiPilots.letGo(sid);
				continue;
			}
			p.tick(l, ship);
			if (p.coreGone) {
				p.release(l, ship, "核心停用或已拆除");
				RadarAddonMod.LOGGER.info("Ship AI lets player ship {} go: its ship_ai_core is off or gone", sid);
				WORLD.remove(sid);
				it.remove();
				continue;
			}
			if (p.dead) {
				p.release(l, ship, "舵机不可写");
				RadarAddonMod.LOGGER.info("Ship AI lost the helm of ship {}: back to {}", sid, p.owner == null ? "the campaign / TAOV" : "its owner");
				if (p.owner == null) DOWN.add(sid);
				WORLD.remove(sid);
				it.remove();
				if (p.owner == null) CampaignAiPilots.letGo(sid);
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
		ShipPilot p = new ShipPilot(sid, loadout, home, source, ShipCampaignPolicy.INSTANCE, null);
		p.note(l.getGameTime(), "接管");
		PILOTS.put(sid, p);
		WORLD.put(sid, TaovAirFlightBridge.worldKey(l));
		RadarAddonMod.LOGGER.info("Ship AI takes campaign ship {} ({})", sid, ShipHelm.core(l, sid) ? "ship_ai_core" : "TAOV ai_helm");
		return null;
	}

	/** SH-3: the loaded cores with an owner; the hull under each that nobody flies is taken. */
	private static void owned(ServerLevel l) {
		for (ShipCoreSpot s : ShipCores.owned(l)) {
			if (s.shipId <= 0 || PILOTS.containsKey(s.shipId)) continue;
			ShipCoreBlockEntity core = ShipCores.entity(l, s.shipId);
			if (core == null) continue;
			String no = adoptOwned(l, s.shipId, core);
			if (no != null && l.getGameTime() % 1200 == 0) RadarAddonMod.LOGGER.info("Ship AI does not take player ship {} (core at {}): {}", s.shipId, s.pos.toShortString(), no);
		}
	}

	/**
	 * SH-3: take the VS hull {@code sid} for the owner of its core. Returns why not, or null. The campaign's own hulls are the campaign's
	 * (CampaignAiPilots adopts them), TAOV's AI hulls stay TAOV's.
	 */
	public static String adoptOwned(ServerLevel l, long sid, ShipCoreBlockEntity core) {
		if (PILOTS.containsKey(sid)) return null;
		if (core.owner() == null) return "核心无主人";
		if (!core.on()) return "核心已停用";
		Object ship = VsPhysics.shipById(l, sid);
		if (ship == null || !VS2ReflectionHelper.isShipInDimension(ship, l)) return "船未加载或不在本维度";
		if (OFF.contains(sid)) return "已用指令关闭";
		if (CampaignRuntime.unit(l, sid) != null) return "战役舰船（由战役接管）";
		if (taovOwned(l, sid, ship)) return "TAOV AI 船（TAOV 池中的 AI 船）";
		if (ShipHelm.bow(l, ship, sid) == null) return "核心不在船上";
		Vec3 p = VsPhysics.worldPos(ship);
		if (p == null) return "船无位置";
		Vec3 home = core.centreSet() ? new Vec3(core.centreX() + 0.5, p.y, core.centreZ() + 0.5) : p;
		ShipPilot pilot = new ShipPilot(sid, ShipLoadout.of("player"), home, 0L, new ShipOwnerPolicy(core.owner()), core.owner());
		pilot.note(l.getGameTime(), "接管（玩家核心）");
		PILOTS.put(sid, pilot);
		WORLD.put(sid, TaovAirFlightBridge.worldKey(l));
		RadarAddonMod.LOGGER.info("Ship AI takes player ship {} for {} (ship_ai_core at {})", sid, core.owner(), core.getBlockPos().toShortString());
		return null;
	}

	/**
	 * A hull TAOV's own AI owns: one in TAOV's pool (its arena / spawned enemies) that is not hired by players. A hull that merely carries
	 * TAOV's AI_INFO (built from a TAOV blueprint, a hired escort) belongs to whoever places a core on it (user 10-29: the core refused
	 * their own blueprint-built ship as "TAOV AI 船").
	 */
	static boolean taovOwned(ServerLevel l, long sid, Object ship) {
		if (AiInfoName.of(ship).isEmpty()) return false;
		return com.yourname.radaraddon.arena.TaovAiBridge.pooled(sid) && !com.yourname.radaraddon.compat.taov.TaovAllyIff.isPlayerSideAi(l, sid);
	}

	/** For the core's screen (ShipCoreData.FLOWN_*): is the hull under this core flown, and if not, why. */
	public static int ownedStatus(ServerLevel l, long sid, ShipCoreBlockEntity core) {
		if (sid <= 0) return ShipCoreData.FLOWN_NO_HULL;
		ShipPilot p = PILOTS.get(sid);
		if (p != null) return p.owner == null ? ShipCoreData.FLOWN_CAMPAIGN : ShipCoreData.FLOWN_YES;
		if (CampaignRuntime.unit(l, sid) != null) return ShipCoreData.FLOWN_CAMPAIGN;
		if (core.owner() == null) return ShipCoreData.FLOWN_NO_OWNER;
		if (!core.on()) return ShipCoreData.FLOWN_OFF;
		Object ship = VsPhysics.shipById(l, sid);
		if (ship != null && taovOwned(l, sid, ship)) return ShipCoreData.FLOWN_TAOV;
		return ShipCoreData.FLOWN_NO;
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
	 * The fleets of this world: flown campaign hulls grouped by the stronghold they fight for (CampaignAiPilots.zone), lowest ship id that
	 * is not retreating leads, the next ShipFleet.MAX - 1 follow in its slots; the rest (and hulls of no stronghold) sail alone. SH-3: the
	 * FOLLOW hulls of one owner follow the owner's hull: a flown hull the owner is aboard leads them as flagship, else each takes a wedge
	 * slot behind the owner's hull (or the owner on foot) as an external lead ({@link #escorts} keeps it fresh).
	 */
	static void fleets(String world) {
		Map<String, List<ShipPilot>> zones = new TreeMap<>();
		Map<UUID, List<ShipPilot>> owners = new HashMap<>();
		for (Map.Entry<Long, ShipPilot> row : new TreeMap<>(PILOTS).entrySet()) {
			ShipPilot p = row.getValue();
			p.lead = null;
			p.slotIndex = 0;
			p.followers = 0;
			p.wings.clear();
			p.fleet = null;
			p.extLead = false;
			if (!world.equals(WORLD.get(row.getKey()))) continue;
			if (p.owner != null) {
				if (p.pic.order != ShipOrder.FOLLOW) continue;
				List<ShipPilot> list = owners.get(p.owner);
				if (list == null) {
					list = new ArrayList<>();
					owners.put(p.owner, list);
				}
				list.add(p);
				continue;
			}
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
		for (Map.Entry<UUID, List<ShipPilot>> row : owners.entrySet()) {
			List<ShipPilot> list = row.getValue();
			ShipPilot aboard = null;
			long ownerShip = ownerShip(row.getKey());
			if (ownerShip > 0) {
				ShipPilot q = PILOTS.get(ownerShip);
				if (q != null && q.owner != null && q.owner.equals(row.getKey())) aboard = q;
			}
			List<Long> ids = new ArrayList<>();
			if (ownerShip > 0) ids.add(ownerShip);
			int slot = 0;
			for (ShipPilot w : list) {
				if (w == aboard || slot >= ShipFleet.MAX - 1) continue;
				slot++;
				ids.add(w.sid);
				w.slotIndex = slot;
				w.fleet = ids;
				if (aboard != null) {
					w.lead = aboard;
					aboard.wings.add(w);
					aboard.followers++;
				} else w.extLead = true;
			}
			if (aboard != null) aboard.fleet = ids;
		}
	}

	/** Every tick: the external lead (the owner's hull, or the owner on foot) of each SH-3 escort: position, heading, speed. */
	private static void escorts(ServerLevel l, String world) {
		MinecraftServer server = l.getServer();
		if (server == null) return;
		for (Map.Entry<Long, ShipPilot> row : PILOTS.entrySet()) {
			ShipPilot p = row.getValue();
			if (!p.extLead || p.owner == null || !world.equals(WORLD.get(row.getKey()))) continue;
			ServerPlayer op = server.getPlayerList().getPlayer(p.owner);
			if (op == null || op.level() != l) {
				p.extLead = false;
				continue;
			}
			long os = CampaignPlayerShip.of(op);
			Object ship = os > 0 ? VsPhysics.shipById(l, os) : null;
			Vec3 at = ship == null ? null : VsPhysics.worldPos(ship);
			if (at != null) {
				Vec3 v = VsPhysics.pointVelocity(ship, at);
				double sp = v == null ? 0 : Math.hypot(v.x, v.z);
				if (sp > 1.5) p.leadHeading = Math.atan2(v.x, v.z);
				else if (Double.isNaN(p.leadHeading) || p.leadPos == null) p.leadHeading = -Math.toRadians(op.getYRot());
				p.leadPos = at;
				p.leadSpeed = sp;
			} else {
				p.leadPos = op.position();
				p.leadHeading = -Math.toRadians(op.getYRot());
				p.leadSpeed = 0;
			}
		}
	}

	/** The VS hull the owner is aboard now (0 when offline or on foot). */
	private static long ownerShip(UUID owner) {
		MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
		if (server == null) return 0;
		ServerPlayer op = server.getPlayerList().getPlayer(owner);
		return op == null ? 0 : CampaignPlayerShip.of(op);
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
