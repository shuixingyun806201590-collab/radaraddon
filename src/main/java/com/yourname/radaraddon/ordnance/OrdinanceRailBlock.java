package com.yourname.radaraddon.ordnance;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * 侧装导轨：贴在弹体侧面，扫描邻接弹轴后走 {@link OrdinanceLaunch#tryFire}。
 */
public class OrdinanceRailBlock extends FaceAttachedHorizontalDirectionalBlock {

	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

	public OrdinanceRailBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.METAL)
				.strength(2.0F, 12.0F)
				.sound(SoundType.METAL)
				.noOcclusion()
				.isRedstoneConductor((s, g, p) -> false)
				.isSuffocating((s, g, p) -> false)
				.isViewBlocking((s, g, p) -> false));
		this.registerDefaultState(this.stateDefinition.any()
				.setValue(FACING, Direction.NORTH)
				.setValue(FACE, AttachFace.WALL)
				.setValue(POWERED, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, FACE, POWERED);
	}

	@Override
	public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return true;
	}

	@Override
	public BlockState updateShape(BlockState state, Direction facing, BlockState facingState,
			LevelAccessor level, BlockPos pos, BlockPos facingPos) {
		return state;
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return railShape(getConnectedDirection(state));
	}

	static VoxelShape railShape(Direction into) {
		return switch (into) {
			case UP -> box(4.0, 0.0, 4.0, 12.0, 4.0, 12.0);
			case DOWN -> box(4.0, 12.0, 4.0, 12.0, 16.0, 12.0);
			case NORTH -> box(4.0, 4.0, 12.0, 12.0, 12.0, 16.0);
			case SOUTH -> box(4.0, 4.0, 0.0, 12.0, 12.0, 4.0);
			case WEST -> box(12.0, 4.0, 4.0, 16.0, 12.0, 12.0);
			case EAST -> box(0.0, 4.0, 4.0, 4.0, 12.0, 12.0);
		};
	}

	@Override
	public boolean canConnectRedstone(BlockState state, BlockGetter world, BlockPos pos, Direction side) {
		return true;
	}

	@Override
	public void neighborChanged(BlockState state, Level world, BlockPos pos, Block neighbor,
			BlockPos fromPos, boolean moving) {
		super.neighborChanged(state, world, pos, neighbor, fromPos, moving);
		if (world.isClientSide() || !(world instanceof ServerLevel sl)) {
			return;
		}
		boolean powered = world.getBestNeighborSignal(pos) > 0;
		boolean was = state.getValue(POWERED);
		if (powered != was) {
			world.setBlock(pos, state.setValue(POWERED, powered), 2);
		}
		if (powered && !was) {
			tryFire(sl, pos);
		}
	}

	@Override
	public InteractionResult use(BlockState state, Level world, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		if (world.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (world instanceof ServerLevel sl && player.getItemInHand(hand).isEmpty()) {
			boolean ok = tryFire(sl, pos);
			player.displayClientMessage(Component.translatable(
					ok ? "block.radaraddon.ordinance_rail.fired" : "block.radaraddon.ordinance_rail.miss"), true);
		}
		return InteractionResult.SUCCESS;
	}

	public static boolean tryFire(ServerLevel level, BlockPos railPos) {
		OrdinanceLayout layout = OrdinanceScan.scanFromRail(level, railPos, level.getBlockState(railPos));
		if (layout == null) {
			return false;
		}
		BlockPos core = layout.corePos();
		return core != null && OrdinanceLaunch.tryFire(level, core);
	}

	@Override
	public void appendHoverText(ItemStack stack, BlockGetter level, List<Component> list, TooltipFlag flag) {
		super.appendHoverText(stack, level, list, flag);
		list.add(Component.translatable("block.radaraddon.ordinance_rail.description_0"));
		list.add(Component.translatable("block.radaraddon.ordinance_rail.description_1"));
	}
}
