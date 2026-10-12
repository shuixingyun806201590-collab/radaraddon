package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.bread.entity.LittlebombEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.LittleBombexplodeProcedure;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Placeable little bomb: redstone drops a projectile; shot/explosion sympathetically detonates.
 * No BE — scanning this block must not create tile entities.
 */
public class LittilebombblockBlock extends Block {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

	public LittilebombblockBlock() {
		super(BlockBehaviour.Properties.of().sound(SoundType.METAL).strength(1f, 10f)
				.noOcclusion().isRedstoneConductor((bs, br, bp) -> false));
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
		return switch (state.getValue(FACING)) {
			default -> box(4.5, 9.5, 1, 11.4, 16, 15.3);
			case NORTH -> box(4.6, 9.5, 0.7, 11.5, 16, 15);
			case EAST -> box(1, 9.5, 4.6, 15.3, 16, 11.5);
			case WEST -> box(0.7, 9.5, 4.5, 15, 16, 11.4);
		};
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return super.getStateForPlacement(context).setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	public BlockState rotate(BlockState state, Rotation rot) {
		return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
	}

	public BlockState mirror(BlockState state, Mirror mirrorIn) {
		return state.rotate(mirrorIn.getRotation(state.getValue(FACING)));
	}

	@Override
	public boolean canConnectRedstone(BlockState state, BlockGetter world, BlockPos pos, Direction side) {
		return true;
	}

	@Override
	public void neighborChanged(BlockState blockstate, Level world, BlockPos pos, Block neighborBlock, BlockPos fromPos, boolean moving) {
		super.neighborChanged(blockstate, world, pos, neighborBlock, fromPos, moving);
		if (world.getBestNeighborSignal(pos) > 0) {
			drop(world, pos);
		}
	}

	@Override
	public void wasExploded(Level world, BlockPos pos, Explosion e) {
		super.wasExploded(world, pos, e);
		LittleBombexplodeProcedure.explodeBlock(world, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
	}

	@Override
	public void onProjectileHit(Level world, BlockState blockstate, BlockHitResult hit, Projectile entity) {
		BlockPos pos = hit.getBlockPos();
		if (!world.isClientSide()) {
			world.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
			LittleBombexplodeProcedure.explodeBlock(world, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
		}
	}

	private static void drop(Level world, BlockPos pos) {
		if (world.isClientSide()) {
			return;
		}
		Direction faceDir = world.getBlockState(pos).getValue(FACING);
		double fromX = pos.getX() + 0.5 + faceDir.getStepX() * 0.6;
		double fromY = pos.getY() - 2 + faceDir.getStepY() * 0.6;
		double fromZ = pos.getZ() + 0.5 + faceDir.getStepZ() * 0.6;
		var sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.metal_pressure_plate.click_off"));
		if (sound != null) {
			world.playSound(null, pos, sound, SoundSource.BLOCKS, 5, 0.6f);
		}
		if (world instanceof ServerLevel sl) {
			Projectile spawned = McreatorArrow.of(new LittlebombEntity(MianbaosModernwarfareModEntities.LITTLEBOMB.get(), sl), 20, 5);
			spawned.setPos(fromX, fromY, fromZ);
			Vec3 face = new Vec3(faceDir.getStepX(), faceDir.getStepY(), faceDir.getStepZ());
			if (face.lengthSqr() < 1.0e-8) {
				face = new Vec3(0.0, -1.0, 0.0);
			} else {
				face = face.normalize();
			}
			RackLaunchSpawn launch = new RackLaunchSpawn(fromX, fromY, fromZ, face.x, face.y, face.z);
			RackVsLaunch.tagBombDrop(spawned, sl, pos, launch);
			sl.addFreshEntity(spawned);
		}
		world.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
	}
}
