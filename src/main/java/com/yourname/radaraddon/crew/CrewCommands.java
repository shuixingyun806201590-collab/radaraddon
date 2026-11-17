package com.yourname.radaraddon.crew;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;
import java.util.UUID;

/**
 * CREW-P1: {@code /radar_crew status} (your crew: name, state, where, health; plus seat bookkeeping counts) and
 * {@code /radar_crew dismiss all}. Player commands, own crew only. Top-level.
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
                .then(Commands.literal("dismiss").then(Commands.literal("all").executes(c -> dismissAll(c.getSource().getPlayerOrException())))));
    }

    static int status(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        CrewRoster r = CrewRoster.get(level.getServer());
        p.sendSystemMessage(Component.literal(String.format(Locale.ROOT, "[crew] %d/%d crew; seats indexed %d, seat entities %d, orders %d, ticker %.1f us",
                r.count(p.getUUID()), CrewRules.MAX_CREW_PER_PLAYER, CrewSeatIndex.size(), CrewSeatTicker.size(), CrewOrders.size(),
                CrewSeatTicker.averageMicros())));
        for (UUID id : r.crewOf(p.getUUID())) {
            Entity e = level.getEntity(id);
            if (!(e instanceof CrewMember m)) {
                p.sendSystemMessage(Component.literal("  " + id + ": not loaded here"));
                continue;
            }
            int s = CrewOrders.has(id) ? CrewOrders.get(id).state : m.crewState();
            String where = m.getVehicle() instanceof CrewSeatEntity se && se.seatPos() != null ? "seat " + se.seatPos().toShortString() : "";
            p.sendSystemMessage(Component.literal(String.format(Locale.ROOT, "  %s: %s %s hp %.0f", m.getDisplayName().getString(),
                    STATE[Math.max(0, Math.min(STATE.length - 1, s))], where, m.getHealth())));
        }
        return 1;
    }

    static int dismissAll(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        int n = 0;
        for (UUID id : CrewRoster.get(level.getServer()).crewOf(p.getUUID())) {
            if (level.getEntity(id) instanceof CrewMember m) {
                CrewRecruit.dismiss(p, m);
                n++;
            } else {
                CrewRoster.get(level.getServer()).remove(p.getUUID(), id);
            }
        }
        p.sendSystemMessage(Component.literal("[crew] dismissed " + n));
        return n;
    }
}
