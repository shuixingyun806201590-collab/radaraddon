package com.yourname.radaraddon.vehicle.wheel;

import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yourname.radaraddon.RadarAddonMod;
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
 *   <li>红石：顶面或内侧面 = 刹车；不收、不转向（两侧转速差转弯）。</li>
 * </ul>
 * 画面：整排履带板用排尾那一格的行驶距离（{@link #renderDistance}）；格的种类（中间 / 车头诱导轮 / 车尾主动轮）看方块状态 front / back。
 * TR-2：整圈履带由排尾格画（{@link TrackLoop}，客户端按各格减震与两端端轮偏移算环带）；端格存扳手调的端轮偏移
 * （新 NBT 键 {@code TrackEndDy} / {@code TrackEndDz}，px，见 {@link TrackAdjust}）；越障高度按端轮抬高（{@link #stepAssistMax}）；
 * 客户端每 tick 交给 {@code client.TrackEffects} 出履带印与扬尘。
 * TR-4：损伤（{@link TrackDamage}；新 NBT 键 {@code TrackBeltHp / TrackRoadHp / TrackEndHp / TrackBeltOff / TrackThrownId}）：
 * 只有穿甲 / 破甲命中（{@link TrackArmor}）扣耐久；排尾格每 tick 汇总整排状态，断带后车开 {@link TrackDamage#THROW_AFTER} m 把整条履带
 * 甩到地上（{@link ThrownTrackEntity}）；玩家下车拿扳手长按修（{@link #repairTick}）。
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

	// ---- TR-4 损伤 / 甩带 / 修理 ----
	private double beltHp = TrackDamage.FULL, roadHp = TrackDamage.FULL, endHp = TrackDamage.FULL;
	/** 整排履带甩掉了（每格都记）。 */
	private boolean beltOff;
	/** 排尾格：整排履带状态、这一排主动轮坏了（每 tick 算，其他格来读）；断带 / 诱导轮坏后累计行驶 m；地上那条履带。 */
	private int rowState = TrackDamage.OK;
	private boolean rowNoDrive;
	/** 排尾格：上次报给 {@link TrackRowWatch} 的"这一排不驱动"（GV-5 地面 AI 据此判断断履带；不存盘，读档后第一拍重报）。 */
	private boolean rowReported;
	private double brokenMove, slackMove;
	@Nullable
	private UUID thrownId;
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
		int type = TrackPose.cellType(s.getValue(TrackBlock.FRONT), s.getValue(TrackBlock.BACK));
		// TR-4 履带甩掉了：光负重轮（没有负重轮的端格 = 端轮）接地
		if (beltOff) return TrackDamage.bareShoe(kind, type, endDy, endDz);
		return TrackPose.shoe(kind, type, endDy, endDz);
	}

	/** TR-5 本格接地外形每个圆的最大压缩（{@link TrackPose#shoeCaps}：画面减震 / 端轮上限 = 物理上限，环带与接地外形同形）。 */
	public double[] shoeCaps() {
		BlockState s = getBlockState();
		if (!(s.getBlock() instanceof TrackBlock)) return null;
		int type = TrackPose.cellType(s.getValue(TrackBlock.FRONT), s.getValue(TrackBlock.BACK));
		boolean skirt = s.hasProperty(TrackBlock.SKIRT) && s.getValue(TrackBlock.SKIRT);
		if (beltOff) return TrackDamage.bareShoeCaps(kind, type, endDy, endDz, skirt);
		return TrackPose.shoeCaps(kind, type, endDy, endDz, skirt);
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

	@Override
	protected double sampleHalfWidth() {
		return TrackPose.sideHalf(kind());
	}

	@Override
	protected WheelGround withShoe(WheelGround g) {
		return g.withShoe(shoe(), shoeCaps());
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.putInt("TrackEndDy", endDy);
		tag.putInt("TrackEndDz", endDz);
		tag.putDouble("TrackHydroTarget", hydroTarget);
		tag.putDouble("TrackHydroNow", hydroNow);
		tag.putByteArray("TrackHydroCh", hydroCh.clone());
		tag.putDouble("TrackBeltHp", beltHp);
		tag.putDouble("TrackRoadHp", roadHp);
		tag.putDouble("TrackEndHp", endHp);
		tag.putBoolean("TrackBeltOff", beltOff);
		if (thrownId != null) tag.putUUID("TrackThrownId", thrownId);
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
		hydroTarget = TrackPose.clampHydro(kind, tag.getDouble("TrackHydroTarget"));
		hydroNow = TrackPose.clampHydro(kind, tag.getDouble("TrackHydroNow"));
		byte[] ch = tag.getByteArray("TrackHydroCh");
		for (int c = 0; c < hydroCh.length; c++) hydroCh[c] = c < ch.length ? (byte) Math.max(-1, Math.min(1, ch[c])) : 0;
		if (!clientPacket) hydroShown = hydroShownPrev = hydroNow;
		beltHp = hp(tag, "TrackBeltHp");
		roadHp = hp(tag, "TrackRoadHp");
		endHp = hp(tag, "TrackEndHp");
		beltOff = tag.getBoolean("TrackBeltOff");
		thrownId = tag.hasUUID("TrackThrownId") ? tag.getUUID("TrackThrownId") : null;
		if (clientPacket) {
			repairDone = tag.getDouble("TrackRepairDone");
			repairNeed = tag.getDouble("TrackRepairNeed");
			repairLast = level == null ? 0 : level.getGameTime();
			gear = tag.getInt("TrackGear");
			shifting = tag.getBoolean("TrackShift");
			engine = tag.getFloat("TrackEngine");
			load = tag.getFloat("TrackLoad");
			double hpNow = beltHp + roadHp + endHp;
			if (seenHp >= 0 && hpNow < seenHp - 1e-6 && level != null && level.isClientSide) {
				com.yourname.radaraddon.client.TrackDriveFx.hit(this);
			}
			seenHp = hpNow;
		}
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
			if (isLeader()) com.yourname.radaraddon.client.TrackDriveFx.tick(this);
		} else {
			stepHydro();
			if (isLeader()) {
				stepRow();
				syncGearbox();
			}
		}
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
			sendData();
		}
	}

	@Override
	protected void addGoggleExtra(List<net.minecraft.network.chat.Component> tooltip) {
		if (beltOff) {
			tooltip.add(net.minecraft.network.chat.Component.literal("    ").append(net.minecraft.network.chat.Component.translatable("radaraddon.track.goggle.off")));
		} else if (damaged()) {
			tooltip.add(net.minecraft.network.chat.Component.literal("    ").append(net.minecraft.network.chat.Component.translatable(
					"radaraddon.track.goggle.damage", (int) Math.round(beltHp), (int) Math.round(roadHp),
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

	/** 本格有没修好的损伤（履带甩掉也算：要接回去）。 */
	public boolean damaged() {
		int type = cellType();
		return beltOff || beltHp < TrackDamage.FULL || roadHp < TrackDamage.FULL || type != TrackPose.MID && endHp < TrackDamage.FULL;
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

	/** 客户端进度条：已修 s、要修 s、上次推进的 gameTime。 */
	public double repairDone() { return repairDone; }
	public double repairNeed() { return repairNeed; }
	public long repairLast() { return repairLast; }

	@Override
	protected int trackFlags() {
		TrackBlockEntity l = leader();
		return TrackDamage.flags(l.rowState, l.rowNoDrive, roadHp);
	}

	/**
	 * 服务端：一发穿甲 / 破甲打在本格的 {@code part} 上，扣 {@code dmg}；{@code at} = 命中点（船坞坐标）。履带已经甩掉时打在履带板位置
	 * 的算打在负重轮上。返回是否扣了。
	 */
	public boolean applyHit(int part, double dmg, Vec3 at, boolean heat) {
		if (!(level instanceof ServerLevel sl) || !(dmg > 0)) return false;
		boolean end = cellType() != TrackPose.MID;
		boolean broke;
		if (part == TrackDamage.END && end) {
			broke = endHp > 0 && endHp <= dmg;
			endHp = Math.max(0.0, endHp - dmg);
		} else if (part == TrackDamage.ROAD || beltOff) {
			broke = roadHp > 0 && roadHp <= dmg;
			roadHp = Math.max(0.0, roadHp - dmg);
		} else {
			broke = beltHp > 0 && beltHp <= dmg;
			beltHp = Math.max(0.0, beltHp - dmg);
		}
		setChanged();
		sendData();
		TrackDamageFx.hit(sl, TrackDamageFx.world(level, worldPosition, at), broke, heat);
		long ship = boundShipId();
		if (ship > 0) VsPhysics.wakeById(ship);
		return true;
	}

	/** 排尾格每 tick：汇总整排（断带 / 甩掉 / 主动轮），断带开出 1.5 m 或诱导轮坏开出 4 m 就把履带甩到地上。 */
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
		if (noDrive != rowReported) {
			rowReported = noDrive;
			TrackRowWatch.report(boundShipId(), worldPosition.asLong(), noDrive);
		}
		double ds = Math.abs(lastSpeedAlong) * HYDRO_TICK;
		brokenMove = state == TrackDamage.BROKEN ? brokenMove + ds : 0.0;
		slackMove = state == TrackDamage.OK && idlerDead ? slackMove + ds : 0.0;
		if (state != rowState) {
			rowState = state;
			setChanged();
			sendData();
		}
		if (brokenMove >= TrackDamage.THROW_AFTER || slackMove >= TrackDamage.SLACK_THROW) throwTrack();
	}

	/**
	 * 把整条履带甩到地上：从车头格接地点起往车尾方向铺一条（环带板数 × 节距长，车已经往前开走一段），每块贴着地形；
	 * 整排每格记"甩掉了"，交给物理换成光负重轮。
	 */
	private void throwTrack() {
		if (!(level instanceof ServerLevel sl)) return;
		int n = rowCells();
		TrackBlockEntity front = n > 1 ? rowCell(0) : this;
		if (front == null) front = this;
		Direction f = getBlockState().getValue(TrackBlock.FACING);
		WheelVec a = front.anchorShip(kind, new WheelVec(f.getStepX(), 0, f.getStepZ()));
		Vec3 startShip = new Vec3(a.x, a.y - kind.travel * (1.0 - kind.sag) - kind.radius, a.z);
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
		int count = Math.max(4, TrackLoop.linkCount(kind, n, front.endDy, front.endDz, endDy, endDz));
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
		brokenMove = slackMove = 0.0;
		setChanged();
		sendData();
		TrackDamageFx.thrown(sl, origin, e.linkPos(count - 1));
		long id = boundShipId();
		if (id > 0) VsPhysics.wakeById(id);
	}

	/**
	 * 服务端：玩家拿扳手对着本格按住（每 4 tick 一次，{@code TrackRepairPacket}）。本格坏了 → 累计到 {@link #REPAIR_SECONDS} 修好本格全部损伤；
	 * 这一排履带甩掉了 → 地上那条要在 {@link #RELAY_RANGE} m 内（车开回去），累计到同样时间接回去、地上那条消失；地上那条找不到了 →
	 * {@link #SPLICE_SECONDS} 现场拼。返回给玩家看的提示键（null = 正常进行中）。人在不在车上、手里是不是扳手、够不够得着由收包处判。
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
		long now = level.getGameTime();
		if (repairLast == Long.MIN_VALUE || now - repairLast > REPAIR_KEEP_TICKS || repairNeed != need) repairDone = 0.0;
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
			lead.setChanged();
		} else {
			beltHp = roadHp = endHp = TrackDamage.FULL;
		}
		setChanged();
		sendData();
		TrackDamageFx.repaired(sl, worldPosition, here);
		long id = boundShipId();
		if (id > 0) VsPhysics.wakeById(id);
		return relay ? "radaraddon.track.repair.relaid" : "radaraddon.track.repair.done";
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
