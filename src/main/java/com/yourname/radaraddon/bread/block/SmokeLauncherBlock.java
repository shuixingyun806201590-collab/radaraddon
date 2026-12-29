package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.bread.block.entity.SmokeLauncherBlockEntity;
import com.yourname.radaraddon.bread.cannon.SmokeLauncherOps;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.turret.TurretRegistry;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class SmokeLauncherBlock extends Block implements EntityBlock {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	public static final IntegerProperty PITCH = IntegerProperty.create("pitch", 0, 2);

	private final SmokeLauncherKind kind;

	public SmokeLauncherBlock(SmokeLauncherKind kind) {
		super(BlockBehaviour.Properties.of().sound(SoundType.METAL).strength(1f, 10f)
				.noOcclusion().dynamicShape().isRedstoneConductor((bs, br, bp) -> false));
		this.kind = kind;
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PITCH, 0)
				.setValue(TurretRegistry.CARRIED, false));
	}

	public SmokeLauncherKind kind() {
		return kind;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter world, List<Component> list, TooltipFlag flag) {
		list.add(Component.translatable("block.radaraddon." + kind.id() + ".description_0"));
		if (kind == SmokeLauncherKind.SANXING) {
			list.add(Component.translatable("block.radaraddon.smokelaunchersanxing.description_1"));
		}
	}

	@Override
	public boolean propagatesSkylightDown(BlockState state, BlockGetter reader, BlockPos pos) {
		return true;
	}

	@Override
	public int getLightBlock(BlockState state, BlockGetter worldIn, BlockPos pos) {
		return 0;
	}

	@Override
	public VoxelShape getVisualShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		return Shapes.empty();
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
		if (TurretFrames.live(world,pos)) return Shapes.empty();
		if (kind == SmokeLauncherKind.SANXING) {
			return switch (state.getValue(FACING)) {
				default -> box(4.5, 0, 0, 11.5, 9.7, 11.7);
				case NORTH -> box(4.5, 0, 4.3, 11.5, 9.7, 16);
				case EAST -> box(0, 0, 4.5, 11.7, 9.7, 11.5);
				case WEST -> box(4.3, 0, 4.5, 16, 9.7, 11.5);
			};
		}
		return switch (state.getValue(FACING)) {
			default -> box(0, 0, 0.8, 16, 11.6, 12.8);
			case NORTH -> box(0, 0, 3.2, 16, 11.6, 15.2);
			case EAST -> box(0.8, 0, 0, 12.8, 11.6, 16);
			case WEST -> box(3.2, 0, 0, 15.2, 11.6, 16);
		};
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(FACING, PITCH, TurretRegistry.CARRIED);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return state.getValue(TurretRegistry.CARRIED) ? RenderShape.INVISIBLE : RenderShape.MODEL;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rot) {
		return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirrorIn) {
		return state.rotate(mirrorIn.getRotation(state.getValue(FACING)));
	}

	@Override
	public boolean canConnectRedstone(BlockState state, BlockGetter world, BlockPos pos, Direction side) {
		return true;
	}

	@Override
	public void neighborChanged(BlockState state, Level world, BlockPos pos, Block neighbor, BlockPos fromPos, boolean moving) {
		super.neighborChanged(state, world, pos, neighbor, fromPos, moving);
		if (!world.isClientSide() && world.getBestNeighborSignal(pos) > 0) {
			SmokeLauncherOps.tryFireWorld(world, pos);
		}
	}

	@Override
	public InteractionResult use(BlockState blockstate, Level world, BlockPos pos, Player entity, InteractionHand hand,
			BlockHitResult hit) {
		SmokeLauncherOps.tryUse(world, pos, entity);
		return InteractionResult.sidedSuccess(world.isClientSide());
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new SmokeLauncherBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() ? null : (lvl, pos, st, be) -> SmokeLauncherOps.tryFireWorld(lvl, pos);
	}

	@Override
	public boolean hasAnalogOutputSignal(BlockState state) {
		return true;
	}

	@Override
	public int getAnalogOutputSignal(BlockState blockState, Level world, BlockPos pos) {
		if (world.getBlockEntity(pos) instanceof SmokeLauncherBlockEntity be) {
			int max = Math.max(1, be.maxAmmo());
			return Math.round(15f * be.getAmmo() / (float) max);
		}
		return 0;
	}

	@Override
	public boolean triggerEvent(BlockState state, Level world, BlockPos pos, int eventID, int eventParam) {
		super.triggerEvent(state, world, pos, eventID, eventParam);
		BlockEntity blockEntity = world.getBlockEntity(pos);
		return blockEntity != null && blockEntity.triggerEvent(eventID, eventParam);
	}
}
