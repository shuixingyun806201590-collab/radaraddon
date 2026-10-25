package com.yourname.radaraddon.carrier;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CarrierCommands {

    private CarrierCommands() {}

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        CarrierSessionManager.tickAll(event.getServer());
        CarrierMocapRecorder.get().serverTick(event.getServer().getPlayerList().getPlayers());
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("carrier")
                        .then(Commands.literal("deck")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    String msg = CarrierSessionManager.forCommands(p).spawnDeck(p,
                                            CarrierSession.parseModel(CarrierConfig.DEFAULT_MODEL),
                                            CarrierConfig.DEFAULT_TEST_COUNT);
                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                    return 1;
                                })
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 8))
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            int n = IntegerArgumentType.getInteger(ctx, "count");
                                            String msg = CarrierSessionManager.forCommands(p).spawnDeck(p,
                                                    CarrierSession.parseModel(CarrierConfig.DEFAULT_MODEL), n);
                                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                            return 1;
                                        })
                                        .then(Commands.argument("model", StringArgumentType.greedyString())
                                                .executes(ctx -> {
                                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                                    int n = IntegerArgumentType.getInteger(ctx, "count");
                                                    String model = StringArgumentType.getString(ctx, "model");
                                                    String msg = CarrierSessionManager.forCommands(p).spawnDeck(p,
                                                            CarrierSession.parseModel(model), n);
                                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                                    return 1;
                                                }))))
                        .then(Commands.literal("launch").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            CarrierSession s = CarrierSessionManager.forCommands(p);
                            s.ensureDeckFrame(p.serverLevel());
                            ctx.getSource().sendSuccess(() -> Component.literal(s.launchAll()), false);
                            return 1;
                        }))
                        .then(Commands.literal("recall").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            CarrierSession s = CarrierSessionManager.forCommands(p);
                            s.ensureDeckFrame(p.serverLevel());
                            ctx.getSource().sendSuccess(() -> Component.literal(s.recallAll()), false);
                            return 1;
                        }))
                        .then(Commands.literal("strike")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    CarrierSession s = CarrierSessionManager.forCommands(p);
                                    s.ensureDeckFrame(p.serverLevel());
                                    var hit = p.pick(120.0, 0f, false);
                                    Vec3 target;
                                    if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                                        var bh = (net.minecraft.world.phys.BlockHitResult) hit;
                                        target = Vec3.atCenterOf(bh.getBlockPos());
                                    } else {
                                        Vec3 look = p.getLookAngle();
                                        target = p.position().add(look.x * 80, 0, look.z * 80);
                                        target = new Vec3(target.x, p.getY(), target.z);
                                    }
                                    Vec3 finalTarget = target;
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal(s.strikeAt(finalTarget)), false);
                                    return 1;
                                })
                                .then(Commands.argument("x", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                                        .then(Commands.argument("y", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                                                .then(Commands.argument("z", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                                                        .executes(ctx -> {
                                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                                            CarrierSession s = CarrierSessionManager.forCommands(p);
                                                            s.ensureDeckFrame(p.serverLevel());
                                                            double x = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "x");
                                                            double y = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "y");
                                                            double z = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "z");
                                                            ctx.getSource().sendSuccess(() ->
                                                                    Component.literal(s.strikeAt(new Vec3(x, y, z))), false);
                                                            return 1;
                                                        })))))
                        .then(Commands.literal("clear").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            CarrierSessionManager.forCommands(p).clearAndNotify(ctx.getSource().getServer());
                            ctx.getSource().sendSuccess(() -> Component.literal("§e[Carrier] 已清除"), false);
                            return 1;
                        }))
                        .then(Commands.literal("status").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            CarrierSession s = CarrierSessionManager.forCommands(p);
                            boolean ia = com.yourname.radaraddon.compat.ia.IaSoftCompat.isImmersivePresent();
                            boolean ww = com.yourname.radaraddon.compat.ia.IaSoftCompat.isWarfareWingsPresent();
                            ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                                    "§b[Carrier] %s · IA=%s · WW=%s · view=%.0f · yawOff=%.0f · sid=%d",
                                    s.statusLine(),
                                    ia ? "是" : "否",
                                    ww ? "是" : "否",
                                    CarrierConfig.VIEW_RANGE,
                                    CarrierConfig.yawOffset(),
                                    s.getSessionId())), false);
                            return 1;
                        }))
        );
    }
}
