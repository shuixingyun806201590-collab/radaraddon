package com.yourname.radaraddon.ai.ground.gun;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * GV-3: {@link GroundTurretPort} on a real turret — the blueprint's {@code ordinance_tel} (azimuth, server-authoritative
 * servo, TK-005) carrying a CBC cannon mount (elevation) on a VS hull. Server only.
 * <ul>
 * <li>Commands go through the same entry points as a seated gunner / TAOV controller ({@code taov$setYaw/Pitch}, ship
 * frame), so the TEL's sync, save and nesting behave exactly as for players.</li>
 * <li>GV-9: on a TAOV hull the turret is a CBC cannon mount (+ cannon_companion that only follows it): laid through its yaw / pitch
 * interfaces with TAOV's own controller law ({@link GroundMountServo}); the hull's build brings it up first
 * ({@code GroundTaovTurret.bringUp}).</li>
 * <li>Gun direction and trunnion are read back from the CBC contraption itself ({@code toGlobalVector(…, 0)}, the call CBC
 * fires with); its shipyard frame is the ship frame, and the trunnion goes through {@link VsPhysics#pointToWorld} before
 * anything uses it (TK-001).</li>
 * </ul>
 * Top-level class.
 */
public final class GroundTurretMount implements GroundTurretPort {
	private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
	private static final java.util.Set<String> WARNED = new java.util.HashSet<>();
	/** Contraption-local point on the bore axis this far ahead of the trunnion centre (inside the last barrel block). */
	static final double BORE_PROBE = 5.0;

	private final ServerLevel level;
	private final long shipId;
	private final BlockPos telYard;
	private final float yawSlew;
	@Nullable
	private Object ship;
	@Nullable
	private OrdinanceTelBlockEntity tel;
	/** GV-9: a CBC cannon mount (TAOV structure turret, duck {@link ICannonAccess}) instead of a tel; laid by {@link #servo} (TAOV's law). */
	@Nullable
	private ICannonAccess mount;
	private final GroundMountServo servo = new GroundMountServo();
	private boolean frameLogged;
	@Nullable
	private PitchOrientedContraptionEntity poce;
	@Nullable
	private MountedBigCannonContraption cannon;
	private float sampleTime;
	private boolean guard, giant, follower;
	private long nextClear;
	public void guardMount(boolean giant, boolean follower) {
		this.guard = true;
		this.giant = giant;
		this.follower = follower;
	}
	public void checkBarrel() {
		if (!giant || gameTime() < nextClear) return;
		nextClear = gameTime() + 40;
		resolve();
		if (cannon != null && poce != null && GroundGunLoader.clearStuckRound(cannon, poce))
			LOG.info("[FrontArmor] cleared old blocked barrel on ship {} at {}", shipId, telYard);
	}
	public void currentFrame(){sampleTime=1F;}
	private double sentYaw = Double.NaN, sentPitch = Double.NaN;
	private long resolvedAt = Long.MIN_VALUE;
	/** CREW-P3 Q9: this port is the crew's (it keeps driving while {@link GroundGunHold} holds the ship); the AI's are not. */
	private boolean crew;
	private boolean heldSeen;

	public GroundTurretMount(ServerLevel level, long shipId, BlockPos telYard, double yawSlewDps) {
		this.level = level;
		this.shipId = shipId;
		this.telYard = telYard.immutable();
		this.yawSlew = (float) yawSlewDps;
	}

	/** CREW-P3 Q9: marks the crew back end's own port - the one writer while a player gunner holds the gun. */
	public GroundTurretMount crewOwned() {
		crew = true;
		return this;
	}

	public long shipId() {
		return shipId;
	}

	/** GV-11: a hit jammed the turret ring: no traverse before this game tick. */
	public long jamUntil = Long.MIN_VALUE;

	/** GV-11: the hull (null when unloaded) and the gun contraption, for GroundTurretArmor. */
	@Nullable
	public Object ship() {
		resolve();
		return ship;
	}

	@Nullable
	public PitchOrientedContraptionEntity gun() {
		resolve();
		return poce;
	}

	/** GV-11: the contraptions of the structure turret round the mount (the gun, the companion's turret shell), in the shipyard. */
	public java.util.List<AbstractContraptionEntity> turretParts() {
		resolve();
		if (ship == null) return java.util.Collections.emptyList();
		Level yard = VsPhysics.shipLevel(level, ship);
		if (yard == null) return java.util.Collections.emptyList();
		return yard.getEntitiesOfClass(AbstractContraptionEntity.class, new net.minecraft.world.phys.AABB(telYard).inflate(5.0), e -> e.isAlive());
	}

	public BlockPos telYard() {
		return telYard;
	}

	/** Re-finds hull, TEL and gun once per tick (they can be unloaded, reassembled or shot away at any time). */
	private void resolve() {
		long now = level.getGameTime();
		if (resolvedAt == now) {
			return;
		}
		resolvedAt = now;
		// CREW-P3 (user 11-18 Q9): the AI's port of a gun a player gunner holds drives nothing; when he lets go, its stale
		// commands are dropped (the mount writes 0 until the AI's gunnery commands it again from the gun's own pose)
		boolean quiet = !crew && GroundGunHold.held(shipId, now);
		if (quiet) {
			servo.stopTraverse();
			heldSeen = true;
		} else if (heldSeen) {
			heldSeen = false;
			servo.cmdYaw = Double.NaN;
			servo.cmdPitch = Double.NaN;
			sentYaw = Double.NaN;
		}
		ship = VsPhysics.loadedShipById(level, shipId);
		tel = null;
		mount = null;
		poce = null;
		cannon = null;
		if (ship == null) {
			return;
		}
		Level yard = VsPhysics.shipLevel(level, ship);
		BlockEntity be = ExistingBlockEntities.get(yard, telYard);
		if (!(be instanceof OrdinanceTelBlockEntity) && be instanceof ICannonAccess acc) {
			if (!acc.taov$isAssembled()) {
				return;
			}
			PitchOrientedContraptionEntity p = com.yourname.radaraddon.ai.ground.body.GroundTurretProbe.mountGun(acc);
			if (p == null) {
				return;
			}
			mount = acc;
			poce = p;
			cannon = (MountedBigCannonContraption) p.getContraption();
			if (!quiet && !follower) layMount();
			return;
		}
		if (!(be instanceof OrdinanceTelBlockEntity t) || !t.taov$isAssembled()) {
			return;
		}
		tel = t;
		for (AbstractContraptionEntity e : OrdinanceTelNestOps.tree(t.moved())) {
			if (e instanceof PitchOrientedContraptionEntity p && p.isAlive()
					&& p.getContraption() instanceof MountedBigCannonContraption c) {
				poce = p;
				cannon = c;
				break;
			}
		}
		if (!quiet && cannon != null && Math.abs(t.slewDegPerSec() - yawSlew) > 0.01F) {
			t.setServo(t.targetAngle(), yawSlew, -180.0F, 180.0F);
		}
	}

	@Override
	public boolean alive() {
		resolve();
		return ship != null && (tel != null || mount != null) && poce != null && cannon != null;
	}

	@Override
	public long gameTime() {
		return level.getGameTime();
	}

	@Override
	public double[] shipRotation() {
		resolve();
		Quaterniond q = VsPhysics.rotation(ship);
		return new double[] {q.x, q.y, q.z, q.w};
	}

	@Override
	public double[] shipOmega() {
		resolve();
		Vec3 w = ship == null ? Vec3.ZERO : VS2ReflectionHelper.getShipOmega(ship);
		return new double[] {w.x, w.y, w.z};
	}

	@Override
	public double[] shipWorld() {
		resolve();
		Vec3 p = VsPhysics.worldPos(ship);
		return p == null ? null : new double[] {p.x, p.y, p.z};
	}

	@Override
	public double[] pointVelocity(double[] worldPoint) {
		resolve();
		Vec3 v = VsPhysics.pointVelocity(ship, new Vec3(worldPoint[0], worldPoint[1], worldPoint[2]));
		return new double[] {v.x, v.y, v.z};
	}

	@Override
	public double[] trunnionWorld() {
		resolve();
		Vec3 yard = trunnionYard();
		Vec3 w = yard == null || ship == null ? null : VsPhysics.pointToWorld(ship, yard, false);
		return w == null ? null : new double[] {w.x, w.y, w.z};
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

	/**
	 * GV-9: once per tick (from resolve), drive the mount's yaw / pitch interfaces toward the last command with TAOV's own law on the mount's
	 * angles ({@link GroundMountServo}). Once laid, the bore read back from the contraption (what GV-3 aims and fires by) is compared with the
	 * mount's angles and logged once: the in-game check that both use the same convention.
	 */
	private void layMount() {
		ICannonAccess m = mount;
		if (m == null) {
			return;
		}
		Direction dir = m.taov$getInitialDirection();
		boolean flip = dir != null && GroundMountServo.pitchFlip(dir.getStepX(), dir.getStepY(), dir.getStepZ());
		Vec3 w = ship == null ? Vec3.ZERO : VS2ReflectionHelper.getShipOmega(ship);
		double my = m.taov$getYaw(), mp = m.taov$getPitch();
		double[] v = servo.step(my, mp, Math.toDegrees(w.y), flip);
		// LOADER-OPEN-1 r2: an open autoloader's loading window has this gun - the AI holds still (yaw too: a turn aborts the load)
		boolean loading = com.yourname.radaraddon.crew.backend.CrewAutoloaderBlockEntity.windowOn(poce);
		if (loading || level.getGameTime() < jamUntil) {
			servo.stopTraverse();
			v[0] = 0.0;
			if (loading) v[1] = 0.0;
		} else if (!crew) {
			v[0] = servo.traverse(level.getGameTime(), v[0], my, yawSlew);
		}
		CannonMountInterfaceBlockEntity yawIf = m.taov$getYawInterface(), pitchIf = m.taov$getPitchInterface();
		if (yawIf != null) yawIf.setSpeed((float) v[0]);
		if (pitchIf != null) pitchIf.setSpeed((float) v[1]);
		if (!frameLogged && !Double.isNaN(servo.cmdYaw) && Math.abs(GroundGunFrame.wrap(servo.cmdYaw - my)) < 0.5 && Math.abs(servo.cmdPitch - mp) < 0.5) {
			double[] d = boreLocal();
			if (d != null) {
				frameLogged = true;
				double dy = GroundGunFrame.wrap(GroundGunFrame.yawDeg(d) - my), dp = GroundGunFrame.pitchDeg(d) - mp;
				boolean same = Math.abs(dy) < 2.0 && Math.abs(dp) < 2.0;
				// CBC clamps the mount at its own pitch range (cannon_mount datapack); GV-3's table goes down to 30° (CBC default)
				PitchOrientedContraptionEntity p = poce;
				float down = p == null ? Float.NaN : p.maximumDepression(), up = p == null ? Float.NaN : p.maximumElevation();
				boolean range = !(down < 30.0F - 1.0e-3F) && !(up < 14.0F - 1.0e-3F);
				same &= range;
				String line = String.format(java.util.Locale.ROOT, "[GV-9] tank ship %d: mount laid at yaw %.1f pitch %.1f (gun %s); bore read back differs by yaw %.1f pitch %.1f deg; CBC pitch range -%.0f..+%.0f%s%s",
						shipId, my, mp, dir, dy, dp, down, up, Math.abs(dy) < 2.0 && Math.abs(dp) < 2.0 ? "" : " — conventions differ, GV-3 will not see the gun on target",
						range ? "" : " — CBC mount allows less than GV-3's table (-30..+14): low / high shots will never come on target");
				if (same) LOG.info(line);
				else LOG.warn(line);
			}
		}
	}

	/** GV-11: CBC's own pitch range of the assembled mount (the user's pack 11-02: −10..+85). */
	@Override
	public double[] pitchRange() {
		PitchOrientedContraptionEntity p = poce;
		if (p == null) return null;
		float down = p.maximumDepression(), up = p.maximumElevation();
		if (!Float.isFinite(down) || !Float.isFinite(up)) return null;
		return new double[] {-down, up};
	}

	@Override
	public void command(double yawLocal, double pitchLocal, double yawSlewDps, boolean urgent) {
		resolve();
		if (mount != null) {
			servo.cmdYaw = yawLocal;
			servo.cmdPitch = pitchLocal;
			return;
		}
		OrdinanceTelBlockEntity t = tel;
		if (t == null) {
			return;
		}
		// Same entry points (and frame) as the gunner seat / TAOV controller; each TEL target change is one BE packet.
		if (Double.isNaN(sentYaw) || Math.abs(GroundGunFrame.wrap(yawLocal - sentYaw)) > 1.0e-4) {
			t.taov$setYaw((float) yawLocal);
			sentYaw = yawLocal;
		}
		if (Double.isNaN(sentPitch) || Math.abs(pitchLocal - sentPitch) > 1.0e-6) {
			t.taov$setPitch((float) pitchLocal);
			sentPitch = pitchLocal;
		}
	}

	@Override
	public int bore() {
		resolve();
		return GroundGunLoader.bore(cannon);
	}

	@Override
	public boolean insert(boolean cartridge) {
		return insert(cartridge, false);
	}

	@Override
	public boolean insert(boolean cartridge, boolean he) {
		resolve();
		try {
			return GroundGunLoader.insert(cannon, poce, cartridge, he);
		} catch (RuntimeException e) {
			warnOnce("insert", e);
			return false;
		}
	}

	/**
	 * CREW-P3 (card 3.1): nobody lays the gun any more - the mount stops instead of keeping the last interface speed (nothing
	 * else rewrites it once this port is no longer ticked): commands cleared, both interfaces at 0; a TEL holds its current yaw.
	 * The AI never calls this (its gunnery ticks every tick).
	 */
	public void idle() {
		resolve();
		servo.stopTraverse();
		servo.cmdYaw = Double.NaN;
		servo.cmdPitch = Double.NaN;
		ICannonAccess m = mount;
		if (m != null) {
			CannonMountInterfaceBlockEntity yawIf = m.taov$getYawInterface(), pitchIf = m.taov$getPitchInterface();
			if (yawIf != null) yawIf.setSpeed(0.0F);
			if (pitchIf != null) pitchIf.setSpeed(0.0F);
			return;
		}
		OrdinanceTelBlockEntity t = tel;
		if (t != null && cannon != null) {
			double y = gunYawLocal();
			t.taov$setYaw((float) y);
			sentYaw = y;
		}
	}

	/**
	 * CREW-P3: one real round / cartridge from the vehicle through the QF breech ({@link GroundGunLoader#insertStack}); {@code
	 * simulate} = CBC's own dry run. Returns what CBC hands back (the very same stack when it refused). Whether the round really
	 * went in is the caller's to judge by the bore state before / after (card review 8.2 H5), not by this reply.
	 */
	public net.minecraft.world.item.ItemStack insertItem(net.minecraft.world.item.ItemStack stack, boolean simulate) {
		resolve();
		try {
			return GroundGunLoader.insertStack(cannon, poce, stack, simulate);
		} catch (RuntimeException e) {
			warnOnce("insertItem", e);
			return stack;
		}
	}

	@Override
	public boolean fire() {
		resolve();
		if (cannon == null || poce == null || bore() != BORE_READY || !(poce.level() instanceof ServerLevel sl)) {
			return false;
		}
		try {
			if (guard) return GroundGunLaunch.fire(sl, poce, cannon, giant);
			cannon.fireShot(sl, poce);
		} catch (RuntimeException e) {
			warnOnce("fireShot", e);
			return false;
		}
		return GroundGunLoader.bore(cannon) != BORE_READY;
	}

	@Nullable
	private Vec3 trunnionYard() {
		PitchOrientedContraptionEntity p = poce;
		return p == null ? null : p.toGlobalVector(Vec3.atCenterOf(BlockPos.ZERO), sampleTime);
	}

	/** Bore axis in the ship frame (the shipyard axes), measured from the contraption: what CBC will fire along. */
	@Nullable
	private double[] boreLocal() {
		resolve();
		PitchOrientedContraptionEntity p = poce;
		MountedBigCannonContraption c = cannon;
		if (p == null || c == null || c.initialOrientation() == null) {
			return null;
		}
		Direction d = c.initialOrientation();
		Vec3 a = p.toGlobalVector(Vec3.atCenterOf(BlockPos.ZERO), sampleTime);
		Vec3 b = p.toGlobalVector(Vec3.atCenterOf(BlockPos.ZERO).add(d.getStepX() * BORE_PROBE, d.getStepY() * BORE_PROBE,
				d.getStepZ() * BORE_PROBE), sampleTime);
		Vec3 v = b.subtract(a);
		double len = v.length();
		return len < 1.0e-6 ? null : new double[] {v.x / len, v.y / len, v.z / len};
	}

	static void warnOnce(String where, Throwable t) {
		synchronized (WARNED) {
			if (!WARNED.add(where)) {
				return;
			}
		}
		LOG.warn("[GV-3] turret {} failed", where, t);
	}
}
