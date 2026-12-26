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
                        .then(testCommand(SquadTemplate.MOTORIZED))
                        .then(testCommand(SquadTemplate.MECHANIZED))
                        .then(testCommand(SquadTemplate.INFANTRY))
                        .then(testCommand(SquadTemplate.ANTI_AIR))
                        .then(testCommand(SquadTemplate.ANTI_TANK))
                        .then(testCommand(SquadTemplate.MARKSMAN))
                        .then(testCommand(SquadTemplate.BREACH))
                        .then(testCommand(SquadTemplate.DISTANCE))
                        .then(testCommand(SquadTemplate.TOW))
                        .then(testCommand(SquadTemplate.HEAVY))
                        .then(testCommand(SquadTemplate.SPIDER_HERDER))
                        .then(testCommand(SquadTemplate.ASH_FOG_WALKER))
                        .then(Commands.literal("soldiers")
                                .executes(c -> run(c.getSource(), 4))
                                .then(Commands.argument("n", IntegerArgumentType.integer(1, SoldierSquads.MAX))
                                        .executes(c -> run(c.getSource(), IntegerArgumentType.getInteger(c, "n")))))));
        // Only unrestricted spawning requires OP. Orders affect the caller’s own squad.
        e.getDispatcher().register(Commands.literal("campaign")
                .then(Commands.literal("squad")
                        .then(Commands.literal("land").executes(c -> {
                            var src=c.getSource();
                            String msg=com.yourname.radaraddon.campaign.CampaignCitySiege.land(src.getPlayerOrException());
                            if(msg.startsWith("§c")){src.sendFailure(Component.literal(msg));return 0;}
                            src.sendSuccess(()->Component.literal(msg),false);return 1;
                        }))
                        .then(Commands.literal("spawn").requires(s -> s.hasPermission(2))
                                .executes(c -> reply(c.getSource(), FriendGroup.spawn(c.getSource().getPlayerOrException(), 5)))
                                .then(Commands.literal("type").then(Commands.argument("team", com.mojang.brigadier.arguments.StringArgumentType.word())
                                    .suggests((ctx,b)->{for(int i=0;i<8;i++)b.suggest(SquadTemplate.common(i).command);return b.buildFuture();})
                                    .executes(ctx->{
                                        String key=ctx.getArgument("team",String.class);
                                        for(int i=0;i<8;i++){
                                            var t=SquadTemplate.common(i);
                                            if(key.equals(t.command))return reply(ctx.getSource(),FriendGroup.spawn(ctx.getSource().getPlayerOrException(),t.roster(0).length,null,t));
                                        }
                                        return 0;
                                    })))
                                .then(Commands.argument("n", IntegerArgumentType.integer(1, FriendGroup.PER_OWNER))
                                        .executes(c -> reply(c.getSource(), FriendGroup.spawn(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "n"))))))
                        .then(Commands.literal("withdraw").executes(c -> {
                            var src = c.getSource();
                            int n = FriendGroup.order(src.getPlayerOrException(), "withdraw");
                            src.sendSuccess(() -> Component.literal("已命令 " + n + " 名步兵撤回集合"),false);
                            return n;
                        }))
                        .then(Commands.literal("auto").executes(c -> order(c.getSource(), "auto")))
                        .then(Commands.literal("hold").executes(c -> order(c.getSource(), "hold")))
                        .then(Commands.literal("follow").executes(c -> order(c.getSource(), "follow")))
                        .then(Commands.literal("dismiss").executes(c -> order(c.getSource(), "dismiss")))
                        .then(Commands.literal("attack").executes(c -> reply(c.getSource(), FriendGroup.attack(c.getSource().getPlayerOrException()))))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> testCommand(SquadTemplate template) {
        return Commands.literal(template.command)
                .executes(c -> testSquad(c.getSource(), template, "spawn"))
                .then(Commands.literal("status").executes(c -> testSquad(c.getSource(), template, "status")))
                .then(Commands.literal("clear").executes(c -> testSquad(c.getSource(), template, "clear")));
    }

    private static int testSquad(CommandSourceStack src, SquadTemplate template, String action) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        String message = SiegeInfantry.squadTest(src.getPlayerOrException(), action, template);
        if (message.startsWith("§c")) {
            src.sendFailure(Component.literal(message));
            return 0;
        }
        src.sendSuccess(() -> Component.literal(message), true);
        return 1;
    }

    private static int reply(CommandSourceStack src, FriendReply r) {
        src.sendSuccess(() -> Component.translatable(r.key(), r.args()), true);
        return 1;
    }

    private static int order(CommandSourceStack src, String what) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        int n = FriendGroup.order(src.getPlayerOrException(), what);
        if (what.equals("auto")) src.sendSuccess(() -> Component.literal(n + " 名步兵恢复自主攻守"), true);
        else src.sendSuccess(() -> Component.translatable("radaraddon.soldier.squad." + what, n), true);
        return 1;
    }

    private static int run(CommandSourceStack src, int n) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        String said = SiegeInfantry.testSquad(src.getPlayerOrException(), n);
        src.sendSuccess(() -> Component.literal(said), true);
        return 1;
    }
}
