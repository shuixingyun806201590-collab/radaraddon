package com.yourname.radaraddon.limb;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * LIMB-3 R3e (user 11-17 「那就尝试额外做一个关节方块」): a 1x1 hinge that pitches up to {@link LimbKinematics#PITCH_WIDE}
 * (the others ±PITCH_MAX): a three-link leg with one as its last joint can fold its foot link back under the body - the
 * arched leg of the user's reference picture (LimbLeg#arch). R3h (user 11-18): one way only, 0..130 ({@link #BEND}): placed
 * against the upper half of a face (or under a block) it bends up, else down - a leg's ankle folds down; the Create wrench
 * turns it over. Same shape as the 1x1 hinge (its own model: LIMB-4). Top-level class.
 */
public class LimbWideJointBlock extends LimbJointBlock implements IWrenchable {
	/** R3h: which way it bends (LimbKinematics#WIDE_DOWN / #WIDE_UP on its hinge row). */
	public static final EnumProperty<LimbBend> BEND = EnumProperty.create("bend", LimbBend.class);

	public LimbWideJointBlock() {
		registerDefaultState(defaultBlockState().setValue(BEND, LimbBend.DOWN));
	}

	@Override
	public boolean wide() {
		return true;
	}

	@Override
	public int wideCode(BlockState state) {
		return state.hasProperty(BEND) && state.getValue(BEND) == LimbBend.UP ? LimbKinematics.WIDE_UP : LimbKinematics.WIDE_DOWN;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(BEND);
	}

	@Override
	@Nullable
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		BlockState s = super.getStateForPlacement(ctx);
		if (s == null) {
			return null;
		}
		Direction d = ctx.getClickedFace();
		boolean up = d == Direction.DOWN || d != Direction.UP && ctx.getClickLocation().y - ctx.getClickedPos().getY() > 0.5;
		return s.setValue(BEND, up ? LimbBend.UP : LimbBend.DOWN);
	}

	/** R3h: the wrench turns it over (up / down); sneaking picks it up as any wrenchable block. */
	@Override
	public InteractionResult onWrenched(BlockState state, UseOnContext context) {
		Level level = context.getLevel();
		if (!level.isClientSide()) {
			level.setBlock(context.getClickedPos(), state.setValue(BEND, state.getValue(BEND) == LimbBend.UP ? LimbBend.DOWN : LimbBend.UP), 3);
		}
		return InteractionResult.SUCCESS;
	}
}
