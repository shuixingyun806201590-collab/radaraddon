package com.yourname.radaraddon.grapple;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * GRP-1 cannon side of the grapple (server main thread, card 3.2): {@link #bind} when CBC fires a hook (from
 * {@code NavalCbcBridge.onProjectileShot}, before the hook enters the world), {@link #anchor} when the hook strikes
 * (the rope is made then, from the shot's cannon and the struck face), misses and lost hooks. One cannon, one rope:
 * firing again lets go of the old rope and forgets an old hook still in flight. A shot from anything that is not a
 * grapple cannon (a naval gun that took a hook) is discarded at once. Top-level class.
 */
public final class GrappleCannons {
	private GrappleCannons() {}

	/** Muzzle speed of every hook (blocks / tick): range from the hook itself (added_charge_power only sizes the bang). */
	public static final float MUZZLE_SPEED = 20.0F;
	/** A hook farther than this from its muzzle is a miss (user: range 500 m). */
	public static final double MISS_RANGE = 500.0;
	/** Players within this of the cannon get its one-line notices. */
	private static final double TELL_RANGE = 32.0;

	private static final Map<UUID, GrappleShot> SHOTS = new HashMap<>();

	/** Only the hook goes into a grapple barrel (CBC's loaders are let through by the block entity). */
	public static boolean loadable(@Nullable BlockState state) {
		return state != null && state.getBlock() instanceof GrappleHookBlock;
	}

	public static boolean isGrappleBlock(@Nullable Block block) {
		return block instanceof GrappleBarrelBlock || block instanceof GrappleBreechBlock;
	}

	public static boolean isHook(@Nullable Block block) {
		return block instanceof GrappleHookBlock;
	}

	/** CBC fired {@code hook} from {@code cannon}: remember the cannon for the rope, or discard the hook. Never throws. */
	public static void bind(ServerLevel level, @Nullable PitchOrientedContraptionEntity poce, @Nullable MountedBigCannonContraption cannon,
			GrappleHookProjectile hook) {
		try {
			if (poce == null || cannon == null || !isGrappleCannon(cannon)) {
				refuse(level, hook, poce, "message.radaraddon.grapple.not_grapple");
				return;
			}
			// one cannon, one rope: this cannon's old rope and shot go first, so a cannon at the limit can still fire again
			// (B-a review r1, low 1)
			UUID cannonId = poce.getUUID();
			GrappleTethers.releaseCannon(cannonId, "the cannon fired again");
			SHOTS.values().removeIf(s -> s.cannon().equals(cannonId));
			if (GrappleTethers.count() + SHOTS.size() >= TetherMath.MAX_TETHERS) {
				refuse(level, hook, poce, "message.radaraddon.grapple.limit");
				return;
			}
			Vec3 muzzleLocal = muzzleLocal(cannon);
			if (muzzleLocal == null) {
				refuse(level, hook, poce, "message.radaraddon.grapple.not_grapple");
				return;
			}
			Object ship = VsPhysics.shipAt(level, poce.blockPosition());                 // once per shot
			long shipId = ship == null ? 0L : VsPhysics.shipId(ship);
			Vec3 muzzle = poce.toGlobalVector(muzzleLocal, 1.0F);
			Vec3 launch = ship == null ? muzzle : VsPhysics.pointToWorld(ship, muzzle, false);
			if (launch == null) launch = hook.position();
			hook.markBound(launch);
			SHOTS.put(hook.getUUID(), new GrappleShot(cannonId, muzzleLocal, shipId, TetherMath.tmaxNewtons(power(cannon)), launch));
		} catch (RuntimeException e) {
			System.err.println("[RadarGrapple] binding a fired hook failed: " + e);
			e.printStackTrace();
			hook.discard();
		}
	}

	/**
	 * The hook struck {@code cell} on its {@code face}: make the rope from the hook's shot to the face centre (shipyard of
	 * the struck ship, or world) and anchor the hook there. False: no shot (unbound, or its cannon fired again), the
	 * cannon is gone, or the rope was refused - the caller discards the hook.
	 */
	public static boolean anchor(GrappleHookProjectile hook, ServerLevel level, BlockPos cell, Direction face) {
		GrappleShot shot = SHOTS.remove(hook.getUUID());
		if (shot == null) return false;
		Object ship = VsPhysics.shipAt(level, cell);                                       // once per hit
		long shipId = ship == null ? 0L : VsPhysics.shipId(ship);
		Vec3 point = Vec3.atCenterOf(cell).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
		Vec3 world = ship == null ? point : VsPhysics.pointToWorld(ship, point, false);
		Entity cannon = level.getEntity(shot.cannon());
		if (world == null || !(cannon instanceof PitchOrientedContraptionEntity poce) || !cannon.isAlive()) return false;
		Vec3 muzzle = poce.toGlobalVector(shot.muzzleLocal(), 1.0F);
		String[] why = new String[1];
		GrappleTether t = GrappleTethers.add(level, shot.cannonShip(), vec(muzzle), shipId, vec(point), shot.tmax(), "cannon", why);
		if (t == null) {
			tell(level, world, "message.radaraddon.grapple.refused", why[0]);
			return false;
		}
		t.attachCannon(shot.cannon(), shot.muzzleLocal(), hook.getUUID(), cell.immutable(), level);
		hook.setAnchor(shipId, point, world);
		return true;
	}

	/** Hooks bound and still flying (each holds one of the 64 until it anchors, misses or leaves the world). */
	public static int inFlight() {
		return SHOTS.size();
	}

	public static void miss(GrappleHookProjectile hook, String why) {
		SHOTS.remove(hook.getUUID());
	}

	private static boolean unboundLogged;

	public static void unbound(GrappleHookProjectile hook) {
		if (!unboundLogged) {
			unboundLogged = true;
			System.err.println("[RadarGrapple] a hook no grapple cannon fired was discarded (summoned, or the fire hook did not run)");
		}
	}

	/** The hook entity left the world (discarded, killed, unloaded): its shot and its rope go with it. */
	public static void hookGone(GrappleHookProjectile hook, Entity.RemovalReason reason) {
		SHOTS.remove(hook.getUUID());
		GrappleTethers.hookGone(hook.getUUID(), "hook " + reason.name().toLowerCase(java.util.Locale.ROOT));
	}

	static boolean isGrappleCannon(MountedBigCannonContraption cannon) {
		for (StructureTemplate.StructureBlockInfo info : cannon.getBlocks().values()) {
			if (info != null && isGrappleBlock(info.state().getBlock())) return true;
		}
		return false;
	}

	/** Pull level of the cannon's winch breech (default level when there is none). */
	static int power(MountedBigCannonContraption cannon) {
		for (StructureTemplate.StructureBlockInfo info : cannon.getBlocks().values()) {
			if (info != null && info.state().getBlock() instanceof GrappleBreechBlock && info.state().hasProperty(GrappleBreechBlock.POWER)) {
				return info.state().getValue(GrappleBreechBlock.POWER);
			}
		}
		return TetherMath.DEFAULT_POWER;
	}

	/** The muzzle in the contraption's frame: past the last bore block from {@code startPos} along the cannon's facing. */
	@Nullable
	static Vec3 muzzleLocal(MountedBigCannonContraption cannon) {
		Direction dir = cannon.initialOrientation();
		BlockPos p = cannon.getStartPos();
		if (dir == null || p == null) return null;
		BlockPos last = null;
		Map<BlockPos, StructureTemplate.StructureBlockInfo> blocks = cannon.getBlocks();
		for (int i = 0; i < 64 && blocks.containsKey(p); i++) {
			last = p;
			p = p.relative(dir);
		}
		if (last == null) return null;
		return Vec3.atCenterOf(last).add(dir.getStepX() * 0.5, dir.getStepY() * 0.5, dir.getStepZ() * 0.5);
	}

	private static void refuse(ServerLevel level, GrappleHookProjectile hook, @Nullable PitchOrientedContraptionEntity poce, String key) {
		tell(level, poce == null ? hook.position() : poce.position(), key, "");
		hook.discard();
	}

	static void tell(ServerLevel level, Vec3 at, String key, @Nullable String arg) {
		for (ServerPlayer p : level.players()) {
			if (p.position().distanceToSqr(at) <= TELL_RANGE * TELL_RANGE) p.displayClientMessage(Component.translatable(key, arg == null ? "" : arg), true);
		}
	}

	private static WheelVec vec(Vec3 v) {
		return new WheelVec(v.x, v.y, v.z);
	}

	static void clear() {
		SHOTS.clear();
	}
}
