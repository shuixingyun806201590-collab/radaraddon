package com.yourname.radaraddon.crew;

import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** Create calls the BE transform after loading its old NBT into the placed, transformed block state. */
public final class CrewArmamentTransform {
    private CrewArmamentTransform() {}
    public static CompoundTag apply(CompoundTag tag,StructureTransform transform,Direction destination) {
        var forward=Direction.byName(tag.getString("Forward"));
        if(!CrewWeaponConfig.readable(tag.getInt("Version")) || forward==null || forward.getAxis().isVertical()) return tag.copy();
        var from=new CrewWeaponFrame(BlockPos.ZERO,forward);
        var to=new CrewWeaponFrame(BlockPos.ZERO,destination);
        var result=CrewWeaponConfig.read(tag).mapRefs(ref->{
            if(!ref.addressed()) return ref;
            var p=from.absolute(ref.offset());
            var v=transform.applyWithoutOffsetUncentered(Vec3.atLowerCornerOf(p));
            var rotated=new BlockPos((int)Math.round(v.x),(int)Math.round(v.y),(int)Math.round(v.z));
            return new CrewWeaponRef(ref.family(),to.relative(rotated),true);
        }).save();
        result.putString("Forward",destination.getName());return result;
    }
}
