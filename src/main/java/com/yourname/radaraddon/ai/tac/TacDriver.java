package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiInfoName;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.campaign.CampaignBodies;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.strike.BomberRaidOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Flies the {@link TacRoster} aircraft once a tick in their own dimension (TAC-1). Every SCAN ticks: named hulls and hulls of a listed
 * blueprint (TAOV AI_INFO name) that are eligible join; the rest leave and go back to TAOV / their old brain. Eligible = loaded here,
 * has a writable TAOV ai_flight, not a campaign unit (campaign weapons are physical; TAC is virtual only) and not in a bomber raid.
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TacDriver {
	static final long SCAN = 40;
	private static final Map<Long, TacPilot> PILOTS = new HashMap<>();
	private static final Map<Long, String> WORLD = new HashMap<>();
	/** PL-014 R6: player-summoned friendly fighters (GaSupport); the scan leaves them alone. */
	private static final java.util.Set<Long> SUPPORT = new java.util.HashSet<>();

	private TacDriver() {
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent e) {
		if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l)) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(l)) return;
		if (!TacRoster.anyWanted() && PILOTS.isEmpty() && SUPPORT.isEmpty()) return;
		String world = TaovAirFlightBridge.worldKey(l);
		if (l.getGameTime() % SCAN == 0) enrol(l, world);
		for (Iterator<Map.Entry<Long, TacPilot>> it = PILOTS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Long, TacPilot> row = it.next();
			long sid = row.getKey();
			if (!world.equals(WORLD.get(sid))) continue;
			Object ship = VsPhysics.shipById(l, sid);
			if (ship == null || !VS2ReflectionHelper.isShipInDimension(ship, l)) {
				if(SUPPORT.contains(sid))com.yourname.radaraddon.radionet.AirSupportOps.losingPilot(l,sid);
                row.getValue().release(l, null, "船不在");
				TacRoster.activate(sid, false);
				WORLD.remove(sid);
				it.remove();
				SUPPORT.remove(sid);
				continue;
			}
			TacPilot p = row.getValue();
			if (p.support != null) p.support.beforeTac(p, l.getGameTime());
			p.tick(l, ship);
			if (p.support != null) p.support.afterTac(p, l.getGameTime());
		}
	}

	/** Why this hull may not be flown by TAC, or null when it may. */
	public static String refusal(ServerLevel l, Object ship, long sid) {
		if (GaRoster.flies(sid)) return "对地攻击 AI 在飞";
		if (HeliRoster.flies(sid)) return "攻击直升机 AI 在飞";
		return eligible(l, ship, sid);
	}

	/** The rules both new AIs share (TAC-1, GA-1): loaded here, not a campaign unit / raid / pooled hull, has a writable ai_flight. */
	static String eligible(ServerLevel l, Object ship, long sid) {
		if (ship == null || !VS2ReflectionHelper.isShipInDimension(ship, l)) return "船未加载或不在本维度";
		if (com.yourname.radaraddon.testflight.craft.AiAirframes.down(sid)) return "机体已损毁";
		if (CampaignBodies.member(l, sid)) return "战役单位用实体武器，战术 AI 只用虚空武器";
		if (BomberRaidOps.isMember(sid)) return "正在轰炸突袭";
		// 10-25 12:18 log: a hull parked in TAOV's pool (not spawned) was flown from rest into the hull parked 31 m ahead.
		if (TaovAiBridge.pooled(sid)) return "在 TAOV 池里待命（未刷出）";
		if (TaovAirFlightBridge.flightParams(l, ship) == null) return "船上没有 TAOV 飞控（ai_flight）";
		return null;
	}

	static void enrol(ServerLevel l, String world) {
		for (Object ship : VS2ReflectionHelper.getAllShips(l)) {
			long sid = VS2ReflectionHelper.getShipId(ship);
			if (sid <= 0L || !VS2ReflectionHelper.isShipInDimension(ship, l)) continue;
			if (SUPPORT.contains(sid)) continue; // PL-014 R6: player support fighters are flown by TacDriver.support only
			boolean want = TacRoster.named(sid) || TacRoster.listed(AiInfoName.of(ship));
			boolean have = PILOTS.containsKey(sid);
			if (want && !have && refusal(l, ship, sid) == null) {
				PILOTS.put(sid, new TacPilot(sid));
				WORLD.put(sid, world);
				TacRoster.activate(sid, true);
				RadarAddonMod.LOGGER.info("Tactical AI takes ship {} ({})", sid, AiInfoName.of(ship));
			} else if (have && world.equals(WORLD.get(sid)) && (!want || refusal(l, ship, sid) != null)) {
				drop(l, sid, ship, want ? refusal(l, ship, sid) : "已从名单移除");
			}
		}
	}

	static void drop(ServerLevel l, long sid, Object ship, String why) {
		TacPilot p = PILOTS.remove(sid);
		if (p != null) p.release(l, ship, why);
		WORLD.remove(sid);
		TacRoster.activate(sid, false);
	}

	/** PL-014 R6: a fighter TAOV just built for a player: keep the scan off it until {@link #support} takes it. */
	public static void reserveSupport(long sid) {
		if (sid > 0L && !PILOTS.containsKey(sid)) SUPPORT.add(sid);
	}

	/** PL-014 R6: fly a player-summoned friendly fighter: CAP over {@code anchor}, targets from GaSupport.tacTarget only. Null = flying. */
	public static String support(ServerLevel l, long sid, net.minecraft.world.phys.Vec3 anchor) {
		if (anchor == null || !Double.isFinite(anchor.x) || !Double.isFinite(anchor.z)) return "盘旋中心无效";
		Object ship = VsPhysics.shipById(l, sid);
		if (PILOTS.containsKey(sid)) return SUPPORT.contains(sid) ? null : "已由战术 AI 名单接管";
		String no = refusal(l, ship, sid);
		if (no != null) return no;
		TacPilot p = new TacPilot(sid);
		p.support = new GaSupport(sid, GaSupport.TAC, anchor);
		PILOTS.put(sid, p);
		WORLD.put(sid, TaovAirFlightBridge.worldKey(l));
		SUPPORT.add(sid);
		TacRoster.activate(sid, true);
		GaSupport.kick(l, ship, 48);
		RadarAddonMod.LOGGER.info("Tactical AI flies player support fighter {}", sid);
		return null;
	}

	public static GaSupport supportOf(long sid) {
		TacPilot p = SUPPORT.contains(sid) ? PILOTS.get(sid) : null;
		return p == null ? null : p.support;
	}

	/** PL-014 R6: fly to {@code point} and engage enemy aircraft there. Null = accepted. */
	public static String supportStrike(ServerLevel l, long sid, net.minecraft.world.phys.Vec3 point) {
		GaSupport s = supportOf(sid);
		return s == null ? "不是盘旋中的队友机" : s.callStation(point, l.getGameTime());
	}

	public static void endSupport(ServerLevel l, long sid, String why) {
		if (!SUPPORT.remove(sid)) return;
		drop(l, sid, VsPhysics.shipById(l, sid), why);
	}

	/** /radar_ai tac on: name the hull and start now; returns the refusal (the name is kept for when it becomes eligible) or null. */
	public static String start(ServerLevel l, long sid) {
		TacRoster.name(sid, true);
		Object ship = VsPhysics.shipById(l, sid);
		String no = refusal(l, ship, sid);
		if (no != null || PILOTS.containsKey(sid)) return no;
		PILOTS.put(sid, new TacPilot(sid));
		WORLD.put(sid, TaovAirFlightBridge.worldKey(l));
		TacRoster.activate(sid, true);
		return null;
	}

	/** /radar_ai tac off: stop now (not at the next scan). */
	public static void stop(ServerLevel l, long sid) {
		drop(l, sid, VsPhysics.shipById(l, sid), "指令关闭");
	}

	public static TacPilot pilot(long sid) {
		return PILOTS.get(sid);
	}

	@SubscribeEvent
	public static void onStop(ServerStoppingEvent e) {
		PILOTS.clear();
		WORLD.clear();
		SUPPORT.clear();
		TacRoster.clear();
	}
}
