package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * CREW-P1 r4 review 3: a fallback for players that does not depend on the seat entity still existing. While a player rides a crew
 * seat, their world point is remembered once a second. If a player is later found at a shipyard position that belongs to no ship
 * (the seat entity went out of the world with a deleted ship's chunk and left them there - container real-VS spike 11-17), they
 * are put back at that point and a WARN is logged. Server thread only; cleared on server stop. Top-level.
 */
public final class CrewPlayerRescue {
    private CrewPlayerRescue() {}

    private record Last(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, Vec3 at) {}

    private static final Map<UUID, Last> LAST = new HashMap<>();

    static void tick(MinecraftServer server) {
        if (server.getTickCount() % CrewRules.SEAT_CHECK_INTERVAL != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            ServerLevel level = p.serverLevel();
            if (p.getVehicle() instanceof CrewSeatEntity) {
                Vec3 w = CrewSeats.worldPos(p);
                if (w != null) LAST.put(p.getUUID(), new Last(level.dimension(), w));
                continue;
            }
            Last last = LAST.get(p.getUUID());
            if (last == null) continue;
            boolean stranded = !CrewRules.inWorld(p.getX(), p.getZ()) && VsPhysics.shipAt(level, p.blockPosition()) == null;
            if (!stranded) {
                if (!p.isPassenger()) LAST.remove(p.getUUID());
                continue;
            }
            if (!last.dim().equals(level.dimension())) continue;
            if (p.isPassenger()) p.stopRiding();
            Vec3 snap = CrewSeats.stand(level, last.at().x, last.at().y, last.at().z);
            Vec3 to = snap != null ? snap : last.at();
            p.teleportTo(to.x, to.y, to.z);
            LAST.remove(p.getUUID());
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[CREW] player {} was left in a deleted ship's shipyard: put back at ({}, {}, {})",
                    p.getGameProfile().getName(), Math.round(to.x), Math.round(to.y), Math.round(to.z));
        }
    }

    static void clear() {
        LAST.clear();
    }
}
