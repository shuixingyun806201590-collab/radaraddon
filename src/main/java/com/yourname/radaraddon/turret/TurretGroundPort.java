package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.ai.ground.gun.GroundGunFrame;
import com.yourname.radaraddon.ai.ground.gun.GroundGunLoader;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretPort;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.slf4j.Logger;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * CREW-P3T part A: a turret ring and its trunnion gun as the ground gunnery's {@link GroundTurretPort}
 * ({@link TurretGunPort#groundPort}). Angles are the gunnery's ({@link GroundGunFrame}: ship-frame Minecraft yaw, pitch
 * up); the turret's own are the ring's yaw relative to the turret as built and the trunnion's elevation. What is read
 * back is the bore as CBC's entity really points (card review M2), never the servo's set value. Writes go in as the crew
 * ({@link TurretLease#CREW}). Loading is the ground gunnery's own ({@link GroundGunLoader}: a closed quick-firing
 * breech). Server thread. Top-level class.
 */
public final class TurretGroundPort implements GroundTurretPort {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
	private static final double BORE_PROBE = 4.0;
	private static boolean warned;
	private final ServerLevel level;
	private final Object ship;
	private final TurretRingBlockEntity ring;
	private final TurretTrunnionBlockEntity gun;

	TurretGroundPort(ServerLevel level, Object ship, TurretRingBlockEntity ring, TurretTrunnionBlockEntity gun) {
		this.level = level;
		this.ship = ship;
		this.ring = ring;
		this.gun = gun;
	}

	@Nullable
	private PitchOrientedContraptionEntity poce() {
		return gun.isRemoved() ? null : gun.gun();
	}

	@Nullable
	private MountedBigCannonContraption cannon() {
		PitchOrientedContraptionEntity p = poce();
		return p != null && p.getContraption() instanceof MountedBigCannonContraption c ? c : null;
	}

	@Override
	public boolean alive() {
		return !ring.isRemoved() && ring.getLevel() == level && ring.active() && gun.running() && cannon() != null
				&& VsPhysics.isShipInDimension(level, ship);
	}

	@Override
	public long gameTime() {
		return level.getGameTime();
	}

	@Override
	public double[] shipRotation() {
		Quaterniond q = VsPhysics.rotation(ship);
		return q == null ? new double[] {0.0, 0.0, 0.0, 1.0} : new double[] {q.x, q.y, q.z, q.w};
	}

	@Override
	public double[] shipOmega() {
		Vec3 w = VS2ReflectionHelper.getShipOmega(ship);
		return w == null ? new double[3] : new double[] {w.x, w.y, w.z};
	}

	@Override
	public double[] shipWorld() {
		Vec3 p = VsPhysics.worldPos(ship);
		return p == null ? null : new double[] {p.x, p.y, p.z};
	}

	@Override
	public double[] pointVelocity(double[] worldPoint) {
		Vec3 v = VsPhysics.pointVelocity(ship, new Vec3(worldPoint[0], worldPoint[1], worldPoint[2]));
		return v == null ? new double[3] : new double[] {v.x, v.y, v.z};
	}

	@Override
	public double[] trunnionWorld() {
		Vec3 yard = TurretGunPort.pivotYard(gun);
		Vec3 w = yard == null ? null : VsPhysics.pointToWorld(ship, yard, false);
		return w == null ? null : new double[] {w.x, w.y, w.z};
	}

	/** The bore in the ship frame (the shipyard's axes), measured from CBC's entity: what the gun will fire along. */
	@Nullable
	private double[] boreLocal() {
		PitchOrientedContraptionEntity p = poce();
		MountedBigCannonContraption c = cannon();
		Direction d = c == null ? null : c.initialOrientation();
		if (p == null || d == null) {
			return null;
		}
		Vec3 a = p.toGlobalVector(Vec3.atCenterOf(BlockPos.ZERO), 1.0F);
		Vec3 b = p.toGlobalVector(Vec3.atCenterOf(BlockPos.ZERO).add(d.getStepX() * BORE_PROBE, d.getStepY() * BORE_PROBE, d.getStepZ() * BORE_PROBE), 1.0F);
		Vec3 v = b.subtract(a);
		double len = v.length();
		return len < 1.0e-6 ? null : new double[] {v.x / len, v.y / len, v.z / len};
	}

	@Override
	public double gunYawLocal() {
		double[] d = boreLocal();
		return d == null ? 0.0 : GroundGunFrame.yawDeg(d);
	}

	@Override
	public double gunPitchLocal() {
		double[] d = boreLocal();
		return d == null ? 0.0 : GroundGunFrame.pitchDeg(d);
	}

	@Override
	public void command(double yawLocal, double pitchLocal, double yawSlewDps, boolean urgent) {
		// the trunnion's servo elevates at its own fastest rate (the caller rate-limits the angle it asks for); no jump
		ring.command(TurretLease.CREW, TurretBearing.ringYaw(yawLocal, gun.facing().toYRot()), yawSlewDps);
		gun.command(TurretLease.CREW, pitchLocal, TurretTrunnionBlockEntity.RATE_MAX);
	}

	@Override
	public int bore() {
		return GroundGunLoader.bore(cannon());
	}

	@Override
	public boolean insert(boolean cartridge) {
		return insert(cartridge, false);
	}

	@Override
	public boolean insert(boolean cartridge, boolean he) {
		try {
			return GroundGunLoader.insert(cannon(), poce(), cartridge, he);
		} catch (RuntimeException e) {
			warnOnce("insert", e);
			return false;
		}
	}

	/** One given round / cartridge through the breech, as {@code GroundTurretMount.insertItem}: the same stack back = refused. */
	public ItemStack insertItem(ItemStack stack, boolean simulate) {
		try {
			return GroundGunLoader.insertStack(cannon(), poce(), stack, simulate);
		} catch (RuntimeException e) {
			warnOnce("insertItem", e);
			return stack;
		}
	}

	@Override
	public boolean fire() {
		return gun.fire(TurretLease.CREW);
	}

	@Override
	public double[] pitchRange() {
		return gun.pitchRange();
	}

	private static void warnOnce(String where, Throwable t) {
		if (!warned) {
			warned = true;
			LOG.warn("[turret] ground port {} failed", where, t);
		}
	}
}
