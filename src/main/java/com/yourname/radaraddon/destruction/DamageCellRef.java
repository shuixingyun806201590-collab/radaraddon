package com.yourname.radaraddon.destruction;

import net.minecraft.core.BlockPos;

/** shipId=0 is terrain; otherwise position is in that ship's storage space. */
public record DamageCellRef(String dimension, long shipId, long position) {
    public BlockPos pos(){return BlockPos.of(position);}

    /**
     * BLAST-3: the record's own hash folded BlockPos.asLong's x/z/y bit fields onto each other (cells differing only in z share a
     * bucket), so a blast's cell and air maps grew tree buckets (HashMap$TreeNode in the salvo profile; A/B 2-8 % less CPU a salvo).
     * Mixed here; equality is the record's, and no result depends on hash order (cells is insertion-ordered, the rest only saved).
     */
    @Override public int hashCode(){
        long h=position*0x9E3779B97F4A7C15L+shipId*0xC2B2AE3D27D4EB4FL;
        h^=h>>>31;h*=0xBF58476D1CE4E5B9L;h^=h>>>29;
        return (int)(h^h>>>32)^dimension.hashCode();
    }
}
