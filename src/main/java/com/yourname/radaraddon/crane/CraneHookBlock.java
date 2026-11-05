package com.yourname.radaraddon.crane;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Crane hook (吊钩, BOOM-3, user 11-03: "加起升钢索和吊钩"). Placed right below a boom head: when the turret assembles,
 * the hook and whatever is glued under it become the next level of the tree, hung plumb on the hoist rope (raised /
 * lowered from the operator seat). A striped sheave block with a J hook under it. FACING only turns the model. No block
 * entity.
 * Must stay a top-level class.
 */
public class CraneHookBlock extends Block {

	public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
	/** Sheave block (cheeks, crosshead, crossbar: x 4..12, y 7..15, z 4..12) over the J hook (x 7..9, y 1..7, z 4..9). */
	private static final VoxelShape SHAPE = Shapes.or(Block.box(4, 7, 4, 12, 15, 12), Block.box(7, 1, 4, 9, 7, 9));

	public CraneHookBlock() {
		super(BlockBehaviour.Properties.of()
				.mapColor(MapColor.COLOR_YELLOW)
				.strength(2.5F, 10.0F)
				.sound(SoundType.METAL)
				.noOcclusion());
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	public static boolean isHook(@Nullable BlockState state) {
		return state != null && state.getBlock() instanceof CraneHookBlock;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return SHAPE;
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
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("radaraddon.crane_hook.tooltip").withStyle(ChatFormatting.GRAY));
	}
}
