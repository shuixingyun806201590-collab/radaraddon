package com.yourname.radaraddon.turret;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.yourname.radaraddon.crane.rig.CraneRigFollow;
import com.yourname.radaraddon.crane.rig.CraneRigLayout;
import com.yourname.radaraddon.crane.rig.CraneRigServo;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.CannonContraptionProviderBlock;
import rbasamoyai.createbigcannons.cannons.autocannon.breech.AbstractAutocannonBreechBlockEntity;

/**
 * PL-023 P2 gun trunnion: the controller of one CBC cannon, in place of CBC's cannon mount. The cannon is CBC's own
 * structure and entity ({@link AbstractMountedCannonContraption} in a {@link PitchOrientedContraptionEntity}), put
 * together by CBC's own code from the cannon block on top of this block - so every cannon CBC or an add-on can assemble
 * on a cannon mount assembles here, and loading, firing, failing and saving stay CBC's. CBC finds its controller as the
 * block entity at the position it was given ({@link ControlPitchContraption.Block}); this is that block entity.
 * <p>
 * Every tick, both sides, after the entities ticked, the gun is posed as CBC's mount poses it (its {@code yaw} /
 * {@code pitch} fields and its position): position = the pivot cell's bottom centre, yaw = the gun's direction as
 * built, pitch = the elevation servo - and, when this block is a live block of an active turret ({@link TurretFrames}),
 * the position carried round by the turret and the turret's yaw added. Both turns are about the vertical, so they add;
 * nothing is nested (TK-005).
 * <p>
 * Elevation is in degrees, up positive; the server's servo is the authority, the client follows it (RIG-S2) over this
 * block entity's own update packet. Saved: {@code TrunnionRunning}, {@code TrunnionPitch}, {@code TrunnionRate}.
 * <p>
 * Fire (review H2) goes through CBC's own {@code onRedstoneUpdate}, as its mount's redstone does. A big cannon: one call
 * of {@link #fire()} = one shot. An autocannon fires by itself every tick its breech's fire rate is above 0, so the
 * trunnion keeps that rate at 0 (cease fire is the default, from the tick the gun is assembled) and {@link #fire()}
 * holds the trigger: the rate the breech was built with (CBC's default 7) for {@link #TRIGGER_TICKS} ticks from the
 * last call - called every tick it fires on, left alone it stops. A handle autocannon (aimed by its rider) is refused.
 * Top-level class.
 */
public class TurretTrunnionBlockEntity extends SmartBlockEntity implements ControlPitchContraption.Block {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
	static final String NBT_RUNNING = "TrunnionRunning", NBT_PITCH = "TrunnionPitch", NBT_TIME = "TrunnionTime", NBT_RATE = "TrunnionRate";
	/** Ticks an autocannon keeps firing after one {@link #fire()}; CBC's fire rate when the breech has none of its own. */
	public static final int TRIGGER_TICKS = 10, RATE_FALLBACK = 7;
	/** Elevation limits (deg): big cannons; autocannons reach higher. Depression is the same for both. */
	public static final double DEPRESS = 10.0, ELEVATE = 60.0, ELEVATE_AUTO = 85.0;
	/** Default elevation speed (deg/s) and the fastest a command may ask for. */
	public static final double RATE_DEFAULT = 12.0, RATE_MAX = 60.0;
	static final int SYNC_TICKS = 10;

	/** A gun is assembled on this trunnion (saved; the entity itself is CBC's and saves itself). */
	private boolean running;
	private WeakReference<PitchOrientedContraptionEntity> gun = new WeakReference<>(null);
	private CraneRigServo servo = freshServo(ELEVATE);
	@Nullable
	private CraneRigFollow follow;
	private boolean toggleNextTick;
	/** CREW-P3T: a lone gun's own lease (in a turret the ring's is used), the rounds that left, the autocannon's ammunition last tick, whose trigger. */
	private final TurretLease ownLease = new TurretLease();
	private long shots;
	private int lastAmmo = -1;
	private int triggerWho = TurretLease.HAND;
	private boolean assembleNextTick;
	/** Autocannon: the breech's fire rate as built (given back when the gun is put back; the rate it fires at). */
	private int builtRate = RATE_FALLBACK;
	/** That rate exactly as found (0 allowed): what the breech gets back. */
	private int builtRateRaw = RATE_FALLBACK;
	/** Autocannon: game time until which the trigger is held. */
	private long triggerUntil = Long.MIN_VALUE;
	/** Game time up to which a drop of the magazine counts as rounds fired (AM2: only while the trigger is or just was held). */
	private long countUntil = Long.MIN_VALUE;
	/** Every so many ticks a trunnion looks for a sight beside its gun (its support arm). */
	static final long SUPPORT_TICKS = 10L;
	/**
	 * TURRET-P5: the mass (kg) of this trunnion's gun that left the ship's shipyard when it was put together inside an
	 * active turret, and its centre from that turret's pivot as built. 0: nothing put back (a gun put together on a trunnion
	 * standing alone - as CBC's own mount; no ship; a ship on wheels or legs).
	 */
	private double gunMass;
	private double[] gunRel = new double[3];
	private boolean gunSaid;
	private long gunMissing = -1L;
	@Nullable
	private UUID toggleBy;
	private int syncAge;
	private boolean wasMoving;

	public TurretTrunnionBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
	}

	static CraneRigServo freshServo(double elevate) {
		CraneRigServo s = new CraneRigServo(new int[] {CraneRigLayout.ROOT}, new int[0]);
		s.setLimits(0, -DEPRESS, elevate);
		s.setSpeed(0, RATE_DEFAULT);
		return s;
	}

	public Direction facing() {
		BlockState st = getBlockState();
		return st.hasProperty(TurretTrunnionBlock.FACING) ? st.getValue(TurretTrunnionBlock.FACING) : Direction.NORTH;
	}

	/** The cell the cannon's pivot block stands in. */
	public BlockPos gunCell() {
		return worldPosition.above();
	}

	// ---- state ----------------------------------------------------------------------------------------------------------

	public boolean running() {
		return running;
	}

	/**
	 * For the ship store / blueprint code (review B1; found by name, as on Create's bearings): a gun is assembled on a
	 * trunnion that stands alone. In an active turret the ring owns the gun (it goes and comes with the turret), so this
	 * says no there (review M5: two owners would race on the way back).
	 */
	public boolean isAssembled() {
		return running && level != null && TurretFrames.ringAt(level, worldPosition) == null;
	}

	/** For the ship store / blueprint code: the gun assembled from this block entity's next tick unless one is by then. */
	public void assemble() {
		assembleNextTick = true;   // review M5: never a toggle
	}

	/** The assembled gun; null when none (or its entity is not loaded / not attached yet). */
	@Nullable
	public PitchOrientedContraptionEntity gun() {
		PitchOrientedContraptionEntity g = gun.get();
		return g != null && g.isAlive() ? g : null;
	}

	/** Elevation now (deg, up positive). */
	public double pitch() {
		return servo.value(0);
	}

	/** Elevation between the last tick and this one (the renderer's). */
	public double pitch(float partialTicks) {
		return servo.value(0, partialTicks);
	}

	/** P2b: the cradle is drawn above this block and, on an active turret, wherever the turret carries it. */
	@Override
	public net.minecraft.world.phys.AABB getRenderBoundingBox() {
		return level != null && TurretFrames.live(level, worldPosition) ? INFINITE_EXTENT_AABB : new net.minecraft.world.phys.AABB(worldPosition).inflate(2.0);
	}

	public double pitchTarget() {
		return servo.target(0);
	}

	public boolean elevating() {
		return servo.moving();
	}

	/** {min, max} elevation of the gun on this trunnion (deg, up positive). */
	public double[] pitchRange() {
		return new double[] {servo.min(0), servo.max(0)};
	}

	// ---- commands (server) ----------------------------------------------------------------------------------------------

	/** This gun's lease: its turret's (one writer per turret) while an active turret carries it, else its own (CREW-P3T). */
	public TurretLease lease() {
		TurretRingBlockEntity ring = level == null ? null : TurretFrames.ringAt(level, worldPosition);
		return ring != null ? ring.lease() : ownLease;
	}

	/** The turret carrying this gun is off or stowing: {active, stowing} as the lease rules want them (a lone gun: {true, false}). */
	private boolean[] turretState() {
		TurretRingBlockEntity ring = level == null ? null : TurretFrames.ringAt(level, worldPosition);
		return ring == null ? new boolean[] {true, false} : new boolean[] {ring.active(), ring.stowing()};
	}

	/** As a hand ({@code /radar_turret}): {@link #command(int, double, double)} with {@link TurretLease#HAND}. */
	public boolean command(double deg, double rateDps) {
		return command(TurretLease.HAND, deg, rateDps);
	}

	/**
	 * {@code who} elevates the gun to {@code deg} at {@code rateDps} (NaN: keep the speed). False: no gun, a higher writer
	 * holds the turret, or its turret is off / stowing (CREW-P3T H2).
	 */
	public boolean command(int who, double deg, double rateDps) {
		if (!running || level == null || level.isClientSide() || !Double.isFinite(deg)) {
			return false;
		}
		boolean[] st = turretState();
		if (!TurretLeaseRules.write(lease(), who, level.getGameTime(), st[0], st[1])) {
			return false;
		}
		return lay(deg, rateDps);
	}

	/**
	 * The elevation itself, without a lease: what the turret does to its own gun (level while it stows). Clamped to the
	 * limits. False: no gun, or not finite.
	 */
	boolean lay(double deg, double rateDps) {
		if (!running || level == null || level.isClientSide() || !Double.isFinite(deg)) {
			return false;
		}
		double before = servo.target(0), speedBefore = servo.speed(0);
		if (Double.isFinite(rateDps)) {
			servo.setSpeed(0, Math.max(0.5, Math.min(RATE_MAX, rateDps)));
		}
		servo.setTarget(0, deg);
		if (Math.abs(servo.target(0) - before) > 1.0e-6 || Math.abs(servo.speed(0) - speedBefore) > 1.0e-6) {
			commanded();
		}
		return true;
	}

	/** Stop elevating where it is (the turret's own; no lease). */
	public void halt() {
		if (running && level != null && !level.isClientSide() && servo.moving()) {
			servo.setTarget(0, servo.value(0));
			commanded();
		}
	}

	/** {@code who} stops elevating and lets the lease go - also while the turret stows (CREW-P3T: only command / fire are refused then). */
	public void halt(int who) {
		if (level == null || level.isClientSide()) {
			return;
		}
		TurretLease l = lease();
		if (TurretLeaseRules.mayStop(l, who, level.getGameTime())) {
			boolean[] st = turretState();
			if (!st[1]) {
				halt();   // while it stows the gun is coming level by the turret's own order: left alone
			}
		}
		l.release(who);
	}

	/** Rounds that left this gun since the block entity was loaded (monotonic; CREW-P3T). */
	public long shots() {
		return shots;
	}

	/**
	 * CBC's own fire through its redstone entry (review H2). A big cannon: one shot now. An autocannon: the trigger held
	 * for {@link #TRIGGER_TICKS} ticks from now (CBC fires it from the gun's own tick). True when the order was given;
	 * whether a round leaves is CBC's business (load, squib, failure).
	 */
	public boolean fire() {
		return fire(TurretLease.HAND);
	}

	/**
	 * {@code who} fires (CREW-P3T). Refused while a higher writer holds the turret or the turret is off / stowing. A big
	 * cannon: true only when a round left the barrel in this call (new CBC projectiles near the gun; one shot in
	 * {@link #shots()} however many projectiles the round makes). An autocannon: the trigger held for {@link #TRIGGER_TICKS} ticks from now - true when the
	 * trigger was taken and the magazine is not empty; the rounds that leave are counted in {@link #shots()} tick by tick.
	 */
	public boolean fire(int who) {
		PitchOrientedContraptionEntity g = gun();
		if (g == null || !(level instanceof ServerLevel sl) || !(g.getContraption() instanceof AbstractMountedCannonContraption cannon)) {
			return false;
		}
		boolean[] st = turretState();
		if (!TurretLeaseRules.write(lease(), who, sl.getGameTime(), st[0], st[1])) {
			return false;
		}
		try {
			if (cannon instanceof MountedAutocannonContraption) {
				triggerUntil = sl.getGameTime() + TRIGGER_TICKS;
				countUntil = triggerUntil + TurretLeaseRules.COUNT_GRACE;
				triggerWho = who;
				trigger(sl, g, cannon);
				return autoAmmo(cannon) > 0;
			}
			int before = roundsNear(sl, g);
			cannon.onRedstoneUpdate(sl, g, true, 15, this);
			int left = roundsNear(sl, g) - before;
			int fired = TurretLeaseRules.bigShots(left);
			shots += fired;
			return fired > 0;
		} catch (RuntimeException e) {
			LOG.warn("[turret] trunnion {}: firing failed", worldPosition.toShortString(), e);
			return false;
		}
	}

	/** CBC rounds within a few blocks of the gun (a big cannon's shot is spawned in the firing call itself). */
	private static int roundsNear(ServerLevel sl, PitchOrientedContraptionEntity g) {
		return sl.getEntitiesOfClass(rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class, g.getBoundingBox().inflate(24.0)).size();
	}

	/** Rounds an autocannon holds: its magazine and what is queued in the breech; −1: not an autocannon. */
	private static int autoAmmo(AbstractMountedCannonContraption cannon) {
		AbstractAutocannonBreechBlockEntity b = breech(cannon);
		if (b == null) {
			return -1;
		}
		return rbasamoyai.createbigcannons.munitions.autocannon.ammo_container.AutocannonAmmoContainerItem.getTotalAmmoCount(b.getMagazine())
				+ b.getInputBuffer().size();
	}

	/** {@code who} lets the trigger go (also while the turret stows); a higher writer's trigger is left alone. */
	public void ceaseFire(int who) {
		if (level != null && !level.isClientSide() && (triggerWho <= who || triggerUntil == Long.MIN_VALUE)) {
			ceaseFire();
		}
	}

	/** Cease fire now (an autocannon's trigger let go; the turret's own, no lease). */
	public void ceaseFire() {
		if (triggerUntil != Long.MIN_VALUE && level != null) {
			countUntil = Math.min(countUntil, level.getGameTime() + TurretLeaseRules.COUNT_GRACE);
		}
		triggerUntil = Long.MIN_VALUE;
		PitchOrientedContraptionEntity g = gun();
		if (g != null && level instanceof ServerLevel sl && g.getContraption() instanceof AbstractMountedCannonContraption cannon) {
			trigger(sl, g, cannon);
		}
	}

	/** The autocannon breech of {@code cannon}; null for any other gun. */
	@Nullable
	private static AbstractAutocannonBreechBlockEntity breech(AbstractMountedCannonContraption cannon) {
		if (!(cannon instanceof MountedAutocannonContraption) || cannon.getStartPos() == null) {
			return null;
		}
		return cannon.presentBlockEntities.get(cannon.getStartPos()) instanceof AbstractAutocannonBreechBlockEntity b ? b : null;
	}

	/** Autocannon: the breech's fire rate made what the trigger says (0 unless held); CBC's own setter and sync. */
	private void trigger(ServerLevel sl, PitchOrientedContraptionEntity g, AbstractMountedCannonContraption cannon) {
		AbstractAutocannonBreechBlockEntity b = breech(cannon);
		if (b == null) {
			return;
		}
		int want = sl.getGameTime() < triggerUntil ? builtRate : 0;
		if (b.getFireRate() != want) {
			cannon.onRedstoneUpdate(sl, g, true, want, this);
		}
	}

	private void commanded() {
		syncAge = 0;
		setChanged();
		sendData();
	}

	/** A player's click on a trunnion that stands alone: gun assembled / put back in this block entity's next tick. */
	public void requestToggle(@Nullable ServerPlayer player) {
		toggleNextTick = true;
		toggleBy = player == null ? null : player.getUUID();
	}

	// ---- assembly (server) ----------------------------------------------------------------------------------------------

	static Component msg(String key, Object... args) {
		return Component.translatable("message.radaraddon.turret_trunnion." + key, args);
	}

	/**
	 * CBC's own assembly, as its cannon mount does it (CannonMountBlockEntity.assemble), from the cannon block on this
	 * trunnion. Returns what to tell the player; {@link #running()} says whether a gun is there afterwards. The world is
	 * untouched when it fails.
	 */
	public Component assembleGun() {
		return assembleGun(TurretFrames.ringAt(level, worldPosition));
	}

	/**
	 * {@link #assembleGun()} with the turret that carries this trunnion named by the caller: a ring that has just been
	 * activated is not in the frame table yet (P5: the gun's weight is only put back for a gun put together inside an
	 * active turret). Null: the trunnion stands alone.
	 */
	public Component assembleGun(@Nullable TurretRingBlockEntity carrier) {
		if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return msg("internal_error");
		}
		if (running) {
			return msg("assembled");
		}
		BlockPos at = gunCell();
		if (sl.isOutsideBuildHeight(at) || !sl.isLoaded(at)) {
			return msg("no_cannon");
		}
		net.minecraft.world.level.block.Block block = sl.getBlockState(at).getBlock();
		if (!(block instanceof CannonContraptionProviderBlock provider)) {
			return msg("no_cannon");
		}
		try {
			AbstractMountedCannonContraption cannon = provider.getCannonContraption();
			if (cannon == null || !cannon.assemble(sl, at)) {
				return msg("no_cannon");
			}
			Direction along = cannon.initialOrientation();
			if (along != facing()) {
				// P2b (card review 8.1-2, integration 11-18): only a gun whose muzzle points where the trunnion faces - the
				// cradle's elevating arc meshes with the gearbox on one side only, and a vertical gun has no cradle pose
				return msg("axis", Component.translatable("radaraddon.direction." + facing().getName()));
			}
			if (!cannon.canBeTurnedByController(this)) {
				return msg("handle");   // review L12: a handle autocannon is aimed by its rider; the trunnion would fight it
			}
			// P5: only a gun put together while an active turret carries this trunnion is weighed (before / after its blocks leave)
			Object ballastShip = carrier == null ? null : com.yourname.radaraddon.vs2.VsPhysics.shipAt(sl, worldPosition);
			double[] weighed = TurretBallastLoad.applies(ballastShip) ? TurretBallastLoad.reading(ballastShip) : null;
			cannon.removeBlocksFromWorld(sl, BlockPos.ZERO);
			double[] left = weighed == null ? null : TurretBallastLoad.removed(weighed, TurretBallastLoad.reading(ballastShip), carrier.getBlockPos());
			gunMass = left == null ? 0.0 : left[0];
			gunRel = left == null ? new double[3] : new double[] {left[1], left[2], left[3]};
			gunMissing = -1L;
			if (left != null) {
				LOG.info("[turret] trunnion {}: {} kg of gun put back as weight, centre {} / {} / {} from the turret's pivot", worldPosition.toShortString(), gunMass, gunRel[0], gunRel[1], gunRel[2]);
			}
			PitchOrientedContraptionEntity e = PitchOrientedContraptionEntity.create(sl, cannon, along, this);
			// review H2: an autocannon fires by itself while its breech's rate is above 0 - cease fire before its first tick
			AbstractAutocannonBreechBlockEntity b = breech(cannon);
			builtRateRaw = b == null ? RATE_FALLBACK : b.getFireRate();
			builtRate = builtRateRaw > 0 ? builtRateRaw : RATE_FALLBACK;
			triggerUntil = Long.MIN_VALUE;
			lastAmmo = -1;
			if (b != null) {
				cannon.onRedstoneUpdate(sl, e, true, 0, this);
			}
			running = true;
			gun = new WeakReference<>(e);
			servo = freshServo(cannon instanceof MountedAutocannonContraption ? ELEVATE_AUTO : ELEVATE);
			follow = null;
			pose(e, true);
			sl.addFreshEntity(e);
			LOG.info("[turret] trunnion {}: cannon assembled ({}, along {})", worldPosition.toShortString(), cannon.getClass().getSimpleName(), along.getName());
			commanded();
			return msg("assembled");
		} catch (AssemblyException ex) {
			return ex.component;
		} catch (RuntimeException ex) {
			LOG.error("[turret] trunnion {}: assembling the cannon failed", worldPosition.toShortString(), ex);
			return msg("internal_error");
		}
	}

	/**
	 * The gun back as blocks where it was built (as CBC's mount: level, facing as built, at the pivot cell). The caller
	 * turns the turret back first; a gun found elevated or turned is put back as built all the same.
	 */
	public void disassembleGun() {
		if (!(level instanceof ServerLevel) || !running) {
			return;
		}
		PitchOrientedContraptionEntity g = gun();
		if (g == null && level.isLoaded(gunCell())) {
			// attached from the gun's own tick; not yet, or its entity is gone - look once
			for (PitchOrientedContraptionEntity e : level.getEntitiesOfClass(PitchOrientedContraptionEntity.class,
					new net.minecraft.world.phys.AABB(gunCell()).inflate(48.0), c -> c.isAlive() && c.getController() == this)) {
				g = e;
				break;
			}
		}
		if (g == null && !isRemoved() && level instanceof ServerLevel sl) {
			// review L11: no gun entity. Where it should be has not loaded its entities yet: said, nothing changed (it
			// attaches again when it comes in). Loaded and not there: it is gone - the trunnion is free again.
			Vec3 at = TurretFrames.point(level, worldPosition, Vec3.atBottomCenterOf(gunCell()), 1.0F);
			if (!sl.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(BlockPos.containing(at)))) {
				LOG.warn("[turret] trunnion {}: asked to put its cannon back but the cannon's entity is not loaded yet - left as it is", worldPosition.toShortString());
				return;
			}
		}
		running = false;
		dropGunLoad();   // P5: the gun's blocks are mass in the shipyard again from here on - whichever way it came to this
		if (g != null) {
			try {
				servo.snapTo(0, 0.0);
				poseBuilt(g);
				g.setDeltaMovement(Vec3.ZERO);
				if (g.getContraption() instanceof AbstractMountedCannonContraption cannon) {
					AbstractAutocannonBreechBlockEntity b = breech(cannon);
					if (b != null && b.getFireRate() != builtRateRaw) {
						b.setFireRate(builtRateRaw);   // the breech goes back with the fire rate it was built with
					}
				}
				// review B3: the cannon's live block entities (an autocannon's magazine, fired down) are written into its
				// block table only when the entity is saved - as CBC's own mount does before it takes its cannon apart
				// (CannonMountBlockEntity.disassemble). Without it the blocks come back as they were when assembled.
				g.saveWithoutId(new CompoundTag());
				g.disassemble();
			} catch (RuntimeException e) {
				LOG.error("[turret] trunnion {}: putting the cannon back failed", worldPosition.toShortString(), e);
			}
		}
		gun = new WeakReference<>(null);
		servo = freshServo(ELEVATE);
		follow = null;
		triggerUntil = Long.MIN_VALUE;
		lastAmmo = -1;
		LOG.info("[turret] trunnion {}: cannon put back", worldPosition.toShortString());
		commanded();
	}

	/** Broken: the gun goes back into the world (Create calls this only when not unloading the chunk). */
	@Override
	public void remove() {
		super.remove();
		if (level instanceof ServerLevel && running && VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			disassembleGun();
		}
		if (level instanceof ServerLevel && gunSaid) {
			dropGunLoad();
		}
	}

	/** P5: this gun's share taken back now and forgotten. */
	private void dropGunLoad() {
		if (gunSaid || gunMass > 0.0) {
			TurretBallastLoad.drop(level, worldPosition, worldPosition.asLong());
		}
		gunSaid = false;
		gunMass = 0.0;
		gunRel = new double[3];
		gunMissing = -1L;
		setChanged();
	}

	/**
	 * P5, every server tick while a gun is on: its share said on the ship while an active turret carries this trunnion and
	 * the gun's entity is there (or has been missing for less than 10 s), else taken back at once.
	 */
	private void gunBallastTick(ServerLevel sl, @Nullable PitchOrientedContraptionEntity g) {
		if (!(gunMass > 0.0)) {
			return;
		}
		long now = sl.getGameTime();
		if (g != null) {
			gunMissing = -1L;
		} else if (!sl.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(BlockPos.containing(TurretFrames.point(level, worldPosition, Vec3.atBottomCenterOf(gunCell()), 1.0F))))) {
			gunMissing = -1L;   // as the ring: entities not loaded there yet is not "missing"
		} else if (gunMissing < 0L) {
			gunMissing = now;
		}
		TurretRingBlockEntity ring = TurretFrames.ringAt(level, worldPosition);
		boolean say = ring != null && TurretBallast.say(g != null, gunMissing < 0L ? 0L : now - gunMissing);
		if (say && TurretBallastLoad.say(sl, ring.getBlockPos(), worldPosition.asLong(), gunMass, gunRel, 1, 1, ring.yaw())) {
			gunSaid = true;
		} else if (gunSaid) {
			TurretBallastLoad.drop(sl, worldPosition, worldPosition.asLong());
			gunSaid = false;
		}
	}

	/** P5 (tests, logs): {mass kg, rel x, y, z}. */
	public double[] gunBallast() {
		return new double[] {gunMass, gunRel[0], gunRel[1], gunRel[2]};
	}

	// ---- pose -----------------------------------------------------------------------------------------------------------

	/** +1 / −1: CBC's sign between elevation and the entity's pitch for a gun built along {@code along} (as its mount). */
	static float pitchSign(Direction along) {
		return (along.getAxisDirection() == Direction.AxisDirection.POSITIVE) == (along.getAxis() == Direction.Axis.X) ? 1.0F : -1.0F;
	}

	/** The gun where this trunnion (and the turret carrying it) holds it now. {@code snap}: no interpolation from before. */
	private void pose(PitchOrientedContraptionEntity g, boolean snap) {
		Direction along = g.getInitialOrientation();
		TurretRingBlockEntity ring = TurretFrames.ringAt(level, worldPosition);
		float yaw = along.toYRot() + (float) (ring == null ? 0.0 : ring.yaw());
		float pitch = (float) servo.value(0) * pitchSign(along);
		Vec3 at = TurretFrames.point(level, worldPosition, Vec3.atBottomCenterOf(gunCell()), 1.0F);
		g.yaw = yaw;
		g.pitch = pitch;
		if (snap) {
			g.prevYaw = yaw;
			g.prevPitch = pitch;
			g.setXRot(pitch);
			g.setYRot(yaw);
			g.xRotO = pitch;
			g.yRotO = yaw;
		}
		g.setPos(at.x, at.y, at.z);
	}

	/** As built: level, facing as assembled, at the pivot cell (what CBC's mount resets to before it disassembles). */
	private void poseBuilt(PitchOrientedContraptionEntity g) {
		Direction along = g.getInitialOrientation();
		float yaw = along.toYRot();
		Vec3 at = Vec3.atBottomCenterOf(gunCell());
		g.yaw = g.prevYaw = yaw;
		g.pitch = g.prevPitch = 0.0F;
		g.setXRot(0.0F);
		g.setYRot(yaw);
		g.xRotO = 0.0F;
		g.yRotO = yaw;
		g.setPos(at.x, at.y, at.z);
	}

	// ---- CBC's controller interface ---------------------------------------------------------------------------------------

	@Override
	public BlockPos getControllerBlockPos() {
		return worldPosition;
	}

	@Override
	public boolean isAttachedTo(AbstractContraptionEntity entity) {
		return gun.get() == entity;
	}

	@Override
	public void attach(PitchOrientedContraptionEntity entity) {
		if (!(entity.getContraption() instanceof AbstractMountedCannonContraption)) {
			return;
		}
		gun = new WeakReference<>(entity);
		if (level != null && !level.isClientSide() && !running) {
			running = true;
			commanded();
		}
	}

	@Override
	public void onStall() {
	}

	/** CBC asks its controller to take the cannon apart (a failed cannon, CBC's own paths). */
	@Override
	public void disassemble() {
		disassembleGun();
	}

	@Override
	public BlockPos getDismountPositionForContraption(PitchOrientedContraptionEntity entity) {
		return worldPosition.relative(facing().getOpposite()).above();
	}

	@Override
	public BlockState getControllerState() {
		return getBlockState();
	}

	// ---- tick -----------------------------------------------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		if (toggleNextTick && level instanceof ServerLevel sl) {
			toggleNextTick = false;
			ServerPlayer p = toggleBy == null ? null : sl.getServer().getPlayerList().getPlayer(toggleBy);
			toggleBy = null;
			Component said;
			if (running) {
				disassembleGun();
				said = msg("put_back");
			} else {
				said = assembleGun();
			}
			if (p != null) {
				p.displayClientMessage(said, true);
			}
		}
		if (assembleNextTick && level instanceof ServerLevel) {
			assembleNextTick = false;
			if (!running && TurretFrames.ringAt(level, worldPosition) == null) {
				assembleGun();
			}
		}
		if (!level.isClientSide() && (level.getGameTime() + worldPosition.asLong()) % SUPPORT_TICKS == 0L && getBlockState().hasProperty(TurretRegistry.SUPPORT)) {
			// the support arm follows the sight beside the gun (a sight stands diagonally of this block: no neighbour update
			// reaches it, so it is looked for) - also while a turret carries the block (user 11-19: a turret activated before an
			// update kept its old arm until it was stowed): the sight and the seat are live blocks at their built places, so
			// the same cells are read, and the stand-in the turret's part draws is given the new state as well.
			TurretSupport want = TurretSupport.detect(level, worldPosition, facing());
			boolean side = want.overSeat(level, worldPosition, facing());
			BlockState now = getBlockState();
			if (want != now.getValue(TurretRegistry.SUPPORT) || side != now.getValue(TurretRegistry.SUPPORT_SIDE)) {
				BlockState next = now.setValue(TurretRegistry.SUPPORT, want).setValue(TurretRegistry.SUPPORT_SIDE, side);
				boolean carried = now.getValue(TurretRegistry.CARRIED);
				level.setBlock(worldPosition, next, carried ? 2 | 16 : 3);
				TurretRingBlockEntity ring = carried ? TurretFrames.ringAt(level, worldPosition) : null;
				if (ring != null) {
					ring.refreshStandIn(worldPosition, next.setValue(TurretRegistry.CARRIED, false));
				}
			}
		}
		if (!level.isClientSide() && level.getGameTime() % 100L == 0L && getBlockState().hasProperty(TurretRegistry.CARRIED)
				&& getBlockState().getValue(TurretRegistry.CARRIED) && TurretFrames.ringAt(level, worldPosition) == null) {
			// marked carried but no active turret carries it (its ring was lost some other way): seen again
			level.setBlock(worldPosition, getBlockState().setValue(TurretRegistry.CARRIED, false), 2 | 16);
		}
		if (!running) {
			return;
		}
		boolean client = level.isClientSide();
		CraneRigFollow f = follow;
		if (client && f != null) {
			f.tick(servo);
		} else {
			servo.step();
		}
		PitchOrientedContraptionEntity g = gun();
		if (g != null) {
			pose(g, false);
		}
		if (client) {
			return;
		}
		if (level instanceof ServerLevel sl) {
			gunBallastTick(sl, g);
		}
		if (g != null && level instanceof ServerLevel sl && g.getContraption() instanceof AbstractMountedCannonContraption cannon) {
			// P3T L3: a held trigger whose writer lost the turret (a higher writer took it, it stows) is let go at once
			if (triggerUntil != Long.MIN_VALUE) {
				boolean[] st = turretState();
				if (TurretLeaseRules.triggerLost(lease(), triggerWho, sl.getGameTime(), st[0], st[1])) {
					triggerUntil = Long.MIN_VALUE;
					countUntil = Math.min(countUntil, sl.getGameTime() + TurretLeaseRules.COUNT_GRACE);
				}
			}
			trigger(sl, g, cannon);   // H2: the trigger let go when its hold runs out; also after a reload
			int ammo = autoAmmo(cannon);
			if (ammo >= 0) {
				shots += TurretLeaseRules.autoShots(lastAmmo, ammo, sl.getGameTime(), countUntil);
				lastAmmo = ammo;
			}
		}
		boolean moving = servo.moving();
		if (moving && ++syncAge >= SYNC_TICKS || !moving && wasMoving) {
			syncAge = 0;
			setChanged();
			sendData();
		}
		wasMoving = moving;
	}

	// ---- save / sync ----------------------------------------------------------------------------------------------------

	@Override
	protected void write(CompoundTag compound, boolean clientPacket) {
		super.write(compound, clientPacket);
		if (clientPacket && level != null) {
			compound.putLong(NBT_TIME, level.getGameTime());
		}
		compound.putBoolean(NBT_RUNNING, running);
		if (running && !clientPacket) {
			compound.putInt(NBT_RATE, builtRateRaw);
			if (gunMass > 0.0) {
				compound.putDouble("GunBallastMass", gunMass);
				net.minecraft.nbt.ListTag rel = new net.minecraft.nbt.ListTag();
				for (double v : gunRel) {
					rel.add(net.minecraft.nbt.DoubleTag.valueOf(v));
				}
				compound.put("GunBallastRel", rel);
			}
		}
		if (running) {
			CompoundTag t = new CompoundTag();
			t.putDouble("V", servo.value(0));
			t.putDouble("T", servo.target(0));
			t.putDouble("S", servo.speed(0));
			t.putDouble("H", servo.max(0));
			compound.put(NBT_PITCH, t);
		}
	}

	@Override
	protected void read(CompoundTag compound, boolean clientPacket) {
		super.read(compound, clientPacket);
		boolean was = running;
		running = compound.getBoolean(NBT_RUNNING);
		if (!clientPacket) {
			net.minecraft.nbt.ListTag rel = compound.getList("GunBallastRel", Tag.TAG_DOUBLE);
			double m = running ? compound.getDouble("GunBallastMass") : 0.0;
			boolean ok = m > 0.0 && Double.isFinite(m) && rel.size() == 3 && Double.isFinite(rel.getDouble(0) + rel.getDouble(1) + rel.getDouble(2));
			gunMass = ok ? m : 0.0;
			gunRel = ok ? new double[] {rel.getDouble(0), rel.getDouble(1), rel.getDouble(2)} : new double[3];
		}
		if (!running) {
			servo = freshServo(ELEVATE);
			follow = null;
			return;
		}
		if (!clientPacket && compound.contains(NBT_RATE, Tag.TAG_INT)) {
			builtRateRaw = Math.max(0, Math.min(15, compound.getInt(NBT_RATE)));
			builtRate = builtRateRaw > 0 ? builtRateRaw : RATE_FALLBACK;
		}
		CompoundTag t = compound.contains(NBT_PITCH, Tag.TAG_COMPOUND) ? compound.getCompound(NBT_PITCH) : new CompoundTag();
		double high = t.contains("H", Tag.TAG_DOUBLE) ? t.getDouble("H") : ELEVATE;
		CraneRigServo got = freshServo(Double.isFinite(high) ? Math.max(0.0, Math.min(90.0, high)) : ELEVATE);
		got.load(0, num(t, "V"), num(t, "T"), num(t, "S"), Double.NaN, Double.NaN);
		long serverTime = compound.contains(NBT_TIME, Tag.TAG_LONG) ? compound.getLong(NBT_TIME) : CraneRigFollow.NO_TIME;
		if (clientPacket && was) {
			servo.resync(got, false);
			if (follow == null) {
				follow = new CraneRigFollow();
			}
			follow.onPacket(got, serverTime, System.nanoTime());
		} else {
			servo = got;
			if (clientPacket) {
				follow = new CraneRigFollow();
				follow.onPacket(got.copy(), serverTime, System.nanoTime());
			}
		}
	}

	private static double num(CompoundTag t, String key) {
		return t.contains(key, Tag.TAG_DOUBLE) ? t.getDouble(key) : Double.NaN;
	}
}
