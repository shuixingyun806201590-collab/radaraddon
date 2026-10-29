package com.yourname.radaraddon.client.lesson;

import com.yourname.radaraddon.client.screen.EcsLayout;
import com.yourname.radaraddon.client.screen.EcsUi;
import com.yourname.radaraddon.ecs2.EcsDoctrine;
import com.yourname.radaraddon.ecs2.EcsShooterKind;
import com.yourname.radaraddon.ecs2.EcsThreatClass;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 思索 ECS-2 防御控制台：版面用真机的 {@link EcsLayout}（640×400），字样照 {@code MissileWarningScreen}：
 * 标题「ECS-2 防御控制台 · 模式」、页签 态势/准则/武器/天线/日志、模式键 观察/手动/半自动/全自动、状态行、
 * 底栏 电源 / 交战所选 / 全部确认 / − + / 回中 / 底图，天线页 一键绑定推荐 / 共享绑定 / 独占绑定 / 解除绑定。
 * vals：page(0 态势 1 准则 2 武器 3 天线)、mode(0-3)、pw、bound、threat、card、ciwsvs、armed(武器已发现)。必须顶层类。
 */
public final class LessonEcsPainter {

    public static final int NW = 640;
    public static final int NH = 400;

    private static final String[] PAGES = {"态势", "准则", "武器", "天线", "日志"};
    private static final String[] MODES = {"观察", "手动", "半自动", "全自动"};
    private static final String[] TITLES = {"仅观察", "手动", "半自动", "全自动"};

    private LessonEcsPainter() {}

    public static boolean uses(LessonPlayer p) {
        return p != null && "ecs".equals(p.gui);
    }

    private static EcsLayout layout() {
        return new EcsLayout(0, 0, NW, NH);
    }

    public static void paintNative(GuiGraphics g, Font font, LessonPlayer p) {
        EcsLayout L = layout();
        int mode = Math.max(0, Math.min(3, p.num("mode", 3)));
        int page = Math.max(0, Math.min(4, p.num("page", 0)));
        boolean pw = p.on("pw");
        EcsUi.milFrame(g, L.x(), L.y(), L.w(), L.h());
        EcsUi.text(g, font, "ECS-2  防御控制台  ·  " + TITLES[mode], L.x() + 8, L.y() + 4, L.w() - 40, EcsUi.PHOS);
        LessonUiKit.ecs(g, font, L.x() + L.w() - 16, L.y() + 1, 14, EcsLayout.KEY_H, "×", false, EcsUi.PHOS);
        int tw = Math.max(34, Math.min(52, (L.bodyW() - 10) / 10));
        for (int i = 0; i < PAGES.length; i++) {
            LessonUiKit.ecs(g, font, L.bodyX() + i * (tw + 3), L.tabsY(), tw, EcsLayout.KEY_H, PAGES[i], i == page, EcsUi.PHOS);
        }
        int mw = Math.max(34, Math.min(50, (L.bodyW() - 10) / 10));
        int mx0 = L.bodyX() + L.bodyW() - 4 * (mw + 3) - 20;
        int[] acc = {EcsUi.MUTED, EcsUi.CYAN, EcsUi.AMBER, EcsUi.WARN};
        for (int i = 0; i < MODES.length; i++) {
            LessonUiKit.ecs(g, font, mx0 + i * (mw + 3), L.modeY(), mw, EcsLayout.KEY_H, MODES[i], i == mode, acc[i]);
        }
        status(g, font, p, L, pw);
        switch (page) {
            case 1 -> doctrine(g, font, p, L);
            case 2 -> weapons(g, font, p, L);
            case 3 -> antenna(g, font, p, L);
            default -> situation(g, font, p, L, mode);
        }
        bar(g, font, p, L, pw, page);
        LessonUiKit.keycap(g, font, p, NW);
    }

    private static String sensor(LessonPlayer p, boolean pw) {
        if (!pw) return "控制台已关机";
        if (!p.on("bound")) return "未绑定雷达天线 · 天线页一键绑定";
        return "雷达在线 · BRAVO";
    }

    private static boolean live(LessonPlayer p) {
        return p.on("pw") && p.on("bound");
    }

    private static void status(GuiGraphics g, Font font, LessonPlayer p, EcsLayout L, boolean pw) {
        int x = L.bodyX();
        int y = L.statusY();
        int w = L.bodyW();
        g.fill(x, y, x + w, y + 12, EcsUi.PANEL);
        int cx = x + 2;
        cx += EcsUi.lamp(g, font, cx, y + 1, live(p) ? "RADAR" : "NO RDR", live(p) ? EcsUi.PHOS : EcsUi.AMBER, true);
        boolean threat = live(p) && p.on("threat");
        cx += EcsUi.lamp(g, font, cx, y + 1, threat ? "来袭" : "静默", threat ? EcsUi.AMBER : EcsUi.PHOS, threat);
        if (p.on("card") && p.num("mode", 3) == 2) {
            cx += EcsUi.lamp(g, font, cx, y + 1, "待确认 1", EcsUi.AMBER, LessonUiKit.blink(p, 8));
        }
        String ready = p.on("armed") ? "V8 S0 C1 R0" : "V0 S0 C0 R0";
        int rw = font.width(ready);
        EcsUi.text(g, font, sensor(p, pw), cx + 2, y + 2, Math.max(0, w - (cx - x) - rw - 10), live(p) ? EcsUi.TEXT : EcsUi.AMBER);
        EcsUi.textRight(g, font, ready, x + w - 3, y + 2, EcsUi.MUTED);
    }

    private static void situation(GuiGraphics g, Font font, LessonPlayer p, EcsLayout L, int mode) {
        int px = L.ppiX();
        int py = L.ppiY();
        int ps = L.ppiSize();
        g.fill(px, py, px + ps, py + ps, EcsUi.SCOPE);
        int cx = px + ps / 2;
        int cy = py + ps / 2;
        int r = ps / 2 - 4;
        EcsUi.circle(g, cx, cy, r, EcsUi.alpha(EcsUi.FRIEND, 0x90));
        EcsUi.dashedCircle(g, cx, cy, r * 380 / 1000, EcsUi.alpha(EcsUi.CYAN, 0xA0), 4, 3);
        EcsUi.dashedCircle(g, cx, cy, r * 180 / 1000, EcsUi.alpha(EcsUi.WARN, 0xA0), 4, 3);
        EcsUi.line(g, cx - r, cy, cx + r, cy, EcsUi.GRID);
        EcsUi.line(g, cx, cy - r, cx, cy + r, EcsUi.GRID);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, EcsUi.PHOS);
        EcsUi.text(g, font, "1.0k", cx + r - 24, cy + 2, 30, EcsUi.MUTED);
        boolean threat = live(p) && p.on("threat");
        int tx = cx + r * 55 / 100 - (p.tick % 300) * r / 1200;
        int ty = cy - r * 50 / 100 + (p.tick % 300) * r / 1300;
        if (threat) {
            EcsUi.symbol(g, EcsThreatClass.ANTI_SHIP, tx, ty, EcsUi.WARN);
            EcsUi.dashed(g, tx, ty, cx, cy, EcsUi.alpha(EcsUi.WARN, 0x80), 3, 3);
            EcsUi.text(g, font, "ASM", tx + 6, ty - 4, 30, EcsUi.WARN);
        }
        if (!L.side()) return;
        int sx = L.sideX();
        int sw = L.sideW();
        EcsUi.group(g, font, sx, L.bodyY() + 4, sw, L.ladderH() - 4, "威胁梯 " + (threat ? 1 : 0));
        int top = L.bodyY() + 9;
        if (!threat) {
            EcsUi.text(g, font, live(p) ? "无已测来袭目标" : "先接通有效雷达天线", sx + 6, top + 4, sw - 12, EcsUi.MUTED);
        } else {
            g.fill(sx + 2, top, sx + sw - 2, top + 21, 0x4430A050);
            EcsUi.symbol(g, EcsThreatClass.ANTI_SHIP, sx + 7, top + 5, EcsUi.WARN);
            EcsUi.text(g, font, "ASM 7F3A  1.4k", sx + 13, top + 1, sw - 60, EcsUi.TEXT);
            EcsUi.textRight(g, font, "9s", sx + sw - 5, top + 1, EcsUi.WARN);
            EcsUi.bar(g, sx + 13, top + 10, sw - 20, 2, 0.3, EcsUi.FRIEND);
            int cx2 = sx + 13 + EcsUi.chip(g, font, sx + 13, top + 12, EcsShooterKind.VLS, mode == 3);
            EcsUi.text(g, font, mode == 3 ? "交战中" : "本拍发射", cx2 + 2, top + 13, sw - 40, EcsUi.AMBER);
        }
        int cy0 = L.cardsY();
        int ch = L.cardsH();
        boolean semi = mode == 2;
        boolean card = semi && threat && p.on("card");
        EcsUi.group(g, font, sx, cy0 + 4, sw, ch - 4, semi ? "推荐方案 " + (card ? 1 : 0) : "推荐方案");
        int ct = cy0 + 9;
        if (!card) {
            String hint = semi ? "无待确认方案 · 近防炮始终自动" : mode == 3 ? "全自动：按准则直接发射"
                    : mode == 1 ? "手动：选目标后按“交战所选”" : "仅观察：不发射";
            EcsUi.text(g, font, hint, sx + 6, ct + 4, sw - 12, EcsUi.MUTED);
            return;
        }
        g.fill(sx + 3, ct, sx + sw - 3, ct + 26, 0x30E8A830);
        EcsUi.frame(g, sx + 3, ct, sw - 6, 26, EcsUi.AMBER);
        int kx = sx + 6 + EcsUi.chip(g, font, sx + 6, ct + 3, EcsShooterKind.VLS, false);
        EcsUi.text(g, font, EcsShooterKind.VLS.label + " → ASM 7F3A", kx + 2, ct + 3, sw - (kx - sx) - 8, EcsUi.TEXT);
        int bw = Math.max(26, (sw - 16) / 3);
        String[] labels = {"确认", "改派", "否决"};
        int[] colors = {EcsUi.PHOS, EcsUi.CYAN, EcsUi.WARN};
        for (int b = 0; b < 3; b++) {
            int bx = sx + 6 + b * (bw + 2);
            g.fill(bx, ct + 16, bx + bw, ct + 25, EcsUi.alpha(colors[b], 0x30));
            EcsUi.frame(g, bx, ct + 16, bw, 9, colors[b]);
            g.drawString(font, labels[b], bx + (bw - font.width(labels[b])) / 2, ct + 17, colors[b], false);
        }
    }

    private static void doctrine(GuiGraphics g, Font font, LessonPlayer p, EcsLayout L) {
        int x = L.bodyX();
        int y = L.bodyY();
        int w = L.bodyW();
        int h = L.bodyH();
        int pv = Math.min(h, (int) (w * 0.36));
        int cx0 = x + pv / 2;
        int cy0 = y + h / 2;
        g.fill(x, y + (h - pv) / 2, x + pv, y + (h + pv) / 2, EcsUi.SCOPE);
        EcsUi.circle(g, cx0, cy0, pv / 2 - 4, EcsUi.alpha(EcsUi.CYAN, 0xA0));
        EcsUi.circle(g, cx0, cy0, (pv / 2 - 4) * 180 / 380, EcsUi.alpha(EcsUi.WARN, 0xA0));
        int cx = x + pv + 6;
        int cw = w - pv - 6;
        int yy = y + 2;
        EcsUi.text(g, font, "预设", cx + 2, yy + 2, 30, EcsUi.MUTED);
        int pw = Math.max(36, (cw - 34 - 12) / 5);
        for (int i = 0; i < 4; i++) {
            LessonUiKit.pill(g, font, cx + 32 + i * (pw + 3), yy, pw, EcsDoctrine.PRESET_LABELS[i], i == 1, EcsUi.PHOS);
        }
        LessonUiKit.pill(g, font, cx + 32 + 4 * (pw + 3), yy, Math.max(30, cw - 34 - 4 * (pw + 3) - 2), "另存自定义", false, EcsUi.AMBER);
        yy += 18;
        yy = slider(g, font, cx, yy, cw, "外层·舰空", new EcsDoctrine().outerR, 480, EcsDoctrine.OUTER_MAX, EcsUi.FRIEND);
        yy = slider(g, font, cx, yy, cw, "中层·垂发", new EcsDoctrine().midR, 200, EcsDoctrine.VLS_SEEK_LIMIT, EcsUi.CYAN);
        yy = slider(g, font, cx, yy, cw, "内层·近防", EcsDoctrine.CIWS_RANGE, 40, EcsDoctrine.CIWS_RANGE + 120, EcsUi.WARN);
        EcsUi.text(g, font, "垂发拦截弹导引头 400 格外丢锁，中层最大 400", cx + 2, yy, cw - 4, 0xFF2F5A3C);
        yy += 16;
        EcsDoctrine d = new EcsDoctrine();
        String[][] opts = {
                {"交战优先", d.priority.label}, {"武器状态", d.status.label}, {"每威胁弹数", d.shots + " 发"},
                {"射法", d.shootLookShoot ? "射-看-射" : "连射"}, {"弹药保留", d.reserve + " 发自卫"},
                {"超时自动", d.autoConfirmSec == 0 ? "关（等确认）" : d.autoConfirmSec + " 秒"},
                {"近防炮", d.ciwsAlwaysAuto ? "始终自动" : "随模式"}, {"保护范围", d.protectR == 0 ? "本舰" : "半径 " + d.protectR},
                {"搜索半径", "1000 格"}, {"近防打敌舰", p.on("ciwsvs") ? "开" : "关"}};
        int colW = (cw - 4) / 2;
        for (int i = 0; i < opts.length; i++) {
            int ox = cx + 2 + (i % 2) * colW;
            int oy = yy + (i / 2) * 14;
            boolean hot = i == opts.length - 1 && p.on("ciwsvs_hl");
            EcsUi.text(g, font, opts[i][0], ox, oy + 2, 56, hot ? EcsUi.AMBER : EcsUi.MUTED);
            LessonUiKit.pill(g, font, ox + 58, oy, Math.max(30, colW - 62), opts[i][1], hot, EcsUi.AMBER);
        }
        yy += 5 * 14 + 2;
        EcsUi.text(g, font, "受控武器", cx + 2, yy + 2, 56, EcsUi.MUTED);
        int kx = cx + 60;
        for (EcsShooterKind k : EcsShooterKind.values()) {
            int kw = font.width(k.label) + 10;
            LessonUiKit.pill(g, font, kx, yy, kw, k.label, true, EcsUi.kindColor(k));
            kx += kw + 3;
        }
    }

    private static int slider(GuiGraphics g, Font font, int x, int y, int w, String label, int value, int min, int max, int color) {
        EcsUi.text(g, font, label, x + 2, y + 1, 54, EcsUi.TEXT);
        int tx = x + 58;
        int tw = Math.max(20, w - 58 - 44);
        g.fill(tx, y + 5, tx + tw, y + 7, 0xFF0A1810);
        int kx = tx + (int) Math.round((value - min) / (double) (max - min) * tw);
        g.fill(tx, y + 5, kx, y + 7, EcsUi.alpha(color, 0xC0));
        g.fill(kx - 2, y + 1, kx + 3, y + 11, color);
        EcsUi.textRight(g, font, EcsUi.range(value), x + w - 3, y + 1, color);
        return y + 14;
    }

    private static void weapons(GuiGraphics g, Font font, LessonPlayer p, EcsLayout L) {
        int x = L.bodyX();
        int y = L.bodyY();
        int w = L.bodyW();
        boolean armed = p.on("armed");
        EcsUi.text(g, font, "受控武器 " + (armed ? 2 : 0) + "  ·  点格子启用/停用  ·  垂发 " + (armed ? 8 : 0)
                + " 舰空 0 近防 " + (armed ? 1 : 0) + " 武器站 0", x + 2, y + 1, w - 4, EcsUi.TEXT);
        int top = y + 12;
        if (!armed) {
            EcsUi.text(g, font, "本舰附近未发现受控武器 · 垂发头、舰队防空发射器、近防炮、遥控武器站需在控制台 3 区块内同船",
                    x + 4, top + 6, w - 8, EcsUi.AMBER);
            return;
        }
        cell(g, font, x, top, 150, 46, EcsShooterKind.VLS, "VLS 反导发射单元 ×8", "弹 8/8", 1.0);
        cell(g, font, x + 154, top, 150, 46, EcsShooterKind.CIWS, "近防炮 CIWS", "弹 256", 1.0);
    }

    private static void cell(GuiGraphics g, Font font, int x, int y, int w, int h, EcsShooterKind k, String label,
                             String ammo, double frac) {
        int c = EcsUi.kindColor(k);
        g.fill(x, y, x + w, y + h, 0xFF06120C);
        EcsUi.frame(g, x, y, w, h, EcsUi.alpha(c, 0xC0));
        EcsUi.chip(g, font, x + 3, y + 3, k, true);
        EcsUi.text(g, font, label, x + 15, y + 3, w - 18, EcsUi.TEXT);
        EcsUi.text(g, font, ammo, x + 4, y + 14, w / 2, EcsUi.PHOS);
        EcsUi.textRight(g, font, "就绪", x + w - 4, y + 14, EcsUi.MUTED);
        EcsUi.bar(g, x + 4, y + 25, w - 30, 3, frac, c);
        EcsUi.bar(g, x + 4, y + 30, w - 30, 2, 1.0, EcsUi.PHOS);
        EcsUi.circle(g, x + w - 13, y + 31, 8, EcsUi.alpha(c, 0x60));
    }

    private static void antenna(GuiGraphics g, Font font, LessonPlayer p, EcsLayout L) {
        int x = L.bodyX();
        int y = L.bodyY();
        int w = L.bodyW();
        boolean bound = p.on("bound");
        EcsUi.text(g, font, "雷达天线 · " + (bound ? "BRAVO" : "未绑定") + "  " + sensor(p, p.on("pw")) + (bound ? " · OK" : ""),
                x + 2, y + 1, w - 4, live(p) ? EcsUi.PHOS : EcsUi.AMBER);
        int pv = (int) (w * 0.32);
        int lw = w - pv - 6;
        int ry = y + 13;
        g.fill(x + 1, ry, x + lw - 1, ry + 22, bound ? 0x4030A050 : 0x2A3CFF6A);
        EcsUi.frame(g, x + 1, ry, lw - 2, 22, EcsUi.PHOS);
        EcsUi.lamp(g, font, x + lw - 34, ry + 1, "推荐", EcsUi.PHOS, true);
        EcsUi.text(g, font, "BRAVO" + (bound ? " · 已绑定" : "") + "  1.5k 格 · 360°", x + 4, ry + 1, lw - 44,
                bound ? EcsUi.PHOS : EcsUi.TEXT);
        EcsUi.text(g, font, "12 格 · 本舰 · 馈源正常 · 可用", x + 4, ry + 12, lw - 60, EcsUi.MUTED);
        int px = x + w - pv;
        g.fill(px, ry, px + pv, ry + pv, EcsUi.SCOPE);
        EcsUi.circle(g, px + pv / 2, ry + pv / 2, pv / 2 - 6, EcsUi.alpha(EcsUi.PHOS, 0xB0));
        EcsUi.text(g, font, "覆盖 1.5k", px + 3, ry + 3, pv - 6, EcsUi.PHOS);
        int ay = L.barY() - EcsLayout.KEY_H - 4;
        int gap = 3;
        int aw = Math.max(40, (L.bodyW() - 4 * gap - 70) / 4);
        LessonUiKit.edit(g, font, x, ay, 66, EcsLayout.KEY_H, bound ? "" : "", false);
        LessonUiKit.ecs(g, font, x + 70, ay, aw, EcsLayout.KEY_H, "一键绑定推荐", p.on("bindhl"), EcsUi.PHOS);
        LessonUiKit.ecs(g, font, x + 70 + (aw + gap), ay, aw, EcsLayout.KEY_H, "共享绑定", false, EcsUi.PHOS);
        LessonUiKit.ecs(g, font, x + 70 + 2 * (aw + gap), ay, aw, EcsLayout.KEY_H, "独占绑定", false, EcsUi.PHOS);
        LessonUiKit.ecs(g, font, x + 70 + 3 * (aw + gap), ay, aw, EcsLayout.KEY_H, "解除绑定", false, EcsUi.PHOS);
    }

    private static void bar(GuiGraphics g, Font font, LessonPlayer p, EcsLayout L, boolean pw, int page) {
        int by = L.barY();
        int bx = L.bodyX();
        int gap = 3;
        int slot = Math.max(28, (L.bodyW() - 6 * gap) / 7);
        LessonUiKit.ecs(g, font, bx, by, slot, EcsLayout.KEY_H, pw ? "已开机" : "已关机", pw, EcsUi.PHOS);
        if (page == 0) {
            LessonUiKit.ecs(g, font, bx + (slot + gap), by, slot, EcsLayout.KEY_H, "交战所选", false, EcsUi.PHOS);
            boolean semiCard = p.num("mode", 3) == 2 && p.on("card");
            LessonUiKit.ecs(g, font, bx + 2 * (slot + gap), by, slot * 2 + gap, EcsLayout.KEY_H,
                    semiCard ? "全部确认 1" : "全部确认", semiCard && p.on("confirmhl"), EcsUi.AMBER);
            LessonUiKit.ecs(g, font, bx + 4 * (slot + gap), by, (slot - gap) / 2, EcsLayout.KEY_H, "−", false, EcsUi.PHOS);
            LessonUiKit.ecs(g, font, bx + 4 * (slot + gap) + (slot + gap) / 2, by, (slot - gap) / 2, EcsLayout.KEY_H, "+", false, EcsUi.PHOS);
            LessonUiKit.ecs(g, font, bx + 5 * (slot + gap), by, slot, EcsLayout.KEY_H, "回中", false, EcsUi.PHOS);
            LessonUiKit.ecs(g, font, bx + 6 * (slot + gap), by, L.bodyX() + L.bodyW() - (bx + 6 * (slot + gap)),
                    EcsLayout.KEY_H, "底图 关", false, EcsUi.PHOS);
        }
    }

    /** 假鼠标落点（归一化）。 */
    public static float[] at(String id) {
        EcsLayout L = layout();
        int tw = Math.max(34, Math.min(52, (L.bodyW() - 10) / 10));
        int mw = Math.max(34, Math.min(50, (L.bodyW() - 10) / 10));
        int mx0 = L.bodyX() + L.bodyW() - 4 * (mw + 3) - 20;
        int slot = Math.max(28, (L.bodyW() - 18) / 7);
        int aw = Math.max(40, (L.bodyW() - 12 - 70) / 4);
        return switch (id) {
            case "power" -> n(L.bodyX() + slot / 2, L.barY() + 7);
            case "confirm" -> n(L.bodyX() + 2 * (slot + 3) + slot, L.barY() + 7);
            case "tab_doctrine" -> n(L.bodyX() + (tw + 3) + tw / 2, L.tabsY() + 7);
            case "tab_weapons" -> n(L.bodyX() + 2 * (tw + 3) + tw / 2, L.tabsY() + 7);
            case "tab_antenna" -> n(L.bodyX() + 3 * (tw + 3) + tw / 2, L.tabsY() + 7);
            case "tab_situation" -> n(L.bodyX() + tw / 2, L.tabsY() + 7);
            case "mode_semi" -> n(mx0 + 2 * (mw + 3) + mw / 2, L.modeY() + 7);
            case "mode_auto" -> n(mx0 + 3 * (mw + 3) + mw / 2, L.modeY() + 7);
            case "bind" -> n(L.bodyX() + 70 + aw / 2, L.barY() - EcsLayout.KEY_H - 4 + 7);
            case "ciwsvs" -> {
                int pv = Math.min(L.bodyH(), (int) (L.bodyW() * 0.36));
                int cw = L.bodyW() - pv - 6;
                int colW = (cw - 4) / 2;
                yield n(L.bodyX() + pv + 6 + 2 + colW + 58 + 20, L.bodyY() + 2 + 18 + 42 + 16 + 4 * 14 + 6);
            }
            default -> new float[]{-1f, -1f};
        };
    }

    private static float[] n(int x, int y) {
        return new float[]{x / (float) NW, y / (float) NH};
    }
}
