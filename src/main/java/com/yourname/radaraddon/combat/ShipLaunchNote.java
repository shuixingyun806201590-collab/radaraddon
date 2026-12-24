package com.yourname.radaraddon.combat;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Separate from insurance ownership. A hit may retain the launcher while its owner is absent. */
record ShipLaunchNote(long ship, long tick, ResourceKey<Level> dimension) {}
