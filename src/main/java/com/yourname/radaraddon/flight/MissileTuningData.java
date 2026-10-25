package com.yourname.radaraddon.flight;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** One setting per save/server, shared by dimensions; never a static cross-world global. */
public final class MissileTuningData extends SavedData {
    private MissileFlightScale scale = MissileFlightScale.WORLD_DEFAULT;
    public static MissileTuningData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                MissileTuningData::load, MissileTuningData::new, "radaraddon_missile_tuning");
    }
    public MissileFlightScale scale() { return scale; }
    public void set(MissileFlightScale value) { scale = value; setDirty(); }
    public static MissileTuningData load(CompoundTag tag) {
        MissileTuningData data = new MissileTuningData();
        double speed = tag.getDouble("Speed"), acceleration = tag.getDouble("Acceleration");
        data.scale = new MissileFlightScale(MissileFlightScale.valid(speed) ? speed : MissileFlightScale.WORLD_DEFAULT.speed(),
                MissileFlightScale.valid(acceleration) ? acceleration : MissileFlightScale.WORLD_DEFAULT.acceleration());
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag) {
        tag.putDouble("Speed", scale.speed());
        tag.putDouble("Acceleration", scale.acceleration());
        return tag;
    }
}
