package com.yourname.radaraddon.vehicle.arrest;

import com.simibubi.create.foundation.block.IBE;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 菲涅尔透镜（AG-1 新 ID {@code landing_lens}，"肉丸"）：甲板左舷降落区旁的着舰下滑道指示。顶层类。
 * <p>
 * FACING = 迎着来机（放置时朝向玩家：人站在舰尾往前放，透镜就朝舰尾）。琥珀色光球对绿色基准灯：光球高 = 偏高、低 = 偏低、
 * 最下两格红 = 太低；甲板上有阻拦索没就绪（收回 / 换索 / 钩着飞机）时两侧红色复飞灯闪。光球按"你飞机的尾钩"在透镜坐标里的仰角
 * 算（客户端渲染器），所以每个人看到的不一样——真实透镜也是这样。空手右键循环下滑角 3.0 / 3.5 / 4.0°。
 */
public class LandingLensBlock extends Block implements IBE<LandingLensBlockEntity> {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 16, 15);

	public LandingLensBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return SHAPE;
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
		if (!player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
		if (level.isClientSide) return InteractionResult.SUCCESS;
		if (level.getBlockEntity(pos) instanceof LandingLensBlockEntity be) be.cycleGlide(player);
		return InteractionResult.SUCCESS;
	}

	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
		IBE.onRemove(state, level, pos, newState);
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rot) {
		return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	public LandingLensBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new LandingLensBlockEntity(pos, state);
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
