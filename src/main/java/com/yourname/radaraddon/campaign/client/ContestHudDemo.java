package com.yourname.radaraddon.campaign.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * /contesthud demo | stop: plays the contest HUD script of the approved preview on this client only (the contest server
 * logic is not written yet), also ticks {@link ContestHud}'s chime. Incoming groups are placed around the player at
 * real world positions and fly in, so the edge warnings slide as you turn. Top-level class.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class ContestHudDemo {
    /** Script times, seconds after start; step i runs {@link #step}(i). */
    private static final double[] AT = {.5, 2.5, 4.2, 5, 8.5, 11, 12.5, 15, 15.8, 18, 21, 21.5, 27, 33.6, 43.5, 46, 51.5, 54, 56.5, 64, 71.2, 78.4};
    private static double start = -1;
    private static int next;
    private static int site = 3;

    private ContestHudDemo() {}

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("contesthud")
                .then(Commands.literal("demo")
                        .executes(ctx -> run(3))
                        .then(Commands.argument("site", IntegerArgumentType.integer(1, 999)).executes(ctx -> run(IntegerArgumentType.getInteger(ctx, "site")))))
                .then(Commands.literal("stop").executes(ctx -> {
                    start = -1;
                    ContestHud.clear();
                    ctx.getSource().sendSuccess(() -> Component.literal("据点争夺 HUD 演示已停止"), false);
                    return 1;
                })));
    }

    private static int run(int siteId) {
        ContestHud.clear();
        site = siteId;
        start = ContestHud.now();
        next = 0;
        Minecraft.getInstance().gui.getChat().addMessage(Component.literal("§6[战役] 据点争夺 HUD 演示（只在本机播放，约 80 秒；/contesthud stop 停止）"));
        return 1;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        ContestHud.tick();
        if (start < 0) return;
        double t = ContestHud.now() - start;
        while (next < AT.length && t >= AT[next]) step(next++);
        if (next >= AT.length && t > AT[AT.length - 1] + 1.5) start = -1;
    }

    private static void step(int i) {
        switch (i) {
            case 0 -> {
                ContestHud.open(site, 300);
                ContestHud.addSlot(false, ContestSlot.JET, 0);
                ContestHud.addSlot(false, ContestSlot.EMPTY, 18);
                ContestHud.addSlot(true, ContestSlot.EMPTY, 40);
            }
            case 1 -> group(ContestIncoming.FIGHTER, 2, 40, 4200, 220, -1.5, 8.5);
            case 2 -> ContestHud.frontline();
            case 3 -> { ContestHud.fillSlot(false, 1, ContestSlot.HELI); group(ContestIncoming.HELI, 1, -70, 3000, 120, 1, 7); }
            case 4 -> { ContestHud.levelUp(300); ContestHud.addSlot(false, ContestSlot.EMPTY, 25); }
            case 5 -> ContestHud.strike();
            case 6 -> { group(ContestIncoming.BOMBER, 4, 170, 6000, 250, -2, 9); ContestHud.fillSlot(true, 0, ContestSlot.BOMBER); }
            case 7 -> ContestHud.extend(300);
            case 8 -> ContestHud.budget();
            case 9 -> group(ContestIncoming.TRANSPORT, 1, -125, 2600, 100, 2, 8);
            case 10 -> ContestHud.emptySlot(false, 0, 20);
            case 11 -> ContestHud.setback();
            case 12 -> ContestHud.warZone();
            case 13 -> ContestHud.missileShip();
            case 14, 16, 17 -> ContestHud.levelUp(300);
            case 15 -> ContestHud.arm();
            case 18 -> ContestHud.nuclear();
            case 19 -> ContestHud.lost();
            case 20 -> ContestHud.won();
            default -> ContestHud.close();
        }
    }

    /** A group at a bearing from where the player looks (deg, clockwise), closing in and drifting around them. */
    private static void group(int kind, int count, double bearing, double dist, double closing, double turnDegPerS, double life) {
        Player p = Minecraft.getInstance().player;
        if (p == null) return;
        double th = Math.toRadians(p.getYRot() + bearing), dx = -Math.sin(th), dz = Math.cos(th), w = Math.toRadians(turnDegPerS) * dist;
        // d/dθ of (-sin θ, cos θ) is (-cos θ, -sin θ): the drift that turns the bearing at turnDegPerS
        ContestHud.incoming(kind, count, p.getX() + dx * dist, p.getZ() + dz * dist,
                -dx * closing - Math.cos(th) * w, -dz * closing - Math.sin(th) * w, life);
    }
}
