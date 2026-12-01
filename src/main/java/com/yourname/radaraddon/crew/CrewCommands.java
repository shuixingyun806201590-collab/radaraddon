package com.yourname.radaraddon.crew;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.UUID;

/**
 * CREW-P1: {@code /radar_crew status} (your crew: name, state, where, health; plus seat bookkeeping counts) and
 * {@code /radar_crew dismiss all}, {@code /radar_crew forget <uuid>} (code review 2: a roster ghost). Every dimension is looked
 * at (code review 5). Player commands, own crew only. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CrewCommands {
    private CrewCommands() {}

    private static final String[] STATE = {"FOLLOW", "IDLE", "WALK", "CLIMB", "SEATED"};

    @SubscribeEvent
    public static void register(RegisterCommandsEvent e) {
        CommandDispatcher<CommandSourceStack> d = e.getDispatcher();
        d.register(Commands.literal("radar_crew")
                .then(Commands.literal("status").executes(c -> status(c.getSource().getPlayerOrException())))
                .then(Commands.literal("weapons").executes(c -> com.yourname.radaraddon.crew.backend.CrewWeaponsDiag.run(c.getSource().getPlayerOrException())))
                .then(Commands.literal("leave").executes(c -> leave(c.getSource().getPlayerOrException())))
                .then(Commands.literal("dismiss").then(Commands.literal("all").executes(c -> dismissAll(c.getSource().getPlayerOrException()))))
                .then(Commands.literal("forget").then(Commands.argument("crew", UuidArgument.uuid())
                        .executes(c -> forget(c.getSource().getPlayerOrException(), UuidArgument.getUuid(c, "crew"))))));
    }

    /** CREW-P3 (TK-018 #16): get off a crew seat whatever the keys are bound to (Shift held is the usual way). */
    static int leave(ServerPlayer p) {
        if (!(p.getVehicle() instanceof CrewSeatEntity)) {
            p.sendSystemMessage(Component.translatable("crew.radaraddon.leave_not_seated"));
            return 0;
        }
        p.stopRiding();
        CrewSeats.log("%s left a crew seat by command", p.getGameProfile().getName());
        return 1;
    }

    /** Code review 5: crew can be in any dimension; loaded chunks only (getEntity). */
    @Nullable
    static CrewMember find(MinecraftServer server, UUID id) {
        for (ServerLevel l : server.getAllLevels()) if (l.getEntity(id) instanceof CrewMember m) return m;
        return null;
    }

    static int status(ServerPlayer p) {
        CrewRoster r = CrewRoster.get(p.getServer());
        p.sendSystemMessage(Component.literal(String.format(Locale.ROOT, "[crew] %d/%d crew; seats indexed %d, seat entities %d, orders %d, ticker %.1f us",
                r.count(p.getUUID()), CrewRules.MAX_CREW_PER_PLAYER, CrewSeatIndex.size(), CrewSeatTicker.size(), CrewOrders.size(),
                CrewSeatTicker.averageMicros())));
        for (UUID id : r.crewOf(p.getUUID())) {
            CrewMember m = find(p.getServer(), id);
            if (m == null) {
                p.sendSystemMessage(Component.literal("  " + id + ": not loaded (if it died while the roster was not saved: /radar_crew forget " + id + ")"));
                continue;
            }
            int s = CrewOrders.has(id) ? CrewOrders.get(id).state : m.crewState();
            String where = m.getVehicle() instanceof CrewSeatEntity se && se.seatPos() != null ? "seat " + se.seatPos().toShortString() : "";
            p.sendSystemMessage(Component.literal(String.format(Locale.ROOT, "  %s: %s %s hp %.0f (%s)", m.getDisplayName().getString(),
                    STATE[Math.max(0, Math.min(STATE.length - 1, s))], where, m.getHealth(), m.level().dimension().location())));
        }
        return 1;
    }

    /** Loaded ones (any dimension) are removed now; unloaded ones are remembered as dismissed and removed when they load. */
    static int dismissAll(ServerPlayer p) {
        CrewRoster r = CrewRoster.get(p.getServer());
        int n = 0, later = 0;
        for (UUID id : r.crewOf(p.getUUID())) {
            CrewMember m = find(p.getServer(), id);
            if (m != null) {
                CrewRecruit.dismiss(p, m);
                n++;
            } else {
                r.dismiss(p.getUUID(), id);
                later++;
            }
        }
        p.sendSystemMessage(Component.literal("[crew] dismissed " + n + (later > 0 ? ", " + later + " not loaded (removed when they load)" : "")));
        return n + later;
    }

    /** Code review 2: drop one roster entry by UUID (a crew member that died while the roster was not saved). */
    static int forget(ServerPlayer p, UUID id) {
        CrewRoster r = CrewRoster.get(p.getServer());
        if (!r.has(p.getUUID(), id)) {
            p.sendSystemMessage(Component.literal("[crew] " + id + " is not on your roster"));
            return 0;
        }
        CrewMember m = find(p.getServer(), id);
        if (m != null) {
            p.sendSystemMessage(Component.literal("[crew] " + m.getDisplayName().getString() + " is loaded and alive: use the roster to dismiss it"));
            return 0;
        }
        r.dismiss(p.getUUID(), id);
        p.sendSystemMessage(Component.literal("[crew] forgot " + id));
        return 1;
    }
}
