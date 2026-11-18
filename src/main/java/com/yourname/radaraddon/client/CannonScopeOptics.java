package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.CannonScopeBallistics;
import com.yourname.radaraddon.cannon.CannonScopeSettings;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 二战风格镜内光学：圆形晕影 + 弹种联动密位零位。
 * <ul>
 *   <li>德：射程环按仰角密位排布并旋转，中央三角下移</li>
 *   <li>苏/美：准星竖移（抬高/降低密位）</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class CannonScopeOptics {

    private static final ResourceLocation VIGNETTE =
            new ResourceLocation(RadarAddonMod.MOD_ID, "textures/gui/cannon_scope/vignette.png");

    private static final int INK = 0xE0101010;
    private static final int INK_SOFT = 0xC0181818;

    private CannonScopeOptics() {}

    public static void render(GuiGraphics g, Minecraft mc, String reticleId) {
        renderBattery(g, mc, reticleId,
                CannonScopeClientController.milTable(),
                CannonScopeClientController.zeroMil(),
                CannonScopeClientController.effectiveFovDeg(),
                CannonScopeClientController.rangeZero());
    }

    public static void renderBattery(GuiGraphics g, Minecraft mc, String reticleId,
                                     float[] table, float zeroMil, float fovDeg, int rangeZero) {
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int cx = sw / 2;
        int cy = sh / 2;
        int radius = Math.min(sw, sh) * 46 / 100;

        drawVignette(g, sw, sh, cx, cy, radius);

        int aimOy = CannonScopeBallistics.aimOffsetPx(zeroMil, sh, fovDeg);

        String id = CannonScopeSettings.normalizeReticle(reticleId);
        if (id.startsWith("tex:")) {
            tryDrawCustom(g, cx, cy + aimOy, radius, id.substring(4));
        } else {
            switch (id) {
                case CannonScopeSettings.RETICLE_DE_88 ->
                        drawGerman88(g, mc.font, cx, cy, radius, table, rangeZero, aimOy);
                case CannonScopeSettings.RETICLE_SU_TSH ->
                        drawSovietTsh(g, mc.font, cx, cy, sh, fovDeg, table, rangeZero, aimOy);
                case CannonScopeSettings.RETICLE_US_M70 ->
                        drawUsM70(g, mc.font, cx, cy, sh, fovDeg, radius, table, rangeZero, aimOy);
                case CannonScopeSettings.RETICLE_US_TEL ->
                        drawUsTel(g, mc.font, cx, cy, radius, aimOy);
                default ->
                        drawGermanTzf(g, mc.font, cx, cy, radius, table, rangeZero, aimOy);
            }
        }
    }

    private static void drawVignette(GuiGraphics g, int sw, int sh, int cx, int cy, int radius) {
        final float clearFrac = 0.40f;
        int blit = Math.max(64, Math.round(radius / clearFrac));
        int x0 = cx - blit / 2;
        int y0 = cy - blit / 2;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        g.blit(VIGNETTE, x0, y0, 0, 0, blit, blit, blit, blit);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

        if (x0 > 0) g.fill(0, 0, x0, sh, 0xFF000000);
        if (x0 + blit < sw) g.fill(x0 + blit, 0, sw, sh, 0xFF000000);
        if (y0 > 0) g.fill(Math.max(0, x0), 0, Math.min(sw, x0 + blit), y0, 0xFF000000);
        if (y0 + blit < sh) g.fill(Math.max(0, x0), y0 + blit, Math.min(sw, x0 + blit), sh, 0xFF000000);
    }

    private static void tryDrawCustom(GuiGraphics g, int cx, int cy, int radius, String path) {
        try {
            String[] parts = path.split(":", 2);
            if (parts.length == 2) {
                ResourceLocation loc = new ResourceLocation(parts[0], parts[1]);
                int s = radius * 2;
                g.blit(loc, cx - radius, cy - radius, 0, 0, s, s, s, s);
            }
        } catch (Exception ignored) {
        }
    }

    private static float milMax(float[] table) {
        float m = 1f;
        if (table != null) {
            for (float v : table) if (v > m) m = v;
        }
        return m;
    }

    /** 德环：零位密位对准 12 点（-90°），其余按密位差排布。 */
    private static float dialAngleDeg(float mil, float zeroMil, float milMax) {
        float degPerMil = 200f / Math.max(8f, milMax);
        return -90f + (mil - zeroMil) * degPerMil;
    }

    // ───────────────────── 德 · TZF ─────────────────────

    private static void drawGermanTzf(GuiGraphics g, Font font, int cx, int cy, int r,
                                      float[] table, int rangeZero, int aimOy) {
        int ay = cy + aimOy;
        drawTriangleUp(g, cx, ay + 2, 7, INK);
        for (int i = 1; i <= 3; i++) {
            int dx = 10 + i * 9;
            drawTriangleUp(g, cx - dx, ay + 4, 4, INK);
            drawTriangleUp(g, cx + dx, ay + 4, 4, INK);
        }
        drawTriangleDown(g, cx, cy - r + 28, 6, INK);

        float zMil = CannonScopeBallistics.milAt(table, rangeZero);
        float mMax = milMax(table);
        int rr = (int) (r * 0.78f);
        int[] steps = CannonScopeBallistics.rangeSteps();
        for (int range : steps) {
            float mil = CannonScopeBallistics.milAt(table, range);
            float deg = dialAngleDeg(mil, zMil, mMax);
            drawDialTick(g, font, cx, cy, rr, deg, range, range == rangeZero);
        }
        drawCircleTicks(g, cx, cy, (int) (r * 0.88f), 72, INK_SOFT);
    }

    // ───────────────────── 德 · 88 ─────────────────────

    private static void drawGerman88(GuiGraphics g, Font font, int cx, int cy, int r,
                                     float[] table, int rangeZero, int aimOy) {
        int ay = cy + aimOy;
        drawTriangleOutline(g, cx, ay + 1, 9, INK);
        for (int i = 1; i <= 3; i++) {
            int dx = 12 + i * 10;
            drawChevron(g, cx - dx, ay + 3, 4, INK);
            drawChevron(g, cx + dx, ay + 3, 4, INK);
        }
        drawTriangleDown(g, cx, cy - r + 26, 7, INK);

        float zMil = CannonScopeBallistics.milAt(table, rangeZero);
        float mMax = milMax(table);
        int rr = (int) (r * 0.80f);
        for (int range : CannonScopeBallistics.rangeSteps()) {
            float mil = CannonScopeBallistics.milAt(table, range);
            float deg = dialAngleDeg(mil, zMil, mMax);
            drawDialTick(g, font, cx, cy, rr, deg, range, range == rangeZero);
        }
    }

    private static void drawDialTick(GuiGraphics g, Font font, int cx, int cy, int radius,
                                     float deg, int range, boolean highlight) {
        double rad = Math.toRadians(deg);
        int x = cx + (int) Math.round(Math.cos(rad) * radius);
        int y = cy + (int) Math.round(Math.sin(rad) * radius);
        int ix = cx + (int) Math.round(Math.cos(rad) * (radius - (highlight ? 10 : 6)));
        int iy = cy + (int) Math.round(Math.sin(rad) * (radius - (highlight ? 10 : 6)));
        int col = highlight ? 0xFF202020 : INK;
        g.fill(Math.min(x, ix), Math.min(y, iy), Math.max(x, ix) + 1, Math.max(y, iy) + 1, col);
        g.fill(x - 1, y - 1, x + 2, y + 2, col);
        String num = Integer.toString(range);
        int tx = cx + (int) Math.round(Math.cos(rad) * (radius - 16)) - font.width(num) / 2;
        int ty = cy + (int) Math.round(Math.sin(rad) * (radius - 16)) - 3;
        g.drawString(font, num, tx, ty, highlight ? 0xFF000000 : INK, false);
    }

    // ───────────────────── 苏 · TSh ─────────────────────

    private static void drawSovietTsh(GuiGraphics g, Font font, int cx, int cy, int sh, float fov,
                                      float[] table, int rangeZero, int aimOy) {
        int half = Math.min(cy, sh - cy) * 72 / 100;
        for (int y = cy - half; y <= cy + half; y += 4) {
            g.fill(cx, y, cx + 1, Math.min(y + 2, cy + half), INK_SOFT);
        }
        for (int range : CannonScopeBallistics.rangeSteps()) {
            if (range == 0) continue;
            float mil = CannonScopeBallistics.milAt(table, range);
            int y = cy + CannonScopeBallistics.aimOffsetPx(mil, sh, fov);
            if (y < cy - half || y > cy + half) continue;
            int w = 8 + range / 20;
            boolean hi = range == rangeZero;
            int col = hi ? 0xFF000000 : INK;
            g.fill(cx - w, y, cx - 3, y + 1, col);
            g.fill(cx + 4, y, cx + w + 1, y + 1, col);
            String n = Integer.toString(range);
            g.drawString(font, n, cx - w - font.width(n) - 2, y - 3, col, false);
            g.drawString(font, n, cx + w + 3, y - 3, col, false);
        }
        int ay = cy + aimOy;
        g.fill(cx - 14, ay, cx + 15, ay + 1, INK);
        g.fill(cx - 1, ay - 1, cx + 2, ay + 2, INK);
    }

    private static void drawUsM70(GuiGraphics g, Font font, int cx, int cy, int sh, float fov, int r,
                                  float[] table, int rangeZero, int aimOy) {
        int half = (int) (r * 0.70f);
        int ay = cy + aimOy;
        float ppm = CannonScopeBallistics.pxPerMil(sh, fov);
        g.fill(cx - half, ay, cx + half + 1, ay + 1, INK);
        g.fill(cx, ay - 8, cx + 1, ay + 9, INK);
        int[] mils = {8, 16, 24, 32, 40, 48};
        for (int m : mils) {
            int dx = Math.round(m * ppm);
            if (dx > half - 8) continue;
            g.fill(cx + dx, ay - 4, cx + dx + 1, ay + 5, INK);
            g.fill(cx - dx, ay - 4, cx - dx + 1, ay + 5, INK);
            String n = Integer.toString(m);
            g.drawString(font, n, cx + dx - font.width(n) / 2, ay + 7, INK, false);
            g.drawString(font, n, cx - dx - font.width(n) / 2, ay + 7, INK, false);
        }
        for (int range : CannonScopeBallistics.rangeSteps()) {
            if (range == 0) continue;
            float mil = CannonScopeBallistics.milAt(table, range);
            int y = cy + CannonScopeBallistics.aimOffsetPx(mil, sh, fov);
            if (Math.abs(y - cy) > half) continue;
            boolean hi = range == rangeZero;
            g.fill(cx + half - 18, y, cx + half - 4, y + 1, hi ? 0xFF000000 : INK_SOFT);
            g.drawString(font, Integer.toString(range), cx + half - 2, y - 3, hi ? 0xFF000000 : INK_SOFT, false);
        }
    }

    // ───────────────────── 美 · 望远十字 ─────────────────────

    private static void drawUsTel(GuiGraphics g, Font font, int cx, int cy, int r, int aimOy) {
        int half = (int) (r * 0.65f);
        int gap = 4;
        int ay = cy + aimOy;
        g.fill(cx - half, ay, cx - gap, ay + 1, INK);
        g.fill(cx + gap + 1, ay, cx + half + 1, ay + 1, INK);
        g.fill(cx, ay - half, cx + 1, ay - gap, INK);
        g.fill(cx, ay + gap + 1, cx + 1, ay + half + 1, INK);
        g.fill(cx - 1, ay - 1, cx + 2, ay + 2, INK);

        for (int i = 1; i <= 4; i++) {
            int dx = 14 * i;
            int h = 3 + i;
            g.fill(cx + dx, ay - h, cx + dx + 1, ay + h + 1, INK);
            g.fill(cx - dx, ay - h, cx - dx + 1, ay + h + 1, INK);
        }
        for (int i = 1; i <= 5; i++) {
            int dy = 12 * i;
            g.fill(cx - 3, ay + dy, cx + 4, ay + dy + 1, INK);
            g.fill(cx - 2, ay - dy, cx + 3, ay - dy + 1, INK_SOFT);
        }
    }

    private static void drawCircleTicks(GuiGraphics g, int cx, int cy, int radius, int count, int color) {
        for (int i = 0; i < count; i++) {
            double ang = i * (Math.PI * 2.0 / count);
            int x = cx + (int) Math.round(Math.cos(ang) * radius);
            int y = cy + (int) Math.round(Math.sin(ang) * radius);
            g.fill(x, y, x + 1, y + 1, color);
        }
    }

    private static void drawTriangleUp(GuiGraphics g, int cx, int cy, int half, int color) {
        for (int row = 0; row < half * 2; row++) {
            int w = Math.max(1, row);
            g.fill(cx - w / 2, cy - half + row, cx - w / 2 + w, cy - half + row + 1, color);
        }
    }

    private static void drawTriangleDown(GuiGraphics g, int cx, int cy, int half, int color) {
        for (int row = 0; row < half * 2; row++) {
            int w = Math.max(1, half * 2 - row);
            g.fill(cx - w / 2, cy + row, cx - w / 2 + w, cy + row + 1, color);
        }
    }

    private static void drawTriangleOutline(GuiGraphics g, int cx, int cy, int half, int color) {
        int topY = cy - half;
        int botY = cy + half;
        int leftX = cx - half;
        int rightX = cx + half;
        for (int i = 0; i <= half * 2; i++) {
            float t = i / (float) (half * 2);
            int x = (int) (cx + (leftX - cx) * t);
            int y = (int) (topY + (botY - topY) * t);
            g.fill(x, y, x + 1, y + 1, color);
            x = (int) (cx + (rightX - cx) * t);
            g.fill(x, y, x + 1, y + 1, color);
        }
        g.fill(leftX, botY, rightX + 1, botY + 1, color);
    }

    private static void drawChevron(GuiGraphics g, int cx, int cy, int s, int color) {
        g.fill(cx - s, cy, cx, cy + 1, color);
        g.fill(cx, cy, cx + s + 1, cy + 1, color);
        g.fill(cx - 1, cy - s, cx + 1, cy, color);
    }
    /**
     * CREW-P3S (card 3.1: shared scope rendering, only added to): the scope's vignette alone, the geometry {@link #renderBattery}
     * draws it with.
     */
    public static void renderVignette(GuiGraphics g, Minecraft mc) {
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        drawVignette(g, sw, sh, sw / 2, sh / 2, Math.min(sw, sh) * 46 / 100);
    }

    /**
     * CREW-P3S (card 3.1, only added): {@link #renderBattery}'s reticle and range marks without its vignette, so the crew sight
     * can draw them at its own shader colour (mouse aim: dimmed, review M4') - the vignette resets the shader colour to opaque,
     * and the reticle's fills / text flush batch by batch as their render type changes. Same drawing as renderBattery.
     */
    public static void renderBatteryReticle(GuiGraphics g, Minecraft mc, String reticleId,
                                            float[] table, float zeroMil, float fovDeg, int rangeZero) {
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int cx = sw / 2;
        int cy = sh / 2;
        int radius = Math.min(sw, sh) * 46 / 100;
        int aimOy = CannonScopeBallistics.aimOffsetPx(zeroMil, sh, fovDeg);
        String id = CannonScopeSettings.normalizeReticle(reticleId);
        if (id.startsWith("tex:")) {
            tryDrawCustom(g, cx, cy + aimOy, radius, id.substring(4));
            return;
        }
        switch (id) {
            case CannonScopeSettings.RETICLE_DE_88 -> drawGerman88(g, mc.font, cx, cy, radius, table, rangeZero, aimOy);
            case CannonScopeSettings.RETICLE_SU_TSH -> drawSovietTsh(g, mc.font, cx, cy, sh, fovDeg, table, rangeZero, aimOy);
            case CannonScopeSettings.RETICLE_US_M70 -> drawUsM70(g, mc.font, cx, cy, sh, fovDeg, radius, table, rangeZero, aimOy);
            case CannonScopeSettings.RETICLE_US_TEL -> drawUsTel(g, mc.font, cx, cy, radius, aimOy);
            default -> drawGermanTzf(g, mc.font, cx, cy, radius, table, rangeZero, aimOy);
        }
    }
}
