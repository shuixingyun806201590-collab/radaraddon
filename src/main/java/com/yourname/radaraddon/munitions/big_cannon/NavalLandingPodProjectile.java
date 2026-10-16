package com.yourname.radaraddon.munitions.big_cannon;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.WeaponFlightChunkSupport;
import com.yourname.radaraddon.cannon.naval.NavalCannonIds;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonProjectilePropertiesComponent;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.InertBigCannonProjectileProperties;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;
import rbasamoyai.createbigcannons.munitions.config.components.EntityDamagePropertiesComponent;
import org.jetbrains.annotations.Nullable;

import javax.annotation.Nonnull;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.UUID;

/**
 * 炮射登陆仓：4 座、飞行视角跟随、落地停车、穿 1～5 层 3×3。
 */
public class NavalLandingPodProjectile extends AbstractBigCannonProjectile {

	private static final MethodHandle CBC_DEFINE_SYNCHED_DATA;
	private static final EntityDataAccessor<Float> CBC_PROJECTILE_MASS;
	private static final EntityDataAccessor<ItemStack> CBC_TRACER;
	private static final EntityDataAccessor<Boolean> DATA_LANDED =
			SynchedEntityData.defineId(NavalLandingPodProjectile.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> DATA_CRADLED =
			SynchedEntityData.defineId(NavalLandingPodProjectile.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Byte> DATA_PEN =
			SynchedEntityData.defineId(NavalLandingPodProjectile.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Integer> DATA_LAND_LEFT =
			SynchedEntityData.defineId(NavalLandingPodProjectile.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> DATA_EXPERIENCE =
			SynchedEntityData.defineId(NavalLandingPodProjectile.class, EntityDataSerializers.BOOLEAN);

	private static final int MUZZLE_GRACE_TICKS = 5;
	public static final float SIT_EYE = NavalLandingPodSeats.SIT_EYE;

	private UUID podId;
	private int orphanTicks;
	private int landedTicks;
	private boolean allowDismount;
	private int dismountLeft;
	private boolean transferred;
	private int transferTries;
	private BlockPos blockAnchor;
	private int trackedContraptionId;
	private BlockPos trackedCannon;

	static {
		MethodHandle mh = null;
		Class<?>[] hosts = {
				AbstractBigCannonProjectile.class,
				rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
		};
		String[] names = { "defineSynchedData", "m_8097_" };
		outer:
		for (Class<?> host : hosts) {
			for (String name : names) {
				try {
					Method m = host.getDeclaredMethod(name);
					m.setAccessible(true);
					mh = MethodHandles.lookup().unreflectSpecial(m, NavalLandingPodProjectile.class);
					break outer;
				} catch (Throwable ignored) {
				}
			}
		}
		if (mh == null) {
			System.err.println("[雷达附属] 登陆仓无法挂钩 AbstractBigCannonProjectile.defineSynchedData");
		}
		CBC_DEFINE_SYNCHED_DATA = mh;

		EntityDataAccessor<Float> mass = null;
		try {
			for (Field f : rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class.getDeclaredFields()) {
				if (Modifier.isStatic(f.getModifiers()) && f.getType() == EntityDataAccessor.class) {
					f.setAccessible(true);
					EntityDataAccessor<?> accessor = (EntityDataAccessor<?>) f.get(null);
					if (accessor != null && accessor.getSerializer() == EntityDataSerializers.FLOAT) {
						mass = (EntityDataAccessor<Float>) accessor;
						break;
					}
				}
			}
		} catch (Exception ignored) {
		}
		CBC_PROJECTILE_MASS = mass;

		EntityDataAccessor<ItemStack> tracer = null;
		try {
			for (Field f : AbstractBigCannonProjectile.class.getDeclaredFields()) {
				if (Modifier.isStatic(f.getModifiers()) && f.getType() == EntityDataAccessor.class) {
					f.setAccessible(true);
					EntityDataAccessor<?> accessor = (EntityDataAccessor<?>) f.get(null);
					if (accessor != null && accessor.getSerializer() == EntityDataSerializers.ITEM_STACK) {
						tracer = (EntityDataAccessor<ItemStack>) accessor;
						break;
					}
				}
			}
		} catch (Exception ignored) {
		}
		CBC_TRACER = tracer;
	}

	public NavalLandingPodProjectile(EntityType<? extends NavalLandingPodProjectile> type, Level level) {
		super(type, level);
	}

	@Override
	protected void defineSynchedData() {
		boolean parentOk = false;
		if (CBC_DEFINE_SYNCHED_DATA != null) {
			try {
				CBC_DEFINE_SYNCHED_DATA.invoke(this);
				parentOk = true;
			} catch (Throwable ignored) {
			}
		}
		if (!parentOk && CBC_PROJECTILE_MASS != null) {
			try {
				this.entityData.define(CBC_PROJECTILE_MASS, 0.0f);
			} catch (IllegalArgumentException ignored) {
			}
		}
		if (CBC_TRACER != null) {
			try {
				this.entityData.define(CBC_TRACER, ItemStack.EMPTY);
			} catch (IllegalArgumentException ignored) {
			}
		}
		this.entityData.define(DATA_LANDED, false);
		this.entityData.define(DATA_CRADLED, false);
		this.entityData.define(DATA_PEN, (byte) 1);
		this.entityData.define(DATA_LAND_LEFT, 0);
		this.entityData.define(DATA_EXPERIENCE, false);
	}

	private boolean isLeavingBarrel() {
		return this.tickCount < MUZZLE_GRACE_TICKS;
	}

	private static boolean isCannonStructure(@Nullable BlockState state) {
		if (state == null) {
			return false;
		}
		Block block = state.getBlock();
		return block instanceof BigCannonBlock || NavalCannonIds.isNavalBlock(block);
	}

	public boolean isLanded() {
		return this.entityData.get(DATA_LANDED);
	}

	public boolean isCradled() {
		return this.entityData.get(DATA_CRADLED);
	}

	public boolean isInFlight() {
		return !this.isLanded() && !this.isCradled();
	}

	public boolean isExperienceRide() {
		return this.entityData.get(DATA_EXPERIENCE);
	}

	public void setExperienceRide(boolean experience) {
		this.entityData.set(DATA_EXPERIENCE, experience);
	}

	public boolean mustKeepRiders() {
		return NavalLandingPodOps.shouldKeepRiders(this);
	}

	public void permitDismount() {
		this.allowDismount = true;
		int n = this.getPassengers().size();
		this.dismountLeft = Math.max(1, n);
	}

	public boolean isDismountAllowed() {
		return this.allowDismount;
	}

	public boolean consumeDismountPermit() {
		if (!this.allowDismount || this.dismountLeft <= 0) {
			return false;
		}
		this.dismountLeft--;
		if (this.dismountLeft <= 0) {
			this.allowDismount = false;
		}
		return true;
	}

	public void setBlockAnchor(@Nullable BlockPos pos) {
		this.blockAnchor = pos == null ? null : pos.immutable();
	}

	public BlockPos blockAnchor() {
		return this.blockAnchor != null ? this.blockAnchor : this.blockPosition();
	}

	public int getPen() {
		return NavalLandingPodOps.clampPen(this.entityData.get(DATA_PEN));
	}

	public void setPen(int layers) {
		this.entityData.set(DATA_PEN, (byte) NavalLandingPodOps.clampPen(layers));
	}

	public void setLanded(boolean landed) {
		this.entityData.set(DATA_LANDED, landed);
	}

	public void setCradled(boolean cradled) {
		this.entityData.set(DATA_CRADLED, cradled);
	}

	@Nullable
	public UUID getPodId() {
		return this.podId;
	}

	public void setPodId(@Nullable UUID id) {
		this.podId = id;
	}

	public int trackedContraptionId() {
		return this.trackedContraptionId;
	}

	public void setTrackedContraptionId(int id) {
		this.trackedContraptionId = id;
	}

	@Nullable
	public BlockPos trackedCannonPos() {
		return this.trackedCannon;
	}

	public void setTrackedCannonPos(@Nullable BlockPos pos) {
		this.trackedCannon = pos;
	}

	public boolean canTakePassenger() {
		return this.getPassengers().size() < NavalLandingPodOps.MAX_SEATS;
	}

	public void enterCradle() {
		this.setCradled(true);
		this.setLanded(false);
		this.setInvisible(true);
		this.setNoGravity(true);
		this.noPhysics = true;
		this.setDeltaMovement(Vec3.ZERO);
		NavalLandingPodOps.registerCradle(this);
	}

	public void enterLanded() {
		boolean first = !this.isLanded();
		Vec3 pose = this.poseDir();
		this.setLanded(true);
		this.setCradled(false);
		this.setInvisible(false);
		this.setNoGravity(true);
		this.noPhysics = true;
		this.setDeltaMovement(Vec3.ZERO);
		this.setOrientation(pose);
		this.lookAlong(pose);
		if (first) {
			this.landedTicks = 0;
			this.setLandLeft(NavalLandingPodOps.LANDED_LIFE_TICKS);
		}
	}

	private void expireLanded() {
		this.permitDismount();
		this.ejectPassengers();
		this.playSound(net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH, 0.9f, 0.85f);
		this.discard();
	}

	public int landLeftTicks() {
		return Math.max(0, this.entityData.get(DATA_LAND_LEFT));
	}

	private void setLandLeft(int ticks) {
		this.entityData.set(DATA_LAND_LEFT, Math.max(0, ticks));
	}

	/**
	 * 飞行/落地朝向：落地冻结撞击姿态，不再强制朝上。速度归零时 CBC 会把朝向当成 (0,-1,0)。
	 */
	public Vec3 poseDir() {
		Vec3 o = super.getOrientation();
		if (o != null && o.lengthSqr() > 1.0e-8) {
			return o.normalize();
		}
		Vec3 v = this.getDeltaMovement();
		if (v.lengthSqr() > 1.0e-8) {
			return v.normalize();
		}
		return this.fromLook();
	}

	private Vec3 fromLook() {
		double yaw = Math.toRadians(this.getYRot());
		double pitch = Math.toRadians(this.getXRot());
		double cp = Math.cos(pitch);
		Vec3 d = new Vec3(Math.sin(yaw) * cp, Math.sin(pitch), Math.cos(yaw) * cp);
		if (d.lengthSqr() < 1.0e-12) {
			return new Vec3(0.0, -1.0, 0.0);
		}
		return d.normalize();
	}

	private void holdLandedPose() {
		Vec3 pose = this.poseDir();
		this.setOrientation(pose);
		this.lookAlong(pose);
	}

	@Override
	public void tick() {
		if (this.isCradled()) {
			this.tickCradle();
			this.alignRiders();
			return;
		}
		if (this.isLanded()) {
			this.holdLandedPose();
			this.setDeltaMovement(Vec3.ZERO);
			this.noPhysics = true;
			if (!this.level().isClientSide()) {
				this.landedTicks++;
				int left = NavalLandingPodOps.LANDED_LIFE_TICKS - this.landedTicks;
				if (left <= 0) {
					this.expireLanded();
					return;
				}
				if (this.landedTicks == 1 || this.landedTicks % 20 == 0) {
					this.setLandLeft(left);
				}
			}
			this.baseTick();
			this.alignRiders();
			return;
		}
		if (!this.level().isClientSide() && !this.isExperienceRide()
				&& this.getPassengers().isEmpty() && this.transferTries < 60) {
			this.transferTries++;
			// 重试只按自己的 PodId 找原舱；没 PodId 的认领只在出膛那一刻（onJoin）做。
			NavalLandingPodOps.transferRiders(this.level(), this, false);
			if (!this.transferred) {
				this.transferred = true;
				this.ignoreNearbyCannon(this.level());
			}
		}
		if (!this.level().isClientSide()) {
			BreadMissileVsSafety.rememberLaunchContext(this);
		}
		boolean clearing = this.clearingLauncher();
		Vec3 launchVel = this.getDeltaMovement();
		if (clearing) {
			this.noPhysics = true;
		} else {
			this.noPhysics = false;
		}
		super.tick();
		if (!this.level().isClientSide() && !this.isLanded() && !this.isCradled()) {
			if (this.stoppedOnImpact()) {
				this.enterLanded();
			} else if (clearing) {
				this.keepClearOfLauncher(launchVel);
			} else if (this.isInGround()) {
				this.enterLanded();
			}
		}
		this.lookAlongMotion();
		this.alignRiders();
		if (this.level() instanceof ServerLevel sl && !this.getPassengers().isEmpty()) {
			WeaponFlightChunkSupport.pulse(sl, this);
		}
	}

	private void tickCradle() {
		this.baseTick();
		this.setDeltaMovement(Vec3.ZERO);
		this.noPhysics = true;
		this.setInvisible(true);
		if (this.level().isClientSide()) {
			return;
		}
		NavalLandingPodOps.registerCradle(this);
		if (this.getPassengers().isEmpty() && this.tickCount > 40) {
			NavalLandingPodOps.unregisterCradle(this);
			this.discard();
			return;
		}
		BlockPos anchorPos = this.blockAnchor();
		if (ExistingBlockEntities.blockState(this.level(), anchorPos).getBlock() instanceof NavalLandingPodBlock) {
			Vec3 at = NavalLandingPodOps.toWorld(this.level(), Vec3.atCenterOf(anchorPos));
			if (at != null) {
				// 锚点保持方块原坐标（船上是船坞格）；只把实体挪到世界坐标。
				this.orphanTicks = 0;
				this.snapCradleTo(at, anchorPos);
				return;
			}
		}
		Vec3 anchor = NavalLandingPodOps.findAnchor(this.level(), this);
		if (anchor != null) {
			this.orphanTicks = 0;
			BlockPos stored = this.blockAnchor();
			if (ExistingBlockEntities.blockState(this.level(), stored).getBlock() instanceof NavalLandingPodBlock) {
				// findAnchor 搜到了地上/船上的方块仓并记下了它的原坐标
				this.snapCradleTo(anchor, stored);
			} else {
				// 跟着炮膛/装配体走：锚点就是当前世界位置（与旧行为一致）
				this.snapCradleTo(anchor, BlockPos.containing(anchor));
				this.setBlockAnchor(null);
			}
			return;
		}
		this.orphanTicks++;
		if (this.orphanTicks > NavalLandingPodOps.CRADLE_ORPHAN_TICKS) {
			if (!this.getPassengers().isEmpty()) {
				this.orphanTicks = NavalLandingPodOps.CRADLE_ORPHAN_TICKS;
				return;
			}
			this.permitDismount();
			this.ejectPassengers();
			NavalLandingPodOps.unregisterCradle(this);
			this.discard();
		}
	}

	/** 只挪实体到世界坐标；不改方块锚点（船上锚点是船坞格，改成世界格第二 tick 就丢了）。 */
	private void snapCradleTo(Vec3 at, BlockPos look) {
		this.setPos(at.x, at.y, at.z);
		this.lookAlongBlock(look);
	}

	private void lookAlongBlock(BlockPos pos) {
		BlockState state = ExistingBlockEntities.blockState(this.level(), pos);
		if (state == null || !state.hasProperty(BlockStateProperties.FACING)) {
			return;
		}
		Direction facing = state.getValue(BlockStateProperties.FACING);
		this.lookAlong(new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ()));
	}

	private void lookAlongMotion() {
		Vec3 v = this.getDeltaMovement();
		if (v.lengthSqr() < 1.0e-8) {
			return;
		}
		this.lookAlong(v);
	}

	private void lookAlong(Vec3 dir) {
		if (dir == null || dir.lengthSqr() < 1.0e-12) {
			return;
		}
		Vec3 n = dir.normalize();
		float yaw = (float) (Mth.atan2(n.x, n.z) * (180.0 / Math.PI));
		float pitch = (float) (Mth.atan2(n.y, n.horizontalDistance()) * (180.0 / Math.PI));
		this.setYRot(yaw);
		this.setXRot(pitch);
		this.yRotO = yaw;
		this.xRotO = pitch;
	}

	private void alignRiders() {
		float yaw = this.getYRot();
		for (Entity rider : this.getPassengers()) {
			if (rider == null) {
				continue;
			}
			if (rider instanceof LivingEntity living) {
				living.yBodyRot = yaw;
				living.yBodyRotO = yaw;
			}
			NavalLandingPodOps.holdRider(rider);
		}
	}

	@Override
	protected void positionRider(Entity passenger, Entity.MoveFunction callback) {
		if (!this.hasPassenger(passenger)) {
			return;
		}
		int i = this.getPassengers().indexOf(passenger);
		if (i < 0) {
			return;
		}
		Vec3 seat = NavalLandingPodSeats.worldCushion(this, i);
		double py = seat.y + SIT_EYE - passenger.getEyeHeight();
		callback.accept(passenger, seat.x, py, seat.z);
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return passenger instanceof Player && this.getPassengers().size() < NavalLandingPodOps.MAX_SEATS;
	}

	@Override
	@Nullable
	public LivingEntity getControllingPassenger() {
		return null;
	}

	@Override
	public double getPassengersRidingOffset() {
		return 0.0;
	}

	@Override
	public boolean shouldRiderSit() {
		return true;
	}

	@Override
	public boolean isPickable() {
		return this.isLanded() || this.isCradled() || this.isExperienceRide();
	}

	@Override
	public boolean canBeCollidedWith() {
		return this.isLanded();
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean canBeRiddenUnderFluidType(net.minecraftforge.fluids.FluidType type, Entity rider) {
		return true;
	}

	@Override
	public boolean canRiderInteract() {
		return this.isLanded() || this.isCradled() || this.isExperienceRide();
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		BlockPos origin = this.blockPosition();
		for (int dy = 0; dy <= 4; dy++) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos at = origin.relative(d).above(dy);
				Vec3 found = DismountHelper.findSafeDismountLocation(passenger.getType(), this.level(), at, false);
				if (found != null) {
					return found;
				}
			}
		}
		return new Vec3(this.getX(), this.getY() + this.getBbHeight() + 0.35, this.getZ());
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand) {
		if (player == null || hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (this.hasPassenger(player) && NavalLandingPodOps.canVoluntaryExit(this)) {
			if (this.level().isClientSide()) {
				return InteractionResult.SUCCESS;
			}
			return NavalLandingPodOps.tryDismount(this, player)
					? InteractionResult.SUCCESS : InteractionResult.FAIL;
		}
		if (!player.getItemInHand(hand).isEmpty()) {
			return InteractionResult.PASS;
		}
		if (player.isShiftKeyDown() && !this.hasPassenger(player)) {
			NavalLandingPodOps.cyclePenOn(this, player);
			return InteractionResult.sidedSuccess(this.level().isClientSide());
		}
		if (this.hasPassenger(player)) {
			if (this.level().isClientSide()) {
				return InteractionResult.SUCCESS;
			}
			if (NavalLandingPodOps.inBoardGrace(player)) {
				return InteractionResult.SUCCESS;
			}
			if (player.isShiftKeyDown()) {
				NavalLandingPodOps.cyclePenOn(this, player);
				return InteractionResult.SUCCESS;
			}
			return NavalLandingPodOps.tryDismount(this, player)
					? InteractionResult.SUCCESS : InteractionResult.FAIL;
		}
		if (this.isInFlight()) {
			return InteractionResult.PASS;
		}
		if (!this.canTakePassenger()) {
			return InteractionResult.FAIL;
		}
		if (!this.level().isClientSide()) {
			if (player.startRiding(this, true)) {
				NavalLandingPodOps.holdRider(player);
				NavalLandingPodOps.markBoarded(player);
			}
		}
		return InteractionResult.sidedSuccess(this.level().isClientSide());
	}

	/**
	 * 出膛：人还在本舰盒子或炮管里时继续飞。空 AABB 不算落地，本舰方块不停车。
	 */
	private boolean clearingLauncher() {
		if (this.isExperienceRide() || this.level() == null) {
			return false;
		}
		if (BreadMissileVsSafety.occupyingLaunchShip(this) || BreadMissileVsSafety.stillInsideLaunchShip(this)) {
			return true;
		}
		BlockState here = ExistingBlockEntities.blockState(this.level(), this.blockPosition());
		return isCannonStructure(here) || here.getBlock() instanceof NavalLandingPodBlock;
	}

	private boolean stoppedOnImpact() {
		if (!this.isInGround() || this.level() == null) {
			return false;
		}
		BlockState here = ExistingBlockEntities.blockState(this.level(), this.blockPosition());
		if (com.yourname.radaraddon.munitions.WeaponSolids.passesThrough(here)
				|| isCannonStructure(here) || here.getBlock() instanceof NavalLandingPodBlock) {
			return false;
		}
		return true;
	}

	private void keepClearOfLauncher(Vec3 launchVel) {
		this.clearOwnInGround();
		if (launchVel != null && launchVel.lengthSqr() > 1.0e-8) {
			this.setDeltaMovement(launchVel);
		}
		this.noPhysics = true;
		this.hasImpulse = true;
	}

	private void clearOwnInGround() {
		for (Class<?> c = this.getClass(); c != null; c = c.getSuperclass()) {
			try {
				java.lang.reflect.Field f = c.getDeclaredField("inGround");
				f.setAccessible(true);
				f.setBoolean(this, false);
				return;
			} catch (NoSuchFieldException ignored) {
			} catch (Throwable ignored) {
				return;
			}
		}
	}

	private void ignoreNearbyCannon(Level level) {
		if (level == null) {
			return;
		}
		for (AbstractContraptionEntity ce : level.getEntitiesOfClass(
				AbstractContraptionEntity.class, this.getBoundingBox().inflate(12.0))) {
			if (ce != null && ce.isAlive()) {
				this.addUntouchableEntity(ce, MUZZLE_GRACE_TICKS + 2);
			}
		}
		for (NavalLandingPodProjectile other : level.getEntitiesOfClass(
				NavalLandingPodProjectile.class, this.getBoundingBox().inflate(8.0))) {
			if (other != null && other != this && other.isAlive()) {
				this.addUntouchableEntity(other, MUZZLE_GRACE_TICKS + 2);
			}
		}
	}

	@Override
	public boolean canHitEntity(Entity target) {
		if (target == null || this.hasPassenger(target) || target.getVehicle() == this) {
			return false;
		}
		if (this.isLanded() || this.isCradled() || this.isLeavingBarrel()) {
			return false;
		}
		if (target instanceof AbstractContraptionEntity || target instanceof NavalLandingPodProjectile) {
			return false;
		}
		return super.canHitEntity(target);
	}

	@Override
	protected boolean onHitEntity(Entity entity, ProjectileContext projectileContext) {
		if (entity == null || this.hasPassenger(entity) || entity.getVehicle() == this) {
			return false;
		}
		return false;
	}

	@Override
	protected boolean onImpactFluid(ProjectileContext projectileContext, BlockState blockState,
			net.minecraft.world.level.material.FluidState fluidState, Vec3 impactPos, BlockHitResult fluidHitResult) {
		if (this.isCradled() || this.isLanded() || isCannonStructure(blockState) || this.clearingLauncher()) {
			return false;
		}
		if (!this.level().isClientSide() && this.isInFlight()) {
			this.setPos(impactPos.x, impactPos.y, impactPos.z);
			this.enterLanded();
		}
		return true;
	}

	@Override
	protected AbstractCannonProjectile.ImpactResult calculateBlockPenetration(
			ProjectileContext projectileContext, BlockState state, BlockHitResult blockHitResult) {
		if (this.isLanded() || this.isCradled()) {
			return new AbstractCannonProjectile.ImpactResult(
					AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false);
		}
		if (isCannonStructure(state) || (state != null && state.getBlock() instanceof NavalLandingPodBlock)) {
			return new AbstractCannonProjectile.ImpactResult(
					AbstractCannonProjectile.ImpactResult.KinematicOutcome.PENETRATE, false);
		}
		if (this.clearingLauncher()
				|| NavalLandingPodOps.onLaunchShip(this.level(), blockHitResult.getBlockPos(), this)) {
			return new AbstractCannonProjectile.ImpactResult(
					AbstractCannonProjectile.ImpactResult.KinematicOutcome.PENETRATE, false);
		}
		if (state != null && state.getDestroySpeed(this.level(), blockHitResult.getBlockPos()) < 0.0F) {
			this.enterLanded();
			return new AbstractCannonProjectile.ImpactResult(
					AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false);
		}
		int layers = this.getPen();
		Direction face = blockHitResult.getDirection();
		NavalShellBreach.punchLayers(this.level(), blockHitResult.getBlockPos(), face, layers);
		Direction inward = face.getOpposite();
		BlockPos dest = blockHitResult.getBlockPos().relative(inward, Math.max(0, layers - 1));
		this.setPos(dest.getX() + 0.5, dest.getY() + 0.5, dest.getZ() + 0.5);
		this.enterLanded();
		return new AbstractCannonProjectile.ImpactResult(
				AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false);
	}

	@Override
	public BlockState getRenderedBlockState() {
		return NavalFuzedShellProjectile.facingNorth(RadarAddonMod.NAVAL_LANDING_POD_BLOCK.get());
	}

	@Override
	public void onRemovedFromWorld() {
		NavalLandingPodOps.unregisterCradle(this);
		super.onRemovedFromWorld();
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		super.addAdditionalSaveData(tag);
		tag.putBoolean("Landed", this.isLanded());
		tag.putBoolean("Cradled", this.isCradled());
		tag.putBoolean("ExperienceRide", this.isExperienceRide());
		tag.putByte("PenLayers", (byte) this.getPen());
		tag.putInt("LandedTicks", this.landedTicks);
		if (this.podId != null) {
			tag.putUUID("PodId", this.podId);
		}
		if (this.blockAnchor != null) {
			tag.putInt("AnchorX", this.blockAnchor.getX());
			tag.putInt("AnchorY", this.blockAnchor.getY());
			tag.putInt("AnchorZ", this.blockAnchor.getZ());
		}
		if (this.trackedContraptionId != 0) {
			tag.putInt("TrackedContraption", this.trackedContraptionId);
		}
		if (this.trackedCannon != null) {
			tag.putInt("CannonX", this.trackedCannon.getX());
			tag.putInt("CannonY", this.trackedCannon.getY());
			tag.putInt("CannonZ", this.trackedCannon.getZ());
		}
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		super.readAdditionalSaveData(tag);
		this.setLanded(tag.getBoolean("Landed"));
		this.setCradled(tag.getBoolean("Cradled"));
		this.setExperienceRide(tag.getBoolean("ExperienceRide"));
		this.setPen(tag.getByte("PenLayers"));
		this.landedTicks = tag.getInt("LandedTicks");
		if (tag.hasUUID("PodId")) {
			this.podId = tag.getUUID("PodId");
		}
		if (tag.contains("AnchorX")) {
			this.blockAnchor = new BlockPos(tag.getInt("AnchorX"), tag.getInt("AnchorY"), tag.getInt("AnchorZ"));
		}
		if (tag.contains("TrackedContraption")) {
			this.trackedContraptionId = tag.getInt("TrackedContraption");
		}
		if (tag.contains("CannonX")) {
			this.trackedCannon = new BlockPos(tag.getInt("CannonX"), tag.getInt("CannonY"), tag.getInt("CannonZ"));
		}
		if (this.isCradled()) {
			this.enterCradle();
		} else if (this.isLanded()) {
			this.enterLanded();
			this.setLandLeft(Math.max(0, NavalLandingPodOps.LANDED_LIFE_TICKS - this.landedTicks));
		}
	}

	@Nonnull
	@Override
	public EntityDamagePropertiesComponent getDamageProperties() {
		return this.getAllProperties().damage();
	}

	@Nonnull
	@Override
	protected BigCannonProjectilePropertiesComponent getBigCannonProjectileProperties() {
		return this.getAllProperties().bigCannonProperties();
	}

	@Nonnull
	@Override
	protected BallisticPropertiesComponent getBallisticProperties() {
		return this.getAllProperties().ballistics();
	}

	protected InertBigCannonProjectileProperties getAllProperties() {
		try {
			InertBigCannonProjectileProperties props = CBCMunitionPropertiesHandlers.INERT_BIG_CANNON_PROJECTILE
					.getPropertiesOf(this);
			if (props != null) {
				return props;
			}
		} catch (Throwable ignored) {
		}
		return new InertBigCannonProjectileProperties(
				BallisticPropertiesComponent.DEFAULT,
				EntityDamagePropertiesComponent.DEFAULT,
				BigCannonProjectilePropertiesComponent.DEFAULT);
	}

	@Override
	public boolean canSquib() {
		return false;
	}

	@Override
	public float minimumChargePower() {
		return 0.0f;
	}

	@Override
	public float addedChargePower() {
		try {
			return super.addedChargePower();
		} catch (Throwable t) {
			return 0.0f;
		}
	}
}
