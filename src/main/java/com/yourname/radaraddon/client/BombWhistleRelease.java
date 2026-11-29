package com.yourname.radaraddon.client;

import net.minecraft.world.phys.Vec3;

/** Confirmed mount on the moving carrier, stamped once on receipt of its release. */
record BombWhistleRelease(long ship, Vec3 mount, long tick) {}
