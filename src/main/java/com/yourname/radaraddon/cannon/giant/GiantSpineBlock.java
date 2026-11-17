package com.yourname.radaraddon.cannon.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.core.Direction;

/**
 * ROT-2b spine / clamp spine: the centre column in front of the loader, one block per barrel section; a clamp spine adds the
 * clamp disc the barrels of that section pass through. AXIS = the gun axis (from the player's facing). Formed: drawn by the
 * master, spinning with the rotor.
 */
public class GiantSpineBlock extends Block {
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    public static final BooleanProperty FORMED = GiantCasingBlock.FORMED;
    public final boolean clamp;

    public GiantSpineBlock(Properties p, boolean clamp) {
        super(p);
        this.clamp = clamp;
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Z).setValue(FORMED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(AXIS, FORMED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(AXIS, ctx.getHorizontalDirection().getAxis());
    }

    @Override
    public void onRemove(BlockState s, Level level, BlockPos pos, BlockState ns, boolean moving) {
        if (!s.is(ns.getBlock())) GiantForming.removed(level, pos, s, moving);
        super.onRemove(s, level, pos, ns, moving);
    }
}
