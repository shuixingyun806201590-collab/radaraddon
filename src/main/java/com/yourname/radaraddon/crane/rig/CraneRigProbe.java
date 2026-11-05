package com.yourname.radaraddon.crane.rig;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * RIG-4 (PL-013 flat crane), server: is the way clear for one step of the parts in a joint's subtree? Samples from
 * {@link CraneRigProbeMath} (the parts' leading faces at the next pose), checked as the old boom / hoist probe
 * (OrdinanceTelNestOps.blockedWhy, hoistShipBlocked): blocks of the crane's own frame (the world on the ground, the
 * shipyard on a ship; an unloaded shipyard claim chunk is empty space), other Create structures (not this crane's
 * parts), and world / VS ships along rays from the face now to the face next (one VS broadphase first: a crane on the
 * ground with no craft in the box needs no rays; at most {@link #RAYS}, spread evenly over the samples, the rest not
 * checked and reported as truncated; the crane's own ship skipped; a hit on a ship in {@code ignoreShips} - one this
 * crane's hook holds - only counts for the world under it). Liquids do not stop it. Reads only, never loads a chunk.
 * Top-level class.
 */
public final class CraneRigProbe {

	/** Most rays per probe (the old HOIST_RAYS). */
	public static final int RAYS = 64;

	private CraneRigProbe() {}

	/** What one probe saw (null why: clear) and what it cost, for the probe line (RIG-4 review 3). */
	public record Result(@Nullable String why, int leading, int samples, int rays, boolean truncated, long nanos) {}

	/**
	 * {@code rows}: the subtree probed (row indices), {@code now} / {@code next}: poses of every row (base frame,
	 * CraneRigKinematics). Rows whose part is not claimed here are skipped.
	 */
	public static Result probe(ServerLevel level, CraneBaseBlockEntity base, Set<Integer> rows, CraneRigKinematics.Pose[] now,
			CraneRigKinematics.Pose[] next, Set<Long> ignoreShips) {
		long t0 = System.nanoTime();
		List<double[]> sNext = new ArrayList<>(), sNow = new ArrayList<>();
		int[] budget = {CraneRigProbeMath.PROBE_BLOCKS};
		for (int r : rows) {
			CranePartEntity e = base.boundPart(r);
			Contraption c = e == null ? null : e.getContraption();
			if (c == null || c.getBlocks() == null || r >= now.length || r >= next.length) {
				continue;
			}
			int[][] blocks = new int[c.getBlocks().size()][];
			Set<Long> cells = new HashSet<>();
			int k = 0;
			for (BlockPos l : c.getBlocks().keySet()) {
				blocks[k++] = new int[] {l.getX(), l.getY(), l.getZ()};
				cells.add(CraneRigLayout.pack(l.getX(), l.getY(), l.getZ()));
			}
			CraneRigProbeMath.samples(blocks, cells, now[r], next[r], sNext, sNow, budget);
		}
		BlockPos o = base.getBlockPos();
		String why = null;
		int[] used = {0, 0};
		if (!sNext.isEmpty()) {
			why = frameBlocks(level, o, sNext);
			if (why == null) {
				why = structures(level, base, o, sNext);
			}
			if (why == null) {
				why = rays(level, o, sNow, sNext, ignoreShips, used);
			}
		}
		return new Result(why, CraneRigProbeMath.PROBE_BLOCKS - budget[0], sNext.size(), used[0], used[1] != 0,
				System.nanoTime() - t0);
	}

	/** Base-frame sample (block-centre coordinates relative to the base) to the crane's frame (world or shipyard). */
	static Vec3 frame(BlockPos base, double[] p) {
		return new Vec3(base.getX() + p[0] + 0.5, base.getY() + p[1] + 0.5, base.getZ() + p[2] + 0.5);
	}

	/** RIG-7: a sample counts inside a block's collision shape boxes grown by this much (thin blocks between samples). */
	static final double SHAPE_MARGIN = 1.0 / 16.0;

	@Nullable
	private static String frameBlocks(ServerLevel level, BlockPos base, List<double[]> samples) {
		java.util.Map<BlockPos, List<net.minecraft.world.phys.AABB>> shapes = new java.util.HashMap<>();
		for (double[] p : samples) {
			Vec3 f = frame(base, p);
			BlockPos at = BlockPos.containing(f.x, f.y, f.z);
			if (at.equals(base)) {
				// RIG-7 (user 11-05: the boom could not luff below 0 over its own base): the base is the crane's own;
				// a boom root on a hinge right above it dips at most 0.09 into its top at -10 deg
				continue;
			}
			List<net.minecraft.world.phys.AABB> boxes = shapes.get(at);
			if (boxes == null) {
				if (!level.isLoaded(at)) {
					if (VS2ReflectionHelper.isShipyardClaimChunk(level, at.getX() >> 4, at.getZ() >> 4)) {
						// a crane on a ship probes in the shipyard: a chunk the ship has no blocks in is empty space
						shapes.put(at, List.of());
						continue;
					}
					return "unloaded chunk at " + at.toShortString();
				}
				BlockState st = level.getBlockState(at);
				boxes = st.isAir() ? List.of() : st.getCollisionShape(level, at).toAabbs();
				shapes.put(at, boxes);
			}
			// RIG-7: inside the block's real shape (a hand crank on the base's side fills only part of its cell)
			for (net.minecraft.world.phys.AABB b : boxes) {
				if (b.move(at).inflate(SHAPE_MARGIN).contains(f)) {
					return level.getBlockState(at).getBlock().getDescriptionId() + " at " + at.toShortString();
				}
			}
		}
		return null;
	}

	@Nullable
	private static String structures(ServerLevel level, CraneBaseBlockEntity base, BlockPos o, List<double[]> samples) {
		AABB box = null;
		List<Vec3> pts = new ArrayList<>(samples.size());
		for (double[] p : samples) {
			Vec3 f = frame(o, p);
			pts.add(f);
			box = box == null ? new AABB(f, f) : box.minmax(new AABB(f, f));
		}
		for (AbstractContraptionEntity other : level.getEntitiesOfClass(AbstractContraptionEntity.class, box.inflate(1.0),
				e -> e.isAlive() && !(e instanceof CranePartEntity cp && o.equals(cp.owner())))) {
			Contraption oc = other.getContraption();
			if (oc == null || oc.getBlocks() == null) {
				continue;
			}
			for (Vec3 f : pts) {
				Vec3 l = other.toLocalVector(f, 1.0F);
				if (oc.getBlocks().containsKey(BlockPos.containing(l.x, l.y, l.z))) {
					return "structure " + other.getId() + " at " + BlockPos.containing(f.x, f.y, f.z).toShortString();
				}
			}
		}
		return null;
	}

	/** One VS broadphase over the box of every ray (world frame; the crane is on the ground here). */
	private static boolean otherShipsNear(ServerLevel level, BlockPos o, List<double[]> from, List<double[]> to, long skip) {
		double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, z0 = Double.MAX_VALUE;
		double x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
		for (List<double[]> l : List.of(from, to)) {
			for (double[] p : l) {
				Vec3 f = frame(o, p);
				x0 = Math.min(x0, f.x);
				y0 = Math.min(y0, f.y);
				z0 = Math.min(z0, f.z);
				x1 = Math.max(x1, f.x);
				y1 = Math.max(y1, f.y);
				z1 = Math.max(z1, f.z);
			}
		}
		for (Object ship : VsPhysics.rayShips(level, new Vec3(x0, y0, z0), new Vec3(x1, y1, z1))) {
			if (VsPhysics.shipId(ship) != skip) {
				return true;
			}
		}
		return false;
	}

	@Nullable
	private static String rays(ServerLevel level, BlockPos o, List<double[]> from, List<double[]> to, Set<Long> ignoreShips,
			int[] used) {
		Object crane = VsPhysics.shipAt(level, o);
		long skip = crane == null ? -1L : VsPhysics.shipId(crane);
		if (crane == null && !otherShipsNear(level, o, from, to, skip)) {
			// a crane on the ground: its blocks check already saw the world; no VS craft in the box, no rays (review 6)
			return null;
		}
		int n = to.size(), stride = Math.max(1, (n + RAYS - 1) / RAYS);
		used[1] = n > RAYS ? 1 : 0;
		for (int i = 0; i < n && used[0] < RAYS; i += stride) {
			Vec3 a = frame(o, from.get(i)), b = frame(o, to.get(i));
			if (crane != null) {
				a = VsPhysics.pointToWorld(crane, a, false);
				b = VsPhysics.pointToWorld(crane, b, false);
			}
			if (a == null || b == null) {
				continue;
			}
			used[0]++;
			WorldShipRayHit hit = WorldShipRayClip.clip(level, a, b, skip);
			if (hit == null || hit.miss()) {
				continue;
			}
			if (hit.kind() == WorldShipRayKind.SHIP && ignoreShips.contains(hit.shipId())) {
				// a craft this crane's hook holds is being set down: only the world under it counts
				WorldShipRayHit w = WorldShipRayClip.clipWorld(level, a, b);
				if (w == null || w.miss()) {
					continue;
				}
				return "world under held craft " + hit.shipId() + " at " + BlockPos.containing(b.x, b.y, b.z).toShortString();
			}
			return (hit.kind() == WorldShipRayKind.SHIP ? "VS ship " + hit.shipId() : "world") + " at "
					+ BlockPos.containing(b.x, b.y, b.z).toShortString();
		}
		return null;
	}
}
