package com.yourname.radaraddon.campaign;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * PL-016 test commands (user 11-06: a quick way to test a siege), OP only: {@code /campaign siege test} starts the player's zone's
 * main town (prerequisites skipped, normal start path), {@code status} lists sectors, heads and the director's last orders,
 * {@code take <sector|all>} hands sectors to the players (rewards, banner, the win), {@code end} stops the siege and clears it up.
 * No save keys of its own. Top-level (command registration).
 */
public final class CampaignSiegeCommands {
    private CampaignSiegeCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("siege").requires(s -> s.hasPermission(2))
            .then(Commands.literal("here").executes(c -> say(c.getSource(), CampaignCitySiege.here(c.getSource().getPlayerOrException()))))
            .then(Commands.literal("finish").executes(c -> say(c.getSource(), CampaignCitySiege.settle(c.getSource().getServer().overworld()))))
            .then(Commands.literal("cancel").executes(c -> say(c.getSource(), CampaignCitySiege.end(c.getSource().getServer().overworld()))))
            .then(Commands.literal("test").executes(c -> say(c.getSource(), CampaignCitySiege.test(c.getSource().getServer().overworld(), c.getSource().getPlayerOrException()))))
            .then(Commands.literal("fronts").executes(c -> say(c.getSource(), CampaignFronts.status(c.getSource().getServer().overworld()))))
            .then(Commands.literal("status").executes(c -> say(c.getSource(), CampaignCitySiege.status(c.getSource().getServer().overworld()))))
            .then(Commands.literal("take").then(Commands.argument("sector", StringArgumentType.word())
                .executes(c -> {
                    ServerPlayer p = c.getSource().getPlayer();
                    return say(c.getSource(), CampaignCitySiege.take(c.getSource().getServer().overworld(), p, StringArgumentType.getString(c, "sector")));
                })))
            .then(Commands.literal("end").executes(c -> say(c.getSource(), CampaignCitySiege.end(c.getSource().getServer().overworld()))));
    }

    private static int say(CommandSourceStack s, String text) {
        for (String line : text.split("\n")) s.sendSuccess(() -> Component.literal(line), true);
        return 1;
    }
}
