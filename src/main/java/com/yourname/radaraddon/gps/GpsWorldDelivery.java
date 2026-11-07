package com.yourname.radaraddon.gps;

import net.minecraft.network.Connection;
import java.util.UUID;

/** Capture the receiving connection before enqueueing the hello on the client thread. */
public record GpsWorldDelivery(Connection source, UUID worldId) {}
