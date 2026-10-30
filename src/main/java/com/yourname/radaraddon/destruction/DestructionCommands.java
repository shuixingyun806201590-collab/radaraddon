package com.yourname.radaraddon.destruction;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * BLAST-6 (OP): {@code /radar_destruction status} the weapon-destruction queue of every dimension (waits by reason, oldest and longest
 * waiting job, counters, chunk leases, living-damage blasts); {@code kick [all]} expires the waiting jobs (or all), which skip what they
 * cannot reach and finish, releasing their leases and F1 holds, without a restart; {@code timeout <seconds>} sets the stall timeout for
 * this session (0 = off). Top-level class.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DestructionCommands {
    private DestructionCommands() {}

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radar_destruction").requires(s -> s.hasPermission(2))
                .then(Commands.literal("status").executes(DestructionCommands::status))
                .then(Commands.literal("kick").executes(c -> kick(c, false))
                        .then(Commands.literal("all").executes(c -> kick(c, true))))
                .then(Commands.literal("timeout")
                        .executes(c -> { reply(c, "stall timeout " + DestructionSchedule.stallTicks() / 20 + "s (0 = off)"); return 1; })
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 3600)).executes(c -> {
                            DestructionSchedule.setStallSeconds(IntegerArgumentType.getInteger(c, "seconds"));
                            reply(c, "stall timeout " + DestructionSchedule.stallTicks() / 20 + "s for this session (0 = off)");
                            return 1;
                        }))));
    }

    private static int status(CommandContext<CommandSourceStack> c) {
        var server = c.getSource().getServer();
        int lines = 0;
        for (ServerLevel level : server.getAllLevels()) {
            if (!VsPhysics.isLiveLevel(level)) continue;
            var service = WeaponDestructionService.get(level);
            long now = level.getGameTime();
            if (service.jobs.isEmpty() && service.submitted == 0) continue;
            reply(c, level.dimension().location() + ": " + service.status(level, now));
            reply(c, "  " + AmmoChunkLeases.report(level) + " rejected=" + AmmoChunkLeases.rejected(level));
            lines++;
        }
        if (lines == 0) reply(c, "no weapon-destruction jobs this session");
        long tick = server.overworld().getGameTime();
        reply(c, "living-damage blasts=" + WeaponEntityBlast.applied + " entitiesHurt=" + WeaponEntityBlast.hurt + " last="
                + (WeaponEntityBlast.lastTick == Long.MIN_VALUE ? "never" : (tick - WeaponEntityBlast.lastTick) / 20 + "s ago")
                + " startCancelled=" + WeaponDestruction.startCancelled);
        return 1;
    }

    private static int kick(CommandContext<CommandSourceStack> c, boolean all) {
        int n = 0;
        for (ServerLevel level : c.getSource().getServer().getAllLevels()) {
            if (!VsPhysics.isLiveLevel(level)) continue;
            n += WeaponDestructionService.get(level).kick(level, all);
        }
        int kicked = n;
        c.getSource().sendSuccess(() -> Component.literal("[radar_destruction] expired " + kicked + " job(s); they skip what they cannot reach and finish within a few ticks"), true);
        return Math.max(1, n);
    }

    private static void reply(CommandContext<CommandSourceStack> c, String text) {
        c.getSource().sendSuccess(() -> Component.literal(text), false);
    }
}
