package com.yourname.radaraddon.cannon.naval;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** A naval shell that joined its level this tick, checked by NavalFireFxFallback at tick end. Top-level class. */
record NavalFireFxPending(ServerLevel level, Entity shell, long tick) {}
