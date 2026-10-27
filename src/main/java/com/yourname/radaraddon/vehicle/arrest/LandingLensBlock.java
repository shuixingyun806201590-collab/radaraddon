package com.yourname.radaraddon.vehicle.arrest;

import com.simibubi.create.foundation.block.IBE;
import com.yourname.radaraddon.RadarAddonMod;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 菲涅尔透镜（AG-1 新 ID {@code landing_lens}，"肉丸"）：甲板左舷降落区旁的着舰下滑道指示。顶层类。
 * <p>
 * 10-27 用户"单方块太小看不见" → 多方块：宽 7 格、高 3 格（{@link LensLayout}）——中间底座 + 两格高的透镜灯箱，光心高度两侧各一条
 * 三格长的绿色基准灯臂，灯箱两侧上方红色复飞灯。玩家点的格 = 根格（中间底下，带方块实体），其余部件格同一个方块、状态 {@code part}
 * 不同。放置前检查所有部件格都可替换，否则不放并提示（不清掉别人的方块）。只有根格掉落（掉落表限 {@code part=0}，同原版门的下半）：
 * 拆掉任一格时其余格<b>下一 tick 才</b>自检并拆除，根格这时掉一个透镜——VS / Create 装配逐格搬方块时整组会在同一 tick 搬完，
 * 不会被拆散；爆炸炸掉整组也只掉一个；创造模式拆不掉落；活塞推不动（不留孤立部件）。
 * 薄结构：不遮光、不剔邻面（{@code noOcclusion} + 光照规则显式给出）。
 * <p>
 * FACING = 迎着来机（放置时朝向玩家）。琥珀色光球对绿色基准灯：光球高 = 偏高、低 = 偏低、最下两格红 = 太低；甲板上有阻拦索没就绪
 * （收回 / 换索 / 钩着飞机）时复飞灯闪。光球按"你飞机的尾钩"在透镜坐标里的仰角算（客户端渲染器）。空手右键任一格循环下滑角。
 */
public class LandingLensBlock extends Block implements IBE<LandingLensBlockEntity> {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	public static final IntegerProperty PART = IntegerProperty.create("part", 0, LensLayout.PARTS - 1);
	/** [朝向 2D 下标][部件]：选择 / 碰撞框（{@link LensLayout#SHAPES} 按朝向转）。 */
	private static final VoxelShape[][] SHAPES = buildShapes();

	public LandingLensBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH).setValue(PART, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, PART);
	}

	// ---- 结构几何 ----

	/** 迎面看透镜时的右手方向（朝向 n 的 (n.z, 0, −n.x)）。 */
	static int rightX(Direction f) { return f.getStepZ(); }
	static int rightZ(Direction f) { return -f.getStepX(); }

	/** 部件格位置：根格 + 右 × r + 上 × u。 */
	public static BlockPos partPos(BlockPos root, Direction f, int part) {
		int r = LensLayout.right(part), u = LensLayout.up(part);
		return root.offset(rightX(f) * r, u, rightZ(f) * r);
	}

	/** 本格所在结构的根格。 */
	public static BlockPos rootOf(BlockPos pos, BlockState state) {
		Direction f = state.getValue(FACING);
		int part = state.getValue(PART), r = LensLayout.right(part), u = LensLayout.up(part);
		return pos.offset(-rightX(f) * r, -u, -rightZ(f) * r);
	}

	/** {@code p} 处是不是同一结构的第 {@code part} 格。 */
	private boolean isPart(BlockGetter level, BlockPos p, Direction f, int part) {
		BlockState s = level.getBlockState(p);
		return s.getBlock() == this && s.getValue(FACING) == f && s.getValue(PART) == part;
	}

	// ---- 放置 / 拆除 ----

	@Nullable
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		Direction f = ctx.getHorizontalDirection().getOpposite();
		Level level = ctx.getLevel();
		BlockPos root = ctx.getClickedPos();
		for (int i = 1; i < LensLayout.PARTS; i++) {
			BlockPos p = partPos(root, f, i);
			if (!level.isInWorldBounds(p) || !level.getWorldBorder().isWithinBounds(p) || !level.getBlockState(p).canBeReplaced(ctx)) {
				Player player = ctx.getPlayer();
				if (player != null && !level.isClientSide) {
					player.displayClientMessage(Component.translatable("radaraddon.arrest.lens.no_room"), true);
				}
				return null;
			}
		}
		return defaultBlockState().setValue(FACING, f).setValue(PART, 0);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (level.isClientSide || state.getValue(PART) != 0) return;
		Direction f = state.getValue(FACING);
		for (int i = 1; i < LensLayout.PARTS; i++) level.setBlock(partPos(pos, f, i), state.setValue(PART, i), Block.UPDATE_ALL);
		if (level.getBlockEntity(pos) instanceof LandingLensBlockEntity be) be.markBuilt();
	}

	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
		if (!state.is(newState.getBlock()) && !level.isClientSide) {
			// 其余部件下一 tick 自检（装配搬方块时整组同一 tick 搬完，不会被拆散）
			Direction f = state.getValue(FACING);
			BlockPos root = rootOf(pos, state);
			for (int i = 0; i < LensLayout.PARTS; i++) {
				BlockPos p = partPos(root, f, i);
				if (!p.equals(pos) && level.isLoaded(p) && isPart(level, p, f, i)) level.scheduleTick(p, this, 2);
			}
		}
		IBE.onRemove(state, level, pos, newState);
	}

	@Override
	public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		Direction f = state.getValue(FACING);
		BlockPos root = rootOf(pos, state);
		for (int i = 0; i < LensLayout.PARTS; i++) {
			BlockPos p = partPos(root, f, i);
			if (!level.isLoaded(p)) {
				level.scheduleTick(pos, this, 20);
				return;
			}
			if (!isPart(level, p, f, i)) {
				level.destroyBlock(pos, state.getValue(PART) == 0);   // 结构缺格（被拆）：剩下的跟着拆，只有根格掉落
				return;
			}
		}
	}

	@Override
	public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		// 创造模式拆部件：根格直接拆、不掉落（不然根格下一 tick 自检拆除时会掉一个透镜）
		if (!level.isClientSide && player.isCreative() && state.getValue(PART) != 0) {
			BlockPos root = rootOf(pos, state);
			if (isPart(level, root, state.getValue(FACING), 0)) level.removeBlock(root, false);
		}
		super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public PushReaction getPistonPushReaction(BlockState state) {
		return PushReaction.BLOCK;
	}

	/** 旧版单格透镜（根格之外都没有）补齐部件：只放进空气格；被挡住的格留着，护目镜提示。返回是否已完整。 */
	boolean completeLegacy(Level level, BlockPos root, BlockState rootState) {
		Direction f = rootState.getValue(FACING);
		boolean complete = true;
		for (int i = 1; i < LensLayout.PARTS; i++) {
			BlockPos p = partPos(root, f, i);
			if (!level.isLoaded(p)) return false;
			if (isPart(level, p, f, i)) continue;
			if (level.getBlockState(p).isAir()) level.setBlock(p, rootState.setValue(PART, i), Block.UPDATE_ALL);
			else complete = false;
		}
		return complete;
	}

	/** 缺几格（客户端护目镜用；根格调用）。 */
	int missingParts(BlockGetter level, BlockPos root, Direction f) {
		int n = 0;
		for (int i = 1; i < LensLayout.PARTS; i++) if (!isPart(level, partPos(root, f, i), f, i)) n++;
		return n;
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
		if (level.isClientSide) return InteractionResult.SUCCESS;
		if (level.getBlockEntity(rootOf(pos, state)) instanceof LandingLensBlockEntity be) be.cycleGlide(player);
		return InteractionResult.SUCCESS;
	}

	// ---- 形状 / 光照（薄结构：不遮光、不剔邻面） ----

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return SHAPES[state.getValue(FACING).get2DDataValue()][state.getValue(PART)];
	}

	@Override
	public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
		return Shapes.empty();
	}

	@Override
	public int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
		return 0;
	}

	@Override
	public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
		return true;
	}

	@Override
	public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
		return 1.0f;
	}

	private static VoxelShape[][] buildShapes() {
		VoxelShape[][] out = new VoxelShape[4][LensLayout.PARTS];
		for (int part = 0; part < LensLayout.PARTS; part++) {
			double[] s = LensLayout.SHAPES[part];
			double x0 = s[0], y0 = s[1], z0 = s[2], x1 = s[3], y1 = s[4], z1 = s[5];
			// 方块状态绕 y 转：朝北 (x, z)；朝东 (16 − z, x)；朝南 (16 − x, 16 − z)；朝西 (z, 16 − x)
			out[Direction.NORTH.get2DDataValue()][part] = Block.box(x0, y0, z0, x1, y1, z1);
			out[Direction.EAST.get2DDataValue()][part] = Block.box(16 - z1, y0, x0, 16 - z0, y1, x1);
			out[Direction.SOUTH.get2DDataValue()][part] = Block.box(16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0);
			out[Direction.WEST.get2DDataValue()][part] = Block.box(z0, y0, 16 - x1, z1, y1, 16 - x0);
		}
		return out;
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rot) {
		return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		BlockState s = state.rotate(mirror.getRotation(state.getValue(FACING)));
		// 镜像翻转左右：部件换成对称的那一格
		return mirror == Mirror.NONE ? s : s.setValue(PART, LensLayout.mirrored(s.getValue(PART)));
	}

	/** 只有根格有方块实体（直接 new：本地 Create 构建不走 IBE 默认工厂，见 65d33cff）。 */
	@Override
	@Nullable
	public LandingLensBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return state.getValue(PART) == 0 ? new LandingLensBlockEntity(pos, state) : null;
	}

	@Override
	public Class<LandingLensBlockEntity> getBlockEntityClass() {
		return LandingLensBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends LandingLensBlockEntity> getBlockEntityType() {
		return RadarAddonMod.LANDING_LENS_BE.get();
	}
}
