package com.yourname.radaraddon.crew;

import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;

/** One page entry; the client never receives a live backend or chooses an arbitrary block address. */
public record CrewWeaponOption(String id, Component name, BlockPos offset, boolean active, boolean grouped) {}
