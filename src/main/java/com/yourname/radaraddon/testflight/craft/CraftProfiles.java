package com.yourname.radaraddon.testflight.craft;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

final class CraftProfiles extends SavedData {
    private final CompoundTag aircraft=new CompoundTag();
    static CraftProfiles get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(t->{
            var data=new CraftProfiles();
            data.aircraft.merge(t.getCompound("aircraft"));
            return data;
        },CraftProfiles::new,"radaraddon_fixed_wing");
    }
    CompoundTag read(long id) { return aircraft.getCompound(Long.toString(id)).copy(); }
    void store(long id,CompoundTag profile) {
        aircraft.put(Long.toString(id),profile.copy());
        setDirty();
    }
    @Override public CompoundTag save(CompoundTag tag) {
        tag.put("aircraft",aircraft);
        return tag;
    }
}
