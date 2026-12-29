package com.yourname.radaraddon.vehicle.wheel;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.yourname.radaraddon.network.WheelVisualEntry;
import com.yourname.radaraddon.vehicle.catapult.CatapultLink;
import com.yourname.radaraddon.vs2.CatapultHookCandidate;
import com.yourname.radaraddon.vs2.CatapultHookIndex;
import com.yourname.radaraddon.vs2.CatapultLinks;
import com.yourname.radaraddon.vs2.DeckGroundSampler;
import com.yourname.radaraddon.vs2.DeckSample;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsWheelInducer;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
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
 * 新增 NBT（新键，不改旧语义）：{@code WheelAccel}；起落架另存 {@code GearPos}/{@code GearDoor}；前/主起落架另存
 * {@code StrutExt}/{@code StrutExtNow}（支柱加长）。WD-1 非履带车轮另存损伤 {@code WheelTireHp}/{@code WheelHubHp}/{@code WheelGone}
 * （存盘 + 同步）、{@code WheelGoneId}（只存盘），同步包另带修理进度 {@code WheelRepairDone}/{@code WheelRepairNeed}；履带格不写这些键。
 */
public abstract class WheelBlockEntityBase extends KineticBlockEntity {
	private static final int IDLE_RESAMPLE_TICKS = 10;
	private static final int STRESS_REFRESH_TICKS = 20;
	private static final int SYNC_MIN_TICKS = 2;
	private static final int SYNC_HEARTBEAT_TICKS = 40;
	private static final double TICK = 0.05;

	protected double accel = WheelTuning.DRIVE_ACCEL_DEFAULT;
	/** 支柱加长：玩家设的目标（VW-3 起单位 0.1 格，0..30）与液压限速后的当前值（m）。只有可加长的起落架能加长。 */
	protected int extTenths;
	private static final int EXT_TENTHS_MAX = (int) Math.round(WheelTuning.STRUT_EXT_MAX * 10.0);
	protected final StrutExtender ext = new StrutExtender(), dispExtender = new StrutExtender();
	protected double prevExt;
	private double sentExt;
	protected final GearSequencer sequencer = new GearSequencer();
	protected boolean wantDown = true;

	@Nullable
	private VsWheelInducer bound;
	private long boundShip;
	@Nullable
	private WheelGround ground;
	/** EM-1：地形条带所在的甲板船（0 = 世界地面）。 */
	private long deckId;
	private int idleTicks;
	/** TR-6 G：上次采地形条带时本船的 {@link VsWheelInducer#terrainEpoch}。 */
	private long terrainSeen;
	private float stressImpact = (float) WheelTuning.STRESS_MIN;
	private int stressCooldown;
	private int syncCooldown;
	private int heartbeat;
	private double sentComp, sentSteer, sentRoll, sentGear;
	private boolean sentWant = true;
	/** 客户端：是否已收到过一次服务端状态（第一次直接采用，之后只做平滑纠偏）。 */
	private boolean clientSynced;
	/** EM-1：前起落架挂在弹射器上（弹射杆放下）；服务端判定，同步给客户端做动画。 */
	private boolean catBar;
	/** EM-1 R1：给机载雷达 HUD 的弹射器状态（{@link #CAT_NONE} …）与设定末速 m/s（服务端判定，同步给客户端）。 */
	public static final int CAT_NONE = 0, CAT_ZONE = 1, CAT_ALIGN = 2, CAT_HOOKED = 3, CAT_LAUNCH = 4;
	private int catState;
	private int catSpeed;
	/** 弹射器所在甲板船 id（0 = 世界 / 不在弹射器上）：客户端按它算机体相对甲板俯仰。 */
	private long catDeck;
	private double barNow, prevBar;

	// ---- 客户端动画状态（服务端每 0.1 s 左右下发，客户端插值） ----
	protected double visComp, visSteer, visRoll;
	protected boolean visContact;
	private boolean sentContact;
	protected double dispComp, prevComp, dispSteer, prevSteer, spin, prevSpin, spinRate;
	/** TR-4 服务端：本格沿车头的地速 m/s（上一 tick；履带断带后按它累计行驶距离）。 */
	protected double lastSpeedAlong;

	// ---- WD-1 车轮损伤（只对非履带：标准车轮 / 汽车轮胎 / 起落架机轮；履带格 TrackBlockEntity 自己一套、覆盖下面的修理方法） ----
	/** 轮胎 / 轮毂耐久 0..{@link WheelDamage#FULL}（存盘 + 同步；旧档没键 = 满）。 */
	private double tireHp = WheelDamage.FULL, hubHp = WheelDamage.FULL;
	/** 轮子被打飞了（同步；物理 = 不接地，画面只剩支柱）。 */
	private boolean wheelGone;
	/** 服务端：被打飞那一 tick 的 gameTime（这一 tick 仍按车轮保护，同一发不再把支柱也拆掉，{@link WheelArmor#protects}）；不存盘。 */
	private long goneAtTick = Long.MIN_VALUE;
	/** 服务端：打飞出去的那只轮子实体（只存盘；修理时 6 m 内捡回来）。 */
	@Nullable
	private UUID goneWheelId;
	/** 扳手修理进度（服务端累计；客户端只放同步来的值画进度条）。 */
	private final WheelRepair repair = new WheelRepair();
	private int repairStep;
	/** 客户端：上次同步来的轮胎 + 轮毂耐久（掉了 = 中弹，{@link #noteClientHit}）；−1 = 还没收到过。 */
	private double seenWheelHp = -1;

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
		boolean extMoving = stepExtension();
		if (ship == null || id <= 0) {
			unbind();
			stepSequencer(kind, wantDownFromLocal(), true);
			if (extMoving && Math.abs(ext.now() - sentExt) > 0.2) sendData();
			return;
		}
		if (id != boundShip) unbind();
		VsWheelInducer ind = VsPhysics.wheelController(ship);
		if (ind == null) return;
		bound = ind;
		boundShip = id;
		long gameTime = level.getGameTime();
		// 真实质量（VS 2.3 inertiaData；VsPhysics.mass 在 VS 2.3 恒 100 t → 应力按 100 t 摊，轻车也像 100 t 那么费）
		if (gameTime % 20 == 0 || ind.lastState() == null) ind.setMassHint(VsPhysics.inertiaMass(ship));

		BlockState state = getBlockState();
		Direction facing = wheelFacing(state);
		long key = worldPosition.asLong();
		postControls(ind.bus(), key, gameTime, facing);
		WheelControls controls = ind.controls(gameTime);
		// 地面防收锁：有轮子承重时收起指令不执行（收到一半又触地也会放下）
		stepSequencer(kind, !controls.retract() || ind.weightOnWheels(), false);

		WheelVec forward = new WheelVec(facing.getStepX(), 0, facing.getStepZ());
		WheelVec anchorShip = anchorShip(kind, forward);
		// TR-6 G R2：履带车的车体正面碾压——一船一 tick 采一次车头 / 车尾面前方的世界格给物理线程
		if (kind.isTrack()) TrackHullSampler.tick(level, ship, ind, forward, gameTime);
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

		double rpm = driveRpm();
		// EM-1 R2/R4：前轮挂上弹射器后断开转向（真机放下弹射杆即断开前轮转向）、自由随动：轮子和弹射杆顺着轨道（转角 = −机头偏航），
		// 没有侧向力，横向只由导向把弹射杆挂头拉到中线；机身歪着也能坐进梭车，行程中飞机自己摆正
		double steerCmd = controls.steer(), caster = Double.NaN;
		CatapultLink held = kind.hasLaunchBar() ? CatapultLinks.get(id) : null;
		if (held != null && held.noseKey() == key && held.engaged()) {
			steerCmd = 0.0;
			caster = -Math.toRadians(held.yawDeg());
		}
		lastSpeedAlong = speedAlong;
		// GV-1：本船有新鲜的地面 AI 驱动覆盖 → 用它代替 Create 转速与红石量；否则与原式逐字段相同（GroundDriveOverride.command）
		GroundDriveOverride manualDrive = ind.groundDrive();
		if (manualDrive != null && !manualDrive.ai() && !kind.retractable
				&& !com.yourname.radaraddon.crew.CrewModules.crewInput((ServerLevel) level, ship, id, this)) manualDrive = null;
		WheelCommand cmd = GroundDriveOverride.command(manualDrive, gameTime, kind, anchorShip, forward, controls.brake(), steerCmd,
				sequencer.gear(), rpm, accel, extensionNow(), caster, trackFlags());
		// 只改起落架，轮胎和履带继续使用原始 GroundDriveOverride 指令。
		if (kind.isGear()) cmd = ind.gearCommand(cmd);
		boolean gearMoving = kind.retractable && sequencer.moving(wantDown);
		if (kind.retractable) ind.gearClosed(key, !wantDown && !gearMoving);
		if (cmd.driving() || gearMoving || extMoving || Math.abs(speedAlong) > 0.1) VsPhysics.wake(ship);

		if (cmd.stowed()) {
			ground = null;
			deckId = 0;
		} else {
			// 站在别的船甲板上（EM-1）：甲板一直在动，每 tick 在甲板船坞坐标里重采；世界地面静止时按旧规则省采样
			// TR-6 G：本船履带刚碾碎了墙（地形变了）→ 静止也立刻重采，物理不再顶着已经没了的墙
			boolean idle = deckId == 0 && Math.abs(speedAlong) < 0.05 && !cmd.driving() && ind.terrainEpoch() == terrainSeen;
			if (ground == null || !idle || ++idleTicks >= IDLE_RESAMPLE_TICKS) {
				terrainSeen = ind.terrainEpoch();
				long now = System.nanoTime();
				WheelVec down = pose != null ? pose.rot().apply(new WheelVec(0, -1, 0)) : new WheelVec(0, -1, 0);
				WheelVec ownVel = pose != null ? pose.pointVelocity(anchor) : WheelVec.ZERO;
				// TU-1 A 履带负重轮下移：探针窗口跟着轮心系往下（挂点沿船体"下"挪 sampleDrop，深度扣掉同样多）；不下移 = 原式
				double sd = sampleDrop();
				WheelVec sa = sd == 0.0 ? anchor : anchor.addScaled(down, sd);
				double reach = sd == 0.0 ? kind.travel + extensionNow() : kind.travel + extensionNow() - sd;
				DeckSample deck = DeckGroundSampler.sample(level, id, sa, heading, down, ownVel,
						groundReach(), reach, now);
				if (deck != null) {
					ground = deck.ground();
					deckId = deck.deckId();
				} else {
					ground = WheelGround.sample(groundProbe(sa, ownVel.addScaled(heading, -speedAlong)), sa, heading, speedAlong,
							groundReach(), reach, now, stepAssistMax(speedAlong), kind.isTrack(), sampleHalfWidth());
					deckId = 0;
				}
				idleTicks = 0;
			}
			if (deckId > 0) VsPhysics.wake(ship);  // 甲板在动：飞机不能睡
		}
		ind.putWheel(new WheelSpec(key, anchorShip, forward, kind, ground == null ? null : withShoe(ground), cmd, System.nanoTime(), deckId, physicsTune()));
		if (kind.hasLaunchBar()) offerCatapult(ind, id, key, anchorShip, forward, cmd, gameTime);
		refreshStress(ind);
		syncVisuals(ind, key);
		if (kind.isGear()) ind.landingTick((ServerLevel) level, ship, gameTime);
	}

	/**
	 * EM-1：前起落架放下锁定 → 登记为可挂钩（键 = 脚下甲板船，世界地面按维度）；挂点 = 前轮轮轴（船坞坐标）。
	 * R4：不再要求本 tick 承重（有人驾驶时机头一颠就掉登记、2 tick 后脱钩）；离甲板多高由弹射器按杆长判（{@code CatapultShot.inHookZone}）。
	 * 同时把弹射器状态同步给客户端：弹射杆放下（R2：挂上且挂头对正、坐进梭车后才放）、甲板船（画面上按机体相对甲板俯仰修正
	 * 弹射杆放下角）与 HUD 钮（在挂钩区 / 对正中 / 可弹射 / 弹射中 + 设定末速）。
	 */
	private void offerCatapult(VsWheelInducer ind, long aircraftId, long key, WheelVec anchorShip, WheelVec forward, WheelCommand cmd,
			long gameTime) {
		CatapultLink link = CatapultLinks.get(aircraftId);
		boolean engaged = link != null && link.noseKey() == key && link.engaged();
		boolean bar = engaged && link.seated();
		CatapultLink shown = engaged ? link : CatapultLinks.zone(aircraftId, gameTime);
		int state = CAT_NONE;
		if (engaged) {
			state = link.phase() != com.yourname.radaraddon.vehicle.catapult.CatapultPhase.HOOKED ? CAT_LAUNCH
					: link.seatReady() ? CAT_HOOKED : CAT_ALIGN;
		} else if (shown != null) {
			state = CAT_ZONE;
		}
		int speed = shown == null ? 0 : (int) Math.round(shown.endSpeed());
		long deck = shown == null ? 0 : shown.deckId();
		if (bar != catBar || state != catState || speed != catSpeed || deck != catDeck) {
			catBar = bar;
			catState = state;
			catSpeed = speed;
			catDeck = deck;
			sendData();
		}
		if (cmd.stowed() || sequencer.gear() < 1.0) return;
		WheelStepResult r = ind.lastResult();
		int i = ind.indexOf(key);
		if (r == null || i < 0 || i >= r.compression().length) return;
		// VW-2：大轮前起落架的挂点虚拟到标准前轮的轮轴高度（弹射杆铰点离甲板同高），弹射物理与标准前轮相同
		WheelVec hook = anchorShip.add(new WheelVec(0, -(kind().travel + ext.now() - r.compression()[i] + kind().launchBarHubDrop()), 0));
		long deckKey = deckId > 0 ? deckId : CatapultHookIndex.worldKey(level);
		CatapultHookIndex.offer(deckKey, new CatapultHookCandidate(aircraftId, key, hook, forward, ind, gameTime));
	}

	/** 支柱加长按液压速度向目标靠（服务端；要收起时先缩回 0，见 {@link StrutExtender}）；返回是否还在动。 */
	private boolean stepExtension() {
		boolean moving = ext.step(TICK, LandingGearPose.extendable(kind()) ? extTenths / 10.0 : 0.0, wantDown, sequencer.gear());
		if (moving) setChanged();
		return moving;
	}

	/** 不在船上（地面放着）：只按本方块前面的红石推进收放，方便摆放时看动画。 */
	private boolean wantDownFromLocal() {
		Direction facing = getBlockState().getValue(HorizontalDirectionalBlock.FACING);
		return signal(facing) == 0;
	}

	private void stepSequencer(WheelKind kind, boolean down, boolean unbound) {
		double before = sequencer.gear() + sequencer.door();
		wantDown = down;
		sequencer.step(TICK, ext.holdDown(down), kind.retractable ? kind.gearSeconds : 0.0);  // 加长段缩完才折叠
		if (sequencer.gear() + sequencer.door() != before) setChanged();
		if (unbound && (sentWant != wantDown || Math.abs(sentGear - sequencer.gear()) > 0.2)) {
			sentWant = wantDown;
			sentGear = sequencer.gear();
			sendData();
		}
	}

	/**
	 * 减震挂点（船坞坐标）：方块中心高度按种类（{@link WheelKind#anchorY}），沿车头偏 {@link WheelKind#anchorFwd}。
	 * VW-3：半砖平收起落架装在上半格时整套上移半格；CT-1 汽车轮胎覆盖为外侧轮心（{@link CarTireMount}）。
	 */
	protected WheelVec anchorShip(WheelKind kind, WheelVec forward) {
		return new WheelVec(worldPosition.getX() + 0.5,
				worldPosition.getY() + kind.anchorY + FlatLandingGearBlock.offsetY(getBlockState()), worldPosition.getZ() + 0.5)
				.addScaled(forward, kind.anchorFwd);
	}

	/** 支柱沿船体向下再伸出多少 m（交给物理的 {@link WheelCommand#extension}）：默认起落架加长；TR-3 履带格 = 液气悬挂升高量。 */
	protected double extensionNow() {
		return ext.now();
	}

	/**
	 * TU-1 调校数值框：{@link #tuneSlot} 不是 null 的种类（履带格、汽车轮胎）挂一个 {@link WheelTuneBehaviour}。
	 * 机械动力在构造里调这里（子类字段还没赋值）：只许用静态的框位置。
	 */
	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
		super.addBehaviours(behaviours);
		ValueBoxTransform slot = tuneSlot();
		if (slot != null) behaviours.add(new WheelTuneBehaviour(this, slot));
	}

	/** 调校数值框放哪（null = 这种车轮不能调）；在构造期被调，不许读实例字段。 */
	@Nullable
	protected ValueBoxTransform tuneSlot() {
		return null;
	}

	@Nullable
	private WheelTuneBehaviour tuneBehaviour() {
		return getBehaviour(ScrollValueBehaviour.TYPE) instanceof WheelTuneBehaviour t ? t : null;
	}

	/** 本格调校（不能调的种类 = 默认）：每 tick 随 {@link WheelSpec} 交给物理。 */
	public WheelTune tune() {
		WheelTuneBehaviour t = tuneBehaviour();
		return t == null ? WheelTune.DEFAULT : t.tune();
	}

	/** 交给物理的调校（默认 = {@link #tune}；IB-1 大号交错负重轮另乘按层数的阻尼倍数）。 */
	protected WheelTune physicsTune() {
		return tune();
	}

	/** 设本格调校（不往外传）。 */
	public void applyTune(WheelTune next) {
		WheelTuneBehaviour t = tuneBehaviour();
		if (t != null) t.setTune(next);
	}

	/** 数值框 / 剪贴板改了第 {@code row} 行（服务端）：默认只改本格并唤醒船；履带格整排同改（{@code TrackBlockEntity} 覆盖）。 */
	protected void onTuneChanged(int row, WheelTune next) {
		if (!VsPhysics.isLiveLevel(level)) return;
		applyTune(next);
		long ship = boundShipId();
		if (ship > 0) VsPhysics.wakeById(ship);
	}

	/** 本格当前挂在哪艘船上（服务端；0 = 不在船上）。 */
	protected long boundShipId() {
		return boundShip;
	}

	/** TR-3 地形条带沿车头两头至少采多远（m）：默认轮半径；履带格按接地外形（{@link TrackPose#shoeReach}）。 */
	protected double groundReach() {
		return kind().radius;
	}

	/**
	 * TU-1 A 地形条带（与甲板射线）的探针挂点沿船体"下"再挪多少 m、深度同样扣掉（窗口跟着轮心系走）：默认 0 = 原式；履带格 = 负重轮下移
	 * （{@code TrackBlockEntity.sampleDrop}）。
	 */
	protected double sampleDrop() {
		return 0.0;
	}

	/** TR-4 本格挂着的那艘船的车轮控制器（服务端；没在船上 = null）。 */
	@Nullable
	protected VsWheelInducer boundInducer() {
		return bound;
	}

	/**
	 * TR-4 交给物理的损伤标志（{@link WheelCommand#track}）：WD-1 默认按本轮损伤（{@link WheelDamage#flags}：完好 0、爆胎
	 * {@link WheelCommand#WHEEL_FLAT}、打飞 {@link WheelCommand#TRACK_LOST}）；履带格按本格 / 本排损伤（{@link TrackDamage#flags}）覆盖。
	 */
	protected int trackFlags() {
		return WheelDamage.flags(wheelState());
	}

	/** TR-4 地形条带两侧剖面离中线 m：默认 0（只采中线，圆轮原式）；履带格按履带板宽（{@link TrackPose#sideHalf}）。 */
	protected double sampleHalfWidth() {
		return 0.0;
	}

	/** TR-3 交给物理线程前给地形条带挂上接地外形：默认不挂（圆轮）；履带格挂整格平段 + 端轮（{@link TrackPose#shoe}）。 */
	protected WheelGround withShoe(WheelGround g) {
		return g;
	}

	/**
	 * 世界地面的地形高度探针（主线程；{@code anchor} = 挂点世界坐标、{@code lateralVel} = 挂点去掉沿车头分量的速度 m/s）：默认只看方块
	 * （{@link WheelLevelProbe}）；TR-5 履带格再叠上地上的链条（{@link TrackChainProbe}）。
	 */
	protected WheelHeightProbe groundProbe(WheelVec anchor, WheelVec lateralVel) {
		// WP-1 P1：整船共用的方块列缓存（只在服务端主线程、serverWheelTick 里调到这里；本格已绑 bound）
		VsWheelInducer ind = bound;
		if (ind != null) return ind.columnCache(level, level.getGameTime(), ind.terrainEpoch());
		return new WheelLevelProbe(level);
	}

	/** 台阶辅助高度（格）：默认 {@link WheelTuning#STEP_ASSIST_MAX}；TR-2 履带按端轮抬高覆盖（{@code speedAlong} 正 = 前进）。 */
	protected double stepAssistMax(double speedAlong) {
		return WheelTuning.STEP_ASSIST_MAX;
	}

	/** 驱动转速（RPM，正 = 往车头）：默认本格 Create 转速 × {@link #driveSign}（过载 0）；GT-1 巨型负重轮取它那条履带的主动轮。 */
	protected double driveRpm() {
		return isOverStressed() ? 0.0 : getSpeed() * driveSign();
	}

	/** 车头方向（物理前向 / 红石面）：默认方块 FACING；GT-1 巨型负重轮成形后 = 朝诱导轮那头。 */
	protected Direction wheelFacing(BlockState state) {
		return state.getValue(HorizontalDirectionalBlock.FACING);
	}

	/** 本格此刻报给 Create 网络的应力（SU/RPM）：GT-1 主动轮汇总它那条履带各负重轮的。 */
	public float stressNow() {
		return stressImpact;
	}

	/** Create 正转速对应车头方向的符号：竖轴驱动的车轮 / 起落架 = +1；CT-1 汽车轮胎按真实滚动方向（{@link CarTireMount#driveSign}）。 */
	protected double driveSign() {
		return 1.0;
	}

	/** 向全船汇总报本 tick 的红石（以车头 FACING 为前）：前面 = 收起，后面 = 刹车，左 / 右面 = 转向。CT-1 汽车轮胎覆盖。 */
	protected void postControls(WheelControlBus bus, long key, long gameTime, Direction facing) {
		bus.post(key, gameTime, signal(facing), signal(facing.getOpposite()),
				signal(facing.getCounterClockWise()), signal(facing.getClockWise()));
	}

	/** 护目镜最后一行（接法说明）的翻译键。 */
	protected String facesKey() {
		return "radaraddon.wheel.goggle.faces";
	}

	/** 本方块 {@code side} 面上收到的红石强度（原版 getSignal 约定）；邻格区块未加载按 0（PERF-4，不为读红石加载区块）。 */
	protected int signal(Direction side) {
		return level == null ? 0 : com.yourname.radaraddon.world.LoadedBlocks.signal(level, worldPosition.relative(side), side);
	}

	/**
	 * 应力 = 该轮分到的质量 × 设定加速度 × 驱动半径（履带 = 主动轮，其他 = 轮半径；折成 SU/RPM；车轮再减半，{@link WheelTuning#WHEEL_STRESS_SCALE}），
	 * 每秒最多更新一次、变化 &gt;5% 才通知网络。
	 */
	private void refreshStress(VsWheelInducer ind) {
		if (--stressCooldown > 0) return;
		stressCooldown = STRESS_REFRESH_TICKS;
		double share = ind.massHint() / Math.max(1, ind.wheelCount());
		float next = (float) WheelTuning.stressImpact(kind(), share, accel);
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
				|| Math.abs(roll - sentRoll) > 0.3 || Math.abs(sequencer.gear() - sentGear) > 0.15 || sentWant != wantDown
				|| (kind().isGear() && contact != sentContact)
				|| Math.abs(ext.now() - sentExt) > 0.2;
		if (!changed && ++heartbeat < SYNC_HEARTBEAT_TICKS) return;
		heartbeat = 0;
		syncCooldown = SYNC_MIN_TICKS;
		sentContact = contact;
		sentComp = comp;
		sentSteer = steer;
		sentRoll = roll;
		sentGear = sequencer.gear();
		sentWant = wantDown;
		sentExt = ext.now();
		queueVisualSync();
	}

	/**
	 * WP-1 P3 高频视觉同步（{@link #syncVisuals}、履带排尾格变速箱、液气）：登记进本 tick 的每船批（{@link WheelVisualBatch}，tick 末按区块一个
	 * {@code WheelVisualsPacket}），不再各自 {@code sendData}。事件类同步（右键设定、受损、弹射器状态……）和首包 / 区块重载的整份 NBT 照旧。
	 */
	protected void queueVisualSync() {
		if (!WheelVisualBatch.add(this)) sendData();
	}

	/** 批同步用：本格此刻的视觉状态（服务端主线程，批 flush 时取；字段口径与 {@link #write(CompoundTag, boolean)} 的客户端包一致）。 */
	WheelVisualEntry snapshotVisuals() {
		WheelVisualEntry e = new WheelVisualEntry(worldPosition.asLong());
		e.contact = visContact;
		e.wantDown = wantDown;
		e.comp = visComp;
		e.steer = visSteer;
		e.roll = visRoll;
		if (kind().retractable) {
			e.hasGear = true;
			e.gear = sequencer.gear();
			e.door = sequencer.door();
		}
		if (LandingGearPose.extendable(kind())) {
			e.hasExt = true;
			e.ext = ext.now();
		}
		fillTrackVisuals(e);
		return e;
	}

	/** 履带格往批条目里补自己的段（液气 / 排尾格变速箱 / 板相位）；默认没有。 */
	protected void fillTrackVisuals(WheelVisualEntry e) {
	}

	// ---- 客户端 ----

	/** 弹射杆放下 / 收起用时 s（只影响画面）。 */
	private static final double LAUNCH_BAR_SECONDS = 0.6;

	/** 显示上减震最快伸长 / 压缩速度（m/s）：离地时不一帧弹回，着陆 4.5 m/s 下沉也跟得上（geometry.py 同式）。 */
	private static final double VIS_EXTEND_SPEED = 1.5, VIS_COMPRESS_SPEED = 5.0;

	private void clientTick() {
		WheelKind kind = kind();
		if (kind.isGear()) LandingGearClientIndex.add(this);  // HUD 与滑行（含固定尾轮）
		sequencer.step(TICK, dispExtender.holdDown(wantDown), kind.retractable ? kind.gearSeconds : 0.0);
		prevComp = dispComp;
		prevSteer = dispSteer;
		prevSpin = spin;
		prevExt = dispExtender.now();
		// 支柱加长：客户端按同一规则走（同步包只纠偏）
		dispExtender.step(TICK, LandingGearPose.extendable(kind) ? extTenths / 10.0 : 0.0, wantDown, sequencer.gear());
		double target = sequencer.gear() >= 1.0 ? visComp : 0.0;
        if (!visContact && this instanceof TrackBlockEntity track)
            target = track.bridgeCompression(target);
		if (target < dispComp) {
			dispComp = Math.max(target, dispComp - VIS_EXTEND_SPEED * TICK);
		} else {
			dispComp += Math.min((target - dispComp) * 0.5, VIS_COMPRESS_SPEED * TICK);
		}
		dispSteer += (visSteer - dispSteer) * 0.5;
		if (visContact && sequencer.gear() >= 1.0) {
			// WD-1 爆胎：按瘪了的半径滚（同物理 WheelSpec.radius）
			spinRate = visRoll / (wheelState() == WheelDamage.FLAT ? kind.radius * WheelTuning.FLAT_RADIUS : kind.radius);
		} else {
			// 离地自由转慢；收起时刹住轮子（真飞机收轮会刹停）
			spinRate *= sequencer.gear() < 1.0 ? 0.6 : 0.97;
		}
		spin += spinRate * TICK;
		prevBar = barNow;
		barNow = catBar ? Math.min(1.0, barNow + TICK / LAUNCH_BAR_SECONDS) : Math.max(0.0, barNow - TICK / LAUNCH_BAR_SECONDS);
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

	/** 渲染用：支柱加长（格，插值）。 */
	public double renderExtension(float partial) { return prevExt + (dispExtender.now() - prevExt) * partial; }

	public double renderDoor() { return sequencer.door(); }

	/** HUD 用：弹射器状态（CAT_*）与设定末速 m/s。 */
	public int catapultState() { return catState; }

	public int catapultSpeed() { return catSpeed; }

	/** 渲染用：弹射杆放下程度 0（收起贴支柱）..1（放下挂在梭车上）。 */
	public double renderLaunchBar(float partial) { return prevBar + (barNow - prevBar) * partial; }

	/**
	 * 渲染用（EM-1 R2）：机体相对弹射器甲板的低头角 rad（抬头为负）。弹射杆是铰接的、挂头由梭车托着，放下角按它修正
	 * （{@link LandingGearPose#launchBarRotX(double, double)}），挂头一直坐在推块前、甲板上方。用 VS 渲染变换；读不到时按 0。
	 */
	public double renderBarPitch() {
		if ((barNow <= 0 && prevBar <= 0) || level == null) return 0.0;
		Object ship = VsPhysics.shipAt(level, worldPosition);
		if (ship == null) return 0.0;
		Direction f = getBlockState().getValue(HorizontalDirectionalBlock.FACING);
		Vec3 fw = VsPhysics.directionToWorld(ship, new Vec3(f.getStepX(), 0, f.getStepZ()), true);
		Object deck = catDeck > 0 ? VsPhysics.shipById(level, catDeck) : null;
		Vec3 up = deck == null ? null : VsPhysics.directionToWorld(deck, new Vec3(0, 1, 0), true);
		if (up == null) up = new Vec3(0, 1, 0);
		if (fw == null || fw.lengthSqr() < 1e-9 || up.lengthSqr() < 1e-9) return 0.0;
		double s = fw.normalize().dot(up.normalize());
		return -Math.asin(Math.max(-0.5, Math.min(0.5, s)));
	}

	/** 起落架手柄方向（服务端汇总红石 + HUD 手柄 + 地面防收锁后的结果，客户端由同步包得到）。 */
	public boolean leverDown() { return wantDown; }

	// ---- 玩家调参：加速度；前/主起落架还能调支柱加长 ----

	/**
	 * 空手右键（不潜行）：支柱加长 ± 0.1 格（VW-3；原来 0 → 1 → 2 → 3 整格循环），夹在 0..3 格（服务端；液压 0.5 格/秒伸缩，
	 * 停在地上会把飞机平稳顶起 / 放低）。
	 */
	public boolean stepExtension(Player player, int tenths) {
		if (!LandingGearPose.extendable(kind())) return false;
		extTenths = Math.max(0, Math.min(EXT_TENTHS_MAX, extTenths + tenths));
		setChanged();
		sendData();
		player.displayClientMessage(Component.translatable("radaraddon.wheel.ext_set", extText()), true);
		return true;
	}

	/** 设定的加长格数（一位小数）。 */
	private String extText() {
		return String.format(java.util.Locale.ROOT, "%.1f", extTenths / 10.0);
	}

	/** 空手潜行右键：循环加速度档位（服务端）。 */
	public void cycleAccel(Player player) {
		accel = WheelTuning.nextAccel(accel);
		stressCooldown = 0;
		setChanged();
		sendData();
		// TR-4 履带：同一个设定当功率重量比用（× 10 hp/t，{@link TrackGearbox}）
		player.displayClientMessage(kind().isTrack()
				? Component.translatable("radaraddon.wheel.power_set", hpPerTon())
				: Component.translatable("radaraddon.wheel.accel_set", String.format(java.util.Locale.ROOT, "%.1f", accel)), true);
	}

	/** TR-4 履带的功率重量比 hp/t（= 加速度设定 × {@link TrackGearbox#HP_PER_TON_PER_ACCEL}）。 */
	private String hpPerTon() {
		return String.format(java.util.Locale.ROOT, "%.0f", accel * TrackGearbox.HP_PER_TON_PER_ACCEL);
	}

	/** TR-4 护目镜里加几行（履带：损伤，覆盖）；WD-1 默认 = 车轮损伤（打飞 / 轮胎轮毂耐久），完好不加。 */
	protected void addGoggleExtra(List<Component> tooltip) {
		if (kind().isTrack()) return;
		if (wheelGone) {
			tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.wheel.goggle.gone")));
		} else if (damaged()) {
			tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.wheel.goggle.damage",
					(int) Math.round(tireHp), (int) Math.round(hubHp))));
		}
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
		super.addToGoggleTooltip(tooltip, sneaking);
		WheelKind kind = kind();
		tooltip.add(Component.literal("    ").append(kind.isTrack()
				? Component.translatable("radaraddon.wheel.goggle.power", hpPerTon())
				: Component.translatable("radaraddon.wheel.goggle.accel", String.format(java.util.Locale.ROOT, "%.1f", accel))));
		addGoggleExtra(tooltip);
		double v = WheelTuning.driveSpeed(kind, isOverStressed() ? 0 : getSpeed() * driveSign());
		tooltip.add(Component.literal("    ").append(Double.isNaN(v)
				? Component.translatable("radaraddon.wheel.goggle.free")
				: Component.translatable("radaraddon.wheel.goggle.target", String.format(java.util.Locale.ROOT, "%.1f", v))));
		if (kind.retractable) {
			tooltip.add(Component.literal("    ").append(Component.translatable(sequencer.gear() >= 1.0
					? "radaraddon.wheel.goggle.gear_down" : sequencer.gear() <= 0.0
					? "radaraddon.wheel.goggle.gear_up" : "radaraddon.wheel.goggle.gear_moving")));
		}
		if (LandingGearPose.extendable(kind)) {
			tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.wheel.goggle.ext",
					extText(), String.format(java.util.Locale.ROOT, "%.1f", ext.now()))));
		}
		tooltip.add(Component.literal("    ").append(Component.translatable(facesKey())));
		return true;
	}

	// ---- WD-1 车轮损伤与扳手修理（服务端改、同步给客户端；履带格 TrackBlockEntity 覆盖 damaged / repairTick / repairDone / repairNeed / repairHudKey） ----

	/** 本轮状态 {@link WheelDamage#OK} / FLAT / GONE（履带格恒 OK：履带自己一套）。 */
	public int wheelState() {
		if (kind().isTrack()) return WheelDamage.OK;
		return wheelGone ? WheelDamage.GONE : WheelDamage.state(tireHp, hubHp);
	}

	public double tireHp() { return tireHp; }

	public double hubHp() { return hubHp; }

	/** 轮子被打飞了（同步）。 */
	public boolean wheelGone() { return wheelGone; }

	/** 服务端：被打飞那一 tick（{@link WheelArmor#protects}：这一 tick 仍保护）；没打飞 = {@link Long#MIN_VALUE}。 */
	public long goneAtTick() { return goneAtTick; }

	/** 服务端：打飞出去的轮子实体 UUID（B 接实体前为 null）。 */
	@Nullable
	public UUID goneWheelId() { return goneWheelId; }

	/**
	 * 服务端：一发穿甲 / 破甲打在本轮（{@link WheelArmor#hit}）。{@code round} = {@link TrackDamage#BIG_AP} / AUTO_AP / HEAT（认不出的不伤），
	 * {@code fast} = 机炮高速穿甲，{@code at} = 命中点（船坞坐标，null = 方块中心），{@code shellVel} = 弹丸世界速度 m/s（打飞方向；null = 不知道）。
	 * 扣耐久（{@link WheelDamage#hit}）→ 变成打飞的那一下记 {@link #goneAtTick}、{@link #dropWheel} → 存盘 + 同步 + 特效 + 叫醒船。返回是否扣了。
	 */
	public boolean applyWheelHit(int round, boolean fast, @Nullable Vec3 at, @Nullable Vec3 shellVel) {
		if (kind().isTrack() || wheelGone || !(level instanceof ServerLevel sl) || !WheelDamage.harms(round)) return false;
		int before = wheelState();
		double[] hp = WheelDamage.hit(tireHp, hubHp, round, fast);
		tireHp = hp[0];
		hubHp = hp[1];
		afterDamage(sl, before, at, shellVel, round == TrackDamage.HEAT, round == TrackDamage.AUTO_AP);
		return true;
	}

	/** 硬着陆及测试指令（{@code /wheelbreak tire|hub}，服务端）：立即爆胎 / 打飞。已经打飞的不再动，返回 false。 */
	public boolean breakWheelNow(boolean hub) {
		if (kind().isTrack() || wheelGone || !(level instanceof ServerLevel sl)) return false;
		int before = wheelState();
		tireHp = 0.0;
		if (hub) hubHp = 0.0;
		afterDamage(sl, before, null, null, false, false);
		return true;
	}

	/** 扣完耐久以后：变成打飞记 tick、生成轮子；存盘 + 同步、特效、叫醒船。 */
	private void afterDamage(ServerLevel sl, int before, @Nullable Vec3 at, @Nullable Vec3 shellVel, boolean heat, boolean small) {
		int after = WheelDamage.state(tireHp, hubHp);
		Vec3 here = Vec3.atCenterOf(worldPosition);
		WheelDamageFx.hit(sl, TrackDamageFx.world(level, worldPosition, at == null ? here : at), before, after, heat, small);
		if (after == WheelDamage.GONE) {
			wheelGone = true;
			hubHp = 0.0;
			goneAtTick = level.getGameTime();
			repair.reset();
			dropWheel(sl, shellVel);
		}
		damageChanged();
	}

	/**
	 * 服务端：本轮刚被打飞（{@link #applyWheelHit} / 测试指令；打飞那一下只调一次）：碎块特效 + 汽车轮胎 / 起落架机轮生成一只打飞的轮子实体
	 * （{@link ThrownWheelEntity#dropWheel}，记下 UUID，修理时 6 m 内捡回来）；标准车轮是静态模型，只有粒子 / 声音 / 物理。
	 */
	protected void dropWheel(ServerLevel sl, @Nullable Vec3 shellVel) {
		WheelDamageFx.knockedOff(sl, TrackDamageFx.world(level, worldPosition, Vec3.atCenterOf(worldPosition)));
		ThrownWheelEntity e = ThrownWheelEntity.dropWheel(this, shellVel);
		goneWheelId = e == null ? null : e.getUUID();
	}

	/** 损伤 / 修好后：存盘 + 整份同步 + 叫醒船（物理换标志）。 */
	private void damageChanged() {
		setChanged();
		sendData();
		long ship = boundShipId();
		if (ship > 0) VsPhysics.wakeById(ship);
	}

	/** 有没修好的损伤（轮胎 / 轮毂掉了耐久或打飞了）；履带格覆盖（{@code TrackBlockEntity.damaged}）。 */
	public boolean damaged() {
		return !kind().isTrack() && (wheelGone || tireHp < WheelDamage.FULL || hubHp < WheelDamage.FULL);
	}

	/** 客户端进度条：已修 s / 要修 s（履带格覆盖）。 */
	public double repairDone() { return repair.done(); }

	public double repairNeed() { return repair.need(); }

	/** 进度条文字的翻译键（{@code client.TrackRepairClient}）：车轮 = 修轮胎 / 装回捡来的轮子 / 现场换新轮子；履带格覆盖（原 5 个键）。 */
	public String repairHudKey(double need) {
		if (!wheelGone) return "radaraddon.wheel.repair.hud";
		return need > WheelRepair.REFIT_SECONDS ? "radaraddon.wheel.repair.hud_new" : "radaraddon.wheel.repair.hud_refit";
	}

	/**
	 * 服务端：玩家拿扳手对着本格按住（每 4 tick 一次，{@code TrackRepairPacket}；人在不在车上、手里是不是扳手、够不够得着由收包处判）。
	 * 照履带：车在动修不了；爆胎 / 掉了耐久 {@link WheelRepair#FLAT_SECONDS}；打飞了 → 地上那只轮子在 {@link WheelRepair#RANGE} m 内 =
	 * {@link WheelRepair#REFIT_SECONDS} 捡回来装上（实体消失）、离太远 = 提示开回去、找不到 = {@link WheelRepair#NEW_SECONDS} 现场换新。
	 * 进度只在 {@link WheelRepair} 里算。返回给玩家看的提示键（null = 正常进行中）。履带格覆盖（{@code TrackBlockEntity.repairTick}）。
	 */
	@Nullable
	public String repairTick(ServerPlayer player) {
		if (kind().isTrack() || !(level instanceof ServerLevel sl)) return null;
		if (!damaged()) return "radaraddon.wheel.repair.fine";
		if (Math.abs(lastSpeedAlong) > TrackBlockEntity.REPAIR_MAX_SPEED) return "radaraddon.wheel.repair.moving";
		Vec3 here = TrackDamageFx.world(level, worldPosition, Vec3.atCenterOf(worldPosition));
		Entity wheel = wheelGone ? thrownWheel(sl) : null;
		if (wheel != null && wheel.position().distanceTo(here) > WheelRepair.RANGE) return "radaraddon.wheel.repair.far";
		double need = WheelRepair.need(wheelState(), wheel != null);
		long now = level.getGameTime();
		if (repair.starting(now)) WheelDamageFx.repairStart(sl, here);
		boolean done = repair.step(now, need);
		if (++repairStep % 2 == 0) {
			player.swing(InteractionHand.MAIN_HAND, true);
			WheelDamageFx.repairTick(sl, here, repairStep / 2);
		}
		if (!done) {
			sendData();
			return null;
		}
		// 修好了：打飞的那只捡回来装上（6 m 内的实体消失）
		if (wheel != null) wheel.discard();
		restoreWheel();
		damageChanged();
		WheelDamageFx.repaired(sl, here);
		return wheel != null ? "radaraddon.wheel.repair.wheel" : "radaraddon.wheel.repair.done";
	}

	/** 测试指令（{@code /wheelbreak repair}，服务端）：立即修好（地上那只轮子消失）。 */
	public void repairWheelNow() {
		if (kind().isTrack() || !(level instanceof ServerLevel sl)) return;
		Entity wheel = thrownWheel(sl);
		if (wheel != null) wheel.discard();
		restoreWheel();
		damageChanged();
	}

	/** 打飞出去的那只轮子（实体还在、已加载）；没有 = null。 */
	@Nullable
	private Entity thrownWheel(ServerLevel sl) {
		return goneWheelId != null && sl.getEntity(goneWheelId) instanceof ThrownWheelEntity w ? w : null;
	}

	private void restoreWheel() {
		tireHp = hubHp = WheelDamage.FULL;
		wheelGone = false;
		goneAtTick = Long.MIN_VALUE;
		goneWheelId = null;
		repair.reset();
	}

	// ---- 存取（新键，不改旧语义） ----

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.putDouble("WheelAccel", accel);
		if (LandingGearPose.extendable(kind())) {
			tag.putInt("StrutExt", Math.round(extTenths / 10.0f));  // 旧键：整格（旧版本读得懂）
			tag.putInt("StrutExtTenths", extTenths);
			tag.putDouble("StrutExtNow", ext.now());
		}
		if (kind().retractable) {
			tag.putDouble("GearPos", sequencer.gear());
			tag.putDouble("GearDoor", sequencer.door());
		}
		// WD-1 新键，只在非履带写（履带格 NBT / 包逐字节不变）
		if (!kind().isTrack()) writeWheelDamage(tag, clientPacket);
		if (clientPacket) {
			tag.putBoolean("WantDown", wantDown);
			tag.putFloat("VisComp", (float) visComp);
			tag.putFloat("VisSteer", (float) visSteer);
			tag.putFloat("VisRoll", (float) visRoll);
			tag.putBoolean("VisContact", visContact);
			tag.putBoolean("CatBar", catBar);
			tag.putByte("CatState", (byte) catState);
			tag.putShort("CatSpeed", (short) catSpeed);
			tag.putLong("CatDeck", catDeck);
		}
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		double a = tag.contains("WheelAccel") ? tag.getDouble("WheelAccel") : WheelTuning.DRIVE_ACCEL_DEFAULT;
		accel = Double.isFinite(a) ? WheelTuning.clamp(a, WheelTuning.DRIVE_ACCEL_STEPS[0], WheelTuning.DRIVE_ACCEL_MAX)
				: WheelTuning.DRIVE_ACCEL_DEFAULT;
		int tenths = tag.contains("StrutExtTenths") ? tag.getInt("StrutExtTenths") : tag.getInt("StrutExt") * 10;  // 旧存档只有整格
		extTenths = Math.max(0, Math.min(EXT_TENTHS_MAX, tenths));
		double en = tag.contains("StrutExtNow") ? tag.getDouble("StrutExtNow") : extTenths / 10.0;
		en = clampExtNow(en);
		boolean hasGear = tag.contains("GearPos");
		double g = hasGear ? tag.getDouble("GearPos") : 0.0, d = hasGear && tag.contains("GearDoor") ? tag.getDouble("GearDoor") : 0.0;
		if (!clientPacket) {
			ext.set(en);
			if (hasGear) sequencer.set(g, d);
		} else {
			applyClientVisuals(en, hasGear, g, d, !tag.contains("WantDown") || tag.getBoolean("WantDown"), tag.getFloat("VisComp"),
					tag.getFloat("VisSteer"), tag.getFloat("VisRoll"), tag.getBoolean("VisContact"));
			catBar = tag.getBoolean("CatBar");
			catState = tag.getByte("CatState");
			catSpeed = tag.getShort("CatSpeed");
			catDeck = tag.getLong("CatDeck");
		}
		if (!kind().isTrack()) readWheelDamage(tag, clientPacket);
	}

	/** WD-1 写损伤（只给非履带）：耐久 / 打飞存盘 + 同步；地上那只轮子的 UUID 只存盘；同步包另带修理进度。 */
	private void writeWheelDamage(CompoundTag tag, boolean clientPacket) {
		tag.putDouble("WheelTireHp", tireHp);
		tag.putDouble("WheelHubHp", hubHp);
		tag.putBoolean("WheelGone", wheelGone);
		if (!clientPacket && goneWheelId != null) tag.putUUID("WheelGoneId", goneWheelId);
		if (clientPacket) {
			tag.putDouble("WheelRepairDone", repair.done());
			tag.putDouble("WheelRepairNeed", repair.need());
		}
	}

	/** WD-1 读损伤（旧档没键 = 满耐久、在车上）；打飞与轮毂耐久互相对齐。客户端另收修理进度。 */
	private void readWheelDamage(CompoundTag tag, boolean clientPacket) {
		tireHp = tag.contains("WheelTireHp") ? WheelDamage.clampHp(tag.getDouble("WheelTireHp")) : WheelDamage.FULL;
		hubHp = tag.contains("WheelHubHp") ? WheelDamage.clampHp(tag.getDouble("WheelHubHp")) : WheelDamage.FULL;
		wheelGone = tag.getBoolean("WheelGone");
		if (wheelGone) hubHp = 0.0;
		else if (!(hubHp > 0)) wheelGone = true;
		if (!clientPacket) goneWheelId = tag.hasUUID("WheelGoneId") ? tag.getUUID("WheelGoneId") : null;
		if (clientPacket) {
			repair.show(tag.getDouble("WheelRepairDone"), tag.getDouble("WheelRepairNeed"), VsPhysics.isLiveLevel(level) ? level.getGameTime() : 0L);
			noteClientHit();
		}
	}

	/** WD-1 客户端：同步来的轮胎 + 轮毂耐久掉了 = 这只轮子中弹，坐在这条船上的人镜头抖一下（{@code client.WheelHitFx}；照履带 TrackDriveFx.hit）。 */
	private void noteClientHit() {
		double hp = tireHp + hubHp;
		if (seenWheelHp >= 0 && hp < seenWheelHp - 1e-6 && level != null && level.isClientSide) com.yourname.radaraddon.client.WheelHitFx.hit(this);
		seenWheelHp = hp;
	}

	private double clampExtNow(double en) {
		return Double.isFinite(en) ? WheelTuning.clamp(en, 0.0, WheelTuning.STRUT_EXT_MAX) : extTenths / 10.0;
	}

	/**
	 * 客户端赋值（唯一一份）：{@code read(tag, true)} 的 NBT 路径和 WP-1 P3 的批包路径（{@link #applyVisualEntry}）共用。
	 * 语义：首包（{@code clientSynced == false}）硬设支柱加长 / 收放；之后加长差 &gt; 0.5 才硬设（平时客户端按液压速度自己走），
	 * 收放只 {@code correctToward(g, d, 0.3)} 平滑纠偏（客户端本地时序与服务端同式推进，原来差 0.05 就跳 = 瞬移）。
	 */
	private void applyClientVisuals(double en, boolean hasGear, double g, double d, boolean want, double comp, double steer, double roll,
			boolean contact) {
		if (!clientSynced || Math.abs(en - dispExtender.now()) > 0.5) {
			dispExtender.set(en);
			prevExt = dispExtender.now();  // 首包或差得多才对齐，平时客户端自己按液压速度走
		}
		if (hasGear) {
			if (!clientSynced) {
				sequencer.set(g, d);
			} else {
				sequencer.correctToward(g, d, 0.3);
			}
		}
		clientSynced = true;
		wantDown = want;
		visComp = comp;
		visSteer = steer;
		visRoll = roll;
		visContact = contact;
	}

	/** WP-1 P3 客户端（主线程）：一条批包条目；与 {@code read(tag, true)} 走同一个 {@link #applyClientVisuals}，没带的段（弹射器状态等）不动。 */
	public final void applyVisualEntry(WheelVisualEntry e) {
		double en = clampExtNow(e.hasExt ? e.ext : extTenths / 10.0);
		applyClientVisuals(en, e.hasGear, e.gear, e.hasGear ? e.door : 0.0, e.wantDown, e.comp, e.steer, e.roll, e.contact);
		applyTrackEntry(e);
	}

	/** 履带格取条目里自己的段（液气 / 变速箱 / 板相位）；默认没有。 */
	protected void applyTrackEntry(WheelVisualEntry e) {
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
		if (level != null && level.isClientSide) LandingGearClientIndex.remove(this);
		super.invalidate();
	}

	@Override
	public void onChunkUnloaded() {
		unbind();
		super.onChunkUnloaded();
	}
}
