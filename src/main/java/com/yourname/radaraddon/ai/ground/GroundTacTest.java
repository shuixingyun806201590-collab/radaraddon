package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.gun.GroundGunEntry;
import com.yourname.radaraddon.ai.ground.gun.GroundGunRegistry;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.ai.ground.nav.GroundContact;
import com.yourname.radaraddon.ai.ground.nav.GroundNavBudget;
import com.yourname.radaraddon.ai.ground.nav.GroundNavMap;
import com.yourname.radaraddon.ai.ground.nav.GroundNavPilot;
import com.yourname.radaraddon.ai.ground.nav.GroundNavRules;
import com.yourname.radaraddon.ai.ground.nav.GroundReservations;
import com.yourname.radaraddon.ai.ground.tac.GroundObs;
import com.yourname.radaraddon.ai.ground.tac.GroundSightBudget;
import com.yourname.radaraddon.ai.ground.tac.GroundTacRules;
import com.yourname.radaraddon.ai.ground.tac.GroundTrack;
import com.yourname.radaraddon.vehicle.wheel.TrackRowWatch;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * GV-11 测试坦克（{@code /radar_gv3 spawn tac|red|blue}）：不开战役也能在身边测完整的地面 AI。用 GV-3 同一条造车流程（{@link GroundTankSpawner}，
 * TAOV 池船体 + 结构炮塔 + 质量重设）造 T-72，造好且火控登记（{@link GroundGunRegistry}）后挂一个 {@link GroundTacUnit}：GV-2 寻路、GV-3 火控、
 * GV-4 战术、GV-11 乘员（打烟 / 抢修 / 脱离接触 / 危险区）。
 * <ul>
 * <li>目标：出生点 {@link #REACH} 内的玩家与玩家载具（{@link GroundTacSense#gather}，同战役豁免：旁观、创造模式不打）；队伍 1 / 2 的测试坦克
 * 还把对方队伍的坦克当车辆目标（看它们互打、打烟、修履带）。</li>
 * <li>没目标时绕出生点巡逻（GV-4 PATROL）。断履带 = TR-4 {@link TrackRowWatch} 有排不驱动；乘员修好、排恢复驱动后自动解除。</li>
 * <li>自己一套导航图 / 预约 / 预算（1 ms），与战役、{@code goto} 分开；同时最多 {@link #MAX} 辆。</li>
 * </ul>
 * 服务端主线程，END 阶段；停服清空。顶层类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GroundTacTest {
	public static final int MAX = 8;
	static final double REACH = 700.0;
	static final long NANOS_PER_TICK = 1_000_000L;
	/** A build whose gun never registers / a hull gone this long is dropped. */
	static final int GIVE_UP_TICKS = 200, MISSING_TICKS = 60;
	/** GV-16: a routed hull that stays within this radius (m) for {@link #QUIET_TICKS} is logged with its driver's state. */
	static final double STILL_RADIUS = 2.0;
	/** GV-16: a routed hull making under this fraction of the driver's asked speed (when it asks at least SLOW_ASK_MIN m/s) is logged. */
	static final double SLOW_FRACTION = 0.35, SLOW_ASK_MIN = 1.5;
	/** A target held this long without a shot is logged once per period with the gun's block reason. */
	static final int QUIET_TICKS = 300;

	private static final List<GroundTacTestTank> TANKS = new ArrayList<>();
	private static ServerLevel world;
	private static GroundNavMap map;
	private static GroundNavRules navRules;
	private static GroundReservations reservations;
	private static GroundNavBudget navBudget;
	private static GroundSightBudget sightBudget;
	private static GroundTacSight sight;
	private static GroundTacRules rules, ifvRules, ifvWheeledRules;
	private static final GroundObs[] OBS = new GroundObs[32];
	private static final GroundContact[] CONTACTS = new GroundContact[MAX];
	private static final GroundTacUnit[] TEAM = new GroundTacUnit[MAX];

	static {
		for (int i = 0; i < OBS.length; i++) OBS[i] = new GroundObs();
		for (int i = 0; i < CONTACTS.length; i++) CONTACTS[i] = new GroundContact();
	}

	private GroundTacTest() {
	}

	/** Requests a T-72 at {@code ground} (heading deg) with the full AI; null = started, else why not. */
	public static String spawn(ServerLevel level, Vec3 ground, double headingDeg, int team) {
		return spawn(level, ground, headingDeg, team, false);
	}

	/** GV-15: {@code ifv} = the IFV (heavy RCWS: autocannon + anti-tank missiles) instead of the T-72. */
	public static String spawn(ServerLevel level, Vec3 ground, double headingDeg, int team, boolean ifv) {
		return spawn(level, ground, headingDeg, team, ifv, false);
	}

	/** GV-10: {@code wheeled} = the 6x6 wheeled IFV ({@code ifv_wheeled}, CT-1 medium tires), driven as a car (front steering, no pivot). */
	public static String spawn(ServerLevel level, Vec3 ground, double headingDeg, int team, boolean ifv, boolean wheeled) {
		if (!ensureWorld(level)) return "这个维度不能跑地面 AI";
		if (TANKS.size() >= MAX) return "测试坦克已满（" + MAX + "），先 /radar_gv3 tac clear";
		boolean w = ifv && wheeled;
		GroundTankBuild b = GroundTankSpawner.request(level, w ? "ifv_wheeled" : ifv ? "ifv" : "t72", ground, headingDeg);
		if (b == null) return "蓝图读不到或同时在造的太多";
		GroundTacTestTank t = new GroundTacTestTank();
		t.build = b;
		t.ifv = ifv;
		t.wheeled = w;
		t.team = team;
		t.homeX = ground.x;
		t.homeZ = ground.z;
		t.requestedAt = level.getGameTime();
		TANKS.add(t);
		return null;
	}

	/** True when a test tank's AI drives this ship (the campaign / goto leave it alone). */
	public static boolean owns(long shipId) {
		if (shipId == 0) return false;
		for (GroundTacTestTank t : TANKS) if (t.shipId == shipId && t.unit != null) return true;
		return false;
	}

	/** GV-12: the hull went back to TAOV's pool: drop its test tank (and any build waiting on that id). True when one was dropped. */
	public static boolean forget(long shipId) {
		boolean any = false;
		for (GroundTacTestTank t : TANKS) {
			if (t.shipId != shipId || t.unit == null || t.dead) continue;
			release(t);
			t.dead = true;   // removed at the start of the next tick (this may run inside TAOV's executor)
			any = true;
		}
		return any;
	}

	/** Lets every test tank go: AI off, hulls stay where they are. Returns how many. */
	public static int clear() {
		int n = TANKS.size();
		for (GroundTacTestTank t : TANKS) release(t);
		TANKS.clear();
		return n;
	}

	public static List<String> status() {
		List<String> out = new ArrayList<>();
		for (GroundTacTestTank t : TANKS) {
			String team = t.team == 1 ? "红" : t.team == 2 ? "蓝" : "打玩家";
			if (t.unit == null) out.add(String.format(Locale.ROOT, "[%s] %s", team, t.why));
			else out.add(String.format(Locale.ROOT, "[%s] (%.0f, %.0f, %.0f) %s", team, t.x, t.y, t.z, t.unit.status()));
		}
		if (out.isEmpty()) out.add("没有测试坦克（/radar_gv3 spawn tac | red | blue）");
		return out;
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END || TANKS.isEmpty() || world == null) return;
		ServerLevel l = world;
		long now = l.getGameTime();
		navBudget.beginTick();
		sightBudget.beginTick();
		for (Iterator<GroundTacTestTank> it = TANKS.iterator(); it.hasNext(); ) if (it.next().dead) it.remove();
		// builds → units
		for (Iterator<GroundTacTestTank> it = TANKS.iterator(); it.hasNext(); ) {
			GroundTacTestTank t = it.next();
			if (t.unit != null || t.dead) continue;
			if (!GroundTankSpawner.done(t.build)) {
				if (now - t.requestedAt > 1200) {
					t.why = "造车超时";
					it.remove();
				}
				continue;
			}
			if (!GroundTankSpawner.ok(t.build)) {
				RadarAddonMod.LOGGER.warn("[GV-11] test tank build failed: {}", GroundTankSpawner.result(t.build));
				it.remove();
				continue;
			}
			t.shipId = GroundTankSpawner.shipId(t.build);
			if (t.doneAt < 0) {
				t.doneAt = now;
				// GV-12: TAOV reuses pooled ship ids — a unit still hanging on this id belongs to a hull that is gone
				for (GroundTacTestTank o : TANKS) {
					if (o != t && o.shipId == t.shipId && o.doneAt >= 0) {
						release(o);
						o.dead = true;
					}
				}
				GroundCrewHits.forget(t.shipId);
			}
			GroundRcwsGun rcws = null;
			if (t.ifv) {
				// GV-15: the heavy RCWS the blueprint put at tel (or any on the hull), once its block entity is loaded in the shipyard
				BlockPos st = GroundTankSpawner.telYard(t.build);
				rcws = st == null ? null : new GroundRcwsGun(l, t.shipId, st);
				if (rcws == null || rcws.station() == null) {
					BlockPos found = GroundRcwsGun.find(l, t.shipId);
					rcws = found == null ? null : new GroundRcwsGun(l, t.shipId, found);
				}
				if (rcws == null || rcws.station() == null) {
					if (now - t.doneAt < GIVE_UP_TICKS) {
						t.why = "等武器站";
						continue;
					}
					RadarAddonMod.LOGGER.warn("[GV-15] test IFV ship {}: no heavy RCWS found on the hull", t.shipId);
					it.remove();
					continue;
				}
			}
			GroundGunEntry gun = t.ifv ? null : GroundGunRegistry.get(t.shipId);
			if (!t.ifv && gun == null && now - t.doneAt < GIVE_UP_TICKS) {
				t.why = "等火控登记";
				continue;   // the registry attaches finished builds in its own END handler
			}
			int slot = freeSlot();
			if (slot < 0) {
				t.why = "导航槽已满";
				continue;
			}
			t.slot = slot;
			// GV-10: the wheeled IFV drives as a car (front steering, no pivot) in the driver and in the local layer
			GroundModel model = t.wheeled ? GroundModel.IFV_W : GroundModel.T72;
			if (t.wheeled) GroundPilots.setModel(t.shipId, model);
			GroundNavPilot pilot = new GroundNavPilot(slot, model, map, reservations);
			pilot.team = t.team;   // GV-18: red / blue share the map; each pays only its own team's danger discs
			t.unit = t.ifv ? new GroundTacUnit(t.shipId, slot, pilot, t.wheeled ? ifvWheeledRules : ifvRules, rcws, navBudget)
					: new GroundTacUnit(t.shipId, slot, pilot, rules, gun, navBudget);
			if (!t.ifv) {
				long own = t.shipId;
				t.unit.tac.hullFireAllowed = other -> GroundIfvTargets.walkerSafeToEngage(l, own, other.id, other.binding);
			}
			t.unit.home(t.homeX, t.homeZ);
			t.why = "";
			RadarAddonMod.LOGGER.info("[GV-11] test {} ship {} (team {}) under full ground AI{}", t.wheeled ? "wheeled IFV" : t.ifv ? "IFV" : "tank", t.shipId, t.team,
					t.ifv ? " (heavy RCWS " + rcws.stationYard.toShortString() + ")" : gun == null ? " (no gun registered)" : "");
		}
		// units
		for (Iterator<GroundTacTestTank> it = TANKS.iterator(); it.hasNext(); ) {
			GroundTacTestTank t = it.next();
			if (t.unit == null || t.dead) continue;
			Object ship = VsPhysics.shipById(l, t.shipId);
			if (ship == null) {
				if (++t.missing > MISSING_TICKS) {
					RadarAddonMod.LOGGER.info("[GV-11] test tank ship {} gone", t.shipId);
					release(t);
					it.remove();
				}
				continue;
			}
			t.missing = 0;
			Vec3 at = VsPhysics.worldPos(ship);
			if (at != null) {
				t.x = at.x;
				t.y = at.y;
				t.z = at.z;
			}
			AABB box = VsPhysics.worldBounds(ship);
			t.unit.immobile = TrackRowWatch.disabled(t.shipId) > 0;
			int nObs = GroundTacSense.gather(l, t.homeX, t.homeZ, REACH, OBS);
			if (t.team != 0) nObs = enemies(l, t, nObs);
			if (!t.ifv) nObs = GroundIfvTargets.observeWalkers(l, t.shipId, t.homeX, t.homeZ, REACH, OBS, nObs);
			report(t, nObs, now);
			int nc = contacts(t);
			// only same-team tanks are mates (lane rule, flank); others are just traffic
			int nm = 0;
			for (GroundTacTestTank o : TANKS) if (o.unit != null && nm < TEAM.length && (o == t || o.team == t.team && t.team != 0)) TEAM[nm++] = o.unit;
			sight.own(t.shipId, box);
			try {
				t.unit.tick(l, now, CONTACTS, nc, navBudget, sightBudget, sight, OBS, nObs, null, null, 0, null, TEAM, nm);
			} finally {
				sight.own(0L, null);
			}
			// GV-12: what the tank decided, once per change (the in-game evidence for the bench's behaviour)
			com.yourname.radaraddon.ai.ground.tac.GroundMode mode = t.unit.tac.memory.mode;
			if (mode != t.lastMode) {
				t.lastMode = mode;
				RadarAddonMod.LOGGER.info("[GV-12] test tank ship {} ({}): {} — {} | {}", t.shipId, side(t), mode.label, t.unit.tac.order.why, t.unit.crew.status());
			}
			// GV-16: a nav failure once per new reason, with where (11-03: every town tank sat on "no path" and the log never said why)
			String ev = t.unit.pilot.lastEvent;
			if (ev != null && ev.startsWith("no path") && !ev.equals(t.lastNavFail)) {
				RadarAddonMod.LOGGER.info("[GV-16] test tank ship {} ({}): {} at ({}, {}, {}) going to ({}, {}) | {}", t.shipId, side(t), ev, Math.round(t.x), Math.round(t.y),
						Math.round(t.z), Math.round(t.unit.pilot.goalX), Math.round(t.unit.pilot.goalZ), t.unit.tac.order.why);
			}
			t.lastNavFail = ev != null && ev.startsWith("no path") ? ev : "";
			// GV-16: routed (following / seeking) but the hull stayed within STILL_RADIUS for QUIET_TICKS → one line with the driver's own state
			// (11-03: the wheeled IFV patrolled and took a goto for 3 min without moving, and the log said nothing about why)
			int nm2 = t.unit.pilot.mode;
			boolean routed = nm2 == com.yourname.radaraddon.ai.ground.nav.GroundNavPilot.FOLLOWING || nm2 == com.yourname.radaraddon.ai.ground.nav.GroundNavPilot.SEEKING;
			if (!routed || t.stillSince < 0 || Math.hypot(t.x - t.stillX, t.z - t.stillZ) > STILL_RADIUS) {
				t.stillSince = routed ? now : -1;
				t.stillX = t.x;
				t.stillZ = t.z;
			} else if (now - t.stillSince >= QUIET_TICKS) {
				GroundPilot gp = GroundPilots.pilot(t.shipId);
				RadarAddonMod.LOGGER.info("[GV-16] test tank ship {} ({}): routed {} s without moving {} m — {} | 导航 {} 去 ({}, {}) 事件 {} | 驾驶 {}",
						t.shipId, side(t), QUIET_TICKS / 20, Math.round(STILL_RADIUS), t.unit.tac.order.why, nm2, Math.round(t.unit.pilot.goalX),
						Math.round(t.unit.pilot.goalZ), t.unit.pilot.lastEvent, gp == null ? "没有驾驶员（核心没在跑？）" : (gp.model() == GroundModel.IFV_W ? "汽车模型 " : "履带模型 ") + gp.describe(now));
				t.stillSince = now;
			}
			// GV-16 (11-04 "IFV的行动超级迟缓 几乎在原地不动"): routed and moving, but at under SLOW_FRACTION of the speed the driver asks for,
			// over QUIET_TICKS → one line: asked vs made speed, VS mass, the driver's state (the "without moving" line only catches < 2 m)
			GroundPilot gps = GroundPilots.pilot(t.shipId);
			com.yourname.radaraddon.ai.ground.GroundDriveOutput out = gps == null ? null : gps.lastOutput();
			if (!routed || out == null || t.slowSince < 0) {
				t.slowSince = routed ? now : -1;
				t.slowX = t.x;
				t.slowZ = t.z;
				t.slowAsk = 0.0;
				t.slowTicks = 0;
			} else {
				t.slowAsk += out.car() ? Math.abs(out.left()) : 0.5 * (Math.abs(out.left()) + Math.abs(out.right()));
				t.slowTicks++;
				if (now - t.slowSince >= QUIET_TICKS) {
					double secs = (now - t.slowSince) / 20.0, ask = t.slowAsk / Math.max(1, t.slowTicks);
					double made = Math.hypot(t.x - t.slowX, t.z - t.slowZ) / secs;
					if (ask >= SLOW_ASK_MIN && made < SLOW_FRACTION * ask) {
						RadarAddonMod.LOGGER.info("[GV-16] test tank ship {} ({}): slow — asked {} m/s, made {} m/s over {} s, mass {} kg | {} | 驾驶 {}{}", t.shipId,
								side(t), String.format(Locale.ROOT, "%.1f", ask), String.format(Locale.ROOT, "%.1f", made), Math.round(secs),
								Math.round(com.yourname.radaraddon.ai.ground.body.GroundTaovTurret.inertiaMass(ship)), t.unit.tac.order.why,
								gps.model() == GroundModel.IFV_W ? "汽车模型 " : "履带模型 ", gps.describe(now));
					}
					t.slowSince = now;
					t.slowX = t.x;
					t.slowZ = t.z;
					t.slowAsk = 0.0;
					t.slowTicks = 0;
				}
			}
			// GV-12: a target held QUIET_TICKS without a shot → one line with the gun's block reason (in-game evidence for "never fires")
			com.yourname.radaraddon.ai.ground.tac.GroundMemory mem = t.unit.tac.memory;
			if (mem.targetId == 0 || mem.shots != t.lastShots) {
				t.lastShots = mem.shots;
				t.quietSince = -1;
			} else if (t.quietSince < 0) {
				t.quietSince = now;
				t.quietX = t.x;
				t.quietZ = t.z;
			} else if (now - t.quietSince >= QUIET_TICKS) {
				// GV-16: plus the planner's fire gate and how far the hull moved meanwhile (11-03 "卡在一个地方不动": 进射击位 6 m for 25 s)
				RadarAddonMod.LOGGER.info("[GV-12] test tank ship {} ({}): target {} held {} s without a shot — {} | 开火闸 {} | {} s 内移动 {} m，导航事件 {}",
						t.shipId, side(t), mem.targetId, QUIET_TICKS / 20, t.unit.status(), mem.fireGate.isEmpty() ? "开" : mem.fireGate, QUIET_TICKS / 20,
						Math.round(Math.hypot(t.x - t.quietX, t.z - t.quietZ)), t.unit.pilot.lastEvent);
				t.quietSince = now;
				t.quietX = t.x;
				t.quietZ = t.z;
			}
		}
		if (now % 200 == 0) map.expirePenalties(map.tick());   // penalty lifetimes run on the nav budget's tick, not game time
	}

	/** GV-14 test intel: each candidate is reported once (within {@link #REPORT_ERR} m), for one sense period, when it first shows up. */
	static final double REPORT_ERR = 15.0;

	private static void report(GroundTacTestTank t, int nObs, long now) {
		for (int i = 0; i < nObs; i++) {
			GroundObs o = OBS[i];
			Long at = t.reported.get(o.id);
			if (at == null) {
				at = now;
				t.reported.put(o.id, at);
			}
			if (now - at < 4) o.reportErr = REPORT_ERR;
		}
	}

	/** Tanks of the other team as vehicle targets (after the players already in {@code OBS}). */
	private static int enemies(ServerLevel l, GroundTacTestTank self, int n) {
		for (GroundTacTestTank o : TANKS) {
			if (n >= OBS.length) break;
			if (o.unit == null || o.team == 0 || o.team == self.team) continue;
			Object hull = VsPhysics.shipById(l, o.shipId);
			if (hull == null) continue;
			Vec3 c = VsPhysics.worldPos(hull);
			AABB wb = VsPhysics.worldBounds(hull);
			if (c == null || wb == null || Math.hypot(c.x - self.homeX, c.z - self.homeZ) > REACH) continue;
			Vec3 v = VsPhysics.pointVelocity(hull, c);
			double radius = 0.5 * Math.max(wb.getXsize(), wb.getZsize());
			OBS[n].set(o.shipId, GroundTrack.VEHICLE, c.x, c.y, c.z, v == null ? 0 : v.x, v == null ? 0 : v.y, v == null ? 0 : v.z,
					Math.max(1.0, Math.min(radius, 12.0)), wb.getYsize(), 0.0);
			OBS[n++].firedTick = GroundNoise.ship(o.shipId, l.getGameTime());   // GV-14: its gun is heard / its flash seen
		}
		return n;
	}

	private static int contacts(GroundTacTestTank self) {
		int n = 0;
		for (GroundTacTestTank o : TANKS) {
			if (o == self || o.unit == null || n >= CONTACTS.length) continue;
			if (Math.hypot(o.x - self.x, o.z - self.z) > 120.0) continue;
			GroundContact c = CONTACTS[n++];
			double h = o.unit.picture.heading, v = o.unit.picture.speed;
			c.id = o.slot;
			c.kind = GroundContact.FRIEND;
			c.priority = o.unit.pilot.priority;
			c.x = o.unit.picture.x;
			c.z = o.unit.picture.z;
			c.vx = Math.sin(h) * v;
			c.vz = Math.cos(h) * v;
			c.radius = navRules.halfDiag;
			c.heading = h;
			c.halfLength = navRules.halfLength;
			c.halfWidth = navRules.halfWidth;
		}
		return n;
	}

	private static String side(GroundTacTestTank t) {
		return t.team == 1 ? "red" : t.team == 2 ? "blue" : "vs players";
	}

	private static void release(GroundTacTestTank t) {
		if (t.slot >= 0 && reservations != null) reservations.release(t.slot);
		if (t.shipId != 0) GroundGunRegistry.external(t.shipId, false);
		t.unit = null;
	}

	private static int freeSlot() {
		for (int i = 0; i < MAX; i++) {
			boolean used = false;
			for (GroundTacTestTank t : TANKS) if (t.unit != null && t.slot == i) used = true;
			if (!used) return i;
		}
		return -1;
	}

	private static boolean ensureWorld(ServerLevel level) {
		if (world == level && map != null) return true;
		GroundTerrainLevel terrain = GroundTerrainLevel.of(level);
		GroundTacSight s = GroundTacSight.of(level);
		if (terrain == null || s == null) return false;
		for (GroundTacTestTank t : TANKS) release(t);
		TANKS.clear();
		world = level;
		sight = s;
		navRules = new GroundNavRules(GroundModel.T72);
		map = new GroundNavMap(terrain, navRules);
		reservations = new GroundReservations(MAX);
		navBudget = new GroundNavBudget();
		navBudget.nanosPerTick = NANOS_PER_TICK;
		sightBudget = new GroundSightBudget();
		rules = new GroundTacRules();
		ifvRules = GroundTacRules.ifv();
		ifvWheeledRules = GroundTacRules.ifvWheeled();
		return true;
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		TANKS.clear();
		world = null;
		map = null;
		navRules = null;
		reservations = null;
		navBudget = null;
		sightBudget = null;
		sight = null;
		rules = null;
		ifvRules = null;
		ifvWheeledRules = null;
	}
}
