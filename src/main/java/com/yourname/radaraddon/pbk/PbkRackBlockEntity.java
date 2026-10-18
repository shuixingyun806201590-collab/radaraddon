package com.yourname.radaraddon.pbk;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.bread.block.entity.GlidebombrackBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
/** Forge persistent data carries the existing coordinate-setter fields. */
public final class PbkRackBlockEntity extends GlidebombrackBlockEntity {
    boolean launching;
    public PbkRackBlockEntity(BlockPos p,BlockState s){super(PbkContent.RACK_BE,p,s);}
}
