package com.yourname.radaraddon.eo;

import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
import net.minecraft.core.BlockPos;

/** Runtime location, never an authoritative world block at the old assembly anchor. */
record EoWingmanRack(LoyalWingmanEntity wingman,BlockPos local,BlockPos original){}
