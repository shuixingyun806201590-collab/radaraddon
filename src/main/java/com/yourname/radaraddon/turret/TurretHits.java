package com.yourname.radaraddon.turret;

import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesProvider;
import rbasamoyai.createbigcannons.config.CBCCfgMunitions;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;
import rbasamoyai.createbigcannons.network.ClientboundPlayBlockHitEffectPacket;

/**
 * PL-023 P1 (user 11-18: "让他真的像 vs 结构一样能被 cbc 的炮弹按方块摧毁"): CBC rounds hit the blocks of an active turret one
 * by one. A turret's blocks are a Create structure, not world blocks, so CBC's block ray ({@code Level.clip}) passes
 * through them. CBC calls {@code onClip(ctx, start, end)} for every flight segment up to the next world / ship block
 * ({@code MixinAbstractCannonProjectileTurretBlocks} reflects into {@link #tryClip}); here the segment is taken into each
 * active turret's own grid (world → shipyard → part local, the part's current pose - the one its collision uses), walked
 * cell by cell ({@link TurretRay}) against the blocks' collision shapes, and every block met, nearest first, takes the
 * hit by CBC's own arithmetic and CBC's own armour numbers ({@link TurretPen}): pierced → the block is gone from the
 * turret and the round flies on with what is left of it; not pierced → the round stops there.
 * <p>
 * Only rounds whose class settles block hits with CBC's own big-cannon / autocannon code are handled ({@link #kindOf});
 * after the block is settled the round's own {@code onImpact} runs, as in CBC, so fuzes detonate as on a hull.
 * P1 limits (PL-023 P4): a bounce off a turret block ends the round (CBC would send it on a new course); no
 * over-penetration blast; an explosion does not break turret blocks. CBC's own rounds are never moved or pinned
 * (TK-018 #13): only their mass and "last penetrated" state change, as CBC changes them. Server thread. Top-level class.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class TurretHits {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
	private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
	/** Server: the rings with an active turret (weak; a ring tracks itself every tick while active). */
	private static final Map<TurretRingBlockEntity, Boolean> ACTIVE = Collections.synchronizedMap(new WeakHashMap<>());
	/** Most cells walked per turret per segment (a round flies at most a few tens of blocks a tick). */
	static final int MAX_CELLS = 256;

	/** Review B2: how a round class is settled (by where its calculateBlockPenetration is declared), found once per class. */
	public static final int KIND_NONE = 0, KIND_BIG = 1, KIND_AUTO = 2;
	private static final Map<Class<?>, Integer> KINDS = new ConcurrentHashMap<>();
	private static boolean resolved;
	@Nullable
	private static Method ballistics, forces, onImpact;
	@Nullable
	private static Field lastPenetrated, penetrationTime;

	private TurretHits() {}

	static void track(TurretRingBlockEntity ring) {
		ACTIVE.put(ring, Boolean.TRUE);
	}

	/** CREW-P3T: the rings tracked as active now (a copy; the caller filters by level, ship and state). */
	static java.util.List<TurretRingBlockEntity> activeRings() {
		synchronized (ACTIVE) {
			return new ArrayList<>(ACTIVE.keySet());
		}
	}

	static void forget(TurretRingBlockEntity ring) {
		ACTIVE.remove(ring);
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		ACTIVE.clear();
		TurretFrames.clearServer();
	}

	/**
	 * CBC's onClip for one flight segment (world coordinates). True: the round ends here (CBC removes it). {@code ctx} is
	 * CBC's ProjectileContext (an Object so the mixin needs no radaraddon type).
	 */
	public static boolean tryClip(Entity projectile, Object ctx, Vec3 start, Vec3 end) {
		if (!(projectile instanceof AbstractCannonProjectile round) || !(projectile.level() instanceof ServerLevel level)
				|| !(ctx instanceof ProjectileContext pc) || ACTIVE.isEmpty() || start == null || end == null) {
			return false;
		}
		// Review B2: only rounds that settle block hits with CBC's own big-cannon / autocannon arithmetic. A round whose
		// class settles them its own way (our landing pod, nuke shell, grapple hook, naval AP ...) passes through the turret
		// as before P1 and meets the hull by its own rules (PL-023 P4).
		int kind = KINDS.computeIfAbsent(round.getClass(), TurretHits::kindOf);
		if (kind == KIND_NONE) {
			return false;
		}
		List<TurretRingBlockEntity> rings;
		synchronized (ACTIVE) {
			rings = new ArrayList<>(ACTIVE.keySet());
		}
		List<TurretHit> hits = new ArrayList<>();
		for (TurretRingBlockEntity ring : rings) {
			if (ring == null || ring.isRemoved() || !ring.active() || ring.getLevel() != level) {
				continue;
			}
			try {
				if (kind == KIND_AUTO) {
					markRing(level, ring, start, end);
				}
				collect(level, ring, start, end, hits);
			} catch (RuntimeException e) {
				warnOnce("collect", e);
			}
		}
		if (hits.isEmpty()) {
			return false;
		}
		hits.sort(Comparator.comparingDouble(h -> h.t));
		try {
			for (TurretHit h : hits) {
				if (strike(level, round, pc, h, kind == KIND_AUTO)) {
					return true;
				}
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			warnOnce("strike", e);
		}
		return false;
	}

	/**
	 * Review M8: CBC's autocannon rounds break a block through their partial-damage table and never call the block's
	 * onProjectileHit, so the ring would not know it was shot away. A round whose segment of this tick meets the ring's
	 * own cell marks it; the mark is good for this tick only (the ring cooks off only when it is removed in it).
	 */
	private static void markRing(ServerLevel level, TurretRingBlockEntity ring, Vec3 start, Vec3 end) {
		Object ship = VsPhysics.shipAt(level, ring.getBlockPos());
		Vec3 a = start, b = end;
		if (ship != null) {
			a = VsPhysics.pointToLocal(ship, start, false);
			b = VsPhysics.pointToLocal(ship, end, false);
			if (a == null || b == null) {
				return;
			}
		}
		net.minecraft.world.phys.AABB cell = new net.minecraft.world.phys.AABB(ring.getBlockPos()).inflate(0.05);
		if (cell.contains(a) || cell.contains(b) || cell.clip(a, b).isPresent()) {
			ring.markHit();
		}
	}

	/** Where {@code c}'s calculateBlockPenetration is declared: CBC's big-cannon base, its autocannon base, or elsewhere. */
	public static int kindOf(Class<?> c) {
		for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
			try {
				k.getDeclaredMethod("calculateBlockPenetration", ProjectileContext.class, BlockState.class, BlockHitResult.class);
			} catch (NoSuchMethodException e) {
				continue;
			} catch (RuntimeException | LinkageError e) {
				return KIND_NONE;
			}
			return k == AbstractBigCannonProjectile.class ? KIND_BIG : k == AbstractAutocannonProjectile.class ? KIND_AUTO : KIND_NONE;
		}
		return KIND_NONE;
	}

	/** Memory-only rounds use the same rotating collision shapes as entity projectiles. */
	public static TurretHit first(ServerLevel level, Vec3 start, Vec3 end) {
		return first(level, start, end, 0);
	}

	public static TurretHit first(ServerLevel level, Vec3 start, Vec3 end, long skipShip) {
		if (ACTIVE.isEmpty()) return null;
		List<TurretHit> hits = new ArrayList<>();
		for (TurretRingBlockEntity ring : activeRings()) {
			if (ring != null && !ring.isRemoved() && ring.active() && ring.getLevel() == level) {
				if (skipShip > 0 && VsPhysics.shipId(VsPhysics.shipAt(level, ring.getBlockPos())) == skipShip) continue;
				collect(level, ring, start, end, hits);
			}
		}
		TurretHit best = null;
		for (TurretHit hit : hits) if (best == null || hit.t < best.t) best = hit;
		return best;
	}

	/** Every solid block of {@code ring}'s turret the segment meets, with where and on which face. */
	private static void collect(ServerLevel level, TurretRingBlockEntity ring, Vec3 start, Vec3 end, List<TurretHit> out) {
		// the part lives where its ring is: in the world, or in a ship's shipyard (then the segment goes there first)
		Object ship = VsPhysics.shipAt(level, ring.getBlockPos());
		Vec3 a = start, b = end;
		if (ship != null) {
			a = VsPhysics.pointToLocal(ship, start, false);
			b = VsPhysics.pointToLocal(ship, end, false);
			if (a == null || b == null) {
				return;
			}
		}
		collectPart(ring, ring.part(), ship, a, b, out);
		for (PitchGroup group : ring.groups()) collectPart(ring, group.child(), ship, a, b, out);
	}

	private static void collectPart(TurretRingBlockEntity ring, CranePartEntity part, Object ship, Vec3 a, Vec3 b, List<TurretHit> out) {
		if (part == null || !part.isAlive() || part.getContraption() == null) return;
		Contraption c = part.getContraption();
		if (!part.getBoundingBox().inflate(1.0).contains(a) && part.getBoundingBox().inflate(1.0).clip(a, b).isEmpty()) {
			return;
		}
		Vec3 la = part.toLocalVector(a, 1.0F), lb = part.toLocalVector(b, 1.0F);
		double len = la.distanceTo(lb);
		if (!(len > 1.0e-6)) {
			return;
		}
		Map<BlockPos, StructureBlockInfo> blocks = c.getBlocks();
		for (double[] cell : TurretRay.cells(la.x, la.y, la.z, lb.x, lb.y, lb.z, MAX_CELLS)) {
			BlockPos pos = new BlockPos((int) cell[0], (int) cell[1], (int) cell[2]);
			StructureBlockInfo info = blocks.get(pos);
			if (info == null || info.state().isAir()) {
				continue;
			}
			VoxelShape shape = info.state().getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
			if (shape.isEmpty()) {
				continue;
			}
			BlockHitResult hit = shape.clip(la, lb, pos);
			if (hit == null) {
				continue;
			}
			Direction face = hit.getDirection();
			Vec3 normal = part.applyRotation(new Vec3(face.getStepX(), face.getStepY(), face.getStepZ()), 1.0F);
			Vec3 point = part.toGlobalVector(hit.getLocation(), 1.0F);
			if (ship != null) {
				normal = VsPhysics.directionToWorld(ship, normal, false);
				point = VsPhysics.pointToWorld(ship, point, false);
				if (normal == null || point == null) {
					continue;
				}
			}
			// a ship's transform may carry a scale: the incidence wants a unit normal (review L2)
			if (!(normal.lengthSqr() > 1.0e-12)) {
				continue;
			}
			normal = normal.normalize();
			out.add(new TurretHit(ring, part, ship, pos, info.state(), hit.getLocation().distanceTo(la) / len, point, normal));
		}
	}

	/** One block takes the round. True: the round ends here. */
	private static boolean strike(ServerLevel level, AbstractCannonProjectile round, ProjectileContext pc, TurretHit h, boolean auto)
			throws ReflectiveOperationException {
		// the block may have been shot away by an earlier hit of this same segment list
		StructureBlockInfo now = h.part.getContraption().getBlocks().get(h.cell);
		if (now == null || now.state().isAir()) {
			return false;
		}
		resolve();
		if (ballistics == null || lastPenetrated == null || penetrationTime == null) {
			return false;
		}
		BlockState state = now.state();
		BallisticPropertiesComponent bp = (BallisticPropertiesComponent) ballistics.invoke(round);
		Vec3 vel = round.getDeltaMovement();
		if (forces != null) {
			vel = vel.add((Vec3) forces.invoke(round, round.position(), vel));
		}
		double velMag = vel.length();
		if (!(velMag > 1.0e-6)) {
			return false;
		}
		double incidence = Math.max(0.0, vel.normalize().dot(h.normal.reverse()));
		// the armour tables take a position (providers that read a block entity); the hit point's cell stands in - never
		// one that is not loaded (review L1: such providers then read their defaults, see TK-022)
		BlockPos at = BlockPos.containing(h.world);
		if (!level.isLoaded(at)) {
			at = round.blockPosition();
		}
		BlockArmorPropertiesProvider armor = BlockArmorPropertiesHandler.getProperties(state);
		double toughness = armor.toughness(level, state, at, true), hardness = armor.hardness(level, state, at, true);
		boolean unbreakable = pc.griefState() == CBCCfgMunitions.GriefState.NO_DAMAGE || state.getBlock().defaultDestroyTime() < 0.0F;
		BlockState last = (BlockState) lastPenetrated.get(round);
		// CBC: a big round's canHitSurface() also wants penetrationTime == 0; an autocannon round only the last block
		boolean surface = (last == null || last.isAir()) && (auto || penetrationTime.getInt(round) == 0);
		double minVel = CBCConfigs.SERVER.munitions.minVelocityForPenetrationBonus.getF();
		double bonusScale = CBCConfigs.SERVER.munitions.penetrationBonusScale.getF();
		double baseBounce = CBCConfigs.SERVER.munitions.baseProjectileBounceChance.getF();
		boolean canBounce = CBCConfigs.SERVER.munitions.projectilesCanBounce.get();
		double roll = level.getRandom().nextDouble();
		TurretPenResult r = auto
				? TurretPen.auto(round.getProjectileMass(), velMag, incidence, minVel, bonusScale, hardness, bp.penetration(), bp.toughness(),
						bp.deflection(), baseBounce, surface, canBounce, unbreakable, roll)
				: TurretPen.big(round.getProjectileMass(), velMag, incidence, minVel, bonusScale, toughness, hardness, bp.penetration(),
						bp.toughness(), bp.deflection(), baseBounce, surface, canBounce, unbreakable, roll);
		boolean bounced = r.outcome == TurretPen.BOUNCE;
		Vec3 fx = bounced ? vel.subtract(h.normal.scale(h.normal.dot(vel) * 1.7)) : vel.reverse();
		for (BlockState shown : armor.containedBlockStates(level, state, at, true)) {
			pc.addPlayedEffect(new ClientboundPlayBlockHitEffectPacket(shown, round.getType(), bounced, true, h.world.x, h.world.y, h.world.z,
					(float) fx.x, (float) fx.y, (float) fx.z));
		}
		boolean broken = r.blockBroken;
		if (auto && r.partialDamage > 0) {
			broken = TurretPen.partialDestroys(h.ring.addPartial(h.cell, r.partialDamage), toughness);
		}
		if (!auto) {
			round.setProjectileMass((float) r.mass);
		}
		if (broken) {
			h.ring.breakBlock(h.part, h.cell, h.world, !auto, level.getRandom().nextDouble());
			SoundType sound = state.getSoundType();
			level.playSound(null, h.world.x, h.world.y, h.world.z, sound.getBreakSound(), SoundSource.BLOCKS, sound.getVolume(), sound.getPitch());
		}
		// Review B2: the round's own impact, in CBC's order (after the block and the mass are settled): this is where a
		// fuze decides to detonate (FuzedBigCannonProjectile.onImpact) - without it a shell would just vanish on the turret
		boolean shatter = r.shatter;
		if (onImpact != null) {
			AbstractCannonProjectile.ImpactResult.KinematicOutcome outcome = r.outcome == TurretPen.BOUNCE
					? AbstractCannonProjectile.ImpactResult.KinematicOutcome.BOUNCE
					: r.outcome == TurretPen.PENETRATE ? AbstractCannonProjectile.ImpactResult.KinematicOutcome.PENETRATE
							: AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP;
			BlockHitResult hit = new BlockHitResult(h.world, Direction.getNearest(h.normal.x, h.normal.y, h.normal.z), at, false);
			boolean detonated = Boolean.TRUE.equals(onImpact.invoke(round, hit, new AbstractCannonProjectile.ImpactResult(outcome, shatter), pc));
			if (!auto) {
				shatter |= detonated;   // CBC: big rounds take onImpact's word; autocannon rounds ignore it
			}
		}
		if (r.outcome == TurretPen.PENETRATE) {
			lastPenetrated.set(round, state);
			penetrationTime.setInt(round, 2);
			// CBC removes a round that shatters (or detonates) on the block it pierces
			return shatter;
		}
		if (r.outcome == TurretPen.STOP && !broken) {
			SoundType sound = state.getSoundType();
			level.playSound(null, h.world.x, h.world.y, h.world.z, sound.getHitSound(), SoundSource.BLOCKS, sound.getVolume(), sound.getPitch());
		}
		// stopped, or bounced (P1: a bounce off the turret ends the round)
		return true;
	}

	/** CBC's protected members, once (CBC 5.8.2 names; a miss leaves turret blocks unhittable and is logged). */
	private static void resolve() {
		if (resolved) {
			return;
		}
		resolved = true;
		try {
			ballistics = AbstractCannonProjectile.class.getDeclaredMethod("getBallisticProperties");
			ballistics.setAccessible(true);
			lastPenetrated = AbstractCannonProjectile.class.getDeclaredField("lastPenetratedBlock");
			lastPenetrated.setAccessible(true);
			penetrationTime = AbstractCannonProjectile.class.getDeclaredField("penetrationTime");
			penetrationTime.setAccessible(true);
		} catch (ReflectiveOperationException | RuntimeException e) {
			warnOnce("resolve", e);
			ballistics = null;
		}
		try {
			onImpact = AbstractCannonProjectile.class.getDeclaredMethod("onImpact", net.minecraft.world.phys.HitResult.class,
					AbstractCannonProjectile.ImpactResult.class, ProjectileContext.class);
			onImpact.setAccessible(true);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// without it fuzed shells do not detonate on a turret block: logged, plain rounds still work
			warnOnce("onImpact", e);
			onImpact = null;
		}
		try {
			forces = AbstractCannonProjectile.class.getDeclaredMethod("getForces", Vec3.class, Vec3.class);
			forces.setAccessible(true);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// without it the round's velocity this tick lacks gravity / drag: a small error, hits still work
			warnOnce("getForces", e);
			forces = null;
		}
	}

	static void warnOnce(String where, Throwable t) {
		if (WARNED.add(where + ":" + t.getClass().getName())) {
			LOG.warn("[turret] hit {} failed", where, t);
		}
	}
}
