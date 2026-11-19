package com.yourname.radaraddon.limb;

import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import com.yourname.radaraddon.crane.rig.CraneRigServo;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * LIMB-14 (user 11-19 「而且这个还老穿模 没有任何碰撞箱 为什么做不到物理或者说非预制动画效果？」): a tentacle's segments no
 * longer go through solid blocks - the world's, and its own hull's on a ship. Each tick, after its joints stepped (both
 * sides alike, chunks already loaded only), every segment's blocks are tried at their centre and 0.3 of a block out along
 * each of their own axes. A segment newly inside a solid block's collision shape first takes back one hinge - the nearest
 * to it that clears it, from itself toward the base - so it slides along the block while the other joints keep after
 * their targets; only when no single hinge clears it do all the hinges from the base up to it go back to where they were.
 * A segment already inside one a tick ago is not held (it may leave). The last segment (the claw's) is not tried: it has
 * to touch what it grips, presses on, or digs into, mobs on the ground included. (Real client V, first try: holding every
 * hinge up to the segment froze a tentacle reaching into a box on the ground 6.3 blocks short, the IK pushing on.)
 * There is no path planning: a tentacle held back too long in one task (LimbTentacle#PASS_AFTER, after the detour over
 * the block had its try) is let through for the rest of it rather than left stuck (real client L / S: a top arm reaching
 * down past its own hull's edge never got there).
 * Top-level class.
 */
public final class LimbTentacleClearance {
	/** How far from a block's centre the points tried lie, along its own axes (blocks): a graze is not a hit. */
	public static final double INSET = 0.3;
	private static final double[][] OFF = {{0, 0, 0}, {INSET, 0, 0}, {-INSET, 0, 0}, {0, INSET, 0}, {0, -INSET, 0}, {0, 0, INSET}, {0, 0, -INSET}};

	/** Server: joints put back last tick, by base (tests / traces). */
	private static final java.util.Map<Long, Integer> HELD = new java.util.concurrent.ConcurrentHashMap<>();

	private LimbTentacleClearance() {}

	/** Server: what the last hit was, by base: segment, where, which block, world or hull (tests / traces). */
	private static final java.util.Map<Long, String> WHAT = new java.util.concurrent.ConcurrentHashMap<>();

	/** Server: the tentacle at {@code base}'s last hit (tests / traces; "" none). */
	public static String lastHit(BlockPos base) {
		return WHAT.getOrDefault(base.asLong(), "");
	}

	/** Server: the tentacle at {@code base} was not tried this tick (a contact task, a stuck arm let through, parts out). */
	static void idle(BlockPos base) {
		HELD.remove(base.asLong());
	}

	/** Server: how many joints of the tentacle at {@code base} were put back on its last tick (tests / traces). */
	public static int heldLast(BlockPos base) {
		return HELD.getOrDefault(base.asLong(), 0);
	}

	/**
	 * After the servo stepped this tick: the joints that drove a segment newly into a solid block put back (servo value
	 * and target; the follower {@code smooth} pinned there). Returns how many joints were put back.
	 */
	static int keep(Level level, BlockPos base, int facing2d, int[][] hinges, CraneRigServo s, List<CranePartEntity> parts, @Nullable LimbJointSmooth smooth) {
		int n = s.size();
		double[] old = new double[n];
		boolean moved = false;
		for (int i = 0; i < n; i++) {
			old[i] = s.value(i, 0.0F);
			moved |= Math.abs(s.value(i) - old[i]) > 1.0e-9;
		}
		if (!moved || parts.isEmpty()) {
			if (!level.isClientSide()) {
				HELD.remove(base.asLong());
			}
			return 0;
		}
		List<List<double[]>> cells = cells(parts);
		Object ship = VsPhysics.shipAt(level, base);
		double[][] before = LimbKinematics.solve(facing2d, hinges, old);
		int m = Math.min(cells.size() - 1, before.length);   // the last (the claw's) segment free
		boolean[] was = new boolean[m];
		for (int k = 0; k < m; k++) {
			was[k] = hits(level, ship, base, before[k], cells.get(k));
		}
		int held = 0;
		for (int round = 0; round < 2 * m; round++) {
			double[][] pose = LimbKinematics.solve(facing2d, hinges, s.values());
			int k = -1;
			for (int q = 0; q < m && q < pose.length; q++) {
				if (!was[q] && hits(level, ship, base, pose[q], cells.get(q))) {
					k = q;
					break;
				}
			}
			if (k < 0) {
				break;
			}
			if (!level.isClientSide()) {
				WHAT.put(base.asLong(), "segment " + k + "/" + m + ": " + why(level, ship, base, pose[k], cells.get(k)));
			}
			// one hinge back - the nearest to segment k that clears it (it slides along the block, the rest keep moving)
			int fix = -1, slid = 0;
			for (int h = Math.min(k, n / 2 - 1); h >= 0 && fix < 0; h--) {
				int a = 2 * h, b = Math.min(n - 1, 2 * h + 1);
				int moved2 = (Math.abs(s.value(a) - old[a]) < 1.0e-9 ? 0 : 1) + (b != a && Math.abs(s.value(b) - old[b]) >= 1.0e-9 ? 1 : 0);
				if (moved2 == 0) {
					continue;
				}
				double va = s.value(a), vb = s.value(b);
				s.revert(a, old[a]);
				s.revert(b, old[b]);
				double[][] tried = LimbKinematics.solve(facing2d, hinges, s.values());
				boolean clear = true;
				for (int q = h; q <= k && q < tried.length && clear; q++) {
					clear = was[q] || !hits(level, ship, base, tried[q], cells.get(q));
				}
				if (clear) {
					fix = h;
					slid = moved2;   // counted here: they are back already, pin() below finds them unmoved
				} else {
					s.revert(a, va);
					s.revert(b, vb);
				}
			}
			// no single hinge clears it: segment k is turned by hinges 0..k (pitch 2h, yaw 2h + 1) - all of those back
			// (real client L: the slide's hinge went uncounted - held read 0, so neither the detour nor the let-through came and
			// the arm stood still for good)
			held += fix >= 0 ? slid + pin(s, smooth, n, old, 2 * fix, Math.min(n, 2 * fix + 2)) : pin(s, smooth, n, old, 0, Math.min(n, 2 * k + 2));
		}
		if (anyNew(s, facing2d, hinges, level, ship, base, cells, was, m)) {
			held += pin(s, smooth, n, old, 0, n);   // still into a block after every round: the whole step back
		}
		if (!level.isClientSide()) {
			if (held > 0) {
				HELD.put(base.asLong(), held);
			} else {
				HELD.remove(base.asLong());
			}
		}
		return held;
	}

	/** Joints {@code from}..{@code to - 1} back to {@code old} (servo; the follower pinned there); how many had moved. */
	private static int pin(CraneRigServo s, @Nullable LimbJointSmooth smooth, int n, double[] old, int from, int to) {
		int c = 0;
		for (int i = from; i < to; i++) {
			if (Math.abs(s.value(i) - old[i]) > 1.0e-9) {
				s.revert(i, old[i]);
				c++;
			}
			if (smooth != null && smooth.ready(n)) {
				smooth.pin(i, s.value(i));
			}
		}
		return c;
	}

	/** Any tried segment newly inside a block in the servo's pose now. */
	private static boolean anyNew(CraneRigServo s, int facing2d, int[][] hinges, Level level, @Nullable Object ship, BlockPos base,
			List<List<double[]>> cells, boolean[] was, int m) {
		double[][] pose = LimbKinematics.solve(facing2d, hinges, s.values());
		for (int q = 0; q < m && q < pose.length; q++) {
			if (!was[q] && hits(level, ship, base, pose[q], cells.get(q))) {
				return true;
			}
		}
		return false;
	}

	/** Each part's blocks (but the claw) as their offsets from the part's pivot cell. */
	private static List<List<double[]>> cells(List<CranePartEntity> parts) {
		List<List<double[]>> out = new ArrayList<>(parts.size());
		for (CranePartEntity e : parts) {
			List<double[]> list = new ArrayList<>();
			Contraption c = e == null ? null : e.getContraption();
			if (c != null) {
				for (Map.Entry<BlockPos, StructureTemplate.StructureBlockInfo> b : c.getBlocks().entrySet()) {
					if (!(b.getValue().state().getBlock() instanceof LimbClawBlock)) {
						list.add(new double[] {b.getKey().getX(), b.getKey().getY(), b.getKey().getZ()});
					}
				}
			}
			out.add(list);
		}
		return out;
	}

	/** Part pose {@code p} (relative to the base: anchor x y z, rotation x y z w): any of its blocks in a solid one. */
	private static boolean hits(Level level, @Nullable Object ship, BlockPos base, double[] p, List<double[]> cells) {
		if (cells.isEmpty()) {
			return false;
		}
		double[] q = {p[3], p[4], p[5], p[6]};
		double ax = base.getX() + p[0] + 0.5, ay = base.getY() + p[1] + 0.5, az = base.getZ() + p[2] + 0.5;
		for (double[] c : cells) {
			for (double[] d : OFF) {
				double[] r = CraneRigMath.rotate(q, c[0] + d[0], c[1] + d[1], c[2] + d[2]);
				double x = ax + r[0], y = ay + r[1], z = az + r[2];
				if (solid(level, x, y, z)) {
					return true;   // the world (off a ship) or the own hull (a ship's shipyard)
				}
				if (ship != null) {
					Vec3 w = VsPhysics.pointToWorld(ship, new Vec3(x, y, z), false);
					if (w != null && solid(level, w.x, w.y, w.z)) {
						return true;   // the world under / beside the ship
					}
				}
			}
		}
		return false;
	}

	/** Traces: the first block segment pose {@code p} is in, and whether the world's or the hull's. */
	private static String why(Level level, @Nullable Object ship, BlockPos base, double[] p, List<double[]> cells) {
		double[] q = {p[3], p[4], p[5], p[6]};
		double ax = base.getX() + p[0] + 0.5, ay = base.getY() + p[1] + 0.5, az = base.getZ() + p[2] + 0.5;
		for (double[] c : cells) {
			for (double[] d : OFF) {
				double[] r = CraneRigMath.rotate(q, c[0] + d[0], c[1] + d[1], c[2] + d[2]);
				double x = ax + r[0], y = ay + r[1], z = az + r[2];
				if (solid(level, x, y, z)) {
					return "hull/own " + level.getBlockState(BlockPos.containing(x, y, z)).getBlock() + " at " + BlockPos.containing(x, y, z).toShortString();
				}
				Vec3 w = ship == null ? null : VsPhysics.pointToWorld(ship, new Vec3(x, y, z), false);
				if (w != null && solid(level, w.x, w.y, w.z)) {
					return "world " + level.getBlockState(BlockPos.containing(w)).getBlock() + " at " + BlockPos.containing(w).toShortString();
				}
			}
		}
		return "?";
	}

	/** A loaded chunk's block at the point has a collision shape holding it. */
	public static boolean solid(Level level, double x, double y, double z) {
		BlockPos pos = BlockPos.containing(x, y, z);
		if (level.isOutsideBuildHeight(pos)) {
			return false;
		}
		LevelChunk ch = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (ch == null) {
			return false;
		}
		BlockState st = ch.getBlockState(pos);
		if (st.isAir()) {
			return false;
		}
		VoxelShape sh = st.getCollisionShape(level, pos);
		if (sh.isEmpty()) {
			return false;
		}
		double lx = x - pos.getX(), ly = y - pos.getY(), lz = z - pos.getZ();
		for (AABB b : sh.toAabbs()) {
			if (b.contains(lx, ly, lz)) {
				return true;
			}
		}
		return false;
	}
}
