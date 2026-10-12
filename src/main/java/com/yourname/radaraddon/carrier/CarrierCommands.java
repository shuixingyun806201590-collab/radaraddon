package com.yourname.radaraddon.carrier;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.CarrierMocapActionPacket;
import com.yourname.radaraddon.network.OpenMocapStudioPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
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
                        .then(Commands.literal("test")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    String msg = CarrierSessionManager.forCommands(p).startTest(p,
                                            CarrierSession.parseModel(CarrierConfig.DEFAULT_MODEL),
                                            CarrierConfig.DEFAULT_TEST_COUNT);
                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                    return 1;
                                })
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 12))
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            int n = IntegerArgumentType.getInteger(ctx, "count");
                                            String msg = CarrierSessionManager.forCommands(p).startTest(p,
                                                    CarrierSession.parseModel(CarrierConfig.DEFAULT_MODEL), n);
                                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                            return 1;
                                        })
                                        .then(Commands.argument("model", StringArgumentType.greedyString())
                                                .executes(ctx -> {
                                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                                    int n = IntegerArgumentType.getInteger(ctx, "count");
                                                    String model = StringArgumentType.getString(ctx, "model");
                                                    String msg = CarrierSessionManager.forCommands(p).startTest(p,
                                                            CarrierSession.parseModel(model), n);
                                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                                    return 1;
                                                }))))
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
                        .then(Commands.literal("debug")
                                .executes(ctx -> {
                                    CarrierConfig.DEBUG_ORBIT = !CarrierConfig.DEBUG_ORBIT;
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    CarrierSession s = CarrierSessionManager.forCommands(p);
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§a[Carrier] DEBUG_ORBIT=" + CarrierConfig.DEBUG_ORBIT
                                                    + "\n" + s.orbitAttitudeStatus()), false);
                                    return 1;
                                })
                                .then(Commands.literal("on").executes(ctx -> {
                                    CarrierConfig.DEBUG_ORBIT = true;
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§a[Carrier] DEBUG_ORBIT=true（粒子：圆心青 / 出场琥珀 / 进场绿 / 航迹品红）"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("off").executes(ctx -> {
                                    CarrierConfig.DEBUG_ORBIT = false;
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§e[Carrier] DEBUG_ORBIT=false"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("status").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            CarrierSessionManager.forCommands(p).orbitAttitudeStatus()), false);
                                    return 1;
                                })))
                        .then(Commands.literal("probe").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            String msg = CarrierSessionManager.forCommands(p).spawnDeck(p,
                                    CarrierSession.parseModel(CarrierConfig.DEFAULT_MODEL), 1);
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    msg + "\n§7单机甲板；接着 /carrier launch"), false);
                            return 1;
                        }))
                        .then(Commands.literal("yaw")
                                .then(Commands.argument("deg", IntegerArgumentType.integer(-180, 180))
                                        .executes(ctx -> {
                                            int d = IntegerArgumentType.getInteger(ctx, "deg");
                                            CarrierConfig.runtimeYawOffset = d;
                                            ctx.getSource().sendSuccess(() -> Component.literal(
                                                    "§a[Carrier] yaw offset = " + d + "°"), false);
                                            return 1;
                                        })))
                        .then(Commands.literal("rec")
                                .then(Commands.literal("start")
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            String msg = CarrierMocapRecorder.get().start(p, new Vec3(0, 75, 0));
                                            CarrierMocapActionPacket.syncHotkeys(p, CarrierMocapRecorder.get().isActive());
                                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                            return 1;
                                        })
                                        .then(Commands.argument("x", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                                                .then(Commands.argument("y", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                                                        .then(Commands.argument("z", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                                                                .executes(ctx -> {
                                                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                                                    double x = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "x");
                                                                    double y = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "y");
                                                                    double z = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "z");
                                                                    String msg = CarrierMocapRecorder.get().start(p, new Vec3(x, y, z));
                                                                    CarrierMocapActionPacket.syncHotkeys(p, CarrierMocapRecorder.get().isActive());
                                                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                                                    return 1;
                                                                })))))
                                .then(Commands.literal("mark").executes(ctx -> {
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal(CarrierMocapRecorder.get().markRelease()), false);
                                    return 1;
                                }))
                                .then(Commands.literal("tag")
                                        .then(Commands.argument("name", StringArgumentType.word())
                                                .executes(ctx -> {
                                                    String name = StringArgumentType.getString(ctx, "name");
                                                    ctx.getSource().sendSuccess(() ->
                                                            Component.literal(CarrierMocapRecorder.get().tag(name)), false);
                                                    return 1;
                                                })))
                                .then(Commands.literal("stop").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    String msg = CarrierMocapRecorder.get().stop();
                                    CarrierMocapActionPacket.syncHotkeys(p, false);
                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                    return 1;
                                }))
                                .then(Commands.literal("status").executes(ctx -> {
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal(CarrierMocapRecorder.get().status()), false);
                                    return 1;
                                })))
                        .then(Commands.literal("ghostlog")
                                .then(Commands.literal("start")
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            CarrierSession s = CarrierSessionManager.forCommands(p);
                                            String msg = CarrierGhostFlightLogger.get().start(s, 0, 0, 71, 0);
                                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                            return 1;
                                        })
                                        .then(Commands.argument("planeId", IntegerArgumentType.integer(1))
                                                .executes(ctx -> {
                                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                                    CarrierSession s = CarrierSessionManager.forCommands(p);
                                                    int id = IntegerArgumentType.getInteger(ctx, "planeId");
                                                    String msg = CarrierGhostFlightLogger.get().start(s, id, 0, 71, 0);
                                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                                    return 1;
                                                })
                                                .then(Commands.argument("x", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                                                        .then(Commands.argument("y", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                                                                .then(Commands.argument("z", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                                                                        .executes(ctx -> {
                                                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                                                            CarrierSession s = CarrierSessionManager.forCommands(p);
                                                                            int id = IntegerArgumentType.getInteger(ctx, "planeId");
                                                                            double x = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "x");
                                                                            double y = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "y");
                                                                            double z = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "z");
                                                                            String msg = CarrierGhostFlightLogger.get().start(s, id, x, y, z);
                                                                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                                                            return 1;
                                                                        })))))
                                        .then(Commands.argument("x", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                                                .then(Commands.argument("y", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                                                        .then(Commands.argument("z", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg())
                                                                .executes(ctx -> {
                                                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                                                    CarrierSession s = CarrierSessionManager.forCommands(p);
                                                                    double x = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "x");
                                                                    double y = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "y");
                                                                    double z = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(ctx, "z");
                                                                    String msg = CarrierGhostFlightLogger.get().start(s, 0, x, y, z);
                                                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                                                    return 1;
                                                                })))))
                                .then(Commands.literal("stop").executes(ctx -> {
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal(CarrierGhostFlightLogger.get().stop()), false);
                                    return 1;
                                }))
                                .then(Commands.literal("status").executes(ctx -> {
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal(CarrierGhostFlightLogger.get().status()), false);
                                    return 1;
                                })))
                        .then(Commands.literal("mocap")
                                .then(Commands.literal("reload").executes(ctx -> {
                                    CarrierMocapClip.clearCache();
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§a[Carrier] mocap 缓存已清空 · attack="
                                                    + CarrierMocapClip.get().id + "(" + CarrierMocapClip.get().length() + ")"
                                                    + " · land=" + CarrierMocapClip.getLand().id
                                                    + "(" + CarrierMocapClip.getLand().length() + ")"), false);
                                    return 1;
                                })))
                        .then(Commands.literal("studio")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    RadarAddonNetwork.sendToClient(p, new OpenMocapStudioPacket("attack"));
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "§a[Studio] 打开攻击轨编辑 · 也可用 /carrier studio land"), false);
                                    return 1;
                                })
                                .then(Commands.literal("attack").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    RadarAddonNetwork.sendToClient(p, new OpenMocapStudioPacket("attack"));
                                    return 1;
                                }))
                                .then(Commands.literal("land").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    RadarAddonNetwork.sendToClient(p, new OpenMocapStudioPacket("land"));
                                    return 1;
                                })))
        );
    }
}
