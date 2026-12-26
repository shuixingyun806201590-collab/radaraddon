package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.world.phys.Vec3;

/** A second pressure event at the actual point of detonation. */
record BionicSmokePulse(Vec3 at,boolean friendly,long due){}
