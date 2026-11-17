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
					if (be instanceof LimbBaseBlockEntity b && b.assembled() && b.leg() != null && box.contains(b.getBlockPos().getCenter())
							&& VsPhysics.shipId(VsPhysics.shipAt(level, b.getBlockPos())) == id) {
						out.add(b);
					}
				}
			}
		}
		out.sort(Comparator.comparingLong(b -> b.getBlockPos().asLong()));
		return out;
	}

	/** Every leg stands up (or stays standing): the feet go on. */
	public static String stand(ServerLevel level, BlockPos pos) {
		List<LimbBaseBlockEntity> legs = legs(level, pos);
		if (legs.isEmpty()) {
			return none(level, pos);
		}
		LimbWalkPlan plan = plan(legs, LimbGait.STAND, 0.0, 0);
		long now = level.getGameTime();
		for (int i = 0; i < legs.size(); i++) {
			LimbGaitParams g = plan.params(i);
			g.cycleTicks = g.rampTicks = Double.POSITIVE_INFINITY;
			g.phase = 0.0;
			g.dir = 1;
			legs.get(i).beginGait(LimbGait.STAND, now, g);
		}
		VsPhysics.wake(VsPhysics.shipAt(level, pos));
		return String.format(Locale.ROOT, "[limb] %d legs standing up (%.0f deg/s)", legs.size(), LimbGait.STAND_SPEED);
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
		}
		if (!(level.getBlockEntity(pos) instanceof LimbBaseBlockEntity from)) {
			return none(level, pos);
		}
		int walkFacing = from.facing().get2DDataValue();
		LimbWalkPlan plan = plan(legs, pattern, speed, walkFacing);
		if (!plan.ok()) {
			return switch (plan.error) {
				case LimbWalkPlan.SIDEWAYS -> "[limb] leg at " + legs.get(plan.errorLeg).getBlockPos().toShortString()
						+ " faces sideways: legs must face the walking direction or straight back";
				case LimbWalkPlan.MIDDLE_LEG -> "[limb] leg at " + legs.get(plan.errorLeg).getBlockPos().toShortString()
						+ " is on a centre line: walking needs legs clearly front / back and left / right";
				case LimbWalkPlan.CORNERS -> "[limb] walking needs a leg at each corner (front left, front right, back left, back right)";
				default -> "[limb] no legs";
			};
		}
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
			delay = Math.max(delay, LimbGait.startDelay(s.values(), t, LimbGait.STAND_SPEED));
		}
		long start = now + delay;
		for (int i = 0; i < legs.size(); i++) {
			legs.get(i).beginGait(pattern, start, plan.params(i));
		}
		VsPhysics.wake(VsPhysics.shipAt(level, pos));
		return String.format(Locale.ROOT, "[limb] %d legs: %s at %.2f m/s (cycle %.2f s, stride %.2f, duty %.2f) in %.1f s", legs.size(),
				pattern == LimbGait.CRAWL ? "crawl" : "trot", plan.speed, plan.cycleTicks / 20.0, plan.stride, plan.duty, delay / 20.0);
	}

	/**
	 * R2: the walking legs turn at {@code degPerSecond} (+ right, 0 = straight on): the heading the walk holds runs on at
	 * that rate; a sharp turn at speed turns slower than asked (the outer legs' strides, LimbAdapt#fit).
	 */
	public static String turn(ServerLevel level, BlockPos pos, double degPerSecond) {
		List<LimbBaseBlockEntity> legs = legs(level, pos);
		if (legs.isEmpty()) {
			return none(level, pos);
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

	/** Every leg's joints back to 0; the feet come off when there (the body goes down on its belly). */
	public static String relax(ServerLevel level, BlockPos pos) {
		List<LimbBaseBlockEntity> legs = legs(level, pos);
		for (LimbBaseBlockEntity b : legs) {
			b.relax();
		}
		return legs.isEmpty() ? none(level, pos) : "[limb] " + legs.size() + " legs lying down";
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
		return LimbWalkPlan.of(pattern, speed, walkFacing, facing, hips, geometry);
	}

	private static String none(ServerLevel level, BlockPos pos) {
		return VsPhysics.shipAt(level, pos) == null ? "[limb] this limb base is not on a VS ship: only a ship walks"
				: "[limb] no legs on this ship (a leg = an assembled limb with two or more hinges)";
	}
}
