package com.yourname.radaraddon.cannon.lance;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * 散热节：HEAT 0 冷 / 1 温（heat_warm 贴图）/ 2 红热（heat_hot）。只在组装后的炮体里由 LanceServer 经
 * {@code AbstractContraptionEntity.setBlock} 换态（Create 自己同步并重建网格，只在换档时发生）。
 * 拆回世界时若还带热度，下一 tick 归零，不留永久红块。
 */
public class LanceRadiatorBlock extends LanceModuleBlock {
    public static final IntegerProperty HEAT = IntegerProperty.create("heat", 0, 2);

    public LanceRadiatorBlock(BlockBehaviour.Properties properties) {
        super(properties, LanceModuleKind.RADIATOR);
        registerDefaultState(defaultBlockState().setValue(HEAT, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(HEAT);
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
        super.onPlace(state, level, pos, oldState, isMoving);
        if (!level.isClientSide && state.getValue(HEAT) > 0) {
            level.scheduleTick(pos, this, 2);
        }
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(HEAT) > 0) {
            level.setBlock(pos, state.setValue(HEAT, 0), Block.UPDATE_CLIENTS);
        }
    }
}
