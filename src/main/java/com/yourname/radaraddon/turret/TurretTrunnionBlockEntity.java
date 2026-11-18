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
 * block entity's own update packet. Saved: {@code TrunnionRunning}, {@code TrunnionPitch}. Top-level class.
 */
public class TurretTrunnionBlockEntity extends SmartBlockEntity implements ControlPitchContraption.Block {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
	static final String NBT_RUNNING = "TrunnionRunning", NBT_PITCH = "TrunnionPitch", NBT_TIME = "TrunnionTime";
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

	/** For the ship store / blueprint code (review B1; found by name, as on Create's bearings): a gun is assembled. */
	public boolean isAssembled() {
		return running;
	}

	/** For the ship store / blueprint code: the gun assembled again from this block entity's next tick (nothing when it is). */
	public void assemble() {
		if (!running) {
			toggleNextTick = true;
			toggleBy = null;
		}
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

	/** Elevate to {@code deg} at {@code rateDps} (NaN: keep the speed); clamped to the limits. False: no gun, or not finite. */
	public boolean command(double deg, double rateDps) {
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

	/** Stop elevating where it is. */
	public void halt() {
		if (running && level != null && !level.isClientSide() && servo.moving()) {
			servo.setTarget(0, servo.value(0));
			commanded();
		}
	}

	/** CBC's own fire: true when the gun's fireShot ran (whether a round left is CBC's business: load, squib, failure). */
	public boolean fire() {
		PitchOrientedContraptionEntity g = gun();
		if (g == null || !(level instanceof ServerLevel sl) || !(g.getContraption() instanceof AbstractMountedCannonContraption cannon)) {
			return false;
		}
		try {
			cannon.fireShot(sl, g);
			return true;
		} catch (RuntimeException e) {
			LOG.warn("[turret] trunnion {}: fireShot failed", worldPosition.toShortString(), e);
			return false;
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
			if (along.getAxis().isHorizontal() && along.getAxis() != facing().getAxis()) {
				return msg("axis", Component.translatable("radaraddon.direction." + facing().getName()));
			}
			cannon.removeBlocksFromWorld(sl, BlockPos.ZERO);
			PitchOrientedContraptionEntity e = PitchOrientedContraptionEntity.create(sl, cannon, along, this);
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
		running = false;
		if (g != null) {
			try {
				servo.snapTo(0, 0.0);
				poseBuilt(g);
				g.setDeltaMovement(Vec3.ZERO);
				g.disassemble();
			} catch (RuntimeException e) {
				LOG.error("[turret] trunnion {}: putting the cannon back failed", worldPosition.toShortString(), e);
			}
		}
		gun = new WeakReference<>(null);
		servo = freshServo(ELEVATE);
		follow = null;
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
		if (!running) {
			servo = freshServo(ELEVATE);
			follow = null;
			return;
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
