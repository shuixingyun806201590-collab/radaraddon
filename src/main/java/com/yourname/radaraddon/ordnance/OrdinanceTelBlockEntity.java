package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.bearing.BearingBlock;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.foundation.utility.AngleHelper;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountInterfaceBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * Create 机械轴承 + 自带伺服。不接轴也不会因转速 0 拆结构。
 * 必须顶层类，禁止内部 record。
 */
public class OrdinanceTelBlockEntity extends MechanicalBearingBlockEntity implements ICannonAccess {

	public static final String NBT_YAW = "ord_tel_yaw";
	public static final String NBT_PITCH = "ord_tel_pitch";
	public static final float DEFAULT_SLEW_DPS = 45.0F;
	public static final float MIN_SLEW_DPS = 1.0F;
	public static final float MAX_SLEW_DPS = 180.0F;

	private float targetAngle;
	private float slewDegPerSec = DEFAULT_SLEW_DPS;
	private float minAngle = -180.0F;
	private float maxAngle = 180.0F;
	private boolean allowRedstoneFire;
	private int lastRedstone;
	private long lastUseTick = Long.MIN_VALUE;
	private int holdStreak;
	private boolean pendingAssemble;
	private float prevYaw;
	private float prevPitch;
	private float lastCmdYaw;
	private float lastCmdPitch;
	private float restYaw;
	private float pitchSign = -1.0F;
	private boolean restPoseReady;
	/** Client copy of every nested level's servo (entity UUID -> target, angle, slew, min, max), see OrdinanceTelNestOps.writeServos. */
	private final java.util.Map<java.util.UUID, float[]> nestSync = new java.util.HashMap<>();
	private boolean nestSyncFresh;
	private int nestSig;
	private boolean nestPending;
	private long lastNestSend;
	/** Nest packets: at most one per NEST_SEND_GAP ticks on change, plus a resync every NEST_RESYNC ticks while a child slews. */
	private static final long NEST_SEND_GAP = 2L, NEST_RESYNC = 20L;
	/** Client: a packet this far from the local servo angle is a real desync and is taken at once. */
	private static final float CLIENT_RESNAP_DEG = 30.0F;
	/**
	 * KD-1 kinetic drive: game time until which the last aim command (seat, CC, controller, AI) holds a powered turret in
	 * aim mode; after it the shaft turns the turret freely like a Create bearing. Synced in the client packet.
	 */
	private long aimUntil = Long.MIN_VALUE;
	/** LIFT: client copy of the hooks' sling ropes and holders (CraneRopeOps.writeSync), for drawing. */
	private net.minecraft.nbt.ListTag ropeSync = new net.minecraft.nbt.ListTag();

	/** KD-1: angle resync period (ticks) while a shaft spins the turret freely. */
	private static final long KINETIC_RESYNC = 40L;

	public OrdinanceTelBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	public OrdinanceTelBlockEntity(BlockPos pos, BlockState state) {
		this(RadarAddonMod.ORDINANCE_TEL_BE.get(), pos, state);
	}

	public float currentAngle() {
		return angle;
	}

	public float targetAngle() {
		return targetAngle;
	}

	public float slewDegPerSec() {
		return slewDegPerSec;
	}

	public float minAngle() {
		return minAngle;
	}

	public float maxAngle() {
		return maxAngle;
	}

	public boolean yawAxis() {
		Direction f = facing();
		return f.getAxis() == Direction.Axis.Y;
	}

	public Direction facing() {
		BlockState st = getBlockState();
		if (st != null && st.hasProperty(BearingBlock.FACING)) {
			return st.getValue(BearingBlock.FACING);
		}
		return Direction.UP;
	}

	public void setServo(float target, float dps, float min, float max) {
		this.slewDegPerSec = Mth.clamp(dps, MIN_SLEW_DPS, MAX_SLEW_DPS);
		this.minAngle = Mth.clamp(min, -180.0F, 180.0F);
		this.maxAngle = Mth.clamp(max, -180.0F, 180.0F);
		if (this.maxAngle < this.minAngle) {
			float t = this.minAngle;
			this.minAngle = this.maxAngle;
			this.maxAngle = t;
		}
		setTargetAngle(target);
	}

	public void setTargetAngle(float deg) {
		this.targetAngle = clampToLimits(deg);
		if (level != null) {
			// an aim command: a powered turret follows it (at the shaft's speed) instead of turning freely
			aimUntil = level.getGameTime() + KineticDriveMath.AIM_HOLD_TICKS;
		}
		setChanged();
		sendData();
	}

	/**
	 * KD-1 (user 11-03): a shaft into the back face (the bearing's input) drives this turret like a Create mechanical
	 * bearing - the speed sets how fast, the direction which way, no power no movement, and it takes stress. Without one
	 * it keeps its own servo (GUI target / seat / AI), as before. Same answer on both sides (block states only).
	 */
	public boolean kineticDrive() {
		if (level == null) {
			return false;
		}
		Direction back = facing().getOpposite();
		BlockPos at = worldPosition.relative(back);
		BlockState st = level.getBlockState(at);
		return st.getBlock() instanceof com.simibubi.create.content.kinetics.base.IRotate r
				&& r.hasShaftTowards(level, at, st, back.getOpposite());
	}

	/** LIFT: the hooks' sling ropes as last synced (client). */
	public net.minecraft.nbt.ListTag ropeSync() {
		return ropeSync;
	}

	/** A powered turret with a recent aim command follows the aim; otherwise the shaft turns it. */
	public boolean kineticAiming() {
		return level != null && level.getGameTime() <= aimUntil;
	}

	/** Shaft speed (RPM, 0 when overstressed or unpowered). */
	public float shaftRpm() {
		return getSpeed();
	}

	/** Create bearing stress (SU per RPM); only counts while a shaft drives it (KD-1). */
	@Override
	public float calculateStressApplied() {
		this.lastStressApplied = KineticDriveMath.STRESS_IMPACT;
		return KineticDriveMath.STRESS_IMPACT;
	}

	public void setSlewDegPerSec(float dps) {
		this.slewDegPerSec = Mth.clamp(dps, MIN_SLEW_DPS, MAX_SLEW_DPS);
		setChanged();
		sendData();
	}

	/**
	 * KD-1 turret drive block, turret channel (server, every tick the drive turns): turn like a shaft-driven bearing -
	 * speed from the RPM, toward the limit the sign picks (an unlimited turret keeps going round), 0 holds. A turret with
	 * its own shaft on the back follows that instead. Packets only when the command changes.
	 */
	public void driveTurret(float rpm) {
		if (level == null || level.isClientSide() || !running || kineticDrive()) {
			return;
		}
		int dir = KineticDriveMath.direction(rpm);
		if (dir == 0) {
			setTargetAngle(angle);
			return;
		}
		float dps = Mth.clamp(KineticDriveMath.degPerSecond(rpm, MAX_SLEW_DPS), MIN_SLEW_DPS, MAX_SLEW_DPS);
		boolean slewChanged = Math.abs(dps - slewDegPerSec) > 0.05F;
		slewDegPerSec = dps;
		float want;
		if (isLimited()) {
			want = dir > 0 ? maxAngle : minAngle;
		} else {
			// keep the target well ahead in the turning direction; renew it only when the turret catches up
			float ahead = Mth.wrapDegrees(targetAngle - angle) * dir;
			want = ahead > 60.0F ? targetAngle : Mth.wrapDegrees(angle + dir * 150.0F);
		}
		if (slewChanged || Math.abs(Mth.wrapDegrees(want - targetAngle)) > 1.0E-3F) {
			setTargetAngle(want);
		}
	}

	public void plantTarget(double v) {
		setTargetAngle((float) v);
	}

	public void plantSpeed(double v) {
		setSlewDegPerSec((float) v);
	}

	public void plantMin(double v) {
		setServo(targetAngle, slewDegPerSec, (float) v, maxAngle);
	}

	public void plantMax(double v) {
		setServo(targetAngle, slewDegPerSec, minAngle, (float) v);
	}

	public void plantAssemble(double v) {
		if (level == null || level.isClientSide()) {
			return;
		}
		if (v > 0.5) {
			if (!running) {
				assemble();
			}
		} else if (running) {
			disassemble();
		}
	}

	public void plantFire(double v) {
		if (v > 0.5) {
			taov$fire(15, true);
			taov$fire(0, true);
		}
	}

	public double plantOutAngle() {
		return angle;
	}

	public double plantOutTarget() {
		return targetAngle;
	}

	public double plantOutAssembled() {
		return running ? 1.0 : 0.0;
	}

	/** 空手短按：延迟组装，长按会取消并改开 GUI。 */
	public void requestAssembleToggle() {
		pendingAssemble = true;
	}

	/**
	 * @return true 表示已连点够长，应开 GUI
	 */
	public boolean noteUse(long gameTime) {
		if (gameTime - lastUseTick <= 5L) {
			holdStreak++;
		} else {
			holdStreak = 1;
		}
		lastUseTick = gameTime;
		if (holdStreak >= 2) {
			pendingAssemble = false;
		}
		return holdStreak >= 3;
	}

	public void onNeighborSignal(int power) {
		int prev = lastRedstone;
		lastRedstone = power;
		if (!allowRedstoneFire || level == null || level.isClientSide()) {
			return;
		}
		if (power > 0 && prev == 0) {
			taov$fire(15, true);
			taov$fire(0, true);
		}
	}

	public float yaw() {
		if (yawAxis()) {
			return angle;
		}
		float nested = OrdinanceTelNestOps.readNested(this, true);
		return Float.isNaN(nested) ? toCreateYaw(lastCmdYaw) : nested;
	}

	public float pitch() {
		if (!yawAxis()) {
			return angle;
		}
		float nested = OrdinanceTelNestOps.readNested(this, false);
		return Float.isNaN(nested) ? toCreatePitch(lastCmdPitch) : nested;
	}

	public Vec3 aimDir() {
		if (yawAxis()) {
			float yawR = fromCreateYaw(angle) * ((float) Math.PI / 180.0F);
			float pr = fromCreatePitch(pitch()) * ((float) Math.PI / 180.0F);
			float ch = Mth.cos(pr);
			return new Vec3(-Mth.sin(yawR) * ch, Mth.sin(pr), Mth.cos(yawR) * ch);
		}
		float a = angle * ((float) Math.PI / 180.0F);
		Direction face = facing();
		Vec3 axis = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
		Vec3 start = new Vec3(0.0, 1.0, 0.0);
		if (Math.abs(axis.y) > 0.99) {
			start = new Vec3(0.0, 0.0, 1.0);
		}
		return rotateAround(start, axis, a);
	}

	private static Vec3 rotateAround(Vec3 v, Vec3 axis, float rad) {
		Vec3 k = axis.normalize();
		double cos = Mth.cos(rad);
		double sin = Mth.sin(rad);
		Vec3 cross = k.cross(v);
		double dot = k.dot(v);
		return v.scale(cos).add(cross.scale(sin)).add(k.scale(dot * (1.0 - cos)));
	}

	@Override
	public void assemble() {
		if (level == null || level.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		if (!(getBlockState().getBlock() instanceof BearingBlock)) {
			return;
		}
		Direction direction = facing();
		OrdinanceTelContraption contraption = new OrdinanceTelContraption(direction);
		try {
			OrdinanceTelNestOps.prepareParent(contraption, level, worldPosition);
			if (!contraption.assemble(level, worldPosition)) {
				return;
			}
			lastException = null;
			OrdinanceTelNestOps.peelAndPrepare(contraption, level);
		} catch (com.simibubi.create.content.contraptions.AssemblyException e) {
			lastException = e;
			sendData();
			return;
		}
		contraption.removeBlocksFromWorld(level, BlockPos.ZERO);
		movedContraption = ControlledContraptionEntity.create(level, this, contraption);
		BlockPos anchor = worldPosition.relative(direction);
		movedContraption.setPos(anchor.getX(), anchor.getY(), anchor.getZ());
		movedContraption.setRotationAxis(direction.getAxis());
		OrdinanceTelNestOps.prebindKept(this, movedContraption);
		level.addFreshEntity(movedContraption);
		OrdinanceTelNestOps.spawnOn(this, movedContraption);
		OrdinanceTelNestOps.bakeRestPose(this, contraption);
		com.simibubi.create.AllSoundEvents.CONTRAPTION_ASSEMBLE.playOnServer(level, worldPosition);
		running = true;
		angle = 0.0F;
		sendData();
		updateGeneratedRotation();
	}

	@Override
	public void onSpeedChanged(float previousSpeed) {
		// not the bearing's own handler: that one schedules assemble / disassemble on every speed change
		setChanged();
		sequencedAngleLimit = -1;
		if (sequenceContext != null && sequenceContext.instruction()
				== com.simibubi.create.content.kinetics.transmission.sequencer.SequencerInstructions.TURN_ANGLE) {
			// KD-1: a sequenced gearshift's "turn by angle" step works like on a Create bearing
			sequencedAngleLimit = sequenceContext.getEffectiveValue(getTheoreticalSpeed());
		}
	}

	@Override
	public float getAngularSpeed() {
		if (running && kineticDrive()) {
			return kineticStep();
		}
		float step = servoStep();
		// Both sides run the same clamped servo toward the synced target; Create's speed scale and clientAngleDiff
		// pull made the client overshoot and hunt at the end of a slew (same fault as the radar antenna).
		if (level != null && level.isClientSide() && Math.abs(clientAngleDiff) > CLIENT_RESNAP_DEG) {
			step += clientAngleDiff;
			clientAngleDiff = 0.0F;
		}
		return step;
	}

	@Override
	public void tick() {
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		boolean userAssemble = assembleNextTick;
		assembleNextTick = false;
		if (!level.isClientSide() && pendingAssemble && level.getGameTime() - lastUseTick > 6L) {
			userAssemble = true;
			pendingAssemble = false;
		}
		super.tick();
		OrdinanceTelNestOps.tick(this);
		if (!level.isClientSide() && running) {
			OrdinanceTelGunner.tick(this);
			syncNest(level.getGameTime());
			com.yourname.radaraddon.crane.CraneRopeOps.tick(this);
			com.yourname.radaraddon.crane.CraneLiftOps.tick(this);
			if (getSpeed() != 0.0F && !kineticAiming() && level.getGameTime() % KINETIC_RESYNC == 0L && kineticDrive()) {
				// KD-1 free spin: clients integrate the shaft speed; a periodic angle packet keeps them from drifting
				sendData();
			}
		}
		if (!level.isClientSide() && userAssemble) {
			if (running) {
				disassemble();
			} else {
				assemble();
			}
		}
		if (running && isLimited()) {
			angle = Mth.clamp(angle, minAngle, maxAngle);
			applyRotation();
		}
		if (level.isClientSide()) {
			expandContraptionCullBox();
		}
	}

	/** Server: send the TEL packet when a child's command changes (throttled), and slowly while one is still slewing. */
	private void syncNest(long gt) {
		int sig = OrdinanceTelNestOps.servoSignature(this);
		if (sig != nestSig) {
			nestSig = sig;
			nestPending = true;
		}
		boolean resync = gt - lastNestSend >= NEST_RESYNC && OrdinanceTelNestOps.nestMoving(this);
		if ((nestPending && gt - lastNestSend >= NEST_SEND_GAP) || resync) {
			nestPending = false;
			lastNestSend = gt;
			sendData();
		}
	}

	@Override
	public void write(CompoundTag compound, boolean clientPacket) {
		compound.putFloat("TelTarget", targetAngle);
		compound.putFloat("TelSlew", slewDegPerSec);
		compound.putFloat("TelMin", minAngle);
		compound.putFloat("TelMax", maxAngle);
		compound.putBoolean("TelRedstoneFire", allowRedstoneFire);
		compound.putFloat(NBT_YAW, yaw());
		compound.putFloat(NBT_PITCH, pitch());
		compound.putFloat("TelRestYaw", restYaw);
		compound.putFloat("TelPitchSign", pitchSign);
		compound.putBoolean("TelRestReady", restPoseReady);
		if (clientPacket) {
			compound.putLong("TelAimUntil", aimUntil);
			compound.put("TelHookRopes", com.yourname.radaraddon.crane.CraneRopeOps.writeSync(this));
			compound.put("TelNestServos", OrdinanceTelNestOps.writeServos(this));
		}
		super.write(compound, clientPacket);
	}

	@Override
	protected void read(CompoundTag compound, boolean clientPacket) {
		if (compound.contains("TelSlew")) {
			slewDegPerSec = Mth.clamp(compound.getFloat("TelSlew"), MIN_SLEW_DPS, MAX_SLEW_DPS);
		}
		if (compound.contains("TelMin") || compound.contains("TelMax")) {
			minAngle = compound.contains("TelMin") ? compound.getFloat("TelMin") : -180.0F;
			maxAngle = compound.contains("TelMax") ? compound.getFloat("TelMax") : 180.0F;
		}
		allowRedstoneFire = compound.getBoolean("TelRedstoneFire");
		super.read(compound, clientPacket);
		if (compound.contains("TelTarget")) {
			targetAngle = clampToLimits(compound.getFloat("TelTarget"));
		} else if (compound.contains(NBT_YAW)) {
			float legacy = yawAxis() ? compound.getFloat(NBT_YAW) : compound.getFloat(NBT_PITCH);
			targetAngle = clampToLimits(legacy);
			if (!clientPacket) {
				angle = targetAngle;
			}
		}
		if (compound.contains("TelRestYaw")) {
			restYaw = compound.getFloat("TelRestYaw");
			pitchSign = compound.getFloat("TelPitchSign") >= 0.0F ? 1.0F : -1.0F;
			restPoseReady = compound.getBoolean("TelRestReady");
		}
		// NBT_YAW / NBT_PITCH hold Create-frame angles (write() stores yaw()/pitch(); the legacy branch above reads
		// them as a target). The last command is kept in the world frame, so convert back - reading them raw flipped
		// the commanded pitch on every client packet and after every reload.
		lastCmdYaw = fromCreateYaw(compound.getFloat(NBT_YAW));
		lastCmdPitch = fromCreatePitch(compound.getFloat(NBT_PITCH));
		if (clientPacket && compound.contains("TelHookRopes")) {
			ropeSync = compound.getList("TelHookRopes", net.minecraft.nbt.Tag.TAG_COMPOUND);
			com.yourname.radaraddon.crane.CraneRopeHolding.noteSync(getBlockPos(), ropeSync);
		}
		if (clientPacket && compound.contains("TelAimUntil")) {
			aimUntil = compound.getLong("TelAimUntil");
		}
		if (clientPacket && compound.contains("TelNestServos")) {
			OrdinanceTelNestOps.readServos(nestSync, compound.getList("TelNestServos", net.minecraft.nbt.Tag.TAG_COMPOUND));
			nestSyncFresh = true;
		}
	}

	public void setRestPose(float restYawDeg, float sign) {
		this.restYaw = Mth.wrapDegrees(restYawDeg);
		this.pitchSign = sign >= 0.0F ? 1.0F : -1.0F;
		this.restPoseReady = true;
	}

	public boolean restPoseReady() {
		return restPoseReady;
	}

	public java.util.Map<java.util.UUID, float[]> nestSync() {
		return nestSync;
	}

	/** Client: true once per received packet (children re-check against it only then). */
	public boolean takeNestSyncFresh() {
		boolean f = nestSyncFresh;
		nestSyncFresh = false;
		return f;
	}

	public float toCreateYaw(float worldYaw) {
		return Mth.wrapDegrees(restYaw - worldYaw);
	}

	public float fromCreateYaw(float createAngle) {
		float h = Mth.wrapDegrees(restYaw - createAngle);
		return h < 0.0F ? h + 360.0F : h;
	}

	public float toCreatePitch(float worldPitch) {
		return Mth.wrapDegrees(pitchSign * wrapLookPitch(worldPitch));
	}

	public float fromCreatePitch(float createAngle) {
		return wrapLookPitch(pitchSign * createAngle);
	}

	public static float wrapLookPitch(float deg) {
		return Mth.clamp(Mth.wrapDegrees(deg), -90.0F, 90.0F);
	}

	/**
	 * KD-1, a shaft drives the turret. Aim mode (a command in the last AIM_HOLD_TICKS): toward the target at no more than
	 * the shaft's bearing rate. Otherwise: turn at the shaft's rate like a Create bearing (client: Create's speed provider
	 * and drift correction), stopping at the limits.
	 */
	private float kineticStep() {
		float rpm = getSpeed();
		boolean client = level != null && level.isClientSide();
		if (kineticAiming()) {
			float dest = clampToLimits(targetAngle);
			float diff = isLimited() ? dest - angle : AngleHelper.getShortestAngleDiff(angle, dest);
			float step = KineticDriveMath.aimStep(diff, rpm, MAX_SLEW_DPS);
			if (client && Math.abs(clientAngleDiff) > CLIENT_RESNAP_DEG) {
				step += clientAngleDiff;
				clientAngleDiff = 0.0F;
			}
			return step;
		}
		float step = KineticDriveMath.freeStep(angle, rpm, minAngle, maxAngle, isLimited());
		if (client) {
			// free spin has no target to overshoot (TK-005 root cause 6 was the servo): Create's own bearing correction
			step = step * com.simibubi.create.foundation.utility.ServerSpeedProvider.get() + clientAngleDiff / 3.0F;
		}
		return step;
	}

	private float servoStep() {
		if (!running) {
			return 0.0F;
		}
		float dest = clampToLimits(targetAngle);
		float diff;
		if (isLimited()) {
			diff = dest - angle;
		} else {
			diff = AngleHelper.getShortestAngleDiff(angle, dest);
		}
		float maxStep = slewDegPerSec / 20.0F;
		return Mth.clamp(diff, -maxStep, maxStep);
	}

	private boolean isLimited() {
		return (maxAngle - minAngle) < 359.0F;
	}

	private float clampToLimits(float deg) {
		if (!isLimited()) {
			return Mth.wrapDegrees(deg);
		}
		return Mth.clamp(deg, minAngle, maxAngle);
	}

	/** 转台组装件转出局部盒时只关视锥裁剪，不改碰撞盒（否则甲板旁会卡进大方块）。 */
	private void expandContraptionCullBox() {
		ControlledContraptionEntity ent = movedContraption;
		if (ent == null || !ent.isAlive()) {
			return;
		}
		ent.noCulling = true;
	}

	@Override
	public void taov$setYaw(float value) {
		prevYaw = lastCmdYaw;
		lastCmdYaw = value;
		if (!restPoseReady) {
			OrdinanceTelNestOps.bakeRestPose(this, null);
		}
		float create = toCreateYaw(value);
		if (yawAxis()) {
			setTargetAngle(create);
		} else {
			OrdinanceTelNestOps.driveYaw(this, create);
		}
	}

	@Override
	public float taov$getYaw() {
		return fromCreateYaw(yaw());
	}

	@Override
	public float taov$getPrevYaw() {
		return prevYaw;
	}

	@Override
	public void taov$setPitch(float value) {
		float world = wrapLookPitch(value);
		prevPitch = lastCmdPitch;
		lastCmdPitch = world;
		if (!restPoseReady) {
			OrdinanceTelNestOps.bakeRestPose(this, null);
		}
		float create = toCreatePitch(world);
		if (!yawAxis()) {
			setTargetAngle(create);
		} else {
			OrdinanceTelNestOps.drivePitch(this, create);
		}
	}

	@Override
	public float taov$getPitch() {
		return fromCreatePitch(pitch());
	}

	@Override
	public float taov$getPrevPitch() {
		return prevPitch;
	}

	@Override
	public void taov$fire(int strength, boolean fireChanged) {
		if (!fireChanged || strength <= 0 || !(level instanceof ServerLevel sl)) {
			return;
		}
		if (com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(sl,worldPosition)) return;
		ControlledContraptionEntity ace = movedContraption;
		if (ace != null && ace.isAlive()) {
			ContraptionRackAccess.fireAllOn(sl, ace);
			OrdinanceTelNestOps.fireRiders(sl, ace);
		}
	}

	@Override
	public void taov$assemble() {
		if (level != null && !level.isClientSide() && !running) {
			assemble();
		}
	}

	@Override
	public void taov$disassemble() {
		if (level != null && !level.isClientSide() && running) {
			disassemble();
		}
	}

	@Override
	public boolean taov$isAssembled() {
		return running && movedContraption != null && movedContraption.isAlive();
	}

	@Override
	public Direction taov$getInitialDirection() {
		return facing();
	}

	@Override
	public PitchOrientedContraptionEntity taov$getContraption() {
		return null;
	}

	@Override
	public boolean taov$isRemoved() {
		return isRemoved();
	}

	@Override
	public BlockPos taov$getBlockPos() {
		return worldPosition;
	}

	@Override
	public ItemStack taov$reloadCannon(ItemStack stack, boolean simulate) {
		if (stack == null || stack.isEmpty() || movedContraption == null) {
			return stack == null ? ItemStack.EMPTY : stack;
		}
		ItemStack left = ContraptionRackAccess.tryInsert(movedContraption, stack, simulate);
		left = left == null ? stack : left;
		// racks on every riding level are loaded too (fire already reaches them via fireRiders)
		for (com.simibubi.create.content.contraptions.AbstractContraptionEntity rider : OrdinanceTelNestOps.tree(movedContraption)) {
			if (left.isEmpty()) {
				break;
			}
			ItemStack r = ContraptionRackAccess.tryInsert(rider, left, simulate);
			if (r != null) {
				left = r;
			}
		}
		return left;
	}

	@Override
	public CannonMountInterfaceBlockEntity taov$getPitchInterface() {
		return null;
	}

	@Override
	public CannonMountInterfaceBlockEntity taov$getYawInterface() {
		return null;
	}

	@Override
	public Direction taovmod$facing() {
		return facing();
	}

	@Override
	public double taovmod$offset() {
		return 0.0;
	}

	@Override
	public double taov$getReloadTime() {
		return 5.0;
	}

	@Override
	public boolean taov$setExtraSpread(float additionalSpreadCoef) {
		return true;
	}

	@Override
	public boolean taov$canAutoControl() {
		return true;
	}

	@Override
	public double taov$getCannonAddedLifetime() {
		return 400.0;
	}

	@Override
	public void taov$setAllowFireByRedstone(boolean allow) {
		this.allowRedstoneFire = allow;
		setChanged();
	}

	@Override
	public boolean taov$getAllowFireByRedstone() {
		return allowRedstoneFire;
	}

	@Nullable
	public AbstractContraptionEntity moved() {
		return movedContraption;
	}

	@Nullable
	public ControlledContraptionEntity releaseMoved() {
		ControlledContraptionEntity e = movedContraption;
		movedContraption = null;
		running = false;
		return e;
	}

	@Override
	public void attach(ControlledContraptionEntity contraption) {
		// Nested levels carry this block as their controller position; while the root entity is not attached yet (client
		// spawn order, chunk reload) Create's fallback would hand them here, and MechanicalBearingBlockEntity.attach
		// would adopt the child (and drag it to the bearing anchor), locking the real root out for good.
		if (OrdinanceTelNestOps.isNestedChild(contraption)) {
			return;
		}
		if (movedContraption != null && movedContraption.isAlive() && contraption != movedContraption) {
			return;
		}
		super.attach(contraption);
	}
}
