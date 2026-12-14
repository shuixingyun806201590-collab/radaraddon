package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** 面包战斗座位：右键生成隐形座椅实体并骑乘。 */
public class SeatblockBlock extends Block {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

	public SeatblockBlock() {
		super(BlockBehaviour.Properties.of().sound(SoundType.METAL).strength(1f, 10f)
				.noCollission().noOcclusion().isRedstoneConductor((bs, br, bp) -> false));
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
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
		return box(0, 0, 0, 16, 9, 16);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(FACING);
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
	public InteractionResult use(BlockState blockstate, Level world, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
		if (world.isClientSide() || player == null) {
			return InteractionResult.SUCCESS;
		}
		sit((ServerLevel) world, pos, blockstate, player);
		return InteractionResult.CONSUME;
	}

	private static void sit(ServerLevel world, BlockPos pos, BlockState state, Player player) {
		Vec3 at = Vec3.atBottomCenterOf(pos).add(0, 0.05, 0);
		AABB box = new AABB(at, at).inflate(0.25);
		List<Seat2Entity> existing = world.getEntitiesOfClass(Seat2Entity.class, box, Entity::isAlive);
		Seat2Entity seat;
		if (!existing.isEmpty()) {
			seat = existing.get(0);
		} else {
			seat = MianbaosModernwarfareModEntities.SEAT_2.get().create(world);
			if (seat == null) {
				return;
			}
			seat.moveTo(at.x, at.y, at.z, state.getValue(FACING).toYRot(), 0);
			world.addFreshEntity(seat);
		}
		if (seat.isVehicle()) return;
        if (player.startRiding(seat, true) && player instanceof net.minecraft.server.level.ServerPlayer pilot) {
            com.yourname.radaraddon.testflight.craft.CraftSessions.board(pilot,pos.immutable());
        }
	}
}
