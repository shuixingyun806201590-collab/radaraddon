package com.yourname.radaraddon.array;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Passive tiles never enter the antenna index and have no tick work. */
public final class ArrayPanelEntity extends BlockEntity implements ArrayPart {
    private ArrayPose pose=ArrayPose.DEFAULT;
    public ArrayPanelEntity(BlockPos p,BlockState s){super(ArrayContent.PANEL_ENTITY,p,s);}
    public ArrayPose pose(){return pose;}
    public boolean deployed(){return true;}
    public void configure(ArrayPose p,boolean ignored){if(!p.valid())return;pose=p;setChanged();ArrayNetwork.changed(this);}
    @Override protected void saveAdditional(CompoundTag t){super.saveAdditional(t);ArrayData.save(t,pose,true);}
    @Override public void load(CompoundTag t){super.load(t);pose=ArrayData.load(t);}
    @Override public CompoundTag getUpdateTag(){return saveWithoutMetadata();}
    @Override public AABB getRenderBoundingBox(){return new AABB(worldPosition).inflate(4);}
}
