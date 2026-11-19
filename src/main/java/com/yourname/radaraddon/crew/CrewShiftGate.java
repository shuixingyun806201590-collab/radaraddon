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
    /** Ticks each player has ridden a crew seat (for the hook check). */
    private static final Map<UUID, Integer> RIDING = new HashMap<>();
    /** Set by MixinPlayerCrewShift each time vanilla asks a server-side rider (card review 8.2 H2). */
    public static volatile boolean hooked;
    private static boolean warned;
    /** A rider sat this long and the hook never ran: it is not woven. */
    static final int HOOK_CHECK_TICKS = 20;

    /** Server tick START: count how long each crew-seat rider has held Shift. */
    public static void tickStart(MinecraftServer server) {
        java.util.Set<UUID> online = new java.util.HashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) online.add(p.getUUID());
        HELD.keySet().retainAll(online);                                   // logged out: forgotten
        RIDING.keySet().retainAll(online);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            boolean riding = p.getVehicle() instanceof CrewSeatEntity;
            if (riding && p.isShiftKeyDown()) HELD.merge(p.getUUID(), 1, Integer::sum);
            else HELD.remove(p.getUUID());
            if (!riding) {
                RIDING.remove(p.getUUID());
                continue;
            }
            int r = RIDING.merge(p.getUUID(), 1, Integer::sum);
            if (r == HOOK_CHECK_TICKS && !hooked && !warned) {
                warned = true;
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[CREW] the Shift hold hook (MixinPlayerCrewShift) is not woven: in crew seats "
                        + "Shift gets off at once (vanilla); bind the gun sight key to open the sight");
            }
            if (r == HOOK_CHECK_TICKS && !hooked) p.displayClientMessage(net.minecraft.network.chat.Component.translatable("crew.radaraddon.shift_unhooked"), false);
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
        RIDING.remove(player);
    }

    public static void clear() {
        HELD.clear();
        RIDING.clear();
    }
}
