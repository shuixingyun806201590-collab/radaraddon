package com.yourname.radaraddon.crane;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.foundation.utility.VecHelper;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestControl;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * LIFT-2, main thread (server, every tick of a running primary turret): for each hook holding VS craft, publish the
 * hook point (crane frame) and its velocity with every rope to CraneLoadRegistry, make sure the craft carries a
 * {@link VsCraneLoadInducer} (it pulls) and a crane ship a {@link VsDeckInducer} (it takes the reaction and publishes
 * the snapshot the inducer needs), keep both awake (QoS auto freeze), and sample pseudo-contact: the crane's own
 * Create blocks that sit inside a lifted craft (VS does not collide them) push it out instead of letting two bodies jam
 * together. A hook that lets go withdraws its links; a crane that stops ticking goes stale in 250 ms. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CraneLiftOps {

	/** Most crane blocks sampled per lifted craft per tick (pseudo-contact). */
	public static final int CONTACT_SAMPLES = 768;
	/** A rope this much shorter than its length counts as slack (blocks). */
	public static final double SLACK = 0.3;
	/** Shortest a sling is taken up to (blocks). */
	public static final double MIN_SLING = 0.5;
	/** While slings are being taken up, the turret packet goes out this often (ticks), and once when it stops. */
	public static final long TAKE_UP_SYNC = 4L;

	/** Probe (user 11-03: "你打了探针没有"): one [crane-probe] log line per hook holding a craft this often (ticks). */
	public static final long PROBE_TICKS = 40L;
	private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

	private static final Map<Entity, Vec3> LAST_HOOK = new WeakHashMap<>();
	private static final Map<Entity, Vec3> LAST_HOOK_WORLD = new WeakHashMap<>();
	private static final Map<Entity, Set<Long>> PUBLISHED = new WeakHashMap<>();
	private static final Map<Entity, Boolean> TAKING_UP = new WeakHashMap<>();

	private CraneLiftOps() {}

	public static void tick(OrdinanceTelBlockEntity tel) {
		Level level = tel.getLevel();
		AbstractContraptionEntity root = tel.getMovedContraption();
		if (level == null || level.isClientSide() || root == null) {
			return;
		}
		try {
			Object crane = VsPhysics.shipAt(level, tel.getBlockPos());
			long craneId = crane == null ? 0L : VsPhysics.shipId(crane);
			long now = System.nanoTime();
			Set<Long> crafts = new HashSet<>();
			boolean sync = false;
			for (AbstractContraptionEntity hook : OrdinanceTelNestOps.hookLevels(root)) {
				boolean taking = takeUp(level, OrdinanceTelNestOps.controlOf(hook));
				Boolean was = taking ? TAKING_UP.put(hook, Boolean.TRUE) : TAKING_UP.remove(hook);
				sync |= taking ? level.getGameTime() % TAKE_UP_SYNC == 0L : was != null;
				publishHook(level, hook, crane, craneId, now, crafts);
			}
			if (sync) {
				tel.sendData();
			}
			for (long id : crafts) {
				contact(level, root, crane, craneId, id, now);
			}
		} catch (Throwable t) {
			OrdinanceTelNestOps.warnLift(t);
		}
	}

	/**
	 * Hauling in with the hook already fully up (user 11-03: the slings "绷不直" and nothing lifts while the hook sits at
	 * the boom head): the haul goes on into the slings - every sling on the hook shortens at the hoist's speed, down to
	 * {@link #MIN_SLING}; the rope physics then lifts the craft. Server. True while it shortened something.
	 */
	static boolean takeUp(Level level, @Nullable OrdinanceTelNestControl ctrl) {
		if (ctrl == null || ctrl.ropes().isEmpty() || !ctrl.hauling(level.getGameTime())
				|| ctrl.angle() > ctrl.min() + 1.0E-3F) {
			return false;
		}
		double step = TelescopicBoomMath.clampSlew(ctrl.slew()) / 20.0;
		boolean changed = false;
		List<CraneRopeLeg> legs = ctrl.ropes();
		for (int i = 0; i < legs.size(); i++) {
			CraneRopeLeg leg = legs.get(i);
			double next = Math.max(MIN_SLING, leg.length - step);
			if (next < leg.length - 1.0E-9) {
				legs.set(i, new CraneRopeLeg(leg.attach, next, leg.shipId));
				changed = true;
			}
		}
		return changed;
	}

	private static void publishHook(Level level, AbstractContraptionEntity hook, @Nullable Object crane, long craneId, long now,
			Set<Long> crafts) {
		OrdinanceTelNestControl ctrl = OrdinanceTelNestOps.controlOf(hook);
		Set<Long> before = PUBLISHED.computeIfAbsent(hook, k -> new HashSet<>());
		Set<Long> now_ = new HashSet<>();
		Vec3 p = hook.toGlobalVector(VecHelper.getCenterOf(BlockPos.ZERO).add(0.0, -CraneRopeOps.HOOK_EYE_DOWN, 0.0), 1.0F);
		Vec3 last = LAST_HOOK.put(hook, p);
		Vec3 vel = last == null ? Vec3.ZERO : p.subtract(last).scale(20.0);
		// the same point in the world (the crane's ship may not be in the physics step: then this is what pulls)
		Vec3 pw = crane == null ? p : VsPhysics.pointToWorld(crane, p, false);
		Vec3 lastW = pw == null ? null : LAST_HOOK_WORLD.put(hook, pw);
		Vec3 velW = pw == null || lastW == null ? Vec3.ZERO : pw.subtract(lastW).scale(20.0);
		Map<Long, List<CraneRopeLeg>> byCraft = new HashMap<>();
		if (ctrl != null) {
			for (CraneRopeLeg leg : ctrl.ropes()) {
				byCraft.computeIfAbsent(leg.shipId, k -> new ArrayList<>()).add(leg);
			}
		}
		for (Map.Entry<Long, List<CraneRopeLeg>> e : byCraft.entrySet()) {
			long id = e.getKey();
			List<CraneRopeLeg> legs = e.getValue();
			Object craft = VsPhysics.shipAt(level, BlockPos.containing(legs.get(0).attach));
			if (craft == null || VsPhysics.shipId(craft) != id || id == craneId) {
				// unloaded (keeps its ropes) or not a valid load
				if ((level.getGameTime() + hook.getId()) % PROBE_TICKS == 0L) {
					LOG.info("[crane-probe] hook {} craft {} skipped: found {} (id {}) at {}, crane ship {}", hook.getId(), id,
							craft != null, craft == null ? 0L : VsPhysics.shipId(craft), v(legs.get(0).attach), craneId);
				}
				continue;
			}
			WheelVec[] at = new WheelVec[legs.size()];
			double[] len = new double[legs.size()];
			for (int i = 0; i < legs.size(); i++) {
				at[i] = wv(legs.get(i).attach);
				len[i] = legs.get(i).length;
			}
			CraneLoadRegistry.publish(id, hook.getUUID(), new CraneLoadLink(craneId, wv(p), wv(vel), pw == null ? null : wv(pw),
					wv(velW), at, len, now));
			boolean inducer = VsCraneLoadInducer.getOrCreate(craft) != null;
			probe(level, hook, ctrl, crane, craneId, craft, id, legs, p, inducer, now);
			if (crane != null) {
				VsDeckInducer.getOrCreate(crane);
			}
			// every tick: cheap unless QoS froze it (then thawed at once); a manual / invalid freeze is left alone. The
			// crane's own ship is left as it is: parked / frozen it is a fixed base (the world hook point pulls then)
			VsPhysics.wake(craft);
			now_.add(id);
			crafts.add(id);
		}
		for (long gone : before) {
			if (!now_.contains(gone)) {
				CraneLoadRegistry.withdraw(gone, hook.getUUID());
			}
		}
		before.clear();
		before.addAll(now_);
	}

	/**
	 * Probe line: what the main thread sees (rope lengths against the real distances, the craft's mass, freeze state)
	 * next to what the craft's inducer last computed on the physics thread (fresh links, crane snapshot, stretch, pull,
	 * cap, applied force against the weight). Read-only.
	 */
	private static void probe(Level level, AbstractContraptionEntity hook, @Nullable OrdinanceTelNestControl ctrl,
			@Nullable Object crane, long craneId, Object craft, long id, List<CraneRopeLeg> legs, Vec3 hookFrame,
			boolean inducer, long now) {
		long gt = level.getGameTime();
		if ((gt + hook.getId()) % PROBE_TICKS != 0L) {
			return;
		}
		Vec3 hookW = crane == null ? hookFrame : VsPhysics.pointToWorld(crane, hookFrame, false);
		StringBuilder sb = new StringBuilder("[crane-probe] hook ").append(hook.getId()).append(" at ").append(v(hookW))
				.append(" craneShip ").append(craneId).append(" craft ").append(id).append(" craftPos ")
				.append(v(VsPhysics.worldPos(craft))).append(" mass(main) ").append(f(VsPhysics.inertiaMass(craft)))
				.append(" frozen ").append(ShipQosManager.isFrozen(id)).append(" inducer ").append(inducer);
		if (ctrl != null) {
			sb.append(" hoistLen ").append(f(ctrl.angle())).append(" min ").append(f(ctrl.min())).append(" hauling ")
					.append(ctrl.hauling(gt));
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
					.append(" noSnapshot ").append((long) d[CraneLoadStep.D_NO_SNAPSHOT]).append(" taut ")
					.append((long) d[CraneLoadStep.D_TAUT]).append(" maxStretch ").append(f(d[CraneLoadStep.D_MAX_STRETCH]))
					.append(" mass ").append(f(d[CraneLoadStep.D_MASS])).append(" mEff ").append(f(d[CraneLoadStep.D_MEFF]))
					.append(" pull ").append(f(d[CraneLoadStep.D_PULL])).append(" scale ").append(f(d[CraneLoadStep.D_SCALE]))
					.append(" F ").append(f(d[CraneLoadRegistry.P_FORCE])).append(" Fy ").append(f(d[CraneLoadRegistry.P_FY]))
					.append(" weight ").append(f(d[CraneLoadStep.D_MASS] * CraneRopeMath.G))
					.append(" contact ").append(f(d[CraneLoadStep.D_CONTACT])).append(" vy ").append(f(d[CraneLoadStep.D_VY]))
					.append(" physHook ").append(v(new Vec3(d[CraneLoadStep.D_HOOK], d[CraneLoadStep.D_HOOK + 1], d[CraneLoadStep.D_HOOK + 2])))
					.append(" physAttach ").append(v(new Vec3(d[CraneLoadStep.D_AT], d[CraneLoadStep.D_AT + 1], d[CraneLoadStep.D_AT + 2])));
		}
		LOG.info(sb.toString());
	}

	private static String f(double x) {
		return String.format(java.util.Locale.ROOT, "%.3f", x);
	}

	private static String v(@Nullable Vec3 p) {
		return p == null ? "null" : String.format(java.util.Locale.ROOT, "(%.2f %.2f %.2f)", p.x, p.y, p.z);
	}

	/**
	 * Pseudo-contact: the crane's Create blocks (every level) whose centres lie inside the lifted craft's voxels; the
	 * push points from them to the craft's centre of mass. Bounded samples; reads only.
	 */
	private static void contact(Level level, AbstractContraptionEntity root, @Nullable Object crane, long craneId, long craftId,
			long now) {
		Object craft = VsPhysics.loadedShipById(level, craftId);
		AABB box = craft == null ? null : VsPhysics.worldBounds(craft);
		Vec3 com = craft == null ? null : VsPhysics.worldPos(craft);
		if (box == null || com == null) {
			return;
		}
		box = box.inflate(0.25);
		List<AbstractContraptionEntity> levels = new ArrayList<>();
		levels.add(root);
		levels.addAll(OrdinanceTelNestOps.tree(root));
		int inside = 0, samples = 0;
		Vec3 sum = Vec3.ZERO;
		for (AbstractContraptionEntity n : levels) {
			Contraption c = n.getContraption();
			if (c == null || c.getBlocks() == null) {
				continue;
			}
			for (BlockPos local : c.getBlocks().keySet()) {
				if (samples++ >= CONTACT_SAMPLES) {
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

	/**
	 * Lowering with ropes on a craft that is resting (every rope slack by more than {@link #SLACK}): stop paying out, so
	 * the hook does not pile onto the craft it has just set down. Server.
	 */
	public static boolean loadResting(Level level, BlockPos telPos, Entity hook, OrdinanceTelNestControl ctrl) {
		if (ctrl.ropes().isEmpty()) {
			return false;
		}
		Vec3 h = CraneRopeOps.hookWorld(level, telPos, hook);
		if (h == null) {
			return false;
		}
		for (CraneRopeLeg leg : ctrl.ropes()) {
			Object craft = VsPhysics.shipAt(level, BlockPos.containing(leg.attach));
			Vec3 w = craft == null ? null : VsPhysics.pointToWorld(craft, leg.attach, false);
			if (w == null || h.distanceTo(w) >= leg.length - SLACK) {
				return false;
			}
		}
		return true;
	}

	/**
	 * LIFT-3: mass (kg, real VS inertia mass) hanging from the turret's hooks - every craft with a rope on a hook whose
	 * load is not set down, each counted once. Server.
	 */
	public static double liftedMass(Level level, OrdinanceTelBlockEntity tel) {
		AbstractContraptionEntity root = tel.getMovedContraption();
		if (level == null || level.isClientSide() || root == null) {
			return 0.0;
		}
		Set<Long> seen = new HashSet<>();
		double kg = 0.0;
		for (AbstractContraptionEntity hook : OrdinanceTelNestOps.hookLevels(root)) {
			OrdinanceTelNestControl ctrl = OrdinanceTelNestOps.controlOf(hook);
			if (ctrl == null || ctrl.ropes().isEmpty() || loadResting(level, tel.getBlockPos(), hook, ctrl)) {
				continue;
			}
			for (CraneRopeLeg leg : ctrl.ropes()) {
				Object craft = seen.add(leg.shipId) ? VsPhysics.loadedShipById(level, leg.shipId) : null;
				if (craft != null) {
					kg += VsPhysics.inertiaMass(craft);
				}
			}
		}
		return kg;
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		CraneLoadRegistry.clear();
		LAST_HOOK.clear();
		LAST_HOOK_WORLD.clear();
		PUBLISHED.clear();
		TAKING_UP.clear();
	}

	private static WheelVec wv(Vec3 v) {
		return new WheelVec(v.x, v.y, v.z);
	}
}
