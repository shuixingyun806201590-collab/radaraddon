package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.valkyrienskies.mod.common.world.RaycastUtilsKt;

/**
 * LIMB-12 (user 11-19: a hull with only tentacles goes where the helmet's / the wheel's crosshair is, its arms gripping
 * the ground, walls, ceilings in turn; spare arms take other orders): one hull's crawl (server). Made by a MOVE order;
 * each server tick (LimbStationEvents) it reads the hull's pose and its tentacles, runs the plan (LimbCrawlPlan, pure)
 * and hands each arm its part: reach for a hold (LimbTentacle#crawlReach), grip it and pull the base toward the target
 * pose (LimbTentacle#crawlGrip - the physics: LimbTentacleAnchor GRIP), or let go. A tentacle taken for an order is the
 * plan's BUSY until its order is done. Not saved: a restarted server finds the arms standing by and the hull down.
 * Top-level class.
 */
public final class LimbCrawl {
	/** The hulls crawling now, by ship id (cleared when the server stops: LimbStationEvents). */
	static final Map<Long, LimbCrawl> BY_SHIP = new ConcurrentHashMap<>();

	private final ServerLevel level;
	private final long shipId;
	/** The arms' bases (shipyard), in the plan's order. */
	private final BlockPos[] bases;
	private final LimbCrawlPlan plan;

	private LimbCrawl(ServerLevel level, long shipId, BlockPos[] bases, LimbCrawlPlan plan) {
		this.level = level;
		this.shipId = shipId;
		this.bases = bases;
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
		for (int i = 0; i < ts.size(); i++) {
			LimbBaseBlockEntity b = ts.get(i);
			bases[i] = b.getBlockPos().immutable();
			Vec3 rel = Vec3.atCenterOf(bases[i]).subtract(comShip);
			LimbTentacle t = b.tentacleControl();
			net.minecraft.core.Direction f = b.facing();   // the way the tentacle leaves its base (hull frame: the shipyard's)
			arms[i] = new LimbCrawlArm(new double[] {rel.x, rel.y, rel.z}, new double[] {f.getStepX(), f.getStepY(), f.getStepZ()},
					t == null || !Double.isFinite(t.reach()) ? 8.0 : t.reach());
		}
		double[] half = hullHalf(ship, comShip, bases);
		return new LimbCrawl(level, id, bases, new LimbCrawlPlan(arms, new double[] {com.x, com.y, com.z}, level(rot), half[0], half[1]));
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
		LimbTentacle[] ts = new LimbTentacle[bases.length];
		for (int i = 0; i < bases.length; i++) {
			LimbTentacle t = level.isLoaded(bases[i]) && level.getBlockEntity(bases[i]) instanceof LimbBaseBlockEntity b && b.tentacle()
					? b.tentacleControl() : null;
			if (t == null) {
				return false;   // an arm gone (broken, taken apart): the crawl ends (a new MOVE makes it again)
			}
			ts[i] = t;
			// an order took it (or gave it back)
			boolean ordered = t.task() != LimbTentacle.TASK_NONE && t.task() != LimbTentacle.TASK_GRIP;
			if (ordered && arms[i].state != LimbCrawlPlan.BUSY) {
				plan.busy(i, true, c);
			} else if (!ordered && arms[i].state == LimbCrawlPlan.BUSY && t.task() == LimbTentacle.TASK_NONE) {
				plan.busy(i, false, c);
			}
		}
		long skip = shipId;
		LimbTentacle[] tsF = ts;
		plan.tick(c, rot, new LimbCrawlProbe() {
			@Override
			public double[] cast(double[] from, double[] dir, double max) {
				return LimbCrawl.this.cast(skip, from, dir, max);
			}

			@Override
			public boolean reachable(int arm, double[] hold, double[] normal) {
				// LIMB-CRAWL-FIX: the arm's own IK with its block avoidance, to the grip point just off the face
				return !(level.getBlockEntity(bases[arm]) instanceof LimbBaseBlockEntity b) || tsF[arm].canReach(level, b,
						new Vec3(hold[0] + normal[0] * LimbTentacle.GRIP_OFF, hold[1] + normal[1] * LimbTentacle.GRIP_OFF, hold[2] + normal[2] * LimbTentacle.GRIP_OFF));
			}
		}, 0.05);
		int grips = plan.grips();
		for (int i = 0; i < bases.length; i++) {
			LimbCrawlArm a = arms[i];
			LimbTentacle t = ts[i];
			switch (a.state) {
				case LimbCrawlPlan.REACHING -> {
					t.crawlReach(new Vec3(a.hold[0], a.hold[1], a.hold[2]), new Vec3(a.normal[0], a.normal[1], a.normal[2]));
					if (t.crawlShut()) {
						plan.gripped(i);
					} else if (t.grip() != null) {
						plan.reachProgress(i, t.grip().distanceTo(new Vec3(a.hold[0], a.hold[1], a.hold[2])));   // LIMB-CRAWL-FIX: a reach that stopped coming nearer is given up
					}
				}
				case LimbCrawlPlan.GRIPPING -> {
					if (!t.crawlShut()) {
						plan.lost(i);   // its claw slipped off (or something else took it): it reaches anew next tick
						continue;
					}
					double[] b = plan.baseTarget(i);
					t.crawlGrip(new Vec3(a.hold[0], a.hold[1], a.hold[2]), new Vec3(a.normal[0], a.normal[1], a.normal[2]),
							new Vec3(b[0], b[1], b[2]), grips);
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
			if (level.isLoaded(p) && level.getBlockEntity(p) instanceof LimbBaseBlockEntity b && b.tentacleControl() != null) {
				b.tentacleControl().crawlLetGo();
			}
		}
	}

	/**
	 * The world's first solid face along a ray, past the hull's own ship (VS clipIncludeShips skips it): {x, y, z, nx, ny,
	 * nz, other} - other 1 when it is another ship's block (an obstacle, never a hold: it moves).
	 */
	@Nullable
	private double[] cast(long skip, double[] from, double[] dir, double max) {
		Vec3 a = new Vec3(from[0], from[1], from[2]), b = a.add(dir[0] * max, dir[1] * max, dir[2] * max);
		ClipContext ctx = new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null);
		BlockHitResult hit = RaycastUtilsKt.clipIncludeShips(level, ctx, true, skip);
		if (hit == null || hit.getType() == HitResult.Type.MISS) {
			return null;
		}
		Vec3 at = hit.getLocation();
		BlockPos bp = hit.getBlockPos();
		boolean other = VsPhysics.shipAt(level, bp) != null;
		net.minecraft.core.Direction f = hit.getDirection();
		Vec3 n = new Vec3(f.getStepX(), f.getStepY(), f.getStepZ());
		if (other) {
			Object o = VsPhysics.shipAt(level, bp);
			Vec3 nw = VsPhysics.directionToWorld(o, n, false);
			n = nw == null ? n : nw;
		}
		return new double[] {at.x, at.y, at.z, n.x, n.y, n.z, other ? 1 : 0};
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
