package com.yourname.radaraddon.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.yourname.radaraddon.diag.hitch.HitchSession;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Path;

/**
 * /hitch start [frame ms] [tick ms] | stop | status: a spark-like frame-drop report (HitchSession). Every frame is timed
 * start to start; a frame over the limit hands its own time window to the report with GC time and what view was up.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class HitchClient {
    private static long lastStart, gcAtLast;

    private HitchClient() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderTick(TickEvent.RenderTickEvent e) {
        if (e.phase != TickEvent.Phase.START) return;
        if (!HitchSession.on()) { lastStart = 0; return; }
        long now = System.nanoTime(), gc = HitchSession.gcMillis();
        if (lastStart != 0) {
            double ms = (now - lastStart) / 1e6;
            HitchSession.frame(ms);
            if (ms > HitchSession.frameLimit()) HitchSession.renderHitch(lastStart, now, ms, gc - gcAtLast, context());
        }
        lastStart = now;
        gcAtLast = gc;
    }

    private static String context() {
        Minecraft mc = Minecraft.getInstance();
        StringBuilder b = new StringBuilder("FPS ").append(mc.getFps());
        if (mc.level != null) b.append(" 实体 ").append(mc.level.getEntityCount());
        if (MissileChaseCamController.isActive()) b.append(" 武器视角");
        if (LaserPodClientController.isActive()) b.append(" 光电吊舱");
        if (mc.screen != null) b.append(" 界面 ").append(mc.screen.getClass().getSimpleName());
        return b.toString();
    }

    @SubscribeEvent
    public static void onRegister(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("hitch")
                .executes(HitchClient::help)
                .then(Commands.literal("start")
                        .executes(c -> start(c, 50, 100))
                        .then(Commands.argument("frameMs", IntegerArgumentType.integer(20, 2000))
                                .executes(c -> start(c, IntegerArgumentType.getInteger(c, "frameMs"), 100))
                                .then(Commands.argument("tickMs", IntegerArgumentType.integer(50, 10000))
                                        .executes(c -> start(c, IntegerArgumentType.getInteger(c, "frameMs"), IntegerArgumentType.getInteger(c, "tickMs"))))))
                .then(Commands.literal("stop").executes(HitchClient::stop))
                .then(Commands.literal("status").executes(c -> {
                    say(c, HitchSession.on() ? "§e" + HitchSession.status() : "§7掉帧记录未开启（/hitch start）");
                    return 1;
                })));
    }

    private static int help(CommandContext<CommandSourceStack> c) {
        say(c, "§e/hitch start [帧阈值ms=50] [tick阈值ms=100]§7 开始记录掉帧；§e/hitch stop§7 生成报告；§e/hitch status§7 查看进度");
        return 1;
    }

    private static int start(CommandContext<CommandSourceStack> c, int frameMs, int tickMs) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> HitchSession.start(Thread.currentThread(), frameMs, tickMs));   // the render thread is the one to sample
        say(c, "§a开始记录掉帧：客户端帧 > " + frameMs + " ms、服务端 tick > " + tickMs + " ms 时抓取调用栈。复现后用 /hitch stop 生成报告。");
        return 1;
    }

    private static int stop(CommandContext<CommandSourceStack> c) {
        if (!HitchSession.on()) { say(c, "§7掉帧记录未开启"); return 0; }
        Path file = HitchSession.stop();
        say(c, "§a掉帧报告已生成" + (file != null ? "：§f" + net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get().toAbsolutePath().relativize(file.toAbsolutePath()) : "") + "§a（也写进了 latest.log）");
        say(c, "§7" + HitchSession.headline(true));
        say(c, "§7" + HitchSession.headline(false));
        return 1;
    }

    private static void say(CommandContext<CommandSourceStack> c, String text) {
        c.getSource().sendSystemMessage(Component.literal(text));
    }

    /** Leaving the world with a recording on still writes the report. */
    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        if (HitchSession.on()) HitchSession.stop();
    }
}
