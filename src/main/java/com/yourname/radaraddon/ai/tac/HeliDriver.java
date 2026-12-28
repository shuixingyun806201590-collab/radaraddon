package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiInfoName;
import com.yourname.radaraddon.campaign.CampaignAiPilots;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Flies the {@link HeliRoster} helicopters once a tick in their own dimension (HA-1), as GaDriver does for the ground-attack AI: every
 * SCAN ticks named hulls and hulls of a listed blueprint that are eligible on two scans in a row join, the rest go back to physics and
 * TAOV / their old brain.
 * Eligible = TacDriver's rules (loaded, writable ai_flight, not a campaign unit, raid or pooled hull: campaign helicopters are never
 * taken) and not flown by the tactical / ground-attack AI. A hull whose rotors or ai_flight were shot off (HeliPilot.dead) is let fall and
 * not taken again until the server restarts. Server stop hands every hull back first, so no save keeps one static in the air.
 * Campaign helicopters (CZ-1): never taken by the scan; {@link #adopt} takes one for CampaignAiPilots, {@link #disown} hands it back.
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HeliDriver {
	static final long SCAN = 40;
	private static final Map<Long, HeliPilot> PILOTS = new HashMap<>();
	private static final Map<Long, String> WORLD = new HashMap<>();
	private static final Set<Long> DOWN = new HashSet<>();
	/** Eligible on the last scan: a hull is taken on its second eligible scan, so a campaign helicopter (rseji-AGM) is a unit before we look twice. */
	private static final Map<String, Set<Long>> SEEN = new HashMap<>();
	/** Campaign hulls taken by {@link #adopt}: the scan leaves them alone, CampaignAiPilots hands them back. */
	private static final Set<Long> ADOPTED = new HashSet<>();
	/** PL-014 R6: player-summoned friendly helicopters (GaSupport); the scan leaves them alone. */
	private static final Set<Long> SUPPORT = new HashSet<>();

	private HeliDriver() {
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent e) {
		if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l)) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(l)) return;
		if (!HeliRoster.anyWanted() && PILOTS.isEmpty() && SUPPORT.isEmpty()) return;
		String world = TaovAirFlightBridge.worldKey(l);
		if (l.getGameTime() % SCAN == 0) enrol(l, world);
		for (Iterator<Map.Entry<Long, HeliPilot>> it = PILOTS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Long, HeliPilot> row = it.next();
			long sid = row.getKey();
			if (!world.equals(WORLD.get(sid))) continue;
			Object ship = VsPhysics.shipById(l, sid);
			if (ship == null || !VS2ReflectionHelper.isShipInDimension(ship, l)) {
				if(SUPPORT.contains(sid))com.yourname.radaraddon.radionet.AirSupportOps.losingPilot(l,sid);
                row.getValue().release(l, null, "船不在");
				HeliRoster.activate(sid, false);
				WORLD.remove(sid);
				it.remove();
				if (ADOPTED.remove(sid)) CampaignAiPilots.letGo(sid);
				SUPPORT.remove(sid);
				continue;
			}
			HeliPilot p = row.getValue();
			if (p.support != null) p.support.beforeHeli(p, l.getGameTime());
			if(p.taxi!=null)p.taxi.tick(l,ship,p);
			p.tick(l, ship);
			if (p.support != null) p.support.afterHeli(p, l.getGameTime());
			if (p.dead) {
				p.release(l, ship, p.rotors == 0 ? "旋翼被毁，坠落" : "飞控被毁，坠落");
				RadarAddonMod.LOGGER.info("Attack helicopter {} lost its {}: back to physics", sid, p.rotors == 0 ? "rotors" : "ai_flight");
				DOWN.add(sid);
                if(SUPPORT.contains(sid))com.yourname.radaraddon.radionet.AirSupportOps.destroyed(l,sid);
				HeliRoster.activate(sid, false);
				WORLD.remove(sid);
				it.remove();
				SUPPORT.remove(sid);
				if (ADOPTED.remove(sid)) CampaignAiPilots.letGo(sid);
			}
		}
	}

	/**
	 * CZ-1: fly the campaign helicopter {@code sid} as {@code kind} (HeliRoster.kind) for CampaignAiPilots. Skips TacDriver.eligible's
	 * campaign refusal and the two-scan wait (the campaign wants this hull flown); the other rules stand. Returns why not, or null.
	 */
	public static String adopt(ServerLevel l, long sid, int kind) {
		Object ship = VsPhysics.shipById(l, sid);
		if (ship == null || !VS2ReflectionHelper.isShipInDimension(ship, l)) return "船未加载或不在本维度";
		if (DOWN.contains(sid)) return "已被击毁坠落（重启前不再接管）";
		if (PILOTS.containsKey(sid)) return ADOPTED.contains(sid) ? null : "已由名单接管";
		if (TacRoster.tacActive(sid)) return "战术 AI 在飞";
		if (GaRoster.flies(sid)) return "对地攻击 AI 在飞";
		if (TaovAirFlightBridge.flightParams(l, ship) == null) return "船上没有 TAOV 飞控（ai_flight）";
		PILOTS.put(sid, new HeliPilot(sid, kind));
		WORLD.put(sid, TaovAirFlightBridge.worldKey(l));
		ADOPTED.add(sid);
		HeliRoster.activate(sid, true);
		RadarAddonMod.LOGGER.info("Attack-helicopter AI takes campaign ship {} ({})", sid, HeliPilot.kindLabel(kind));
		return null;
	}

	/** CZ-1: hand an adopted campaign hull back (release first: it leaves its static pose); nothing for a hull this driver did not adopt. */
	public static void disown(ServerLevel l, long sid, Object ship, String why) {
		if (ADOPTED.remove(sid)) drop(l, sid, ship, why);
	}

	/** The AI flying this hull has a target of its own, on the ground or in the air (CampaignFront's no-target timer). */
	public static boolean hasTarget(long sid) {
		HeliPilot p = PILOTS.get(sid);
		return p != null && (p.target != null || p.air != null);
	}

	/** Why this hull may not be flown by the attack-helicopter AI, or null when it may. */
	public static String refusal(ServerLevel l, Object ship, long sid) {
		if (TacRoster.tacActive(sid)) return "战术 AI 在飞";
		if (GaRoster.flies(sid)) return "对地攻击 AI 在飞";
		if (DOWN.contains(sid)) return "已被击毁坠落（重启前不再接管）";
		return TacDriver.eligible(l, ship, sid);
	}

	static void enrol(ServerLevel l, String world) {
		Set<Long> seen = new HashSet<>();
		for (Object ship : VS2ReflectionHelper.getAllShips(l)) {
			long sid = VS2ReflectionHelper.getShipId(ship);
			if (sid <= 0L || !VS2ReflectionHelper.isShipInDimension(ship, l) || ADOPTED.contains(sid)) continue;
			if (SUPPORT.contains(sid)) continue; // PL-014 R6: player support helicopters are flown by HeliDriver.support only
			boolean have = PILOTS.containsKey(sid);
			String name = AiInfoName.of(ship);
			boolean want = HeliRoster.named(sid) || HeliRoster.listed(name);
			if (want && !have && refusal(l, ship, sid) == null) {
				seen.add(sid);
				if (!SEEN.getOrDefault(world, Set.of()).contains(sid)) continue;
				PILOTS.put(sid, new HeliPilot(sid, HeliRoster.kind(name)));
				WORLD.put(sid, world);
				HeliRoster.activate(sid, true);
				RadarAddonMod.LOGGER.info("Attack-helicopter AI takes ship {} ({}, {})", sid, name, HeliPilot.kindLabel(HeliRoster.kind(name)));
			} else if (have && world.equals(WORLD.get(sid)) && (!want || refusal(l, ship, sid) != null)) {
				drop(l, sid, ship, want ? refusal(l, ship, sid) : "已从名单移除");
			}
		}
		SEEN.put(world, seen);
	}

	static void drop(ServerLevel l, long sid, Object ship, String why) {
		HeliPilot p = PILOTS.remove(sid);
		if (p != null) p.release(l, ship, why);
		WORLD.remove(sid);
		HeliRoster.activate(sid, false);
	}

	/** PL-014 R6: a helicopter TAOV just built for a player: keep the scan off it until {@link #support} takes it. */
	public static void reserveSupport(long sid) {
		if (sid > 0L && !PILOTS.containsKey(sid)) SUPPORT.add(sid);
	}

	/**
	 * PL-014 R6: fly a player-summoned friendly helicopter as {@code kind}: patrol {@code anchor}, ground targets from GaSupport.scan only,
	 * no two-scan wait (we built it). Same refusals as the scan. Null = flying.
	 */
	public static String support(ServerLevel l, long sid, int kind, net.minecraft.world.phys.Vec3 anchor) {
		if (anchor == null || !Double.isFinite(anchor.x) || !Double.isFinite(anchor.z)) return "盘旋中心无效";
		Object ship = VsPhysics.shipById(l, sid);
		if (PILOTS.containsKey(sid)) return SUPPORT.contains(sid) ? null : "已由直升机 AI 名单接管";
		String no = refusal(l, ship, sid);
		if (no != null) return no;
		HeliPilot p = new HeliPilot(sid, kind);
		p.support = new GaSupport(sid, GaSupport.HELI, anchor);
		PILOTS.put(sid, p);
		WORLD.put(sid, TaovAirFlightBridge.worldKey(l));
		SUPPORT.add(sid);
		HeliRoster.activate(sid, true);
		RadarAddonMod.LOGGER.info("Attack-helicopter AI flies player support helicopter {} ({})", sid, HeliPilot.kindLabel(kind));
		return null;
	}

	public static GaSupport supportOf(long sid) {
		HeliPilot p = SUPPORT.contains(sid) ? PILOTS.get(sid) : null;
		return p == null ? null : p.support;
	}

	/** PL-014 R6: fly to {@code point} and engage ground targets there. Null = accepted. */
	public static String supportStrike(ServerLevel l, long sid, net.minecraft.world.phys.Vec3 point) {
		GaSupport s = supportOf(sid);
		if (s!=null && PILOTS.get(sid).transport())return "运输机请用区域指挥";
		return s == null ? "不是盘旋中的队友机" : s.callStation(point, l.getGameTime());
	}

	public static void endSupport(ServerLevel l, long sid, String why) {
		if (!SUPPORT.remove(sid)) return;
		drop(l, sid, VsPhysics.shipById(l, sid), why);
	}

	/** /radar_ai heli on: name the hull and start now; returns the refusal (the name is kept) or null. */
	public static String start(ServerLevel l, long sid) {
		HeliRoster.name(sid, true);
		Object ship = VsPhysics.shipById(l, sid);
		String no = refusal(l, ship, sid);
		if (no != null || PILOTS.containsKey(sid)) return no;
		PILOTS.put(sid, new HeliPilot(sid, HeliRoster.kind(AiInfoName.of(ship))));
		WORLD.put(sid, TaovAirFlightBridge.worldKey(l));
		HeliRoster.activate(sid, true);
		return null;
	}

	public static void stop(ServerLevel l, long sid) {
		drop(l, sid, VsPhysics.shipById(l, sid), "指令关闭");
	}

	/** Route advice only. The campaign retains exclusive control of the physical aircraft. */
	public static net.minecraft.world.phys.Vec3 waypoint(ServerLevel l,HeliRoute route,net.minecraft.world.phys.Vec3 from,net.minecraft.world.phys.Vec3 goal){
		HeliSpace space=HeliSpace.of(l);
		if(!space.reserve())return null;
		TacV p=route.next(space,TacSense.v(from),TacSense.v(goal),6,l.getGameTime(),false);
		return route.blocked && route.unknown?goal:new net.minecraft.world.phys.Vec3(p.x,p.y,p.z);
	}

	public static HeliPilot pilot(long sid) {
		return PILOTS.get(sid);
	}

	/** AIPool has actually retired this incarnation. Do not teleport its parked hull
	 * back to the old HeliBody pose; just relinquish the lease and forget its death. */
	public static void returnedToPool(long sid) {
		var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
		if (server == null) return;
		if (!server.isSameThread()) { server.execute(() -> returnedToPool(sid)); return; }
		if (!com.yourname.radaraddon.arena.TaovAiBridge.availableNow().contains(sid)) return;
		if(SUPPORT.contains(sid))com.yourname.radaraddon.radionet.AirSupportOps.losingPilot(server.overworld(),sid);
        String world = WORLD.remove(sid);
		if (world != null) for (ServerLevel level : server.getAllLevels()) {
			if (!world.equals(TaovAirFlightBridge.worldKey(level))) continue;
			// AIPool already restored/parked the hull. Never reapply a previous incarnation's snapshot.
			com.yourname.radaraddon.compat.taov.TaovPilotAuthority.release(world, sid,
					com.yourname.radaraddon.compat.taov.TaovPilotOwner.PROGRAM, level.getGameTime(), "直升机回池");
			com.yourname.radaraddon.vs2.KinematicShipVelocity.remove(sid);
		}
		PILOTS.remove(sid);
		DOWN.remove(sid);
		SUPPORT.remove(sid);
		if (ADOPTED.remove(sid)) CampaignAiPilots.letGo(sid);
		SEEN.values().forEach(ids -> ids.remove(sid));
		HeliRoster.activate(sid, false);
		HeliRoster.name(sid, false);
	}

	/** Every hull back to physics before the world saves (VS saves "static" with the ship), then the defaults. */
	@SubscribeEvent
	public static void onStop(ServerStoppingEvent e) {
		HeliSpace.clear();
		MinecraftServer server = e.getServer();
		for (Map.Entry<Long, HeliPilot> row : PILOTS.entrySet()) {
			Object ship = null;
			for (ServerLevel l : server.getAllLevels()) {
				if (!TaovAirFlightBridge.worldKey(l).equals(WORLD.get(row.getKey()))) continue;
				ship = VsPhysics.shipById(l, row.getKey());
				if (ship != null) {
					row.getValue().release(l, ship, "服务器关闭");
					break;
				}
			}
		}
		PILOTS.clear();
		WORLD.clear();
		DOWN.clear();
		SEEN.clear();
		ADOPTED.clear();
		SUPPORT.clear();
		HeliRoster.reset();
	}
}
