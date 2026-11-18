package com.yourname.radaraddon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** 炮镜 HUD：晕影+刻度；状态行仅倍率与操作提示（无距离/方位）。 */
@OnlyIn(Dist.CLIENT)
public final class CannonScopeHudRenderer {

    private static final int INK = 0xE8181818;
    private static final int INK_DIM = 0xA0303030;
    private static final int NV = 0xE8E8FFE8;
    private static final int NV_DIM = 0xA090FF90;
    private static final int TIS = 0xE8FFD080;
    private static final int TIS_DIM = 0xA0C8A060;

    private CannonScopeHudRenderer() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void hideVanillaCrosshair(RenderGuiOverlayEvent.Pre event) {
        if (!CannonScopeClientController.isActive) return;
        if (event.getOverlay() == VanillaGuiOverlay.CROSSHAIR.type()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onOverlay(RenderGuiOverlayEvent.Post event) {
        if (!CannonScopeClientController.isActive) return;
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) return;

        Minecraft mc = Minecraft.getInstance();
        GuiGraphics g = event.getGuiGraphics();
        if (CannonScopeClientController.isModern()) {
            renderModern(g, mc);
            return;
        }
        CannonScopeOptics.render(g, mc, CannonScopeClientController.reticle());

        String line;
        if (CannonScopeClientController.taovSteerEnabled()) {
            line = String.format("×%.1f  舵%.2f°/t  [左键开火 · 滚轮变焦 · X调零 · Ctrl灵敏度 · 右键退出]",
                    CannonScopeClientController.currentMagnification(),
                    CannonScopeClientController.steerSensitivity());
        } else {
            line = String.format("×%.1f  [左键开火 · 滚轮变焦 · X+滚轮调零 · 右键退出]",
                    CannonScopeClientController.currentMagnification());
        }
        g.drawString(mc.font, line, 8, mc.getWindow().getGuiScaledHeight() - 14, 0xFFC8C0A0, true);
    }

    /**
     * SCOPE-M1 (card 3.1.5): the lone modern scope is the M1 sight too - the same field, reticle and seven-segment readout as the
     * crew's ({@code CrewM1Hud}); the range is the last lase (a miss blinks 0000 for 2 s, then the last good reading). The old
     * bracket / "GPS" drawing below stays unused.
     */
    private static void renderModern(GuiGraphics g, Minecraft mc) {
        boolean tis = CannonScopeClientController.modernViewMode() == CannonScopeClientController.VIEW_TIS;
        double fov = mc.options.fov().get() / Math.max(1.0, CannonScopeClientController.currentMagnification());
        g.drawManaged(() -> com.yourname.radaraddon.crew.client.CrewM1Hud.sight(g, tis, tis && CannonScopeClientController.currentMagnification() < 5.0, fov));   // review 8.8 M1
        long now = mc.level == null ? 0 : mc.level.getGameTime();
        long age = now - CannonScopeClientController.modernLaseAt();
        boolean miss = !CannonScopeClientController.modernLaseHit() && age <= 40;
        int value = miss ? 0 : CannonScopeClientController.modernLastGood();
        boolean show = !miss || (now / 5) % 2 == 0;
        g.drawManaged(() -> com.yourname.radaraddon.crew.client.CrewM1Hud.digits(g, mc, value, show, CannonScopeClientController.modernReady(), false, miss, null));
        com.yourname.radaraddon.crew.client.CrewM1Hud.corner(g, mc.font,
                net.minecraft.network.chat.Component.literal("[左键开火 · 滚轮变焦 · E 测距 · T 热像 · Ctrl+T 黑/白热 · 右键退出]"));
    }

    @SuppressWarnings("unused")
    private static void renderModernOld(GuiGraphics g, Minecraft mc) {
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int cx = sw / 2;
        int cy = sh / 2;
        int mode = CannonScopeClientController.modernViewMode();
        boolean nv = mode == CannonScopeClientController.VIEW_NV;
        boolean tis = mode == CannonScopeClientController.VIEW_TIS;
        int ink = tis ? TIS : (nv ? NV : INK);
        int dim = tis ? TIS_DIM : (nv ? NV_DIM : INK_DIM);
        int half = Math.min(sw, sh) * 28 / 100;

        drawBrackets(g, cx, cy, half, ink);
        drawGpsPip(g, cx, cy, ink);
        int barY = cy + Math.min(sh, sw) * 22 / 100;
        g.drawString(mc.font, "FILTER", cx - mc.font.width("FILTER") / 2, barY - 10, ink, false);
        drawBottomBar(g, cx, barY, ink);

        Font font = mc.font;
        String modeTxt = "GPS";
        if (mode == CannonScopeClientController.VIEW_NV) modeTxt = "II";
        else if (mode == CannonScopeClientController.VIEW_TIS) modeTxt = "TIS";
        g.drawString(font, modeTxt + String.format("  ×%.0f", CannonScopeClientController.currentMagnification()),
                10, 10, dim, false);

        String rng = CannonScopeClientController.modernLaseHit()
                ? String.format("%04d", Math.min(9999, CannonScopeClientController.modernLaseRange()))
                : "----";
        int rngY = cy + 28;
        int rngX = cx - font.width(rng) / 2;
        if (CannonScopeClientController.modernReady()) {
            g.fill(rngX - 14, rngY, rngX - 6, rngY + 8, ink);
        }
        g.drawString(font, rng, rngX, rngY, CannonScopeClientController.modernLaseHit() ? ink : dim, false);

        String line;
        if (CannonScopeClientController.taovSteerEnabled()) {
            line = String.format("%s  舵%.2f°/t  [WASD转炮 · R测距抬炮 · 准星不跟炮管 · 左键开火 · 滚轮变焦 · N日/夜/热 · 右键退镜]",
                    modeTxt, CannonScopeClientController.steerSensitivity());
        } else {
            line = String.format("%s  [左键开火 · 滚轮变焦 · R激光测距 · N日/夜视/热成像 · 右键退出]",
                    modeTxt);
        }
        g.drawString(font, line, 8, sh - 14, dim, true);
    }

    private static void drawBrackets(GuiGraphics g, int cx, int cy, int half, int col) {
        int t = 2;
        int arm = Math.max(18, half / 3);
        int l = cx - half;
        int r = cx + half;
        int t0 = cy - half;
        int b = cy + half;
        g.fill(l, t0, l + arm, t0 + t, col);
        g.fill(l, t0, l + t, t0 + arm, col);
        g.fill(r - arm, t0, r, t0 + t, col);
        g.fill(r - t, t0, r, t0 + arm, col);
        g.fill(l, b - t, l + arm, b, col);
        g.fill(l, b - arm, l + t, b, col);
        g.fill(r - arm, b - t, r, b, col);
        g.fill(r - t, b - arm, r, b, col);
    }

    private static void drawGpsPip(GuiGraphics g, int cx, int cy, int col) {
        int gap = 3;
        int arm = 12;
        g.fill(cx - arm, cy, cx - gap, cy + 1, col);
        g.fill(cx + gap + 1, cy, cx + arm + 1, cy + 1, col);
        g.fill(cx, cy - arm, cx + 1, cy - gap, col);
        g.fill(cx, cy + gap + 1, cx + 1, cy + arm + 1, col);
        g.fill(cx, cy, cx + 1, cy + 1, col);
        int box = 5;
        g.fill(cx - box, cy - box, cx - box + 1, cy + box + 1, col);
        g.fill(cx + box, cy - box, cx + box + 1, cy + box + 1, col);
        g.fill(cx - box, cy - box, cx + box + 1, cy - box + 1, col);
        g.fill(cx - box, cy + box, cx + box + 1, cy + box + 1, col);
    }

    private static void drawBottomBar(GuiGraphics g, int cx, int y, int col) {
        g.fill(cx - 28, y, cx + 28, y + 2, col);
    }
}
