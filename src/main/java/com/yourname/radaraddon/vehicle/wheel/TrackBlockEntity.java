package com.yourname.radaraddon.vehicle.wheel;

import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.CenteredSideValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.WheelVisualEntry;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsWheelInducer;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * TR-1 履带方块实体（新 ID {@code radaraddon:track}，轻 / 重共用）。顶层类。
 * <p>
 * 每格是一只轮子（{@link WheelBlockEntityBase}：挂点、地形条带、悬挂、驱动都按格算），区别：
 * <ul>
 *   <li>Create 动能沿排传：覆盖 {@link #addPropagationLocations} / {@link #propagateRotationTo}，前后相连的履带格转速比 1
 *       （同轴同向，像 Create 链条传动），一根轴带整条履带；</li>
 *   <li>挂点 / 驱动符号同汽车轮胎（{@link CarTireMount}，直驱在主动轮 {@link WheelKind#driveRadius}）；</li>
 *   <li>红石：内侧面 = 刹车，顶面 = 本格液气升高（TR-6 E，{@link TrackHydro}）；不收、不转向（两侧转速差转弯）。</li>
 * </ul>
 * 画面：整排履带板用排尾那一格的行驶距离（{@link #renderDistance}）；格的种类（中间 / 车头诱导轮 / 车尾主动轮）看方块状态 front / back。
 * TR-2：整圈履带由排尾格画（{@link TrackLoop}，客户端按各格减震与两端端轮偏移算环带）；端格存扳手调的端轮偏移
 * （新 NBT 键 {@code TrackEndDy} / {@code TrackEndDz}，px，见 {@link TrackAdjust}）；越障高度按端轮抬高（{@link #stepAssistMax}）；
 * 客户端每 tick 交给 {@code client.TrackEffects} 出履带印与扬尘。
 * TR-4：损伤（{@link TrackDamage}；新 NBT 键 {@code TrackBeltHp / TrackRoadHp / TrackEndHp / TrackBeltOff / TrackThrownId}）：
 * 只有穿甲 / 破甲命中（{@link TrackArmor}）扣耐久；排尾格每 tick 汇总整排状态；玩家下车拿扳手长按修（{@link #repairTick}）。
 * TR-5：断带后整条履带边开边铺到地上（{@link TrackUnwind}，排尾格；断口按打断那一发的命中点定），全部铺完 = 甩掉（{@link ThrownTrackEntity}，
 * 逐块世界坐标）；铺链期间这一排是光负重轮压在自己铺下的链条上，地上的链条进接地采样（{@link #groundProbe}）。新 NBT 键（排尾格）：
 * {@code TrackUnwindState}（展开状态）/ {@code TrackBreakAt}（断口在环带上的位置）/ {@code TrackLaid}（已铺块数）同步给客户端，
 * {@code TrackUnwindData}（整个状态含已铺板世界坐标；存盘，也同步给客户端）。客户端按同步来的整份状态建本地那份 TrackUnwind，之后跟本地车身位姿
 * 接着铺画面（{@code client.TrackUnwindView}）。
 * TR-6 F：整排悬挂样式（新 NBT 键 {@code TrackBogie}，每格都存、整排同值、同步）：平衡肘时中间格两两一组（{@link TrackBogie}），
 * 本格角色随损伤标志交给物理（{@link #trackFlags}），组内车头格画支架 / 两臂 / 弹簧（{@code client.TrackRenderer}）。
 * TR-6 H：端轮（车头格诱导轮 / 车尾格主动轮）耐久打到 0 那一下掉下车成实物（{@link ThrownWheelEntity}）；端格新 NBT 键 {@code TrackEndGone}
 * （同步：不画那只轮子只留断轴、环带那头松垂 {@link TrackSlackEnd}、物理接地外形换成同一个折回圆）/ {@code TrackEndWheelId}（只存盘：地上那只轮子，
 * 扳手修时捡回去）。R1：耐久打到 0 那一发按弹的动量打飞（{@link TrackWheelKick}），同一发断这一排，断口在那只端轮的弧上。
 * TR-6 H R1 ③ 履带耐久按块记、跟着履带转（{@link TrackPlates}，排尾格；新 NBT 键 {@code TrackPlateDmg} / {@code TrackBeltPhase}）：
 * 打哪块伤哪块，哪块到 0 断在它此刻的位置；本格 {@code TrackBeltHp} 只剩"断在这格"（0）与老档折算前的值。
 * TU-1 A 负重轮整排下移（新 NBT 键 {@code TrackDropPx}，{@link TrackPose#DROP_MIN}..{@link TrackPose#DROP_MAX} px，只在非 0 时写；整排同值、同步；
 * 扳手左键中间格底面调，{@link TrackAdjust}）：各格负重轮连同物理接地往下平移 D（{@link #extensionNow} 多加 D），端轮（诱导轮 / 主动轮）留在方块上
 * （环带 / 接地外形里按 {@link TrackPose#loopDy}）。环带系 ↔ 方块 / 船坞坐标互换处按 {@link #gearBaseY}；端轮轮心 {@link #endHubPx} 仍是方块系。
 */
public class TrackBlockEntity extends WheelBlockEntityBase implements GeoBlockEntity {
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final WheelKind kind;
	@Nullable
	private BlockPos leaderPos, frontPos;
	private long leaderCheck = Long.MIN_VALUE;
	/** 排尾格（leaderPos）到车头格（frontPos）的格数。 */
	private int rowCells = 1;
	// Client only. Never cache misses. Drop references on row refresh or BE removal.
	private TrackBlockEntity[] viewRow;
	private TrackBlockEntity viewLeader;
	private TrackFloorCache viewFloor;
	/** 本格端轮偏移 px（车头格 = 诱导轮，车尾格 = 主动轮；中间格 / 单独一格存着不用）。 */
	private int endDy, endDz;
	/** TR-6 F 本排悬挂样式 = 平衡肘（整排同值）；bogieKnown = 读到过 / 设过（新放的格第一次服务端 tick 照同排相邻格抄一份）。 */
	private boolean bogie, bogieKnown;
	/** TU-1 A 负重轮整排下移 px（{@link TrackPose#clampDrop}，整排同值）；dropKnown = 读过档 / 设过（新放的格第一次服务端 tick 照同排相邻格抄一份）。 */
	private int dropPx;
	private boolean dropKnown;
	/**
	 * TR-3 液气悬挂：升高目标 / 当前 m（TR-6 E 起服务端按顶面红石 × 本格行程比例算目标，交给物理当支柱伸出量；客户端画面跟同步值平滑）。
	 * TR-6 E 本格行程比例 −1..+1（新 NBT 键 {@code TrackHydroGain}，存盘 + 同步，见 {@link TrackHydro}）；{@code hydroCh} = TR-3 旧通道响应，
	 * 照读照存、不再起作用（按键 / 界面已删）。
	 */
	private double hydroTarget, hydroNow, hydroSent, hydroShown, hydroShownPrev;
	private double hydroGain = TrackHydro.GAIN_DEFAULT;
	private final byte[] hydroCh = new byte[4];
	/** 服务端上次挪行程比例的 gameTime（按住连续调限速；不存盘）。 */
	private long gainStepAt = Long.MIN_VALUE;
	private static final double HYDRO_TICK = 0.05;

	// ---- TR-4 损伤 / 甩带 / 修理 ----
	private double beltHp = TrackDamage.FULL, roadHp = TrackDamage.FULL, endHp = TrackDamage.FULL;
	/** 整排履带甩掉了（每格都记）。 */
	private boolean beltOff;
	/** 排尾格：整排履带状态、这一排主动轮坏了（每 tick 算，其他格来读）；断带 / 诱导轮坏后累计行驶 m；地上那条履带。 */
	private int rowState = TrackDamage.OK;
	private boolean rowNoDrive;
	/** 断带登记所属的船号。换船、换排尾或卸载时按原船号撤销。 */
	private long reportedShip;
	private boolean clientLeader;
	private double slackMove;
	@Nullable
	private UUID thrownId;
	/** TR-6 H 本格（端格）的端轮掉下车了；地上那只轮子（{@link ThrownWheelEntity}，只存盘）。 */
	private boolean endGone;
	@Nullable
	private UUID endWheelId;
	/** 修理（服务端累计，同步给客户端画进度条）：已修 s / 要修 s、上次收到的 gameTime、敲了几下。 */
	private double repairDone, repairNeed;
	private long repairLast = Long.MIN_VALUE;
	private int repairStep;
	/** 修一处 s；地上那条找不到了现场拼 s；能把甩掉的履带接回去的距离 m；扳手够得着 m；车得停住（地速 m/s）。 */
	public static final double REPAIR_SECONDS = 8.0, SPLICE_SECONDS = 16.0, RELAY_RANGE = 6.0, REPAIR_REACH = 5.0,
			REPAIR_MAX_SPEED = 0.3;
	/** 松手多久（tick）进度清零。 */
	private static final long REPAIR_KEEP_TICKS = 600;
	/** TR-4 变速箱（排尾格从车轮控制器读来同步给客户端：HUD / 发动机声 / 排气烟 / 换档一晃）：档位、换档中、发动机转速比、负荷。 */
	private int gear = 1;
	private boolean shifting;
	private double engine = TrackGearbox.IDLE, load, sentEngine, sentLoad;
	private int gearSyncCooldown;
	/** 客户端：上一次同步来的耐久（掉了 = 刚中弹，镜头抖一下）；断带处的环带板序号（渲染用，−1 = 没断）。 */
	private double seenHp = -1;
	private int breakLink = -1;
	private double lostRestPx = Double.NaN;
	/** VV-3 客户端画面：这格（VVSS 组内车头格）那组的托带轮上段压不压在上面（排尾格 layoutLoop 按环带写，{@link TrackLoop#rollerUp}）。 */
	private boolean vvRollerUp = true;
	private final double[] ibLift = new double[2];
	/** TR-5 断带链条（排尾格）：服务端 = 物理 / 存档用的权威一份；客户端 = 按本地看到的车身位姿铺的画面一份（client.TrackUnwindView）。 */
	@Nullable
	private TrackUnwind unwind;
    private TrackRest rest;
	/** TR-5 客户端：同步来的展开状态 / 已铺块数 / 断口位置（−1 = 没有）。 */
	private int unwindShown, laidShown;
	private float breakAtShown = -1f;
	/** TR-5 客户端：同步来的整份断带状态（{@link TrackUnwind#save} 同格式；没有 = null）：本地那份没有 / 对不上时按它重建，不从断口重新铺。 */
	@Nullable
	private double[] unwindSync;
	/** TR-5 服务端：打断本格履带板那一发的命中点（船坞坐标；排尾格开始断带时按它定断口在环带上的位置）。不存盘。 */
	@Nullable
	private Vec3 breakHint;
	/** TR-5 地上的链条离挂点多远以内进接地采样 m。 */
	private static final double CHAIN_RANGE = 16.0;
	/**
	 * TR-6 H R1 ③ 排尾格：每块履带板的耐久与相位（{@link TrackPlates}；服务端权威，存盘 + 同步）；客户端那份两次同步之间按同一个履带线速度
	 * 自己走，同步来的相位差平滑跟上。新 NBT 键（排尾格）{@code TrackPlateDmg}（受损的板）/ {@code TrackBeltPhase}（相位，块）。
	 */
	@Nullable
	private TrackPlates plates;
	/**
	 * WP-1 P2 排尾格（客户端，渲染线程）：整排环带按 tick 的缓存（{@link TrackLoopCache}）；BE 卸载 / 重建就丢，不存盘不同步，没有静态表。
	 */
	@Nullable
	private transient TrackLoopCache loopCache;
	/** 静载块数 / 节距（相位积分用）与它的缓存键（排格数 / 两端端轮偏移）。 */
	private long restKey = Long.MIN_VALUE;
	private int restCount = -1;
	private double restStepPx = TrackPose.LINK_PITCH;
	/** 客户端：上一 tick 的相位（插值用，与本 tick 同一圈口径）、同步来的相位 / 受损板（没有新的 = NaN / null）。 */
	private double phasePrev, phaseSync = Double.NaN;
	/** 客户端：相位一路累加（不取模，块）与上一 tick 的值：主动轮按它转（齿与板同速咬合，跨圈不跳）。 */
	private double phaseRun, phaseRunPrev;
	@Nullable
	private int[] plateSync;
	private boolean phaseSnap = true;
	/** 客户端相位差超过这么多块直接对齐（刚进视距 / 区块重载）；每 tick 跟上剩下差的比例。 */
	private static final double PHASE_SNAP = 4.0, PHASE_BLEND = 0.2;

	public TrackBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.TRACK_BE.get(), pos, state);
		this.kind = state.getBlock() instanceof TrackBlock track ? track.kind() : WheelKind.TRACK_LIGHT;
	}

	@Override
	public WheelKind kind() {
		return kind;
	}

	/** TU-1 调校数值框：外侧面、顶面正中；只拿扳手时出框（顶面要放车体方块，空手 / 拿方块右键照常；顶面潜行右键仍是液气档位）。 */
	@Override
	protected ValueBoxTransform tuneSlot() {
		return new CenteredSideValueBoxTransform((state, dir) -> dir == Direction.UP
				|| state.getBlock() instanceof TrackBlock && dir == CarTireBlock.outboard(state));
	}

	/**
	 * TU-1 改一格的第 {@code row} 行 = 整排每格只改这一行（同 {@code TrackAdjust} 换悬挂样式的写法）；别的行各格保持自己的
	 * （新补的格先照邻格抄，见 {@link #inheritBogie}）。
	 */
	@Override
	protected void onTuneChanged(int row, WheelTune next) {
		if (!VsPhysics.isLiveLevel(level) || !(getBlockState().getBlock() instanceof TrackBlock)) {
			super.onTuneChanged(row, next);
			return;
		}
		int step = next.step(row);
		for (BlockPos p : TrackAdjust.row(level, worldPosition)) {
			if (level.getBlockEntity(p) instanceof TrackBlockEntity t) t.applyTune(t.tune().with(row, step));
		}
		long ship = boundShipId();
		if (ship > 0) VsPhysics.wakeById(ship);
	}

	/** 履带在车的右侧（渲染：左侧模型绕 Y 转 180°）。 */
	public boolean rightSide() {
		BlockState s = getBlockState();
		return !s.hasProperty(CarTireBlock.SIDE) || s.getValue(CarTireBlock.SIDE) == TireSide.RIGHT;
	}

	@Override
	protected WheelVec anchorShip(WheelKind kind, WheelVec forward) {
		Direction out = CarTireBlock.outboard(getBlockState());
		return CarTireMount.anchor(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(),
				new WheelVec(out.getStepX(), 0, out.getStepZ()), kind);
	}

	@Override
	protected double driveSign() {
		Direction f = getBlockState().getValue(TrackBlock.FACING);
		Direction axisPositive = Direction.get(Direction.AxisDirection.POSITIVE, f.getClockWise().getAxis());
		return CarTireMount.driveSign(new WheelVec(axisPositive.getStepX(), 0, axisPositive.getStepZ()),
				new WheelVec(f.getStepX(), 0, f.getStepZ()));
	}

	/** 内侧面 = 刹车（TR-6 E：顶面让给液气，{@link TrackHydro#brake}）；不收、不转向。 */
	@Override
	protected void postControls(WheelControlBus bus, long key, long gameTime, Direction facing) {
		int brake = TrackHydro.brake(signal(Direction.UP), signal(CarTireBlock.inboard(getBlockState())));
		bus.post(key, gameTime, 0, brake, 0, 0);
	}

	@Override
	protected String facesKey() {
		return "radaraddon.track.goggle.faces";
	}

	// ---- Create 动能沿排传播 ----

	/** Create 默认已列出 6 个相邻格（前 / 后一格就在里面）；这里只在缺的时候补上，不重复（传动比由 {@link #propagateRotationTo} 给）。 */
	@Override
	public List<BlockPos> addPropagationLocations(IRotate block, BlockState state, List<BlockPos> neighbours) {
		List<BlockPos> list = super.addPropagationLocations(block, state, neighbours);
		if (state.getBlock() instanceof TrackBlock) {
			Direction f = state.getValue(TrackBlock.FACING);
			BlockPos front = worldPosition.relative(f), back = worldPosition.relative(f.getOpposite());
			if (state.getValue(TrackBlock.FRONT) && !list.contains(front)) list.add(front);
			if (state.getValue(TrackBlock.BACK) && !list.contains(back)) list.add(back);
		}
		return list;
	}

	@Override
	public float propagateRotationTo(KineticBlockEntity target, BlockState stateFrom, BlockState stateTo, BlockPos diff,
			boolean connectedViaAxes, boolean connectedViaCogs) {
		if (TrackBlock.rowNeighbours(stateFrom, stateTo, diff)) return 1.0f;
		return super.propagateRotationTo(target, stateFrom, stateTo, diff, connectedViaAxes, connectedViaCogs);
	}

	@Override
	public boolean isCustomConnection(KineticBlockEntity other, BlockState state, BlockState otherState) {
		return TrackBlock.rowNeighbours(state, otherState, other.getBlockPos().subtract(worldPosition))
				|| super.isCustomConnection(other, state, otherState);
	}

	// ---- TR-2 端轮偏移（扳手） ----

	public int endDy() {
		return endDy;
	}

	public int endDz() {
		return endDz;
	}

	/** 服务端：设端轮偏移（夹在可调范围），存盘并同步客户端；返回是否变了。 */
	public boolean setEnd(int dy, int dz) {
		int ny = TrackPose.clampDy(dy), nz = TrackPose.clampDz(dz);
		if (ny == endDy && nz == endDz) return false;
		endDy = ny;
		endDz = nz;
		setChanged();
		sendData();
		return true;
	}

	/** 前进看车头格诱导轮、倒车看车尾格主动轮的抬高：越障高度 1..2 格（默认位置 = 原台阶辅助 1 格）。 */
	@Override
	protected double stepAssistMax(double speedAlong) {
		if (level == null) return WheelTuning.STEP_ASSIST_MAX;
		refreshRow();
		if (rowCells <= 1) return WheelTuning.STEP_ASSIST_MAX;
		boolean fwd = speedAlong >= 0.0;
		BlockEntity be = level.getBlockEntity(fwd ? frontPos : leaderPos);
		// TU-1 A 端轮留在方块上、负重轮下移：端轮离地高 = 环带系 dy（loopDy）
		int code = be instanceof TrackBlockEntity t ? t.bigCode() : 0;   // BE-1 那头装着大端轮
		int dy = be instanceof TrackBlockEntity t ? TrackPose.loopDy(t.endDy, t.gearDrop(), code) : 0;
		// TR-6 H 那头端轮掉了：没有抬高的端轮帮着越障，按原台阶辅助 1 格
		if (be instanceof TrackBlockEntity t && t.endGone && code == 0) return WheelTuning.STEP_ASSIST_MAX;
		return TrackPose.climbBlocks(kind, fwd, dy, code);
	}

	/** TR-3 本格的物理接地外形：整格下段平段 + 端格的诱导轮 / 主动轮（含扳手偏移）；与画面环带同一组圆。 */
	public double[] shoe() {
		BlockState s = getBlockState();
		if (!(s.getBlock() instanceof TrackBlock)) return null;
		int type = TrackPose.cellType(s.getValue(TrackBlock.FRONT), s.getValue(TrackBlock.BACK));
		// TU-1 A 外形相对（下移了的）本格轮心：端轮按环带系 dy（留在方块上）
		int ld = TrackPose.loopDy(endDy, gearDrop());
		int big = bigCode();   // BE-1 这一头装着大端轮（大轮不挨打、不掉）
		// TR-4 履带甩掉了 / TR-5 断带正在往地上铺：光负重轮（没有负重轮的端格 = 端轮）接地
		if (beltOff || rowLaying()) return TrackDamage.bareShoe(kind, type, ld, endDz);
		// TR-6 H 端轮掉了：端轮圆换成环带那头的松垂折回圆（画面同一个圆）
		if (endGone && big == 0) return TrackSlackEnd.shoe(kind, type, ld, endDz);
		return TrackPose.shoe(kind, type, endDy, endDz, gearDrop(), big);
	}

	/** TR-5 本格接地外形每个圆的最大压缩（{@link TrackPose#shoeCaps}：画面减震 / 端轮上限 = 物理上限，环带与接地外形同形）。 */
	public double[] shoeCaps() {
		BlockState s = getBlockState();
		if (!(s.getBlock() instanceof TrackBlock)) return null;
		int type = TrackPose.cellType(s.getValue(TrackBlock.FRONT), s.getValue(TrackBlock.BACK));
		boolean skirt = s.hasProperty(TrackBlock.SKIRT) && s.getValue(TrackBlock.SKIRT);
		if (beltOff || rowLaying()) return TrackDamage.bareShoeCaps(kind, type, endDy, endDz, skirt, gearDrop());
		int big = bigCode();
		if (endGone && big == 0) return TrackSlackEnd.shoeCaps(kind, type, TrackPose.loopDy(endDy, gearDrop()), endDz, skirt);
		return TrackPose.shoeCaps(kind, type, endDy, endDz, skirt, gearDrop(), big);
	}

	/** 本格种类（{@link TrackPose#MID} / FRONT_END / REAR_END / SINGLE）。 */
	public int cellType() {
		BlockState s = getBlockState();
		if (!(s.getBlock() instanceof TrackBlock)) return TrackPose.SINGLE;
		return TrackPose.cellType(s.getValue(TrackBlock.FRONT), s.getValue(TrackBlock.BACK));
	}

	@Override
	protected double groundReach() {
		return TrackPose.shoeReach(kind, shoe());
	}

	/** TU-1 A 地形条带按下移了的轮心系采（探针窗口跟着负重轮往下，不把轮子与方块之间的树冠 / 悬空方块当地面）。 */
	@Override
	protected double sampleDrop() {
		return TrackPose.dropM(activeDrop());
	}

	@Override
	protected double sampleHalfWidth() {
		return TrackPose.sideHalf(kind());
	}

	@Override
	protected WheelGround withShoe(WheelGround g) {
		return g.withShoe(shoe(), shoeCaps());
	}

	/**
	 * TR-5 链条是实物：方块与地上的链条（甩掉的履带 + 本排正在铺的 + 正在整条落、托在地上的物理链）取较高者；链条边的斜边按本格横向速度加宽。
	 * TR-6 F R3 / WP-1 P1 方块那层同一 tick 整船同一方块列只扫一次（{@link WheelColumnCache}：台阶边二分、履带加宽、两侧剖面、整排各格都落在同几列上）；
	 * 链条高度随格内位置变，不进缓存。
	 */
	@Override
	protected WheelHeightProbe groundProbe(WheelVec anchor, WheelVec lateralVel) {
		WheelHeightProbe base = super.groundProbe(anchor, lateralVel);  // WP-1 P1：整船列缓存（取代每次一份 WheelColumnMemo）
		List<TrackChainLayer> layers = ThrownTrackEntity.layersNear(level, anchor.x, anchor.z, CHAIN_RANGE);
		TrackBlockEntity l = leader();
		if (l.unwind != null && l.unwind.state() == TrackUnwind.LAYING) {
			layers.add(l.unwind.layer());
			// C R20：正在整条落的物理链里托在地上的板也是车的接地（车慢降落在链上，不压穿）
			TrackChainLayer live = l.unwind.liveLayer();
			if (live != null) layers.add(live);
		}
		double lat = Math.sqrt(lateralVel.x * lateralVel.x + lateralVel.z * lateralVel.z);
		return TrackChainProbe.wrap(base, layers, TrackChainProbe.ramp(lat));
	}

	/** TR-5 本排断带正在往地上铺（服务端：这一排光负重轮 + 链条高度）。 */
	private boolean rowLaying() {
		if (level == null) return false;
		TrackBlockEntity l = leader();
		return l.unwind != null && l.unwind.state() >= TrackUnwind.LAYING;
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.putInt("TrackEndDy", endDy);
		tag.putInt("TrackEndDz", endDz);
		tag.putByte("TrackBogie", (byte) (bogie ? 1 : 0));
		// TU-1 A 新键：只在下沉时写（默认 0 的档与同步包与原来逐字节相同）
		if (dropPx != 0) tag.putInt("TrackDropPx", dropPx);
		tag.putDouble("TrackHydroTarget", hydroTarget);
		tag.putDouble("TrackHydroNow", hydroNow);
		tag.putByteArray("TrackHydroCh", hydroCh.clone());
		tag.putDouble("TrackHydroGain", hydroGain);
		tag.putDouble("TrackBeltHp", beltHp);
		tag.putDouble("TrackRoadHp", roadHp);
		tag.putDouble("TrackEndHp", endHp);
		tag.putBoolean("TrackBeltOff", beltOff);
		if (thrownId != null) tag.putUUID("TrackThrownId", thrownId);
		// TR-6 H 新键：端轮掉了（同步）/ 地上那只轮子（只存盘）
		tag.putBoolean("TrackEndGone", endGone);
		if (!clientPacket && endWheelId != null) tag.putUUID("TrackEndWheelId", endWheelId);
		// TR-5 断带链条（排尾格；新键）：展开状态 / 断口 / 已铺块数，与整个状态（存盘；也同步给客户端：中途进视距 / 区块重载 /
		// 方块实体重建的客户端按它接着画，不从断口重新铺——原来那样 C 段冻在客户端此刻的车下、已铺的全丢，铺完换成服务端甩出的实体时整条跳）
		if (unwind != null && (level == null || !level.isClientSide)) {
			tag.putByte("TrackUnwindState", (byte) unwind.state());
			tag.putFloat("TrackBreakAt", (float) unwind.breakFraction());
			tag.putShort("TrackLaid", (short) unwind.laidCount());
			double[] d = unwind.save();
			long[] bits = new long[d.length];
			for (int i = 0; i < d.length; i++) bits[i] = Double.doubleToRawLongBits(d[i]);
			tag.putLongArray("TrackUnwindData", bits);
		}
		// TR-6 H R1 ③ 排尾格（新键）：每块板的耐久（只记受损的）与相位；存盘 + 同步
		if (plates != null && (level == null || !level.isClientSide)) {
			tag.putIntArray("TrackPlateDmg", plates.pack());
			tag.putFloat("TrackBeltPhase", (float) plates.phase());
		}
		if (clientPacket) {
			tag.putDouble("TrackRepairDone", repairDone);
			tag.putDouble("TrackRepairNeed", repairNeed);
			tag.putInt("TrackGear", gear);
			tag.putBoolean("TrackShift", shifting);
			tag.putFloat("TrackEngine", (float) engine);
			tag.putFloat("TrackLoad", (float) load);
		}
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		endDy = TrackPose.clampDy(tag.getInt("TrackEndDy"));
		endDz = TrackPose.clampDz(tag.getInt("TrackEndDz"));
		// TR-6 F 新键：老档没有 = 扭杆独立
		bogie = tag.getByte("TrackBogie") != 0;
		if (tag.contains("TrackBogie")) bogieKnown = true;
		// TU-1 A 新键：老档 / 没写（= 0）= 不下沉
		dropPx = TrackPose.clampDrop(tag.getInt("TrackDropPx"));
		if (!clientPacket) dropKnown = true;
		hydroTarget = TrackPose.clampHydro(kind, tag.getDouble("TrackHydroTarget"));
		setHydroNow(tag.getDouble("TrackHydroNow"));
		byte[] ch = tag.getByteArray("TrackHydroCh");
		for (int c = 0; c < hydroCh.length; c++) hydroCh[c] = c < ch.length ? (byte) Math.max(-1, Math.min(1, ch[c])) : 0;
		// TR-6 E 新键：老档没有 = 默认 +1（有信号就升满）
		hydroGain = tag.contains("TrackHydroGain") ? TrackHydro.clampGain(tag.getDouble("TrackHydroGain")) : TrackHydro.GAIN_DEFAULT;
		if (!clientPacket) hydroShown = hydroShownPrev = hydroNow;
		beltHp = hp(tag, "TrackBeltHp");
		roadHp = hp(tag, "TrackRoadHp");
		endHp = hp(tag, "TrackEndHp");
		beltOff = tag.getBoolean("TrackBeltOff");
		thrownId = tag.hasUUID("TrackThrownId") ? tag.getUUID("TrackThrownId") : null;
		// TR-6 H 新键：老档没有 = 端轮在车上
		endGone = tag.getBoolean("TrackEndGone");
		if (!clientPacket) endWheelId = tag.hasUUID("TrackEndWheelId") ? tag.getUUID("TrackEndWheelId") : null;
		double[] ud = null;
		if (tag.contains("TrackUnwindData")) {
			long[] bits = tag.getLongArray("TrackUnwindData");
			ud = new double[bits.length];
			for (int i = 0; i < bits.length; i++) ud[i] = Double.longBitsToDouble(bits[i]);
		}
		if (clientPacket) {
			unwindShown = tag.getByte("TrackUnwindState");
			breakAtShown = tag.contains("TrackBreakAt") ? tag.getFloat("TrackBreakAt") : -1f;
			laidShown = tag.getShort("TrackLaid");
			unwindSync = ud;
		} else if (level == null || !level.isClientSide) {
			rest = null;
			unwind = ud == null ? null : TrackUnwind.load(kind, ud);
		}
		// TR-6 H R1 ③ 排尾格的板（老档没有 = 全好；老档按格记的履带耐久由排尾格折到当时在那格的板上，见 stepPlates）
		int[] pd = tag.contains("TrackPlateDmg") ? tag.getIntArray("TrackPlateDmg") : null;
		if (pd != null && clientPacket) {
			plateSync = pd;
			acceptPhase(tag.getFloat("TrackBeltPhase"));
		} else if (pd != null && (level == null || !level.isClientSide)) {
			plates = new TrackPlates(pd.length > 0 && pd[0] > 0 ? pd[0] : 1);
			plates.unpack(pd);
			plates.setPhase(tag.getFloat("TrackBeltPhase"));
		}
		if (clientPacket) {
			repairDone = tag.getDouble("TrackRepairDone");
			repairNeed = tag.getDouble("TrackRepairNeed");
			repairLast = level == null ? 0 : level.getGameTime();
			applyClientGearbox(tag.getInt("TrackGear"), tag.getBoolean("TrackShift"), tag.getFloat("TrackEngine"), tag.getFloat("TrackLoad"));
			double hpNow = beltHp + roadHp + endHp - (pd == null ? 0.0 : TrackPlates.packedDamage(pd));
			if (seenHp >= 0 && hpNow < seenHp - 1e-6 && level != null && level.isClientSide) {
				com.yourname.radaraddon.client.TrackDriveFx.hit(this);
			}
			seenHp = hpNow;
		}
	}

	/** 液气升高当前值（NBT 与 WP-1 P3 批包共用同一个夹取）。 */
	private void setHydroNow(double v) {
		hydroNow = TrackPose.clampHydro(kind, v);
	}

	/** 客户端：同步来的排尾格变速箱状态（NBT 与批包共用）。 */
	private void applyClientGearbox(int g, boolean sh, double en, double ld) {
		gear = g;
		shifting = sh;
		engine = en;
		load = ld;
	}

	/** 客户端：同步来的板相位（NBT 与批包共用；{@link #clientPlates} 里 {@code follow} 消费）。 */
	private void acceptPhase(double phase) {
		phaseSync = phase;
	}

	/**
	 * WP-1 P3 高频视觉同步登记进批；排尾格正在展开断带链条（{@link #unwind} 非空）时照旧整份 NBT：客户端按其中的
	 * {@code TrackUnwindData} 跟服务端铺板，批包不带它（断带是稀有状态，量很小）。
	 */
	@Override
	protected void queueVisualSync() {
		if (isLeader() && unwind != null) {
			sendData();
			return;
		}
		super.queueVisualSync();
	}

	@Override
	protected void fillTrackVisuals(WheelVisualEntry e) {
		e.hasHydro = true;
		e.hydro = hydroNow;
		if (!isLeader()) return;
		e.hasGearbox = true;
		e.trackGear = gear;
		e.shifting = shifting;
		e.engine = engine;
		e.load = load;
		if (plates != null) {
			e.hasPhase = true;
			e.phase = (float) plates.phase();
		}
	}

	@Override
	protected void applyTrackEntry(WheelVisualEntry e) {
		if (e.hasHydro) setHydroNow(e.hydro);
		if (e.hasGearbox) applyClientGearbox(e.trackGear, e.shifting, e.engine, e.load);
		if (e.hasPhase) acceptPhase(e.phase);
	}

	/** 老档没有这个键 = 完好。 */
	private static double hp(CompoundTag tag, String key) {
		return tag.contains(key) ? Math.max(0.0, Math.min(TrackDamage.FULL, tag.getDouble(key))) : TrackDamage.FULL;
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null) return;
		if (level.isClientSide) {
			hydroShownPrev = hydroShown;
			hydroShown = approach(hydroShown, hydroNow, TrackPose.HYDRO_SPEED * HYDRO_TICK);
			com.yourname.radaraddon.client.TrackEffects.tick(this);
			boolean leader = isLeader();
			if (clientLeader && !leader) com.yourname.radaraddon.client.TrackEffects.remove(this);
			clientLeader = leader;
			if (leader) {
				clientPlates();
				com.yourname.radaraddon.client.TrackDriveFx.tick(this);
				com.yourname.radaraddon.client.TrackUnwindView.tick(this);
			}
		} else {
			if (!bogieKnown) inheritBogie();
			if (!dropKnown) inheritDrop();
			stepHydro();
			if (isLeader()) {
				stepRow();
				stepPlates();
				syncGearbox();
			} else if (reportedShip != 0) reportRow(0);
		}
	}

	private void reportRow(long ship) {
		if (reportedShip == ship) {
			// A temporarily unloaded hull can lose its watch before the same leader ticks again.
			if (ship > 0 && level.getGameTime() % 20 == 0)
				TrackRowWatch.report(ship, worldPosition.asLong(), level.dimension());
			return;
		}
		if (reportedShip > 0) TrackRowWatch.report(reportedShip, worldPosition.asLong(), null);
		reportedShip = ship;
		if (ship > 0) TrackRowWatch.report(ship, worldPosition.asLong(), level.dimension());
	}

	private void releaseRow() {
		reportRow(0);
		if (level != null && level.isClientSide) com.yourname.radaraddon.client.TrackEffects.remove(this);
	}

	@Override
	public void onChunkUnloaded() {
		releaseRow();
		super.onChunkUnloaded();
	}

	@Override
	public void invalidate() {
		releaseRow();
		super.invalidate();
	}

	/** 排尾格（服务端）：从车轮控制器读变速箱快照，换档立刻同步、转速 / 负荷变化大时最多每 5 tick 同步一次。 */
	private void syncGearbox() {
		VsWheelInducer ind = boundInducer();
		if (ind == null) return;
		double[] g = ind.gearboxState();
		int ng = (int) g[0];
		boolean ns = g[1] > 0.5;
		engine = g[2];
		load = g[3];
		boolean changed = ng != gear || ns != shifting;
		gear = ng;
		shifting = ns;
		if (gearSyncCooldown > 0) gearSyncCooldown--;
		if (changed || gearSyncCooldown == 0 && (Math.abs(engine - sentEngine) > 0.06 || Math.abs(load - sentLoad) > 0.15)) {
			sentEngine = engine;
			sentLoad = load;
			gearSyncCooldown = 5;
			queueVisualSync();
		}
	}

	@Override
	protected void addGoggleExtra(List<net.minecraft.network.chat.Component> tooltip) {
		if (beltOff) {
			tooltip.add(net.minecraft.network.chat.Component.literal("    ").append(net.minecraft.network.chat.Component.translatable("radaraddon.track.goggle.off")));
		} else if (damaged()) {
			tooltip.add(net.minecraft.network.chat.Component.literal("    ").append(net.minecraft.network.chat.Component.translatable(
					"radaraddon.track.goggle.damage", (int) Math.round(Math.min(beltHp, plateHp())), (int) Math.round(roadHp),
					cellType() == TrackPose.MID ? "-" : String.valueOf((int) Math.round(endHp)))));
		}
	}

	/** 客户端：同步来的变速箱状态（HUD / 声音）。 */
	public int gear() { return gear; }
	public boolean shifting() { return shifting; }
	public double engine() { return engine; }
	public double load() { return load; }

	// ---- TR-4 损伤 ----

	public double beltHp() { return beltHp; }
	public double roadHp() { return roadHp; }
	public double endHp() { return endHp; }
	public boolean beltOff() { return beltOff; }
	/** TR-6 H 本格端轮掉下车了（同步；客户端不画那只轮子、环带那头松垂）。 */
	public boolean endGone() { return endGone; }

	/**
	 * TR-6 H 本格端轮轮心在本格模型里的 {y, z} px（右侧坐标：z 车尾为正，与 {@link TrackLoop} 同口径；随减震 / 液气 / 扳手偏移，同画面 {@link TrackPose}）：
	 * 车头格诱导轮、车尾格主动轮、单独一格整圈的主动轮。服务端按物理压缩、客户端按画面插值。
	 */
	public double[] endHubPx() {
		int type = cellType();
		boolean client = level != null && level.isClientSide;
		double u = TrackPose.lift(kind, client ? renderCompression(1f) : visComp, client ? renderHydro(1f) : hydroNow);
		if (type == TrackPose.SINGLE) return new double[]{TrackPose.singleCentre(kind, u), 0.0};
		boolean front = type == TrackPose.FRONT_END;
		double lift = TrackPose.endLift(kind, endDy, u, skirt());
		return new double[]{(front ? TrackPose.idlerY(kind) : TrackPose.sprocketY(kind)) + endDy + lift, front ? -endDz : endDz};
	}

	/** 本格有没修好的损伤（履带甩掉也算：要接回去；TR-6 H R1 ③ 此刻在本格的板受损也算）。 */
	public boolean damaged() {
		int type = cellType();
		return beltOff || beltHp < TrackDamage.FULL || roadHp < TrackDamage.FULL || type != TrackPose.MID && endHp < TrackDamage.FULL
				|| plateHp() < TrackDamage.FULL;
	}

	// ---- TR-6 H R1 ③ 每块履带板的耐久（排尾格） ----

	/** 排尾格的板（块数 = 本排环带块数，同 {@link #unwindCount}；格数 / 端轮偏移变了按比例换）；车头格没加载 → 原来那份（可能 null）。 */
	@Nullable
	private TrackPlates plates() {
		if (!restRefresh()) return plates;
		if (plates == null) plates = new TrackPlates(restCount);
		else if (plates.count() != restCount) plates = plates.resized(restCount);
		return plates;
	}

	/** 静载块数 / 节距（相位积分用）：排格数 / 两端端轮偏移变了才重算（每 tick 不求环带）；车头格没加载 → false。 */
	private boolean restRefresh() {
		int n = rowCells();
		TrackBlockEntity front = n > 1 ? rowCell(0) : this;
		if (front == null) return false;
		// TU-1 A 环带系 dy（端轮留在方块上、负重轮下移）可到 32 + 512：键按 16 位放（原来 8 位，端轮 dy 范围内与原来同样一一对应）
		int opts = loopOpts(front);
		int dyF = TrackPose.loopDy(front.endDy, front.gearDrop(), opts & 3), dyR = TrackPose.loopDy(endDy, gearDrop(), opts >> 2 & 3);
		long key = ((long) opts << 56) | ((long) n << 48) | ((long) (dyF & 0xffff) << 32) | ((long) (front.endDz & 0xff) << 24)
				| ((long) (dyR & 0xffff) << 8) | (endDz & 0xff);
		if (key != restKey) {
			restKey = key;
			restCount = TrackLoop.linkCount(kind, n, dyF, front.endDz, dyR, endDz, opts);
			restStepPx = TrackPlates.restStep(kind, n, dyF, front.endDz, dyR, endDz, opts);
		}
		return true;
	}

	/**
	 * 排尾格（服务端）每 tick：履带完好时相位按本格履带线速度走（断了 / 甩掉不转：断的那块留在断的那格，修那格就修到它）；每秒把老档按格记的
	 * 履带耐久（现在只有老档、或没环带时按格扣的退路才会有 0 &lt; 耐久 &lt; 满）折到此刻在那格的板上。
	 */
	private void stepPlates() {
		TrackPlates p = plates();
		if (p == null) return;
		if (rowState == TrackDamage.OK) p.advance(rowBelt() * HYDRO_TICK, restStepPx);
		if (level.getGameTime() % 20 != 0 || !rowLoaded()) return;
		int n = rowCells();
		TrackLoop lp = null;
		for (int i = 0; i < n; i++) {
			TrackBlockEntity c = i == n - 1 ? this : rowCell(i);
			if (c == null || !(c.beltHp > 0) || !(c.beltHp < TrackDamage.FULL)) continue;
			if (lp == null) lp = unwindLoop(null, false, 1f);
			if (lp == null) return;
			p.fold(lp, i, c.beltHp);
			c.beltHp = TrackDamage.FULL;
			c.setChanged();
			c.sendData();
			setChanged();
			sendData();
		}
	}

	/**
	 * 排尾格（客户端）每 tick：相位按同步来的履带线速度走（同服务端口径），同步来的相位差平滑跟上（差太多 / 头一次直接对齐）；同步来的受损板换上。
	 * {@link #phasePrev} 记在与本 tick 同一圈的口径里（跨圈时减一圈），插值不跳。
	 */
	private void clientPlates() {
		TrackPlates p = plates();
		if (p == null) return;
		int n = p.count();
		if (plateSync != null) {
			p.unpack(plateSync);
			plateSync = null;
		}
		double before = p.phase();
		phaseRunPrev = phaseRun;
		if (rowState() == TrackDamage.OK) p.advance(rowBelt() * HYDRO_TICK, restStepPx);
		if (Double.isFinite(phaseSync)) {
			if (p.follow(phaseSync, phaseSnap, PHASE_SNAP)) {
				// 直接对齐：这一 tick 不插值（板、主动轮一起跳到位；主动轮转角与板相位同 TrackPose 口径：相位 0 = 转角 0）
				phaseRun = p.phase();
				phaseRunPrev = phaseRun;
				before = p.phase();
			}
			phaseSnap = false;
			phaseSync = Double.NaN;
		}
		p.blend(PHASE_BLEND);
		double d = TrackPlates.wrapSym(p.phase() - before, n);
		phasePrev = p.phase() - d;
		phaseRun += d;
	}

	/**
	 * 渲染用：排尾格主动轮转角 rad（右侧取反前；按板相位一路累加 × 静载节距 / 节圆半径：齿跟板同速走、跨圈不跳；取模 2π 防大数）。
	 * 没有板 = NaN（照 {@link TrackPose} 按轮子转的距离）。
	 */
	public double sprocketTurn(float partial) {
		if (plates == null) return Double.NaN;
		double run = phaseRunPrev + (phaseRun - phaseRunPrev) * partial;
		return Math.IEEEremainder(run * restStepPx / TrackPose.sprocketRho(kind), 2.0 * Math.PI);
	}

	/** 渲染用：本排相位（块，排尾格那份；插值，可能略出 [0, n)）；还没有板 = 0。 */
	public double renderPhase(float partial) {
		TrackBlockEntity lead = leader();
		TrackPlates p = lead.plates;
		if (p == null) return 0.0;
		return lead.phasePrev + (p.phase() - lead.phasePrev) * partial;
	}

	/** 第 k 块板的耐久（排尾格那份；客户端 = 同步来的）。 */
	public double plateHp(int k) {
		return leader().leaderPlateHp(k);
	}

	/** The row renderer already resolved the leader. Avoid rediscovering it for each of its 86 shoes. */
	public double leaderPlateHp(int k) {
		return plates == null ? TrackDamage.FULL : plates.hp(k);
	}

	/** 本排最差那块板的耐久（HUD 这一侧的履带耐久）。 */
	public double plateWorst() {
		TrackPlates p = leader().plates;
		return p == null ? TrackDamage.FULL : p.worst();
	}

	/** 此刻在本格的板里最差那块的耐久（服务端按物理减震、客户端按画面求环带；没环带 = 整排最差那块）。 */
	public double plateHp() {
		TrackBlockEntity l = leader();
		TrackPlates p = l.plates;
		if (p == null || !p.damaged()) return TrackDamage.FULL;
		TrackLoop lp = l.unwindLoop(null, level != null && level.isClientSide, 1f);
		return lp == null || lp.cells != rowCells() ? p.worst() : p.cellWorst(lp, rowIndex());
	}

	/**
	 * 一发打在本格履带板上：排尾格的板按命中点（船坞坐标）扣（{@link TrackPlates#hit}）；某块到 0 → 它此刻所在的那格记断带，断口提示 = 它此刻的
	 * 位置（排尾格开始断带时照 TR-5 换到环带上最近处）。排尾格的板用不了（车头格没加载）→ 照旧按本格扣。返回打断了没有。
	 */
	private boolean beltPlateHit(Vec3 at, double dmg) {
		TrackBlockEntity l = leader();
		TrackPlates p = l.plates();
		TrackLoop lp = p == null ? null : l.unwindLoop(null, false, 1f);
		if (lp == null) {
			boolean broke = beltHp > 0 && beltHp <= dmg;
			beltHp = Math.max(0.0, beltHp - dmg);
			if (broke) breakHint = at;
			return broke;
		}
		Direction f = l.getBlockState().getValue(TrackBlock.FACING);
		WheelVec a = l.anchorShip(kind, new WheelVec(f.getStepX(), 0, f.getStepZ()));
		// TU-1 A 环带在行走机构系：命中点 / 断口提示按下沉后的原点换算
		double bx = -f.getStepX(), bz = -f.getStepZ(), y0 = l.gearBaseY();
		int k = p.hit(lp, (at.y - y0) * 16.0, ((at.x - a.x) * bx + (at.z - a.z) * bz) * 16.0, dmg);
		l.setChanged();
		if (l != this) l.sendData();
		if (k < 0) return false;
		double[] q = new double[2];
		p.position(lp, k, q);
		TrackBlockEntity c = l.rowCell(TrackPlates.cellOf(q[1], lp.cells));
		if (c == null) c = this;
		c.beltHp = 0.0;
		c.breakHint = new Vec3(a.x + bx * q[1] / 16.0, y0 + q[0] / 16.0, a.z + bz * q[1] / 16.0);
		if (c != this) {
			c.setChanged();
			c.sendData();
		}
		return true;
	}

	/**
	 * 修好本格时此刻在本格的板一起修好；本格记着断带（{@code brokenHere}）→ 断的那块也修好（板心挪过格界也算，{@link TrackPlates#repairDeadNear}）。
	 * 没环带 = 不动板。
	 */
	private void repairPlatesHere(boolean brokenHere) {
		TrackBlockEntity l = leader();
		TrackPlates p = l.plates;
		if (p == null || !p.damaged()) return;
		TrackLoop lp = l.unwindLoop(null, false, 1f);
		if (lp == null) return;
		int fixed = p.repairCell(lp, rowIndex()) + (brokenHere ? p.repairDeadNear(lp, rowIndex()) : 0);
		if (fixed == 0) return;
		l.setChanged();
		l.sendData();
	}

	/** 本排履带状态（排尾格汇总）：{@link TrackDamage#OK} / BROKEN / OFF。客户端不同步这个字段，按各格同步来的耐久现算。 */
	public int rowState() {
		TrackBlockEntity l = leader();
		if (level == null || !level.isClientSide) return l.rowState;
		int n = l.rowCells();
		boolean broken = false;
		for (int i = 0; i < n; i++) {
			TrackBlockEntity c = i == n - 1 ? l : l.rowCell(i);
			if (c == null) continue;
			if (c.beltOff) return TrackDamage.OFF;
			if (c.beltHp <= 0) broken = true;
		}
		return broken ? TrackDamage.BROKEN : TrackDamage.OK;
	}

	/** 客户端渲染：断带处是环带上第几块板（断的那一刻定下，之后跟着履带走）；没断 = −1。不存盘。 */
	public int breakLink() { return breakLink; }
	public void setBreakLink(int k) { breakLink = k; }
	/** TR-5 客户端画面：负重轮打坏（不进环带）时轮心搭在下段履带上的高 px（排尾格每帧算好写进来；NaN = 照本格减震画）。 */
	public double lostRestPx() { return lostRestPx; }
	public void setLostRestPx(double y) { lostRestPx = y; }
	public boolean vvRollerUp() { return vvRollerUp; }
	public void setVvRollerUp(boolean up) { vvRollerUp = up; }

	/** TR-5 本排断带链条（排尾格；服务端权威 / 客户端画面各一份，见字段说明）。 */
	@Nullable
	public TrackUnwind unwind() { return unwind; }
	/** 客户端画面那一份（client.TrackUnwindView 建 / 清）。 */
	public void setUnwind(@Nullable TrackUnwind u) {
		if (level == null || !level.isClientSide) return;
        if (u == null || unwind != u) {
            viewFloor = null;
            rest = null;
        }
		unwind = u;
	}

	public boolean restUnwind(TrackUnwind chain,double[] frame) {
        if (chain==null || level==null) return false;
        long shape=chain.state()*31L+chain.laidCount();
        boolean client=level.isClientSide;
        int n=rowCells();
        for (int i=0;i<n;i++) {
            var cell=i==n-1 ? this : rowCell(i);
            if (cell==null) return false;
            double lift=client ? cell.tickLift(true) : TrackPose.lift(kind,cell.visComp,cell.hydroNow);
            shape=31*shape+Math.round(lift*100);
            shape=31*shape+cell.endDy;
            shape=31*shape+cell.endDz;
            shape=31*shape+cell.bigCode();
            shape=31*shape+(cell.endGone ? 1 : 0)+(cell.roadHp>0 ? 2 : 0)+(cell.skirt() ? 4 : 0);
        }
        shape=31*shape+(engine>.05 ? 1 : 0);
        if (!client && boundInducer()!=null) shape=31*shape+boundInducer().terrainEpoch();
        if (rest==null) rest=new TrackRest();
        return rest.skip(chain,unwindSync,level.getGameTime(),frame,shape,chain.resting());
    }

    public TrackFloorCache clientFloor(double[] frame, boolean far) {
		if (viewFloor == null) viewFloor = new TrackFloorCache();
		viewFloor.begin(level, frame, far);
		return viewFloor;
	}

	/** 客户端：同步来的展开状态（{@link TrackUnwind#CIRCULATE} / LAYING / DONE；0 = 没断）、断口位置（−1 = 没有）、已铺块数。 */
	public int unwindShown() { return unwindShown; }
	public float breakAtShown() { return breakAtShown; }
	public int laidShown() { return laidShown; }
	/** 客户端：同步来的整份断带状态（{@link TrackUnwind#load} 读；没有 = null）。 */
	@Nullable
	public double[] unwindSync() { return unwindSync; }

	/** 整排每格都加载着（排尾格调用）：有格没加载时客户端的排状态 / 板数是错的，断带画面这一 tick 不动（不清掉、不重建）。 */
	public boolean rowLoaded() {
		int n = rowCells();
		for (int i = 0; i < n - 1; i++) if (rowCell(i) == null) return false;
		return true;
	}

	/**
	 * TR-5 排尾格：按各格此刻减震（服务端 = 物理压缩 / 液气；客户端 = 画面插值）给 {@code u}（可 null）设本排几何，返回本排环带
	 * （与 TrackRenderer.layoutLoop 同一组参数：端轮随减震、负重轮打坏的格不进环带）；有格没加载 → null。
	 */
	@Nullable
	public TrackLoop unwindLoop(@Nullable TrackUnwind u, boolean client, float partial) {
		int n = rowCells();
		double[] us = new double[n];
		boolean[] lost = new boolean[n];
		int dyF = 0, dzF = 0, lyF = 0;
		boolean skirtF = false, goneF = false;
		for (int i = 0; i < n; i++) {
			TrackBlockEntity c = i == n - 1 ? this : rowCell(i);
			if (c == null) return null;
			us[i] = TrackPose.lift(kind, client ? c.renderCompression(partial) : c.visComp, client ? c.renderHydro(partial) : c.hydroNow);
			lost[i] = n > 1 && !(c.roadHp > 0);
			if (i == 0) {
				dyF = c.endDy;
				lyF = TrackPose.loopDy(c.endDy, c.gearDrop(), c.bigCode());
				dzF = c.endDz;
				skirtF = c.skirt();
				goneF = n > 1 && c.endGone;
			}
		}
		// 端轮随本格减震上下（挡泥板在方块上：按扳手 dy 截）；环带在环带系（TU-1 A 端轮 dy 按 loopDy）
		double liftF = TrackPose.endLift(kind, dyF, us[0], skirtF), liftR = TrackPose.endLift(kind, endDy, us[n - 1], skirt());
		int lyR = TrackPose.loopDy(endDy, gearDrop(), bigCode());
		// TR-6 H：端轮打掉了的那头断带链条不绕它（环带照常给有端轮的那一版做弧长记账）
		if (u != null) u.row(us, lost, lyF, dzF, lyR, endDz, liftF, liftR, goneF, n > 1 && endGone);
		return TrackLoop.of(kind, us, lyF, dzF, lyR, endDz, liftF, liftR, lost, loopOpts(n > 1 ? rowCell(0) : this));
	}

	/** 本排环带选项（{@link TrackLoop#opts}；排尾格调）：两头的大端轮（BE-1）+ VVSS 托带轮（VV-2）。{@code front} = 车头格（null = 没加载）。 */
	public int loopOpts(@Nullable TrackBlockEntity front) {
		return TrackLoop.opts(front == null ? 0 : front.bigCode(), rowCells() > 1 ? bigCode() : 0, vvssBlock(), vvssBigBlock(), ibLayers());
	}

	private boolean skirt() {
		BlockState s = getBlockState();
		return s.hasProperty(TrackBlock.SKIRT) && s.getValue(TrackBlock.SKIRT);
	}

	/**
	 * TR-5 本排环带板数（车头格诱导轮 / 本格主动轮偏移；与画面同）；车头格没加载 → −1（原来按本格的端轮偏移凑数：板数一变，客户端断带画面
	 * 从头重建、服务端直接整条甩掉）。
	 */
	public int unwindCount() {
		int n = rowCells();
		TrackBlockEntity front = n > 1 ? rowCell(0) : this;
		if (front == null) return -1;
		int opts = loopOpts(front);
		return TrackLoop.linkCount(kind, n, TrackPose.loopDy(front.endDy, front.gearDrop(), opts & 3), front.endDz,
				TrackPose.loopDy(endDy, gearDrop(), opts >> 2 & 3), endDz, opts);
	}

	/**
	 * TR-5 排架（{@link TrackUnwind} 口径，世界系）：环带 (y, z) 的世界点 = O + U·y/16 + B·z/16，O = 本格挂点正下方方块底面高（TU-1 A 再减下沉，
	 * {@link #gearBaseY}）、U = 车身上、B = 车尾方向。船坞 → 世界走 {@link VsPhysics}（{@code render} = 客户端画面插值位姿）；不在船上 = 船坞坐标就是世界坐标。
	 */
	@Nullable
	public double[] unwindFrame(boolean render) {
		if (level == null || !(getBlockState().getBlock() instanceof TrackBlock)) return null;
		Direction f = getBlockState().getValue(TrackBlock.FACING);
		WheelVec a = anchorShip(kind, new WheelVec(f.getStepX(), 0, f.getStepZ()));
		Vec3 o = new Vec3(a.x, gearBaseY(), a.z), up = new Vec3(0, 1, 0), back = new Vec3(-f.getStepX(), 0, -f.getStepZ());
		Object ship = VsPhysics.isLiveLevel(level) ? VsPhysics.shipAt(level, worldPosition) : null;
		if (ship != null) {
			Vec3 wo = VsPhysics.pointToWorld(ship, o, render), wu = VsPhysics.directionToWorld(ship, up, render),
					wb = VsPhysics.directionToWorld(ship, back, render);
			if (wo == null || wu == null || wb == null || wu.lengthSqr() < 1e-9 || wb.lengthSqr() < 1e-9) return null;
			o = wo;
			up = wu.normalize();
			back = wb.normalize();
		}
		return new double[]{o.x, o.y, o.z, up.x, up.y, up.z, back.x, back.y, back.z};
	}

	/** 客户端进度条：已修 s、要修 s、上次推进的 gameTime。 */
	public double repairDone() { return repairDone; }
	public double repairNeed() { return repairNeed; }
	public long repairLast() { return repairLast; }

	/** WD-1 进度条文字（{@code client.TrackRepairClient} 改调这里）：履带原来的 5 个键，原文照搬。 */
	@Override
	public String repairHudKey(double need) {
		return beltOff() ? (need > TrackBlockEntity.REPAIR_SECONDS ? "radaraddon.track.repair.hud_splice" : "radaraddon.track.repair.hud_relay")
				: endGone() ? (need > TrackBlockEntity.REPAIR_SECONDS ? "radaraddon.track.repair.hud_wheel_new" : "radaraddon.track.repair.hud_wheel")
				: "radaraddon.track.repair.hud";
	}

	@Override
	protected int trackFlags() {
		TrackBlockEntity l = leader();
		boolean christie = getBlockState().getBlock() instanceof TrackBlock tb && tb.christie();  // CH-1 克里斯蒂：断带后负重轮直接驱动
		boolean laying = l.unwind != null && l.unwind.state() >= TrackUnwind.LAYING;
		return TrackDamage.flags(l.rowState, l.rowNoDrive, roadHp, laying, christie) | goneLost(l) | bogieRole();
	}

	/** TR-6 H 本格端轮掉了、这格又没剩轮子（单独一格 / 光负重轮时没有端格负重轮，{@link TrackSlackEnd#wheelless}）→ 不接地。 */
	private int goneLost(TrackBlockEntity l) {
		boolean bare = beltOff || l.unwind != null && l.unwind.state() >= TrackUnwind.LAYING;
		return endGone && TrackSlackEnd.wheelless(kind, cellType(), TrackPose.loopDy(endDy, gearDrop()), endDz, bare) ? WheelCommand.TRACK_LOST : 0;
	}

	// ---- TR-6 F 平衡肘（整排样式） ----

	/** 本格存的样式（整排同值）。 */
	public boolean bogie() {
		return bogie;
	}

	/** 本排悬挂样式（排尾格那份；两端都能读）：true = 平衡肘。VV-1 谢尔曼 VVSS 方块整排强制平衡肘（不看存的值）。 */
	public boolean rowBogie() {
		if (getBlockState().getBlock() instanceof TrackBlock tb && tb.vvss()) return true;
		return leader().bogie;
	}

	/** 服务端：设本格样式（扳手左键中间格顶面，整排每格都设，{@link TrackAdjust}），存盘、同步、唤醒车。 */
	public void setBogie(boolean on) {
		bogieKnown = true;
		if (bogie == on) return;
		bogie = on;
		setChanged();
		sendData();
		long ship = boundShipId();
		if (ship > 0) VsPhysics.wakeById(ship);
	}

	/** 新放的格（没读到过 TrackBogie）：照同排相邻格（先车头方向、再车尾方向，要已经定了的）抄一份样式和 TU-1 调校，只做一次。 */
	private void inheritBogie() {
		bogieKnown = true;
		BlockState s = getBlockState();
		if (!(s.getBlock() instanceof TrackBlock)) return;
		Direction f = s.getValue(TrackBlock.FACING);
		BlockEntity a = s.getValue(TrackBlock.FRONT) ? level.getBlockEntity(worldPosition.relative(f)) : null;
		BlockEntity b = s.getValue(TrackBlock.BACK) ? level.getBlockEntity(worldPosition.relative(f.getOpposite())) : null;
		TrackBlockEntity src = a instanceof TrackBlockEntity t && t.bogieKnown ? t : b instanceof TrackBlockEntity t2 && t2.bogieKnown ? t2 : null;
		if (src != null && src.bogie) setBogie(true);
		if (src != null && !src.tune().equals(tune())) applyTune(src.tune());  // TU-1：调校也照邻格抄（不然补的那格比整排软 / 滑）
	}

	// ---- TU-1 A 整排下沉 ----

	/** 本格存的负重轮下移 px（整排同值；客户端 = 同步来的）。 */
	public int dropPx() {
		return dropPx;
	}

	/** 实际起作用的负重轮下移 px：单独一格（整圈只绕主动轮、没有负重轮，主动轮留在方块上）不下移。 */
	public int activeDrop() {
		return cellType() == TrackPose.SINGLE ? 0 : gearDrop();
	}

	/**
	 * VV-2 行走机构的总下移 px：扳手下移 + VVSS 自带的 {@link TrackPose#VV_DROP}（负重轮挂在方块下面；支架不随自带这段）；
	 * VB-1 大号 VVSS 自带 {@link TrackPose#VVB_DROP}。
	 */
	public int gearDrop() {
		return vvssBigBlock() ? dropPx + TrackPose.VVB_DROP : vvssBlock() ? dropPx + TrackPose.VV_DROP : ibBlock() ? dropPx + TrackPose.IB_DROP : dropPx;
	}

	/**
	 * BE-1 本格这一头装着的大端轮（车头格看前面一格、车尾格看后面一格；同朝向同侧的 {@link TrackBigEndBlock}，只有重型排）；没有 →
	 * {@link TrackBigEnd#NONE}。每次现读世界里的方块（客户端 / 服务端同一套），不存盘。
	 */
	public int bigCode() {
		if (level == null || kind != WheelKind.TRACK_HEAVY) return TrackBigEnd.NONE;
		int type = cellType();
		if (type != TrackPose.FRONT_END && type != TrackPose.REAR_END) return TrackBigEnd.NONE;
		BlockState s = getBlockState();
		if (!s.hasProperty(TrackBlock.FACING)) return TrackBigEnd.NONE;
		Direction f = s.getValue(TrackBlock.FACING);
		BlockState b = level.getBlockState(worldPosition.relative(type == TrackPose.FRONT_END ? f : f.getOpposite()));
		return b.getBlock() instanceof TrackBigEndBlock big && b.getValue(TrackBigEndBlock.FACING) == f
				&& b.getValue(CarTireBlock.SIDE) == s.getValue(CarTireBlock.SIDE) ? big.code() : TrackBigEnd.NONE;
	}

	/**
	 * 服务端：挂着的大端轮放下 / 拆掉了（{@link TrackBigEndBlock}）：重算静载块数、同步、唤醒车（物理接地外形跟着换）。
	 * 那头的小端轮早先打掉了（TR-6 H {@code endGone}）：装上大端轮 = 换了新端轮，清掉（地上那只照旧是残骸）。
	 */
	void bigEndChanged() {
		if (endGone && bigCode() != TrackBigEnd.NONE) {
			endGone = false;
			endWheelId = null;
		}
		restKey = Long.MIN_VALUE;
		setChanged();
		sendData();
		long ship = boundShipId();
		if (ship > 0) VsPhysics.wakeById(ship);
	}

	/** VV-1 本格是谢尔曼 VVSS 方块（含 VB-1 大号）。 */
	public boolean vvssBlock() {
		return getBlockState().getBlock() instanceof TrackBlock tb && tb.vvss();
	}

	/** VB-1 本格是大号谢尔曼 VVSS 方块。 */
	public boolean vvssBigBlock() {
		return getBlockState().getBlock() instanceof TrackBlock tb && tb.vvssBig();
	}

	/** IB-1 本格是大号交错负重轮方块。 */
	public boolean ibBlock() {
		return getBlockState().getBlock() instanceof TrackBlock tb && tb.ibig();
	}

	/**
	 * IB-1 画面 / 环带用的层数：整排最少的那格（不是大号交错 → 0；没加载的格不算）。物理阻尼 / 质量按各格自己的（{@link #physicsTune}、
	 * VS 方块质量）。每次现读方块状态，不存盘。
	 */
	public int ibLayers() {
		if (level == null || !ibBlock()) return 0;
		int n = rowCells(), min = TrackIbBlock.layers(getBlockState());
		for (int i = 0; i < n; i++) {
			TrackBlockEntity c = rowCell(i);
			if (c != null) min = Math.min(min, TrackIbBlock.layers(c.getBlockState()));
		}
		return TrackPose.clampLayers(min);
	}

	/** IB-1 本格两根大轮轴比本格高多抬了多少 px {外排, 内排}（排尾格按本帧环带写，{@link TrackLoop#ibLift}；客户端画面用，不存盘）。 */
	public double[] ibLift() { return ibLift; }
	public void setIbLift(double a, double b) {
		ibLift[0] = a;
		ibLift[1] = b;
	}

	/** IB-1 交给物理的调校：本格叠的层数越多阻尼越大（{@link TrackPose#ibDamp}，1 层 ×1 逐位同）。 */
	@Override
	protected WheelTune physicsTune() {
		WheelTune t = tune();
		return ibBlock() ? t.withDamp(TrackPose.ibDamp(TrackIbBlock.layers(getBlockState()))) : t;
	}

	/**
	 * VB-1 大号 VVSS 画面：本格所在大组（参加配对的格从 lo 起每 4 格）的组头格行号；不是大号 / 凑不成整 4 格（照小号画）→ −1。
	 * 同 {@link #vvMate} 不看负重轮打坏。geometry.vvb_lead 同式。
	 */
	public int vvbLead() {
		if (level == null || !vvssBigBlock()) return -1;
		int n = rowCells();
		int[] vr = vvRangeRow(n);
		return TrackPose.vvbLead(rowIndex(), vr[0], vr[1]);
	}

	/**
	 * VV-2 VVSS 画面同组格：不看负重轮打坏（支架 / 托带轮装在船体上，打坏的轮子照旧挂在组里画；物理配对另按 {@link #bogieMate}）；
	 * 不是 VVSS / 不成组 / 同组格没加载 → null。
	 */
	@Nullable
	public TrackBlockEntity vvMate() {
		if (level == null || !vvssBlock()) return null;
		int n = rowCells(), i = rowIndex();
		int[] vr = vvRangeRow(n);
		int j = TrackBogie.mate(i, n, vr[0], vr[1]);
		return j < 0 ? null : rowCell(j);
	}

	/**
	 * VV-2 / BE-1 本排参加 VVSS 配对的格 lo..hi（{@link TrackPose#vvRange}）：端格装着大端轮、照画负重轮时也参加（6 格 + 两头大端轮 = 三组）；
	 * 两头的格没加载 → 不参加。geometry.vv_range / TrackLoop 托带轮同式。
	 */
	private int[] vvRangeRow(int n) {
		if (n < 2) return TrackPose.vvRange(n, false, false);
		return TrackPose.vvRange(n, bigRoad(rowCell(0), true), bigRoad(rowCell(n - 1), false));
	}

	/** BE-1 这一头的端格装着大端轮、端格照画负重轮。 */
	private static boolean bigRoad(@Nullable TrackBlockEntity t, boolean front) {
		if (t == null) return false;
		int code = t.bigCode();
		return code != TrackBigEnd.NONE && TrackPose.endRoad(t.kind, front, TrackPose.loopDy(t.endDy, t.gearDrop(), code), t.endDz, code);
	}

	/** 服务端：设本格负重轮下移（{@link TrackPose#clampDrop}；整排每格都设，{@link TrackAdjust#setRowDrop}），存盘、同步、唤醒车；返回是否变了。 */
	public boolean setDrop(int px) {
		dropKnown = true;
		int v = TrackPose.clampDrop(px);
		if (v == dropPx) return false;
		dropPx = v;
		setChanged();
		sendData();
		long ship = boundShipId();
		if (ship > 0) VsPhysics.wakeById(ship);
		return true;
	}

	/** 环带系 / 物理轮心系原点在船坞坐标里的高（{@link TrackPose#gearBase}：方块底面 − 负重轮下移；不下移 = 方块底面）。 */
	public double gearBaseY() {
		return TrackPose.gearBase(worldPosition.getY(), activeDrop());
	}

	/** 新放的格（没读过档）：照同排相邻格（先车头方向、再车尾方向，要已经定了的）抄一份负重轮下移，只做一次。 */
	private void inheritDrop() {
		dropKnown = true;
		BlockState s = getBlockState();
		if (!(s.getBlock() instanceof TrackBlock)) return;
		Direction f = s.getValue(TrackBlock.FACING);
		BlockEntity a = s.getValue(TrackBlock.FRONT) ? level.getBlockEntity(worldPosition.relative(f)) : null;
		BlockEntity b = s.getValue(TrackBlock.BACK) ? level.getBlockEntity(worldPosition.relative(f.getOpposite())) : null;
		TrackBlockEntity src = a instanceof TrackBlockEntity t && t.dropKnown ? t : b instanceof TrackBlockEntity t2 && t2.dropKnown ? t2 : null;
		if (src != null && src.dropPx != 0) setDrop(src.dropPx);
	}

    // Client pose only. Tension in a continuous belt limits the unsupported
    // run between two loaded road wheels. Keep hydro, impacts and broken rows.
    double bridgeCompression(double target) {
        if (!(roadHp > 0) || beltOff || level == null || !getBlockState().hasProperty(TrackBlock.FACING)
                || kind() == WheelKind.TRACK_GIANT) return target;
        int i = rowIndex(), n = rowCells();
        int left = supportedWheel(i, -1, n, 3);
        if (left == 0 || supportedWheel(i, 1, n, 4 - left) == 0) return target;
        return Math.max(target, kind().sag * kind().travel - 1.0 / 16);
    }

    private int supportedWheel(int index, int dir, int count, int limit) {
        for (int d = 1; d <= limit; d++) {
            int j = index + dir * d;
            if (j < 0 || j >= count) break;
            var wheel = rowCell(j);
            if (wheel == null || wheel.beltOff || !(wheel.roadHp > 0)) break;
            if (wheel.visContact) return d;
        }
        return 0;
    }

	/** 本格在本排是第几格（0 = 车头格 … rowCells−1 = 排尾格）。 */
	public int rowIndex() {
		if (level == null) return 0;
		refreshRow();
		Direction f = getBlockState().hasProperty(TrackBlock.FACING) ? getBlockState().getValue(TrackBlock.FACING) : Direction.NORTH;
		BlockPos d = worldPosition.subtract(leaderPos);
		return rowCells - 1 - (d.getX() * f.getStepX() + d.getZ() * f.getStepZ());
	}

	/**
	 * 本格平衡肘的同组格：本排是平衡肘、本格是中间格且配得上对（{@link TrackBogie#mate}）、两格负重轮都没打坏、同组格已加载 → 那一格；否则 null
	 * （照旧扭杆独立）。服务端交给物理、客户端画支架用同一套规则。
	 */
	@Nullable
	public TrackBlockEntity bogieMate() {
		if (level == null || !rowBogie()) return null;
		int n = rowCells(), i = rowIndex();
		int[] r = bogieRange(n);
		int j = TrackBogie.mate(i, n, r[0], r[1]);
		TrackBlockEntity m = j < 0 ? null : rowCell(j);
		return m != null && TrackBogie.role(i, n, !(roadHp > 0), !(m.roadHp > 0), r[0], r[1]) != 0 ? m : null;
	}

	/** 本格交给物理的平衡肘标志（{@link WheelCommand#TRACK_BOGIE_FRONT} / REAR；不成组 = 0）。 */
	private int bogieRole() {
		TrackBlockEntity m = bogieMate();
		if (m == null) return 0;
		int n = rowCells();
		int[] r = bogieRange(n);
		return TrackBogie.role(rowIndex(), n, false, false, r[0], r[1]);
	}

	/** 参加平衡肘配对的格 lo..hi：VVSS 按 {@link #vvRangeRow}（端格挂大端轮也参加），普通平衡肘只有中间格。 */
	private int[] bogieRange(int n) {
		return vvssBlock() ? vvRangeRow(n) : new int[]{1, n - 2};
	}

	/**
	 * 服务端：一发穿甲 / 破甲打在本格的 {@code part} 上，扣 {@code dmg}；{@code at} = 命中点（船坞坐标）。履带已经甩掉时打在履带板位置
	 * 的算打在负重轮上。返回是否扣了。
	 */
	public boolean applyHit(int part, double dmg, Vec3 at, boolean heat) {
		return applyHit(part, dmg, at, heat, false);
	}

	/** 同上；{@code small} = 机炮小口径（TR-5 R1 命中声分大 / 小口径）。弹丸速度不知道（调试指令等）：端轮打飞按默认大口径（TR-6 H R1）。 */
	public boolean applyHit(int part, double dmg, Vec3 at, boolean heat, boolean small) {
		return applyHit(part, dmg, at, heat, small, null, heat ? TrackDamage.HEAT : small ? TrackDamage.AUTO_AP : TrackDamage.BIG_AP);
	}

	/**
	 * 同上；TR-6 H R1 {@code shellVel} = 弹丸世界速度 m/s（null = 不知道 → 默认大口径从外侧前方打来）、{@code round} = 弹种：端轮打到 0 那一发
	 * 按弹的动量把轮子打飞（{@link ThrownWheelEntity#drop}），同一发断这一排履带，断口在那只端轮的弧上离命中点最近处
	 * （{@link TrackDamage#knockoffBreaksBelt} / {@link #endArcPoint}，走 TR-5 断带链条）。
	 */
	public boolean applyHit(int part, double dmg, Vec3 at, boolean heat, boolean small, @Nullable Vec3 shellVel, int round) {
		if (!(level instanceof ServerLevel sl) || !(dmg > 0)) return false;
		boolean end = cellType() != TrackPose.MID;
		boolean broke;
		if (part == TrackDamage.END && end) {
			broke = endHp > 0 && endHp <= dmg;
			endHp = Math.max(0.0, endHp - dmg);
			// TR-6 H 端轮打到 0 那一下：轮子被打飞成实物（ThrownWheelEntity）；R1 同一发断履带，断口在这只端轮的弧上
			if (broke && !endGone) {
				dropEndWheel(sl, at, shellVel, round);
				if (TrackDamage.knockoffBreaksBelt(cellType(), rowState())) {
					beltHp = 0.0;
					breakHint = endArcPoint(at);
				}
			}
		} else if (part == TrackDamage.ROAD || beltOff) {
			broke = roadHp > 0 && roadHp <= dmg;
			roadHp = Math.max(0.0, roadHp - dmg);
		} else {
			// TR-6 H R1 ③ 履带板每块记耐久、跟着履带转：伤到命中点下那块（离销近两块分），哪块到 0 断哪块、断在它此刻的位置
			broke = beltPlateHit(at, dmg);
		}
		setChanged();
		sendData();
		TrackDamageFx.hit(sl, TrackDamageFx.world(level, worldPosition, at), broke, heat, small);
		long ship = boundShipId();
		if (ship > 0) VsPhysics.wakeById(ship);
		return true;
	}

	/**
	 * TR-6 H 服务端：本格端轮被打飞（生成 {@link ThrownWheelEntity}，按这一发的命中点 / 弹速 / 弹种，记下 UUID）；单独一格的整圈履带跟着掉
	 * （排尾格下一 tick 甩带）。
	 */
	private void dropEndWheel(ServerLevel sl, Vec3 at, @Nullable Vec3 shellVel, int round) {
		ThrownWheelEntity e = ThrownWheelEntity.drop(sl, this, at, shellVel, round);
		endGone = true;
		endWheelId = e == null ? null : e.getUUID();
	}

	/**
	 * TR-6 H R1 本格端轮（履带中心线那一圈：诱导轮 {@link TrackPose#idlerRho} / 主动轮 {@link TrackPose#sprocketRho}）弧上离命中点 {@code at}
	 * （船坞坐标）最近的那一点，船坞坐标：断带断口提示（排尾格 {@link #breakFraction} 换到环带上取最近的板）。
	 */
	private Vec3 endArcPoint(Vec3 at) {
		Direction f = getBlockState().getValue(TrackBlock.FACING);
		// endHubPx 是方块系（TU-1 A 端轮留在方块上）：命中点按方块底面换
		double bx = -f.getStepX(), bz = -f.getStepZ(), ox = worldPosition.getX() + 0.5, oy = worldPosition.getY(), oz = worldPosition.getZ() + 0.5;
		double hy = (at.y - oy) * 16.0, hz = ((at.x - ox) * bx + (at.z - oz) * bz) * 16.0;
		double[] c = endHubPx();
		boolean front = cellType() == TrackPose.FRONT_END;
		double[] p = TrackDamage.breakOnWheel(c[1], c[0], front ? TrackPose.idlerRho(kind) : TrackPose.sprocketRho(kind), hz, hy);
		return new Vec3(ox + bx * p[0] / 16.0, oy + p[1] / 16.0, oz + bz * p[0] / 16.0);
	}

	/**
	 * 排尾格每 tick：汇总整排（断带 / 甩掉 / 主动轮）。TR-5 断带 → 推进断带链条（{@link TrackUnwind}），全部铺到地上 = 甩掉；
	 * 诱导轮坏开出 4 m 还是整条直接甩下来（TR-4）。
	 */
	private void stepRow() {
		int n = rowCells();
		boolean broken = false, sprocketDead = false, idlerDead = false, off = beltOff;
		for (int i = 0; i < n; i++) {
			TrackBlockEntity c = i == n - 1 ? this : rowCell(i);
			if (c == null) continue;
			if (c.beltHp <= 0) broken = true;
			int type = c.cellType();
			if ((type == TrackPose.REAR_END || type == TrackPose.SINGLE) && c.endHp <= 0) sprocketDead = true;
			if (type == TrackPose.FRONT_END && c.endHp <= 0) idlerDead = true;
		}
		int state = off ? TrackDamage.OFF : broken ? TrackDamage.BROKEN : TrackDamage.OK;
		rowNoDrive = sprocketDead;
		boolean noDrive = state != TrackDamage.OK || sprocketDead;
		reportRow(noDrive ? boundShipId() : 0);
		double ds = Math.abs(lastSpeedAlong) * HYDRO_TICK;
		slackMove = state == TrackDamage.OK && idlerDead ? slackMove + ds : 0.0;
		boolean changed = state != rowState;
		if (state == TrackDamage.BROKEN) {
			if (stepUnwind(n)) changed = true;
		} else if (unwind != null) {
            rest = null;
            unwind = null;
			changed = true;
		}
		if (changed) {
			rowState = state;
			setChanged();
			sendData();
		}
		if (unwind != null && unwind.state() == TrackUnwind.DONE) throwTrack(unwind);
		else if (slackMove >= TrackDamage.SLACK_THROW) throwTrack(null);
		// TR-6 H 单独一格的主动轮掉了：整圈履带没东西绕，跟着掉（同诱导轮坏脱带，直链铺下）
		else if (n == 1 && endGone && state == TrackDamage.OK) throwTrack(null);
	}

	/**
	 * TR-5 排尾格（服务端）：断带期间推进断带链条（物理用：铺下的板进接地采样，这一排光负重轮）；返回展开状态变了（要同步）。
	 * 断的那一刻断口 = 打断那一发命中点在环带上最近的那块板（没有命中点 → TR-4 口径：断的那格正上方的上段）。
	 */
	private boolean stepUnwind(int n) {
		int count = unwindCount();
		if (count < 0 || !rowLoaded()) return false;
		double[] fr = unwindFrame(false);
		if (unwind != null && (unwind.cells != n || unwind.count != count)) {
			// 这一排格数 / 板数变了：还在车上的就地落下，甩掉
			TrackLoop lp = unwindLoop(null, false, 1f);
			if (lp != null && fr != null) unwind.finishNow(lp, snapProbe(fr));
			return true;
		}
		if (fr == null) return false;
		if (unwind == null) {
			TrackUnwind u = new TrackUnwind(kind, n, count);
			TrackLoop lp = unwindLoop(u, false, 1f);
			if (lp == null) return false;
			// TR-6 H R1 ③ 板相位从排尾格的板起算：链上第 j 块 = 记耐久的那第 k 块（{@link TrackUnwind#ringPlate}），开始铺那一下画出来的板不挪
			TrackPlates pl = plates();
			u.begin(lp, breakFraction(lp, n), TrackPose.P0 + (pl == null ? 0.0 : pl.phase() * lp.length / count), fr, snapProbe(fr));
			unwind = u;
			return true;
		}
        if (restUnwind(unwind,fr)) return false;
        TrackLoop lp = unwindLoop(unwind, false, 1f);
		if (lp == null) return false;
		// C R12 发动机开着车身在振（PBD 滑落 / 悬空整条落的轮子圆柱跟着振）
		unwind.engineOn(engine > 0.05);
		int before = unwind.state(), rev = unwind.revision(), ev = unwind.syncEvents();
		unwind.step(lp, fr, HYDRO_TICK, snapProbe(fr), false);
		// 铺下 / 拉开折回 / 被车拖着横滑的板都改存盘的状态
		if (unwind.revision() != rev) setChanged();
		// C R10 滑落段开始落 / 落完铺下：同步一次（客户端从同一起始状态算、已铺的往服务端位姿挪）
		return unwind.state() != before || unwind.syncEvents() != ev;
	}

	/** TR-5 铺板落地用的地面：方块 + 附近甩掉的履带（不含本排正在铺的：TrackUnwind 自己垫）。 */
	private WheelHeightProbe snapProbe(double[] fr) {
		return TrackChainProbe.wrap(new WheelLevelProbe(level), ThrownTrackEntity.layersNear(level, fr[0], fr[2], CHAIN_RANGE + 24.0));
	}

	/** TR-5 断口在环带上的位置（{@link TrackUnwind#begin} 口径）：打断那一发的命中点（船坞坐标）换成环带坐标取最近；没有 → 断的那格上段。 */
	private double breakFraction(TrackLoop lp, int n) {
		Direction f = getBlockState().getValue(TrackBlock.FACING);
		WheelVec a = anchorShip(kind, new WheelVec(f.getStepX(), 0, f.getStepZ()));
		int cell = -1;
		Vec3 hint = null;
		for (int i = 0; i < n; i++) {
			TrackBlockEntity c = i == n - 1 ? this : rowCell(i);
			if (c == null || c.beltHp > 0) continue;
			if (cell < 0) cell = i;
			if (hint == null && c.breakHint != null) hint = c.breakHint;
			c.breakHint = null;
		}
		if (hint != null) {
			double y = (hint.y - gearBaseY()) * 16.0, z = ((hint.x - a.x) * -f.getStepX() + (hint.z - a.z) * -f.getStepZ()) * 16.0;
			return TrackUnwind.nearestFraction(lp, n, y, z);
		}
		return TrackUnwind.topFraction(lp, n, Math.max(0, cell));
	}

	/**
	 * 把整条履带甩到地上（整排每格记"甩掉了"，交给物理换成光负重轮）：TR-5 断带铺完 → {@code u} 铺下的整条链（逐块世界坐标）；
	 * 诱导轮坏脱带（{@code u} = null）→ TR-4 原式：从车头格接地点起往车尾方向铺一条直链，每块贴着地形。
	 */
	private void throwTrack(@Nullable TrackUnwind u) {
		if (!(level instanceof ServerLevel sl)) return;
		int n = rowCells();
		if (u != null && u.layer().count() > 0) {
			TrackChainLayer chain = u.chain();
			ThrownTrackEntity e = ThrownTrackEntity.create(level, kind, chain, boundShipId(), worldPosition.asLong());
			// TR-6 H R1 ③ 每块带着它在履带上时的耐久（甩出去的链条上受损的板照样暗）
			TrackPlates pl = plates;
			if (pl != null && pl.damaged()) {
				double[] h = new double[e.links()];
				for (int k = 0; k < h.length; k++) h[k] = pl.hp(u.ringPlate(chain.tag(k)));
				e.setPlateHp(h);
			}
			finishThrow(sl, e, n, e.linkPos(0), e.linkPos(e.links() - 1));
			return;
		}
		TrackBlockEntity front = n > 1 ? rowCell(0) : this;
		if (front == null) front = this;
		Direction f = getBlockState().getValue(TrackBlock.FACING);
		WheelVec a = front.anchorShip(kind, new WheelVec(f.getStepX(), 0, f.getStepZ()));
		Vec3 startShip = new Vec3(a.x, a.y - kind.travel * (1.0 - kind.sag) - kind.radius - TrackPose.dropM(front.activeDrop()), a.z);
		Vec3 start = TrackDamageFx.world(level, front.worldPosition, startShip);
		Object ship = VsPhysics.shipAt(level, worldPosition);
		Vec3 back = new Vec3(-f.getStepX(), 0, -f.getStepZ());
		if (ship != null) {
			Vec3 w = VsPhysics.directionToWorld(ship, back, false);
			if (w != null) back = w;
		}
		double dx = back.x, dz = back.z, dl = Math.sqrt(dx * dx + dz * dz);
		if (dl < 1e-6) { dx = -f.getStepX(); dz = -f.getStepZ(); dl = 1.0; }
		dx /= dl;
		dz /= dl;
		int lo = loopOpts(front);
		int count = Math.max(4, TrackLoop.linkCount(kind, n, TrackPose.loopDy(front.endDy, front.gearDrop(), lo & 3), front.endDz,
				TrackPose.loopDy(endDy, gearDrop(), lo >> 2 & 3), endDz, lo));
		WheelLevelProbe probe = new WheelLevelProbe(level);
		double[] hs = new double[count];
		double base = Double.NaN, last = start.y;
		for (int k = 0; k < count; k++) {
			double s = k * ThrownTrackEntity.SPACING, x = start.x + dx * s, z = start.z + dz * s;
			double g = probe.top(x, z, last + 1.5, last - 3.0);
			if (Double.isFinite(g)) last = g;
			if (Double.isNaN(base)) base = last;
			hs[k] = last - base;
		}
		Vec3 origin = new Vec3(start.x, base, start.z);
		ThrownTrackEntity e = ThrownTrackEntity.create(level, kind, origin, dx, dz, hs, boundShipId(), worldPosition.asLong());
		finishThrow(sl, e, n, origin, e.linkPos(count - 1));
	}

	private void finishThrow(ServerLevel sl, ThrownTrackEntity e, int n, Vec3 from, Vec3 to) {
		sl.addFreshEntity(e);
		thrownId = e.getUUID();
		for (int i = 0; i < n; i++) {
			TrackBlockEntity c = i == n - 1 ? this : rowCell(i);
			if (c == null) continue;
			c.beltOff = true;
			c.beltHp = 0.0;
			c.setChanged();
			c.sendData();
		}
		rowState = TrackDamage.OFF;
		slackMove = 0.0;
		rest = null;
		unwind = null;
		setChanged();
		sendData();
		// TR-5 R1 整条甩落不放声音 / 不冒白尘（用户 10-29：落地那声 biu 不要）
		long id = boundShipId();
		if (id > 0) VsPhysics.wakeById(id);
	}

	/**
	 * 服务端：玩家拿扳手对着本格按住（每 4 tick 一次，{@code TrackRepairPacket}）。本格坏了 → 累计到 {@link #REPAIR_SECONDS} 修好本格全部损伤；
	 * 这一排履带甩掉了 → 地上那条要在 {@link #RELAY_RANGE} m 内（车开回去），累计到同样时间接回去、地上那条消失；地上那条找不到了 →
	 * {@link #SPLICE_SECONDS} 现场拼。TR-6 H 本格端轮掉了：地上那只轮子（{@link ThrownWheelEntity}）在 {@link #RELAY_RANGE} m 内 → 同样时间捡回去装上、
	 * 实体消失；离得远 → 提示开回去；找不到 → 现场拼的时间。返回给玩家看的提示键（null = 正常进行中）。人在不在车上、手里是不是扳手、够不够得着由收包处判。
	 */
	@Nullable
	public String repairTick(ServerPlayer player) {
		if (!(level instanceof ServerLevel sl)) return null;
		if (!damaged()) return "radaraddon.track.repair.fine";
		if (Math.abs(lastSpeedAlong) > REPAIR_MAX_SPEED) return "radaraddon.track.repair.moving";
		TrackBlockEntity lead = leader();
		boolean relay = beltOff;
		double need = REPAIR_SECONDS;
		ThrownTrackEntity thrown = null;
		Vec3 here = TrackDamageFx.world(level, worldPosition, Vec3.atCenterOf(worldPosition));
		if (relay) {
			thrown = lead.thrownId != null && sl.getEntity(lead.thrownId) instanceof ThrownTrackEntity t ? t : null;
			if (thrown != null && thrown.distanceTo(here) > RELAY_RANGE) return "radaraddon.track.repair.far";
			if (thrown == null) need = SPLICE_SECONDS;
		}
		ThrownWheelEntity wheel = null;
		if (!relay && endGone) {
			wheel = endWheelId != null && sl.getEntity(endWheelId) instanceof ThrownWheelEntity w ? w : null;
			if (wheel != null && wheel.position().distanceTo(here) > RELAY_RANGE) return "radaraddon.track.repair.wheel_far";
			if (wheel == null) need = SPLICE_SECONDS;
		}
		long now = level.getGameTime();
		if (repairLast == Long.MIN_VALUE || now - repairLast > REPAIR_KEEP_TICKS || repairNeed != need) repairDone = 0.0;
		// TR-5 R1 刚拿起扳手开修（不是按住连着来的那几下，包每 4 tick 一个）：拿扳手那一声
		if (repairLast == Long.MIN_VALUE || now - repairLast > 10) TrackDamageFx.repairStart(sl, here);
		double dt = repairLast == Long.MIN_VALUE || now - repairLast > REPAIR_KEEP_TICKS ? 0.2 : Math.min(0.25, (now - repairLast) * 0.05);
		repairLast = now;
		repairNeed = need;
		repairDone += dt;
		if (++repairStep % 2 == 0) {
			player.swing(InteractionHand.MAIN_HAND, true);
			TrackDamageFx.repairTick(sl, worldPosition, here, repairStep / 2);
		}
		if (repairDone < need) {
			sendData();
			return null;
		}
		repairDone = 0.0;
		repairLast = Long.MIN_VALUE;
		if (relay) {
			// TR-6 H R1 ③ 接回去的整条履带每块板都是好的
			if (lead.plates != null) lead.plates.repairAll();
			int n = lead.rowCells();
			for (int i = 0; i < n; i++) {
				TrackBlockEntity c = i == n - 1 ? lead : lead.rowCell(i);
				if (c == null) continue;
				c.beltOff = false;
				c.beltHp = TrackDamage.FULL;
				c.setChanged();
				c.sendData();
			}
			if (thrown != null) thrown.discard();
			lead.thrownId = null;
			lead.rest = null;
			lead.unwind = null;
			lead.setChanged();
		} else {
			boolean brokenHere = !(beltHp > 0);
			beltHp = roadHp = endHp = TrackDamage.FULL;
			// TR-6 H R1 ③ 此刻在本格的板（与断在这格的那块）一起修好（同一个时间）
			repairPlatesHere(brokenHere);
		}
		// TR-6 H 端轮装回去：捡回来的那只消失
		boolean refit = !relay && endGone;
		if (refit) {
			if (wheel != null) wheel.discard();
			endGone = false;
			endWheelId = null;
		}
		setChanged();
		sendData();
		TrackDamageFx.repaired(sl, worldPosition, here);
		long id = boundShipId();
		if (id > 0) VsPhysics.wakeById(id);
		return relay ? "radaraddon.track.repair.relaid" : refit && wheel != null ? "radaraddon.track.repair.wheel" : "radaraddon.track.repair.done";
	}

	/** TR-5 R1 测试指令（{@code /trackbreak repair}，服务端）：整排立即修好（耐久回满、甩掉的接回去、地上那条 / TR-6 H 掉下的端轮消失）。排里任何一格调用。 */
	public void repairRowNow() {
		if (!(level instanceof ServerLevel sl)) return;
		TrackBlockEntity lead = leader();
		int n = lead.rowCells();
		for (int i = 0; i < n; i++) {
			TrackBlockEntity c = i == n - 1 ? lead : lead.rowCell(i);
			if (c == null) continue;
			c.beltOff = false;
			c.beltHp = c.roadHp = c.endHp = TrackDamage.FULL;
			// TR-6 H 掉下的端轮捡回来
			if (c.endWheelId != null && sl.getEntity(c.endWheelId) instanceof ThrownWheelEntity w) w.discard();
			c.endGone = false;
			c.endWheelId = null;
			c.repairDone = 0.0;
			c.repairLast = Long.MIN_VALUE;
			c.setChanged();
			c.sendData();
		}
		if (lead.thrownId != null && sl.getEntity(lead.thrownId) instanceof ThrownTrackEntity t) t.discard();
		lead.thrownId = null;
		lead.rest = null;
		lead.unwind = null;
		// TR-6 H R1 ③ 每块板也修好
		if (lead.plates != null) lead.plates.repairAll();
		lead.setChanged();
		lead.sendData();
		long id = boundShipId();
		if (id > 0) VsPhysics.wakeById(id);
	}

	// ---- TR-3 液气悬挂 ----

	/** 交给物理的支柱伸出量 = 液气升高 + TU-1 A 负重轮下移（{@link TrackPose#extension}；{@code WheelCommand.extension} 跟着走）。 */
	@Override
	protected double extensionNow() {
		return TrackPose.extension(hydroNow, activeDrop());
	}

	/**
	 * 服务端每 tick（TR-6 E）：升高目标 = 顶面红石 × 本格行程比例（{@link TrackHydro#target}；没信号 = 回原高，反向的格反过来），
	 * 当前值按液压速度跟过去。
	 */
	private void stepHydro() {
		if (!VsPhysics.isLiveLevel(level)) return;
		// VV-2 谢尔曼 VVSS 不做液气升降（支架死装在方块里、托带轮船体固定，升起来上段履带会在托带轮上折死；谢尔曼本来也没有）
		// IB-1 大号交错同样不做液气（摇臂轴在车体侧壁上，同虎式）
		double target = vvssBlock() || ibBlock() ? 0.0 : TrackHydro.target(TrackPose.hydroMax(kind), hydroGain, hydroSignal());
		if (target != hydroTarget) {
			hydroTarget = target;
			setChanged();
		}
		if (hydroNow == hydroTarget) return;
		long ship = boundShipId();
		hydroNow = approach(hydroNow, hydroTarget, TrackPose.HYDRO_SPEED * HYDRO_TICK);
		setChanged();
		if (ship > 0) VsPhysics.wakeById(ship);
		if (Math.abs(hydroNow - hydroSent) > 0.03 || hydroNow == hydroTarget) {
			hydroSent = hydroNow;
			queueVisualSync();
		}
	}

	private static double approach(double from, double to, double step) {
		return Math.abs(to - from) <= step ? to : from + Math.copySign(step, to - from);
	}

	public double hydroNow() {
		return hydroNow;
	}

	public double hydroTarget() {
		return hydroTarget;
	}

	/** TR-6 E 本格行程比例 −1..+1（{@link TrackHydro}）。 */
	public double hydroGain() {
		return hydroGain;
	}

	/** TR-6 E 顶面收到的红石（液气升高用）。 */
	public int hydroSignal() {
		return signal(Direction.UP);
	}

	/**
	 * TR-6 E 服务端：本格行程比例往 {@code dir} 挪一档（{@link TrackHydro#stepGain}，到头不再变），存盘并同步。按住连续调：上一档不到
	 * {@link TrackHydro#GAIN_REPEAT_TICKS} tick 的这一下忽略，返回 false（调用处不回显）。
	 */
	public boolean stepGain(int dir) {
		if (level == null || level.isClientSide) return false;
		long now = level.getGameTime();
		if (gainStepAt != Long.MIN_VALUE && now >= gainStepAt && now - gainStepAt < TrackHydro.GAIN_REPEAT_TICKS) return false;
		gainStepAt = now;
		double g = TrackHydro.stepGain(hydroGain, dir);
		if (g != hydroGain) {
			hydroGain = g;
			setChanged();
			sendData();
		}
		return true;
	}

	/** WP-1 P2 排尾格：整排环带缓存（惰性建，客户端渲染线程用）。 */
	public TrackLoopCache loopCache() {
		if (loopCache == null) loopCache = new TrackLoopCache();
		return loopCache;
	}

	/**
	 * WP-1 P2 渲染用：本格画面减震 px，{@code now} = 这一 tick 的值（= partial 1）、否则上一 tick 的值（= partial 0）。直接取 tick 末的值而不是
	 * {@link #renderCompression} 在 partial 1 处插值：上一 tick 的 now 与这一 tick 的 prev 逐位相同，环带缓存才认得出"新 tick"。
	 */
	public double tickLift(boolean now) {
		return TrackPose.lift(kind(), now ? dispComp : prevComp, now ? hydroShown : hydroShownPrev);
	}

	/** 渲染用：液气升高 m（客户端平滑、插值）。 */
	public double renderHydro(float partial) {
		return hydroShownPrev + (hydroShown - hydroShownPrev) * partial;
	}

	// ---- 客户端特效用（client.TrackEffects） ----

	// Effects reuse the shipyard anchor, but re-evaluate suspension and the VS transform every tick.
	private BlockState contactState;
	private BlockPos contactPosition;
	private WheelVec contactAnchor, lastContact;

	private WheelVec contactAnchor() {
		BlockState state = getBlockState();
		if (state != contactState || !worldPosition.equals(contactPosition)) {
			Direction f = state.getValue(TrackBlock.FACING);
			contactAnchor = anchorShip(kind, new WheelVec(f.getStepX(), 0, f.getStepZ()));
			contactState = state;
			contactPosition = worldPosition.immutable();
		}
		return contactAnchor;
	}

	/** 接地点（船坞坐标；按画面减震）：轮心 = 挂点下 (行程 − 压缩) + 液气升高（+ TU-1 A 负重轮下移），再下一个接地半径。 */
	private double contactY(WheelVec a) {
		return a.y - (kind.travel - dispComp) - kind.radius - hydroShown - TrackPose.dropM(activeDrop());
	}

	/** Client tick: write into per-cell scratch even when the suspension changes every tick. */
	public void contactShip(org.joml.Vector3d dest) {
		WheelVec a = contactAnchor();
		dest.set(a.x, contactY(a), a.z);
	}

	public WheelVec contactShip() {
		WheelVec a = contactAnchor();
		double y = contactY(a);
		WheelVec c = lastContact;
		if (c == null || c.x != a.x || c.y != y || c.z != a.z) lastContact = c = new WheelVec(a.x, y, a.z);
		return c;
	}

	/** 服务端最近一次说本格接地。 */
	public boolean grounded() {
		return visContact;
	}

	/** 本格履带线速度 m/s（前进为正；急刹抱死 = 0、驱动打滑 = 目标地速，见 WheelVehicleSolver；本格没接地 = 0）。 */
	public double beltSpeed() {
		return visRoll;
	}

	/**
	 * S1 这一排履带的线速度 m/s（{@link TrackBeltSpeed#row}：排里各格的 {@link #beltSpeed} 取绝对值最大的）：板相位（服务端 / 客户端）、
	 * 履带声、HUD 车速都用它。原来只看排尾格一格，它一离地板就停、带速掉到 0。
	 */
	public double rowBelt() {
		TrackBlockEntity lead = leader();
		int n = Math.max(1, lead.rowCells());
		double v = 0.0;
		for (int i = 0; i < n; i++) {
			TrackBlockEntity c = i == n - 1 ? lead : lead.rowCell(i);
			if (c != null) v = TrackBeltSpeed.pick(v, c.visRoll);
		}
		return v;
	}

	// ---- 整排：排尾格（画整圈履带）/ 车头格 ----

	/**
	 * 渲染用：摆履带板的行驶距离 m（{@link TrackLoop#links} 的参数；TR-6 H R1 ③ 起按排尾格的板相位，{@link TrackPlates#distance}：第 k 块板
	 * 就是服务端记耐久的第 k 块）。没有板 / 环带 → 按轮子转的距离（{@link #wheelDistance}）。
	 */
	public double renderDistance(float partial) {
		TrackBlockEntity lead = leader();
		TrackLoop lp = lead.plates == null ? null : lead.unwindLoop(null, true, partial);
		return lp == null ? lead.wheelDistance(partial) : TrackPlates.distance(lp, lead.plates.count(), lead.renderPhase(partial));
	}

	/** 渲染用：轮子转过的行驶距离 m（排尾那一格的：负重轮 / 诱导轮转角；连续，不跟板相位对齐）。 */
	public double wheelDistance(float partial) {
		TrackBlockEntity lead = leader();
		return lead.renderSpin(partial) * lead.kind().radius;
	}

	/** 本格是排尾格（后面没有同一条履带的格）：整圈履带由它画。 */
	public boolean isLeader() {
		BlockState s = getBlockState();
		return !(s.getBlock() instanceof TrackBlock) || !s.getValue(TrackBlock.BACK);
	}

	/** 整排格数（20 tick 刷新）。 */
	public int rowCells() {
		refreshRow();
		return rowCells;
	}

	/** 整排第 i 格（0 = 车头格 … rowCells−1 = 排尾格）；排尾格调用，没加载 / 不是履带 → null。 */
	@Nullable
	public TrackBlockEntity rowCell(int i) {
		if (level == null) return null;
		refreshRow();
		Direction f = getBlockState().getValue(TrackBlock.FACING);
		boolean cache = level.isClientSide && leaderCheck != Long.MIN_VALUE && i >= 0 && i < rowCells && rowCells <= 65;
		if (cache) {
			if (viewRow == null || viewRow.length != rowCells) viewRow = new TrackBlockEntity[rowCells];
			TrackBlockEntity cell = viewRow[i];
			if (cell != null && !cell.isRemoved() && cell.level == level
					&& cell.worldPosition.getX() == leaderPos.getX() + f.getStepX() * (rowCells - 1 - i)
					&& cell.worldPosition.getZ() == leaderPos.getZ() + f.getStepZ() * (rowCells - 1 - i)) return cell;
		}
		BlockEntity be = level.getBlockEntity(leaderPos.relative(f, rowCells - 1 - i));
		TrackBlockEntity cell = be instanceof TrackBlockEntity t ? t : null;
		if (cache) viewRow[i] = cell;
		return cell;
	}

	private TrackBlockEntity leader() {
		if (!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level)) return this;
		refreshRow();
		if (level.isClientSide) {
			if (worldPosition.equals(leaderPos)) return this;
			if (viewLeader != null && !viewLeader.isRemoved() && viewLeader.level == level) return viewLeader;
		}
		BlockEntity be = level.getBlockEntity(leaderPos);
		TrackBlockEntity result = be instanceof TrackBlockEntity t ? t : null;
		if (level.isClientSide) viewLeader = result;
		return result == null ? this : result;
	}

	private void refreshRow() {
		if (level == null) {
			viewLeader = null;
			viewRow = null;
			viewFloor = null;
			frontPos = leaderPos = worldPosition;
			rowCells = 1;
			leaderCheck = Long.MIN_VALUE;
			return;
		}
		// VMod schematics supply a block palette but no level data or game clock.
		boolean live = com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level);
		long now = live ? level.getGameTime() : Long.MIN_VALUE;
		if (leaderPos != null && frontPos != null && (live ? leaderCheck != Long.MIN_VALUE && now >= leaderCheck && now - leaderCheck < 20 : leaderCheck == Long.MIN_VALUE)) return;
		if (viewRow != null) java.util.Arrays.fill(viewRow, null);
		viewLeader = null;
		leaderCheck = now;
		leaderPos = walk(worldPosition, false);
		frontPos = walk(leaderPos, true);
		Direction f = getBlockState().hasProperty(TrackBlock.FACING) ? getBlockState().getValue(TrackBlock.FACING) : Direction.NORTH;
		BlockPos d = frontPos.subtract(leaderPos);
		rowCells = 1 + Math.abs(d.getX() * f.getStepX() + d.getZ() * f.getStepZ());
	}

	/** 沿 back（排尾）/ front（车头）一路走到排的一端（最多 64 格）。 */
	private BlockPos walk(BlockPos from, boolean forward) {
		BlockPos p = from;
		BlockState s = level.getBlockState(p);
		for (int i = 0; i < 64 && s.getBlock() instanceof TrackBlock && s.getValue(forward ? TrackBlock.FRONT : TrackBlock.BACK); i++) {
			Direction f = s.getValue(TrackBlock.FACING);
			BlockPos q = p.relative(forward ? f : f.getOpposite());
			BlockState t = level.getBlockState(q);
			if (!(t.getBlock() instanceof TrackBlock)) break;
			p = q;
			s = t;
		}
		return p;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		// 无关键帧动画：骨骼由渲染器按实时状态驱动
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}

	/** 渲染剔除框：端轮挪出去最多约 1.5 格、抬高最多 2 格 + 履带；TU-1 A 负重轮下移时往下多扩下移量；排尾格画整圈履带，再沿车头方向盖住整排。 */
	@Override
	public AABB getRenderBoundingBox() {
		AABB box = new AABB(getBlockPos()).inflate(1.75, 2.75, 1.75);
		if (activeDrop() > 0) box = box.expandTowards(0, -TrackPose.dropM(activeDrop()), 0);
		if (level != null && isLeader() && getBlockState().getBlock() instanceof TrackBlock) {
			int n = rowCells() - 1;
			Direction f = getBlockState().getValue(TrackBlock.FACING);
			box = box.expandTowards(f.getStepX() * n, 0, f.getStepZ() * n);
		}
		return box;
	}
}
