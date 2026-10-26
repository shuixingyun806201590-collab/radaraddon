package com.yourname.radaraddon.observer;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Server note taken when a followable munition first appears while someone is observing. launcherShipId 0 = unknown. */
record ObserverLaunch(ResourceKey<Level> dimension, long launcherShipId) {}
