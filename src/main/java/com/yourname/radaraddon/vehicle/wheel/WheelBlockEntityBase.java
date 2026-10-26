package com.yourname.radaraddon.vehicle.wheel;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsWheelInducer;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 车轮 / 起落架方块实体的共用部分（主线程）。顶层类，继承 Create {@link KineticBlockEntity}（与旋翼同一接法）。
 * <p>
 * 我们不做驾驶、不做档位：
 * <ul>
 *   <li>动力：只有顶面接入 Create 转速时才驱动；转速正负 = 前进/后退，大小 = 目标地速
 *       （{@link WheelKind#speedPerRpm}），玩家只调"加速度"一个量（空手潜行右键循环，{@link WheelTuning#DRIVE_ACCEL_STEPS}）；
 *       应力 = 该轮分到的质量 × 加速度 × 半径（{@link WheelTuning#stressImpact}），计入 Create 应力网络；过载 = 不驱动。</li>
 *   <li>红石（以车头 FACING 为前）：前面 = 收起起落架；后面 = 刹车（强度 0–15）；左面/右面 = 左转/右转（强度 = 打舵量）。
 *       全船汇总（任一轮收到即全船生效，{@link WheelControlBus}）。</li>
 * </ul>
 * 每 tick 向所在船的 {@code VsWheelInducer} 登记本轮（挂点、车头、地形条带、控制量）；力只在物理线程算。
 * 新增 NBT（新键，不改旧语义）：{@code WheelAccel}；起落架另存 {@code GearPos}/{@code GearDoor}。
 */
public abstract class WheelBlockEntityBase extends KineticBlockEntity {
	private static final int IDLE_RESAMPLE_TICKS = 10;
	private static final int STRESS_REFRESH_TICKS = 20;
	private static final int SYNC_MIN_TICKS = 2;
	private static final int SYNC_HEARTBEAT_TICKS = 40;
	private static final double TICK = 0.05;

	protected double accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
	protected final GearSequencer sequencer = new GearSequencer();
	protected boolean wantDown = true;

	@Nullable
	private VsWheelInducer bound;
	private long boundShip;
	@Nullable
	private WheelGround ground;
	private int idleTicks;
	private float stressImpact = (float) WheelTuning.STRESS_MIN;
	private int stressCooldown;
	private int syncCooldown;
	private int heartbeat;
	private double sentComp, sentSteer, sentRoll, sentGear;
	private boolean sentWant = true;
	/** 客户端：是否已收到过一次服务端状态（第一次直接采用，之后只做平滑纠偏）。 */
	private boolean clientSynced;

	// ---- 客户端动画状态（服务端每 0.1 s 左右下发，客户端插值） ----
	protected double visComp, visSteer, visRoll;
	protected boolean visContact;
	protected double dispComp, prevComp, dispSteer, prevSteer, spin, prevSpin, spinRate;

	protected WheelBlockEntityBase(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	public abstract WheelKind kind();

	public double accel() { return accel; }

	@Override
	public void tick() {
		super.tick();
		if (level == null) return;
		if (level.isClientSide) {
			clientTick();
			return;
		}
		serverWheelTick();
	}

	private void serverWheelTick() {
		if (!(level instanceof ServerLevel) || !VsPhysics.isLiveLevel(level)) return;
		WheelKind kind = kind();
		Object ship = VsPhysics.shipAt(level, worldPosition);
		long id = VsPhysics.shipId(ship);
		if (ship == null || id <= 0) {
			unbind();
			stepSequencer(kind, wantDownFromLocal(), true);
			return;
		}
		if (id != boundShip) unbind();
		VsWheelInducer ind = VsPhysics.wheelController(ship);
		if (ind == null) return;
		bound = ind;
		boundShip = id;
		long gameTime = level.getGameTime();
		if (gameTime % 20 == 0 || ind.lastState() == null) ind.setMassHint(VsPhysics.mass(ship));

		BlockState state = getBlockState();
		Direction facing = state.getValue(HorizontalDirectionalBlock.FACING);
		long key = worldPosition.asLong();
		ind.bus().post(key, gameTime, signal(facing), signal(facing.getOpposite()),
				signal(facing.getCounterClockWise()), signal(facing.getClockWise()));
		WheelControls controls = ind.controls(gameTime);
		// 地面防收锁：有轮子承重时收起指令不执行（收到一半又触地也会放下）
		stepSequencer(kind, !controls.retract() || ind.weightOnWheels(), false);

		WheelVec forward = new WheelVec(facing.getStepX(), 0, facing.getStepZ());
		WheelVec anchorShip = new WheelVec(worldPosition.getX() + 0.5, worldPosition.getY() + kind.anchorY, worldPosition.getZ() + 0.5);
		WheelBodyState pose = ind.lastState();
		WheelVec anchor, heading;
		double speedAlong = 0;
		if (pose != null) {
			anchor = pose.toWorld(anchorShip);
			heading = pose.rot().apply(forward);
			speedAlong = pose.pointVelocity(anchor).dot(heading);
		} else {
			Vec3 a = VsPhysics.pointToWorld(ship, new Vec3(anchorShip.x, anchorShip.y, anchorShip.z), false);
			Vec3 h = VsPhysics.directionToWorld(ship, new Vec3(forward.x, 0, forward.z), false);
			if (a == null || h == null) return;
			anchor = new WheelVec(a.x, a.y, a.z);
			heading = new WheelVec(h.x, h.y, h.z);
		}

		double rpm = isOverStressed() ? 0.0 : getSpeed();
		WheelCommand cmd = new WheelCommand(controls.brake(), controls.steer(), sequencer.gear(),
				WheelTuning.driveSpeed(kind, rpm), accel);
		boolean gearMoving = kind.retractable && sequencer.moving(wantDown);
		if (cmd.driving() || gearMoving || Math.abs(speedAlong) > 0.1) VsPhysics.wake(ship);

		if (cmd.stowed()) {
			ground = null;
		} else {
			boolean idle = Math.abs(speedAlong) < 0.05 && !cmd.driving();
			if (ground == null || !idle || ++idleTicks >= IDLE_RESAMPLE_TICKS) {
				ground = WheelGround.sample(new WheelLevelProbe(level), anchor, heading, speedAlong,
						kind.radius, kind.travel, System.nanoTime());
				idleTicks = 0;
			}
		}
		ind.putWheel(new WheelSpec(key, anchorShip, forward, kind, ground, cmd, System.nanoTime()));
		refreshStress(ind);
		syncVisuals(ind, key);
	}

	/** 不在船上（地面放着）：只按本方块前面的红石推进收放，方便摆放时看动画。 */
	private boolean wantDownFromLocal() {
		Direction facing = getBlockState().getValue(HorizontalDirectionalBlock.FACING);
		return signal(facing) == 0;
	}

	private void stepSequencer(WheelKind kind, boolean down, boolean unbound) {
		double before = sequencer.gear() + sequencer.door();
		wantDown = down;
		sequencer.step(TICK, down, kind.retractable ? kind.gearSeconds : 0.0);
		if (sequencer.gear() + sequencer.door() != before) setChanged();
		if (unbound && (sentWant != wantDown || Math.abs(sentGear - sequencer.gear()) > 0.2)) {
			sentWant = wantDown;
			sentGear = sequencer.gear();
			sendData();
		}
	}

	/** 本方块 {@code side} 面上收到的红石强度（原版 getSignal 约定）。 */
	private int signal(Direction side) {
		return level == null ? 0 : level.getSignal(worldPosition.relative(side), side);
	}

	/** 应力 = 该轮分到的质量 × 设定加速度 × 半径（折成 SU/RPM），每秒最多更新一次、变化 &gt;5% 才通知网络。 */
	private void refreshStress(VsWheelInducer ind) {
		if (--stressCooldown > 0) return;
		stressCooldown = STRESS_REFRESH_TICKS;
		double share = ind.massHint() / Math.max(1, ind.wheelCount());
		float next = (float) WheelTuning.stressImpact(share, accel, kind().radius);
		if (Math.abs(next - stressImpact) <= 0.05f * Math.max(stressImpact, 1e-3f)) return;
		stressImpact = next;
		lastStressApplied = next;
		if (hasNetwork()) getOrCreateNetwork().updateStressFor(this, next);
	}

	@Override
	public float calculateStressApplied() {
		lastStressApplied = stressImpact;
		return stressImpact;
	}

	private void syncVisuals(VsWheelInducer ind, long key) {
		WheelStepResult r = ind.lastResult();
		int i = ind.indexOf(key);
		double comp = 0, steer = 0, roll = 0;
		boolean contact = false;
		if (r != null && i >= 0 && i < r.compression().length && i < r.steerAngle().length && i < r.rollSpeed().length) {
			comp = r.compression()[i];
			steer = r.steerAngle()[i];
			roll = r.rollSpeed()[i];
			contact = r.normalLoad()[i] > 0;
		}
		visComp = comp;
		visSteer = steer;
		visRoll = roll;
		visContact = contact;
		if (--syncCooldown > 0) return;
		boolean changed = Math.abs(comp - sentComp) > 0.01 || Math.abs(steer - sentSteer) > 0.01
				|| Math.abs(roll - sentRoll) > 0.3 || Math.abs(sequencer.gear() - sentGear) > 0.15 || sentWant != wantDown;
		if (!changed && ++heartbeat < SYNC_HEARTBEAT_TICKS) return;
		heartbeat = 0;
		syncCooldown = SYNC_MIN_TICKS;
		sentComp = comp;
		sentSteer = steer;
		sentRoll = roll;
		sentGear = sequencer.gear();
		sentWant = wantDown;
		sendData();
	}

	// ---- 客户端 ----

	/** 显示上减震最快伸长 / 压缩速度（m/s）：离地时不一帧弹回，着陆 4.5 m/s 下沉也跟得上（geometry.py 同式）。 */
	private static final double VIS_EXTEND_SPEED = 1.5, VIS_COMPRESS_SPEED = 5.0;

	private void clientTick() {
		WheelKind kind = kind();
		sequencer.step(TICK, wantDown, kind.retractable ? kind.gearSeconds : 0.0);
		prevComp = dispComp;
		prevSteer = dispSteer;
		prevSpin = spin;
		double target = sequencer.gear() >= 1.0 ? visComp : 0.0;
		if (target < dispComp) {
			dispComp = Math.max(target, dispComp - VIS_EXTEND_SPEED * TICK);
		} else {
			dispComp += Math.min((target - dispComp) * 0.5, VIS_COMPRESS_SPEED * TICK);
		}
		dispSteer += (visSteer - dispSteer) * 0.5;
		if (visContact && sequencer.gear() >= 1.0) {
			spinRate = visRoll / kind.radius;
		} else {
			// 离地自由转慢；收起时刹住轮子（真飞机收轮会刹停）
			spinRate *= sequencer.gear() < 1.0 ? 0.6 : 0.97;
		}
		spin += spinRate * TICK;
		if (Math.abs(spin) > 1e4) {
			spin %= Math.PI * 2;
			prevSpin = spin;
		}
	}

	/** 渲染用：减震压缩 m（插值）。 */
	public double renderCompression(float partial) { return prevComp + (dispComp - prevComp) * partial; }

	/** 渲染用：转向角 rad（右正，插值）。 */
	public double renderSteer(float partial) { return prevSteer + (dispSteer - prevSteer) * partial; }

	/** 渲染用：轮子滚转角 rad（前滚为正）。 */
	public double renderSpin(float partial) { return prevSpin + (spin - prevSpin) * partial; }

	public double renderGear() { return sequencer.gear(); }

	public double renderDoor() { return sequencer.door(); }

	// ---- 玩家调参：只开放加速度 ----

	/** 空手潜行右键：循环加速度档位（服务端）。 */
	public void cycleAccel(Player player) {
		accel = WheelTuning.nextAccel(accel);
		stressCooldown = 0;
		setChanged();
		sendData();
		player.displayClientMessage(Component.translatable("radaraddon.wheel.accel_set",
				String.format(java.util.Locale.ROOT, "%.1f", accel)), true);
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
		super.addToGoggleTooltip(tooltip, sneaking);
		WheelKind kind = kind();
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.wheel.goggle.accel",
				String.format(java.util.Locale.ROOT, "%.1f", accel))));
		double v = WheelTuning.driveSpeed(kind, isOverStressed() ? 0 : getSpeed());
		tooltip.add(Component.literal("    ").append(Double.isNaN(v)
				? Component.translatable("radaraddon.wheel.goggle.free")
				: Component.translatable("radaraddon.wheel.goggle.target", String.format(java.util.Locale.ROOT, "%.1f", v))));
		if (kind.retractable) {
			tooltip.add(Component.literal("    ").append(Component.translatable(sequencer.gear() >= 1.0
					? "radaraddon.wheel.goggle.gear_down" : sequencer.gear() <= 0.0
					? "radaraddon.wheel.goggle.gear_up" : "radaraddon.wheel.goggle.gear_moving")));
		}
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.wheel.goggle.faces")));
		return true;
	}

	// ---- 存取（新键，不改旧语义） ----

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.putDouble("WheelAccel", accel);
		if (kind().retractable) {
			tag.putDouble("GearPos", sequencer.gear());
			tag.putDouble("GearDoor", sequencer.door());
		}
		if (clientPacket) {
			tag.putBoolean("WantDown", wantDown);
			tag.putFloat("VisComp", (float) visComp);
			tag.putFloat("VisSteer", (float) visSteer);
			tag.putFloat("VisRoll", (float) visRoll);
			tag.putBoolean("VisContact", visContact);
		}
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		double a = tag.contains("WheelAccel") ? tag.getDouble("WheelAccel") : WheelTuning.DRIVE_ACCEL_DEFAULT;
		accel = Double.isFinite(a) ? WheelTuning.clamp(a, WheelTuning.DRIVE_ACCEL_STEPS[0], WheelTuning.DRIVE_ACCEL_MAX)
				: WheelTuning.DRIVE_ACCEL_DEFAULT;
		if (tag.contains("GearPos")) {
			double g = tag.getDouble("GearPos"), d = tag.contains("GearDoor") ? tag.getDouble("GearDoor") : 0.0;
			if (!clientPacket || !clientSynced) {
				sequencer.set(g, d);
			} else {
				// 客户端本地时序与服务端同式同步推进；同步包只做平滑纠偏，不硬跳（原来差 0.05 就跳 = 瞬移）
				sequencer.correctToward(g, d, 0.3);
			}
		}
		if (clientPacket) {
			clientSynced = true;
			wantDown = !tag.contains("WantDown") || tag.getBoolean("WantDown");
			visComp = tag.getFloat("VisComp");
			visSteer = tag.getFloat("VisSteer");
			visRoll = tag.getFloat("VisRoll");
			visContact = tag.getBoolean("VisContact");
		}
	}

	// ---- 生命周期 ----

	private void unbind() {
		if (bound != null) bound.removeWheel(worldPosition.asLong());
		bound = null;
		boundShip = 0;
	}

	@Override
	public void invalidate() {
		unbind();
		super.invalidate();
	}

	@Override
	public void onChunkUnloaded() {
		unbind();
		super.onChunkUnloaded();
	}
}
