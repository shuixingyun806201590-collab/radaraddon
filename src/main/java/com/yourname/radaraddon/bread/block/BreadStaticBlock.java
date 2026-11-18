package com.yourname.radaraddon.bread.block;

import java.util.IdentityHashMap;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * BREAD-B1: one class for the 225 shape-only mianbao blocks (armour plates, flags, lamps, scope and periscope
 * shells, camo...). The per-block constants come from {@link BreadStaticSpec}, generated from the decompiled jar
 * into {@code bread.init.BreadStaticBlocks}. Behaviour mirrors the MCreator classes 1:1: same state properties,
 * placement, rotate/mirror, shapes, light and redstone overrides. No block entity, no ticking, no interaction.
 */
public class BreadStaticBlock extends Block {
	public static final DirectionProperty HORIZONTAL_FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final DirectionProperty FACING = BlockStateProperties.FACING;
	public static final EnumProperty<AttachFace> FACE = BlockStateProperties.ATTACH_FACE;

	/** createBlockStateDefinition runs inside Block's constructor, before our fields exist. */
	private static final ThreadLocal<BreadStaticSpec> PENDING = new ThreadLocal<>();

	private final BreadStaticSpec spec;
	private final Map<BlockState, VoxelShape> shapeByState = new IdentityHashMap<>();

	public BreadStaticBlock(Properties properties, BreadStaticSpec spec) {
		super(stash(properties, spec));
		PENDING.remove();
		this.spec = spec;
		BlockState def = this.stateDefinition.any();
		switch (spec.facing) {
			case HORIZONTAL -> def = def.setValue(HORIZONTAL_FACING, Direction.NORTH);
			case DIRECTIONAL -> def = def.setValue(FACING, Direction.NORTH);
			case FACE_ATTACHED -> def = def.setValue(HORIZONTAL_FACING, Direction.NORTH).setValue(FACE, AttachFace.WALL);
			default -> {
			}
		}
		registerDefaultState(def);
		if (spec.hasShapes()) {
			for (BlockState state : this.stateDefinition.getPossibleStates()) {
				VoxelShape shape = spec.shapes().get(shapeKey(state));
				if (shape == null) {
					throw new IllegalStateException("bread static block without shape for " + shapeKey(state));
				}
				shapeByState.put(state, shape);
			}
		}
	}

	private static Properties stash(Properties properties, BreadStaticSpec spec) {
		PENDING.set(spec);
		return properties;
	}

	public BreadStaticSpec spec() {
		return spec;
	}

	/** Shape key of a state, as written by the generator. */
	public String shapeKey(BlockState state) {
		return switch (spec.facing) {
			case HORIZONTAL -> state.getValue(HORIZONTAL_FACING).getSerializedName();
			case DIRECTIONAL -> state.getValue(FACING).getSerializedName();
			case FACE_ATTACHED -> state.getValue(HORIZONTAL_FACING).getSerializedName() + "/" + state.getValue(FACE).getSerializedName();
			default -> "none";
		};
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		BreadStaticSpec s = PENDING.get();
		if (s == null) {
			throw new IllegalStateException("BreadStaticBlock built without spec");
		}
		switch (s.facing) {
			case HORIZONTAL -> builder.add(HORIZONTAL_FACING);
			case DIRECTIONAL -> builder.add(FACING);
			case FACE_ATTACHED -> builder.add(HORIZONTAL_FACING, FACE);
			default -> {
			}
		}
	}

	@Override
	@Nullable
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState state = super.getStateForPlacement(context);
		if (state == null) {
			return null;
		}
		return switch (spec.facing) {
			case HORIZONTAL -> state.setValue(HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
			case DIRECTIONAL -> state.setValue(FACING, context.getNearestLookingDirection().getOpposite());
			case FACE_ATTACHED -> {
				Direction clicked = context.getClickedFace();
				if (clicked.getAxis() == Direction.Axis.Y) {
					yield state.setValue(FACE, clicked.getOpposite() == Direction.UP ? AttachFace.CEILING : AttachFace.FLOOR)
							.setValue(HORIZONTAL_FACING, context.getHorizontalDirection());
				}
				yield state.setValue(FACE, AttachFace.WALL).setValue(HORIZONTAL_FACING, clicked);
			}
			default -> state;
		};
	}

	private DirectionProperty facingProperty() {
		return spec.facing == BreadStaticFacing.DIRECTIONAL ? FACING : HORIZONTAL_FACING;
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rotation) {
		if (spec.facing == BreadStaticFacing.NONE) {
			return super.rotate(state, rotation);
		}
		DirectionProperty p = facingProperty();
		return state.setValue(p, rotation.rotate(state.getValue(p)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		if (spec.facing == BreadStaticFacing.NONE) {
			return super.mirror(state, mirror);
		}
		return state.rotate(mirror.getRotation(state.getValue(facingProperty())));
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		VoxelShape shape = shapeByState.get(state);
		return shape != null ? shape : super.getShape(state, level, pos, context);
	}

	@Override
	public VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return spec.visualEmpty ? Shapes.empty() : super.getVisualShape(state, level, pos, context);
	}

	@Override
	public int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
		return spec.lightBlock >= 0 ? spec.lightBlock : super.getLightBlock(state, level, pos);
	}

	@Override
	public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
		return spec.skylight != null ? spec.skylight : super.propagatesSkylightDown(state, level, pos);
	}

	@Override
	public boolean canConnectRedstone(BlockState state, BlockGetter level, BlockPos pos, @Nullable Direction direction) {
		return spec.redstone != null ? spec.redstone : super.canConnectRedstone(state, level, pos, direction);
	}
}
