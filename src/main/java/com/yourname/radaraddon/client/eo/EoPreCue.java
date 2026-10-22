package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/**
 * Pod pre-cue (user 10-21): outside the pod - HUD, first or third person - the pre-cue key marks where the screen crosshair
 * points; the next time the pod is entered it opens stabilised on that point (LaserPodClientController.enter). Only the
 * crosshair direction counts, not what lies under it (user 10-22: "不需要对准方块 而是只看玩家准星在什么位置"): at altitude
 * the far ground is often Distant Horizons scenery with no loaded blocks, and the old block ray then refused the cue. The
 * point is where that direction meets sea level (200 m to the pod's lase range), or the lase range when it points level or
 * up, so it stays on the same patch of ground while the aircraft flies on. Drawn on screen until used, replaced or expired.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class EoPreCue {
    private EoPreCue() {}

    /** An unused cue is dropped after this long. */
    static final long TTL_MS = 10L * 60L * 1000L;
    /** Nearest cue point (a steep dive must still put it ahead of the aircraft). */
    static final double MIN_RANGE = 200.0;

    @Nullable
    private static Vec3 point;
    private static long setAtMs;

    /** The cue for the pod being entered, in world space; consumed. */
    @Nullable
    public static Vec3 take() {
        Vec3 p = peek();
        point = null;
        return p;
    }

    @Nullable
    public static Vec3 peek() {
        if (point == null) {
            return null;
        }
        if (System.currentTimeMillis() - setAtMs > TTL_MS) {
            point = null;
            return null;
        }
        return point;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            point = null;
            return;
        }
        while (EoKeys.PRECUE.consumeClick()) {
            if (mc.screen == null && !LaserPodClientController.isActive()) {
                cue(mc);
            }
        }
    }

    private static void cue(Minecraft mc) {
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 from = cam.getPosition();
        Vec3 dir = new Vec3(cam.getLookVector());
        if (dir.lengthSqr() < 1.0e-8) {
            return;
        }
        dir = dir.normalize();
        double range = range(from.y, dir.y, mc.level.getSeaLevel());
        point = from.add(dir.scale(range));
        setAtMs = System.currentTimeMillis();
        mc.player.displayClientMessage(Component.translatable("message.radaraddon.eo_precue.set", Math.round(range)), true);
    }

    /** Distance along the crosshair to sea level, within [MIN_RANGE, lase range]; the lase range when it does not point down. */
    static double range(double camY, double dirY, double seaLevel) {
        double max = LaserTargetingPodBlockEntity.MAX_LASE_RANGE;
        if (dirY > -1.0e-3) return max;
        return Math.max(MIN_RANGE, Math.min(max, (camY - seaLevel) / -dirY));
    }

    /** The mark on screen while it waits (outside the pod). */
    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || LaserPodClientController.isActive()) {
            return;
        }
        Vec3 p = peek();
        if (p == null) {
            return;
        }
        GuiGraphics g = event.getGuiGraphics();
        int[] s = HudWorldProjector.projectOnScreen(mc, p, g.guiWidth(), g.guiHeight());
        if (s == null) {
            return;
        }
        int x = s[0], y = s[1], r = 5, c = 0xFF66FFCC;
        g.fill(x - r, y - 1, x - 2, y + 1, c);
        g.fill(x + 2, y - 1, x + r, y + 1, c);
        g.fill(x - 1, y - r, x + 1, y - 2, c);
        g.fill(x - 1, y + 2, x + 1, y + r, c);
        g.drawString(mc.font, "EO", x + r + 2, y - 4, c, true);
    }
}
