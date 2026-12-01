package com.yourname.radaraddon.crew;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** A programmed world coordinate, not a tracked entity or a live radar observation. */
public record CrewRackCoordinate(String dimension,Vec3 point) {
    public CrewRackCoordinate {
        if(ResourceLocation.tryParse(dimension)==null || !CrewWeaponTarget.valid(point)) throw new IllegalArgumentException("Invalid rack coordinate");
    }
    public CompoundTag save() {
        var tag=new CompoundTag();tag.putString("Dimension",dimension);
        tag.putDouble("X",point.x);tag.putDouble("Y",point.y);tag.putDouble("Z",point.z);return tag;
    }
    public static CrewRackCoordinate read(CompoundTag tag) {
        if(!tag.contains("X",99) || !tag.contains("Y",99) || !tag.contains("Z",99)) return null;
        String dimension=tag.getString("Dimension");var point=new Vec3(tag.getDouble("X"),tag.getDouble("Y"),tag.getDouble("Z"));
        return ResourceLocation.tryParse(dimension)!=null && CrewWeaponTarget.valid(point)?new CrewRackCoordinate(dimension,point):null;
    }
}
