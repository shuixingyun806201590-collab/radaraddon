package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** 角件 / 框架（TK-007 1.1）：无 BE、无格子；算成员（连通桥），不算面板数。 */
public class ConsoleFrameBlock extends Block {

    public ConsoleFrameBlock() {
        super(Properties.of().strength(2.0F, 6.0F).sound(SoundType.METAL));
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        if (!ConsoleBlockRules.mayPlace(ctx, ConsoleNodeKind.FRAME)) return null;
        return defaultBlockState();
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!old.is(state.getBlock())) ConsoleBlockRules.placed(level, pos);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        super.onRemove(state, level, pos, now, moving);
        if (!state.is(now.getBlock())) ConsoleBlockRules.removed(level, pos, null);
    }
}
