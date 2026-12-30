package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.ai.ground.tac.GroundTrack;
import com.yourname.radaraddon.ai.ground.tac.GroundMode;
import com.yourname.radaraddon.ai.ground.GroundRoadNet;
import com.yourname.radaraddon.ai.ground.GroundTacSight;
import com.yourname.radaraddon.ai.ground.GroundTacSense;
import com.yourname.radaraddon.ai.ground.GroundTacUnit;
import com.yourname.radaraddon.ai.ground.GroundTerrainLevel;
import com.yourname.radaraddon.ai.ground.body.GroundBlueprint;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.body.GroundTurretWhy;
import com.yourname.radaraddon.ai.ground.camp.GroundCampLedger;
import com.yourname.radaraddon.ai.ground.camp.GroundCampPlan;
import com.yourname.radaraddon.ai.ground.camp.GroundCampPlatoons;
import com.yourname.radaraddon.ai.ground.camp.GroundCampRules;
import com.yourname.radaraddon.ai.ground.gun.GroundGunEntry;
import com.yourname.radaraddon.ai.ground.gun.GroundGunRegistry;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.ai.ground.nav.GroundContact;
import com.yourname.radaraddon.campaign.siege.SiegeRoadPad;
import com.yourname.radaraddon.limb.StalkerCore;
import com.yourname.radaraddon.ai.ground.body.GroundS50Site;
import com.yourname.radaraddon.campaign.siege.SiegeSpotCheck;
import com.yourname.radaraddon.campaign.siege.SiegeSpotPatch;
import com.yourname.radaraddon.campaign.siege.SiegeSpotSearch;
import com.yourname.radaraddon.campaign.siege.SiegeSightings;
import com.yourname.radaraddon.campaign.siege.SiegeTankPlan;
import com.yourname.radaraddon.ai.ground.nav.GroundNavBudget;
import com.yourname.radaraddon.ai.ground.nav.GroundNavMap;
import com.yourname.radaraddon.ai.ground.nav.GroundNavPilot;
import com.yourname.radaraddon.ai.ground.nav.GroundNavRules;
import com.yourname.radaraddon.ai.ground.nav.GroundPlatoon;
import com.yourname.radaraddon.ai.ground.nav.GroundReservations;
import com.yourname.radaraddon.ai.ground.tac.GroundRoadGraph;
import com.yourname.radaraddon.ai.ground.tac.GroundSightBudget;
import com.yourname.radaraddon.ai.ground.tac.GroundTacRules;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackRowWatch;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.campaign.contest.ContestGroundPlan;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * GV-5 L8 (PL-007): the campaign's node T-72s as real GV-1…GV-4 ground AI tanks. Overworld only (DIM-1), main thread, driven once per
 * campaign tick from {@link CampaignRuntime} (so it pauses with the campaign: no players / paused → no tick, hulls held static by
 * {@code CampaignBodies.holdAll}).
 * <ul>
 * <li><b>Platoons</b>: a node's live T-72s, sorted by contact, split into GV-2 platoons of ≤ 4 ({@link GroundCampPlatoons}); a platoon is
 * real or virtual as a whole ({@link GroundCampPlan}: real within {@code liveNear} of a player, virtual past {@code liveFar} for 30 s when
 * idle and unhit; at most {@code maxLive} real tanks).</li>
 * <li><b>Real</b>: each tank is a GV-3 blueprint hull built by {@link GroundTankSpawner} at its virtual position (spot search, old T-72
 * wrecks in the footprint cleared like the old pad), with the {@code ground_ai_core}, a {@link GroundTacUnit} per hull, the GV-2
 * formation and GV-4 share per platoon, home = the unit's home, march = the node while it is under attack. Chunks: {@link AiFarKeep}
 * follow / lead / terrain tickets (bounded corridor), released when the platoon goes virtual.</li>
 * <li><b>Virtual</b>: no hull, no chunks: a {@code GroundVirtualMarch} along the zone's RD-1 road graph, a second at a time.</li>
 * <li><b>Reload</b>: a LIVE unit with a hull id gets its runtime back ({@code gvTel} or a TEL scan → {@link GroundGunRegistry#attach}, a new
 * GV-4 unit); never a second build; a hull that does not come back in {@code attachGraceTicks} → virtual. A build cut by a stop
 * ({@code gvBuild}) is deleted on load.</li>
 * <li><b>Old saves</b>: CampaignScars retires the old static T-72 and its recorded foundation.
 * Switching ground AI off retires normal node tanks without laying a block.</li>
 * <li><b>Damage</b>: same ledger as the old T-72 — a CBC round on the hull charges the same kinetic damage
 * ({@link CampaignCbcHits#kinetic}), track hits break the belt (TR-4 → {@link TrackRowWatch} → immobile), only the original T-72 leaves a
 * burning {@code campaign_t72} wreck ({@link #died}).</li>
 * </ul>
 * Top-level class (event subscriber), no lambdas on the tick path.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CampaignGroundTanks {
	public static final String BLUEPRINT = "t72";

    // The existing saved campaign key survives unload, rejoin and virtual travel.
    static String hullModel(CampaignUnit u) {
        // The saved blueprint selects the chassis independently of the armor category.
        if(CityDefense.N1000.equals(u.blueprint))return "n1000";
        if(CityDefense.N90.equals(u.blueprint))return "n90m";
        if(CityDefense.Z90.equals(u.blueprint))return "z90m";
        if(CityDefense.N54.equals(u.blueprint))return "n54";
        if(CityDefense.S50.equals(u.blueprint))return "s50";
        if(CityDefense.IFV.equals(u.blueprint))return "ifv8";
        // Preserve existing hulls and wrecks only. A virtual unit must build an active model.
        return u.shipId>0 || !u.alive() ? BLUEPRINT : "n90m";
    }

	/** Siege variants share the armor ledger, but the legacy wreck block depicts only the original hull. */
	static boolean usesLegacyWreck(CampaignUnit u) {
		return u.kind != CampaignKind.ARMOR || BLUEPRINT.equals(hullModel(u));
	}

	public static final String HOLD_TASK = "GV_HOLD";
	/** Saved on a dead T-72 (its diagnostic) once its wreck was laid. */
	static final String WRECK_LAID = "gv_wreck";
	static final int PILOTS = 16;
	static final GroundCampRules RULES = new GroundCampRules();
    static {
        RULES.liveNear=220;
        RULES.liveFar=Math.nextDown(280.0);
        RULES.farHoldTicks=0;
        RULES.keepAfterHitTicks=0;
    }
	private static final Map<UUID, CampaignGroundTank> TANKS = new HashMap<>();
	private static final Map<Long, CampaignGroundPlatoon> PLATOONS = new HashMap<>();
	private static final Map<Integer, GroundRoadNet> ROADS = new HashMap<>();
	private static final Map<Integer, Long> ROADS_AT = new HashMap<>();
	/** Builds abandoned in flight and the unit each was for (parallel lists; see {@link #abandon}). */
	private static final List<GroundTankBuild> ABANDONED = new ArrayList<>();
	private static final List<UUID> ABANDONED_BY = new ArrayList<>();
	private static final boolean[] PILOT_USED = new boolean[PILOTS];
	private static final GroundContact[] CONTACTS = new GroundContact[PILOTS];
	private static final GroundTacUnit[] MATES = new GroundTacUnit[4];
	/** Platoons in a fixed order (rebuilt each second) for the rotating per-tick order, and one platoon's tanks with a pilot. */
	private static final List<CampaignGroundPlatoon> ORDER = new ArrayList<>();
	private static final CampaignGroundTank[] READY = new CampaignGroundTank[4];
	private static ServerLevel world;
	private static GroundTerrainLevel terrain;
	private static GroundNavRules navRules;
	private static GroundNavMap map;
	private static GroundReservations reservations;
	private static GroundNavBudget navBudget;
	private static GroundSightBudget sightBudget;
	private static GroundTacSight sight;
	private static GroundTacRules tacRules;
	/**
	 * GV-8 turret breaker (runtime only; a restart tries again): builds in a row whose turret would not assemble, breaker trips in a row,
	 * campaign clock until which ground AI pauses like {@code ground_ai 0} (no static fallback), and the last failure's reason.
	 */
	static int turretFailsInRow, turretTrips;
	static long pauseUntil = Long.MIN_VALUE;
	static String pauseWhy = "";
	/** Report: ticks with live tanks, director ns over them, the worst tick, rays used, denied at the last report. */
	static long statTicks, statNanos, statWorst, statRays, statRayMax, statDenied0;

	static {
		for (int i = 0; i < CONTACTS.length; i++) CONTACTS[i] = new GroundContact();
	}

	private CampaignGroundTanks() {
	}

	/** The campaign runs its T-72s as ground AI tanks (config ground_ai, default 0), unless the GV-8 turret breaker paused it. */
	public static boolean enabled(CampaignSavedData d) {
		return d.config.get("ground_ai") >= 0.5 && d.clock >= pauseUntil;
	}

	/** GV-8: a build whose hull was made but whose turret would not assemble; three in a row pause ground AI (no static fallback). */
	private static void turretFailed(CampaignSavedData d, CampaignGroundTank rt, String why) {
		turretFailsInRow++;
		if (!GroundCampLedger.turretTrips(RULES, turretFailsInRow)) return;
		long pause = GroundCampLedger.turretPause(RULES, turretTrips);
		turretTrips++;
		turretFailsInRow = 0;
		pauseUntil = d.clock + pause;
		pauseWhy = why;
		RadarAddonMod.LOGGER.warn("[GV-8] {} armor turrets in a row did not assemble (last: armor {} {}): ground AI paused {} s, node tanks stood down",
				RULES.turretTripFails, rt.contact, why, pause / 20);
	}

	/** GV-8: the turret breaker's status line (empty when it is closed). */
	static String pauseStatus(CampaignSavedData d) {
		if (d.clock >= pauseUntil) return "";
		return String.format(Locale.ROOT, "炮塔装配连续失败，地面 AI 暂停 %d s（节点坦克暂停）：%s", (pauseUntil - d.clock) / 20, pauseWhy);
	}

	/**
	 * This unit is a ground AI tank (not a static block) under the current config. PL-016 S5: a town's defending tank always is (it
	 * exists only during a siege and is never laid as a static block, whatever ground_ai says).
	 */
	public static boolean owns(CampaignSavedData d, CampaignUnit u) {
		return u != null && u.kind == CampaignKind.ARMOR && (enabled(d) || CampaignSiegeTanks.siege(u) || CampaignContestGround.contest(u));   // CZ-G: so is a stronghold's counterattack tank
	}

	/** The zone whose road net a tank marches on: a town defender's town zone, a counterattack tank's site zone (CZ-G), else its node's. */
	private static int zoneOf(CampaignSavedData d, CampaignUnit u) {
		if (CampaignSiegeTanks.siege(u)) return CampaignSiegeTanks.roadZone(u);
		if (CampaignContestGround.contest(u)) return CampaignContestGround.zone(d, u);
		return CampaignRuntime.zoneOf(d, u.node);
	}

	// ------------------------------------------------------------------ tick

	/** One campaign tick (CampaignRuntime.run, overworld, campaign enabled and not held). */
	static void tick(ServerLevel l, CampaignSavedData d) {
		if (l.dimension() != Level.OVERWORLD || !VS2ReflectionHelper.isLiveMinecraftLevel(l)) return;
		if (d.clock % 20 == 0) CampaignSiegeTanks.tick(l, d);   // PL-016 S5: town defenders in / home, before the plan groups them
		if (d.clock % 20 == 0) CampaignContestGround.tick(l, d);   // CZ-G: a stronghold's counterattack tanks (and squads) in / home
		boolean all = enabled(d);
		// PL-016 S5: a town's defenders run as ground AI under ground_ai 0 too (only node tanks stand down). The turret
		// breaker no longer deletes them (11-12 audit: every town tank vanished in sight after three failed turrets): those standing
		// keep fighting, none is built while it is open (stepOwnBuilds)
		boolean siege = CampaignSiegeTanks.any(d) || CampaignContestGround.any(d);   // CZ-G: counterattack tanks run under ground_ai 0 too
		if (!all) {
			if (d.clock % 20 == 0 && nodeTanksRunning(d, siege)) revertAll(l, d, siege);
            // A temporary assembly breaker keeps its platoons. An explicit switch-off leaves no phantom contacts.
            if (d.clock%20==0 && d.config.get("ground_ai")<0.5) {
                for (CampaignUnit u : d.units.values()) {
                    if (!CampaignVehicles.nodeTank(u) || u.retired || u.shipId!=0 || u.gvBuild!=0 || TANKS.containsKey(u.id)) continue;
                    u.retired=true;
                    u.pending=new net.minecraft.nbt.CompoundTag();
                    d.setDirty();
                }
            }
			sweepAbandoned(l, d);   // builds cut by the switch still end later: their hulls go then
			if (!siege) return;
		}
		if (!ensureWorld(l)) return;
		long t0 = System.nanoTime();
		navBudget.beginTick();
		sightBudget.beginTick();
		if (d.clock % 20 == 0) plan(l, d, all);
		stepBuilds(l, d);
		boolean any = false;
		// rotating start (platoons, then tanks in tickPlatoon): the shared GV-2 local / 1 ms budget is not always spent before the same tank
		int np = ORDER.size();
		long rot = l.getGameTime();
		for (int k = 0; k < np; k++) {
			CampaignGroundPlatoon p = ORDER.get((int) ((k + rot) % np));
			if (p.real) any |= tickPlatoon(l, d, p);
		}
		if (any) {
			long dt = System.nanoTime() - t0;
			statTicks++;
			statNanos += dt;
			statWorst = Math.max(statWorst, dt);
			int used = sightBudget.raysUsed();
			statRays += used;
			statRayMax = Math.max(statRayMax, used);
		}
	}

	private static boolean ensureWorld(ServerLevel l) {
		if (world == l && map != null) return true;
		clear();
		terrain = GroundTerrainLevel.of(l);
		sight = GroundTacSight.of(l);
		if (terrain == null || sight == null) return false;
		world = l;
		navRules = new GroundNavRules(GroundModel.T72);
		terrain.tracked(7);
        map = new GroundNavMap(terrain, navRules);
		reservations = new GroundReservations(PILOTS);
		navBudget = new GroundNavBudget();
		navBudget.nanosPerTick = RULES.navNanosPerTick;
		sightBudget = new GroundSightBudget();
		sightBudget.raysPerTick = RULES.raysPerTick;
		sightBudget.coarsePerTick = RULES.coarsePerTick;
		tacRules = new GroundTacRules();
		return true;
	}

	// ------------------------------------------------------------------ once a second: structure, migration, attach, decisions, march

	/** all: every campaign T-72 (ground_ai 1); false: only the towns' defenders (PL-016 S5 under ground_ai 0). */
	private static void plan(ServerLevel l, CampaignSavedData d, boolean all) {
		// node groups → platoons (sorted by contact, even split). PL-016 S5: a town's defenders group by town and sector instead
		// (SiegeTankPlan.groupKey, negative: no node), so the node rule below never sends them to a node
		Map<Integer, List<CampaignUnit>> groups = new HashMap<>();
		Set<UUID> alive = new HashSet<>();
		for (CampaignUnit u : d.units.values()) {
			if (u.kind != CampaignKind.ARMOR || !u.alive() || u.awaitingLift) continue;
			boolean contest = CampaignContestGround.contest(u);
			if (!all && !CampaignSiegeTanks.siege(u) && !contest) continue;
			alive.add(u.id);
			// CZ-G: a stronghold's counterattack tanks group by site (a negative key of their own, ContestGroundPlan.key)
			int key = contest ? com.yourname.radaraddon.campaign.contest.ContestGroundPlan.key(com.yourname.radaraddon.campaign.contest.ContestGroundPlan.siteOf(u.group))
					: com.yourname.radaraddon.campaign.siege.SiegeTankPlan.groupKey(u.node, u.group, u.siegeSector);
			List<CampaignUnit> g = groups.get(key);
			if (g == null) {
				g = new ArrayList<>();
				groups.put(key, g);
			}
			g.add(u);
		}
		for (Iterator<Map.Entry<UUID, CampaignGroundTank>> it = TANKS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, CampaignGroundTank> e = it.next();
			if (alive.contains(e.getKey())) continue;
			CampaignGroundTank rt = e.getValue();
			CampaignUnit u = d.units.get(e.getKey());
			drop(l, d, u, rt, u != null && !u.retired);
			it.remove();
		}
		Set<Long> keys = new HashSet<>();
		for (Map.Entry<Integer, List<CampaignUnit>> g : groups.entrySet()) {
			List<CampaignUnit> list = g.getValue();
			list.sort(CampaignGroundOrder.INSTANCE);
			int[] a = GroundCampPlatoons.assign(list.size(), RULES.platoonMax);
			CampaignNode n = d.nodes.get(g.getKey());
			for (CampaignGroundPlatoon p : PLATOONS.values()) if (p.node == g.getKey()) p.members.clear();
			for (int i = 0; i < list.size(); i++) {
				CampaignUnit u = list.get(i);
				long key = g.getKey() * 16L + a[2 * i];
				CampaignGroundPlatoon p = PLATOONS.get(key);
				if (p == null) {
					p = new CampaignGroundPlatoon(key, g.getKey());
					PLATOONS.put(key, p);
				}
				keys.add(key);
				CampaignGroundTank rt = TANKS.get(u.id);
				if (rt == null) {
					rt = new CampaignGroundTank(u.id, u.contact);
					TANKS.put(u.id, rt);
				}
				rt.platoon = key;
				rt.rank = a[2 * i + 1];
				p.members.add(rt);
				p.zone = zoneOf(d, u);
				p.contest = CampaignContestGround.contest(u);
				if (rt.rank == 0) {
					p.homeX = u.home.x;
					p.homeZ = u.home.z;
				}
				p.lastHit = Math.max(p.lastHit, u.lastHit);
				migrate(l, d, n, u);
				orphanBuild(l, d, u, rt);
				if (u.live() && rt.tac == null && !rt.stalker && rt.build == null) {
					attach(l, d, u, rt);
					if (u.live()) p.real = true;   // a reloaded real platoon stays real
				}
			}
			// PL-016 S5: a defenders' platoon (negative key) goes for a player near it in its town, else to its sector's seed (user 11-12:
			// with the seed alone they reached it and stood still for the whole siege); node platoons as before
			for (CampaignGroundPlatoon p : PLATOONS.values()) {
				if (p.node != g.getKey() || !keys.contains(p.key)) continue;
				if (g.getKey() < 0) {
					CampaignUnit lead = p.members.isEmpty() ? null : d.units.get(p.members.get(0).unit);
					String[] why = {""};
					// CZ-G: a counterattack platoon goes for the players in its stronghold (CampaignContestGround), a defenders' platoon as S5
					double[] goal = lead == null ? null : p.contest ? CampaignContestGround.platoonGoal(d, lead, p.goalX, p.goalZ, why)
							: CampaignSiegeTanks.platoonGoal(lead, p.goalX, p.goalZ, why);
					p.goalX = goal != null ? goal[0] : Double.NaN;
					p.goalZ = goal != null ? goal[1] : Double.NaN;
					if (!why[0].equals(p.siegeWhy)) {
						p.siegeWhy = why[0];
						RadarAddonMod.LOGGER.info(p.contest ? "[Contest] platoon {} ({} tanks, {}): {}{}" : "[Siege] S5 platoon {} ({} tanks, {}): {}{}", p.key, p.members.size(), p.real ? "real" : "virtual", why[0],
								goal == null ? "" : String.format(Locale.ROOT, " - goal %.0f,%.0f", goal[0], goal[1]));
					}
					continue;
				}
				p.goalX = n != null && n.battleStart >= 0 && !n.disabled ? n.pos.x : Double.NaN;
				p.goalZ = n != null && n.battleStart >= 0 && !n.disabled ? n.pos.z : Double.NaN;
			}
		}
		for (Iterator<CampaignGroundPlatoon> it = PLATOONS.values().iterator(); it.hasNext(); ) if (!keys.contains(it.next().key)) it.remove();
		ORDER.clear();
		ORDER.addAll(PLATOONS.values());
		// road nets per zone
		for (CampaignGroundPlatoon p : PLATOONS.values()) {
			Long at = ROADS_AT.get(p.zone);
			if (at != null && d.clock - at < RULES.roadRefreshTicks) continue;
			ROADS_AT.put(p.zone, d.clock);
			GroundRoadNet net = ROADS.get(p.zone);
			if (net == null) {
				net = new GroundRoadNet();
				ROADS.put(p.zone, net);
			}
			net.refresh(l, p.zone);
		}
		// decisions
		List<CampaignGroundPlatoon> ps = new ArrayList<>(PLATOONS.values());
		int n = ps.size(), liveCount = 0;
        // Include aircraft height and protect the nearest member, not the platoon centroid.
        double[] closest=new double[n];
        java.util.Arrays.fill(closest,Double.POSITIVE_INFINITY);
        int[] members = new int[n];
		boolean[] live = new boolean[n], busy = new boolean[n], fighting = new boolean[n];
		long[] lastHit = new long[n], farSince = new long[n], retryAt = new long[n];
		for (int i = 0; i < n; i++) {
			CampaignGroundPlatoon p = ps.get(i);
			members[i] = p.members.size();
			live[i] = p.real;
			lastHit[i] = p.lastHit;
			farSince[i] = p.farSince;
			retryAt[i] = p.retryAt;
			for (CampaignGroundTank rt : p.members) {
				CampaignUnit u = d.units.get(rt.unit);
				if (u == null) continue;
				double distance=CampaignConvoys.distance(l,u.pos);
                if(CityDefense.N1000.equals(u.blueprint))distance*=RULES.liveNear/560.0;
                closest[i]=Math.min(closest[i],distance);
                if (rt.build != null || u.live() && rt.tac == null && !rt.stalker || pendingMigration(d, u)) busy[i] = true;
				if (rt.stalker && rt.tac != null && rt.tac.fighting()) fighting[i] = true;
                if (rt.stalker && airborneOrLocking(rt.shipId)) busy[i]=true;
				if (rt.build != null || u.live()) liveCount++;
			}
			// PL-016 S5 (11-06, after a reload: defenders built on the beach by the spawn): a defenders' platoon whose town is not on the
			// board (sectors still being cut after the reload) has no goal: it neither marches nor materializes until it is
			if (!p.real && !held(p)) virtualMarch(l, d, p);
		}
		int[] out = GroundCampPlan.byDistance(RULES,d.clock,n,members,live,busy,fighting,lastHit,farSince,retryAt,liveCount,closest);
		for (int i = 0; i < n; i++) {
			CampaignGroundPlatoon p = ps.get(i);
			p.farSince = farSince[i];
			if (out[i] == GroundCampPlan.MATERIALIZE && held(p)) {
				p.why = "守城坦克：城镇扇区未就绪，保持虚拟";
			} else if (out[i] == GroundCampPlan.MATERIALIZE) {
				p.real = true;
				p.why = "玩家接近：实体化";
			} else if (out[i] == GroundCampPlan.VIRTUALIZE) {
				// GV-11 (user log 11-02, creative, standing over the platoon): an OP-materialised platoon was deleted 30 s later as "no player
				// near" — presence counted only players the tanks may fight. Keep it while the OP hold runs or any non-spectator player
				// (creative included: watching, not a target) is within liveFar.
				if (p.holdUntil > d.clock) p.why = "OP 实体化：保留 " + (p.holdUntil - d.clock) / 20 + " s";
				else if (closest[i] < 280) p.why = "有玩家在看（创造 / 生存）：不回虚拟";
				else if (virtualizePlatoon(l, d, p)) p.why = "玩家远离：回虚拟";
			}
		}
	}

	/** PL-016 S5: a defenders' platoon (negative key) whose town is not posted: no goal, held virtual where it is. */
	private static boolean held(CampaignGroundPlatoon p) {
		return p.node < 0 && (Double.isNaN(p.goalX) || Double.isNaN(p.goalZ));
	}

	/** Old static T-72 (saves from before GV-5): take its block off the pad once its chunk is loaded; the pad stays for the hull. */
	private static void migrate(ServerLevel l, CampaignSavedData d, CampaignNode n, CampaignUnit u) {
		if (n == null || !n.blocks.containsValue(u.id)) return;
		for (Iterator<Map.Entry<BlockPos, UUID>> it = n.blocks.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<BlockPos, UUID> e = it.next();
			if (!u.id.equals(e.getValue())) continue;
			BlockPos p = e.getKey();
			if (!CampaignChunks.loaded(l, p)) continue;
			BlockState s = l.getBlockState(p);
			boolean t72 = s.getBlock() instanceof CampaignVehicleBlock;
			if (GroundCampLedger.removeStaticBlock(true, t72, t72 && s.getValue(CampaignVehicleBlock.WRECK))) l.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			it.remove();
			d.setDirty();
			RadarAddonMod.LOGGER.info("[GV-5] armor {} migrated from its static block at {} to a ground AI tank", u.contact, p.toShortString());
		}
	}

	static boolean pendingMigration(CampaignSavedData d, CampaignUnit u) {
		CampaignNode n = d.nodes.get(u.node);
		return n != null && n.blocks.containsValue(u.id);
	}

	/** A build cut off by a stop or crash left a hull no unit holds: delete it (never one a unit flies). */
	private static void orphanBuild(ServerLevel l, CampaignSavedData d, CampaignUnit u, CampaignGroundTank rt) {
		if (u.gvBuild == 0 || rt.build != null) return;
		if (abandonedInFlight(u.gvBuild)) return;
		long id = GroundCampLedger.orphanHull(u.gvBuild, u.shipId, false);
		u.gvBuild = 0;
		d.setDirty();
		if (id == 0) return;
		Object ship = VsPhysics.shipById(l, id);
		if (ship != null && !VsPhysics.knownElsewhere(l, ship)) {
			RadarAddonMod.LOGGER.warn("[GV-5] armor {}: deleting hull {} of a build cut off by a restart", u.contact, id);
			deleteUnitHull(l, u, id, 0L);
		}
	}

	/** Virtual platoon: march to the node under attack, else back home; the members' positions follow the column. */
	private static void virtualMarch(ServerLevel l, CampaignSavedData d, CampaignGroundPlatoon p) {
		if (p.members.isEmpty()) return;
		CampaignUnit lead = d.units.get(p.members.get(0).unit);
		if (lead == null || (CampaignFarShells.flags(l,lead)&2)!=0 || p.members.get(0).immobile || HOLD_TASK.equals(lead.task)) return;
		double gx = Double.isNaN(p.goalX) ? p.homeX : p.goalX, gz = Double.isNaN(p.goalZ) ? p.homeZ : p.goalZ;
        Vec3 shared=CampaignCitySiege.commanded(lead)?null:RegionOrders.location(l,"P"+p.key,0);
        if(shared!=null){gx=shared.x;gz=shared.z;}
		if (Math.hypot(gx - lead.pos.x, gz - lead.pos.z) < (CampaignCitySiege.commanded(lead)?8:30) && !p.march.active()) return;
		if (!p.march.active() || Math.hypot(p.march.goalX - gx, p.march.goalZ - gz) > 30.0) {
			GroundRoadNet net = p.node < 0 && !p.contest ? null : ROADS.get(p.zone);   // PL-016 S5: in town, straight; CZ-G: on the road net
			p.march.plan(net == null ? null : net.graph, lead.pos.x, lead.pos.z, gx, gz, RULES);
		}
		p.march.advance(1.0, RULES);
		double[] at = new double[3];
		for (CampaignGroundTank rt : p.members) {
			CampaignUnit u = d.units.get(rt.unit);
			if (u == null || u.live() || rt.build != null) continue;
			p.march.member(rt.rank, RULES, at);
			if (Double.isFinite(at[0] + at[1]) && (CampaignFarShells.flags(l,u)&2)==0) {
                u.farHeading=-Math.toDegrees(at[2]);
                int y=CampaignRoadQuery.deckY(l,(int)Math.floor(at[0]),(int)Math.floor(at[1]));
                Vec3 next=new Vec3(at[0],y==com.yourname.radaraddon.campaign.road.RoadDeck.NONE?u.pos.y:y+1,at[1]);
                u.vel=next.subtract(u.pos);
                u.pos=next;
            }
		}
		if (p.march.arrived()) p.march.clear();
		d.setDirty();
	}

	// ------------------------------------------------------------------ builds

	private static void stepBuilds(ServerLevel l, CampaignSavedData d) {
		sweepAbandoned(l, d);
		int active = ABANDONED.size();
		stepOwnBuilds(l, d, active);
	}

	/** Abandoned builds ({@link #abandon}): their hull is deleted when GV-3 ends them. */
	private static void sweepAbandoned(ServerLevel l, CampaignSavedData d) {
		for (int i = ABANDONED.size() - 1; i >= 0; i--) {
			GroundTankBuild b = ABANDONED.get(i);
			long sid = GroundTankSpawner.shipId(b);
			CampaignUnit u = ABANDONED_BY.get(i) == null ? null : d.units.get(ABANDONED_BY.get(i));
			if (u != null && sid > 0 && u.gvBuild == 0 && u.shipId != sid) {
				u.gvBuild = sid;   // a stop before it ends: the reload deletes it (orphanBuild)
				d.setDirty();
			}
			if (!GroundTankSpawner.done(b)) continue;
			ABANDONED.remove(i);
			ABANDONED_BY.remove(i);
			if (sid > 0 && (u == null || u.shipId != sid)
                    && (!GroundTankSpawner.blueprintOf(b).stalker() || b.sameStalker())) {
				GroundGunRegistry.forget(sid);
				deleteHull(l, sid, GroundTankSpawner.telYard(b) == null ? 0L : GroundTankSpawner.telYard(b).asLong());
			}
			if (u != null && u.gvBuild == sid) {
				u.gvBuild = 0;
				d.setDirty();
			}
		}
	}

	private static void stepOwnBuilds(ServerLevel l, CampaignSavedData d, int active) {
		for (CampaignGroundTank rt : TANKS.values()) if (rt.build != null) active++;
		for (CampaignGroundTank rt : TANKS.values()) {
			if (rt.build == null) continue;
			CampaignUnit u = d.units.get(rt.unit);
			GroundTankBuild b = rt.build;
			long sid = GroundTankSpawner.shipId(b);
			if (u != null && sid > 0 && u.gvBuild != sid) {
				u.gvBuild = sid;
				d.setDirty();
			}
			if (!GroundTankSpawner.done(b)) {
				if (d.clock - rt.buildAt > 400) RadarAddonMod.LOGGER.warn("[GV-5] armor {} build still running after 20 s", rt.contact);
				continue;
			}
			rt.build = null;
			CampaignGroundPlatoon p = PLATOONS.get(rt.platoon);
			// PL-016 11-08 (server log: the same two town defenders built and deleted every 0.5 s, 197 builds, TPS 12): "still wanted" is
			// owns() - ground_ai on, or a town's defender, which runs under ground_ai 0 too. enabled(d) alone said no to every defender
			// under ground_ai 0, so each finished hull was deleted as unwanted, with no failure counted and no back-off, and built again.
			int verdict = GroundCampLedger.buildDone(GroundTankSpawner.ok(b)
                    && (!GroundTankSpawner.blueprintOf(b).stalker() || b.ownsStalker()), u != null && u.alive(), p != null && p.real, owns(d, u));
			if (GroundTankSpawner.turretFailed(b)) turretFailed(d, rt, GroundTankSpawner.turretWhy(b));
			if (verdict != GroundCampLedger.BIND) {
				if (sid > 0 && (!GroundTankSpawner.blueprintOf(b).stalker() || b.sameStalker()))
                    deleteHull(l, sid, GroundTankSpawner.telYard(b) == null ? 0L : GroundTankSpawner.telYard(b).asLong());
				if (u != null) {
					u.gvBuild = 0;
					d.setDirty();
				}
				if (verdict == GroundCampLedger.DELETE_RETRY) {
					p.fails++;
					p.retryAt = d.clock + GroundCampLedger.retryDelay(RULES, p.fails);
					rt.why = "建造失败：" + (GroundTankSpawner.turretFailed(b) ? "炮塔没装上 " + GroundTankSpawner.turretWhy(b) + "（" + GroundTurretWhy.text(GroundTankSpawner.turretWhy(b)) + "）" : GroundTankSpawner.result(b));
					RadarAddonMod.LOGGER.warn("[GV-5] armor {} build failed: {}", rt.contact, GroundTankSpawner.result(b));
				} else if (p != null && p.real && u != null && u.alive()) {
					// deleted as unwanted while its platoon would start it again at once: never a tight build-delete loop, whatever the reason
					p.fails++;
					p.retryAt = d.clock + GroundCampLedger.retryDelay(RULES, p.fails);
					RadarAddonMod.LOGGER.warn("[GV-5] armor {} built but not wanted (ground_ai {}, town defender {}): hull {} deleted, next try in {} s",
							rt.contact, d.config.get("ground_ai"), CampaignSiegeTanks.siege(u), sid, (p.retryAt - d.clock) / 20);
				}
				continue;
			}
			u.shipId = sid;
			u.gvTel = GroundTankSpawner.telYard(b) == null ? 0 : GroundTankSpawner.telYard(b).asLong();
            if(!CampaignFarShells.bind(l,u,u.gvTel)){
                // Retain the completed handle and gvBuild. No second spawn, no tactics before restoration.
                rt.build=b;
                u.shipId=0;
                rt.why="等待船坞损伤格就绪";
                continue;
            }
            u.representation = "LIVE";
			u.gvBuild = 0;
			u.hullBlocks = 100;
			d.shipsChanged();
			d.setDirty();
			p.fails = 0;
			turretFailsInRow = 0;
			turretTrips = 0;
			createTac(l, u, rt, sid, GroundTankSpawner.telYard(b), GroundTankSpawner.blueprintOf(b));
			RadarAddonMod.LOGGER.info("[GV-5] {} {} is real: ship {}", hullModel(u), u.contact, sid);
		}
		if (d.clock < pauseUntil) return;   // GV-8 turret breaker open: no new builds (a town's defenders may still be running)
        boolean searchedStreet = false;
		for (CampaignGroundPlatoon p : PLATOONS.values()) {
			if (!p.real || d.clock < p.retryAt) continue;
			for (CampaignGroundTank rt : p.members) {
				if (active >= RULES.maxBuilding) return;
				CampaignUnit u = d.units.get(rt.unit);
				if (u == null || !GroundCampLedger.mayBuild(u.alive(), u.live(), u.shipId, rt.build != null, pendingMigration(d, u))) continue;
                if(p.holdUntil<=d.clock&&CampaignConvoys.distance(l,u.pos)>(CityDefense.N1000.equals(u.blueprint)?560:220))continue;
                if(!d.encounters.admitArmor())return;
                // At most one expensive street search per tick, including
                // misses. A cold road index must not stall other platoons.
                if (CampaignSiegeTanks.siege(u)) {
                    if (searchedStreet) continue;
                    searchedStreet = true;
                }
				if (startBuild(l, d, u, rt, p)) active++;
				else if (d.clock >= p.retryAt) {
					p.fails++;
					p.retryAt = d.clock + GroundCampLedger.retryDelay(RULES, p.fails);
				}
			}
		}
	}

	private static boolean startBuild(ServerLevel l, CampaignSavedData d, CampaignUnit u, CampaignGroundTank rt, CampaignGroundPlatoon p) {
		String model = hullModel(u);
		if ("n90m".equals(model) && !CityDefense.N90.equals(u.blueprint)) {
			u.blueprint = CityDefense.N90; // Pin the legacy downgrade across attach and reload.
			d.setDirty();
		}
		GroundBlueprint bp = GroundTankSpawner.blueprint(l, model);
		if (bp == null) {
			rt.why = "没有蓝图 " + model;
            if("s50".equals(model))GroundS50Site.reject(l,u.pos,GroundS50Site.SCHEMATIC_MISSING);
            if(CampaignSiegeTanks.siege(u) && CityHeavy.heavy(model)){
                RadarAddonMod.LOGGER.warn("[HeavySite] missing blueprint {}, releasing unit {}",model,u.contact);
                u.retired=true;d.setDirty();
            }
			return false;
		}
		boolean defender = CampaignSiegeTanks.siege(u);
		boolean heavy=defender && CityHeavy.heavy(model);
        double[] seed = defender && !heavy ? siegeOrigin(u) : null;   // PL-016 S5: where a defender's spot search starts
		net.minecraft.world.level.ChunkPos cp = new net.minecraft.world.level.ChunkPos(seed != null ? BlockPos.containing(seed[0], 0, seed[1]) : BlockPos.containing(u.pos));
		if(!heavy && l.getChunkSource().getChunkNow(cp.x,cp.z)==null){
            p.retryAt=d.clock+10;return false;
        }
		Vec3 ground;
        if(heavy){
            boolean directed=CampaignCitySiege.commanded(u);
            BlockPos pad=directed?HeavySite.near(l,u.pos,bp,bp.localHeading()):
                    HeavySite.check(l,u.home,bp,bp.localHeading(),bp.stalker()&&!u.dropped);
            if(pad!=null && directed && !CampaignCitySiege.legalAssembly(u,pad.getX(),pad.getZ()))pad=null;
            if(!directed && pad==null){
                int town=com.yourname.radaraddon.campaign.siege.SiegeTankPlan.zoneOf(u.group);
                pad=bp.stalker()?HeavySite.roof(l,town):HeavySite.outskirts(l,town);
            }
            if(pad==null){
                if(directed || bp.stalker()){
                    p.retryAt=d.clock+60+Math.floorMod(rt.contact,20);
                    rt.why="等待已加载的安全落区";
                }else{u.retired=true;d.setDirty();}
                return false;
            }
            ground=Vec3.atBottomCenterOf(pad);
            u.home=ground.add(0,1,0);
        }else ground=defender ? siegeSpot(l, bp, u, rt) : spot(l, bp, u.pos.x, u.pos.z);
		if (ground == null) {
			if (!defender) rt.why = "附近没有能放车的平地（或区块未加载）";
            // No attempt was made to assemble
            // anything. Do not compound the 10–120s assembly backoff while
            // cycling through unloaded origins or waiting for the road index.
            else p.retryAt = d.clock + 40 + Math.floorMod(rt.contact, 20);
			return false;
		}
		if (!bp.stalker()) for (BlockPos c : GroundTankSpawner.footprint(bp, ground)) {
			if(!CampaignChunks.loaded(l,c))return false;
            BlockState s = l.getBlockState(c);
			if (s.getBlock() instanceof CampaignVehicleBlock && s.getValue(CampaignVehicleBlock.WRECK)) l.setBlock(c, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
        int lift=heavy&&bp.stalker()?GroundS50Site.lift(l,ground.add(0,1,0),bp.localHeading(),u.dropped?0:HeavySite.DROP):0;
        if(lift<0){
            GroundS50Site.reject(l,ground,lift);
            p.retryAt=d.clock+60;
            rt.why="S50 "+GroundS50Site.reason(lift);
            return false;
        }
		GroundTankBuild b = GroundTankSpawner.request(l, model, ground, defender ? bp.localHeading() : u.farHeading);
        if(b!=null)b.farContact(u.contact);
		if (b == null) {
			rt.why = model + " 建造队列已满或 TAOV 模板不可用";
			return false;
		}
        if (bp.stalker()) b.campaignUnit(u.id);
        if(heavy){
            if(bp.stalker()){
                b.dropHeight(lift);
                b.streetCheck(()->u.alive() && HeavySite.recheck(l,BlockPos.containing(ground),bp.localHeading(),lift));
                RadarAddonMod.LOGGER.info("[S50] campaign {} pad={} assemblyLift={}",u.contact,ground,lift);
            }else b.streetCheck(()->u.alive() && BlockPos.containing(ground).equals(HeavySite.check(l,ground,bp,bp.localHeading(),false)));
        }else if(defender)b.streetCheck(()->stillClear(l,bp,ground,u));
		rt.build = b;
		rt.buildAt = d.clock;
		rt.x = ground.x;
		rt.y = ground.y + 1.0;
		rt.z = ground.z;
		rt.why = "建造中";
		u.pos = new Vec3(ground.x, ground.y + 1.0, ground.z);
		d.setDirty();
		return true;
	}

	/** A ground point near (x, z) where the blueprint fits (air, plants, an old T-72 wreck), dry, away from other tanks; null = none yet. */
    /** Resolve the original ground placement before launch where there is real terrain to read.
     * The materializer still checks the footprint at touchdown in case the street has changed. */
    static Vec3 liftPad(ServerLevel l,CampaignUnit u){
        GroundBlueprint bp=GroundTankSpawner.blueprint(l,hullModel(u));
        if(bp==null)return u.pos;
        Vec3 pad=CampaignSiegeTanks.siege(u)
                ? siegeSpot(l,bp,u,new CampaignGroundTank(u.id,u.contact))
                : spot(l,bp,u.pos.x,u.pos.z);
        return pad==null?u.pos:pad;
    }

	@Nullable
	static Vec3 spot(ServerLevel l, GroundBlueprint bp, double x, double z) {
		com.yourname.radaraddon.ai.ground.GroundColumnRead column = new com.yourname.radaraddon.ai.ground.GroundColumnRead(l);
		for (int i = 0; i < RULES.spotCandidates(); i++) {
			double[] off = RULES.spotOffset(i);
			if (off == null) break;
			double cx = Math.floor(x + off[0]) + 0.5, cz = Math.floor(z + off[1]) + 0.5;
			BlockPos col = BlockPos.containing(cx, 0, cz);
			if (!CampaignChunks.loaded(l, col)) continue;
			int top = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col.getX(), col.getZ());
			// GV-16: under a town tram wire the street is the ground, not the chain 7–8 above it
			net.minecraft.world.level.chunk.LevelChunk ch = l.getChunkSource().getChunkNow(col.getX() >> 4, col.getZ() >> 4);
			if (ch != null) top = column.surface(ch, col.getX(), col.getZ(), top - 1, 3) + 1;
			BlockPos floor = new BlockPos(col.getX(), top - 1, col.getZ());
			if (!l.getFluidState(floor).isEmpty() || !l.getFluidState(floor.above()).isEmpty()) continue;
			Vec3 g = new Vec3(cx, top - 1, cz);
			if (crowded(cx, cz) || GroundTankSpawner.reserved(l,bp,cx,cz)) continue;
			boolean fits = true;
			for (BlockPos c : GroundTankSpawner.footprint(bp, g)) {
				if (!CampaignChunks.loaded(l, c)) {
					fits = false;
					break;
				}
				BlockState s = l.getBlockState(c);
				boolean wreck = s.getBlock() instanceof CampaignVehicleBlock && s.getValue(CampaignVehicleBlock.WRECK);
				if (!s.isAir() && !s.canBeReplaced() && !wreck || !s.getFluidState().isEmpty()) {
					fits = false;
					break;
				}
			}
			if (fits) return g;
		}
		return null;
	}

	/** PL-016 S5: origins whose patch is read on one try (each patch: (2 * (REACH + half) + 1)^2 columns read once). */
	static final int SIEGE_PATCHES_PER_TRY = 2;

	/** PL-016 S5: where a defender's spot search starts - where it stands when that is in its town, else its sector's seed; null: town not posted. */
	@Nullable
	static double[] siegeOrigin(CampaignUnit u) {
		com.yourname.radaraddon.campaign.siege.SiegeTankTown town = CampaignSiegeTanks.town(u);
		if (town == null || town.count() == 0) return null;
		if (CampaignCitySiege.commanded(u) || town.sectors.at((int) Math.floor(u.pos.x), (int) Math.floor(u.pos.z)) >= 0) return new double[] {u.pos.x, u.pos.z};
		int own = u.siegeSector >= 0 && u.siegeSector < town.count() ? u.siegeSector : 0;
		return new double[] {town.seedX[own], town.seedZ[own]};
	}

    private static SiegeRoadPad roadPad(GroundBlueprint bp){
        // The schematic's 53x35 bounds include four horizontal legs and the fully extended tail.
        // The 27x21 support patch includes the 1.8 m COM shift once the legs are detached.
        if (bp.stalker()) return new SiegeRoadPad(25,19,15,12,9);
        return new SiegeRoadPad(bp.size.getX(),bp.size.getZ(),bp.size.getY(),bp.tel.getX(),bp.tel.getZ());
    }

    private static SiegeHouses streets(int zone){
        var future=CampaignCitySiege.buildingIndex(zone);
        return future==null?null:future.getNow(null);
    }

    // Some older towns have only 15-wide streets. Also allow S50 on defended open lots,
    // using the same loaded, solid, dry, low-relief checks. Tracked vehicles remain road-only.
    private static int stagingFloor(GroundBlueprint bp,SiegeRoadPad pad,SiegeSpotPatch patch,int x,int z,Integer street) {
        if (street==null && bp.stalker()) {
            int ground=patch.topAt(x,z);
            if (ground==Integer.MIN_VALUE) return ground;
            street=ground;
        }
        return pad.floor(patch,x,z,street);
    }

    private static AABB streetBox(SiegeRoadPad pad,int x,int y,int z){
        return new AABB(x-pad.rx,y,z-pad.rz,x+pad.rx+1,y+pad.height+1,z+pad.rz+1);
    }

    // The request and actual TAOV spawn can be on different ticks. Refuse a changed road or incoming ship.
    private static boolean stillClear(ServerLevel level,GroundBlueprint bp,Vec3 ground,CampaignUnit unit){
        var town=CampaignSiegeTanks.town(unit);
        if(town==null || !unit.alive())return false;
        SiegeHouses roads=streets(town.zone);
        boolean directed=CampaignCitySiege.commanded(unit);
        if(roads==null && !directed)return false;
        SiegeRoadPad pad=roadPad(bp);
        BlockPos at=BlockPos.containing(ground);
        int x=at.getX(),y=at.getY(),z=at.getZ();
        if(directed?!CampaignCitySiege.legalAssembly(unit,x,z):!pad.defended(town,x,z))return false;
        for(ServerPlayer player:level.players()){
            if(!player.isAlive() || player.isSpectator() || player instanceof net.minecraftforge.common.util.FakePlayer)continue;
            Vec3 pos=CampaignIntel.playerPos(player);
            if(pos!=null && Math.hypot(pos.x-ground.x,pos.z-ground.z)<SiegeSpotCheck.PLAYER_KEEP)return false;
        }
        var patch=SiegeSpotPatch.around(x,z,0,pad.reach());
        var q=new BlockPos.MutableBlockPos();
        readPatch(level,new com.yourname.radaraddon.ai.ground.GroundColumnRead(level),q,patch,pad.height,roads);
        Integer street=roads==null?null:roads.street(x,z);
        if(directed && street==null)street=patch.topAt(x,z);
        if(stagingFloor(bp,pad,patch,x,z,street)!=y || covered(level,q,x,z,y+pad.height+1,y+24))return false;
        if (bp.stalker() && !GroundS50Site.clear(level,ground.add(0,1,0),bp.localHeading(),false)) return false;
        AABB box=streetBox(pad,x,y,z).inflate(2);
        for(Object ship:VsPhysics.allShips(level)){
            AABB bounds=VsPhysics.worldBounds(ship);
            if(bounds!=null && bounds.intersects(box))return false;
        }
        return level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,box,
                e->e.isAlive() && !e.isSpectator()).isEmpty();
    }

    /** Search actual streets and plazas, then test the full native footprint before committing a build. */
	@Nullable
	static Vec3 siegeSpot(ServerLevel l, GroundBlueprint bp, CampaignUnit u, CampaignGroundTank rt) {
		com.yourname.radaraddon.campaign.siege.SiegeTankTown town = CampaignSiegeTanks.town(u);
		if (town == null || town.count() == 0) {
			rt.why = "守城坦克：城镇扇区未就绪，等待";
			return null;
		}
        SiegeHouses roads=streets(town.zone);
        boolean directed=CampaignCitySiege.commanded(u);
        if(roads==null && !directed){
            rt.why="守城坦克：等待街道索引";
            return null;
        }
        SiegeRoadPad pad=roadPad(bp);
        int half=pad.reach(),height=pad.height;
		int own = u.siegeSector >= 0 && u.siegeSector < town.count() ? u.siegeSector : -1;
		boolean inTown = town.sectors.at((int) Math.floor(u.pos.x), (int) Math.floor(u.pos.z)) >= 0;
		double[] from = directed?new double[]{u.pos.x,u.pos.z}:SiegeSpotCheck.origins(inTown, u.pos.x, u.pos.z, own, town.holder, town.seedX, town.seedZ);
		int origins = from.length / 2;
		CampaignSavedData d = CampaignSavedData.get(l);
		BlockPos spawn = l.getSharedSpawnPos();
		List<double[]> people = new ArrayList<>();
		for (ServerPlayer pl : l.players()) {
			if (pl == null || !pl.isAlive() || pl.isSpectator() || pl instanceof net.minecraftforge.common.util.FakePlayer) continue;
			Vec3 at = CampaignIntel.playerPos(pl);
			if (at != null) people.add(new double[] {at.x, at.z});
		}
		// VS ships near the town (players' vehicles parked in the street are not world blocks): their world boxes
		List<AABB> ships = new ArrayList<>();
		double reach = town.radius + SiegeSpotSearch.REACH + 32.0;
		for (Object ship : VsPhysics.allShips(l)) {
			AABB b = VsPhysics.worldBounds(ship);
			if (b == null || Math.hypot(b.getCenter().x - town.cx, b.getCenter().z - town.cz) > reach + 0.5 * Math.max(b.getXsize(), b.getZsize())) continue;
			ships.add(b);
		}
		com.yourname.radaraddon.ai.ground.GroundColumnRead column = new com.yourname.radaraddon.ai.ground.GroundColumnRead(l);
		int[] count = new int[SiegeSpotCheck.WHY.length];
		BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
		int start = Math.floorMod(rt.siegeOrigin, origins), tried = 0, squares = 0, assemblyChecks = 0;
		for (int step = 0; step < Math.min(origins, SIEGE_PATCHES_PER_TRY); step++) {
			int o = (start + step) % origins;
			tried++;
			int ox = (int) Math.floor(from[2 * o]), oz = (int) Math.floor(from[2 * o + 1]);
			SiegeSpotPatch patch = SiegeSpotPatch.around(ox, oz,
					SiegeSpotSearch.REACH, half);
            readPatch(l,column,q,patch,height,roads);
            for(int k=0;k<SiegeSpotSearch.count();k++){
                int cx=ox+SiegeSpotSearch.dx(k),cz=oz+SiegeSpotSearch.dz(k);
                Integer street=roads==null?null:roads.street(cx,cz);
                if(directed && street==null)street=patch.topAt(cx,cz);
                int floor=stagingFloor(bp,pad,patch,cx,cz,street);
                if(floor==Integer.MIN_VALUE)continue;
                squares++;
				int sector = town.sectors.at(cx, cz);
                if(directed?!CampaignCitySiege.legalAssembly(u,cx,cz):
                        sector<0 || town.holder[sector]!=com.yourname.radaraddon.campaign.siege.SiegeCapture.FOE){
                    count[SiegeSpotCheck.OUTSIDE]++;continue;
                }
				double nodeGap = Double.POSITIVE_INFINITY, playerGap = Double.POSITIVE_INFINITY;
				for (CampaignNode node : d.nodes.values()) nodeGap = Math.min(nodeGap, Math.hypot(node.pos.x - cx - 0.5, node.pos.z - cz - 0.5));
				for (double[] pl : people) playerGap = Math.min(playerGap, Math.hypot(pl[0] - cx - 0.5, pl[1] - cz - 0.5));
				int v = SiegeSpotCheck.place(directed?own:sector, nodeGap, Math.hypot(spawn.getX() - cx, spawn.getZ() - cz), playerGap);
                if(v==SiegeSpotCheck.OK && !directed && !pad.defended(town,cx,cz))v=SiegeSpotCheck.OUTSIDE;
                if(v==SiegeSpotCheck.OK && (crowded(cx+.5,cz+.5)
                        || GroundTankSpawner.reserved(l,bp,cx+.5,cz+.5)))v=SiegeSpotCheck.VEHICLE;
				if (v == SiegeSpotCheck.OK && covered(l, q, cx, cz, floor + height + 1, floor + 24)) v = SiegeSpotCheck.COVERED;
				if (v == SiegeSpotCheck.OK && seen(l, cx + 0.5, floor + 2.0, cz + 0.5)) v = SiegeSpotCheck.SEEN;
                if (v==SiegeSpotCheck.OK && bp.stalker()) {
                    if (++assemblyChecks>6) break;
                    if (!GroundS50Site.clear(l,new Vec3(cx+.5,floor+1,cz+.5),bp.localHeading(),false))
                        v=SiegeSpotCheck.BLOCKED;
                }
				if (v == SiegeSpotCheck.OK) {
					AABB box = streetBox(pad,cx,floor,cz).inflate(1);
                    if(!l.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,box.inflate(1),
                            e->e.isAlive() && !e.isSpectator()).isEmpty())v=SiegeSpotCheck.BLOCKED;
					for (AABB b : ships) {
						if (b.inflate(1.0).intersects(box)) {
							v = SiegeSpotCheck.VEHICLE;
							break;
						}
					}
				}
				count[v]++;
				if (v != SiegeSpotCheck.OK) continue;
				rt.siegeOrigin = 0;
				String what = o == 0 && inTown ? "where it stood" : "sector " + town.sectors.at(ox, oz) + "'s seed";
				RadarAddonMod.LOGGER.info("[Siege] S5 {} {} hull at {},{} ground y {} in town {} sector {} (street {}, {} m from {}, nearest player {} m, {} level squares tried): {}",
						hullModel(u), u.contact, cx, cz, floor, town.zone, sector, street, Math.round(Math.hypot(cx - ox, cz - oz)), what,
						Double.isFinite(playerGap) ? Math.round(playerGap) : -1, squares, SiegeSpotCheck.WHY[v]);
				return new Vec3(cx + 0.5, floor, cz + 0.5);
			}
		}
		rt.siegeOrigin = start + tried;   // the next try goes on from the next origins
		StringBuilder sb = new StringBuilder();
		for (int k = 1; k < count.length; k++) if (count[k] > 0) sb.append(sb.length() == 0 ? "" : ", ").append(SiegeSpotCheck.WHY[k]).append(' ').append(count[k]);
		rt.why = "守城坦克：" + tried + " 处起点 " + SiegeSpotSearch.REACH + " m 内没有能放车体的开阔街面（平整方格 " + squares + "，" + sb + "），等待重试";
		RadarAddonMod.LOGGER.info("[Siege] S5 armor {}: no open street cell in town {} round {} of its {} origins (from {}; level squares {}{}{}) - waits", u.contact,
				town.zone, tried, origins, start, squares, sb.length() == 0 ? "" : ", refused: ", sb);
		return null;
	}

	/**
	 * A hull may stand in this block: air, a plant, an old T-72 wreck (cleared by the build), or anything with no collision to speak of -
	 * 11-12 audit: a town's tram rails (no collision, not "replaceable") made every railed street and square refuse the hull; torches,
	 * signs, pressure plates and carpets the same. Fluid never.
	 */
	private static boolean hullClear(ServerLevel l, BlockPos pos) {
		BlockState b = l.getBlockState(pos);
		if (!b.getFluidState().isEmpty()) return false;
		if (b.isAir() || b.canBeReplaced()) return true;
		if (b.getBlock() instanceof CampaignVehicleBlock && b.getValue(CampaignVehicleBlock.WRECK)) return true;
		net.minecraft.world.phys.shapes.VoxelShape sh = b.getCollisionShape(l, pos);
		return sh.isEmpty() || sh.max(net.minecraft.core.Direction.Axis.Y) <= 0.1875;
	}

	/**
	 * 11-12 audit: a roof over the centre column between y0 and y1 (a market hall, a station shed: their pillars stand wider apart than
	 * the hull, GroundColumnRead reads the floor under the roof). Thin things - a tram wire's chain, iron bars, a lantern - are no roof.
	 */
	private static boolean covered(ServerLevel l, BlockPos.MutableBlockPos q, int x, int z, int y0, int y1) {
		for (int y = y0; y <= y1; y++) {
			BlockState b = l.getBlockState(q.set(x, y, z));
			if (b.isAir() || b.canBeReplaced()) continue;
			net.minecraft.world.phys.shapes.VoxelShape sh = b.getCollisionShape(l, q);
			if (sh.isEmpty()) continue;
			AABB bb = sh.bounds();
			if (bb.getXsize() * bb.getZsize() >= 0.5) return true;
		}
		return false;
	}

	/**
	 * 11-12 audit: a player within {@link com.yourname.radaraddon.campaign.siege.SiegeTankStay#UNSEEN} sees the point (his eye to it
	 * clear of blocks; his own vehicle's hull does not block; a ray into an unloaded chunk counts as blocked, nothing is loaded): no
	 * tank is built in front of him.
	 */
	private static boolean seen(ServerLevel l, double x, double y, double z) {
		if (sight == null) return false;
		for (ServerPlayer p : l.players()) {
			if (p == null || !p.isAlive() || p.isSpectator() || p instanceof net.minecraftforge.common.util.FakePlayer) continue;
			Vec3 at = CampaignIntel.playerPos(p);
			if (at == null || Math.hypot(at.x - x, at.z - z) >= com.yourname.radaraddon.campaign.siege.SiegeTankStay.UNSEEN) continue;
			long own = CampaignIntel.playerShip(p);
			Object hull = own == 0 ? null : VsPhysics.shipById(l, own);
			sight.own(hull == null ? 0L : own, hull == null ? null : VsPhysics.worldBounds(hull));
			try {
				if (sight.rayClear(at.x, at.y + 1.6, at.z, x, y, z)) return true;
			} finally {
				sight.own(0L, null);
			}
		}
		return false;
	}

	/**
	 * Fills a spot patch from the world: per loaded column its top ({@link #topBlock}), solid ground under it, and its ceiling up to
	 * {@link SiegeSpotCheck#DROP} + height over the top - a column that far under the floor still needs the hull's box over the floor clear
	 * (air, plants and old T-72 wrecks are clear; fluid is neither solid nor clear). Unloaded chunks are never read.
	 */
	private static void readPatch(ServerLevel l, com.yourname.radaraddon.ai.ground.GroundColumnRead column, BlockPos.MutableBlockPos q,
			SiegeSpotPatch patch, int height, SiegeHouses roads) {
		for (int z = patch.z0; z < patch.z0 + patch.side; z++) {
			for (int x = patch.x0; x < patch.x0 + patch.side; x++) {
				int t = topBlock(l, column, x, z);
				if (t == Integer.MIN_VALUE || roads!=null && roads.at(x,z)!=null) continue;
                Integer street=roads==null?null:roads.street(x,z);
                if(street!=null && !SiegeRoadPad.onRoad(street,t))continue;
                BlockState base=l.getBlockState(q.set(x,t,z));
                boolean solid=base.isFaceSturdy(l,q,net.minecraft.core.Direction.UP);
				for (int y = t - 1; solid && y >= t - SiegeSpotCheck.SOLID_BELOW; y--) {
					BlockState b = l.getBlockState(q.set(x, y, z));
					if (b.getCollisionShape(l,q).isEmpty() || !b.getFluidState().isEmpty()) solid = false;
				}
				if (solid && !l.getBlockState(q.set(x, t, z)).getFluidState().isEmpty()) solid = false;
				int ceil = t;
				for (int y = t + 1; y <= t + SiegeSpotCheck.DROP + height; y++) {   // 11-12 audit: + 1 cut the 2-block drop to 1
					if (!hullClear(l, q.set(x, y, z))) break;
					ceil = y;
				}
				patch.set(x, z, t, solid, ceil);
			}
		}
	}

	/** The top block y of a column the way {@link #spot} reads it (under a tram wire: the street), MIN_VALUE when unloaded. */
	private static int topBlock(ServerLevel l, com.yourname.radaraddon.ai.ground.GroundColumnRead column, int x, int z) {
		if (!CampaignChunks.loaded(l, BlockPos.containing(x, 0, z))) return Integer.MIN_VALUE;
		int top = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		net.minecraft.world.level.chunk.LevelChunk ch = l.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (ch == null) return Integer.MIN_VALUE;
		return column.surface(ch, x, z, top - 1, 3);
	}

	private static boolean crowded(double x, double z) {
		for (CampaignGroundTank o : TANKS.values()) {
			if (o.shipId == 0 && o.build == null) continue;
			if (Math.hypot(o.x - x, o.z - z) < RULES.spotGap) return true;
		}
		return false;
	}

	// ------------------------------------------------------------------ attach (build done / reload)

	private static void attach(ServerLevel l, CampaignSavedData d, CampaignUnit u, CampaignGroundTank rt) {
		Object ship = VsPhysics.shipById(l, u.shipId);
		boolean elsewhere = ship != null && VsPhysics.knownElsewhere(l, ship);
		int verdict = GroundCampLedger.reload(ship != null, elsewhere, rt.attachSince, d.clock, RULES.attachGraceTicks);
		if (verdict != GroundCampLedger.ATTACH) {
			if (rt.attachSince < 0) rt.attachSince = d.clock;
			if (verdict == GroundCampLedger.TO_VIRTUAL) {
				RadarAddonMod.LOGGER.warn("[GV-5] armor {}: hull {} {} after the reload; back to virtual", u.contact, u.shipId, ship == null ? "missing" : "in another dimension");
				if (elsewhere) lost(l, d, u, rt, "hull in another dimension");
				else toVirtual(l, d, u, rt);
			}
			return;
		}
		rt.attachSince = -1;
		BlockPos tel = u.gvTel != 0 ? BlockPos.of(u.gvTel) : findTel(l, ship);
		if (tel != null && u.gvTel == 0) {
			u.gvTel = tel.asLong();
			d.setDirty();
		}
        if(!CampaignFarShells.resume(l,u,u.gvTel)){
            rt.why="等待原车损伤复核";
            return;
        }
		createTac(l, u, rt, u.shipId, tel, GroundTankSpawner.blueprint(l, hullModel(u)));
		RadarAddonMod.LOGGER.info("[GV-5] {} {} re-attached to ship {} (turret {})", hullModel(u), u.contact, u.shipId, tel == null ? "not found" : tel.toShortString());
	}

	@Nullable
	private static BlockPos findTel(ServerLevel l, Object ship) {
		AABB box = VsPhysics.localBounds(ship);
		ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, l);
		if (box == null || yard == null) return null;
		for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			BlockEntity be = ExistingBlockEntities.get(yard, p);
			if (be instanceof OrdinanceTelBlockEntity) return p.immutable();
			if (be instanceof com.verr1.taov.mixinduck.ICannonAccess) return p.immutable();   // GV-9: TAOV hull, CBC mount
		}
		return null;
	}

	private static void createTac(ServerLevel l, CampaignUnit u, CampaignGroundTank rt, long sid, @Nullable BlockPos tel, @Nullable GroundBlueprint bp) {
		rt.shipId = sid;
		if (CityDefense.S50.equals(u.blueprint)) {
            u.dropped=true;
            rt.stalker=true;
            rt.why="S50 · 机械肢自主驾驶";
            return;
        }
        boolean driverOnly = !BLUEPRINT.equals(hullModel(u)) || (CampaignFarShells.flags(l,u)&1)!=0;
        GroundGunEntry gun = driverOnly ? null : tel == null ? GroundGunRegistry.get(sid) : GroundGunRegistry.attach(l, sid, tel, bp);
		int id = rt.pilotId >= 0 ? rt.pilotId : allocPilot();
		if (id < 0) {
			rt.why = "导航槽已满";
			return;
		}
		rt.pilotId = id;
		GroundNavPilot pilot = new GroundNavPilot(id, CityDefense.N1000.equals(u.blueprint)?GroundModel.N1000:GroundModel.T72, map, reservations);
		rt.approach = new ArmorApproach();
		rt.tac = driverOnly ? GroundTacUnit.driver(sid, id, pilot, tacRules, navBudget)
                : new GroundTacUnit(sid, id, pilot, tacRules, gun, navBudget);
		rt.tac.label = String.valueOf(u.contact);   // GV-21 P4: the id the log lines name
		if (!driverOnly) rt.tac.tac.hullFireAllowed = other -> GroundIfvTargets.walkerSafeToEngage(l, sid, other.id, other.binding);
		rt.tac.home(u.home.x, u.home.z);
		rt.tac.zone = zoneOf(CampaignSavedData.get(l), u);
		rt.immobile = HOLD_TASK.equals(u.task);
		rt.why = "";
	}

	private static int allocPilot() {
		for (int i = 0; i < PILOTS; i++) {
			if (!PILOT_USED[i]) {
				PILOT_USED[i] = true;
				return i;
			}
		}
		return -1;
	}

	// ------------------------------------------------------------------ real platoon, every tick

    static void collectRegion(CampaignSavedData d, java.util.function.Consumer<com.yourname.radaraddon.ai.coordination.Participant> sink) {
        for(CampaignGroundPlatoon p:ORDER) {
            if(p.members.isEmpty() || p.node>=0)continue;
            CampaignUnit u=d.units.get(p.members.get(0).unit);
            if(u==null || !u.alive() || !CampaignIntel.inWorld(u.pos))continue;
            int town;
            if(p.contest) {
                if(CampaignContestGround.standDown(d,u))continue;
                town=ContestGroundPlan.soldierKey(ContestGroundPlan.siteOf(u.group));
            } else {
                if(!CampaignSiegeTanks.siege(u) || CampaignSiegeTanks.standDown(u))continue;
                town=com.yourname.radaraddon.campaign.siege.SiegeTankPlan.zoneOf(u.group);
            }
            sink.accept(new com.yourname.radaraddon.ai.coordination.Participant("P"+p.key,null,town,2,
                    u.pos.x,u.pos.z,p.members.size(),!p.members.get(0).immobile && !HOLD_TASK.equals(u.task),u.live()));
        }
    }

    private static boolean airborneOrLocking(long sid) {
        String phase=StalkerCore.phase(sid);
        return !"OFF".equals(phase) && !"HUNT".equals(phase);
    }

    /** Keep the normal campaign ledger, but let the S50's own brain drive and own all weapons. */
    private static void tickStalker(ServerLevel level,CampaignSavedData data,CampaignGroundTank rt) {
        CampaignUnit unit=data.units.get(rt.unit);
        if (unit==null || !unit.alive() || !unit.live()) return;
        long id=rt.shipId;
        Object ship=VsPhysics.shipById(level,id);
        StalkerCore core=StalkerCore.bound(id);
        if (ship==null || VsPhysics.knownElsewhere(level,ship) || unit.shipId!=id
                || core!=null && !core.matches(unit.id)) {
            lost(level,data,unit,rt,"S50 hull missing or replaced");
            return;
        }
        long now=level.getGameTime();
        if (core==null) {
            if (rt.attachSince<0) rt.attachSince=data.clock;
            if (data.clock-rt.attachSince>RULES.attachGraceTicks) {
                lost(level,data,unit,rt,"S50 core did not reconnect");
                return;
            }
        } else {
            rt.attachSince=-1;
            // Cancel a warning immediately. Preserve the descent controller through touchdown.
            core.campaignHold(CampaignSiegeTanks.standDown(unit) && (StalkerCore.locking(id) || !airborneOrLocking(id)));
        }
        Vec3 pos=VsPhysics.worldPos(ship);
        if (pos!=null && Double.isFinite(pos.lengthSqr())) {
            rt.x=pos.x; rt.y=pos.y; rt.z=pos.z;
            if ((now&3)==(id&3)) unit.pos=pos;
        }
        rt.box=VsPhysics.worldBounds(ship);
        if ((now+id)%10==0) AiFarKeep.touch(level,ship,id,null);
    }

    private static boolean tickPlatoon(ServerLevel l, CampaignSavedData d, CampaignGroundPlatoon p) {
		int ready = 0;
        for (CampaignGroundTank rt:p.members) {
            if (rt.stalker) tickStalker(l,d,rt);
            else if (rt.tac!=null) ready++;
        }
		if (ready == 0) return false;
		long gameTime = l.getGameTime();
		formation(p);
		// PL-016 S5 (11-12 audit): a town's defenders whose siege is over hold their fire until they leave out of the players' sight
		CampaignUnit first = d.units.get(p.members.get(0).unit);
		// CZ-G: a stronghold's counterattack tanks whose wave is over hold their fire too, driving back down the road
		boolean hold = p.node < 0 && (CampaignSiegeTanks.standDown(first) || CampaignContestGround.standDown(d, first));
        p.nObs = hold ? 0 : GroundTacSense.gather(l, p.homeX, p.homeZ, RULES.senseReach, p.obs);
        if (!hold) {
            for (CampaignGroundTank tank : p.members) {
                if (tank.tac == null || tank.tac.driverOnly() || tank.shipId <= 0) continue;
                p.nObs = FriendlyArmor.observeForPlatoon(l, tank.shipId, p.homeX, p.homeZ, RULES.senseReach, p.obs, p.nObs);
                p.nObs = GroundIfvTargets.observeWalkers(l, tank.shipId, p.homeX, p.homeZ, RULES.senseReach, p.obs, p.nObs);
                break;
            }
        }
		int sightZone = p.node < 0 && first != null ? SiegeTankPlan.zoneOf(first.group) : -1;
		if (sightZone >= 0) cueFromSoldiers(p, sightZone, gameTime);
		if (p.formation != null) {
			GroundTacUnit lead = null;
			int k = 0;
			for (CampaignGroundTank rt : p.members) {
				if (rt.tac == null) continue;
				if (lead == null) lead = rt.tac;
				else {
					p.fx[k] = rt.tac.picture.x;
					p.fz[k] = rt.tac.picture.z;
					k++;
				}
			}
			if (lead != null && lead.lastTick != Long.MIN_VALUE) {
				p.formation.update(lead.picture.x, lead.picture.z, lead.picture.heading, lead.picture.speed, p.fx, p.fz, navBudget);
			}
		}
		int nMates = 0;
		for (CampaignGroundTank rt : p.members) {
			if (rt.tac == null || nMates >= MATES.length) continue;
			rt.tac.rank = nMates;   // before any member ticks: mates read each other's rank (leader lookup)
			READY[nMates] = rt;
			MATES[nMates++] = rt.tac;   // the formation's order: every member with a pilot, in rank order
		}
		// GV-21 P3: ranks follow the live members; a lost member's engagement / spot in the platoon net is forgotten (it counted as a mate
		// fighting its target for good)
		p.net.trim(nMates);
		for (int q = 0; q < nMates; q++) {
			int rank = (int) ((q + gameTime) % nMates);
			CampaignGroundTank rt = READY[rank];
			if (rt.tac == null) continue;   // lost earlier this tick
			CampaignUnit u = d.units.get(rt.unit);
			if (u == null || !u.alive()) continue;
			Object ship = VsPhysics.shipById(l, rt.shipId);
			if (ship == null || VsPhysics.knownElsewhere(l, ship)) {
				lost(l, d, u, rt, ship == null ? "hull gone" : "hull in another dimension");
				continue;
			}
			long t0 = System.nanoTime();
			Vec3 at = VsPhysics.worldPos(ship);
			if (at != null && Double.isFinite(at.lengthSqr())) {
				rt.x = at.x;
				rt.y = at.y;
				rt.z = at.z;
				if (gameTime % 4 == (rt.pilotId & 3)) u.pos = at;
			}
			rt.box = VsPhysics.worldBounds(ship);
			boolean broken = TrackRowWatch.disabled(rt.shipId) > 0;
			if (broken && !HOLD_TASK.equals(u.task)) {
				u.task = HOLD_TASK;
				d.setDirty();
				RadarAddonMod.LOGGER.info("[GV-5] armor {} lost a track: fights where it stands", u.contact);
			} else if (!broken && HOLD_TASK.equals(u.task) && rt.tac.crew.repairedAt >= 0 && gameTime - rt.tac.crew.repairedAt < 400) {
				// GV-11: the crew fixed the track (GroundTacCrew.repaired) and the rows drive again: back in the fight. Only on the crew's
				// repair — after a reload TrackRowWatch is empty until the rows step, so a saved hold must not lift by itself.
				u.task = "PATROL";
				d.setDirty();
				RadarAddonMod.LOGGER.info("[GV-11] armor {} track repaired by the crew: mobile again", u.contact);
			}
			int disabled=CampaignFarShells.flags(l,u);
            rt.immobile = (CityDefense.N1000.equals(u.blueprint) && CampaignSiegeTanks.siege(u) && !CampaignCitySiege.commanded(u)) || broken || (disabled&2)!=0 || HOLD_TASK.equals(u.task);
			rt.tac.immobile = rt.immobile;
			rt.tac.rank = rank;
			Vec3 shared=rank==0 && !CampaignCitySiege.commanded(u) ? RegionOrders.location(l,"P"+p.key,0) : null;
            rt.tac.march(rank == 0 ? (shared==null?p.goalX:shared.x) : Double.NaN,
                    rank == 0 ? (shared==null?p.goalZ:shared.z) : Double.NaN);
			approachArmor(l, rt, gameTime, p.key, hold);
			int nc = (disabled&1)!=0?0:contacts(rt);
			sight.own(rt.shipId, rt.box);
			try {
				rt.tac.tick(l, gameTime, CONTACTS, nc, navBudget, sightBudget, sight, p.obs, p.nObs, roads(p), nMates > 1 ? p.net : null, rank,
						rank > 0 ? p.formation : null, MATES, nMates);
			} finally {
				sight.own(0L, null);
			}
			if ((gameTime + rt.pilotId) % 10 == 0) AiFarKeep.touch(l, ship, rt.shipId, null);
			long dt = System.nanoTime() - t0;
			rt.nanos += dt;
			rt.ticks++;
			rt.worst = Math.max(rt.worst, dt);
		}
		for (int i = 0; i < nMates; i++) {
			MATES[i] = null;
			READY[i] = null;
		}
		if (sightZone >= 0) shareSightings(p, sightZone, gameTime);
		return true;
	}

	/**
	 * GV-21 shared vision (user 11-12 "步兵和坦克ai共享视野"): a player the town's soldiers saw within {@link SiegeSightings#FRESH} ticks is a
	 * report for its defender tanks this tick (GroundSense: a fix within {@link SiegeSightings#REPORT_ERR} m - the turret and the commander
	 * turn to it, the platoon closes; a round only once the crew sees it, GV-14 blindShots).
	 */
	private static void approachArmor(ServerLevel level, CampaignGroundTank rt, long now, long platoon, boolean standDown) {
		var unit = rt.tac;
		var memory = unit.tac.memory;
		long opponent = 0;
		boolean mayPush = !standDown && !rt.immobile && RegionOrders.armorMayPush(level, "P" + platoon);
		if (!mayPush) GroundGuardCombat.yieldToOrder(level, rt.shipId);
		if (mayPush && memory.mode != GroundMode.REPAIR && memory.mode != GroundMode.BREAK
				&& memory.mode != GroundMode.SCOOT && memory.mode != GroundMode.FLANK) {
			if (unit.driverOnly()) opponent = GroundGuardCombat.approachTarget(level, rt.shipId);
			else {
				GroundTrack track = memory.target();
				if (track != null && track.kind == GroundTrack.VEHICLE && track.visible(now, 10)) opponent = track.id;
			}
		}
		var approach = rt.approach;
		boolean changed = approach.plan(level, rt.shipId, opponent, now, unit.nav.failed(), unit.rank == 0 ? 0 : (unit.rank % 2 == 1 ? -1 : 1));
		Vec3 point = approach.waypoint();
		unit.nav.approach(approach.engaged(), changed, point == null ? 0 : point.x,
				point == null ? 0 : point.z, point == null ? 0 : approach.speed());
	}

	private static void cueFromSoldiers(CampaignGroundPlatoon p, int zone, long now) {
		for (int i = 0; i < p.nObs; i++) {
			com.yourname.radaraddon.ai.ground.tac.GroundObs o = p.obs[i];
			if (SiegeSightings.fresh(zone, SiegeSightings.cls(o.kind), o.id, now, SiegeSightings.FRESH, SiegeSightings.TANK) >= 0) {
				o.reportErr = SiegeSightings.REPORT_ERR;
				p.cued++;
			}
		}
	}
	
	/** GV-21 shared vision: players the defender tanks see now go on the town's board and into its soldiers' search memory. */
	private static void shareSightings(CampaignGroundPlatoon p, int zone, long now) {
		for (CampaignGroundTank rt : p.members) {
			if (rt.tac == null) continue;
			for (com.yourname.radaraddon.ai.ground.tac.GroundTrack t : rt.tac.tac.memory.tracks) {
				if (!t.used || t.shared || t.heard || !t.fixVisible || !t.visible(now, rt.tac.tac.rules.losHold)) continue;
				if (t.kind != com.yourname.radaraddon.ai.ground.tac.GroundTrack.FOOT && t.kind != com.yourname.radaraddon.ai.ground.tac.GroundTrack.VEHICLE) continue;
				SiegeSightings.report(zone, SiegeSightings.cls(t.kind), t.id, t.x, t.y, t.z, now, SiegeSightings.TANK);
				com.yourname.radaraddon.campaign.soldier.SiegeInfantry.reported(zone, t.x, t.z, now);
				p.shared++;
			}
		}
	}

	@Nullable
	private static GroundRoadGraph roads(CampaignGroundPlatoon p) {
		if (p.node < 0) return null;   // PL-016 S5: a town's defenders drive its streets straight (the zone's road graph snaps 400 m, out of town)
		GroundRoadNet net = ROADS.get(p.zone);
		return net == null || net.graph.vertices.isEmpty() ? null : net.graph;
	}

	/** GV-2 formation over the members that have a pilot, rebuilt when that set changes (alone → none). */
	private static void formation(CampaignGroundPlatoon p) {
		StringBuilder sig = new StringBuilder();
		int ready = 0;
		for (CampaignGroundTank rt : p.members) {
			if (rt.tac == null) continue;
			sig.append(rt.pilotId).append(',');
			ready++;
		}
		String s = sig.toString();
		if (s.equals(p.formationSig)) return;
		p.formationSig = s;
		if (ready < 2) {
			p.formation = null;
			return;
		}
		GroundNavPilot lead = null;
		GroundNavPilot[] f = new GroundNavPilot[ready - 1];
		int k = 0;
		for (CampaignGroundTank rt : p.members) {
			if (rt.tac == null) continue;
			if (lead == null) lead = rt.tac.pilot;
			else f[k++] = rt.tac.pilot;
		}
		p.formation = new GroundPlatoon(lead, f);
		p.fx = new double[f.length];
		p.fz = new double[f.length];
	}

	/** Other real tanks within contactRange as GV-2 FRIEND contacts (fills {@link #CONTACTS}). */
	private static int contacts(CampaignGroundTank self) {
		int n = 0;
		for (CampaignGroundTank o : TANKS.values()) {
			if (o == self || o.tac == null || n >= CONTACTS.length) continue;
			if (Math.hypot(o.x - self.x, o.z - self.z) > RULES.contactRange) continue;
			GroundContact c = CONTACTS[n++];
			double h = o.tac.picture.heading, v = o.tac.picture.speed;
			c.id = o.pilotId;
			c.kind = GroundContact.FRIEND;
			c.priority = o.tac.pilot.priority;
			c.x = o.tac.picture.x;
			c.z = o.tac.picture.z;
			c.vx = Math.sin(h) * v;
			c.vz = Math.cos(h) * v;
			c.radius = navRules.halfDiag;
			c.heading = h;
			c.halfLength = navRules.halfLength;
			c.halfWidth = navRules.halfWidth;
		}
		return n;
	}

	// ------------------------------------------------------------------ back to virtual / lost / dead

	private static boolean virtualizePlatoon(ServerLevel l, CampaignSavedData d, CampaignGroundPlatoon p) {
		for (CampaignGroundTank rt : p.members) {
			CampaignUnit u = d.units.get(rt.unit);
			Object ship = u == null || u.shipId == 0 ? null : VsPhysics.shipById(l, u.shipId);
			if (ship != null && !GroundCampLedger.mayVirtualize(com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(l, ship))) {
				p.why = "有玩家在车上：不回虚拟";
				return false;
			}
            if(ship!=null&&!CampaignFarShells.capture(l,u,u.gvTel))return false;
		}
		for (CampaignGroundTank rt : p.members) {
			CampaignUnit u = d.units.get(rt.unit);
			if (u != null) toVirtual(l, d, u, rt);
		}
		p.real = false;
		p.formation = null;
		p.formationSig = "";
		p.farSince = -1;
		p.march.clear();
		return true;
	}

	/** The unit goes virtual where its hull stands; the hull (and any build) is deleted. */
	private static void toVirtual(ServerLevel l, CampaignSavedData d, CampaignUnit u, CampaignGroundTank rt) {
		long sid = u.shipId != 0 ? u.shipId : rt.shipId;
		CampaignGuardAps.capture(l, d, u, sid);
		if (sid != 0) {
			Object ship = VsPhysics.shipById(l, sid);
			Vec3 at = ship == null ? null : VsPhysics.worldPos(ship);
			if (at != null && Double.isFinite(at.lengthSqr())) {
                u.pos=at;
                var b=VsPhysics.worldBounds(ship);
                if(b!=null&&Double.isFinite(b.minY))u.pos=new Vec3(at.x,b.minY,at.z);
                u.vel=Vec3.ZERO;
            }
		}
		release(l, rt);
		u.shipId = 0;
		u.representation = "VIRTUAL";
		long tel = u.gvTel;
		u.gvTel = 0;
		d.shipsChanged();
		d.setDirty();
		if (sid != 0) {
			Object ship = VsPhysics.shipById(l, sid);
			if (ship != null && !VsPhysics.knownElsewhere(l, ship)) deleteUnitHull(l, u, sid, tel);
		}
		if (rt.build != null) {
			abandon(rt, u);
		}
	}

	/** The hull vanished under a real unit (deleted by an admin, other dimension): the unit goes virtual, nothing is deleted. */
	private static void lost(ServerLevel l, CampaignSavedData d, CampaignUnit u, CampaignGroundTank rt, String why) {
		RadarAddonMod.LOGGER.warn("[GV-5] armor {} lost ship {} ({}); back to virtual", u.contact, rt.shipId, why);
		CampaignGuardAps.capture(l, d, u, rt.shipId);
		release(l, rt);
		u.shipId = 0;
		u.representation = "VIRTUAL";
		u.gvTel = 0;
		d.shipsChanged();
		d.setDirty();
	}

	/** Runtime off the hull: gun registry, track watch, chunk tickets, nav slot. */
	private static void release(ServerLevel l, CampaignGroundTank rt) {
		if (rt.shipId != 0) {
			GroundGunRegistry.forget(rt.shipId);
			TrackRowWatch.forget(rt.shipId);
			AiFarKeep.release(l, rt.shipId);
		}
		if (rt.pilotId >= 0) {
			if (reservations != null) reservations.release(rt.pilotId);
			PILOT_USED[rt.pilotId] = false;
			rt.pilotId = -1;
		}
		rt.tac = null;
        rt.stalker=false;
		rt.shipId = 0;
		rt.box = null;
	}

    /** A saved TAOV id alone does not prove ownership after an unload, discard and reuse. */
    private static void deleteUnitHull(ServerLevel level, CampaignUnit unit, long sid, long tel) {
        StalkerCore core=StalkerCore.bound(sid);
        if (unit!=null && CityDefense.S50.equals(unit.blueprint)) {
            if (core==null || !core.matches(unit.id)) return;
        } else if (core!=null) return;
        deleteHull(level,sid,tel);
    }

    /** Turret contraption back to blocks, or return an S50 to TAOV under the campaign teardown guard. */
    private static void deleteHull(ServerLevel l, long sid, long tel) {
		Object ship = VsPhysics.shipById(l, sid);
		if (ship == null) return;
		ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, l);
		CampaignBodies.TEARDOWN.add(sid);
		try {
            if (StalkerCore.bound(sid)!=null) {
                var pool=com.verr1.taov.unstable.AIServer.MANAGER;
                if (pool!=null && pool.isAI(sid) && !pool.isInPool(sid) && pool.getLevelOf(sid).orElse(null)==l)
                    pool.discard(sid);
                return;
            }
			if (tel != 0 && yard != null && ExistingBlockEntities.get(yard, BlockPos.of(tel)) instanceof com.verr1.taov.mixinduck.ICannonAccess t && t.taov$isAssembled()) {
				try {
					t.taov$disassemble();
				} catch (RuntimeException e) {
					RadarAddonMod.LOGGER.warn("[GV-5] turret of ship {} did not disassemble: {}", sid, e.toString());
				}
			}
			VS2ShipOps.deleteShipById(l, sid);
		} finally {
			CampaignBodies.TEARDOWN.remove(sid);
		}
	}

	/** Runtime gone with the unit (dead / retired / removed). */
	private static void drop(ServerLevel l, CampaignSavedData d, @Nullable CampaignUnit u, CampaignGroundTank rt, boolean keepHull) {
		if (rt.build != null) abandon(rt, u);
		// PL-016 S5 (11-12 audit): keepHull was never read - a unit retired by another system (a node reset or conversion retired the
		// town defenders anchored on it) or pruned kept its hull in the street, a dead T-72 with no AI. Not when a player is aboard.
		long sid = rt.shipId != 0 ? rt.shipId : u != null ? u.shipId : 0L;
		// never a hull TAOV took back into its pool (a "removed_without_kill" retire, CampaignEvents.lost; or one CampaignBodies parked)
		boolean taovs = u != null && "removed_without_kill".equals(u.diagnostic) || CampaignBodies.POOLED.contains(sid) || abandonedInFlight(sid);
		if (!keepHull && sid != 0 && !taovs) {
			Object ship = VsPhysics.shipById(l, sid);
			if (ship != null && !VsPhysics.knownElsewhere(l, ship) && !com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(l, ship)) {
				RadarAddonMod.LOGGER.info("[GV-5] armor {} {}: hull {} deleted", rt.contact, u == null ? "gone from the campaign" : "retired", sid);
				deleteUnitHull(l, u, sid, u != null ? u.gvTel : 0L);
				if (u != null) {
					u.shipId = 0;
					u.representation = "VIRTUAL";
					u.gvTel = 0;
					d.shipsChanged();
					d.setDirty();
				}
			}
		}
		release(l, rt);
	}

	/**
	 * CampaignBodies.reclaimHulls (11-12 audit): TAOV lists a T-72's hull as free in its pool, or another unit flies it - it is not this
	 * tank's any more: the runtime lets go of it (nothing deleted), the unit goes virtual and is built again on its own hull. Before,
	 * the unit went virtual behind the runtime's back: the AI kept driving the old hull while a second one was built.
	 */
	static void hullTaken(ServerLevel l, CampaignSavedData d, CampaignUnit u, String why) {
		CampaignGroundTank rt = TANKS.get(u.id);
		if (rt != null && (rt.shipId != 0 || rt.tac != null)) lost(l, d, u, rt, why);
	}

	/**
	 * PL-016 S5 (user 11-12: "the tanks in town do not move at all"): one line on a defender for the log every 10 s - real / building /
	 * virtual, its platoon's goal (and why: its sector, a player it goes for, standing down) with the distance, the AI's mode and
	 * reason, the nav's state, its speed, and whatever holds it still (a broken track, a QoS freeze, a static hold).
	 */
	static String siegeStatus(ServerLevel l, CampaignUnit u) {
		CampaignGroundTank rt = TANKS.get(u.id);
		CampaignGroundPlatoon p = rt == null ? null : PLATOONS.get(rt.platoon);
		StringBuilder b = new StringBuilder(u.live() ? "real" : rt != null && rt.build != null ? "building" : "virtual");
		b.append(" at ").append(Math.round(u.pos.x)).append(',').append(Math.round(u.pos.z));
		if (p != null) {
			if (Double.isNaN(p.goalX)) b.append(", no goal (").append(p.siegeWhy).append(')');
			else b.append(String.format(Locale.ROOT, ", goal %.0f,%.0f %.0f m away (%s)", p.goalX, p.goalZ, Math.hypot(p.goalX - u.pos.x, p.goalZ - u.pos.z), p.siegeWhy));
			b.append(", platoon ").append(p.real ? "real" : "virtual").append(" rank ").append(rt.rank).append(" (").append(p.why).append(')');
			b.append(", shared vision: cued ").append(p.cued).append(" / told soldiers ").append(p.shared);   // GV-21
		}
		if (rt != null && rt.tac != null) {
			Object ship = VsPhysics.shipById(l, rt.shipId);
			b.append(String.format(Locale.ROOT, ", %.1f m/s", VsPhysics.linearVelocity(ship).length()));
			b.append(", nav ").append(rt.tac.picture.navDriving ? "driving" : rt.tac.picture.navArrived ? "arrived" : rt.tac.picture.navFailed ? "FAILED" : "idle");
			if (rt.immobile) b.append(", IMMOBILE (a track down / hold)");
			if (com.yourname.radaraddon.vs2.ShipQosManager.isFrozen(rt.shipId)) b.append(", FROZEN by QoS");
			if (VsPhysics.isStaticHeld(rt.shipId)) b.append(", STATIC HOLD");
			if (CampaignSiegeTanks.standDown(u)) b.append(", standing down");
			b.append(" | ").append(rt.tac.status());
		} else if (rt!=null && rt.stalker && StalkerCore.bound(rt.shipId)!=null)
            b.append(" | ").append(StalkerCore.bound(rt.shipId).status());
        else if (rt != null && !rt.why.isEmpty()) b.append(" | ").append(rt.why);
		return b.toString();
	}

	/** PL-016 S5: a build is in flight for this unit (its hull is appearing). */
	static boolean building(CampaignUnit u) {
		CampaignGroundTank rt = u == null ? null : TANKS.get(u.id);
		return rt != null && rt.build != null;
	}

	/**
	 * A build nobody wants any more (the platoon went virtual, the unit died, ground_ai 0): GV-3 keeps stepping it (it may not even have
	 * placed its hull yet), so it is parked here and its hull deleted when it ends ({@link #stepBuilds}); deleting mid-build would leave
	 * GV-3 turning / gluing a ship that is gone.
	 */
	private static void abandon(CampaignGroundTank rt, @Nullable CampaignUnit u) {
		ABANDONED.add(rt.build);
		ABANDONED_BY.add(u == null ? null : u.id);
		rt.build = null;
	}

	/** Whether {@code hull} belongs to an abandoned build still running. */
	static boolean abandonedInFlight(long hull) {
		for (GroundTankBuild b : ABANDONED) if (hull != 0 && GroundTankSpawner.shipId(b) == hull) return true;
		return false;
	}

	/**
	 * Release every hull, including variants. Only the original T-72 gets a salvage block.
	 */
	static void died(ServerLevel l, CampaignSavedData d, CampaignUnit u) {
		if (u.kind != CampaignKind.ARMOR) return;
		boolean laid = WRECK_LAID.equals(u.diagnostic);
		CampaignGroundTank rt = TANKS.remove(u.id);
		double heading = rt != null && rt.tac != null ? rt.tac.picture.heading : 0.0;
		long sid = u.shipId != 0 ? u.shipId : rt == null ? 0L : rt.shipId;
		if (sid != 0) {
			if (u.hp <= 0) com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties.campaignDeath(l, sid);
			Object ship = VsPhysics.shipById(l, sid);
			Vec3 at = ship == null ? null : VsPhysics.worldPos(ship);
			if (at != null && Double.isFinite(at.lengthSqr())) u.pos = at;
			if (ship != null && !VsPhysics.knownElsewhere(l, ship)) deleteUnitHull(l, u, sid, u.gvTel);
			u.shipId = 0;
			d.shipsChanged();
		}
		if (rt != null) drop(l, d, u, rt, true);   // the hull was deleted above
		u.gvTel = 0;
		u.gvBuild = 0;
		// Re-evaluate from the saved model even on later destroy ticks, when the runtime and ship are gone.
		if (!usesLegacyWreck(u)) return;
		if (!GroundCampLedger.layWreck(laid, rt != null, sid, owns(d, u), pendingMigration(d, u))) return;
		u.diagnostic = WRECK_LAID;   // once: CampaignBases.tick calls destroy for a dead unit every second until it is pruned
		d.setDirty();
		BlockPos col = BlockPos.containing(u.pos);
		if (!CampaignChunks.loaded(l, col)) return;
		int top = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col.getX(), col.getZ());
		// 11-12 audit: under a town's tram wire or a balcony the wreck goes on the street, not on the wire 7-8 blocks up (as spot reads it)
		net.minecraft.world.level.chunk.LevelChunk wch = l.getChunkSource().getChunkNow(col.getX() >> 4, col.getZ() >> 4);
		if (wch != null) top = new com.yourname.radaraddon.ai.ground.GroundColumnRead(l).surface(wch, col.getX(), col.getZ(), top - 1, 3) + 1;
		for (int y = top - 2; y <= top + 2; y++) if (l.getBlockState(new BlockPos(col.getX(), y, col.getZ())).getBlock() instanceof CampaignVehicleBlock) return;
		for (int y = top; y <= top + 2; y++) {
			BlockPos p = new BlockPos(col.getX(), y, col.getZ());
			BlockState s = l.getBlockState(p);
			if (!s.isAir() && !s.canBeReplaced()) continue;
			Direction f = Direction.fromYRot(-Math.toDegrees(heading));
			l.setBlock(p, RadarAddonMod.CAMPAIGN_T72.get().defaultBlockState().setValue(CampaignVehicleBlock.FACING, f).setValue(CampaignVehicleBlock.WRECK, true),
					Block.UPDATE_ALL);
			if (l.getBlockEntity(p) instanceof CampaignVehicleBlockEntity be) be.markWreck(l);
			return;
		}
	}

	/** A tank that stays ground AI under ground_ai 0: a town's defender (S5), a stronghold's counterattack tank (CZ-G). */
	private static boolean kept(@Nullable CampaignUnit u) {
		return CampaignSiegeTanks.siege(u) || CampaignContestGround.contest(u);
	}

	/** ground_ai 0 with node tanks still run as ground AI (keepSiege: the towns' defenders and counterattack tanks are not counted). */
	private static boolean nodeTanksRunning(CampaignSavedData d, boolean keepSiege) {
		for (CampaignGroundTank rt : TANKS.values()) if (!keepSiege || !kept(d.units.get(rt.unit))) return true;
		return false;
	}

	/**
	 * ground_ai 0: every real tank goes virtual at home; no parked block replaces it.
	 * keepSiege (PL-016 S5): the towns' defenders stay as they are.
	 */
	private static void revertAll(ServerLevel l, CampaignSavedData d, boolean keepSiege) {
		for (CampaignGroundTank rt : new ArrayList<>(TANKS.values())) {
			CampaignUnit u = d.units.get(rt.unit);
			if (keepSiege && kept(u)) continue;
			if (u != null) {
				Object ship = u.shipId == 0 ? null : VsPhysics.shipById(l, u.shipId);
				if (ship != null && com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(l, ship)) continue;
				toVirtual(l, d, u, rt);
				if (u.alive()) u.pos = u.home;
			} else drop(l, d, null, rt, false);
			TANKS.remove(rt.unit);
		}
		// keepSiege: the defenders' platoons (negative keys) stay real; the node platoons go
		for (Iterator<CampaignGroundPlatoon> it = PLATOONS.values().iterator(); it.hasNext(); ) {
			CampaignGroundPlatoon p = it.next();
			if (!keepSiege || p.node >= 0) it.remove();
		}
		ORDER.clear();
		ORDER.addAll(PLATOONS.values());
		RadarAddonMod.LOGGER.info("[GV-5] ground_ai off: node armors stood down{}", keepSiege ? " (town defenders stay)" : "");
	}

	/**
	 * PL-016 S5: a town's defender whose siege is over leaves the field: its hull (or build) goes, no wreck, no reward, the unit is
	 * retired (pruned with the others). A hull with a player aboard stays until the player is off.
	 */
	static void retire(ServerLevel l, CampaignSavedData d, CampaignUnit u) {
		CampaignGroundTank rt = TANKS.get(u.id);
		Object ship = u.shipId == 0 ? null : VsPhysics.shipById(l, u.shipId);
		if (ship != null && com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(l, ship)) return;
		if (rt != null) {
			toVirtual(l, d, u, rt);
			TANKS.remove(u.id);
		} else if (ship != null && !VsPhysics.knownElsewhere(l, ship)) {
			deleteUnitHull(l, u, u.shipId, u.gvTel);
			u.shipId = 0;
			u.representation = "VIRTUAL";
			u.gvTel = 0;
			d.shipsChanged();
		}
		u.retired = true;
		d.setDirty();
	}

	/**
	 * PL-016 S5 (11-06, after a reload: defenders built in a row on the beach by the player's spawn, far from their town): a defender
	 * found out of its town goes back on its sector's seed, virtual (its hull or build, if any, deleted; never with a player aboard).
	 * Its platoon goes virtual too when none of it is left real. False when it must wait (a player aboard).
	 */
	static boolean reanchor(ServerLevel l, CampaignSavedData d, CampaignUnit u, Vec3 at) {
		Object ship = u.shipId == 0 ? null : VsPhysics.shipById(l, u.shipId);
		if (ship != null && com.yourname.radaraddon.blueprint.BlueprintIO.hasPlayerOnShip(l, ship)) return false;
		CampaignGroundTank rt = TANKS.get(u.id);
		if (rt != null) {
			toVirtual(l, d, u, rt);
			CampaignGroundPlatoon p = PLATOONS.get(rt.platoon);
			if (p != null) {
				p.march.clear();
				boolean real = false;
				for (CampaignGroundTank m : p.members) {
					CampaignUnit o = m == rt ? null : d.units.get(m.unit);
					real |= m != rt && (m.build != null || o != null && o.live());
				}
				if (!real) p.real = false;
			}
		} else if (ship != null && !VsPhysics.knownElsewhere(l, ship)) {
			deleteUnitHull(l, u, u.shipId, u.gvTel);
			u.shipId = 0;
			u.representation = "VIRTUAL";
			u.gvTel = 0;
			d.shipsChanged();
		}
		u.pos = at;
		u.home = at;
		d.setDirty();
		return true;
	}

	// ------------------------------------------------------------------ hooks used by other campaign classes

	/** CampaignCbcHits.kinetic: the campaign T-72 whose real hull holds this (shipyard) block, else null. */
	@Nullable
	static CampaignUnit hullUnit(ServerLevel l, BlockPos pos) {
		if (TANKS.isEmpty()) return null;
		long id = VsPhysics.shipId(VsPhysics.shipAt(l, pos));
		if (id == 0) return null;
		CampaignUnit u = CampaignRuntime.unit(l, id);
		return u != null && u.kind == CampaignKind.ARMOR && u.live() ? u : null;
	}

	/** CampaignCbcHits.stamp: a cannon round leaving one of our tanks (on its hull, or within 10 m of it) → that unit's contact, else 0. */
	static long sourceNear(ServerLevel l, Vec3 at) {
		if (TANKS.isEmpty()) return 0L;
		long id = VsPhysics.shipId(VsPhysics.shipAt(l, BlockPos.containing(at)));
		for (CampaignGroundTank rt : TANKS.values()) {
			if (rt.shipId == 0) continue;
			if (rt.shipId == id || Math.abs(rt.x - at.x) < 10 && Math.abs(rt.z - at.z) < 10 && Math.abs(rt.y - at.y) < 10) return rt.contact;
		}
		return 0L;
	}

	// ------------------------------------------------------------------ commands / report

	static java.util.Collection<CampaignGroundTank> deployedTanks() {
        return java.util.Collections.unmodifiableCollection(TANKS.values());
    }

    @Nullable
    public static CampaignGroundTank byShip(long shipId) {
		for (CampaignGroundTank rt : TANKS.values()) if (rt.shipId == shipId && shipId != 0) return rt;
		return null;
	}

	@Nullable
	public static CampaignGroundPlatoon platoonOf(CampaignGroundTank rt) {
		return rt == null ? null : PLATOONS.get(rt.platoon);
	}

	public static String summary(ServerLevel l) {
		CampaignSavedData d = CampaignSavedData.get(l);
		int real = 0, building = 0, virt = 0, platoonsReal = 0;
		for (CampaignGroundTank rt : TANKS.values()) {
			if (rt.build != null) building++;
			else if (rt.tac != null) real++;
			else virt++;
		}
		for (CampaignGroundPlatoon p : PLATOONS.values()) if (p.real) platoonsReal++;
		double avg = statTicks == 0 ? 0 : statNanos / 1.0e6 / statTicks;
		double perTank = real == 0 ? 0 : avg / real;
		long denied = sightBudget == null ? 0 : sightBudget.raysDenied - statDenied0;
		String pause = pauseStatus(d);
		return String.format(Locale.ROOT,
				"地面 AI 坦克（ground_ai=%s）：实体 %d / 建造中 %d / 虚拟 %d；排 %d（实体 %d）；主线程 %.3f ms/tick（每车 %.3f，最差 %.2f ms）；"
						+ "射线 %.2f/tick（峰 %d，配额 %d，拒 %d）；导航预算 %.1f ms/tick%s",
				enabled(d) ? "1" : "0", real, building, virt, PLATOONS.size(), platoonsReal, avg, perTank, statWorst / 1.0e6,
				statTicks == 0 ? 0.0 : (double) statRays / statTicks, statRayMax, RULES.raysPerTick, denied, RULES.navNanosPerTick / 1.0e6,
				pause.isEmpty() ? "" : "；" + pause);
	}

	public static String tankStatus(CampaignGroundTank rt) {
		String tac = rt.tac == null ? "无战术单位" : rt.tac.status();
		return String.format(Locale.ROOT, "装甲车 #%d 排 %d/%d 位 %d %s%s %.3f ms/拍（最差 %.2f）%s", rt.contact, rt.platoon / 16, rt.platoon % 16, rt.rank,
				rt.immobile ? "【断履带死战】" : "", tac, rt.msPerTick(), rt.worst / 1.0e6, rt.why.isEmpty() ? "" : " · " + rt.why);
	}

	public static String platoonStatus(CampaignGroundPlatoon p) {
		StringBuilder sb = new StringBuilder(String.format(Locale.ROOT, "排 %d/%d 节点 %d 区 %d %s %d 车 家 (%.0f, %.0f)%s%s", p.node, p.key % 16, p.node, p.zone,
				p.real ? "实体" : "虚拟", p.members.size(), p.homeX, p.homeZ,
				Double.isNaN(p.goalX) ? " 巡逻" : String.format(Locale.ROOT, " 驰援节点 (%.0f, %.0f)", p.goalX, p.goalZ),
				p.why.isEmpty() ? "" : " · " + p.why));
		if (p.march.active()) sb.append(String.format(Locale.ROOT, " 虚拟行军 %.0f/%.0f m%s", p.march.s, p.march.length, p.march.road ? "（路网）" : "（越野）"));
		return sb.toString();
	}

	/** Nearest platoon to (x, z) (any state). */
	@Nullable
	public static CampaignGroundPlatoon nearestPlatoon(ServerLevel l, double x, double z) {
		CampaignSavedData d = CampaignSavedData.get(l);
		CampaignGroundPlatoon best = null;
		double bd = Double.POSITIVE_INFINITY;
		for (CampaignGroundPlatoon p : PLATOONS.values()) {
			if (p.members.isEmpty()) continue;
			CampaignUnit u = d.units.get(p.members.get(0).unit);
			if (u == null) continue;
			double dist = Math.hypot(u.pos.x - x, u.pos.z - z);
			if (dist < bd) {
				bd = dist;
				best = p;
			}
		}
		return best;
	}

	/** OP: make this platoon real now (still within maxLive). */
	public static String spawn(ServerLevel l, CampaignGroundPlatoon p) {
		CampaignSavedData d = CampaignSavedData.get(l);
		if (!enabled(d)) return pauseStatus(d).isEmpty() ? "ground_ai=0（节点坦克关闭）" : pauseStatus(d);
		if (p.real) return "该排已是实体";
		int live = 0;
		for (CampaignGroundTank rt : TANKS.values()) if (rt.shipId != 0 || rt.build != null) live++;
		if (live + p.members.size() > RULES.maxLive) return "实体坦克已达上限 " + RULES.maxLive;
		p.real = true;
		p.retryAt = 0;
		p.fails = 0;
		p.farSince = -1;
		p.why = "OP 指令实体化";
		p.holdUntil = d.clock + 6000;   // GV-11: 5 min before the far rule may send it back
		return "排 " + p.node + "/" + p.key % 16 + " 开始实体化（" + p.members.size() + " 车）";
	}

	/** OP: every real platoon back to virtual now (no kill, no wreck). */
	public static int clearAll(ServerLevel l) {
		CampaignSavedData d = CampaignSavedData.get(l);
		int n = 0;
		for (CampaignGroundPlatoon p : PLATOONS.values()) if (p.real && virtualizePlatoon(l, d, p)) n++;
		return n;
	}

	/** Reset the timing report. */
	public static void resetStats() {
		statTicks = statNanos = statWorst = statRays = statRayMax = 0;
		statDenied0 = sightBudget == null ? 0 : sightBudget.raysDenied;
		for (CampaignGroundTank rt : TANKS.values()) {
			rt.nanos = rt.ticks = rt.worst = 0;
		}
	}

	// ------------------------------------------------------------------ world events

	@SubscribeEvent
	public static void onBreak(BlockEvent.BreakEvent e) {
		if (terrain != null && e.getLevel() == world && !TANKS.isEmpty()) terrain.onBlockChanged(e.getPos().getX(), e.getPos().getZ());
	}

	@SubscribeEvent
	public static void onPlace(BlockEvent.EntityPlaceEvent e) {
		if (terrain != null && e.getLevel() == world && !TANKS.isEmpty()) terrain.onBlockChanged(e.getPos().getX(), e.getPos().getZ());
	}

	@SubscribeEvent
	public static void onExplosion(ExplosionEvent.Detonate e) {
		if (terrain == null || e.getLevel() != world || TANKS.isEmpty()) return;
		long last = Long.MIN_VALUE;
		for (BlockPos p : e.getAffectedBlocks()) {
			long key = ((long) (p.getX() >> 4) << 32) ^ ((p.getZ() >> 4) & 0xffffffffL);
			if (key == last) continue;
			last = key;
			terrain.onBlockChanged(p.getX(), p.getZ());
		}
	}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload e) {
		if (e.getLevel() == world) clear();
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		clear();
	}

	static void clear() {
		TANKS.clear();
		PLATOONS.clear();
		ORDER.clear();
		ROADS.clear();
		ROADS_AT.clear();
		ABANDONED.clear();
		ABANDONED_BY.clear();
		java.util.Arrays.fill(PILOT_USED, false);
		TrackRowWatch.clear();
		world = null;
		terrain = null;
		map = null;
		reservations = null;
		navBudget = null;
		sightBudget = null;
		sight = null;
		statTicks = statNanos = statWorst = statRays = statRayMax = statDenied0 = 0;
		turretFailsInRow = turretTrips = 0;
		pauseUntil = Long.MIN_VALUE;
		pauseWhy = "";
	}
}
