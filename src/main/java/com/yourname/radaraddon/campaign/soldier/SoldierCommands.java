package com.yourname.radaraddon.campaign.soldier;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * PL-016 S8 test command (OP 2): {@code /campaign siege soldiers [n]} spawns a squad of n (1-6, default 4) a few blocks in front
 * of the player for the besieged town the player stands in (else any besieged town), under the town's cap of 24. Registered here
 * and merged by Brigadier under the siege session's {@code /campaign siege} node (its file is not edited). Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class SoldierCommands {
    private SoldierCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("campaign")
                .then(Commands.literal("siege").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("soldiers")
                                .executes(c -> run(c.getSource(), 4))
                                .then(Commands.argument("n", IntegerArgumentType.integer(1, SoldierSquads.MAX))
                                        .executes(c -> run(c.getSource(), IntegerArgumentType.getInteger(c, "n")))))));
    }

    private static int run(CommandSourceStack src, int n) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        String said = SiegeInfantry.testSquad(src.getPlayerOrException(), n);
        src.sendSuccess(() -> Component.literal(said), true);
        return 1;
    }
}
