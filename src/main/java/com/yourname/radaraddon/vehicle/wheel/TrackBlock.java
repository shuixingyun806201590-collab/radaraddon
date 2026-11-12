package com.yourname.radaraddon.vehicle.wheel;

import com.simibubi.create.content.kinetics.base.KineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * TR-1 履带（新 ID：{@code track_light} / {@code track_heavy}）。顶层类。
 * <p>
 * 模块式：一格一个带减震的负重轮；沿车身侧面朝同一车头（{@code facing}）、同一侧（{@code side}）排成一排就连成一条履带，
 * {@code front} / {@code back} = 前 / 后一格是不是同种、同朝向、同侧的履带（端格画诱导轮 / 主动轮）。
 * 转轴水平、垂直于车头，只有内侧面接 Create 传动杆；转速沿排传给相连的格（见 {@link TrackBlockEntity}），一根轴带整条履带。
 * 转向只靠两侧转速差（履带轮不转向）。红石：内侧面 = 刹车，顶面 = 本格液气升高（TR-6 E，{@link TrackHydro}）。空手潜行右键顶面以外的面 = 调加速度。
 * 扳手右键点侧面 = 换边，点顶 / 底面 = 转 90°。
 * TR-2：扳手左键调端轮 / 换外形 / 拆装侧裙（{@link TrackAdjust}）；{@code skirt} = 这一格画侧裙和挡泥板（整排一起切）。
 * IL-1（新 ID {@code track_heavy_interleave}，用户 11-02「新增履带方块，属于重型履带类型」）：种类 = {@link WheelKind#TRACK_HEAVY}（物理、
 * 损伤、调校全同重型），只是负重轮画成交错的两只单片轮（{@link #interleave}，{@link TrackBones}）；只跟同种方块连成一排（{@link #rowNeighbours}）。
 * CH-1（新 ID {@code track_light_christie} / {@code track_heavy_christie}，用户 11-02「做一下克里斯蒂悬挂，特点是履带断了还能跑」）：种类同轻 / 重型，
 * 履带断了 / 甩掉后负重轮直接驱动（{@link #christie}）；样式见 {@link TrackStyle}。
 * VB-1（新 ID {@code track_heavy_vvss_big}，{@link TrackStyle#VVSS_BIG}）：大号谢尔曼 VVSS，物理同 VVSS。
 * IB-1（新 ID {@code track_heavy_interleave_big}，{@link TrackIbBlock}）：大号交错负重轮，方块状态 layers 1–4。
 * VV-1（新 ID {@code track_heavy_vvss}，用户 11-10「做一个谢尔曼 VVSS 那种悬挂」）：种类 = 重型，整排强制平衡肘、画成谢尔曼大支架 + 竖弹簧（{@link #vvss}），默认不装侧裙。
 */
public class TrackBlock extends KineticBlock implements IBE<TrackBlockEntity> {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	public static final BooleanProperty FRONT = BooleanProperty.create("front");
	public static final BooleanProperty BACK = BooleanProperty.create("back");
	public static final BooleanProperty SKIRT = BooleanProperty.create("skirt");
	private final WheelKind kind;
	private final TrackStyle style;

	public TrackBlock(Properties properties, WheelKind kind) {
		this(properties, kind, TrackStyle.STANDARD);
	}

	public TrackBlock(Properties properties, WheelKind kind, TrackStyle style) {
		super(properties);
		this.kind = kind;
		this.style = style == null ? TrackStyle.STANDARD : style;
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(CarTireBlock.SIDE, TireSide.RIGHT)
				.setValue(FRONT, false).setValue(BACK, false).setValue(SKIRT, !noSkirt()));  // VV-1 谢尔曼（含 VB-1 大号）/ IB-1 默认不装侧裙
	}

	public WheelKind kind() {
		return kind;
	}

	public TrackStyle style() {
		return style;
	}

	/** IL-1 交错负重轮（只画面不同：{@code TrackRenderer} 交给 {@link TrackBones} / {@link TrackLoop}）。 */
	public boolean interleave() {
		return style == TrackStyle.INTERLEAVE;
	}

	/** CH-1 克里斯蒂悬挂：履带断了 / 甩掉后负重轮直接驱动（{@link TrackDamage#flags(int, boolean, double, boolean, boolean)}）+ 大胶胎负重轮画法。 */
	public boolean christie() {
		return style == TrackStyle.CHRISTIE;
	}

	/** VV-1 谢尔曼 VVSS：整排强制平衡肘（{@link TrackBlockEntity#rowBogie}）+ 大支架 / 竖弹簧画法（{@link TrackPose#vvss}）。 */
	public boolean vvss() {
		return style == TrackStyle.VVSS || style == TrackStyle.VVSS_BIG;
	}

	/** VB-1 大号谢尔曼 VVSS（物理同 {@link #vvss}，画面一组跨 4 格、自带下移 {@link TrackPose#VVB_DROP}）。 */
	public boolean vvssBig() {
		return style == TrackStyle.VVSS_BIG;
	}

	/** IB-1 大号交错负重轮（{@link TrackIbBlock}：方块状态 layers）。 */
	public boolean ibig() {
		return style == TrackStyle.INTERLEAVE_BIG;
	}

	/** 没有安装板 / 侧裙（skirt 恒 false，扳手不拆装）：VV-1 谢尔曼 VVSS（含 VB-1 大号）、IB-1 大号交错（用户「大号的轮都不要内侧的板子」）。 */
	public boolean noSkirt() {
		return vvss() || ibig();
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, CarTireBlock.SIDE, FRONT, BACK, SKIRT);
	}

	/** 两格是同一条履带上前后相邻的两格：同种方块、同车头、同侧，相对位置正好沿车头前 / 后一格。 */
	public static boolean rowNeighbours(BlockState a, BlockState b, BlockPos diff) {
		if (!(a.getBlock() instanceof TrackBlock) || a.getBlock() != b.getBlock()) return false;
		Direction f = a.getValue(FACING);
		if (b.getValue(FACING) != f || b.getValue(CarTireBlock.SIDE) != a.getValue(CarTireBlock.SIDE)) return false;
		return diff.equals(BlockPos.ZERO.relative(f)) || diff.equals(BlockPos.ZERO.relative(f.getOpposite()));
	}

	private static BlockState withLinks(BlockState state, LevelReader level, BlockPos pos) {
		Direction f = state.getValue(FACING);
		BlockPos front = pos.relative(f), back = pos.relative(f.getOpposite());
		return state.setValue(FRONT, rowNeighbours(state, level.getBlockState(front), front.subtract(pos)))
				.setValue(BACK, rowNeighbours(state, level.getBlockState(back), back.subtract(pos)));
	}

	/**
	 * 点在一格履带的前 / 后面上 → 接着那条排（同车头、同侧）；否则同汽车轮胎：车头 = 玩家面朝方向，点在与车头垂直的侧面上 →
	 * 履带朝外，其他情况看点中位置在中心线左边还是右边。
	 */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		Direction face = ctx.getClickedFace();
		BlockPos against = ctx.getClickedPos().relative(face.getOpposite());
		BlockState other = ctx.getLevel().getBlockState(against);
		Direction facing = ctx.getHorizontalDirection();
		TireSide side;
		if (other.getBlock() == this && face.getAxis() == other.getValue(FACING).getAxis()) {
			facing = other.getValue(FACING);
			side = other.getValue(CarTireBlock.SIDE);
		} else if (face.getAxis().isHorizontal() && face.getAxis() != facing.getAxis()) {
			side = face == facing.getClockWise() ? TireSide.RIGHT : TireSide.LEFT;
		} else {
			Direction right = facing.getClockWise();
			Vec3 hit = ctx.getClickLocation();
			BlockPos pos = ctx.getClickedPos();
			double lateral = (hit.x - pos.getX() - 0.5) * right.getStepX() + (hit.z - pos.getZ() - 0.5) * right.getStepZ();
			side = lateral >= 0 ? TireSide.RIGHT : TireSide.LEFT;
		}
		BlockState state = withLinks(defaultBlockState().setValue(FACING, facing).setValue(CarTireBlock.SIDE, side), ctx.getLevel(), ctx.getClickedPos());
		// 接到已有的一排上：侧裙跟着那一排（整排一起拆装）
		BlockPos pos = ctx.getClickedPos();
		for (Direction d : new Direction[]{facing, facing.getOpposite()}) {
			BlockState n = ctx.getLevel().getBlockState(pos.relative(d));
			if (rowNeighbours(state, n, pos.relative(d).subtract(pos))) return state.setValue(SKIRT, n.getValue(SKIRT));
		}
		return state;
	}

	@Override
	public BlockState updateShape(BlockState state, Direction dir, BlockState neighbour, LevelAccessor level, BlockPos pos,
			BlockPos neighbourPos) {
		Direction f = state.getValue(FACING);
		if (dir == f) return state.setValue(FRONT, rowNeighbours(state, neighbour, neighbourPos.subtract(pos)));
		if (dir == f.getOpposite()) return state.setValue(BACK, rowNeighbours(state, neighbour, neighbourPos.subtract(pos)));
		return state;
	}

	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		return face == CarTireBlock.inboard(state);
	}

	@Override
	public Direction.Axis getRotationAxis(BlockState state) {
		return state.getValue(FACING).getClockWise().getAxis();
	}

	/** 扳手：点顶 / 底面 = 整套转 90°（换车头），点侧面 = 换边；前后连接由 Create 扳手随后按邻居重算（updateShape）。 */
	@Override
	public BlockState getRotatedBlockState(BlockState state, Direction targetedFace) {
		if (targetedFace.getAxis() == Direction.Axis.Y) return state.setValue(FACING, state.getValue(FACING).getClockWise());
		return state.setValue(CarTireBlock.SIDE, state.getValue(CarTireBlock.SIDE).opposite());
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rot) {
		return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
	}

	/** 镜像改变左右手性：车头按镜像翻、换边；前 / 后连接相对车头，不变。 */
	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		if (mirror == Mirror.NONE) return state;
		return state.setValue(FACING, mirror.mirror(state.getValue(FACING)))
				.setValue(CarTireBlock.SIDE, state.getValue(CarTireBlock.SIDE).opposite());
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
		// TR-6 E 不弹界面：空手右键 = 动作栏看本格悬挂，空手潜行右键顶面 = 液气行程 +25%（TrackHydroClicks）；空手潜行点其他面仍是循环加速度档
		InteractionResult r = TrackHydroClicks.use(level, pos, player, hand, hit);
		return r != InteractionResult.PASS ? r : WheelBlockUse.cycleAccel(level, pos, player, hand, hit);
	}

	@Override
	public TrackBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new TrackBlockEntity(pos, state);
	}

	@Override
	public Class<TrackBlockEntity> getBlockEntityClass() {
		return TrackBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends TrackBlockEntity> getBlockEntityType() {
		return RadarAddonMod.TRACK_BE.get();
	}
}
