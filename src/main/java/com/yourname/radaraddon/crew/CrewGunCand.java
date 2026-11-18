package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** CREW-P3: a player in one of a ship's crew seats this tick (tick data of {@link CrewGun}). Top-level. */
record CrewGunCand(ServerPlayer player, ServerLevel level, Object ship, BlockPos seat, int role, long since) {}
