package com.yourname.radaraddon.bread.block;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;

/** One MC block = one charge. No timer, block entity, or separate persistent state. */
public final class SingleUsePanel extends BreadStaticBlock {
    public SingleUsePanel(BreadStaticSpec spec) {
        super(Properties.of().sound(SoundType.METAL).strength(2,10).noOcclusion(), spec);
    }

    /** Also invoked reflectively from external mixins. Keep the signature vanilla-only. */
    public static boolean consume(Level world, BlockPos pos) {
        if (!(world instanceof ServerLevel level) || pos == null || !level.getServer().isSameThread()
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || !level.hasChunkAt(pos)) return false;
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof SingleUsePanel) || !level.removeBlock(pos, false)) return false;
        level.levelEvent(2001, pos, Block.getId(state));
        return true;
    }
}
