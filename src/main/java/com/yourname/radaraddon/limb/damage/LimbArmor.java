package com.yourname.radaraddon.limb.damage;

import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import com.yourname.radaraddon.limb.LimbHingeBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackArmor;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * LIMB-4 (§3.1): what of a shot line hits an assembled leg. An assembled leg is part entities (Create structures), not blocks,
 * and on a ship they live in the shipyard: CBC's own block clip and entity pick both miss them (§7). So the CBC {@code onClip}
 * hook ({@code MixinAbstractCannonProjectileLimbArmor}, by class name) asks {@link #tryHitClip} for every flight segment, and
 * the HEAT jet of a destruction request asks {@link #heat}: the line taken into the leg's ship (if any) and into each part's
 * own frame, met against each of its joint blocks (unit cubes; user 11-17 「命中关节才会扣血 打在臂上基本上是没伤害的」: the
 * player-built arm blocks take nothing and do not stop the round), the nearest wins. Rules (TR-4, user 11-17): only armour-piercing
 * ({@link TrackArmor#roundOf}) and HEAT jets hurt; an armour-piercing round goes on through (false, as on the tracks). One hit
 * per part per round. Server main thread. Top-level class.
 */
public final class LimbArmor {
	/** How far from its base a leg's parts can be (blocks): a shot line further away is not looked at. */
	static final double REACH = 64.0;
	/** A round first seen this close to a leg's base is the walker's own gun firing past that leg: not looked at. */
	static final double MUZZLE_R = 6.0;

	/** Assembled legs seen this session, per level (weak: an unloaded or removed base drops out). */
	private static final Map<Level, Set<LimbBaseBlockEntity>> LEGS = new WeakHashMap<>();
	/** The parts each round already struck. */
	private static final Map<Entity, Set<Long>> STRUCK = new WeakHashMap<>();
	/**
	 * Where each round was first seen (world; its muzzle): own fire is told by that, not by the round's age (a CBC round
	 * flies tens of blocks a tick: a young round's segment may well start next to a leg when fired from close by).
	 */
	private static final Map<Entity, Vec3> ORIGIN = new WeakHashMap<>();
	public static long hits, heatHits;

	private LimbArmor() {}

	/** Every server tick of an assembled base (LimbDamage#tick). */
	static void register(LimbBaseBlockEntity be) {
		Level l = be.getLevel();
		if (l == null || l.isClientSide()) {
			return;
		}
		LEGS.computeIfAbsent(l, k -> Collections.newSetFromMap(new WeakHashMap<>())).add(be);
	}

	/** CBC onClip hook: applies a hit when the segment {@code a → b} (world) meets a leg; always false (the round goes on). */
	public static boolean tryHitClip(Entity projectile, Vec3 a, Vec3 b) {
		if (projectile == null || !(projectile.level() instanceof ServerLevel sl) || a == null || b == null) {
			return false;
		}
		Vec3 origin = ORIGIN.computeIfAbsent(projectile, k -> a);
		Set<LimbBaseBlockEntity> legs = LEGS.get(sl);
		if (legs == null || legs.isEmpty()) {
			return false;
		}
		int round = TrackArmor.roundOf(projectile, projectile instanceof rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile);
		if (round < 0) {
			return false;
		}
		Set<Long> struck = STRUCK.get(projectile);
		LimbArmorHit h = nearest(sl, legs, a, b, struck, origin);
		if (h == null) {
			return false;
		}
		STRUCK.computeIfAbsent(projectile, k -> new HashSet<>()).add(key(h.be, h.part));
		hits++;
		LimbDamageEvents.hit(sl, h.be, h.part, round, TrackArmor.fast(projectile), h.at, b.subtract(a), projectile.getClass().getSimpleName(), projectile);
		return false;
	}

	/** A HEAT jet from {@code origin} along {@code dir} (world) for {@code range} blocks: the first leg part it meets. */
	public static void heat(ServerLevel sl, Vec3 origin, Vec3 dir, double range) {
		if (sl == null || origin == null || dir == null || dir.lengthSqr() < 1.0e-12 || range <= 0.0) {
			return;
		}
		Set<LimbBaseBlockEntity> legs = LEGS.get(sl);
		if (legs == null || legs.isEmpty()) {
			return;
		}
		Vec3 b = origin.add(dir.normalize().scale(range));
		LimbArmorHit h = nearest(sl, legs, origin, b, null, null);
		if (h == null) {
			return;
		}
		heatHits++;
		LimbDamageEvents.hit(sl, h.be, h.part, LimbDamageCore.HEAT, false, h.at, b.subtract(origin), "HEAT jet", null);
	}

	static long key(LimbBaseBlockEntity be, int part) {
		return be.getBlockPos().asLong() * 31L + part;
	}

	@Nullable
	static LimbArmorHit nearest(ServerLevel sl, Set<LimbBaseBlockEntity> legs, Vec3 a, Vec3 b, @Nullable Set<Long> struck, @Nullable Vec3 muzzle) {
		LimbArmorHit best = null;
		for (LimbBaseBlockEntity be : new ArrayList<>(legs)) {
			if (be.isRemoved() || be.getLevel() != sl || !be.assembled()) {
				continue;
			}
			BlockPos bp = be.getBlockPos();
			Object ship = VsPhysics.shipAt(sl, bp);
			Vec3 la = a, lb = b, lm = muzzle;
			if (ship != null) {
				la = VsPhysics.pointToLocal(ship, a, false);
				lb = VsPhysics.pointToLocal(ship, b, false);
				lm = muzzle == null ? null : VsPhysics.pointToLocal(ship, muzzle, false);
				if (la == null || lb == null) {
					continue;
				}
			}
			Vec3 c = Vec3.atCenterOf(bp);
			if (segmentDistance(c, la, lb) > REACH || (lm != null && lm.distanceTo(c) < MUZZLE_R)) {
				continue;
			}
			List<CranePartEntity> parts = be.boundParts();
			for (int j = 0; j < parts.size(); j++) {
				CranePartEntity part = parts.get(j);
				if (part == null || part.isRemoved() || part.getContraption() == null || !be.damage().core().present(j)
						|| (struck != null && struck.contains(key(be, j)))) {
					continue;
				}
				Vec3 pa = part.toLocalVector(la, 1.0F), pb = part.toLocalVector(lb, 1.0F);
				for (Map.Entry<BlockPos, StructureTemplate.StructureBlockInfo> cell : part.getContraption().getBlocks().entrySet()) {
					if (!joint(cell.getValue().state())) {
						continue;   // an arm block: no damage (user 11-17)
					}
					BlockPos lp = cell.getKey();
					double t = slab(pa, pb, lp);
					if (t >= 0.0 && (best == null || t < best.t)) {
						best = new LimbArmorHit(be, j, a.add(b.subtract(a).scale(t)), t);
					}
				}
			}
		}
		return best;
	}

	/** Whether a part's block is a joint (any hinge size): only those take hits. */
	public static boolean joint(BlockState s) {
		return s != null && s.getBlock() instanceof LimbHingeBlock;
	}

	/** Fraction along {@code p → q} where it enters the unit cube at {@code lp}; −1 = misses. */
	static double slab(Vec3 p, Vec3 q, BlockPos lp) {
		double[] o = {p.x, p.y, p.z}, d = {q.x - p.x, q.y - p.y, q.z - p.z}, lo = {lp.getX(), lp.getY(), lp.getZ()};
		double t0 = 0.0, t1 = 1.0;
		for (int i = 0; i < 3; i++) {
			if (Math.abs(d[i]) < 1.0e-12) {
				if (o[i] < lo[i] || o[i] > lo[i] + 1.0) {
					return -1.0;
				}
				continue;
			}
			double ta = (lo[i] - o[i]) / d[i], tb = (lo[i] + 1.0 - o[i]) / d[i];
			t0 = Math.max(t0, Math.min(ta, tb));
			t1 = Math.min(t1, Math.max(ta, tb));
			if (t1 < t0) {
				return -1.0;
			}
		}
		return t0;
	}

	static double segmentDistance(Vec3 c, Vec3 a, Vec3 b) {
		Vec3 d = b.subtract(a);
		double l2 = d.lengthSqr();
		double t = l2 < 1.0e-12 ? 0.0 : Math.max(0.0, Math.min(1.0, c.subtract(a).dot(d) / l2));
		return c.distanceTo(a.add(d.scale(t)));
	}
}
