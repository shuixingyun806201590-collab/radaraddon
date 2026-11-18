package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crew.CrewGunRules;
import com.yourname.radaraddon.crew.CrewGunStatusPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.valkyrienskies.mod.common.world.RaycastUtilsKt;

/**
 * CREW-P3 (card 3.1): the gun sight's display - a centre cross (white while laying / loading, green when laid and loaded),
 * the next round's kind and the rounds aboard, loaded / loading, the range under the cross (client ray, own hull skipped,
 * at most {@link CrewGunRules#AIM_RAY}) and why it would not fire now. Vanilla's crosshair is hidden while the sight is open.
 * Client only. Top-level.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class CrewGunHud {
    private CrewGunHud() {}

    static final int WHITE = 0xFFFFFFFF, GREEN = 0xFF55FF55, SHADE = 0x80000000;

    @SubscribeEvent
    public static void pre(RenderGuiOverlayEvent.Pre e) {
        if (CrewGunView.active() && e.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id())) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void post(RenderGuiOverlayEvent.Post e) {
        if (!CrewGunView.active() || !e.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id())) return;
        Minecraft mc = Minecraft.getInstance();
        CrewGunStatusPacket s = CrewGunView.status();
        if (s == null || mc.player == null) return;
        GuiGraphics g = e.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2;
        boolean ready = (s.flags & CrewGunStatusPacket.F_LAID) != 0 && (s.flags & CrewGunStatusPacket.F_LOADED) != 0;
        int col = ready ? GREEN : WHITE;
        g.fill(cx - 12, cy, cx - 3, cy + 1, col);
        g.fill(cx + 3, cy, cx + 12, cy + 1, col);
        g.fill(cx, cy + 3, cx + 1, cy + 14, col);
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, col);
        Font f = mc.font;
        int y = h - 70;
        String kind = (s.flags & CrewGunStatusPacket.F_HE) != 0 ? "HE" : "AP";
        line(g, f, Component.translatable("crew.radaraddon.gun_hud_rounds", kind, s.ap, s.he, s.carts), cx, y, WHITE);
        line(g, f, Component.translatable((s.flags & CrewGunStatusPacket.F_LOADED) != 0 ? "crew.radaraddon.gun_hud_loaded" : "crew.radaraddon.gun_hud_loading"),
                cx, y + 11, (s.flags & CrewGunStatusPacket.F_LOADED) != 0 ? GREEN : WHITE);
        double r = range(mc);
        line(g, f, Component.translatable("crew.radaraddon.gun_hud_range", Double.isNaN(r) ? "---" : String.valueOf(Math.round(r)),
                String.format(java.util.Locale.ROOT, "%.0f", CrewGunView.zoom())), cx, y + 22, WHITE);
        if (s.state == CrewGunRules.IDLE || s.reason != CrewGunRules.R_NONE && !ready)
            line(g, f, Component.translatable("crew.radaraddon.gun_why." + s.reason), cx, y + 33, 0xFFFFCC55);
    }

    private static void line(GuiGraphics g, Font f, Component c, int cx, int y, int col) {
        int tw = f.width(c);
        g.fill(cx - tw / 2 - 2, y - 1, cx + tw / 2 + 2, y + 9, SHADE);
        g.drawString(f, c, cx - tw / 2, y, col, false);
    }

    /** Distance to whatever is under the cross (blocks and other ships; the own hull skipped); NaN = nothing within reach. */
    static double range(Minecraft mc) {
        Vec3 from = CrewGunView.sightWorld(mc);
        CrewGunStatusPacket s = CrewGunView.status();
        if (from == null || s == null || mc.level == null || mc.player == null) return Double.NaN;
        Vec3 look = mc.player.getViewVector(1.0F);
        Vec3 to = from.add(look.scale(CrewGunRules.AIM_RAY));
        try {
            BlockHitResult hit = RaycastUtilsKt.clipIncludeShips(mc.level, new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player),
                    true, s.shipId);
            return hit == null || hit.getType() == HitResult.Type.MISS ? Double.NaN : from.distanceTo(hit.getLocation());
        } catch (RuntimeException | LinkageError ex) {
            return Double.NaN;
        }
    }
}
