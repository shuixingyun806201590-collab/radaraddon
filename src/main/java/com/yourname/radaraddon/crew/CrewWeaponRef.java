package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** Persistent mount identity in a seat's frame. A legacy provider without an address keeps its opaque family id. */
public record CrewWeaponRef(String family,BlockPos offset,boolean addressed) {
    public CrewWeaponRef {
        if(family.isEmpty() || family.length()>(addressed?128:CrewWeaponPacket.MAX_ID) || !family.matches("[A-Za-z0-9_.$-]+"))
            throw new IllegalArgumentException("Invalid weapon family");
        offset=offset.immutable();
    }
    public static CrewWeaponRef of(CrewWeaponMount mount,CrewWeaponFrame frame) {
        int slash=mount.id().indexOf('/');
        return new CrewWeaponRef(slash<0?mount.id():mount.id().substring(0,slash),frame.relative(mount.position()),slash>=0);
    }
    public String resolve(CrewWeaponFrame frame) { return addressed?CrewWeaponMount.id(family,frame.absolute(offset)):family; }
    public CrewWeaponRef rebase(CrewWeaponFrame from,CrewWeaponFrame to) {
        return addressed?new CrewWeaponRef(family,to.relative(from.absolute(offset)),true):this;
    }
    public CompoundTag save() {
        var tag=new CompoundTag();tag.putString("Family",family);tag.putBoolean("Addressed",addressed);
        tag.putInt("X",offset.getX());tag.putInt("Y",offset.getY());tag.putInt("Z",offset.getZ());return tag;
    }
    public static CrewWeaponRef read(CompoundTag tag) {
        String family=tag.getString("Family");
        if(family.isEmpty() || family.length()>(tag.getBoolean("Addressed")?128:CrewWeaponPacket.MAX_ID) || !family.matches("[A-Za-z0-9_.$-]+")) return null;
        return new CrewWeaponRef(family,new BlockPos(tag.getInt("X"),tag.getInt("Y"),tag.getInt("Z")),tag.getBoolean("Addressed"));
    }
}
