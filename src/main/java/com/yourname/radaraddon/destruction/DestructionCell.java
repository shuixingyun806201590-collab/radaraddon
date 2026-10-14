package com.yourname.radaraddon.destruction;

import java.util.List;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Event snapshot and accumulated dose. No gameplay damage is applied while rays are solved. */
final class DestructionCell {
    final DamageCellRef ref;final BlockState state;final long revision;final double hardness;final List<AABB> shape;final boolean fluid;
    double dose;boolean committed,stale,kinetic;
    DestructionCell(DamageCellRef ref,BlockState state,long revision,double hardness,List<AABB> shape,boolean fluid){this.ref=ref;this.state=state;this.revision=revision;this.hardness=hardness;this.shape=shape;this.fluid=fluid;}
}
