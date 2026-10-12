package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.network.PhysTpsHudPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;

/**
 * Dedicated-server PhysTPS overlay. VS native {@code renderDebugText} reads the
 * client pipeline, which is idle on a remote server and shows false / —.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class PhysTpsHudOverlay {

    private static volatile boolean show;
    private static volatile double tps = -1;
    private static volatile boolean running;
    private static volatile int voxels = -1;
    private static volatile boolean hooked;
    private static volatile long lastMs;

    private PhysTpsHudOverlay() {}

    public static void apply(PhysTpsHudPacket pkt) {
        if (pkt == null) return;
        show = pkt.show;
        tps = pkt.tps;
        running = pkt.running;
        voxels = pkt.voxels;
        hooked = pkt.hooked;
        lastMs = System.currentTimeMillis();
    }

    public static boolean isShowing() {
        return show && System.currentTimeMillis() - lastMs < 8_000L;
    }

    @SubscribeEvent
    public static void onOverlay(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) return;
        if (!show) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        if (mc.screen != null) return;
        long age = System.currentTimeMillis() - lastMs;
        if (age > 8_000L) return;

        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.font;
        String tpsStr = tps < 0 ? "—" : String.format(Locale.ROOT, "%.1f", tps);
        int tpsCol = tps < 0 ? RadarGuiTheme.C_MUTED
                : tps >= 55 ? RadarGuiTheme.C_GREEN
                : tps >= 45 ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_WARN;
        String run = !hooked ? "NO PIPE" : (running ? "RUN" : "STOP");
        String voxel = voxels < 0 ? "—" : Integer.toString(voxels);
        String line1 = "SRV PhysTPS " + tpsStr + " / 60";
        String line2 = run + "  voxels " + voxel;

        int w = Math.max(font.width(line1), font.width(line2)) + 12;
        int x = 4;
        int y = 4;
        g.fill(x, y, x + w, y + 26, 0xC0081218);
        RadarGuiTheme.drawBorder(g, x, y, w, 26, 0x883CFF6A);
        g.fill(x + 1, y + 1, x + 3, y + 25, tpsCol);
        g.drawString(font, line1, x + 6, y + 4, tpsCol, false);
        g.drawString(font, line2, x + 6, y + 14, RadarGuiTheme.C_MUTED, false);
        float prog = tps < 0 ? 0f : (float) Math.max(0, Math.min(1, tps / 60.0));
        RadarGuiTheme.drawProgressBar(g, x + 6, y + 23, w - 10, 2, tpsCol | 0xFF000000, prog);
    }
}
