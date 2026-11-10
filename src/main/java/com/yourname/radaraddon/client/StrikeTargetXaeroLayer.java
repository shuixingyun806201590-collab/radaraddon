package com.yourname.radaraddon.client;

import com.yourname.radaraddon.campaign.client.ThreatCanvas;
import com.yourname.radaraddon.company.strike.StrikeTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 用户 11-10：在 Xaero 世界地图上画轰炸合同的目标——目标城的城圈（虚线红圈 + 城名），目标框（红色半透明填充 + 描边），
 * 框心十字和“轰炸目标 代号”。由 StrikeZoneXaeroOverlay 在 GuiMap 上以同一套相机参数调用；只画主世界。客户端顶层类。
 */
public final class StrikeTargetXaeroLayer {

    private static final int RED = 0xFF3B2E, PALE = 0xFFB0A0;

    private StrikeTargetXaeroLayer() {}

    public static void paint(GuiGraphics g, Font font, int w, int h, double camX, double camZ, double px, double div) {
        Minecraft mc = Minecraft.getInstance();
        List<StrikeTarget> ts = StrikeTargetClient.targets();
        if (ts.isEmpty() || mc.level == null || mc.level.dimension() != Level.OVERWORLD) return;
        if (!(px > 1e-9) || !(div > 0)) return;
        float minPx = (float) (1.0 / mc.getWindow().getGuiScale());
        ThreatCanvas c = new ThreatCanvas(g.pose().last().pose(), minPx);
        c.begin();
        for (StrikeTarget t : ts) {
            double cx = sx(t.cityX + .5, w, camX, px, div), cy = sy(t.cityZ + .5, h, camZ, px, div);
            double cr = Math.max(4, t.cityRadius / div * px);
            dashedCircle(c, cx, cy, cr, RED);
            int n = t.verts();
            double[] poly = new double[n * 2];
            for (int i = 0; i < n; i++) {
                poly[2 * i] = sx(t.px[i], w, camX, px, div);
                poly[2 * i + 1] = sy(t.pz[i], h, camZ, px, div);
            }
            c.fill(poly, RED, .28f);
            c.stroke(poly, true, 2.0, RED, 1f);
            double bx = sx(t.cx, w, camX, px, div), by = sy(t.cz, h, camZ, px, div);
            c.stroke(new double[]{bx - 6, by, bx + 6, by}, false, 1.4, PALE, 1f);
            c.stroke(new double[]{bx, by - 6, bx, by + 6}, false, 1.4, PALE, 1f);
        }
        c.end();
        for (StrikeTarget t : ts) {
            int bx = (int) Math.round(sx(t.cx, w, camX, px, div)), by = (int) Math.round(sy(t.cz, h, camZ, px, div));
            String l1 = "轰炸目标 " + t.code;
            String l2 = t.label();
            g.drawString(font, l1, bx - font.width(l1) / 2, by + 9, 0xFF000000 | RED, true);
            g.drawString(font, l2, bx - font.width(l2) / 2, by + 19, 0xFFFFFFFF, true);
        }
    }

    private static double sx(double x, int w, double camX, double px, double div) {
        return w * .5 + (x / div - camX) * px;
    }

    private static double sy(double z, int h, double camZ, double px, double div) {
        return h * .5 + (z / div - camZ) * px;
    }

    private static void dashedCircle(ThreatCanvas c, double cx, double cy, double r, int rgb) {
        int seg = 48;
        for (int i = 0; i < seg; i += 2) {
            double a0 = 2 * Math.PI * i / seg, a1 = 2 * Math.PI * (i + 1) / seg;
            c.stroke(new double[]{cx + r * Math.cos(a0), cy + r * Math.sin(a0), cx + r * Math.cos(a1), cy + r * Math.sin(a1)}, false, 1.2, rgb, .85f);
        }
    }
}
