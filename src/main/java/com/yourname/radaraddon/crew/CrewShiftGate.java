package com.yourname.radaraddon.crew;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * CREW-P3 (card 3.0 Q6, TK-018 #16): in one of our crew seats a Shift tap opens the gun sight, so vanilla's "Shift = get off"
 * waits until Shift has been held {@link CrewGunRules#SHIFT_HOLD_TICKS} (0.6 s). Counted per player at server tick START from
 * the Shift state the vanilla rider-input packet sets; read by MixinPlayerCrewShift on Player.wantsToStopRiding, the only path
 * held back - getting off by code (seat destroyed, ship deleted, death, {@code /radar_crew leave}) never goes through it.
 * Server thread; cleared on logout / stop. Top-level.
 */
public final class CrewShiftGate {
    private CrewShiftGate() {}

    private static final Map<UUID, Integer> HELD = new HashMap<>();

    /** Server tick START: count how long each crew-seat rider has held Shift. */
    public static void tickStart(MinecraftServer server) {
        java.util.Set<UUID> online = new java.util.HashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) online.add(p.getUUID());
        HELD.keySet().retainAll(online);                                   // logged out: forgotten
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.getVehicle() instanceof CrewSeatEntity && p.isShiftKeyDown()) HELD.merge(p.getUUID(), 1, Integer::sum);
            else HELD.remove(p.getUUID());
        }
    }

    /** Hold this rider in the seat against vanilla's Shift dismount (server side only). */
    public static boolean holds(Player p) {
        if (p.level().isClientSide || !p.isAlive()) return false;
        if (!(p.getVehicle() instanceof CrewSeatEntity se) || se.isRemoved()) return false;
        return !CrewGunRules.shiftMayDismount(HELD.getOrDefault(p.getUUID(), 0));
    }

    public static void forget(UUID player) {
        HELD.remove(player);
    }

    public static void clear() {
        HELD.clear();
    }
}
