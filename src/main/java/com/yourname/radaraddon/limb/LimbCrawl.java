package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.ShipRayQuery;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * LIMB-12 (user 11-19: a hull with only tentacles goes where the helmet's / the wheel's crosshair is, its arms gripping
 * the ground, walls, ceilings in turn; spare arms take other orders): one hull's crawl (server). Made by a MOVE order;
 * each server tick (LimbStationEvents) it reads the hull's pose and its tentacles, runs the plan (LimbCrawlPlan, pure)
 * and hands each arm its part: reach for a hold (LimbTentacle#crawlReach), grip it and pull the base toward the target
 * pose (LimbTentacle#crawlGrip - the physics: LimbTentacleAnchor GRIP), or let go. A tentacle taken for an order is the
 * plan's BUSY until its order is done. Not saved: a restarted server finds the arms standing by and the hull down.
 * Top-level class.
 */
public final class LimbCrawl implements LimbCrawlProbe {
	/** The hulls crawling now, by ship id (cleared when the server stops: LimbStationEvents). */
	static final Map<Long, LimbCrawl> BY_SHIP = new ConcurrentHashMap<>();

	private final ServerLevel level;
	private final long shipId;
	/** The arms' bases (shipyard), in the plan's order. */
	private final BlockPos[] bases;
	private final LimbCrawlPlan plan;
	private final LimbTentacle[] controllers;
	private final float[] mountYaw;

	private LimbCrawl(ServerLevel level, long shipId, BlockPos[] bases, float[] mountYaw, LimbCrawlPlan plan) {
		this.level = level;
		this.shipId = shipId;
		this.bases = bases;
		this.controllers = new LimbTentacle[bases.length];
		this.mountYaw = mountYaw;
		this.plan = plan;
	}

	/** The crawl of the ship whose block is at {@code pos} (null: none). */
	@Nullable
	public static LimbCrawl of(ServerLevel level, BlockPos pos) {
		long id = VsPhysics.shipId(VsPhysics.shipAt(level, pos));
		return id == 0L ? null : BY_SHIP.get(id);
	}

	/**
	 * A MOVE order from {@code p}: the hull of tentacle base {@code any} goes to world point {@code to} (the crosshair's
	 * point, {@code n} its face's outward normal). A lang key why not (message.radaraddon.limb_crawl.*), or null: going.
	 */
	@Nullable
	public static String go(ServerLevel level, BlockPos any, Vec3 to, Vec3 n) {
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return "not_on_ship";
		Object ship = VsPhysics.shipAt(level, any);
		long id = VsPhysics.shipId(ship);
		if (ship == null || id == 0L) {
			return "not_on_ship";
		}
		if (!LimbWalk.legs(level, any).isEmpty()) {
			return "has_legs";   // legs walk from the seat (WASD); a hull with legs does not crawl
		}
		List<LimbBaseBlockEntity> ts = LimbTentacleOps.tentacles(level, any);
		if (ts.size() < LimbCrawlPlan.MIN_GRIPS) {
			return LimbCrawlPlan.FEW_ARMS;
		}
		LimbCrawl c = BY_SHIP.get(id);
		if (c == null || c.bases.length != ts.size()) {
			c = make(level, ship, id, ts);
			if (c == null) {
				return "not_on_ship";
			}
			BY_SHIP.put(id, c);
		}
		double[] goal = c.goalFor(ship, to, n);
		c.plan.go(goal);
		return null;
	}

	/** Stop: every arm lets go (RETRACT); the hull falls where nothing else holds it. */
	public static void stop(ServerLevel level, BlockPos any) {
		long id = VsPhysics.shipId(VsPhysics.shipAt(level, any));
		LimbCrawl c = id == 0L ? null : BY_SHIP.remove(id);
		if (c != null) {
			c.releaseAll();
		}
	}

	@Nullable
	static void hold(long id) {
		LimbCrawl c = BY_SHIP.get(id);
		if (c!=null) c.plan.go(null);
	}

	static boolean steer(ServerLevel sl, BlockPos at, Object ship, long id, Vec3 dir) {
		Vec3 local = VsPhysics.centerOfMassInShip(ship);
		Vec3 com = local == null ? null : VsPhysics.pointToWorld(ship,local,false);
		if (com == null || !Double.isFinite(dir.x+dir.z)) return false;
		Vec3 to = com.add(dir.scale(6));
		LimbCrawl active = BY_SHIP.get(id);
		if (active==null) {
			if (go(sl,at,to,new Vec3(0,1,0))!=null) return false;
			active=BY_SHIP.get(id);
		}
		double top = new LimbCoreGround(sl,com.y).top((int)Math.floor(to.x),(int)Math.floor(to.z));
		active.plan.go(Double.isFinite(top) ? new double[]{to.x,top+active.plan.halfH()+LimbCrawlPlan.HOVER,to.z} : null);
		return true;
	}

	private static LimbCrawl make(ServerLevel level, Object ship, long id, List<LimbBaseBlockEntity> ts) {
		Vec3 comShip = VsPhysics.centerOfMassInShip(ship);
		if (comShip == null) {
			return null;
		}
		double[] rot = rotation(ship);
		Vec3 com = VsPhysics.pointToWorld(ship, comShip, false);
		if (com == null) {
			return null;
		}
		LimbCrawlArm[] arms = new LimbCrawlArm[ts.size()];
		BlockPos[] bases = new BlockPos[ts.size()];
		float[] angles = new float[ts.size()];
		for (int i = 0; i < ts.size(); i++) {
			LimbBaseBlockEntity b = ts.get(i);
			bases[i] = b.getBlockPos().immutable();
			Vec3 rel = Vec3.atCenterOf(bases[i]).subtract(comShip);
			LimbTentacle t = b.tentacleControl();
			angles[i] = b.mountYawDeg();
			Vec3 f = b.mountedFacing();
			arms[i] = new LimbCrawlArm(new double[] {rel.x, rel.y, rel.z}, new double[] {f.x, f.y, f.z},
					t == null || !Double.isFinite(t.reach()) ? 8.0 : t.reach());
		}
		double[] half = hullHalf(ship, comShip, bases);
		return new LimbCrawl(level, id, bases, angles, new LimbCrawlPlan(arms, new double[] {com.x, com.y, com.z}, level(rot), half[0], half[1]));
	}

	/**
	 * The hull's half height and half width (blocks): the ship's blocks' box around the centre of mass. The tentacles'
	 * segments are part entities, not blocks, once assembled: only the bases count, and they sit on the hull.
	 */
	private static double[] hullHalf(Object ship, Vec3 comShip, BlockPos[] bases) {
		net.minecraft.world.phys.AABB box = VsPhysics.localBounds(ship);
		if (box == null) {
			return new double[] {1.5, 1.5};
		}
		double h = Math.max(box.maxY - comShip.y, comShip.y - box.minY);
		double w = Math.max(Math.max(box.maxX - comShip.x, comShip.x - box.minX), Math.max(box.maxZ - comShip.z, comShip.z - box.minZ));
		return new double[] {Math.max(0.5, Math.min(h, 6.0)), Math.max(0.5, Math.min(w, 6.0))};
	}

	/** Where the hull's centre goes for a crosshair point on a face with outward normal {@code n}: off it by the hull's size. */
	private double[] goalFor(Object ship, Vec3 to, Vec3 n) {
		double off = Math.abs(n.y) > 0.5 ? plan.halfH() + LimbCrawlPlan.HOVER : plan.halfW() + 1.0;
		Vec3 g = to.add(n.scale(off));
		return new double[] {g.x, g.y, g.z};
	}

	/** Every server tick (LimbStationEvents): each crawl's plan, and its arms told. */
	static void tickAll(MinecraftServer server) {
		for (LimbCrawl c : List.copyOf(BY_SHIP.values())) {
			if (!c.tick()) {
				BY_SHIP.remove(c.shipId, c);
				c.releaseAll();
			}
		}
	}

	/** One tick; false: the hull is gone (or its arms changed): the crawl ends. */
	private boolean tick() {
		Object ship = VsPhysics.shipById(level, shipId);
		Vec3 comShip = ship == null ? null : VsPhysics.centerOfMassInShip(ship);
		Vec3 com = comShip == null ? null : VsPhysics.pointToWorld(ship, comShip, false);
		if (com == null) {
			return false;
		}
		double[] c = {com.x, com.y, com.z}, rot = rotation(ship);
		LimbCrawlArm[] arms = plan.arms();
		LimbTentacle[] ts = controllers;
		for (int i = 0; i < bases.length; i++) {
			if (!(ExistingBlockEntities.get(level, bases[i]) instanceof LimbBaseBlockEntity b) || !b.tentacle()) return false;
			LimbTentacle t = b.tentacleControl();
			if (t == null) {
				return false;   // an arm gone (broken, taken apart): the crawl ends (a new MOVE makes it again)
			}
			ts[i] = t;
			if (mountYaw[i] != b.mountYawDeg()) {
				mountYaw[i] = b.mountYawDeg();
				Vec3 f = b.mountedFacing();
				plan.remount(i, f.x, f.y, f.z);
			}
			Vec3 tip = t.grip();
			if (tip != null) arms[i].measure(tip.x, tip.y, tip.z);
			else arms[i].measure(Double.NaN, 0, 0);
			// an order took it (or gave it back)
			boolean ordered = t.task() != LimbTentacle.TASK_NONE && t.task() != LimbTentacle.TASK_GRIP;
			if (ordered && arms[i].state != LimbCrawlPlan.BUSY) {
				plan.busy(i, true, c);
			} else if (!ordered && arms[i].state == LimbCrawlPlan.BUSY && t.task() == LimbTentacle.TASK_NONE) {
				plan.busy(i, false, c);
			} else if (arms[i].state == LimbCrawlPlan.GRIPPING && !t.crawlShut()) {
				plan.lost(i);
			}
		}
		try (ShipRayQuery ignored = ShipRayQuery.open()) {
			plan.tick(c, rot, this, 0.05);
		}
		// Confirm all contacts before calculating shares. No pull while a claw is in flight or still closing.
		for (int i = 0; i < bases.length; i++) {
			LimbCrawlArm a = arms[i];
			if (a.state != LimbCrawlPlan.REACHING) continue;
			LimbTentacle t = ts[i];
			t.crawlReach(vec(a.hold), vec(a.normal));
			if (a.extending()) t.crawlArc(vec(a.swingPoint(LimbTentacle.GRIP_OFF)), a.ticks >= LimbCrawlArm.RELEASE);
			else if (t.crawlShut()) plan.gripped(i);
		}
		int grips = plan.grips();
		for (int i = 0; i < bases.length; i++) {
			LimbCrawlArm a = arms[i];
			LimbTentacle t = ts[i];
			switch (a.state) {
				case LimbCrawlPlan.GRIPPING -> {
					t.crawlGrip(vec(a.hold), vec(a.normal), vec(plan.pullTarget(i, c, rot)), grips);
				}
				case LimbCrawlPlan.FREE, LimbCrawlPlan.SPARE -> t.crawlLetGo();
				default -> {
				}
			}
		}
		return true;
	}

	private void releaseAll() {
		for (BlockPos p : bases) {
			if (ExistingBlockEntities.get(level, p) instanceof LimbBaseBlockEntity b && b.tentacleControl() != null) {
				b.tentacleControl().crawlLetGo();
			}
		}
	}

	private static Vec3 vec(double[] p) {
		return new Vec3(p[0], p[1], p[2]);
	}

	/** Loaded collision shapes only. Another ship obstructs the ray but never becomes a stationary anchor. */
	@Override
	@Nullable
	public double[] cast(double[] from, double[] dir, double max) {
		Vec3 a = vec(from), b = a.add(dir[0] * max, dir[1] * max, dir[2] * max);
		BlockHitResult hit = WorldShipRayClip.clipWorldBlock(level, a, b);
		var shipHit = WorldShipRayClip.clipShips(level, a, hit == null ? b : hit.getLocation(), shipId);
		if (shipHit != null) {
			Vec3 p = shipHit.location();
			return new double[] {p.x, p.y, p.z, 0, 0, 0, 1};
		}
		if (hit == null) return null;
		Vec3 at = hit.getLocation();
		net.minecraft.core.Direction f = hit.getDirection();
		return new double[] {at.x, at.y, at.z, f.getStepX(), f.getStepY(), f.getStepZ(), hit.isInside() ? 1 : 0};
	}

	/** The ship's turn (row-major, world <- ship). */
	private static double[] rotation(Object ship) {
		org.joml.Quaterniond q = VsPhysics.rotation(ship);
		org.joml.Matrix3d m = new org.joml.Matrix3d().set(q);
		return new double[] {m.m00, m.m10, m.m20, m.m01, m.m11, m.m21, m.m02, m.m12, m.m22};
	}

	/** The turn kept level: its heading only (the hull is held upright while it crawls). */
	private static double[] level(double[] r) {
		double fx = r[0], fz = r[6];   // where the hull's x axis points, level
		double l = Math.sqrt(fx * fx + fz * fz);
		if (l < 1.0e-6) {
			return new double[] {1, 0, 0, 0, 1, 0, 0, 0, 1};
		}
		fx /= l;
		fz /= l;
		return new double[] {fx, 0, -fz, 0, 1, 0, fz, 0, fx};
	}

	/** LIMB-13 (the station's view): the plan's arm for the tentacle at {@code base} (shipyard), null: not one of this crawl's. */
	@Nullable
	public LimbCrawlArm armAt(BlockPos base) {
		for (int i = 0; i < bases.length; i++) {
			if (bases[i].equals(base)) {
				return plan.arms()[i];
			}
		}
		return null;
	}

	/** LIMB-13: the goal (world; null: none) and how far the centre {@code com} is inside the holds (LimbCrawlPlan#supportMargin). */
	@Nullable
	public double[] goal() {
		return plan.goal();
	}

	public double supportMargin(Vec3 com) {
		return plan.supportMargin(new double[] {com.x, com.y, com.z});
	}

	/** For traces (the real-client scene L): the plan's arms. */
	public String describe() {
		return plan.describe();
	}

	/** For the HUD: arms gripping now. */
	public int grips() {
		return plan.grips();
	}

	/** For the HUD: metres from the target to the goal (NaN: none; under ARRIVE: there). */
	public double left() {
		return plan.arrived() ? 0.0 : plan.left();
	}

	/** For the HUD: why the hull does not move (LimbCrawlPlan OK / FEW_ARMS / BLOCKED / NO_HOLDS). */
	public String why() {
		return plan.why();
	}

	/**
	 * Whether the tentacle at {@code base} may leave its crawl for an order (LimbTentacleOps#nearestFree): not crawling, or
	 * the hull stays held without it (LimbCrawlPlan#mayBorrow).
	 */
	static boolean mayBorrow(ServerLevel level, BlockPos base) {
		LimbCrawl c = of(level, base);
		if (c == null) {
			return true;
		}
		for (int i = 0; i < c.bases.length; i++) {
			if (c.bases[i].equals(base)) {
				Object ship = VsPhysics.shipById(level, c.shipId);
				Vec3 comShip = ship == null ? null : VsPhysics.centerOfMassInShip(ship);
				Vec3 com = comShip == null ? null : VsPhysics.pointToWorld(ship, comShip, false);
				return com != null && c.plan.mayBorrow(i, new double[] {com.x, com.y, com.z});
			}
		}
		return true;
	}

	static void clear() {
		BY_SHIP.clear();
	}

	static List<LimbCrawl> all() {
		return new ArrayList<>(BY_SHIP.values());
	}
}
