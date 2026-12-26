package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.rig.CraneRigServo;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.LoadedBlocks;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * LIMB-3 test walker, server: the legs of a ship act together. From one limb base on a VS ship: every assembled leg
 * ({@link LimbBaseBlockEntity#leg}) whose base is on the same ship (its shipyard box, loaded chunks only), one
 * {@link LimbWalkPlan} for all of them, set on all of them in the same tick. Walking direction = the facing of the base
 * the command started from. A walk starts when the slowest leg could have stood up ({@link LimbGait#startDelay}).
 * Results are plain text for the operator's test command. Top-level class.
 */
public final class LimbWalk {
	/** Ships wider than this many chunks either way are not searched for legs. */
	static final int MAX_CHUNKS = 32;

	private LimbWalk() {}

	/** The legs on the ship of the base at {@code pos} (sorted by position); empty = not on a ship / no legs. */
	public static List<LimbBaseBlockEntity> legs(ServerLevel level, BlockPos pos) {
		return onShip(level, pos, true);
	}

	/**
	 * R3g-fix: the lost legs' stubs on the ship of the base at {@code pos} (LIMB-4 LimbDamage: unusable; sorted by position) -
	 * they lie down with the rest (LIMB-4 scene X: a stub held at its stand angle, the hip into the ground, came back so
	 * when repaired; standing up, that leg pried its corner up and the walker went over 56°).
	 */
	public static List<LimbBaseBlockEntity> stubs(ServerLevel level, BlockPos pos) {
		return onShip(level, pos, false);
	}

	/** The usable legs (or the stubs) on the ship of the base at {@code pos}, sorted by position. */
	private static List<LimbBaseBlockEntity> onShip(ServerLevel level, BlockPos pos, boolean usable) {
		List<LimbBaseBlockEntity> out = new ArrayList<>();
		Object ship = VsPhysics.shipAt(level, pos);
		AABB box = ship == null ? null : VsPhysics.localBounds(ship);
		if (box == null) {
			return out;
		}
		box = box.inflate(1.0);
		int x0 = (int) Math.floor(box.minX) >> 4, x1 = (int) Math.floor(box.maxX) >> 4;
		int z0 = (int) Math.floor(box.minZ) >> 4, z1 = (int) Math.floor(box.maxZ) >> 4;
		if (x1 - x0 >= MAX_CHUNKS || z1 - z0 >= MAX_CHUNKS) {
			return out;
		}
		long id = VsPhysics.shipId(ship);
		for (int cx = x0; cx <= x1; cx++) {
			for (int cz = z0; cz <= z1; cz++) {
				LevelChunk chunk = LoadedBlocks.chunk(level, cx, cz);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (be instanceof LimbBaseBlockEntity b && b.assembled() && b.leg() != null && b.legUsable() == usable && box.contains(b.getBlockPos().getCenter())
							&& VsPhysics.shipId(VsPhysics.shipAt(level, b.getBlockPos())) == id) {
						out.add(b);
					}
				}
			}
		}
		out.sort(Comparator.comparingLong(b -> b.getBlockPos().asLong()));
		return out;
	}

	/**
	 * Every leg stands up (or stays standing): the feet go on. R3c: in the frame of a walk toward where the base at
	 * {@code pos} faces (the body's nose for a pitch; LimbWalkPlan#framed) when the legs could walk that way, level.
	 */
	public static String stand(ServerLevel level, BlockPos pos) {
		List<LimbBaseBlockEntity> legs = legs(level, pos);
		if (legs.isEmpty()) {
			return none(level, pos);
		}
		for (LimbBaseBlockEntity b : legs) {
			if (b.jumping()) {
				return "[limb] jumping: wait for the landing";
			}
		}
		String wrong = wrongWay(legs);   // R3h
		if (wrong != null) {
			return wrong;
		}
		// R3g: legs that cannot hold the mass up (a quadruped down to three: it stood, tipped and rolled onto its back)
		double margin = standMargin(legs);
		if (!(margin >= LimbWalkPlan.TIP_MIN)) {
			return String.format(Locale.ROOT, "[limb] %d legs: the mass %s - standing it would tip over (repair a leg, or put legs around it)",
					legs.size(), massSays(margin));
		}
		LimbWalkPlan frame = beginStand(level, pos, legs);
		String tip = frame != null && frame.error == LimbWalkPlan.UNSTABLE && Double.isFinite(frame.support) && frame.support < LimbWalkPlan.STAND_MIN
				? String.format(Locale.ROOT, " - the mass is %.1f blocks %s the feet: it may tip", Math.abs(frame.support),
						frame.support < 0 ? "outside" : "inside the edge of") : "";
		return String.format(Locale.ROOT, "[limb] %d legs standing up (%.0f deg/s)%s", legs.size(), LimbGait.STAND_SPEED, tip);
	}

	/**
	 * Every leg of {@code legs} begins standing (the stand's plan, framed as a walk toward where the base at {@code pos}
	 * faces when they could walk; a pitch levelled); the ship wakes. Returns that walk's plan (null: no base at {@code pos}).
	 */
	private static LimbWalkPlan beginStand(ServerLevel level, BlockPos pos, List<LimbBaseBlockEntity> legs) {
		LimbWalkPlan plan = plan(legs, LimbGait.STAND, 0.0, 0);
		LimbWalkPlan frame = level.getBlockEntity(pos) instanceof LimbBaseBlockEntity from
				? plan(legs, LimbGait.TROT, LimbWalkPlan.SPEED_MIN, from.facing().get2DDataValue()) : null;
		long now = level.getGameTime();
		for (int i = 0; i < legs.size(); i++) {
			LimbGaitParams g = plan.params(i);
			g.cycleTicks = g.rampTicks = Double.POSITIVE_INFINITY;
			g.phase = 0.0;
			g.dir = 1;
			if (frame != null && frame.ok()) {
				LimbWalkPlan.framed(g, frame.params(i));
			}
			boolean pitched = Math.abs(legs.get(i).pitchAt(now)) > 1.0e-9;
			legs.get(i).beginGait(LimbGait.STAND, now, g);
			if (pitched) {
				legs.get(i).setPose(LimbPose.HOLD, 0.0, now);   // R3c: level again
			}
		}
		VsPhysics.wake(VsPhysics.shipAt(level, pos));
		return frame;
	}

	/** R3d: the gait a plan chose, for the chat (trot / crawl, how the legs take turns). */
	static String gaitName(LimbWalkPlan plan) {
		int n = plan.phase.length;
		if (plan.alternating) {
			return n == 4 ? "trot" : String.format(Locale.ROOT, "trot (%d + %d legs by turns)", plan.groupSize, n - plan.groupSize);
		}
		String crawl = plan.groupSize >= 2 ? "crawl (pairs across)" : "crawl (one leg at a time)";
		return plan.fellBack ? crawl + " - no two groups hold the body up in turn" : crawl;
	}

	/** Every leg walks {@code pattern} at {@code speed} m/s toward where the base at {@code pos} faces. */
	public static String walk(ServerLevel level, BlockPos pos, double speed, int pattern) {
		List<LimbBaseBlockEntity> legs = legs(level, pos);
		if (legs.isEmpty()) {
			return none(level, pos);
		}
		for (LimbBaseBlockEntity b : legs) {
			if (b.walking()) {
				return "[limb] already walking: /radar_limb stop first";
			}
			if (b.jumping()) {
				return "[limb] jumping: wait for the landing";
			}
		}
		String wrong = wrongWay(legs);   // R3h
		if (wrong != null) {
			return wrong;
		}
		if (!(level.getBlockEntity(pos) instanceof LimbBaseBlockEntity from)) {
			return none(level, pos);
		}
		int walkFacing = from.facing().get2DDataValue();
		LimbWalkPlan plan = plan(legs, pattern, speed, walkFacing);
		if (!plan.ok()) {
			return planError(plan, legs);
		}
		return begin(level, pos, legs, from, plan, pattern, Double.NaN);
	}

	/** Why the legs cannot walk {@code plan} (not ok), for the chat. */
	static String planError(LimbWalkPlan plan, List<LimbBaseBlockEntity> legs) {
		return switch (plan.error) {
			case LimbWalkPlan.SIDEWAYS -> "[limb] leg at " + legs.get(plan.errorLeg).getBlockPos().toShortString()
					+ " cannot follow the walking direction at its current mounting angle or reach";
			case LimbWalkPlan.MIDDLE_LEG -> "[limb] leg at " + legs.get(plan.errorLeg).getBlockPos().toShortString()
					+ " is on a centre line: walking needs legs clearly front / back and left / right";
			case LimbWalkPlan.CORNERS -> "[limb] walking needs a leg at each corner (front left, front right, back left, back right)";
			case LimbWalkPlan.FEW_LEGS -> "[limb] " + legs.size() + " legs: walking needs at least four (two or three: not yet)";
			case LimbWalkPlan.UNSTABLE -> Double.isFinite(plan.support) && plan.support < LimbWalkPlan.STAND_MIN
					? String.format(Locale.ROOT, "[limb] the body's mass is %.1f blocks %s its feet: put legs around it", Math.abs(plan.support),
							plan.support < 0 ? "outside" : "inside the edge of")
					: "[limb] no order of lifting the legs keeps the body over its feet: spread the legs around the body";
			default -> "[limb] no legs";
		};
	}

	/**
	 * Every leg begins {@code plan} ({@code pattern}) once the slowest could stand in its stand; R3f: a turn on the spot
	 * ({@code turn} deg/s; NaN: a walk) is asked from now.
	 */
	private static String begin(ServerLevel level, BlockPos pos, List<LimbBaseBlockEntity> legs, LimbBaseBlockEntity from, LimbWalkPlan plan,
			int pattern, double turn) {
		long now = level.getGameTime();
		int delay = 0;
		for (int i = 0; i < legs.size(); i++) {
			LimbBaseBlockEntity b = legs.get(i);
			CraneRigServo s = b.servo();
			LimbLeg leg = b.leg();
			if (s == null || leg == null) {
				return none(level, pos);
			}
			// where the legs stand before the start (R3: the walk's own stand - feet out, foot links upright)
			LimbGaitParams g = plan.params(i);
			g.pattern = LimbGait.STAND;
			double[] t = LimbGait.targets(g, 0, -1, leg, b.jointCount());
			// R3f: a turn on the spot from a settled stand does not wait for the body to stop bouncing (LimbGait#SETTLE_TICKS:
			// real client, 360 deg 16.1 s after the command at 24 deg/s, 15.0 of it turning)
			int settle = Double.isFinite(turn) && b.gait() == LimbGait.STAND && b.settled() ? LimbGait.SETTLE_TICKS : 0;
			delay = Math.max(delay, LimbGait.startDelay(s.values(), t, LimbGait.STAND_SPEED) - settle);
		}
		long start = now + delay;
		// R3c: a pitch held standing goes on walking, at most what a walk allows (LimbPose#pitchMax)
		double held = from.pitchAt(now), most = pitchMax(legs, plan, true);
		for (int i = 0; i < legs.size(); i++) {
			legs.get(i).beginGait(pattern, start, plan.params(i));
			if (Math.abs(held) > most) {
				legs.get(i).setPose(LimbPose.HOLD, Math.signum(held) * most, now);
			}
			if (Double.isFinite(turn)) {
				legs.get(i).setTurn(turn, now);   // R3f: the heading runs on from where the ship is when the legs set off
			}
		}
		VsPhysics.wake(VsPhysics.shipAt(level, pos));
		if (Double.isFinite(turn)) {
			return String.format(Locale.ROOT, "[limb] %d legs: turning on the spot %.1f deg/s %s - %s, cycle %.2f s, up to %.1f deg/s%s - in %.1f s",
					legs.size(), Math.abs(turn), turn > 0.0 ? "right" : "left", gaitName(plan), plan.cycleTicks / 20.0, plan.spinMax,
					Math.abs(turn) > plan.spinMax + 1.0e-9 ? " (the legs allow less than asked)" : "", delay / 20.0);
		}
		return String.format(Locale.ROOT, "[limb] %d legs: %s at %.2f m/s (cycle %.2f s, stride %.2f, duty %.2f) in %.1f s", legs.size(),
				gaitName(plan), plan.speed, plan.cycleTicks / 20.0, plan.stride, plan.duty, delay / 20.0);
	}

	/**
	 * R2: the walking legs turn at {@code degPerSecond} (+ right, 0 = straight on): the heading the walk holds runs on at
	 * that rate; a sharp turn at speed turns slower than asked (the outer legs' strides, LimbAdapt#fit). R3f (user 11-17
	 * 「原地转向 大概要是15秒左右就能转360°」): standing legs turn on the spot ({@link #spin}); turning on the spot, 0 stops
	 * them (they stand).
	 */
	public static String turn(ServerLevel level, BlockPos pos, double degPerSecond) {
		List<LimbBaseBlockEntity> legs = legs(level, pos);
		if (legs.isEmpty()) {
			return none(level, pos);
		}
		boolean walking = false, spinning = false;
		for (LimbBaseBlockEntity b : legs) {
			walking |= b.walking();
			spinning |= b.spinning();
		}
		if (!walking) {
			return degPerSecond == 0.0 ? "[limb] standing: not turning" : spin(level, pos, legs, degPerSecond);
		}
		if (spinning && degPerSecond == 0.0) {
			return stop(level, pos);
		}
		long now = level.getGameTime();
		int n = 0;
		for (LimbBaseBlockEntity b : legs) {
			if (b.setTurn(degPerSecond, now)) {
				n++;
			}
		}
		return n == 0 ? "[limb] not walking: /radar_limb walk first"
				: String.format(Locale.ROOT, "[limb] %d legs turning %.1f deg/s (%s)", n, degPerSecond,
						degPerSecond == 0.0 ? "straight on" : degPerSecond > 0.0 ? "right" : "left");
	}

	/**
	 * R3f: standing legs turn on the spot at {@code degPerSecond} (+ right): a walk's gait (trot, or one leg at a time when no
	 * two groups hold the body) with no speed, each foot running along its arc about the centre of mass (LimbWalkPlan#spin,
	 * LimbGait#spinFoot) - at most what the legs allow (LimbWalkPlan#spinMax). The walking direction (the plan's frame): where
	 * the base at {@code pos} faces.
	 */
	static String spin(ServerLevel level, BlockPos pos, List<LimbBaseBlockEntity> legs, double degPerSecond) {
		for (LimbBaseBlockEntity b : legs) {
			if (b.jumping()) {
				return "[limb] jumping: wait for the landing";
			}
			if (b.gait() != LimbGait.STAND || !b.feet()) {
				return "[limb] not standing: /radar_limb stand first";
			}
		}
		String wrong = wrongWay(legs);   // R3h
		if (wrong != null) {
			return wrong;
		}
		if (!(level.getBlockEntity(pos) instanceof LimbBaseBlockEntity from)) {
			return none(level, pos);
		}
		LimbWalkPlan plan = plan(legs, LimbGait.TROT, degPerSecond, from.facing().get2DDataValue(), true);
		if (!plan.ok()) {
			return planError(plan, legs);
		}
		return begin(level, pos, legs, from, plan, plan.pattern(), degPerSecond);
	}

	/**
	 * LIMB-5 (user 11-18 「那现在能否让驾驶员去操作了」): a driver's throttle on the walking legs, toward {@code to} (0..1 of
	 * the walk's speed) at the gait's own acceleration (LimbBaseBlockEntity#setThrottle, LimbDriveMath). Not on the spot.
	 */
	public static String throttle(ServerLevel level, BlockPos pos, double to) {
		List<LimbBaseBlockEntity> legs = legs(level, pos);
		long now = level.getGameTime();
		int n = 0;
		for (LimbBaseBlockEntity b : legs) {
			if (b.setThrottle(now, to)) {
				n++;
			}
		}
		return legs.isEmpty() ? none(level, pos) : String.format(Locale.ROOT, "[limb] %d legs: throttle %.0f%%", n, 100.0 * LimbDriveMath.clamp(to));
	}

	/** The walk slows down over one cycle and the legs stand. */
	public static String stop(ServerLevel level, BlockPos pos) {
		List<LimbBaseBlockEntity> legs = legs(level, pos);
		long now = level.getGameTime();
		int n = 0;
		for (LimbBaseBlockEntity b : legs) {
			if (b.stopGait(now)) {
				n++;
			}
		}
		return legs.isEmpty() ? none(level, pos) : "[limb] " + n + " legs stopping";
	}

	/**
	 * LIMB-4 calls this (server) after the leg whose base is at {@code pos} became unusable (LimbDamage#usable). R3g: that
	 * leg's stub stops where it is (LimbBaseBlockEntity#holdStub); lying down, every stub folds back to 0 with the rest
	 * (R3g-fix, {@link #stubs}). The legs left stand on their own feet if those keep the
	 * centre of mass {@link LimbWalkPlan#STAND_MIN} inside them (a walk stops; walking again re-plans on the rest); otherwise
	 * they lie the body down by their heights (LimbBaseBlockEntity#lieDown, LimbPose#LIE_RATE; LIMB-4 scene X: a quadruped
	 * left standing on three legs tipped toward the lost corner and rolled onto its back - the legs kept their height and
	 * pushed it over; offline the same). None left: nothing to do.
	 */
	public static String legLost(ServerLevel level, BlockPos pos) {
		if (level.getBlockEntity(pos) instanceof LimbBaseBlockEntity lost && !lost.legUsable()) {
			lost.holdStub();
		}
		List<LimbBaseBlockEntity> legs = legs(level, pos);
		if (legs.isEmpty()) {
			return "[limb] no legs left";
		}
		double margin = standMargin(legs);
		if (!(margin >= LimbWalkPlan.STAND_MIN)) {
			// lie down: every leg standing from its height now to its fold over the same time (LimbPose#lieHeight), then feet off
			int n = legs.size(), on = 0;
			double[] from = new double[n], to = new double[n];
			double ticks = 1.0;
			for (int i = 0; i < n; i++) {
				LimbBaseBlockEntity b = legs.get(i);
				on += b.feet() ? 1 : 0;
				from[i] = b.heightNow();
				to[i] = LimbAdapt.hMin(b.leg());
				ticks = Math.max(ticks, LimbPose.lieTicks(from[i], to[i]));
			}
			if (on == 0) {
				return String.format(Locale.ROOT, "[limb] %d legs left, too few to stand (the mass %s): lying", n, massSays(margin));
			}
			// R3i (user 11-18 「尽量站着 如果不能保持平衡就趴下」): first the body moves over the feet left and they stand - unless
			// no move within their reach balances it, it moves too fast, or it already leans past keeping its balance (a stand
			// on them that tips that far comes back here: LimbBaseBlockEntity#gaitTargets)
			double[] shift = tilt(level, pos) < LimbWalkPlan.HOLD_TILT_MAX ? standShift(level, legs) : null;
			if (shift != null) {
				beginStand(level, pos, legs);
				long at = level.getGameTime();
				for (LimbBaseBlockEntity b : legs) {
					double[] o = LimbWalkPlan.holdOffset(b.facing().get2DDataValue(), shift, b.mountYawDeg());
					b.holdOver(at, o[0], o[1]);
				}
				return String.format(Locale.ROOT, "[limb] %d legs left: the body moves %.1f blocks over them and stands (the mass %s)", n,
						Math.hypot(shift[0], shift[1]), massSays(margin));
			}
			beginStand(level, pos, legs);
			long now = level.getGameTime();
			for (int i = 0; i < n; i++) {
				legs.get(i).lieDown(now, from[i], to[i], ticks);
			}
			for (LimbBaseBlockEntity stub : stubs(level, pos)) {
				stub.relax(LimbGait.LIE_SPEED);   // R3g-fix: the stubs fold as the body comes down (held, the hip went into the ground)
			}
			return String.format(Locale.ROOT, "[limb] %d legs left, too few to stand (the mass %s): lying down in %.1f s", n, massSays(margin), ticks / 20.0);
		}
		boolean walking = false;
		for (LimbBaseBlockEntity b : legs) {
			walking |= b.walking();
		}
		return walking ? stop(level, legs.get(0).getBlockPos()) : "[limb] " + legs.size() + " legs left";
	}

	/**
	 * R3h (user 11-18: the player places a wide-angle joint the way it is to bend): the first leg whose wide-angle joint
	 * bends the wrong way for it (LimbLeg#wrongWay - an arched ankle placed bending up), as the chat's answer; null: none.
	 */
	static String wrongWay(List<LimbBaseBlockEntity> legs) {
		for (LimbBaseBlockEntity b : legs) {
			LimbLeg l = b.leg();
			if (l != null && l.wrongWay()) {
				return String.format(Locale.ROOT, "[limb] the leg at %s: its wide-angle joint bends the wrong way for it - take the leg apart, "
						+ "turn the joint over with a Create wrench (or place it the other way up) and assemble it again", b.getBlockPos().toShortString());
			}
		}
		return null;
	}

	/** R3g: how far the mass is inside / outside the feet, in words ({@link LimbWalkPlan#standMargin}). */
	private static String massSays(double margin) {
		return !Double.isFinite(margin) ? "has no feet round it"
				: String.format(Locale.ROOT, "is %.1f blocks %s the feet", Math.abs(margin), margin < 0 ? "outside" : "inside the edge of");
	}

	/** R3g: {@link LimbWalkPlan#standMargin} of these legs around the ship's centre of mass (unknown: the hips' centroid). */
	static double standMargin(List<LimbBaseBlockEntity> legs) {
		int n = legs.size();
		int[] facing = new int[n];
		double[][] hips = new double[n][];
		LimbLeg[] geometry = new LimbLeg[n];
		for (int i = 0; i < n; i++) {
			LimbBaseBlockEntity b = legs.get(i);
			LimbLeg leg = b.leg();
			BlockPos p = b.getBlockPos();
			facing[i] = b.facing().get2DDataValue();
			hips[i] = new double[] {p.getX() + leg.hip[0], p.getY() + leg.hip[1], p.getZ() + leg.hip[2]};
			geometry[i] = leg;
		}
		Vec3 com = n == 0 || !(legs.get(0).getLevel() instanceof ServerLevel sl) ? null
				: VsPhysics.centerOfMassInShip(VsPhysics.shipAt(sl, legs.get(0).getBlockPos()));
		return LimbWalkPlan.standMargin(facing, hips, geometry, com == null ? null : new double[] {com.x, com.z});
	}

	/**
	 * R3i: the move of the body over the feet of {@code legs} (ship blocks {x, z}) that balances it on them
	 * (LimbWalkPlan#standShift: its mass, its velocity in its own frame); null: none does.
	 */
	static double[] standShift(ServerLevel level, List<LimbBaseBlockEntity> legs) {
		int n = legs.size();
		if (n == 0) {
			return null;
		}
		int[] facing = new int[n];
		double[][] hips = new double[n][];
		LimbLeg[] geometry = new LimbLeg[n];
		for (int i = 0; i < n; i++) {
			LimbBaseBlockEntity b = legs.get(i);
			LimbLeg leg = b.leg();
			BlockPos p = b.getBlockPos();
			facing[i] = b.facing().get2DDataValue();
			hips[i] = new double[] {p.getX() + leg.hip[0], p.getY() + leg.hip[1], p.getZ() + leg.hip[2]};
			geometry[i] = leg;
		}
		Object ship = VsPhysics.shipAt(level, legs.get(0).getBlockPos());
		Vec3 com = VsPhysics.centerOfMassInShip(ship), vw = VsPhysics.linearVelocity(ship);
		Vec3 v = ship == null || vw == null ? null : VsPhysics.directionToLocal(ship, vw, false);
		return LimbWalkPlan.standShift(facing, hips, geometry, com == null ? null : new double[] {com.x, com.z},
				v == null ? null : new double[] {v.x, v.z});
	}

	/** R3i: how far (degrees) the ship of the base at {@code pos} leans off upright (0: not on a ship). */
	public static double tilt(ServerLevel level, BlockPos pos) {
		Object ship = VsPhysics.shipAt(level, pos);
		if (ship == null) {
			return 0.0;
		}
		org.joml.Vector3d up = VsPhysics.rotation(ship).transform(new org.joml.Vector3d(0.0, 1.0, 0.0));
		return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, up.y))));
	}

	/** Every leg's joints back to 0; the feet come off when there (the body goes down on its belly). */
	public static String relax(ServerLevel level, BlockPos pos) {
		List<LimbBaseBlockEntity> legs = legs(level, pos);
		for (LimbBaseBlockEntity b : legs) {
			b.relax();
		}
		for (LimbBaseBlockEntity stub : stubs(level, pos)) {
			stub.relax();   // R3g-fix: a lost leg's stub too (repaired, it comes back as it is: as the rest)
		}
		return legs.isEmpty() ? none(level, pos) : "[limb] " + legs.size() + " legs lying down";
	}

	// ---- R3c (user 11-17 「做跳跃和车身前俯后仰和前仰后俯」) -----------------------------------------------------------------

	/**
	 * R3c: the body pitches to {@code deg} (+ nose up; 0 = level) and holds it ({@code kind} HOLD), or rocks {@code deg} each
	 * way and back (ROCK_DOWN 前俯后仰: nose down first; ROCK_UP 前仰后俯). The nose: the walking direction, standing the
	 * way the base at {@code pos} faces (the stand takes that frame). At most what the legs allow (LimbPose#pitchMax).
	 */
	public static String pose(ServerLevel level, BlockPos pos, int kind, double deg) {
		List<LimbBaseBlockEntity> legs = legs(level, pos);
		if (legs.isEmpty() || !(level.getBlockEntity(pos) instanceof LimbBaseBlockEntity from)) {
			return none(level, pos);
		}
		boolean walking = false;
		for (LimbBaseBlockEntity b : legs) {
			if (b.gait() == LimbGait.OFF || !b.feet()) {
				return "[limb] not standing: /radar_limb stand first";
			}
			if (b.jumping()) {
				return "[limb] jumping: wait for the landing";
			}
			walking |= b.walking();
		}
		LimbWalkPlan frame = walking ? null : plan(legs, LimbGait.TROT, LimbWalkPlan.SPEED_MIN, from.facing().get2DDataValue());
		if (frame != null && !frame.ok()) {
			return "[limb] pitching needs legs at the front and back corners of the way this base faces (as walking does)";
		}
		double most = walking ? pitchMax(legs, null, true) : pitchMax(legs, frame, false);
		double amp = Math.signum(deg) * Math.min(Math.abs(deg), most);
		if (kind != LimbPose.HOLD) {
			amp = Math.abs(amp);
		}
		long now = level.getGameTime();
		for (int i = 0; i < legs.size(); i++) {
			if (frame != null) {
				legs.get(i).frame(frame.params(i));
			}
			legs.get(i).setPose(kind, amp, now);
		}
		VsPhysics.wake(VsPhysics.shipAt(level, pos));
		String what = kind == LimbPose.HOLD ? (amp == 0.0 ? "level" : String.format(Locale.ROOT, "pitch %+.1f deg (nose %s)", amp, amp > 0 ? "up" : "down"))
				: String.format(Locale.ROOT, "%s %.1f deg each way", kind == LimbPose.ROCK_DOWN ? "rock nose down first (前俯后仰)" : "rock nose up first (前仰后俯)", amp);
		return String.format(Locale.ROOT, "[limb] %d legs: %s%s", legs.size(), what,
				Math.abs(deg) > most + 1.0e-9 ? String.format(Locale.ROOT, " (the legs allow %.1f %s)", most, walking ? "walking" : "standing") : "");
	}

	/** R3c: every leg jumps together: the body rises {@code rise} blocks above its stand at the top (LimbPose#jumpPlan). */
	public static String jump(ServerLevel level, BlockPos pos, double rise) {
		List<LimbBaseBlockEntity> legs = legs(level, pos);
		if (legs.isEmpty()) {
			return none(level, pos);
		}
		double lo = Double.NEGATIVE_INFINITY, hi = Double.POSITIVE_INFINITY;
		for (LimbBaseBlockEntity b : legs) {
			LimbLeg l = b.leg();
			if (b.gait() != LimbGait.STAND || !b.feet() || l == null) {
				return b.walking() ? "[limb] walking: /radar_limb stop first (a jump starts from standing)" : "[limb] not standing: /radar_limb stand first";
			}
			if (b.jumping()) {
				return "[limb] already jumping: wait for the landing";
			}
			if (!b.settled()) {
				return "[limb] still standing up: wait until the legs stand";
			}
			double h = b.heightNow();
			lo = Math.max(lo, LimbAdapt.hMin(l) + LimbPose.CROUCH_MARGIN - h);
			hi = Math.min(hi, LimbAdapt.reachMax(l) - h);
		}
		double[] p = LimbPose.jumpPlanOf(LimbPose.jumpPlan(rise, lo, hi));
		if (p == null) {
			return "[limb] the legs have no room to crouch or stretch: no jump";
		}
		long now = level.getGameTime();
		int n = 0;
		for (LimbBaseBlockEntity b : legs) {
			if (b.beginJump(p, now)) {
				n++;
			}
		}
		VsPhysics.wake(VsPhysics.shipAt(level, pos));
		return String.format(Locale.ROOT, "[limb] %d legs jump: crouch %.2f, take-off %.1f m/s, rise %.2f blocks%s", n, -p[LimbPose.J_CROUCH],
				p[LimbPose.J_V], p[LimbPose.J_RISE], p[LimbPose.J_RISE] < rise - 0.05 ? String.format(Locale.ROOT, " (%.2f asked: the legs allow less)", rise) : "");
	}

	/** R3c: the steepest pitch the legs allow (LimbPose#pitchMax) in {@code frame}'s places (null: each leg's own, walking). */
	static double pitchMax(List<LimbBaseBlockEntity> legs, LimbWalkPlan frame, boolean walking) {
		int n = legs.size();
		double[] feet = new double[n];
		LimbLeg[] geometry = new LimbLeg[n];
		for (int i = 0; i < n; i++) {
			LimbBaseBlockEntity b = legs.get(i);
			geometry[i] = b.leg();
			feet[i] = frame != null ? LimbLegControl.footAlong(frame.params(i)) : b.footAlong();
		}
		return LimbPose.pitchMax(feet, geometry, walking);
	}

	/** One line per leg: gait, feet, load on the ground. */
	public static String status(ServerLevel level, BlockPos pos) {
		List<LimbBaseBlockEntity> legs = legs(level, pos);
		if (legs.isEmpty()) {
			return none(level, pos);
		}
		StringBuilder sb = new StringBuilder("[limb] " + legs.size() + " legs:");
		for (LimbBaseBlockEntity b : legs) {
			double[] load = b.footLoad();
			sb.append(String.format(Locale.ROOT, "\n %s %s gait %d feet %s turn %.1f load %s", b.getBlockPos().toShortString(), b.facing().getName(),
					b.gait(), b.feet() ? "on" : "off", b.turnRate(), load == null ? "-" : String.format(Locale.ROOT, "%.0f N slip %.2f", load[0], load[1])));
		}
		return sb.toString();
	}

	static LimbWalkPlan plan(List<LimbBaseBlockEntity> legs, int pattern, double speed, int walkFacing) {
		return plan(legs, pattern, speed, walkFacing, false);
	}

	/** R3f: as above; {@code spin}: a turn on the spot (LimbWalkPlan#spin) at {@code speed} deg/s. */
	static LimbWalkPlan plan(List<LimbBaseBlockEntity> legs, int pattern, double speed, int walkFacing, boolean spin) {
		int n = legs.size();
		int[] facing = new int[n];
		double[][] hips = new double[n][];
		LimbLeg[] geometry = new LimbLeg[n];
		for (int i = 0; i < n; i++) {
			LimbBaseBlockEntity b = legs.get(i);
			LimbLeg leg = b.leg();
			BlockPos p = b.getBlockPos();
			facing[i] = b.facing().get2DDataValue();
			hips[i] = new double[] {p.getX() + leg.hip[0], p.getY() + leg.hip[1], p.getZ() + leg.hip[2]};
			geometry[i] = leg;
		}
		// R3d: the gait's support around the ship's own centre of mass (shipyard; unknown: the hips' centroid)
		Vec3 com = legs.isEmpty() || !(legs.get(0).getLevel() instanceof ServerLevel sl) ? null
				: VsPhysics.centerOfMassInShip(VsPhysics.shipAt(sl, legs.get(0).getBlockPos()));
		if (spin) {
			return LimbWalkPlan.spin(pattern, walkFacing, facing, hips, geometry, com == null ? null : new double[] {com.x, com.z}, speed);
		}
		return LimbWalkPlan.of(pattern, speed, walkFacing, facing, hips, geometry, com == null ? null : new double[] {com.x, com.z});
	}

	private static String none(ServerLevel level, BlockPos pos) {
		return VsPhysics.shipAt(level, pos) == null ? "[limb] this limb base is not on a VS ship: only a ship walks"
				: "[limb] no legs on this ship (a leg = an assembled limb with two or more hinges)";
	}
}
