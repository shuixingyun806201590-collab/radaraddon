package com.yourname.radaraddon.munition.runtime;

import com.yourname.radaraddon.flight.MunitionProfile;
import net.minecraft.nbt.CompoundTag;

/** Spawn/load only. Resolve from a saved assembly snapshot, never from a live world query. */
@FunctionalInterface
public interface MunitionProfileSource {
    MunitionProfileSource FIXED=data->null;
    MunitionProfile resolve(CompoundTag entitySnapshot);
}
