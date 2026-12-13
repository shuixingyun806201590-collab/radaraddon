package com.yourname.radaraddon.contraption.weapon;

import java.util.ArrayList;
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
    final List<BlockPos> devices = new ArrayList<>();
    final Map<BlockPos, WeaponCell> cells = new HashMap<>();
}

