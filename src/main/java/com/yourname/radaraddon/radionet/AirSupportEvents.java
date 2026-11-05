package com.yourname.radaraddon.radionet;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 队友机的节拍、登录/下线/开停服与 OP 验证命令（PL-014 R6）。只调 {@link AirSupportOps}。顶层类。
 * {@code /radar_support summon <0-5> <iff>}：在自己脚下召唤（不收费，验证用）；{@code strike <x> <y> <z>}；{@code dismiss}；{@code status}。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AirSupportEvents {

    private AirSupportEvents() {}

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer() == null) return;
        if (event.getServer().getTickCount() % AirSupportOps.MAINT_EVERY != 0) return;
        AirSupportOps.tick(event.getServer());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) AirSupportOps.logout(sp);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) AirSupportOps.login(sp);
    }

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        AirSupportOps.started(event.getServer());
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        AirSupportOps.stopped();
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("radar_support").requires(s -> s.hasPermission(2))
                .then(Commands.literal("summon")
                        .then(Commands.argument("type", IntegerArgumentType.integer(0, AirSupportOps.BLUEPRINTS.size() - 1))
                                .then(Commands.argument("iff", IntegerArgumentType.integer(1, 9999))
                                        .executes(c -> {
                                            ServerPlayer p = c.getSource().getPlayerOrException();
                                            return reply(c.getSource(), AirSupportOps.summonAs(p, IntegerArgumentType.getInteger(c, "iff"),
                                                    IntegerArgumentType.getInteger(c, "type"), p.position(), false));
                                        }))))
                .then(Commands.literal("strike")
                        .then(Commands.argument("iff", IntegerArgumentType.integer(1, 9999))
                                .then(Commands.argument("x", DoubleArgumentType.doubleArg())
                                        .then(Commands.argument("y", DoubleArgumentType.doubleArg())
                                                .then(Commands.argument("z", DoubleArgumentType.doubleArg())
                                                        .executes(c -> reply(c.getSource(), AirSupportOps.strikeAt(c.getSource().getPlayerOrException(),
                                                                IntegerArgumentType.getInteger(c, "iff"),
                                                                new Vec3(DoubleArgumentType.getDouble(c, "x"), DoubleArgumentType.getDouble(c, "y"),
                                                                        DoubleArgumentType.getDouble(c, "z"))))))))))
                .then(Commands.literal("dismiss").executes(c -> reply(c.getSource(), AirSupportOps.dismiss(c.getSource().getPlayerOrException()))))
                .then(Commands.literal("status").executes(c -> reply(c.getSource(), AirSupportOps.status(null)))));
    }

    private static int reply(CommandSourceStack src, String msg) {
        src.sendSuccess(() -> Component.literal(msg == null ? "" : msg), false);
        return 1;
    }
}
