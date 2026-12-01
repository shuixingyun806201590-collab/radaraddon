package com.yourname.radaraddon.crew;

import net.minecraft.server.level.ServerLevel;
/** Request throttle, bound to the actual world and game clock. */
record CrewFlightWindow(ServerLevel level,long tick) {}
