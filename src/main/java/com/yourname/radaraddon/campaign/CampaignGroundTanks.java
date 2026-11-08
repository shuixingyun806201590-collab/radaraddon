package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.ai.ground.GroundModel;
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
import com.yourname.radaraddon.ai.ground.nav.GroundContact;
import com.yourname.radaraddon.campaign.siege.SiegeSpotCheck;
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
 * <li><b>Old saves</b>: static {@code campaign_t72} blocks are taken off the pad when their chunk is loaded (the pad stays: the tank is
 * built on it); {@code ground_ai 0} sends every tank back to virtual at home, and {@link CampaignBases} lays the static blocks again.</li>
 * <li><b>Damage</b>: same ledger as the old T-72 — a CBC round on the hull charges the same kinetic damage
 * ({@link CampaignCbcHits#kinetic}), track hits break the belt (TR-4 → {@link TrackRowWatch} → immobile), a kill leaves the same
 * burning {@code campaign_t72} wreck ({@link #died}).</li>
 * </ul>
 * Top-level class (event subscriber), no lambdas on the tick path.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CampaignGroundTanks {
	public static final String BLUEPRINT = "t72";
	public static final String HOLD_TASK = "GV_HOLD";
	/** Saved on a dead T-72 (its diagnostic) once its wreck was laid. */
	static final String WRECK_LAID = "gv_wreck";
	static final int PILOTS = 16;
	static final GroundCampRules RULES = new GroundCampRules();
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
	 * campaign clock until which ground AI pauses like {@code ground_ai 0} (static T-72 blocks), and the last failure's reason.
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

	/** The campaign runs its T-72s as ground AI tanks (config ground_ai, default 1), unless the GV-8 turret breaker paused it. */
	public static boolean enabled(CampaignSavedData d) {
		return d.config.get("ground_ai") >= 0.5 && d.clock >= pauseUntil;
	}

	/** GV-8: a build whose hull was made but whose turret would not assemble; three in a row pause ground AI (static T-72s). */
	private static void turretFailed(CampaignSavedData d, CampaignGroundTank rt, String why) {
		turretFailsInRow++;
		if (!GroundCampLedger.turretTrips(RULES, turretFailsInRow)) return;
		long pause = GroundCampLedger.turretPause(RULES, turretTrips);
		turretTrips++;
		turretFailsInRow = 0;
		pauseUntil = d.clock + pause;
		pauseWhy = why;
		RadarAddonMod.LOGGER.warn("[GV-8] {} T-72 turrets in a row did not assemble (last: T-72 {} {}): ground AI paused {} s, node T-72s back to static blocks",
				RULES.turretTripFails, rt.contact, why, pause / 20);
	}

	/** GV-8: the turret breaker's status line (empty when it is closed). */
	static String pauseStatus(CampaignSavedData d) {
		if (d.clock >= pauseUntil) return "";
		return String.format(Locale.ROOT, "炮塔装配连续失败，地面 AI 暂停 %d s（静态 T-72）：%s", (pauseUntil - d.clock) / 20, pauseWhy);
	}

	/**
	 * This unit is a ground AI tank (not a static block) under the current config. PL-016 S5: a town's defending tank always is (it
	 * exists only during a siege and is never laid as a static block, whatever ground_ai says).
	 */
	public static boolean owns(CampaignSavedData d, CampaignUnit u) {
		return u != null && u.kind == CampaignKind.T72 && (enabled(d) || CampaignSiegeTanks.siege(u));
	}

	// ------------------------------------------------------------------ tick

	/** One campaign tick (CampaignRuntime.run, overworld, campaign enabled and not held). */
	static void tick(ServerLevel l, CampaignSavedData d) {
		if (l.dimension() != Level.OVERWORLD || !VS2ReflectionHelper.isLiveMinecraftLevel(l)) return;
		if (d.clock % 20 == 0) CampaignSiegeTanks.tick(l, d);   // PL-016 S5: town defenders in / home, before the plan groups them
		boolean all = enabled(d);
		// PL-016 S5: a town's defenders run as ground AI under ground_ai 0 too (only the node tanks go back to static blocks); the
		// turret breaker pauses them as well
		boolean siege = d.clock >= pauseUntil && CampaignSiegeTanks.any(d);
		if (!all) {
			if (d.clock % 20 == 0 && nodeTanksRunning(d, siege)) revertAll(l, d, siege);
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
			if (u.kind != CampaignKind.T72 || !u.alive()) continue;
			if (!all && !CampaignSiegeTanks.siege(u)) continue;
			alive.add(u.id);
			int key = com.yourname.radaraddon.campaign.siege.SiegeTankPlan.groupKey(u.node, u.group, u.siegeSector);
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
				p.zone = CampaignSiegeTanks.siege(u) ? CampaignSiegeTanks.roadZone(u) : CampaignRuntime.zoneOf(d, u.node);
				if (rt.rank == 0) {
					p.homeX = u.home.x;
					p.homeZ = u.home.z;
				}
				p.lastHit = Math.max(p.lastHit, u.lastHit);
				migrate(l, d, n, u);
				orphanBuild(l, d, u, rt);
				if (u.live() && rt.tac == null && rt.build == null) {
					attach(l, d, u, rt);
					if (u.live()) p.real = true;   // a reloaded real platoon stays real
				}
			}
			// PL-016 S5: a defenders' platoon (negative key) goes to its sector's seed and holds there; node platoons as before
			double[] siegeGoal = g.getKey() < 0 && !list.isEmpty() ? CampaignSiegeTanks.goal(list.get(0)) : null;
			for (CampaignGroundPlatoon p : PLATOONS.values()) {
				if (p.node != g.getKey() || !keys.contains(p.key)) continue;
				if (g.getKey() < 0) {
					p.goalX = siegeGoal != null ? siegeGoal[0] : Double.NaN;
					p.goalZ = siegeGoal != null ? siegeGoal[1] : Double.NaN;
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
		double[] px = new double[n], pz = new double[n];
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
			double sx = 0, sz = 0;
			int k = 0;
			for (CampaignGroundTank rt : p.members) {
				CampaignUnit u = d.units.get(rt.unit);
				if (u == null) continue;
				if (rt.build != null || u.live() && rt.tac == null || pendingMigration(d, u)) busy[i] = true;
				if (rt.tac != null && rt.tac.fighting()) fighting[i] = true;
				if (rt.build != null || u.live()) liveCount++;
				if (k == 0 || p.real) {
					sx += u.pos.x;
					sz += u.pos.z;
					k++;
				}
			}
			px[i] = k == 0 ? p.homeX : sx / k;
			pz[i] = k == 0 ? p.homeZ : sz / k;
			// PL-016 S5 (11-06, after a reload: defenders built on the beach by the spawn): a defenders' platoon whose town is not on the
			// board (sectors still being cut after the reload) has no goal: it neither marches nor materializes until it is
			if (!p.real && !held(p)) virtualMarch(l, d, p);
		}
		List<double[]> players = players(l, d);
		double[] plx = new double[players.size()], plz = new double[players.size()];
		for (int i = 0; i < players.size(); i++) {
			plx[i] = players.get(i)[0];
			plz[i] = players.get(i)[1];
		}
		int[] out = GroundCampPlan.decide(RULES, d.clock, n, px, pz, members, live, busy, fighting, lastHit, farSince, retryAt, liveCount, plx, plz, plx.length);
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
				else if (watcherNear(l, px[i], pz[i], RULES.liveFar)) p.why = "有玩家在看（创造 / 生存）：不回虚拟";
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
			RadarAddonMod.LOGGER.info("[GV-5] T-72 {} migrated from its static block at {} to a ground AI tank", u.contact, p.toShortString());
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
			RadarAddonMod.LOGGER.warn("[GV-5] T-72 {}: deleting hull {} of a build cut off by a restart", u.contact, id);
			deleteHull(l, id, 0L);
		}
	}

	private static List<double[]> players(ServerLevel l, CampaignSavedData d) {
		List<double[]> out = new ArrayList<>();
		for (ServerPlayer p : l.players()) {
			if (p == null || !p.isAlive() || CampaignIntel.exempt(d, p) || p instanceof net.minecraftforge.common.util.FakePlayer) continue;
			Vec3 at = CampaignIntel.playerPos(p);
			if (at != null) out.add(new double[] {at.x, at.z});
		}
		return out;
	}

	/** GV-11: any living, non-spectator player (creative included) within {@code range} of (x, z). */
	private static boolean watcherNear(ServerLevel l, double x, double z, double range) {
		for (ServerPlayer p : l.players()) {
			if (p == null || !p.isAlive() || p.isSpectator() || p instanceof net.minecraftforge.common.util.FakePlayer) continue;
			Vec3 at = CampaignIntel.playerPos(p);
			if (at != null && Math.hypot(at.x - x, at.z - z) <= range) return true;
		}
		return false;
	}

	/** Virtual platoon: march to the node under attack, else back home; the members' positions follow the column. */
	private static void virtualMarch(ServerLevel l, CampaignSavedData d, CampaignGroundPlatoon p) {
		if (p.members.isEmpty()) return;
		CampaignUnit lead = d.units.get(p.members.get(0).unit);
		if (lead == null || p.members.get(0).immobile || HOLD_TASK.equals(lead.task)) return;
		double gx = Double.isNaN(p.goalX) ? p.homeX : p.goalX, gz = Double.isNaN(p.goalZ) ? p.homeZ : p.goalZ;
		if (Math.hypot(gx - lead.pos.x, gz - lead.pos.z) < 30.0 && !p.march.active()) return;
		if (!p.march.active() || Math.hypot(p.march.goalX - gx, p.march.goalZ - gz) > 30.0) {
			GroundRoadNet net = ROADS.get(p.zone);
			p.march.plan(net == null ? null : net.graph, lead.pos.x, lead.pos.z, gx, gz, RULES);
		}
		p.march.advance(1.0, RULES);
		double[] at = new double[3];
		for (CampaignGroundTank rt : p.members) {
			CampaignUnit u = d.units.get(rt.unit);
			if (u == null || u.live() || rt.build != null) continue;
			p.march.member(rt.rank, RULES, at);
			if (Double.isFinite(at[0] + at[1])) u.pos = new Vec3(at[0], u.pos.y, at[1]);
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
			if (sid > 0 && (u == null || u.shipId != sid)) {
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
				if (d.clock - rt.buildAt > 400) RadarAddonMod.LOGGER.warn("[GV-5] T-72 {} build still running after 20 s", rt.contact);
				continue;
			}
			rt.build = null;
			CampaignGroundPlatoon p = PLATOONS.get(rt.platoon);
			// PL-016 11-08 (server log: the same two town defenders built and deleted every 0.5 s, 197 builds, TPS 12): "still wanted" is
			// owns() - ground_ai on, or a town's defender, which runs under ground_ai 0 too. enabled(d) alone said no to every defender
			// under ground_ai 0, so each finished hull was deleted as unwanted, with no failure counted and no back-off, and built again.
			int verdict = GroundCampLedger.buildDone(GroundTankSpawner.ok(b), u != null && u.alive(), p != null && p.real, owns(d, u));
			if (GroundTankSpawner.turretFailed(b)) turretFailed(d, rt, GroundTankSpawner.turretWhy(b));
			if (verdict != GroundCampLedger.BIND) {
				if (sid > 0) deleteHull(l, sid, GroundTankSpawner.telYard(b) == null ? 0L : GroundTankSpawner.telYard(b).asLong());
				if (u != null) {
					u.gvBuild = 0;
					d.setDirty();
				}
				if (verdict == GroundCampLedger.DELETE_RETRY) {
					p.fails++;
					p.retryAt = d.clock + GroundCampLedger.retryDelay(RULES, p.fails);
					rt.why = "建造失败：" + (GroundTankSpawner.turretFailed(b) ? "炮塔没装上 " + GroundTankSpawner.turretWhy(b) + "（" + GroundTurretWhy.text(GroundTankSpawner.turretWhy(b)) + "）" : GroundTankSpawner.result(b));
					RadarAddonMod.LOGGER.warn("[GV-5] T-72 {} build failed: {}", rt.contact, GroundTankSpawner.result(b));
				} else if (p != null && p.real && u != null && u.alive()) {
					// deleted as unwanted while its platoon would start it again at once: never a tight build-delete loop, whatever the reason
					p.fails++;
					p.retryAt = d.clock + GroundCampLedger.retryDelay(RULES, p.fails);
					RadarAddonMod.LOGGER.warn("[GV-5] T-72 {} built but not wanted (ground_ai {}, town defender {}): hull {} deleted, next try in {} s",
							rt.contact, d.config.get("ground_ai"), CampaignSiegeTanks.siege(u), sid, (p.retryAt - d.clock) / 20);
				}
				continue;
			}
			u.shipId = sid;
			u.representation = "LIVE";
			u.gvTel = GroundTankSpawner.telYard(b) == null ? 0 : GroundTankSpawner.telYard(b).asLong();
			u.gvBuild = 0;
			u.hullBlocks = 100;
			d.shipsChanged();
			d.setDirty();
			p.fails = 0;
			turretFailsInRow = 0;
			turretTrips = 0;
			createTac(l, u, rt, sid, GroundTankSpawner.telYard(b), GroundTankSpawner.blueprintOf(b));
			RadarAddonMod.LOGGER.info("[GV-5] T-72 {} is real: ship {}", u.contact, sid);
		}
		for (CampaignGroundPlatoon p : PLATOONS.values()) {
			if (!p.real || d.clock < p.retryAt) continue;
			for (CampaignGroundTank rt : p.members) {
				if (active >= RULES.maxBuilding) return;
				CampaignUnit u = d.units.get(rt.unit);
				if (u == null || !GroundCampLedger.mayBuild(u.alive(), u.live(), u.shipId, rt.build != null, pendingMigration(d, u))) continue;
				if (startBuild(l, d, u, rt, p)) active++;
				else if (d.clock >= p.retryAt) {
					p.fails++;
					p.retryAt = d.clock + GroundCampLedger.retryDelay(RULES, p.fails);
				}
			}
		}
	}

	private static boolean startBuild(ServerLevel l, CampaignSavedData d, CampaignUnit u, CampaignGroundTank rt, CampaignGroundPlatoon p) {
		GroundBlueprint bp = GroundTankSpawner.blueprint(l, BLUEPRINT);
		if (bp == null) {
			rt.why = "没有蓝图 " + BLUEPRINT;
			return false;
		}
		boolean defender = CampaignSiegeTanks.siege(u);
		double[] seed = defender ? CampaignSiegeTanks.goal(u) : null;   // PL-016 S5: a defender is built round its sector's seed
		net.minecraft.world.level.ChunkPos cp = new net.minecraft.world.level.ChunkPos(seed != null ? BlockPos.containing(seed[0], 0, seed[1]) : BlockPos.containing(u.pos));
		com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.request(l, u.id, cp, com.yourname.radaraddon.munition.terrain.LeasePurpose.REPRESENTATION, 3);
		Vec3 ground = defender ? siegeSpot(l, bp, u, rt) : spot(l, bp, u.pos.x, u.pos.z);
		if (ground == null) {
			if (!defender) rt.why = "附近没有能放车的平地（或区块未加载）";
			return false;
		}
		for (BlockPos c : GroundTankSpawner.footprint(bp, ground)) {
			BlockState s = l.getBlockState(c);
			if (s.getBlock() instanceof CampaignVehicleBlock && s.getValue(CampaignVehicleBlock.WRECK)) l.setBlock(c, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
		GroundTankBuild b = GroundTankSpawner.request(l, BLUEPRINT, ground, 0.0);
		if (b == null) {
			rt.why = "建造队列已满";
			return false;
		}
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
			if (crowded(cx, cz)) continue;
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

	/** PL-016 S5: town defenders look this far round their spot for an open street cell (rings of {@link #SIEGE_SPOT_STEP} m). */
	static final int SIEGE_SPOT_RINGS = 12;
	static final double SIEGE_SPOT_STEP = 4.0;

	/**
	 * PL-016 S5 (user 11-06 in game: defenders built on roofs and in courtyards wedged between house walls, one on its end, some sunk):
	 * an open street / plaza cell for the defender's hull, else null (it waits; never built into walls). Over the hull's square (largest
	 * half extent of the blueprint, rotation-proof, + 1 block) every column must be at the centre's level or one lower with solid ground
	 * three blocks under it (a roof has a room under it), the centre within {@link SiegeSpotCheck#LEVEL_SLACK} of its sector's street
	 * level, and the hull's box over the floor clear (air, plants, old wrecks). Logs the cell, ground y and reason.
	 * <p>
	 * 11-06 (after a world reload: five defenders built in a row on the beach by the player's spawn, one on the water): only cells in
	 * the besieged town's sectors ({@link SiegeSpotCheck#place}: not on a campaign node, the world spawn or a player), searched round
	 * its sector's seed first, then round where it stands when that is in town; with the town not posted (sectors still being cut
	 * after a reload) it waits.
	 */
	@Nullable
	static Vec3 siegeSpot(ServerLevel l, GroundBlueprint bp, CampaignUnit u, CampaignGroundTank rt) {
		com.yourname.radaraddon.campaign.siege.SiegeTankTown town = CampaignSiegeTanks.town(u);
		if (town == null || town.count() == 0) {
			rt.why = "守城坦克：城镇扇区未就绪，等待";
			return null;
		}
		int half = 0, low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
		for (BlockPos rel : bp.positions) {
			half = Math.max(half, Math.max(Math.abs(rel.getX() - bp.tel.getX()), Math.abs(rel.getZ() - bp.tel.getZ())));
			low = Math.min(low, rel.getY());
			high = Math.max(high, rel.getY());
		}
		half += 1;
		int height = high - low + 2;
		// where to look: its sector's seed first, then where it stands (in town only)
		int own = u.siegeSector >= 0 && u.siegeSector < town.count() ? u.siegeSector : -1;
		int here = town.sectors.at((int) Math.floor(u.pos.x), (int) Math.floor(u.pos.z));
		double[] originX = new double[2], originZ = new double[2];
		int origins = 0;
		if (own >= 0) {
			originX[origins] = town.seedX[own];
			originZ[origins++] = town.seedZ[own];
		}
		if (here >= 0) {
			originX[origins] = u.pos.x;
			originZ[origins++] = u.pos.z;
		}
		if (origins == 0) {
			originX[origins] = town.seedX[0];
			originZ[origins++] = town.seedZ[0];
		}
		CampaignSavedData d = CampaignSavedData.get(l);
		BlockPos spawn = l.getSharedSpawnPos();
		List<double[]> people = new ArrayList<>();
		for (ServerPlayer pl : l.players()) {
			if (pl == null || !pl.isAlive() || pl.isSpectator()) continue;
			Vec3 at = CampaignIntel.playerPos(pl);
			if (at != null) people.add(new double[] {at.x, at.z});
		}
		com.yourname.radaraddon.ai.ground.GroundColumnRead column = new com.yourname.radaraddon.ai.ground.GroundColumnRead(l);
		int side = 2 * half + 1;
		int[] tops = new int[side * side];
		boolean[] solid = new boolean[side * side];
		int[] count = new int[SiegeSpotCheck.WHY.length];
		BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
		int n = 1 + SIEGE_SPOT_RINGS * 8;
		for (int o = 0; o < origins; o++) {
			for (int i = 0; i < n; i++) {
				double ox = 0, oz = 0;
				if (i > 0) {
					int ring = (i - 1) / 8 + 1, k = (i - 1) % 8;
					double a = k * Math.PI / 4.0 + (ring % 2 == 0 ? Math.PI / 8.0 : 0.0), r = ring * SIEGE_SPOT_STEP;
					ox = Math.sin(a) * r;
					oz = Math.cos(a) * r;
				}
				int cx = (int) Math.floor(originX[o] + ox), cz = (int) Math.floor(originZ[o] + oz);
				int sector = town.sectors.at(cx, cz);
				double nodeGap = Double.POSITIVE_INFINITY, playerGap = Double.POSITIVE_INFINITY;
				for (CampaignNode node : d.nodes.values()) nodeGap = Math.min(nodeGap, Math.hypot(node.pos.x - cx - 0.5, node.pos.z - cz - 0.5));
				for (double[] pl : people) playerGap = Math.min(playerGap, Math.hypot(pl[0] - cx - 0.5, pl[1] - cz - 0.5));
				int v = SiegeSpotCheck.place(sector, nodeGap, Math.hypot(spawn.getX() - cx, spawn.getZ() - cz), playerGap);
				if (v != SiegeSpotCheck.OK) {
					count[v]++;
					continue;
				}
				if (crowded(cx + 0.5, cz + 0.5)) continue;
				int street = town.sectors.zones.get(sector).level;
				int floor = topBlock(l, column, cx, cz);
				boolean loaded = floor != Integer.MIN_VALUE;
				boolean wet = loaded && (!l.getFluidState(q.set(cx, floor, cz)).isEmpty() || !l.getFluidState(q.set(cx, floor + 1, cz)).isEmpty());
				if (!loaded || wet || Math.abs(floor - street) > SiegeSpotCheck.LEVEL_SLACK) {
					v = SiegeSpotCheck.verdict(loaded, floor, street, new int[0], new boolean[0], true, wet);
				} else {
					for (int dz = -half, k = 0; dz <= half; dz++) {
						for (int dx = -half; dx <= half; dx++, k++) {
							int t = topBlock(l, column, cx + dx, cz + dz);
							tops[k] = t;
							boolean s = t != Integer.MIN_VALUE;
							for (int y = t - 1; s && y >= t - SiegeSpotCheck.SOLID_BELOW; y--) {
								BlockState b = l.getBlockState(q.set(cx + dx, y, cz + dz));
								if (b.isAir() || !b.getFluidState().isEmpty()) s = false;
							}
							solid[k] = s;
						}
					}
					// every column must be loaded before the box is read: Level.getBlockState on an unloaded chunk loads it on the server thread
					boolean clear = true;
					for (int t : tops) if (t == Integer.MIN_VALUE) { clear = false; break; }
					for (int dz = -half; dz <= half && clear; dz++) {
						for (int dx = -half; dx <= half && clear; dx++) {
							for (int y = floor + 1; y <= floor + height && clear; y++) {
								BlockState b = l.getBlockState(q.set(cx + dx, y, cz + dz));
								boolean wreck = b.getBlock() instanceof CampaignVehicleBlock && b.getValue(CampaignVehicleBlock.WRECK);
								if (!b.isAir() && !b.canBeReplaced() && !wreck || !b.getFluidState().isEmpty()) clear = false;
							}
						}
					}
					v = SiegeSpotCheck.verdict(true, floor, street, tops, solid, clear, false);
				}
				count[v]++;
				if (v != SiegeSpotCheck.OK) continue;
				RadarAddonMod.LOGGER.info("[Siege] S5 T-72 {} hull at {},{} ground y {} in town {} sector {} (street {}, {} m from {}, {} cells checked): {}", u.contact,
						cx, cz, floor, town.zone, sector, street, Math.round(Math.hypot(ox, oz)), o == 0 && own >= 0 ? "its sector's seed" : "where it stood",
						o * n + i + 1, SiegeSpotCheck.WHY[v]);
				return new Vec3(cx + 0.5, floor, cz + 0.5);
			}
		}
		StringBuilder sb = new StringBuilder();
		for (int k = 1; k < count.length; k++) if (count[k] > 0) sb.append(sb.length() == 0 ? "" : ", ").append(SiegeSpotCheck.WHY[k]).append(' ').append(count[k]);
		rt.why = "守城坦克：城内 48 m 内没有能放车体的开阔街面（" + sb + "），等待重试";
		RadarAddonMod.LOGGER.info("[Siege] S5 T-72 {}: no open street cell in town {} within {} m of its sector {} seed / its spot {},{} ({}) - waits", u.contact,
				town.zone, Math.round(SIEGE_SPOT_RINGS * SIEGE_SPOT_STEP), own, Math.round(u.pos.x), Math.round(u.pos.z), sb);
		return null;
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
				RadarAddonMod.LOGGER.warn("[GV-5] T-72 {}: hull {} {} after the reload; back to virtual", u.contact, u.shipId, ship == null ? "missing" : "in another dimension");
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
		createTac(l, u, rt, u.shipId, tel, GroundTankSpawner.blueprint(l, BLUEPRINT));
		RadarAddonMod.LOGGER.info("[GV-5] T-72 {} re-attached to ship {} (turret {})", u.contact, u.shipId, tel == null ? "not found" : tel.toShortString());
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
		GroundGunEntry gun = tel == null ? GroundGunRegistry.get(sid) : GroundGunRegistry.attach(l, sid, tel, bp);
		int id = rt.pilotId >= 0 ? rt.pilotId : allocPilot();
		if (id < 0) {
			rt.why = "导航槽已满";
			return;
		}
		rt.pilotId = id;
		GroundNavPilot pilot = new GroundNavPilot(id, GroundModel.T72, map, reservations);
		rt.tac = new GroundTacUnit(sid, id, pilot, tacRules, gun, navBudget);
		rt.tac.home(u.home.x, u.home.z);
		rt.tac.zone = CampaignSiegeTanks.siege(u) ? CampaignSiegeTanks.roadZone(u) : CampaignRuntime.zoneOf(CampaignSavedData.get(l), u.node);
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

	private static boolean tickPlatoon(ServerLevel l, CampaignSavedData d, CampaignGroundPlatoon p) {
		int ready = 0;
		for (CampaignGroundTank rt : p.members) if (rt.tac != null) ready++;
		if (ready == 0) return false;
		long gameTime = l.getGameTime();
		formation(p);
		p.nObs = GroundTacSense.gather(l, p.homeX, p.homeZ, RULES.senseReach, p.obs);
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
				RadarAddonMod.LOGGER.info("[GV-5] T-72 {} lost a track: fights where it stands", u.contact);
			} else if (!broken && HOLD_TASK.equals(u.task) && rt.tac.crew.repairedAt >= 0 && gameTime - rt.tac.crew.repairedAt < 400) {
				// GV-11: the crew fixed the track (GroundTacCrew.repaired) and the rows drive again: back in the fight. Only on the crew's
				// repair — after a reload TrackRowWatch is empty until the rows step, so a saved hold must not lift by itself.
				u.task = "PATROL";
				d.setDirty();
				RadarAddonMod.LOGGER.info("[GV-11] T-72 {} track repaired by the crew: mobile again", u.contact);
			}
			rt.immobile = broken || HOLD_TASK.equals(u.task);
			rt.tac.immobile = rt.immobile;
			rt.tac.rank = rank;
			rt.tac.march(rank == 0 ? p.goalX : Double.NaN, rank == 0 ? p.goalZ : Double.NaN);
			int nc = contacts(rt);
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
		return true;
	}

	@Nullable
	private static GroundRoadGraph roads(CampaignGroundPlatoon p) {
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
		if (sid != 0) {
			Object ship = VsPhysics.shipById(l, sid);
			Vec3 at = ship == null ? null : VsPhysics.worldPos(ship);
			if (at != null && Double.isFinite(at.lengthSqr())) u.pos = at;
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
			if (ship != null && !VsPhysics.knownElsewhere(l, ship)) deleteHull(l, sid, tel);
		}
		if (rt.build != null) {
			abandon(rt, u);
		}
	}

	/** The hull vanished under a real unit (deleted by an admin, other dimension): the unit goes virtual, nothing is deleted. */
	private static void lost(ServerLevel l, CampaignSavedData d, CampaignUnit u, CampaignGroundTank rt, String why) {
		RadarAddonMod.LOGGER.warn("[GV-5] T-72 {} lost ship {} ({}); back to virtual", u.contact, rt.shipId, why);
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
		rt.shipId = 0;
		rt.box = null;
	}

	/** Turret contraption back to blocks, then the hull goes (campaign hull teardown guard: no "removed without kill"). */
	private static void deleteHull(ServerLevel l, long sid, long tel) {
		Object ship = VsPhysics.shipById(l, sid);
		if (ship == null) return;
		ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, l);
		if (tel != 0 && yard != null && ExistingBlockEntities.get(yard, BlockPos.of(tel)) instanceof com.verr1.taov.mixinduck.ICannonAccess t && t.taov$isAssembled()) {
			try {
				t.taov$disassemble();
			} catch (RuntimeException e) {
				RadarAddonMod.LOGGER.warn("[GV-5] turret of ship {} did not disassemble: {}", sid, e.toString());
			}
		}
		CampaignBodies.TEARDOWN.add(sid);
		try {
			VS2ShipOps.deleteShipById(l, sid);
		} finally {
			CampaignBodies.TEARDOWN.remove(sid);
		}
	}

	/** Runtime gone with the unit (dead / retired / removed). */
	private static void drop(ServerLevel l, CampaignSavedData d, @Nullable CampaignUnit u, CampaignGroundTank rt, boolean keepHull) {
		if (rt.build != null) abandon(rt, u);
		release(l, rt);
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
	 * CampaignBases.destroy for a T-72 (kill, or its node going down): the hull goes (if CampaignCombat did not already delete it) and the
	 * old burning {@code campaign_t72} wreck is laid where it stood (unprotected, salvage as before, cleared by the replacement's build).
	 */
	static void died(ServerLevel l, CampaignSavedData d, CampaignUnit u) {
		if (u.kind != CampaignKind.T72) return;
		boolean laid = WRECK_LAID.equals(u.diagnostic);
		CampaignGroundTank rt = TANKS.remove(u.id);
		double heading = rt != null && rt.tac != null ? rt.tac.picture.heading : 0.0;
		long sid = u.shipId != 0 ? u.shipId : rt == null ? 0L : rt.shipId;
		if (sid != 0) {
			Object ship = VsPhysics.shipById(l, sid);
			Vec3 at = ship == null ? null : VsPhysics.worldPos(ship);
			if (at != null && Double.isFinite(at.lengthSqr())) u.pos = at;
			if (ship != null && !VsPhysics.knownElsewhere(l, ship)) deleteHull(l, sid, u.gvTel);
			u.shipId = 0;
			d.shipsChanged();
		}
		if (rt != null) drop(l, d, u, rt, false);
		boolean lay = GroundCampLedger.layWreck(laid, rt != null, sid, owns(d, u), pendingMigration(d, u));
		u.gvTel = 0;
		u.gvBuild = 0;
		if (!lay) return;
		u.diagnostic = WRECK_LAID;   // once: CampaignBases.tick calls destroy for a dead unit every second until it is pruned
		d.setDirty();
		BlockPos col = BlockPos.containing(u.pos);
		if (!CampaignChunks.loaded(l, col)) return;
		int top = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col.getX(), col.getZ());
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

	/** ground_ai 0 with node tanks still run as ground AI (keepSiege: the towns' defenders are not counted). */
	private static boolean nodeTanksRunning(CampaignSavedData d, boolean keepSiege) {
		for (CampaignGroundTank rt : TANKS.values()) if (!keepSiege || !CampaignSiegeTanks.siege(d.units.get(rt.unit))) return true;
		return false;
	}

	/**
	 * ground_ai 0: every real tank goes virtual at home; CampaignBases lays the static blocks again when a player comes near.
	 * keepSiege (PL-016 S5): the towns' defenders stay as they are.
	 */
	private static void revertAll(ServerLevel l, CampaignSavedData d, boolean keepSiege) {
		for (CampaignGroundTank rt : new ArrayList<>(TANKS.values())) {
			CampaignUnit u = d.units.get(rt.unit);
			if (keepSiege && CampaignSiegeTanks.siege(u)) continue;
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
		RadarAddonMod.LOGGER.info("[GV-5] ground_ai off: campaign T-72s back to static blocks{}", keepSiege ? " (town defenders stay)" : "");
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
			deleteHull(l, u.shipId, u.gvTel);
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
			deleteHull(l, u.shipId, u.gvTel);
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
		return u != null && u.kind == CampaignKind.T72 && u.live() ? u : null;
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
		return String.format(Locale.ROOT, "T-72 #%d 排 %d/%d 位 %d %s%s %.3f ms/拍（最差 %.2f）%s", rt.contact, rt.platoon / 16, rt.platoon % 16, rt.rank,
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
		if (!enabled(d)) return pauseStatus(d).isEmpty() ? "ground_ai=0（静态 T-72）" : pauseStatus(d);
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
