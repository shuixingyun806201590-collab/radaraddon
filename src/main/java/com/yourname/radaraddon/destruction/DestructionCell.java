package com.yourname.radaraddon.destruction;

import java.util.List;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Event snapshot and accumulated dose. No gameplay damage is applied while rays are solved. */
final class DestructionCell {
    final DamageCellRef ref;final BlockState state;final long revision;final double hardness;final List<AABB> shape;final boolean fluid;
    /** Effective blast toughness (hulls scaled); CBC submission converts dose back to original material units.
     * Break line = 10x here. 0 = unknown: no armor shielding, old behaviour. */
    final double toughness;
    double dose;boolean committed,stale,kinetic,suppressSpills;
    /** Holed by a warhead jet: the blast passes through it without attenuation. */
    boolean bored;
    /** Inside the absolute radius: destroyed outright at commit, no CBC damage roll (DestructionMath.absoluteRadius). */
    boolean absolute;
    DestructionCell(DamageCellRef ref,BlockState state,long revision,double hardness,List<AABB> shape,boolean fluid){this(ref,state,revision,hardness,shape,fluid,0);}
    DestructionCell(DamageCellRef ref,BlockState state,long revision,double hardness,List<AABB> shape,boolean fluid,double toughness){this.ref=ref;this.state=state;this.revision=revision;this.hardness=hardness;this.shape=shape;this.fluid=fluid;this.toughness=Double.isFinite(toughness)&&toughness>0?toughness:0;}
}
