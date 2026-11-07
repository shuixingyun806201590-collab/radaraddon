package com.yourname.radaraddon.gps;

import com.yourname.radaraddon.debug.WorldTelemetryId;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;

/** The server archive and GPS login message use the same save-scoped identifier. */
public final class ReplayMapWorldKey {
    private ReplayMapWorldKey() {}

    public static String forServer(MinecraftServer server) {
        return remote(WorldTelemetryId.get(server).id());
    }

    public static String remote(UUID world) {
        return "replayworld_" + world;
    }
}
