package com.yourname.radaraddon.bench;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

public final class BenchCommands {
    private BenchCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("radar_bench").requires(s -> s.hasPermission(2))
                .then(Commands.literal("run")
                        .executes(c -> run(c.getSource(), "s1_2v2_fighter"))
                        .then(Commands.argument("scenario", StringArgumentType.word())
                                .executes(c -> run(c.getSource(), StringArgumentType.getString(c, "scenario")))
                                // W3 验收 3 用的 run <scenario> [rounds] [seedBase]
                                .then(Commands.argument("rounds", IntegerArgumentType.integer(1, 1000))
                                        .executes(c -> run(c.getSource(), StringArgumentType.getString(c, "scenario"),
                                                IntegerArgumentType.getInteger(c, "rounds"), null))
                                        .then(Commands.argument("seedBase", LongArgumentType.longArg())
                                                .executes(c -> run(c.getSource(),
                                                        StringArgumentType.getString(c, "scenario"),
                                                        IntegerArgumentType.getInteger(c, "rounds"),
                                                        LongArgumentType.getLong(c, "seedBase")))))))
                .then(Commands.literal("probe").executes(c -> probe(c.getSource())))
                .then(Commands.literal("stop").executes(c -> {
                    BenchRunner.stop("command");
                    c.getSource().sendSuccess(() -> Component.literal("bench stopped"), true);
                    return 1;
                }))
                .then(Commands.literal("status").executes(c -> {
                    c.getSource().sendSuccess(() -> Component.literal(BenchRunner.status()), false);
                    return 1;
                }))
                .then(Commands.literal("ships").executes(c -> {
                    List<String> keys = BenchTaovSpawner.listShipKeys();
                    String msg = keys.isEmpty()
                            ? "no schematic keys (taov_core missing or nothing loaded)"
                            : String.join("\n", keys);
                    c.getSource().sendSuccess(() -> Component.literal(msg), false);
                    return 1;
                }))
                .then(Commands.literal("units").executes(c -> {
                    List<String> units = BenchTaovSpawner.listAircraft();
                    String msg = units.isEmpty()
                            ? "no aircraft (taov_core missing or pools empty)"
                            : String.join("\n", units);
                    c.getSource().sendSuccess(() -> Component.literal(msg), false);
                    return 1;
                })));
    }

    private static int run(CommandSourceStack src, String id) {
        return run(src, id, null, null);
    }

    private static int run(CommandSourceStack src, String id, Integer rounds, Long seedBase) {
        try {
            BenchScenario scene = BenchScenario.parseResource("radaraddon/bench/" + id + ".properties");
            if (rounds != null) {
                scene = scene.withRun(rounds, seedBase != null ? seedBase : scene.seedBase());
            }
            ServerPlayer player = src.getPlayer();
            String msg = BenchRunner.start(src.getServer(), player, scene);
            src.sendSuccess(() -> Component.literal(msg), true);
            return 1;
        } catch (Exception e) {
            src.sendFailure(Component.literal(e.getMessage() == null ? e.toString() : e.getMessage()));
            return 0;
        }
    }

    private static int probe(CommandSourceStack src) {
        try {
            BenchScenario base = BenchScenario.parseResource("radaraddon/bench/s1_2v2_fighter.properties");
            if (base.unitsUnset()) {
                src.sendFailure(Component.literal("units unset; fill s1_2v2_fighter units first"));
                return 0;
            }
            BenchScenario scene = BenchRunner.probeOf(base);
            ServerPlayer player = src.getPlayer();
            String msg = BenchRunner.start(src.getServer(), player, scene);
            src.sendSuccess(() -> Component.literal(msg), true);
            return 1;
        } catch (Exception e) {
            src.sendFailure(Component.literal(e.getMessage() == null ? e.toString() : e.getMessage()));
            return 0;
        }
    }
}
