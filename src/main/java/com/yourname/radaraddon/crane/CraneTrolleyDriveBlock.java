package com.yourname.radaraddon.crane;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;

/**
 * Trolley / gantry-bridge drive (crane card 2026-10-21). Inside a turret structure it is a linear hub
 * (OrdinanceTelNestOps.KIND_LINEAR): the structure on its ATTACH side becomes the next level and travels along TRAVEL.
 * Placed under a jib it hangs the trolley (ATTACH down); placed on the ground it carries a gantry bridge (ATTACH up).
 * The wrench turns the travel direction.
 */
public class CraneTrolleyDriveBlock extends Block implements IWrenchable {
    public static final DirectionProperty ATTACH = BlockStateProperties.VERTICAL_DIRECTION;
    public static final DirectionProperty TRAVEL = BlockStateProperties.HORIZONTAL_FACING;

    public CraneTrolleyDriveBlock() {
        super(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(2.5F, 12.0F)
                .sound(SoundType.METAL).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(ATTACH, Direction.DOWN).setValue(TRAVEL, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ATTACH, TRAVEL);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction attach = ctx.getClickedFace() == Direction.UP ? Direction.UP : Direction.DOWN;
        return defaultBlockState().setValue(ATTACH, attach).setValue(TRAVEL, ctx.getHorizontalDirection());
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        context.getLevel().setBlock(context.getClickedPos(), state.setValue(TRAVEL, state.getValue(TRAVEL).getClockWise()), 3);
        return InteractionResult.SUCCESS;
    }
}
