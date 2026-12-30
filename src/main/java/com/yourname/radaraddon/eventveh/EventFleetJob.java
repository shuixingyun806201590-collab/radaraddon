package com.yourname.radaraddon.eventveh;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

record EventFleetJob(ServerLevel level, String entry, AABB area, long deadline) {}
