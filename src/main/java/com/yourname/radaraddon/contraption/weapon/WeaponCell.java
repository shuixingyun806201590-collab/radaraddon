package com.yourname.radaraddon.contraption.weapon;

import net.minecraft.nbt.CompoundTag;

/** Per-cell bookkeeping without world/entity references. */
final class WeaponCell {
    boolean dirty = true;
    boolean storageClaimed;
    boolean storageFailed;
    long lastTick = Long.MIN_VALUE;
    long lastSync = Long.MIN_VALUE;
    CompoundTag sent;
}

