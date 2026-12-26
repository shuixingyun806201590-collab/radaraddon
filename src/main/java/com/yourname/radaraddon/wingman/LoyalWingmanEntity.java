package com.yourname.radaraddon.wingman;

import com.jozufozu.flywheel.util.transform.TransformStack;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.OrientedContraptionEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity.ContraptionRotationState;
import com.simibubi.create.foundation.utility.VecHelper;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.airborne.AirborneCrewBus;
import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * 机械动力组装件飞行实体。覆盖 {@code tickContraption}：父类无载具会直接 return。
 * 俯仰走 X 轴（机头起落），坡度走 Z（bank），不用 Create 矿车那套把俯仰塞进 Z。
 */
public class LoyalWingmanEntity extends OrientedContraptionEntity {

	private static boolean crashBlastLogged;
	private WingmanMode mode = WingmanMode.HOLD;
	private BlockPos homeRack = BlockPos.ZERO;
	private BlockPos homePivot = BlockPos.ZERO;
	private Direction homeFacing = Direction.SOUTH;
	private boolean homeFacingSet;
	private BlockPos stationPos = BlockPos.ZERO;
	private Vec3 gps = Vec3.ZERO;
	private Vec3 hold = Vec3.ZERO;
	private boolean holdSet;
	private int landCooldown;

	public float course;
	public float bank;
	public float prevBank;
	public int slotIndex;
	public WingmanApproachPhase approach = WingmanApproachPhase.NONE;
	public WingmanBehaviorKind behavior = WingmanBehaviorKind.NONE;
	public boolean fireAsk;
	public int fireAskTicks;
	public long lockShipId;
	/** 最近一次站台 WASD 杆；这几 tick 内锁舰胡萝卜不要盖掉遥控点。 */
	public long lastStickGameTime;
	public boolean orbitPlanValid;
	public boolean orbitOnCircle;
	public double orbitEntryX;
	public double orbitEntryZ;
	public double orbitCx;
	public double orbitCy;
	public double orbitCz;
	public double orbitRadius = 28.0;
	public double orbitHeight = 12.0;
	public float orbitPhase;
	public long orbitLockId;
	public int reacqTicks;
	public int launchTicks;
	public int landLerp;
	public Vec3 landFrom = Vec3.ZERO;
	public float landYaw0;
	public float landPitch0;
	public float landBank0;
	public List<AirborneRadarTarget> lastSearch = List.of();
	public transient long lastRadarScanGameTime = Long.MIN_VALUE;
	public transient Level lastRadarScanLevel;
	public transient com.yourname.radaraddon.block.entity.AesaArrayBlockEntity lastRadarAntenna;
	public transient long radarAntennaBindingKey;
	public int crashTicks;
	public float structureHp = 48f;
	public int forceLandTicks;
	public int landRetry;
	public WingmanPodProfile podProfile = WingmanPodProfile.CRUISE;
	public double cruiseAlt = Double.NaN;
	public int lockEntityId;
	public int stationIff;
	public int lostLinkTicks;
	public long lastLogicGameTime;
	/** 忠诚跟随后一次解析到的舰位；锁还在时禁止回落到站台。 */
	public Vec3 lastLeadWorld = Vec3.ZERO;
	public int lastEnergyPct;
	public int lastPowerFlags;
	public boolean powerLowTold;
	public int powerStored;
	public int powerCap;
	public boolean powerCaptured;

	public LoyalWingmanEntity(EntityType<? extends LoyalWingmanEntity> type, Level world) {
		super(type, world);
		this.setNoGravity(true);
		this.noPhysics = true;
	}

	public LoyalWingmanEntity(net.minecraftforge.network.PlayMessages.SpawnEntity packet, Level world) {
		this(RadarAddonMod.LOYAL_WINGMAN.get(), world);
	}

	public static LoyalWingmanEntity create(Level world, LoyalWingmanContraption contraption, Direction facing) {
		LoyalWingmanEntity entity = new LoyalWingmanEntity(RadarAddonMod.LOYAL_WINGMAN.get(), world);
		entity.setContraption(contraption);
		entity.setInitialOrientation(facing.getAxis().isHorizontal() ? facing : Direction.NORTH);
		entity.startAtYaw(facing.toYRot());
		entity.course = facing.toYRot();
		return entity;
	}

	@Override
	protected void tickContraption() {
		if (this.nonDamageTicks > 0) {
			this.nonDamageTicks--;
		}
		Level level = this.level();
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		this.noPhysics = true;
		this.setNoGravity(true);
		this.setOnGround(false);
		this.prevYaw = this.yaw;
		this.prevPitch = this.pitch;
		this.prevBank = this.bank;
		if (!level.isClientSide) {
			WingmanPower.tick(this);
			if (level instanceof ServerLevel slTick) {
				this.lastLogicGameTime = slTick.getGameTime();
				WingmanChunkTickets.pulse(slTick, this);
			}
			if (!this.holdSet) {
				this.hold = this.position();
				this.holdSet = true;
			}
			if (this.landCooldown > 0) {
				this.landCooldown--;
			}
			if (this.forceLandTicks > 0) {
				this.forceLandTicks--;
			}
			if (!Float.isFinite(this.course)) {
				this.course = this.yaw;
			}
			if (level instanceof ServerLevel sl) {
				WingmanContactRegistry.tick(sl, this);
				tickLostLink(sl);
			}
			if (this.crashTicks > 0) {
				tickCrash();
				if (!this.isRemoved()) {
					this.move(MoverType.SELF, this.getDeltaMovement());
					this.setYRot(Mth.wrapDegrees(this.yaw));
					this.setXRot(Mth.clamp(this.pitch, -85f, 85f));
					this.setYHeadRot(this.bank);
				}
			} else {
				WingmanAirController.tick(this);
				this.move(MoverType.SELF, this.getDeltaMovement());
				this.setYRot(Mth.wrapDegrees(this.yaw));
				this.setXRot(Mth.clamp(this.pitch, -85f, 85f));
				this.setYHeadRot(this.bank);
				if (this.mode == WingmanMode.RTB) {
					tryLandIfClose();
				}
				registerCrew();
				tickRemotePods();
				if ((this.tickCount & 1) == 0) {
					tickNearBlast();
				}
			}
		} else {
			this.yaw = this.getYRot();
			this.pitch = this.getXRot();
			this.bank = this.getYHeadRot();
			this.course = this.yaw;
			WingmanPower.tick(this);
		}
		if (!this.isRemoved()) {
			this.tickActors();
		}
	}

	private void tickRemotePods() {
        WingmanPodServer.tick(this);
    }

	@Override
	public boolean collisionEnabled() {
		return false;
	}

	@Override
	public Vec3 applyRotation(Vec3 localPos, float partialTicks) {
		float b = Mth.rotLerp(partialTicks, this.prevBank, this.bank);
		localPos = VecHelper.rotate(localPos, -this.getViewXRot(partialTicks), Direction.Axis.X);
		localPos = VecHelper.rotate(localPos, b, Direction.Axis.Z);
		localPos = VecHelper.rotate(localPos, this.getViewYRot(partialTicks), Direction.Axis.Y);
		return localPos;
	}

	/**
	 * 光电相机用：旋转跟 {@link #applyRotation} 同一套，锚点按帧插值。
	 * Create {@code toGlobalVector} 只插姿态、锚点永远是 tick 末位置，镜头会领先可见机体。
	 */
	public Vec3 toCameraGlobal(Vec3 localVec, float partialTicks) {
		float t = Mth.clamp(partialTicks, 0f, 1f);
		Vec3 prev = this.toGlobalVector(localVec, t, true);
		Vec3 cur = this.toGlobalVector(localVec, t, false);
		return prev.lerp(cur, t);
	}

	@Override
	public Vec3 reverseRotation(Vec3 localPos, float partialTicks) {
		float b = Mth.rotLerp(partialTicks, this.prevBank, this.bank);
		localPos = VecHelper.rotate(localPos, -this.getViewYRot(partialTicks), Direction.Axis.Y);
		localPos = VecHelper.rotate(localPos, -b, Direction.Axis.Z);
		localPos = VecHelper.rotate(localPos, this.getViewXRot(partialTicks), Direction.Axis.X);
		return localPos;
	}

	@Override
	public ContraptionRotationState getRotationState() {
		ContraptionRotationState crs = new ContraptionRotationState();
		crs.xRotation = this.pitch;
		crs.yRotation = -this.yaw;
		crs.zRotation = this.bank;
		return crs;
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public void applyLocalTransforms(PoseStack matrixStack, float partialTicks) {
		float angleYaw = this.getViewYRot(partialTicks);
		float anglePitch = this.getViewXRot(partialTicks);
		float angleBank = Mth.rotLerp(partialTicks, this.prevBank, this.bank);
		matrixStack.translate(-0.5f, 0.0f, -0.5f);
		TransformStack.cast(matrixStack)
				.nudge(this.getId())
				.centre()
				.rotateY(angleYaw)
				.rotateZ(angleBank)
				.rotateX(-anglePitch)
				.unCentre();
	}

	private void registerCrew() {
		if (!(this.level() instanceof ServerLevel) || this.getContraption() == null) return;
		UUID id = this.getUUID();
		for (var e : this.getContraption().presentBlockEntities.entrySet()) {
			if (e.getValue() instanceof AirborneFcrBlockEntity) {
				AirborneCrewBus.touchFcrEntity(id, e.getKey());
			} else if (e.getValue() instanceof AirborneRadarBlockEntity) {
				AirborneCrewBus.touchRadarEntity(id, e.getKey());
			}
		}
	}

	public WingmanMode getMode() {
		return mode;
	}

	public void setMode(WingmanMode next) {
		if (next == null) next = WingmanMode.HOLD;
		WingmanMode prev = this.mode;
		this.mode = next;
		if (next == WingmanMode.HOLD) {
			this.hold = this.position();
			this.holdSet = true;
			this.approach = WingmanApproachPhase.NONE;
		}
		if (next == WingmanMode.FOLLOW || next == WingmanMode.HOLD || next == WingmanMode.RTB) {
			WingmanOrbit.invalidate(this);
		}
		if (next == WingmanMode.ORBIT && prev != WingmanMode.ORBIT) {
			WingmanOrbit.invalidate(this);
		}
		if (next == WingmanMode.RTB) {
			if (prev != WingmanMode.RTB) {
				this.approach = WingmanApproachPhase.HIGH;
			} else {
				Vec3 home = this.homeWorld();
				double horiz = Math.hypot(this.getX() - home.x, this.getZ() - home.z);
				if (horiz > 18.0) {
					this.approach = WingmanApproachPhase.HIGH;
					this.landLerp = 0;
					tellCrew("§e返航重置：重新进场");
				} else {
					requestForceLand();
				}
			}
		} else {
			this.approach = WingmanApproachPhase.NONE;
		}
		if (next == WingmanMode.FOLLOW) {
			this.behavior = WingmanBehaviorKind.ESCORT;
		} else if (next == WingmanMode.ORBIT) {
			this.behavior = WingmanBehaviorKind.CAP;
		}
	}

	public void setBehavior(WingmanBehaviorKind next) {
		this.behavior = next == null ? WingmanBehaviorKind.NONE : next;
		if (this.behavior == WingmanBehaviorKind.CAP && this.mode != WingmanMode.ORBIT) {
			setMode(WingmanMode.ORBIT);
		} else if (this.behavior == WingmanBehaviorKind.ESCORT && this.mode != WingmanMode.FOLLOW) {
			setMode(WingmanMode.FOLLOW);
		} else if (this.behavior == WingmanBehaviorKind.BINGO) {
			setMode(WingmanMode.RTB);
		} else if (this.behavior == WingmanBehaviorKind.ISR || this.behavior == WingmanBehaviorKind.SHOOTER) {
			if (this.mode == WingmanMode.HOLD) {
				this.mode = WingmanMode.FOLLOW;
			}
		}
	}

	public void setHoldPoint(Vec3 p) {
		this.hold = p == null ? this.position() : p;
		this.holdSet = true;
	}

	public void setHomeRack(BlockPos pos) {
		this.homeRack = pos == null ? BlockPos.ZERO : pos.immutable();
	}

	public void setHomePivot(BlockPos pos) {
		this.homePivot = pos == null ? BlockPos.ZERO : pos.immutable();
	}

	public void setHomeFacing(Direction facing) {
		if (facing != null && facing.getAxis().isHorizontal()) {
			this.homeFacing = facing;
			this.homeFacingSet = true;
		}
	}

	public BlockPos homePivot() {
		return homePivot;
	}

	public Direction homeFacing() {
		return homeFacing == null ? Direction.SOUTH : homeFacing;
	}

	public boolean homeFacingSet() {
		return homeFacingSet;
	}

	public void setStationPos(BlockPos pos) {
		this.stationPos = pos == null ? BlockPos.ZERO : pos.immutable();
	}

	public BlockPos homeRack() {
		return homeRack;
	}

	public BlockPos stationBlock() {
		return stationPos;
	}

	public void setGps(Vec3 p) {
		this.gps = p == null ? Vec3.ZERO : p;
	}

	public Vec3 gpsPoint() {
		return gps;
	}

	public Vec3 holdPoint() {
		return holdSet ? hold : this.position();
	}

	public Vec3 followAnchor() {
		if (this.podProfile == WingmanPodProfile.LOYAL && this.lockShipId != 0L
				&& this.level() instanceof ServerLevel sl) {
			Vec3 p = WingmanSensorTick.navigationPosition(sl, this, this.lockShipId);
			if (p != null) {
				this.lastLeadWorld = p;
				return p;
			}
			if (this.lastLeadWorld != null && this.lastLeadWorld.lengthSqr() > 1.0) {
				return this.lastLeadWorld;
			}
			return this.position();
		}
		if (!(this.level() instanceof ServerLevel sl) || stationPos.equals(BlockPos.ZERO)) {
			return homeWorld();
		}
		Vec3 w = VsShipCache.getBlockWorldPos(sl, stationPos);
		return w != null ? w : Vec3.atCenterOf(stationPos);
	}

	public Vec3 loyalLeadForward() {
		if (this.lockShipId != 0L && this.level() instanceof ServerLevel sl) {
			if (!WingmanSensorTick.friendlyShip(sl, this, this.lockShipId)) {
				var observation = WingmanSensorTick.observation(this, this.lockShipId);
				Vec3 velocity = observation == null ? Vec3.ZERO : new Vec3(observation.vx, 0, observation.vz);
				return velocity.horizontalDistanceSqr() > 1.0e-6 ? velocity.normalize() : stationForward();
			}
			Object ship = VS2ReflectionHelper.getShipById(sl, this.lockShipId);
			if (ship != null) {
				Vec3 f = VS2ReflectionHelper.getShipForward(ship);
				if (f != null && f.horizontalDistanceSqr() > 1.0e-6) {
					return new Vec3(f.x, 0, f.z).normalize();
				}
			}
		}
		return stationForward();
	}

	public Vec3 loyalLeadVelBpt() {
		return loyalLeadVel().scale(0.05);
	}

	public Vec3 loyalLeadVel() {
		if (this.lockShipId != 0L && this.level() instanceof ServerLevel sl) {
			if (!WingmanSensorTick.friendlyShip(sl, this, this.lockShipId)) {
				var observation = WingmanSensorTick.observation(this, this.lockShipId);
				return observation == null ? Vec3.ZERO : new Vec3(observation.vx, observation.vy, observation.vz);
			}
			Object ship = VS2ReflectionHelper.getShipById(sl, this.lockShipId);
			if (ship != null) {
				Vec3 v = VS2ReflectionHelper.getShipVelocity(ship);
				if (v != null) return v;
			}
			var cached = VsShipCache.get(sl, this.lockShipId);
			if (cached.isPresent() && cached.get().vel() != null) return cached.get().vel();
		}
		return Vec3.ZERO;
	}

	public Vec3 homeLeadVelBpt() {
		return homeLeadVel().scale(0.05);
	}

	public Vec3 homeLeadVel() {
		if (!(this.level() instanceof ServerLevel sl)) return Vec3.ZERO;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return Vec3.ZERO;
		Object ship = homeShip(sl);
		if (ship != null) {
			Vec3 v = VS2ReflectionHelper.getShipVelocity(ship);
			if (v != null) return v;
		}
		return Vec3.ZERO;
	}

	@Nullable
	public Object homeShip() {
		return this.level() instanceof ServerLevel sl ? homeShip(sl) : null;
	}

	@Nullable
	private Object homeShip(ServerLevel sl) {
		BlockPos p = !homePivot.equals(BlockPos.ZERO) ? homePivot : homeRack;
		if (p.equals(BlockPos.ZERO)) p = stationPos;
		if (p.equals(BlockPos.ZERO)) return null;
		return VS2ReflectionHelper.getShipManagingPos(sl, p);
	}

	public float homeLandYaw() {
		Vec3 f = stationForward();
		if (f.horizontalDistanceSqr() < 1.0e-6) return this.getInitialYaw();
		return com.yourname.radaraddon.carrier.CarrierSteer.yawFromDir(f.x, f.z);
	}

	public void setPodProfile(WingmanPodProfile next) {
		this.podProfile = next == null ? WingmanPodProfile.CRUISE : next;
	}

	public WingmanPodProfile podProfile() {
		return podProfile == null ? WingmanPodProfile.CRUISE : podProfile;
	}

	public void nudgeCruiseAlt(double delta) {
		double cur = Double.isFinite(this.cruiseAlt) ? this.cruiseAlt : this.getY();
		double next = Mth.clamp(cur + delta, 12.0, 220.0);
		this.cruiseAlt = next;
		if (this.gps.lengthSqr() > 1.0e-6) {
			this.gps = new Vec3(this.gps.x, next, this.gps.z);
		}
		if (this.holdSet) {
			this.hold = new Vec3(this.hold.x, next, this.hold.z);
		}
	}

	public double cruiseAltOr(double fallback) {
		return Double.isFinite(this.cruiseAlt) ? this.cruiseAlt : fallback;
	}

	public Vec3 homeWorld() {
		BlockPos p = !homePivot.equals(BlockPos.ZERO) ? homePivot : homeRack;
		if (!(this.level() instanceof ServerLevel sl) || p.equals(BlockPos.ZERO)) {
			return this.position();
		}
		if (VS2ReflectionHelper.getShipManagingPos(sl, p) != null) {
			Vec3 w = VsShipCache.getBlockWorldPos(sl, p);
			if (w != null) {
				return new Vec3(w.x, w.y - 0.5, w.z);
			}
		}
		return new Vec3(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
	}

	public Vec3 stationForward() {
		if (!(this.level() instanceof ServerLevel sl) || stationPos.equals(BlockPos.ZERO)) {
			return fromYaw(this.yaw);
		}
		var st = sl.getBlockState(stationPos);
		Vec3 local = fromYaw(this.yaw);
		if (st.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)) {
			Direction f = st.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
			local = new Vec3(f.getStepX(), 0, f.getStepZ());
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, stationPos);
		if (ship != null) {
			Vec3 w = VS2ReflectionHelper.transformDirectionToWorld(ship, local);
			if (w != null && w.horizontalDistanceSqr() > 1.0e-6) {
				return new Vec3(w.x, 0, w.z).normalize();
			}
		}
		return local;
	}

	public Vec3 getLookHint() {
		return fromYaw(this.yaw);
	}

	private static Vec3 fromYaw(float yawDeg) {
		float yaw = yawDeg * ((float) Math.PI / 180f);
		return new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
	}

	private void tryLandIfClose() {
		if (this.landCooldown > 0 || this.getContraption() == null) return;
		if (this.approach == WingmanApproachPhase.GOAROUND) {
			return;
		}
		if (this.landLerp > 0) {
			tickLandLerp();
			return;
		}
		if (this.approach != WingmanApproachPhase.LAND && this.approach != WingmanApproachPhase.GLIDE) {
			return;
		}
		Vec3 home = this.homeWorld();
		Vec3 here = this.position();
		double horiz = Math.hypot(here.x - home.x, here.z - home.z);
		double dy = here.y - home.y;
		double maxHoriz = this.forceLandTicks > 0 ? 12.0 : 6.0;
		if (horiz > maxHoriz || dy > 5.0 || dy < -3.0) return;
		Vec3 rel = this.getDeltaMovement().subtract(this.homeLeadVelBpt());
		double relH = rel.horizontalDistance();
		double maxRel = this.forceLandTicks > 0 ? 0.55 : 0.22;
		if (relH > maxRel) return;
		startLandLerp(here);
	}

	private void tickLandLerp() {
		Vec3 home = this.homeWorld();
		if (this.landLerp <= 0) return;
		this.landLerp--;
		float t = 1f - this.landLerp / 10f;
		Vec3 p = this.position().lerp(home, Mth.clamp(0.28f + 0.55f * t, 0.28f, 0.92f));
		if (this.landLerp <= 0) {
			p = home;
		}
		this.setPos(p.x, p.y, p.z);
		this.yaw = com.yourname.radaraddon.carrier.CarrierSteer.blendYaw(this.landYaw0, this.homeLandYaw(), t);
		this.pitch = Mth.lerp(t, this.landPitch0, 0f);
		this.bank = Mth.lerp(t, this.landBank0, 0f);
		this.prevYaw = this.yaw;
		this.prevPitch = this.pitch;
		this.prevBank = this.bank;
		this.setYRot(this.yaw);
		this.setXRot(this.pitch);
		this.setYHeadRot(this.bank);
		this.setContraptionMotion(this.homeLeadVelBpt());
		if (this.landLerp > 0) return;
		if (!landClear()) {
			this.landCooldown = 20;
			this.landLerp = 0;
			this.approach = WingmanApproachPhase.LAND;
			this.landRetry++;
			if (this.landRetry > 8) {
				Vec3 pad = this.homeWorld().add(0.0, 2.0, 0.0);
				this.setPos(pad.x, pad.y, pad.z);
				this.setContraptionMotion(Vec3.ZERO);
				this.landLerp = 0;
				tellCrew("§e占位反复失败，已在家上方拆解");
				this.disassemble();
				return;
			}
			tellCrew("§e复飞原因：占位未清，再试降落");
			return;
		}
		this.landRetry = 0;
		this.disassemble();
	}

	@Override
	public void disassemble() {
		if (!this.level().isClientSide && LoyalWingmanLaunch.placeBackOnShip(this)) {
			return;
		}
		super.disassemble();
	}

	@Override
	protected StructureTransform makeStructureTransform() {
		StructureTransform ship = LoyalWingmanLaunch.restoreTransformOf(this);
		return ship != null ? ship : super.makeStructureTransform();
	}

	private boolean landClear() {
		if (!(this.level() instanceof ServerLevel sl) || this.getContraption() == null) return false;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return false;
		StructureTransform transform = this.makeStructureTransform();
		ServerLevel readLevel = sl;
		BlockPos origin = LoyalWingmanLaunch.originOf(this);
		StructureTransform shipSt = LoyalWingmanLaunch.restoreTransformOf(this);
		if (shipSt != null) {
			transform = shipSt;
			Object ship = origin.equals(BlockPos.ZERO) ? null : VS2ReflectionHelper.getShipManagingPos(sl, origin);
			if (ship == null && !homeRack.equals(BlockPos.ZERO)) {
				ship = VS2ReflectionHelper.getShipManagingPos(sl, homeRack);
			}
			if (ship != null) {
				ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, sl);
				if (yard != null) readLevel = yard;
			}
			if (!origin.equals(BlockPos.ZERO)) {
				try {
					readLevel.getChunk(origin);
				} catch (Throwable ignored) {
				}
			}
		}
		for (var info : this.getContraption().getBlocks().values()) {
			if (info == null) continue;
			BlockPos target = transform.apply(info.pos());
			var chunk = readLevel.getChunkSource().getChunkNow(target.getX() >> 4, target.getZ() >> 4);
			if (chunk == null) {
				try {
					readLevel.getChunk(target);
					chunk = readLevel.getChunkSource().getChunkNow(target.getX() >> 4, target.getZ() >> 4);
				} catch (Throwable ignored) {
				}
			}
			if (chunk == null) return false;
			BlockState st = chunk.getBlockState(target);
			if (!st.isAir() && !st.canBeReplaced()) {
				return false;
			}
		}
		return true;
	}

	public void requestForceLand() {
		this.mode = WingmanMode.RTB;
		this.approach = WingmanApproachPhase.LAND;
		this.forceLandTicks = 80;
		this.landCooldown = 0;
		this.landRetry = 0;
		Vec3 home = this.homeWorld();
		Vec3 here = this.position();
		double horiz = Math.hypot(here.x - home.x, here.z - home.z);
		double dy = here.y - home.y;
		if (horiz <= 12.0 && dy < 8.0 && dy > -5.0) {
			startLandLerp(here);
		}
		tellCrew("§a强制降落");
	}

	public void beginCrash(String reason) {
		if (this.crashTicks > 0 || this.isRemoved()) return;
		this.crashTicks = 80;
		if (level() instanceof ServerLevel level) com.yourname.radaraddon.campaign.DispatchCombat.crash(level);
		this.setContraptionMotion(this.getDeltaMovement().add(0.0, -0.12, 0.0));
		tellCrew("§c僚机坠毁" + (reason == null || reason.isEmpty() ? "" : "：" + reason));
	}

	private void tickLostLink(ServerLevel sl) {
		if (this.crashTicks > 0 || this.landLerp > 0) return;
		if ((this.tickCount % 20) != 0) return;
		BlockPos st = !this.stationPos.equals(BlockPos.ZERO)
				? this.stationPos
				: DroneStationIndex.stationOf(this.getUUID());
		boolean lost = false;
		if (st == null || st.equals(BlockPos.ZERO)) {
			lost = true;
		} else {
			Object ship = VS2ReflectionHelper.getShipManagingPos(sl, st);
			if (ship != null) {
				this.lostLinkTicks = 0;
				return;
			}
			var chunk = sl.getChunkSource().getChunkNow(st.getX() >> 4, st.getZ() >> 4);
			if (chunk == null) {
				this.lostLinkTicks = 0;
				return;
			}
			BlockState bs = chunk.getBlockState(st);
			if (!(bs.getBlock() instanceof DroneStationBlock)) {
				lost = true;
			} else if (DroneStationIndex.stationOf(this.getUUID()) == null) {
				lost = true;
			}
		}
		if (lost) {
			this.lostLinkTicks += 20;
			if (this.lostLinkTicks >= 100) {
				beginCrash("lost-link");
			}
		} else {
			this.lostLinkTicks = 0;
		}
	}

	public boolean isCrashing() {
		return this.crashTicks > 0;
	}

	public void tellCrew(String msg) {
		if (!(this.level() instanceof ServerLevel sl) || msg == null || msg.isEmpty()) return;
		Component c = Component.literal(msg);
		Vec3 at = this.position();
		for (ServerPlayer p : sl.players()) {
			if (p.distanceToSqr(at) <= 96.0 * 96.0) {
				p.displayClientMessage(c, true);
				continue;
			}
			BlockPos st = this.stationPos;
			if (!st.equals(BlockPos.ZERO) && p.distanceToSqr(Vec3.atCenterOf(st)) <= 24.0 * 24.0) {
				p.displayClientMessage(c, true);
			}
		}
	}

	private void startLandLerp(Vec3 here) {
		this.landFrom = here;
		this.landYaw0 = this.yaw;
		this.landPitch0 = this.pitch;
		this.landBank0 = this.bank;
		this.landLerp = 10;
		tickLandLerp();
	}

	private void tickCrash() {
		this.crashTicks--;
		this.pitch = Mth.clamp(this.pitch + 1.4f, -75f, 85f);
		this.bank = Mth.lerp(0.12f, this.bank, 0f);
		Vec3 v = this.getDeltaMovement();
		this.setContraptionMotion(new Vec3(v.x * 0.98, Math.max(-1.35, v.y - 0.045), v.z * 0.98));
		if (this.level() instanceof ServerLevel sl && (this.tickCount % 2) == 0) {
			sl.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, this.getX(), this.getY(), this.getZ(),
					3, 0.28, 0.18, 0.28, 0.01);
			sl.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 0.35, this.getZ(),
					2, 0.2, 0.2, 0.2, 0.0);
		}
		boolean ground = !this.level().getBlockState(this.blockPosition().below()).isAir()
				|| this.getY() < this.level().getMinBuildHeight() + 2;
		if (this.crashTicks <= 0 || ground) {
			if (this.level() instanceof ServerLevel sl) {
				try {
					com.yourname.radaraddon.munitions.WariumBlastFx.trigger(sl, this.getX(), this.getY(), this.getZ(),
							10.0f, 128.0);
				} catch (Throwable t) {
					if (!crashBlastLogged) {
						crashBlastLogged = true;
						RadarAddonMod.LOGGER.error("[radaraddon] wingman crash blast skipped", t);
					}
				}
			}
			this.discard();
		}
	}

	private void tickNearBlast() {
		if (!(this.level() instanceof ServerLevel sl) || this.crashTicks > 0) return;
		AABB box = this.getBoundingBox().inflate(3.2);
		for (Entity e : sl.getEntities((Entity) null, box, ent -> ent != null && ent != this && ent.isAlive())) {
			if (e.tickCount < 8) continue;
			String n = e.getType().toShortString().toLowerCase();
			if (!(n.contains("missile") || n.contains("tanshe") || n.contains("rocket") || n.contains("agm"))) {
				continue;
			}
			if (e.getBoundingBox().intersects(this.getBoundingBox().inflate(1.8))) {
				this.hurt(sl.damageSources().explosion(null), 16.0f);
				break;
			}
		}
	}

	@Override
	public boolean isInvulnerableTo(DamageSource source) {
		return this.crashTicks > 0;
	}

	@Override
	public boolean hurt(DamageSource source, float amount) {
		if (this.level().isClientSide || this.isRemoved()) return false;
		if (this.crashTicks > 0 || amount <= 0f) return false;
		this.structureHp -= amount;
		if (this.structureHp <= 0f) {
			beginCrash("hit");
		}
		return true;
	}

	@Override
	public boolean fireImmune() {
		return true;
	}

	@Nullable
	public BlockPos firstLocalPod() {
		if (this.getContraption() == null) return null;
		for (var e : this.getContraption().presentBlockEntities.entrySet()) {
			if (e.getValue() instanceof com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity) {
				return e.getKey();
			}
		}
		if (this.getContraption().getBlocks() == null) return null;
		for (var e : this.getContraption().getBlocks().entrySet()) {
			var info = e.getValue();
			if (info == null || info.state() == null) continue;
			var b = info.state().getBlock();
			if (b == RadarAddonMod.LASER_TARGETING_POD_BLOCK.get()
					|| b == RadarAddonMod.ELECTROOPTICALPOD_2_BLOCK.get()) {
				return e.getKey();
			}
		}
		return null;
	}

	@Override
	protected void readAdditional(CompoundTag compound, boolean spawnPacket) {
		super.readAdditional(compound, spawnPacket);
		this.mode = WingmanMode.byOrdinal(compound.getInt("WingmanMode"));
		this.homeRack = BlockPos.of(compound.getLong("HomeRack"));
		this.homePivot = BlockPos.of(compound.getLong("HomePivot"));
		if (compound.contains("HomeFacing")) {
			Direction f = Direction.byName(compound.getString("HomeFacing"));
			if (f != null && f.getAxis().isHorizontal()) {
				this.homeFacing = f;
				this.homeFacingSet = true;
			}
		}
		this.stationPos = BlockPos.of(compound.getLong("StationPos"));
		this.gps = new Vec3(compound.getDouble("GpsX"), compound.getDouble("GpsY"), compound.getDouble("GpsZ"));
		this.hold = new Vec3(compound.getDouble("HoldX"), compound.getDouble("HoldY"), compound.getDouble("HoldZ"));
		this.holdSet = compound.getBoolean("HoldSet");
		this.bank = compound.getFloat("Bank");
		this.prevBank = this.bank;
		this.course = compound.contains("Course") ? compound.getFloat("Course") : this.yaw;
		this.slotIndex = compound.getInt("SlotIndex");
		this.approach = WingmanApproachPhase.byOrdinal(compound.getInt("Approach"));
		this.behavior = WingmanBehaviorKind.byOrdinal(compound.getInt("Behavior"));
		this.lockShipId = compound.getLong("LockShip");
		this.orbitPlanValid = compound.getBoolean("OrbitPlan");
		this.orbitEntryX = compound.getDouble("OrbitEx");
		this.orbitEntryZ = compound.getDouble("OrbitEz");
		this.orbitPhase = compound.getFloat("OrbitPhase");
		this.structureHp = compound.contains("StructHp") ? compound.getFloat("StructHp") : 48f;
		this.crashTicks = compound.getInt("CrashTicks");
		this.podProfile = WingmanPodProfile.byOrdinal(compound.getInt("PodProfile"));
		this.cruiseAlt = compound.contains("CruiseAlt") ? compound.getDouble("CruiseAlt") : Double.NaN;
		this.lockEntityId = compound.getInt("LockEnt");
		this.stationIff = compound.getInt("StationIff");
		this.orbitOnCircle = compound.getBoolean("OrbitOn");
		this.orbitCx = compound.getDouble("OrbitCx");
		this.orbitCy = compound.getDouble("OrbitCy");
		this.orbitCz = compound.getDouble("OrbitCz");
		this.orbitRadius = compound.contains("OrbitR") ? compound.getDouble("OrbitR") : 28.0;
		this.orbitHeight = compound.contains("OrbitH") ? compound.getDouble("OrbitH") : 12.0;
		this.fireAsk = compound.getBoolean("FireAsk");
		this.lastLeadWorld = new Vec3(compound.getDouble("LeadX"), compound.getDouble("LeadY"),
				compound.getDouble("LeadZ"));
		this.powerStored = compound.getInt("PowerStored");
		this.powerCap = compound.getInt("PowerCap");
		this.powerCaptured = compound.getBoolean("PowerCaptured");
		this.lastEnergyPct = compound.getInt("PowerPct");
	}

	@Override
	protected void writeAdditional(CompoundTag compound, boolean spawnPacket) {
        com.yourname.radaraddon.eo.EoWingmanStations.flush(this);
		super.writeAdditional(compound, spawnPacket);
		compound.putInt("WingmanMode", mode.ordinal());
		compound.putLong("HomeRack", homeRack.asLong());
		compound.putLong("HomePivot", homePivot.asLong());
		if (homeFacingSet && homeFacing != null) {
			compound.putString("HomeFacing", homeFacing.getSerializedName());
		}
		compound.putLong("StationPos", stationPos.asLong());
		compound.putDouble("GpsX", gps.x);
		compound.putDouble("GpsY", gps.y);
		compound.putDouble("GpsZ", gps.z);
		compound.putDouble("HoldX", hold.x);
		compound.putDouble("HoldY", hold.y);
		compound.putDouble("HoldZ", hold.z);
		compound.putBoolean("HoldSet", holdSet);
		compound.putFloat("Bank", bank);
		compound.putFloat("Course", course);
		compound.putInt("SlotIndex", slotIndex);
		compound.putInt("Approach", approach.ordinal());
		compound.putInt("Behavior", behavior.ordinal());
		compound.putLong("LockShip", lockShipId);
		compound.putBoolean("OrbitPlan", orbitPlanValid);
		compound.putDouble("OrbitEx", orbitEntryX);
		compound.putDouble("OrbitEz", orbitEntryZ);
		compound.putFloat("OrbitPhase", orbitPhase);
		compound.putFloat("StructHp", structureHp);
		compound.putInt("CrashTicks", crashTicks);
		compound.putInt("PodProfile", podProfile().ordinal());
		if (Double.isFinite(cruiseAlt)) compound.putDouble("CruiseAlt", cruiseAlt);
		compound.putInt("LockEnt", lockEntityId);
		compound.putInt("StationIff", stationIff);
		compound.putBoolean("OrbitOn", orbitOnCircle);
		compound.putDouble("OrbitCx", orbitCx);
		compound.putDouble("OrbitCy", orbitCy);
		compound.putDouble("OrbitCz", orbitCz);
		compound.putDouble("OrbitR", orbitRadius);
		compound.putDouble("OrbitH", orbitHeight);
		compound.putBoolean("FireAsk", fireAsk);
		compound.putInt("PowerStored", powerStored);
		compound.putInt("PowerCap", powerCap);
		compound.putBoolean("PowerCaptured", powerCaptured);
		compound.putInt("PowerPct", lastEnergyPct);
		compound.putDouble("LeadX", lastLeadWorld.x);
		compound.putDouble("LeadY", lastLeadWorld.y);
		compound.putDouble("LeadZ", lastLeadWorld.z);
	}

	@Override
	public void remove(RemovalReason reason) {
        com.yourname.radaraddon.eo.EoWingmanStations.remove(this);
		if (reason != null && reason.shouldDestroy()) {
			AirborneCrewBus.forgetEntity(this.getUUID());
			BlockPos st = this.stationPos;
			if (this.level() instanceof ServerLevel sl) {
				DroneStationIndex.unbindWingman(sl, this.getUUID());
				if (st != null && !st.equals(BlockPos.ZERO)
						&& sl.getBlockEntity(st) instanceof DroneStationBlockEntity be) {
					be.removeBound(this.getUUID());
				}
			} else {
				DroneStationIndex.unbindWingman(this.getUUID());
			}
			WingmanContactRegistry.forget(this.getUUID());
		}
		if (this.level() instanceof ServerLevel sl) {
			WingmanChunkTickets.forget(sl, this.getUUID());
		}
		super.remove(reason);
	}

	/**
	 * 卸块 / 随玩家下线 / 换维走的是 setRemoved，不经过 remove(reason)；
	 * 不在这里清接触点会留下冻结的幽灵僚机（可被探测/锁定）。仍在世界里时每 tick 会重新登记。
	 */
	@Override
	public void onRemovedFromWorld() {
		if (!this.level().isClientSide) {
			WingmanContactRegistry.forget(this.getUUID());
		}
		super.onRemovedFromWorld();
	}
}
