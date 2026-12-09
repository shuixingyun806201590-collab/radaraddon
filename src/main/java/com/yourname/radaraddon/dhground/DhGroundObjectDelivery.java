package com.yourname.radaraddon.dhground;

import net.minecraft.network.Connection;

/** Carries the receiving connection through enqueueWork, so a retired connection cannot install stale geometry. */
public record DhGroundObjectDelivery(DhGroundObjectPacket packet, Connection connection) {}
