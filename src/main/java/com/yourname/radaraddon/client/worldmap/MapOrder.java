package com.yourname.radaraddon.client.worldmap;

import net.minecraft.core.BlockPos;

/** Snapshot the recipients at click time, before the player switches selection. */
record MapOrder(String action, BlockPos point, String keys) {}
