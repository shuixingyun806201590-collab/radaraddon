package com.yourname.radaraddon.contraption.weapon;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;

/** Weak entity map values must not refer back to their key through a contraption or level. */
final class WeaponLayout {
    int identity;
    int size = -1;
    boolean invalid = true;
    boolean indexed;
    boolean panels;
    long motherShipId = Long.MIN_VALUE;
    // Published snapshots stay valid for readers after a rebuild.
    volatile List<BlockPos> devices = List.of();
    final Map<BlockPos, WeaponCell> cells = new HashMap<>();
}

