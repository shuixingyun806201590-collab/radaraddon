package com.yourname.radaraddon.eo;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

final class OpticalSectionData {
    private final BlockState[] palette;
    private final long[] data;
    private final int bits, perLong;
    OpticalSectionData(BlockState[] palette, long[] data) {
        this.palette = palette; this.data = data;
        bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(palette.length - 1));
        perLong = 64 / bits;
        if (palette.length > 1 && data.length < (4096 + perLong - 1) / perLong)
            throw new IllegalArgumentException("Incomplete section");
    }
    BlockState get(BlockPos pos) {
        if (palette.length == 1) return palette[0];
        int cell = ((pos.getY() & 15) << 8) | ((pos.getZ() & 15) << 4) | (pos.getX() & 15);
        int index = (int) ((data[cell / perLong] >>> ((cell % perLong) * bits)) & ((1L << bits) - 1));
        return index < palette.length ? palette[index] : null;
    }
}
