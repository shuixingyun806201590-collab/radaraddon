package com.yourname.radaraddon.vehicle.wheel;

import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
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
 *   <li>红石：顶面或内侧面 = 刹车；不收、不转向（两侧转速差转弯）。</li>
 * </ul>
 * 画面：整排履带板用排尾那一格的行驶距离（{@link #renderDistance}）；格的种类（中间 / 车头诱导轮 / 车尾主动轮）看方块状态 front / back。
 * TR-2：整圈履带由排尾格画（{@link TrackLoop}，客户端按各格减震与两端端轮偏移算环带）；端格存扳手调的端轮偏移
 * （新 NBT 键 {@code TrackEndDy} / {@code TrackEndDz}，px，见 {@link TrackAdjust}）；越障高度按端轮抬高（{@link #stepAssistMax}）；
 * 客户端每 tick 交给 {@code client.TrackEffects} 出履带印与扬尘。
 */
public class TrackBlockEntity extends WheelBlockEntityBase implements GeoBlockEntity {
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final WheelKind kind;
	@Nullable
	private BlockPos leaderPos, frontPos;
	private long leaderCheck = Long.MIN_VALUE;
	/** 排尾格（leaderPos）到车头格（frontPos）的格数。 */
	private int rowCells = 1;
	/** 本格端轮偏移 px（车头格 = 诱导轮，车尾格 = 主动轮；中间格 / 单独一格存着不用）。 */
	private int endDy, endDz;
	/**
	 * TR-3 液气悬挂：升高目标 / 当前 m（服务端按通道键推，交给物理当支柱伸出量；客户端画面跟同步值平滑），
	 * 各通道响应（0 不跟 / 1 升键升 / −1 升键降；新 NBT 键 {@code TrackHydro*}）。
	 */
	private double hydroTarget, hydroNow, hydroSent, hydroShown, hydroShownPrev;
	private final byte[] hydroCh = new byte[TrackHydroControl.CHANNELS];
	private long hydroResetSeen = Long.MIN_VALUE;
	private boolean hydroResetInit;
	private static final double HYDRO_TICK = 0.05;

	public TrackBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.TRACK_BE.get(), pos, state);
		this.kind = state.getBlock() instanceof TrackBlock track ? track.kind() : WheelKind.TRACK_LIGHT;
	}

	@Override
	public WheelKind kind() {
		return kind;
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

	/** 顶面或内侧面 = 刹车；不收、不转向。 */
	@Override
	protected void postControls(WheelControlBus bus, long key, long gameTime, Direction facing) {
		int brake = Math.max(signal(Direction.UP), signal(CarTireBlock.inboard(getBlockState())));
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
		int dy = be instanceof TrackBlockEntity t ? t.endDy : 0;
		return TrackPose.climbBlocks(kind, fwd, dy);
	}

	/** TR-3 本格的物理接地外形：整格下段平段 + 端格的诱导轮 / 主动轮（含扳手偏移）；与画面环带同一组圆。 */
	public double[] shoe() {
		BlockState s = getBlockState();
		if (!(s.getBlock() instanceof TrackBlock)) return null;
		return TrackPose.shoe(kind, TrackPose.cellType(s.getValue(TrackBlock.FRONT), s.getValue(TrackBlock.BACK)), endDy, endDz);
	}

	@Override
	protected double groundReach() {
		return TrackPose.shoeReach(kind, shoe());
	}

	@Override
	protected double sampleHalfWidth() {
		return TrackPose.sideHalf(kind());
	}

	@Override
	protected WheelGround withShoe(WheelGround g) {
		return g.withShoe(shoe());
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.putInt("TrackEndDy", endDy);
		tag.putInt("TrackEndDz", endDz);
		tag.putDouble("TrackHydroTarget", hydroTarget);
		tag.putDouble("TrackHydroNow", hydroNow);
		tag.putByteArray("TrackHydroCh", hydroCh.clone());
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		endDy = TrackPose.clampDy(tag.getInt("TrackEndDy"));
		endDz = TrackPose.clampDz(tag.getInt("TrackEndDz"));
		hydroTarget = TrackPose.clampHydro(kind, tag.getDouble("TrackHydroTarget"));
		hydroNow = TrackPose.clampHydro(kind, tag.getDouble("TrackHydroNow"));
		byte[] ch = tag.getByteArray("TrackHydroCh");
		for (int c = 0; c < hydroCh.length; c++) hydroCh[c] = c < ch.length ? (byte) Math.max(-1, Math.min(1, ch[c])) : 0;
		if (!clientPacket) hydroShown = hydroShownPrev = hydroNow;
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null) return;
		if (level.isClientSide) {
			hydroShownPrev = hydroShown;
			hydroShown = approach(hydroShown, hydroNow, TrackPose.HYDRO_SPEED * HYDRO_TICK);
			com.yourname.radaraddon.client.TrackEffects.tick(this);
		} else {
			stepHydro();
		}
	}

	// ---- TR-3 液气悬挂 ----

	@Override
	protected double extensionNow() {
		return hydroNow;
	}

	/** 服务端每 tick：按本船按着的通道键与本格响应推升高目标（复位键归零），当前值按液压速度跟过去。 */
	private void stepHydro() {
		long ship = boundShipId();
		if (ship > 0) {
			long stamp = TrackHydroControl.resetStamp(ship);
			if (!hydroResetInit) {
				hydroResetSeen = stamp;
				hydroResetInit = true;
			} else if (stamp > hydroResetSeen) {
				hydroResetSeen = stamp;
				hydroTarget = 0.0;
			}
			int mask = TrackHydroControl.mask(ship, level.getGameTime()), dir = 0;
			for (int c = 0; c < TrackHydroControl.CHANNELS; c++) dir += hydroCh[c] * TrackHydroControl.direction(mask, c);
			if (dir != 0) hydroTarget = TrackPose.clampHydro(kind, hydroTarget + Math.signum(dir) * TrackPose.HYDRO_SPEED * HYDRO_TICK);
		}
		if (hydroNow == hydroTarget) return;
		hydroNow = approach(hydroNow, hydroTarget, TrackPose.HYDRO_SPEED * HYDRO_TICK);
		setChanged();
		if (ship > 0) VsPhysics.wakeById(ship);
		if (Math.abs(hydroNow - hydroSent) > 0.03 || hydroNow == hydroTarget) {
			hydroSent = hydroNow;
			sendData();
		}
	}

	private static double approach(double from, double to, double step) {
		return Math.abs(to - from) <= step ? to : from + Math.copySign(step, to - from);
	}

	/** 本格对通道 c 的响应：0 不跟 / 1 升键升 / −1 升键降。 */
	public int hydroChannel(int c) {
		return c >= 0 && c < hydroCh.length ? hydroCh[c] : 0;
	}

	/** 服务端：设本格对通道 c 的响应（夹到 −1..1）。 */
	public void setHydroChannel(int c, int v) {
		if (c < 0 || c >= hydroCh.length) return;
		byte nv = (byte) Math.max(-1, Math.min(1, v));
		if (hydroCh[c] == nv) return;
		hydroCh[c] = nv;
		setChanged();
		sendData();
	}

	public double hydroNow() {
		return hydroNow;
	}

	public double hydroTarget() {
		return hydroTarget;
	}

	/** 服务端：直接设升高目标（界面"归零"）。 */
	public void setHydroTarget(double v) {
		hydroTarget = TrackPose.clampHydro(kind, v);
		setChanged();
	}

	/** 渲染用：液气升高 m（客户端平滑、插值）。 */
	public double renderHydro(float partial) {
		return hydroShownPrev + (hydroShown - hydroShownPrev) * partial;
	}

	// ---- 客户端特效用（client.TrackEffects） ----

	/** 接地点（船坞坐标；按画面减震）：轮心 = 挂点下 (行程 − 压缩) + 液气升高，再下一个接地半径。 */
	public WheelVec contactShip() {
		Direction f = getBlockState().getValue(TrackBlock.FACING);
		WheelVec a = anchorShip(kind, new WheelVec(f.getStepX(), 0, f.getStepZ()));
		return new WheelVec(a.x, a.y - (kind.travel - dispComp) - kind.radius - hydroShown, a.z);
	}

	/** 服务端最近一次说本格接地。 */
	public boolean grounded() {
		return visContact;
	}

	/** 履带线速度 m/s（前进为正；急刹抱死 = 0、驱动打滑 = 目标地速，见 WheelVehicleSolver）。 */
	public double beltSpeed() {
		return visRoll;
	}

	// ---- 整排：排尾格（画整圈履带）/ 车头格 ----

	/** 渲染用：行驶距离 m（排尾那一格的；整排履带板同相）。 */
	public double renderDistance(float partial) {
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
		BlockEntity be = level.getBlockEntity(leaderPos.relative(f, rowCells - 1 - i));
		return be instanceof TrackBlockEntity t ? t : null;
	}

	private TrackBlockEntity leader() {
		if (level == null) return this;
		refreshRow();
		BlockEntity be = level.getBlockEntity(leaderPos);
		return be instanceof TrackBlockEntity t ? t : this;
	}

	private void refreshRow() {
		long now = level.getGameTime();
		if (leaderPos != null && frontPos != null && now - leaderCheck < 20 && now >= leaderCheck) return;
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

	/** 渲染剔除框：端轮挪出去最多约 1.5 格、抬高最多 2 格 + 履带；排尾格画整圈履带，再沿车头方向盖住整排。 */
	@Override
	public AABB getRenderBoundingBox() {
		AABB box = new AABB(getBlockPos()).inflate(1.75, 2.75, 1.75);
		if (level != null && isLeader() && getBlockState().getBlock() instanceof TrackBlock) {
			int n = rowCells() - 1;
			Direction f = getBlockState().getValue(TrackBlock.FACING);
			box = box.expandTowards(f.getStepX() * n, 0, f.getStepZ() * n);
		}
		return box;
	}
}
