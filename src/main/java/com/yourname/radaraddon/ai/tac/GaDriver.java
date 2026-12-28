package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiInfoName;
import com.yourname.radaraddon.campaign.CampaignAiPilots;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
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
 * Flies the {@link GaRoster} aircraft once a tick in their own dimension (GA-1), as TacDriver does for the tactical AI: every SCAN ticks
 * named hulls and hulls of a listed blueprint that are eligible join, the rest go back to TAOV / their old brain. Eligible = TacDriver's
 * rules (loaded, writable ai_flight, not a campaign unit, raid or pooled hull) and not flown by the tactical AI. A nuke ship (GA-7) that has
 * let go and flown clear is removed (GaPilot.gone; AiCombatMass.discardAi + VS2ShipOps.deleteShipById, as the campaign removes its hulls)
 * and never taken again ({@code SPENT}); {@link #nukeAt} gives one a fixed strike point (a campaign node's centre).
 * Campaign hulls (CZ-1): never taken by the scan; {@link #adopt} takes one for CampaignAiPilots (the stronghold's new attack types and the
 * nuke mission's bomber), {@link #disown} hands it back; an adopted nuke ship that has let go is handed back, not removed (the campaign
 * removes its own hulls). Formations (GF-1): {@link #flights} sorts the pilots into flights (GaFlightBook) and gives each its GaWing.
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GaDriver {
	static final long SCAN = 40;
	private static final Map<Long, GaPilot> PILOTS = new HashMap<>();
	private static final Map<Long, String> WORLD = new HashMap<>();
	/** Nuke ships done with: removed, and not flown again should the removal not have gone through. */
	private static final Set<Long> SPENT = new HashSet<>();
	/** Campaign hulls taken by {@link #adopt}: the scan leaves them alone, CampaignAiPilots hands them back. */
	private static final Set<Long> ADOPTED = new HashSet<>();
	/** PL-014 R6: player-summoned friendly support hulls (GaSupport); the scan leaves them alone, never in a formation. */
	private static final Set<Long> SUPPORT = new HashSet<>();
	/** PA-4: paratroop transports. The scan leaves them alone; {@link #drop} flies the run. */
	private static final Set<Long> DROP = new HashSet<>();
	/** Formations (GF-1), one book per world; re-sorted every FLIGHT_EVERY ticks, the wing states every tick. */
	private static final Map<String, GaFlightBook> BOOKS = new HashMap<>();
	static final long FLIGHT_EVERY = 20;

	private GaDriver() {
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent e) {
		if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l)) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(l)) return;
		if (!GaRoster.anyWanted() && PILOTS.isEmpty()) return;
		String world = TaovAirFlightBridge.worldKey(l);
		if (l.getGameTime() % SCAN == 0) enrol(l, world);
		flights(l, world);
		for (Iterator<Map.Entry<Long, GaPilot>> it = PILOTS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<Long, GaPilot> row = it.next();
			long sid = row.getKey();
			if (!world.equals(WORLD.get(sid))) continue;
			Object ship = VsPhysics.shipById(l, sid);
			if (ship == null || !VS2ReflectionHelper.isShipInDimension(ship, l)) {
				if(SUPPORT.contains(sid))com.yourname.radaraddon.radionet.AirSupportOps.losingPilot(l,sid);
                row.getValue().release(l, null, "船不在");
				GaRoster.activate(sid, false);
				WORLD.remove(sid);
				it.remove();
				SUPPORT.remove(sid);
				if (ADOPTED.remove(sid)) CampaignAiPilots.letGo(sid);
				continue;
			}
			GaPilot p = row.getValue();
			if (p.support != null) p.support.before(p, l.getGameTime());
			p.tick(l, ship);
			if (p.support != null) p.support.after(p);
			if (p.gone()) {
				boolean campaign = ADOPTED.remove(sid);
				p.release(l, ship, campaign ? "核弹任务完成，交还战役" : "核弹任务完成，撤离后移除");
				GaRoster.activate(sid, false);
				WORLD.remove(sid);
				it.remove();
				SPENT.add(sid);
				if (campaign) {
					CampaignAiPilots.letGo(sid);
					RadarAddonMod.LOGGER.info("Ground-attack AI: nuke run done, campaign ship {} handed back", sid);
					continue;
				}
				com.yourname.radaraddon.munitions.AiCombatMass.discardAi(l, sid);
				com.yourname.radaraddon.vs2.VS2ShipOps.deleteShipById(l, sid);
				RadarAddonMod.LOGGER.info("Ground-attack AI: nuke run done, ship {} removed", sid);
			}
		}
	}

	/**
	 * Formations (GF-1, user 10-27 "ai机会主动寻找当前控制区里面附近1500格内为大类的飞机组成攻击编队"): every FLIGHT_EVERY ticks the world's
	 * book is updated over its pilots (family by loadout, zone = the campaign stronghold a hull flies for, else this world; free = not mid-pass);
	 * every tick each pilot gets its GaWing: a lead holds (GaPicture.hold) until its wingmen are in their slots (GaFlight.inSlot, then
	 * GaFlightBook.markReady) or GaFlight.ASSEMBLE_MAX s have passed, its assembly clock restarting while it is in a run; a wingman gets its
	 * lead's position, velocity, run state, dive bearing, pass count and target. Positions are each pilot's last picture (one tick old).
	 */
	static void flights(ServerLevel l, String world) {
		GaFlightBook book = BOOKS.get(world);
		if (book == null) BOOKS.put(world, book = new GaFlightBook());
		double t = l.getGameTime() / 20.0;
		if (l.getGameTime() % FLIGHT_EVERY == 0) {
			java.util.List<GaFlightMember> now = new java.util.ArrayList<>();
			for (Map.Entry<Long, GaPilot> row : PILOTS.entrySet()) {
				GaPilot p = row.getValue();
				if (!world.equals(WORLD.get(row.getKey())) || p.last == null || p.fixed != null || p.support != null || p.drop != null) continue;
				String zone = CampaignAiPilots.zone(row.getKey());
				now.add(new GaFlightMember(row.getKey(), GaFlight.family(p.loadout), zone == null ? "free" : zone,
						p.last.pos, !GaFlight.busy(p.memory.phase), strikeTeam(l, p, zone)));
			}
			book.update(t, now);
		}
		for (Map.Entry<Long, GaPilot> row : PILOTS.entrySet()) {
			if (!world.equals(WORLD.get(row.getKey()))) continue;
			GaPilot p = row.getValue();
			GaWing w = p.flight;
			long lead = book.leadOf(row.getKey());
			GaPilot lp = lead == 0 ? null : PILOTS.get(lead);
			w.family = GaFlight.family(p.loadout);
			w.mixedStrike = false;
			if (lp == null || lp.last == null || p.last == null) {
				w.leaderId = 0;
				w.joinedPass = -1;
				w.role = GaWing.SOLO;
				w.rank = 0;
				w.size = 1;
				w.hold = false;
				w.leadRun = false;
				w.inRun = false;
				p.leadTarget = null;
				continue;
			}
			if (w.leaderId != lead) {
				w.leaderId = lead;
				w.joinedPass = -1;
				w.inRun = false;
			}
			java.util.List<Long> members = book.members(lead);
			w.family = GaFlight.family(lp.loadout);
			w.size = members.size();
			w.rank = book.rankOf(row.getKey());
			if (lead == row.getKey()) {
				w.role = GaWing.LEAD;
				p.leadTarget = null;
				boolean running = GaFlight.inRun(p.memory.phase);
				if (running) book.assembled(lead, t);
				TacV axis = GaFlight.axis(p.last.pos, p.last.vel, p.target != null, p.target == null ? TacV.ZERO : TacSense.v(p.target.pos));
				boolean formed = true;
				for (long id : members) {
					GaPilot o = PILOTS.get(id);
					if (id == lead || o == null) continue;
					if (w.family == GaFlight.BOMB && GaFlight.family(o.loadout) == GaFlight.DIVE) w.mixedStrike = true;
					if (o.last == null || o.flight.inRun || !GaFlight.inSlot(o.last.pos, p.last.pos, axis, book.rankOf(id), w.family)) formed = false;
				}
				if (formed && !running) book.markReady(lead);
				w.hold = w.size > 1 && !running && !book.ready(lead) && t - book.assembleSince(lead) < GaFlight.ASSEMBLE_MAX;
			} else {
				w.role = GaWing.WING;
				w.lpos = lp.last.pos;
				w.lvel = lp.last.vel;
				w.leadRun = GaFlight.inRun(lp.memory.phase);
				w.runBearing = lp.memory.diveBearing;
				w.leadPass = lp.memory.passes;
				p.leadTarget = lp.target;
			}
		}
	}

	/** Read the live allegiance once per book update. Campaign board team names identify individual hulls. */
	private static String strikeTeam(ServerLevel l, GaPilot p, String zone) {
		if (p.jdam || p.nuke || p.cbu || com.yourname.radaraddon.ai.AiFeud.peer(l, p.shipId) != 0) return "";
		if (zone != null) {
			var unit = com.yourname.radaraddon.campaign.CampaignRuntime.unit(l, p.shipId);
			return unit == null ? "" : "faction:" + unit.faction;
		}
		if (!(VsPhysics.loadedShipById(l, p.shipId) instanceof org.valkyrienskies.core.api.ships.ServerShip vs)) return "";
		var network = vs.getAttachment(com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork.class);
		var info = network == null ? null : network.getAttachedData().get(com.verr1.taov.util.TaovAISpawningUtils.AI_INFO);
		return info == null ? "" : info.team;
	}

	/** The formation book of a world (commands), or null. */
	static GaFlightBook book(String world) {
		return BOOKS.get(world);
	}

	/**
	 * Hook for the campaign's control-zone side mission (user 10-25 "要留打击节点中心"): the nuke ship {@code sid} (jh17-nuke, flown by this
	 * AI) attacks the fixed point {@code center} (a CampaignNode's pos) instead of what it sees, and its bomb strikes the campaign
	 * (AiNukeTag.NODE: CampaignNuke). Returns why not, or null.
	 */
	public static String nukeAt(ServerLevel l, long sid, net.minecraft.world.phys.Vec3 center) {
		if (center == null || !Double.isFinite(center.lengthSqr())) return "坐标无效";
		GaPilot p = PILOTS.get(sid);
		if (p == null) return "船" + sid + " 不由对地攻击 AI 驾驶";
		if (!p.nuke) return "船" + sid + " 不是核弹型（jh17-nuke）";
		if (p.nukesLeft <= 0) return "船" + sid + " 的核弹已投出";
		p.strikeAt(center);
		return null;
	}

	/**
	 * CZ-1: fly the campaign hull {@code sid} with {@code loadout} (GaRoster.loadout) for CampaignAiPilots. Skips TacDriver.eligible's
	 * campaign refusal only (the campaign wants this hull flown); the other rules stand. Returns why not, or null.
	 */
	public static String adopt(ServerLevel l, long sid, int loadout) {
		Object ship = VsPhysics.shipById(l, sid);
		if (ship == null || !VS2ReflectionHelper.isShipInDimension(ship, l)) return "船未加载或不在本维度";
		if (SPENT.contains(sid)) return "核弹已投，任务已结束";
		if (PILOTS.containsKey(sid)) return ADOPTED.contains(sid) ? null : "已由名单接管";
		if (TacRoster.tacActive(sid)) return "战术 AI 在飞";
		if (HeliRoster.flies(sid)) return "攻击直升机 AI 在飞";
		if (TaovAirFlightBridge.flightParams(l, ship) == null) return "船上没有 TAOV 飞控（ai_flight）";
		PILOTS.put(sid, new GaPilot(sid, loadout));
		WORLD.put(sid, TaovAirFlightBridge.worldKey(l));
		ADOPTED.add(sid);
		GaRoster.activate(sid, true);
		RadarAddonMod.LOGGER.info("Ground-attack AI takes campaign ship {} (loadout {})", sid, loadout);
		return null;
	}

	/**
	 * PL-014 R6: fly a player-summoned friendly support hull {@code sid} (radionet.AirSupportOps) with {@code loadout}: orbit {@code anchor},
	 * targets from {@link GaSupport#scan} only, never in a formation, never taken by the scan. Same refusals as {@link #adopt}. Null = flying.
	 */
	public static String support(ServerLevel l, long sid, int loadout, net.minecraft.world.phys.Vec3 anchor) {
		if (anchor == null || !Double.isFinite(anchor.x) || !Double.isFinite(anchor.z)) return "盘旋中心无效";
		Object ship = VsPhysics.shipById(l, sid);
		if (ship == null || !VS2ReflectionHelper.isShipInDimension(ship, l)) return "船未加载或不在本维度";
		if (PILOTS.containsKey(sid)) return SUPPORT.contains(sid) ? null : "已由其他对地攻击任务驾驶";
		String no = refusal(l, ship, sid);
		if (no != null) return no;
		GaPilot p = new GaPilot(sid, loadout);
		p.support = new GaSupport(sid, anchor);
		PILOTS.put(sid, p);
		WORLD.put(sid, TaovAirFlightBridge.worldKey(l));
		SUPPORT.add(sid);
		GaRoster.activate(sid, true);
		GaSupport.kick(l, ship, GaPilot.CRUISE);
		RadarAddonMod.LOGGER.info("Ground-attack AI flies player support ship {} (loadout {})", sid, loadout);
		return null;
	}

	/**
	 * PA-4: fly transport {@code sid} at {@code zone} on heading {@code headingDeg} (degrees, 0 = +Z).
	 * Null means this driver has the hull. The run starts immediately ({@link GaDropOrder#since}).
	 */
	public static String drop(ServerLevel l, long sid, net.minecraft.world.phys.Vec3 zone, double headingDeg) {
		if (zone == null || !Double.isFinite(zone.x) || !Double.isFinite(zone.z) || !Double.isFinite(headingDeg)) return "空投点无效";
		Object ship = VsPhysics.shipById(l, sid);
		if (ship == null || !VS2ReflectionHelper.isShipInDimension(ship, l)) return "船未加载或不在本维度";
		if (PILOTS.containsKey(sid)) return DROP.contains(sid) ? null : "已由其他对地攻击任务驾驶";
		String no = refusal(l, ship, sid);
		if (no != null) return no;
		GaPilot p = new GaPilot(sid, 0);
		GaDropOrder order = new GaDropOrder(new TacV(zone.x, zone.y, zone.z), Math.toRadians(headingDeg));
		order.since = l.getGameTime() / 20.0;
		order.anyAboard = true;
		p.drop = order;
		PILOTS.put(sid, p);
		WORLD.put(sid, TaovAirFlightBridge.worldKey(l));
		DROP.add(sid);
		GaRoster.activate(sid, true);
		RadarAddonMod.LOGGER.info("[PA4] ground-attack AI flies transport {} toward ({}, {})", sid, Math.round(zone.x), Math.round(zone.z));
		return null;
	}

	/** PA-4: keep the blueprint scan off a transport until {@link #drop} takes it. Same tick as the spawn. */
	public static void reserveDrop(long sid) {
		if (sid > 0L && !PILOTS.containsKey(sid)) DROP.add(sid);
	}

	/** PA-4: the drop order of a transport flown here, or null. */
	public static GaDropOrder dropOf(long sid) {
		GaPilot p = DROP.contains(sid) ? PILOTS.get(sid) : null;
		return p == null ? null : p.drop;
	}

	/** PA-4: stop flying a transport. The airdrop side deletes the ship. */
	public static void endDrop(ServerLevel l, long sid, String why) {
		DROP.remove(sid);
		if (!PILOTS.containsKey(sid)) return;
		drop(l, sid, VsPhysics.shipById(l, sid), why);
	}

	/**
	 * PL-014 R6: a support hull TAOV just built: keep the blueprint scan off it until {@link #support} takes it (or {@link #endSupport}).
	 * Same server tick as the spawn, so the scan cannot have taken it first.
	 */
	public static void reserveSupport(long sid) {
		if (sid > 0L && !PILOTS.containsKey(sid)) SUPPORT.add(sid);
	}

	/** PL-014 R6: the support state of a hull flown here, or null. */
	public static GaSupport supportOf(long sid) {
		GaPilot p = SUPPORT.contains(sid) ? PILOTS.get(sid) : null;
		return p == null ? null : p.support;
	}

	/**
	 * PL-014 R6: next pass on {@code point} (a VS hull within GaSupport.LOCK_R that GaSupport would take is locked instead). Null = accepted.
	 */
	public static String supportStrike(ServerLevel l, long sid, net.minecraft.world.phys.Vec3 point) {
		GaSupport s = supportOf(sid);
		GaPilot p = s == null ? null : PILOTS.get(sid);
		if (p == null) return "不是盘旋中的队友机";
		return s.callStrike(l, VsPhysics.shipById(l, sid), p, point, l.getGameTime());
	}

	/** PL-014 R6: stop flying a support hull (the radio side then removes it). */
	public static void endSupport(ServerLevel l, long sid, String why) {
		if (!SUPPORT.remove(sid)) return;
		drop(l, sid, VsPhysics.shipById(l, sid), why);
	}

	/** CZ-1: hand an adopted campaign hull back (to the campaign's own stick); nothing for a hull this driver did not adopt. */
	public static void disown(ServerLevel l, long sid, Object ship, String why) {
		if (ADOPTED.remove(sid)) drop(l, sid, ship, why);
	}

	/** The AI flying this hull has a target of its own (CampaignFront's no-target timer). */
	public static boolean hasTarget(long sid) {
		GaPilot p = PILOTS.get(sid);
		return p != null && p.target != null;
	}

	/** CZ-1, the campaign's nuke mission: -1 not flown here, 0 carrying, 1 pulling up (TOSS), 2 bomb away. */
	public static int nukeStatus(long sid) {
		GaPilot p = PILOTS.get(sid);
		if (p == null || !p.nuke) return -1;
		return p.nukesLeft <= 0 ? 2 : p.memory.phase == GaMode.TOSS || p.memory.mode == GaMode.TOSS ? 1 : 0;
	}

	/** Game tick the nuke left this hull, or -1 (the campaign starts the fall clock there, not at its once-a-second check). */
	public static long nukeReleasedAt(long sid) {
		GaPilot p = PILOTS.get(sid);
		return p == null || !p.nuke ? -1 : p.nukeAt;
	}

	/** Loaded ground height (MOTION_BLOCKING; the sea surface) under x, z, as the pilots see it. */
	public static double groundAt(ServerLevel l, double x, double z) {
		return TacSense.ground(l, x, z);
	}

	/** Why this hull may not be flown by the ground-attack AI, or null when it may. */
	public static String refusal(ServerLevel l, Object ship, long sid) {
		if (TacRoster.tacActive(sid)) return "战术 AI 在飞";
		if (HeliRoster.flies(sid)) return "攻击直升机 AI 在飞";
		return TacDriver.eligible(l, ship, sid);
	}

	static void enrol(ServerLevel l, String world) {
		for (Object ship : VS2ReflectionHelper.getAllShips(l)) {
			long sid = VS2ReflectionHelper.getShipId(ship);
			if (sid <= 0L || !VS2ReflectionHelper.isShipInDimension(ship, l) || ADOPTED.contains(sid)) continue;
			if (SUPPORT.contains(sid) || DROP.contains(sid)) continue; // support hulls and PA-4 transports are not taken by the scan
			boolean have = PILOTS.containsKey(sid);
			boolean want = GaRoster.named(sid) || GaRoster.listed(AiInfoName.of(ship));
			if (want && !have && !SPENT.contains(sid) && refusal(l, ship, sid) == null) {
				PILOTS.put(sid, new GaPilot(sid, GaRoster.loadout(AiInfoName.of(ship))));
				WORLD.put(sid, world);
				GaRoster.activate(sid, true);
				RadarAddonMod.LOGGER.info("Ground-attack AI takes ship {} ({})", sid, AiInfoName.of(ship));
			} else if (have && world.equals(WORLD.get(sid)) && (!want || refusal(l, ship, sid) != null)) {
				drop(l, sid, ship, want ? refusal(l, ship, sid) : "已从名单移除");
			}
		}
	}

	static void drop(ServerLevel l, long sid, Object ship, String why) {
		GaPilot p = PILOTS.remove(sid);
		if (p != null) p.release(l, ship, why);
		WORLD.remove(sid);
		GaRoster.activate(sid, false);
	}

	/** /radar_ai strike on: name the hull and start now; returns the refusal (the name is kept) or null. */
	public static String start(ServerLevel l, long sid) {
		GaRoster.name(sid, true);
		Object ship = VsPhysics.shipById(l, sid);
		if (SPENT.contains(sid)) return "核弹已投，任务已结束";
		String no = refusal(l, ship, sid);
		if (no != null || PILOTS.containsKey(sid)) return no;
		PILOTS.put(sid, new GaPilot(sid, GaRoster.loadout(AiInfoName.of(ship))));
		WORLD.put(sid, TaovAirFlightBridge.worldKey(l));
		GaRoster.activate(sid, true);
		return null;
	}

	public static void stop(ServerLevel l, long sid) {
		drop(l, sid, VsPhysics.shipById(l, sid), "指令关闭");
	}

	public static GaPilot pilot(long sid) {
		return PILOTS.get(sid);
	}

	/** A real pool return ends this sortie, including its loadout and formation identity. */
	public static void returnedToPool(long sid) {
		var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
		if (server == null) return;
		if (!server.isSameThread()) { server.execute(() -> returnedToPool(sid)); return; }
		if (!com.yourname.radaraddon.arena.TaovAiBridge.availableNow().contains(sid)) return;
		if(SUPPORT.contains(sid))com.yourname.radaraddon.radionet.AirSupportOps.losingPilot(server.overworld(),sid);
        String world = WORLD.remove(sid);
		if (world != null) for (ServerLevel level : server.getAllLevels()) {
			if (!world.equals(TaovAirFlightBridge.worldKey(level))) continue;
			com.yourname.radaraddon.compat.taov.TaovPilotAuthority.release(world, sid,
					com.yourname.radaraddon.compat.taov.TaovPilotOwner.PROGRAM, level.getGameTime(), "攻击机回池");
		}
		PILOTS.remove(sid);
		SPENT.remove(sid);
		SUPPORT.remove(sid);
		DROP.remove(sid);
		if (ADOPTED.remove(sid)) CampaignAiPilots.letGo(sid);
		for (GaFlightBook book : BOOKS.values()) book.forget(sid);
		GaRoster.activate(sid, false);
		GaRoster.name(sid, false);
	}

	@SubscribeEvent
	public static void onStop(ServerStoppingEvent e) {
		PILOTS.clear();
		WORLD.clear();
		SPENT.clear();
		ADOPTED.clear();
		SUPPORT.clear();
		DROP.clear();
		BOOKS.clear();
		GaSense.forgetPlayers();
		GaAgmStock.reset();
		GaRoster.reset();
	}
}
