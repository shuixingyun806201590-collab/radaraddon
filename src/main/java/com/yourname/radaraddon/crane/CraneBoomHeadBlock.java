package com.yourname.radaraddon.crane;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Crane boom head (PL-011 "吊臂头", user 11-03 reference picture): the block at the very front of a boom - two heavy
 * side plates, a big rope drum between them under a curved hood, a guide sheave under the drum for the hoist rope. It
 * is a cable sheave too: in a structure it links itself to the nearest sheave on a level above (the mast top) like any
 * sheave. Placed facing along the boom (FACING = forward).
 * <p>
 * {@link #HOOK} (BOOM-3): a crane hook sits right below it. Only then is the head a hub of the turret tree (KIND_HOIST,
 * cut face DOWN): the hook and what hangs on it become the next level, hung plumb on the hoist rope. Kept up to date
 * from the block below, so a head without a hook stays a plain block. Must stay a top-level class.
 */
public class CraneBoomHeadBlock extends CraneCableSheaveBlock {

	public static final BooleanProperty HOOK = BooleanProperty.create("hook");

	public CraneBoomHeadBlock() {
		super();
		registerDefaultState(defaultBlockState().setValue(HOOK, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(HOOK);
	}

	/** A boom head with a hook below it: the hoist hub. */
	public static boolean hoists(@Nullable BlockState state) {
		return state != null && state.getBlock() instanceof CraneBoomHeadBlock && state.getValue(HOOK);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		BlockState s = super.getStateForPlacement(ctx);
		if (s == null) {
			return null;
		}
		// on a side face (the boom tip's front, a wall): face away from it, i.e. out along the boom - placing it you look
		// back at the boom, so the look direction turned the head round (same fix as the boom sections)
		Direction clicked = ctx.getClickedFace();
		if (clicked.getAxis().isHorizontal()) {
			s = s.setValue(FACING, clicked);
		}
		return s.setValue(HOOK, CraneHookBlock.isHook(ctx.getLevel().getBlockState(ctx.getClickedPos().below())));
	}

	@Override
	public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos,
			BlockPos neighborPos) {
		if (dir == Direction.DOWN) {
			return state.setValue(HOOK, CraneHookBlock.isHook(neighbor));
		}
		return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable BlockGetter level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable("radaraddon.crane_boom_head.tooltip").withStyle(ChatFormatting.GRAY));
	}
}
