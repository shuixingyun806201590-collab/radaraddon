package com.yourname.radaraddon.destruction;

import net.minecraft.core.BlockPos;

/** shipId=0 is terrain; otherwise position is in that ship's storage space. */
public record DamageCellRef(String dimension, long shipId, long position) {
    public BlockPos pos(){return BlockPos.of(position);}
}
