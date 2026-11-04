package com.yourname.radaraddon.crane.rig;

import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.foundation.utility.VecHelper;
import com.yourname.radaraddon.crane.CraneLiftOps;
import com.yourname.radaraddon.crane.CraneRopeLeg;
import com.yourname.radaraddon.crane.CraneRopeMath;
import com.yourname.radaraddon.crane.CraneRopeOps;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.CraneLoadContact;
import com.yourname.radaraddon.vs2.CraneLoadLink;
import com.yourname.radaraddon.vs2.CraneLoadRegistry;
import com.yourname.radaraddon.vs2.CraneLoadStep;
import com.yourname.radaraddon.vs2.ShipQosManager;
import com.yourname.radaraddon.vs2.VsCraneLoadInducer;
import com.yourname.radaraddon.vs2.VsDeckInducer;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * RIG-5 (PL-013 flat crane), server main thread: a crane base's hooks lifting VS craft. The main-thread half of
 * {@link CraneLiftOps} (publish each hook's point and ropes to CraneLoadRegistry, keep the craft's inducer and the crane
 * ship's deck inducer, keep the craft awake, take up the slings when hauling in at the top, pseudo-contact), with the
 * data from the flat crane: ropes from the base's HOIST rows, hook = the row's claimed part. The physics-thread half
 * (CraneLoadRegistry / CraneLoadStep / VsCraneLoadInducer / VsDeckInducer) is used as it is. One instance per crane
 * base: no static tables; {@link #release} withdraws what it published. Keep in step with CraneLiftOps (TK-013).
 * Top-level class.
 */
public final class CraneRigLift {

	private final Map<UUID, Vec3> lastHook = new HashMap<>();
	private final Map<UUID, Vec3> lastHookWorld = new HashMap<>();
	private final Map<UUID, Set<Long>> published = new HashMap<>();
	private final Set<UUID> takingUp = new HashSet<>();

	/**
	 * One tick (after the parts were posed): per hook with ropes, take up / publish / probe; then pseudo-contact per
	 * lifted craft. True when the ropes changed and the clients should be told (every TAKE_UP_SYNC ticks while taking
	 * up, once when it stops).
	 */
	public boolean tick(ServerLevel level, CraneBaseBlockEntity base, boolean hauling) {
		Object crane = VsPhysics.shipAt(level, base.getBlockPos());
		long craneId = crane == null ? 0L : VsPhysics.shipId(crane);
		long now = System.nanoTime();
		long gt = level.getGameTime();
		Set<Long> crafts = new HashSet<>();
		boolean sync = false;
		List<CraneRigPart> parts = base.parts();
		CraneRigServo s = base.servo();
		for (int i = 0; i < parts.size(); i++) {
			if (parts.get(i).kind != CraneRigLayout.HOIST) {
				continue;
			}
			UUID id = parts.get(i).id;
			List<CraneRopeLeg> legs = base.ropes(i);
			boolean taking = s != null && takeUp(s, i, legs, hauling);
			boolean was;
			if (taking) {
				if (takingUp.add(id) && CraneRigProbeLog.on()) {
					CraneRigProbeLog.takeUp(base.getBlockPos(), i, true);
				}
				was = true;
			} else {
				was = takingUp.remove(id);
				if (was && CraneRigProbeLog.on()) {
					CraneRigProbeLog.takeUp(base.getBlockPos(), i, false);
				}
			}
			sync |= taking ? gt % CraneLiftOps.TAKE_UP_SYNC == 0L : was;
			CranePartEntity hook = base.boundPart(i);
			if (hook != null) {
				publishHook(level, base, i, hook, legs, crane, craneId, now, crafts, gt);
			}
		}
		for (long craft : crafts) {
			contact(level, base, crane, craneId, craft, now);
		}
		return sync;
	}

	/**
	 * Hauling in with the hook already at its top (CraneLiftOps.takeUp): every sling on it shortens at the hoist's speed,
	 * down to MIN_SLING; the rope physics then lifts the craft.
	 */
	static boolean takeUp(CraneRigServo s, int row, List<CraneRopeLeg> legs, boolean hauling) {
		if (legs.isEmpty() || !hauling || s.value(row) > s.min(row) + 1.0E-3) {
			return false;
		}
		double step = s.speed(row) / 20.0;
		boolean changed = false;
		for (int i = 0; i < legs.size(); i++) {
			CraneRopeLeg leg = legs.get(i);
			double next = Math.max(CraneLiftOps.MIN_SLING, leg.length - step);
			if (next < leg.length - 1.0E-9) {
				legs.set(i, new CraneRopeLeg(leg.attach, next, leg.shipId));
				changed = true;
			}
		}
		return changed;
	}

	private void publishHook(ServerLevel level, CraneBaseBlockEntity base, int row, CranePartEntity hook,
			List<CraneRopeLeg> ropes, @Nullable Object crane, long craneId, long now, Set<Long> crafts, long gt) {
		UUID hookId = hook.getUUID();
		Set<Long> before = published.computeIfAbsent(hookId, k -> new HashSet<>());
		Set<Long> now_ = new HashSet<>();
		Vec3 p = hook.toGlobalVector(VecHelper.getCenterOf(BlockPos.ZERO).add(0.0, -CraneRopeOps.HOOK_EYE_DOWN, 0.0), 1.0F);
		Vec3 last = lastHook.put(hookId, p);
		Vec3 vel = last == null ? Vec3.ZERO : p.subtract(last).scale(20.0);
		// the same point in the world (the crane's ship may not be in the physics step: then this is what pulls)
		Vec3 pw = crane == null ? p : VsPhysics.pointToWorld(crane, p, false);
		Vec3 lastW = pw == null ? null : lastHookWorld.put(hookId, pw);
		Vec3 velW = pw == null || lastW == null ? Vec3.ZERO : pw.subtract(lastW).scale(20.0);
		Map<Long, List<CraneRopeLeg>> byCraft = new HashMap<>();
		for (CraneRopeLeg leg : ropes) {
			byCraft.computeIfAbsent(leg.shipId, k -> new ArrayList<>()).add(leg);
		}
		boolean probe = CraneRigProbeLog.on() && (gt + hook.getId()) % CraneLiftOps.PROBE_TICKS == 0L;
		for (Map.Entry<Long, List<CraneRopeLeg>> e : byCraft.entrySet()) {
			long id = e.getKey();
			List<CraneRopeLeg> legs = e.getValue();
			Object craft = VsPhysics.shipAt(level, BlockPos.containing(legs.get(0).attach));
			if (craft == null || VsPhysics.shipId(craft) != id || id == craneId) {
				// unloaded (keeps its ropes) or not a valid load
				if (probe) {
					CraneRigProbeLog.line("lift", base.getBlockPos(), String.format(Locale.ROOT,
							"hook %d craft %d skipped: found %s (id %d) at %s, crane ship %d", row, id, craft != null,
							craft == null ? 0L : VsPhysics.shipId(craft), v(legs.get(0).attach), craneId));
				}
				continue;
			}
			WheelVec[] at = new WheelVec[legs.size()];
			double[] len = new double[legs.size()];
			for (int i = 0; i < legs.size(); i++) {
				at[i] = wv(legs.get(i).attach);
				len[i] = legs.get(i).length;
			}
			CraneLoadRegistry.publish(id, hookId, new CraneLoadLink(craneId, wv(p), wv(vel), pw == null ? null : wv(pw),
					wv(velW), at, len, now));
			boolean inducer = VsCraneLoadInducer.getOrCreate(craft) != null;
			if (probe) {
				probe(base, row, hook, crane, craneId, craft, id, legs, p, inducer, now, gt);
			}
			if (crane != null) {
				VsDeckInducer.getOrCreate(crane);
			}
			// every tick: cheap unless QoS froze it (then thawed at once); the crane's own ship is left as it is
			VsPhysics.wake(craft);
			now_.add(id);
			crafts.add(id);
		}
		for (long gone : before) {
			if (!now_.contains(gone)) {
				CraneLoadRegistry.withdraw(gone, hookId);
			}
		}
		before.clear();
		before.addAll(now_);
	}

	/** Lift probe line (as CraneLiftOps.probe): hook, craft, masses, every rope's length against its chord, the physics step. */
	private static void probe(CraneBaseBlockEntity base, int row, CranePartEntity hook, @Nullable Object crane, long craneId,
			Object craft, long id, List<CraneRopeLeg> legs, Vec3 hookFrame, boolean inducer, long now, long gt) {
		Vec3 hookW = crane == null ? hookFrame : VsPhysics.pointToWorld(crane, hookFrame, false);
		CraneRigServo s = base.servo();
		StringBuilder sb = new StringBuilder("hook ").append(row).append(" (entity ").append(hook.getId()).append(") at ")
				.append(v(hookW)).append(" craneShip ").append(craneId).append(" craft ").append(id).append(" craftPos ")
				.append(v(VsPhysics.worldPos(craft))).append(" mass(main) ").append(f(VsPhysics.inertiaMass(craft)))
				.append(" frozen ").append(ShipQosManager.isFrozen(id)).append(" inducer ").append(inducer);
		if (s != null && row < s.size()) {
			sb.append(" hoistLen ").append(f(s.value(row))).append(" min ").append(f(s.min(row))).append(" stalled ")
					.append(s.stalled(row));
		}
		for (CraneRopeLeg leg : legs) {
			Vec3 w = VsPhysics.pointToWorld(craft, leg.attach, false);
			double chord = hookW == null || w == null ? Double.NaN : hookW.distanceTo(w);
			sb.append(" | leg len ").append(f(leg.length)).append(" chord ").append(f(chord)).append(" stretch ")
					.append(f(chord - leg.length)).append(" attach ").append(v(w));
		}
		double[] d = CraneLoadRegistry.probeOf(id);
		if (d == null) {
			sb.append(" | phys: inducer never ran");
		} else {
			sb.append(" | phys age ").append(f((now - d[CraneLoadRegistry.P_NANOS]) / 1.0e6)).append("ms calls ")
					.append((long) d[CraneLoadRegistry.P_CALLS]).append(" static ").append(d[CraneLoadRegistry.P_STATIC] > 0)
					.append(" fresh ").append((long) d[CraneLoadStep.D_FRESH]).append(" stale ").append((long) d[CraneLoadStep.D_STALE])
					.append(" taut ").append((long) d[CraneLoadStep.D_TAUT]).append(" maxStretch ").append(f(d[CraneLoadStep.D_MAX_STRETCH]))
					.append(" mass ").append(f(d[CraneLoadStep.D_MASS])).append(" pull ").append(f(d[CraneLoadStep.D_PULL]))
					.append(" F ").append(f(d[CraneLoadRegistry.P_FORCE])).append(" Fy ").append(f(d[CraneLoadRegistry.P_FY]))
					.append(" weight ").append(f(d[CraneLoadStep.D_MASS] * CraneRopeMath.G))
					.append(" contact ").append(f(d[CraneLoadStep.D_CONTACT])).append(" vy ").append(f(d[CraneLoadStep.D_VY]));
		}
		CraneRigProbeLog.line("lift", base.getBlockPos(), sb.toString());
	}

	/**
	 * Pseudo-contact (CraneLiftOps.contact): this crane's part blocks whose centres lie inside the lifted craft's voxels
	 * push it away from them, toward its centre of mass. A part whose box misses the craft's is skipped first (ground
	 * crane); bounded samples; reads only.
	 */
	private static void contact(ServerLevel level, CraneBaseBlockEntity base, @Nullable Object crane, long craneId, long craftId,
			long now) {
		Object craft = VsPhysics.loadedShipById(level, craftId);
		AABB box = craft == null ? null : VsPhysics.worldBounds(craft);
		Vec3 com = craft == null ? null : VsPhysics.worldPos(craft);
		if (box == null || com == null) {
			return;
		}
		box = box.inflate(0.25);
		int inside = 0, samples = 0;
		Vec3 sum = Vec3.ZERO;
		for (int r = 0; r < base.parts().size(); r++) {
			CranePartEntity n = base.boundPart(r);
			Contraption c = n == null ? null : n.getContraption();
			if (c == null || c.getBlocks() == null || crane == null && !n.getBoundingBox().intersects(box)) {
				continue;
			}
			for (BlockPos local : c.getBlocks().keySet()) {
				if (samples++ >= CraneLiftOps.CONTACT_SAMPLES) {
					break;
				}
				Vec3 p = n.toGlobalVector(VecHelper.getCenterOf(local), 1.0F);
				if (crane != null) {
					p = VsPhysics.pointToWorld(crane, p, false);
				}
				if (p == null || !box.contains(p) || !WorldShipRayClip.hasCollisionVoxel(level, p, craftId)) {
					continue;
				}
				inside++;
				Vec3 away = com.subtract(p);
				if (away.lengthSqr() > 1.0E-6) {
					sum = sum.add(away.normalize());
				}
			}
		}
		CraneLoadRegistry.contact(craftId, inside == 0 || sum.lengthSqr() < 1.0E-9 ? null
				: new CraneLoadContact(wv(sum.normalize()), inside, craneId, now));
	}

	/** Withdraw everything this crane published (disassembly, base broken) and forget it. */
	public void release() {
		for (Map.Entry<UUID, Set<Long>> e : published.entrySet()) {
			for (long craft : e.getValue()) {
				CraneLoadRegistry.withdraw(craft, e.getKey());
			}
		}
		published.clear();
		lastHook.clear();
		lastHookWorld.clear();
		takingUp.clear();
	}

	/**
	 * Lowering with ropes on a craft that is resting (every rope slack by more than SLACK): stop paying out
	 * (CraneLiftOps.loadResting with the base's ropes).
	 */
	public static boolean loadResting(Level level, BlockPos basePos, Entity hook, List<CraneRopeLeg> legs) {
		if (legs.isEmpty()) {
			return false;
		}
		Vec3 h = CraneRopeOps.hookWorld(level, basePos, hook);
		if (h == null) {
			return false;
		}
		for (CraneRopeLeg leg : legs) {
			Object craft = VsPhysics.shipAt(level, BlockPos.containing(leg.attach));
			Vec3 w = craft == null ? null : VsPhysics.pointToWorld(craft, leg.attach, false);
			if (w == null || h.distanceTo(w) >= leg.length - CraneLiftOps.SLACK) {
				return false;
			}
		}
		return true;
	}

	/** Mass (kg, VS inertia mass) hanging from this crane's hooks, each craft once, set-down loads not counted (LIFT-3). */
	public static double liftedMass(Level level, CraneBaseBlockEntity base) {
		if (level == null || level.isClientSide() || !base.assembled()) {
			return 0.0;
		}
		Set<Long> seen = new HashSet<>();
		double kg = 0.0;
		List<CraneRigPart> parts = base.parts();
		for (int i = 0; i < parts.size(); i++) {
			List<CraneRopeLeg> legs = base.ropes(i);
			CranePartEntity hook = base.boundPart(i);
			if (parts.get(i).kind != CraneRigLayout.HOIST || legs.isEmpty() || hook == null
					|| loadResting(level, base.getBlockPos(), hook, legs)) {
				continue;
			}
			for (CraneRopeLeg leg : legs) {
				Object craft = seen.add(leg.shipId) ? VsPhysics.loadedShipById(level, leg.shipId) : null;
				if (craft != null) {
					kg += VsPhysics.inertiaMass(craft);
				}
			}
		}
		return kg;
	}

	private static String f(double x) {
		return String.format(Locale.ROOT, "%.3f", x);
	}

	private static String v(@Nullable Vec3 p) {
		return p == null ? "null" : String.format(Locale.ROOT, "(%.2f %.2f %.2f)", p.x, p.y, p.z);
	}

	private static WheelVec wv(Vec3 v) {
		return new WheelVec(v.x, v.y, v.z);
	}
}
