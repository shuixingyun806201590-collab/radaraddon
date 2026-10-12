package com.yourname.radaraddon.block;

import com.yourname.radaraddon.combat.TorpedoNetOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 鱼雷防护网：薄定向面板，无 BE。耐久在 {@code caught} 方块状态上。
 */
public final class TorpedoNetBlock extends Block implements SimpleWaterloggedBlock {

	public static final DirectionProperty FACING = BlockStateProperties.FACING;
	public static final IntegerProperty CAUGHT = IntegerProperty.create("caught", 0, TorpedoNetOps.MAX_CATCHES - 1);

	/** 贴面薄片，Y 向下伸出两格（模型水平 180 后贴面 + 拦截 3 格）。 */
	private static final VoxelShape NORTH = Block.box(0.0, -32.0, 0.0, 16.0, 16.0, 1.0);
	private static final VoxelShape SOUTH = Block.box(0.0, -32.0, 15.0, 16.0, 16.0, 16.0);
	private static final VoxelShape WEST = Block.box(0.0, -32.0, 0.0, 1.0, 16.0, 16.0);
	private static final VoxelShape EAST = Block.box(15.0, -32.0, 0.0, 16.0, 16.0, 16.0);
	private static final VoxelShape UD = Block.box(0.0, -32.0, 0.0, 16.0, 9.0, 16.0);

	public TorpedoNetBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.WOOL)
				.strength(1.5F, 4.0F)
				.sound(SoundType.CHAIN)
				.noOcclusion()
				.isRedstoneConductor((state, level, pos) -> false)
				.isSuffocating((state, level, pos) -> false)
				.isViewBlocking((state, level, pos) -> false)
				.pushReaction(PushReaction.DESTROY));
		this.registerDefaultState(this.stateDefinition.any()
				.setValue(FACING, Direction.NORTH)
				.setValue(BlockStateProperties.WATERLOGGED, false)
				.setValue(CAUGHT, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, BlockStateProperties.WATERLOGGED, CAUGHT);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		FluidState fluid = context.getLevel().getFluidState(context.getClickedPos());
		return this.defaultBlockState()
				.setValue(FACING, context.getClickedFace())
				.setValue(BlockStateProperties.WATERLOGGED, fluid.getType() == Fluids.WATER)
				.setValue(CAUGHT, 0);
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	public FluidState getFluidState(BlockState state) {
		return state.getValue(BlockStateProperties.WATERLOGGED)
				? Fluids.WATER.getSource(false)
				: super.getFluidState(state);
	}

	@Override
	public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
			LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
		if (state.getValue(BlockStateProperties.WATERLOGGED)) {
			level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
		}
		return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return switch (state.getValue(FACING)) {
			case SOUTH -> SOUTH;
			case WEST -> WEST;
			case EAST -> EAST;
			case UP, DOWN -> UD;
			default -> NORTH;
		};
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		if (context instanceof EntityCollisionContext entityCtx) {
			Entity entity = entityCtx.getEntity();
			if (entity instanceof Player) {
				return Shapes.empty();
			}
		}
		return this.getShape(state, level, pos, context);
	}

	@Override
	public VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return this.getShape(state, level, pos, context);
	}

	@Override
	public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
		return true;
	}

	@Override
	public int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
		return 0;
	}

	@Override
	public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
		if (!level.isClientSide) {
			TorpedoNetOps.tryCatchAt(entity, pos);
		}
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("block.radaraddon.torpedo_net.description_0"));
		tooltip.add(Component.translatable("block.radaraddon.torpedo_net.description_1"));
	}
}
