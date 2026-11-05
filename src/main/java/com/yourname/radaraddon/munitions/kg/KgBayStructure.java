package com.yourname.radaraddon.munitions.kg;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Bounded, loaded-chunk-only reservation. Old bays grow only into replaceable space. */
public final class KgBayStructure {
    private KgBayStructure() {}
    public static boolean matches(BlockState part, BlockState core, int index) {
        return part.getBlock() instanceof KgBayPartBlock && part.getValue(KgBayPartBlock.PART) == index
                && part.getValue(KgBayBlock.FACING) == core.getValue(KgBayBlock.FACING);
    }
    public static boolean ensure(Level level, BlockPos pos, BlockState state) {
        if (level.isClientSide() || !com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level)) return false;
        BlockPos[] cells = KgBayBlock.footprint(pos, state.getValue(KgBayBlock.FACING));
        BlockState[] before = new BlockState[cells.length];
        for (int i=1; i<cells.length; i++) {
            if (!level.hasChunkAt(cells[i]) || level.isOutsideBuildHeight(cells[i])
                    || !level.getWorldBorder().isWithinBounds(cells[i])) return false;
            before[i] = level.getBlockState(cells[i]);
            if (!matches(before[i], state, i) && !before[i].canBeReplaced()) return false;
        }
        KgBayBlockEntity owner = level.getBlockEntity(pos) instanceof KgBayBlockEntity be ? be : null;
        if (owner != null) owner.reserving = true;
        try {
        for (int i=1; i<cells.length; i++) {
            if (matches(before[i], state, i)) continue;
            BlockState part = KgBombRegistry.BAY_PART.get().defaultBlockState()
                    .setValue(KgBayBlock.FACING, state.getValue(KgBayBlock.FACING)).setValue(KgBayPartBlock.PART, i);
            if (!level.setBlock(cells[i], part, 3)) {
                for (int j=1; j<i; j++) if (!matches(before[j], state, j) && matches(level.getBlockState(cells[j]), state, j))
                    level.setBlock(cells[j], before[j], 3);
                return false;
            }
        }
        return true;
        } finally {
            if (owner != null) owner.reserving = false;
        }
    }
    public static void removeParts(Level level, BlockPos pos, BlockState state) {
        BlockPos[] cells = KgBayBlock.footprint(pos, state.getValue(KgBayBlock.FACING));
        for (int i=1; i<cells.length; i++) if (level.hasChunkAt(cells[i]) && matches(level.getBlockState(cells[i]), state, i))
            level.removeBlock(cells[i], false);
    }
}
