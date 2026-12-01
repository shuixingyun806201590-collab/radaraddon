package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Seat-relative, block-grid coordinates; moving/rotating a vehicle never serializes a runtime ship id. */
public record CrewWeaponFrame(BlockPos origin,Direction forward) {
    public CrewWeaponFrame {
        origin=origin.immutable();
        if(forward.getAxis().isVertical()) throw new IllegalArgumentException("Crew seat frame must be horizontal");
    }
    public BlockPos relative(BlockPos position) {
        var d=position.subtract(origin);var right=forward.getClockWise();
        return new BlockPos(d.getX()*right.getStepX()+d.getZ()*right.getStepZ(),d.getY(),d.getX()*forward.getStepX()+d.getZ()*forward.getStepZ());
    }
    public BlockPos absolute(BlockPos offset) {
        var right=forward.getClockWise();
        return origin.offset(offset.getX()*right.getStepX()+offset.getZ()*forward.getStepX(),offset.getY(),offset.getX()*right.getStepZ()+offset.getZ()*forward.getStepZ());
    }
}
