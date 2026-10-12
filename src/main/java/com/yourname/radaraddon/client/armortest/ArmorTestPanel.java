package com.yourname.radaraddon.client.armortest;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * 装甲测试侧栏：弹种按钮 / 装药 / 透视开关 / 穿甲层表。
 */
public final class ArmorTestPanel {

    private ArmorTestPanel() {}

    public static void draw(GuiGraphics g, Font font, ArmorTestController ctrl,
                            int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xEE1A1C20);
        g.fill(x, y, x + 3, y + h, 0xFFD4B45A);
        g.drawString(font, "装甲测试", x + 10, y + 6, 0xFFE6E8EC, false);
        g.drawString(font, "CBC 动量穿甲", x + 10, y + 18, 0xFF9AA0AA, false);
        g.drawString(font, "红配重 橙危重 黄炮座", x + 10, y + 28, 0xFFC8A060, false);

        int ty = y + 42;
        // 透视开关
        drawBtn(g, font, x + 10, ty, w - 20, 14,
                ctrl.xrayEnabled ? "弱点透视：开" : "弱点透视：关",
                ctrl.xrayEnabled ? 0xFF3A5A40 : 0xFF3A3A40, 0xFFE6E8EC);
        ty += 18;

        ArmorShellSpec shell = ctrl.shell();
        g.drawString(font, "弹种", x + 10, ty, 0xFF6A707A, false);
        ty += 11;
        // ◀ 名称 ▶
        drawBtn(g, font, x + 10, ty, 16, 14, "◀", 0xFF2A3038, 0xFFE6E8EC);
        String name = shell == null ? "?" : shell.displayName();
        g.fill(x + 28, ty, x + w - 28, ty + 14, 0xFF2A3038);
        g.drawCenteredString(font, trim(name, 12), x + w / 2, ty + 3, 0xFFE6E8EC);
        drawBtn(g, font, x + w - 26, ty, 16, 14, "▶", 0xFF2A3038, 0xFFE6E8EC);
        ty += 16;

        if (shell != null) {
            g.drawString(font, shell.source()
                            + " pen " + fmt(shell.penetration())
                            + " mass " + fmt(shell.durabilityMass()),
                    x + 10, ty, 0xFF9AA0AA, false);
            ty += 11;
        }

        // 展开弹种列表
        drawBtn(g, font, x + 10, ty, w - 20, 14,
                ctrl.shellListOpen ? "收起弹种列表 ▲" : "展开弹种列表 ▼",
                0xFF2A3540, 0xFFD4B45A);
        ty += 16;

        if (ctrl.shellListOpen) {
            List<ArmorShellSpec> all = ArmorShellCatalog.all();
            int rowH = 12;
            int viewRows = Math.min(6, Math.max(2, (h - (ty - y) - 120) / rowH));
            int maxScroll = Math.max(0, all.size() - viewRows);
            ctrl.shellListScroll = Mth.clamp(ctrl.shellListScroll, 0, maxScroll);
            g.fill(x + 8, ty, x + w - 8, ty + viewRows * rowH + 2, 0xFF15171A);
            for (int i = 0; i < viewRows; i++) {
                int idx = ctrl.shellListScroll + i;
                if (idx >= all.size()) break;
                int ry = ty + 1 + i * rowH;
                boolean sel = idx == ctrl.shellIndex;
                if (sel) g.fill(x + 9, ry, x + w - 9, ry + rowH, 0xFF3A4550);
                ArmorShellSpec s = all.get(idx);
                g.drawString(font, trim(s.displayName(), 14), x + 12, ry + 2,
                        sel ? 0xFFE8C070 : 0xFF9AA0AA, false);
            }
            ty += viewRows * rowH + 6;
        }

        // 装药（大按钮，不用键盘）
        g.drawString(font, "装药(=初速)", x + 10, ty, 0xFF6A707A, false);
        ty += 11;
        int btnW = 28;
        drawBtn(g, font, x + 10, ty, btnW, 16, "-", 0xFF3A4550, 0xFFE6E8EC);
        g.fill(x + 10 + btnW + 4, ty, x + w - 10 - btnW - 4, ty + 16, 0xFF2A3038);
        g.drawCenteredString(font, String.format("%.1f", ctrl.charge),
                x + w / 2, ty + 4, 0xFFE8C070);
        drawBtn(g, font, x + w - 10 - btnW, ty, btnW, 16, "+", 0xFF3A4550, 0xFFE6E8EC);
        ty += 20;

        g.drawString(font, "左键点装甲试射", x + 10, ty, 0xFFD4B45A, false);
        ty += 11;
        g.drawString(font, "右键拖拽旋转", x + 10, ty, 0xFF6A707A, false);
        ty += 14;

        ArmorTestResult r = ctrl.result;
        if (r == null) {
            g.drawString(font, "点击船体表面开炮", x + 10, ty, 0xFF6A707A, false);
            return;
        }

        int statusCol = switch (r.finalOutcome) {
            case PENETRATE -> 0xFF5AD47A;
            case STOP -> 0xFFE06050;
            case BOUNCE -> 0xFFE8C070;
            case SHATTER -> 0xFFFF8090;
            default -> 0xFF9AA0AA;
        };
        g.drawString(font, trim(r.summary, 26), x + 10, ty, statusCol, false);
        ty += 12;

        if (r.behindArmorExplosive > 0.05f) {
            g.drawString(font, String.format("后效≈%.1f 毁%d块",
                    r.behindArmorExplosive, r.broken == null ? 0 : r.broken.size()),
                    x + 10, ty, 0xFFFF9040, false);
            ty += 12;
        }

        g.drawString(font, "层 结果  H/T  动量", x + 10, ty, 0xFF6A707A, false);
        ty += 11;
        int show = Math.min(r.layers.size(), Math.max(1, (h - (ty - y) - 8) / 11));
        int highlight = ctrl.highlightedLayerCount();
        for (int i = 0; i < show; i++) {
            ArmorTestResult.Layer L = r.layers.get(i);
            boolean hi = i < highlight;
            int col = hi ? outcomeColor(L.outcome()) : 0xFF4A5058;
            String line = String.format("%d %s %.1f/%.1f %.0f",
                    i + 1, shortOut(L.outcome()), L.hardness(), L.toughness(), L.momentum());
            g.drawString(font, trim(line, 24), x + 10, ty, col, false);
            ty += 11;
        }
        if (r.layers.size() > show) {
            g.drawString(font, "+" + (r.layers.size() - show) + " 层…", x + 10, ty, 0xFF6A707A, false);
        }
    }

    private static void drawBtn(GuiGraphics g, Font font, int x, int y, int w, int h,
                                String label, int bg, int fg) {
        g.fill(x, y, x + w, y + h, bg);
        g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, fg);
    }

    /**
     * @return true 若点击落在侧栏控件上（应吞掉，不试射）
     */
    public static boolean mouseClicked(ArmorTestController ctrl, int x, int y, int w, int h,
                                       double mx, double my) {
        if (mx < x || my < y || mx >= x + w || my >= y + h) return false;

        int ty = y + 42;
        // 透视
        if (hit(mx, my, x + 10, ty, w - 20, 14)) {
            ctrl.xrayEnabled = !ctrl.xrayEnabled;
            return true;
        }
        ty += 18 + 11; // 弹种 label
        // ◀ ▶
        if (hit(mx, my, x + 10, ty, 16, 14)) {
            ctrl.nextShell(-1);
            return true;
        }
        if (hit(mx, my, x + w - 26, ty, 16, 14)) {
            ctrl.nextShell(1);
            return true;
        }
        // 点名称也展开
        if (hit(mx, my, x + 28, ty, w - 56, 14)) {
            ctrl.shellListOpen = !ctrl.shellListOpen;
            return true;
        }
        ty += 16;
        ArmorShellSpec shell = ctrl.shell();
        if (shell != null) ty += 11;

        if (hit(mx, my, x + 10, ty, w - 20, 14)) {
            ctrl.shellListOpen = !ctrl.shellListOpen;
            return true;
        }
        ty += 16;

        if (ctrl.shellListOpen) {
            List<ArmorShellSpec> all = ArmorShellCatalog.all();
            int rowH = 12;
            int viewRows = Math.min(6, Math.max(2, (h - (ty - y) - 120) / rowH));
            for (int i = 0; i < viewRows; i++) {
                int idx = ctrl.shellListScroll + i;
                if (idx >= all.size()) break;
                int ry = ty + 1 + i * rowH;
                if (hit(mx, my, x + 9, ry, w - 18, rowH)) {
                    ctrl.selectShell(idx);
                    return true;
                }
            }
            ty += viewRows * rowH + 6;
        }

        ty += 11; // 装药 label
        int btnW = 28;
        if (hit(mx, my, x + 10, ty, btnW, 16)) {
            ctrl.adjustCharge(-0.5f);
            return true;
        }
        if (hit(mx, my, x + w - 10 - btnW, ty, btnW, 16)) {
            ctrl.adjustCharge(0.5f);
            return true;
        }
        // 点中间数值条也可调
        int midL = x + 10 + btnW + 4;
        int midR = x + w - 10 - btnW - 4;
        if (hit(mx, my, midL, ty, midR - midL, 16)) {
            double mid = (midL + midR) * 0.5;
            ctrl.adjustCharge(mx < mid ? -0.5f : 0.5f);
            return true;
        }
        return true; // 点在面板空白也吞掉，避免误射
    }

    public static boolean mouseScrolled(ArmorTestController ctrl, int x, int y, int w, int h,
                                        double mx, double my, double delta) {
        if (!ctrl.shellListOpen || mx < x || my < y || mx >= x + w || my >= y + h) return false;
        ctrl.shellListScroll -= (int) Math.signum(delta);
        int max = Math.max(0, ArmorShellCatalog.all().size() - 4);
        ctrl.shellListScroll = Mth.clamp(ctrl.shellListScroll, 0, max);
        return true;
    }

    private static boolean hit(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    private static int outcomeColor(ArmorTestResult.Outcome o) {
        return switch (o) {
            case PENETRATE -> 0xFF5AD47A;
            case STOP -> 0xFFE06050;
            case BOUNCE -> 0xFFE8C070;
            case SHATTER -> 0xFFFF8090;
            default -> 0xFF9AA0AA;
        };
    }

    private static String shortOut(ArmorTestResult.Outcome o) {
        return switch (o) {
            case PENETRATE -> "穿";
            case STOP -> "停";
            case BOUNCE -> "跳";
            case SHATTER -> "碎";
            default -> "?";
        };
    }

    private static String fmt(float v) {
        return String.format("%.2f", v);
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, Math.max(0, max - 1)) + "…";
    }

    public static boolean keyPressed(ArmorTestController ctrl, int key) {
        return false;
    }
}
