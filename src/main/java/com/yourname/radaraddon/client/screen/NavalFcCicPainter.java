package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.client.hmd.StoresVisuals;
import com.yourname.radaraddon.client.worldmap.WorldMapApi;
import com.yourname.radaraddon.client.worldmap.WorldMapEngine;
import com.yourname.radaraddon.navalfc.NavalFcBoard;
import com.yourname.radaraddon.navalfc.NavalFcMission;
import com.yourname.radaraddon.navalfc.NavalFcPlanClick;
import com.yourname.radaraddon.navalfc.NavalFcPylonView;
import com.yourname.radaraddon.navalfc.NavalFcPlotArc;
import com.yourname.radaraddon.navalfc.NavalFcPlotLaser;
import com.yourname.radaraddon.navalfc.NavalFcPlotShell;
import com.yourname.radaraddon.navalfc.NavalFcWeaponIntel;
import com.yourname.radaraddon.network.CbrSyncPacket;
import com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight;
import com.yourname.radaraddon.ordnance.OrdinanceTerrain;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import com.yourname.radaraddon.network.CbrSyncBattery;

/**
 * 舰载射击计算机 / 反炮兵：CIC 标图台。磷光 CRT + NATO 符号 + 扫描余辉。
 */
public final class NavalFcCicPainter {

    public static final int PHOS = RadarWorkstationUi.MIL_PHOS;
    public static final int PHOS_DIM = RadarWorkstationUi.MIL_PHOS_DIM;
    public static final int AMBER = RadarWorkstationUi.MIL_AMBER;
    public static final int WARN = RadarWorkstationUi.MIL_WARN;
    public static final int FRIEND = RadarWorkstationUi.MIL_FRIEND;
    public static final int MUTED = RadarWorkstationUi.MIL_MUTED;
    public static final int TEXT = RadarWorkstationUi.MIL_TEXT;

    public static final int EN = 0xFF14783A;
    public static final int TAB_H = 14;
    public static final int TOOL_H = 20;
    public static final int RACK_H = 18;
    public static final int CARD_H = 72;
    public static final int ICON = 50;
    public static final int MODE_H = 20;
    public static final int WELL_H = 28;
    public static final int PYLON_H = 62;
    public static final int SLIDER_H = 22;
    public static final int BTN_H = 18;
    public static final int BAR_H = 12;

    private NavalFcCicPainter() {}

    public static float pulse() {
        return 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 380.0);
    }

    public static float sweepDeg() {
        return (float) ((System.currentTimeMillis() / 18.0) % 360.0);
    }

    public static void chassis(GuiGraphics g, int x, int y, int w, int h) {
        RadarWorkstationUi.drawMilFrame(g, x, y, w, h);
        RadarGuiTheme.drawScanlines(g, x + 2, y + 17, w - 4, h - 19);
    }

    public static void masthead(GuiGraphics g, Font font, int x, int y, int w,
                                String call, String mode, String cue, int green, int banks, boolean live) {
        int hx = x + 8;
        int hy = y + 5;
        g.drawString(font, call, hx, hy, PHOS, false);
        int lx = hx + font.width(call) + 10;
        boolean blink = ((System.currentTimeMillis() / 420) & 1) == 0;
        int liveCol = live ? (blink ? PHOS : PHOS_DIM) : MUTED;
        g.fill(lx, hy + 2, lx + 6, hy + 8, liveCol);
        g.drawString(font, live ? "LIVE" : "STBY", lx + 8, hy, liveCol, false);
        int sx = lx + 8 + font.width(live ? "LIVE" : "STBY") + 10;
        com.yourname.radaraddon.guidance.SeekerLampSnap focus =
                com.yourname.radaraddon.client.SeekerLampClient.focusForCic(
                        NavalFcPlotFxClient.selectedShellId());
        lamp(g, font, sx, hy - 1, "DL", PHOS, focus.dl());
        lamp(g, font, sx + 28, hy - 1, "STT", PHOS, focus.stt());
        lamp(g, font, sx + 62, hy - 1, "PB", WARN, focus.pb());
        lamp(g, font, sx + 90, hy - 1, "G", AMBER, focus.gSat());
        int n = com.yourname.radaraddon.client.SeekerLampClient.count();
        java.util.List<com.yourname.radaraddon.guidance.SeekerLampSnap> all =
                com.yourname.radaraddon.client.SeekerLampClient.lamps();
        int ox = sx;
        if (n > 1) {
            String lab = com.yourname.radaraddon.client.SeekerLampClient.countPb() + "PB/" + n;
            g.drawString(font, lab, sx, hy + 10, MUTED, false);
            ox = sx + font.width(lab) + 4;
        }
        int lim = Math.min(16, all.size());
        for (int i = 0; i < lim; i++) {
            com.yourname.radaraddon.guidance.SeekerLampSnap s = all.get(i);
            int col = MUTED;
            if (s.pb()) {
                col = WARN;
            } else if (s.stt()) {
                col = AMBER;
            } else if (s.dl()) {
                col = PHOS;
            }
            int dx = ox + i * 5;
            g.fill(dx, hy + 10, dx + 3, hy + 13, col);
        }

        boolean auto = mode != null && mode.contains("AUTO");
        int mx = x + w / 2 - 52;
        lamp(g, font, mx, hy - 1, auto ? "AUTO" : "SEMI", auto ? WARN : PHOS, auto);
        boolean hi = mode != null && (mode.contains("高抛") || mode.contains("高空"));
        boolean cruise = mode != null && (mode.contains("高空") || mode.contains("低空"));
        lamp(g, font, mx + 48, hy - 1, cruise ? (hi ? "高空" : "低空") : (hi ? "高抛" : "低伸"), hi ? AMBER : PHOS, hi);

        int gx = x + w - 168;
        g.drawString(font, "GREEN", gx, hy, MUTED, false);
        int barX = gx + 34;
        int barW = 52;
        g.fill(barX, hy + 2, barX + barW, hy + 8, 0xFF06100A);
        if (banks > 0) {
            int fill = Math.max(0, Math.min(barW, barW * green / banks));
            int a = 0x90 + (int) (0x50 * pulse());
            g.fill(barX, hy + 2, barX + fill, hy + 8, (a << 24) | 0x003CFF6A);
        }
        g.drawString(font, green + "/" + banks, barX + barW + 4, hy, green > 0 ? PHOS : MUTED, false);

        if (cue != null && !cue.isEmpty()) {
            String shortCue = cue.length() > 22 ? cue.substring(0, 22) : cue;
            int cx = x + w / 2 + 22;
            g.drawString(font, shortCue, cx, hy, AMBER, false);
        }
    }

    public static void lamp(GuiGraphics g, Font font, int x, int y, String lab, int col, boolean on) {
        int tw = font.width(lab) + 10;
        int bg = on ? 0x33140800 | (col & 0x00FFFFFF) : 0x22040806;
        g.fill(x, y, x + tw, y + 11, bg);
        g.fill(x, y, x + 2, y + 11, on ? col : MUTED);
        g.drawString(font, lab, x + 5, y + 2, on ? col : MUTED, false);
    }

    public static void sideFrame(GuiGraphics g, Font font, int x, int y, int w, int h, String title) {
        g.fill(x, y, x + w, y + h, 0xCC030806);
        HmdSymbology.corners(g, x, y, w, h, 8, PHOS_DIM);
        g.fill(x + 1, y + 1, x + w - 1, y + 13, 0xFF050C08);
        g.fill(x + 2, y + 12, x + w - 2, y + 13, 0x553CFF6A);
        g.drawString(font, title, x + 6, y + 3, TEXT, false);
    }

    public static void drawBanks(GuiGraphics g, Font font, int x, int y, int w, int h,
                                 NavalFcBoard board, int scroll) {
        sideFrame(g, font, x, y, w, h, "炮组");
        int row = y + 16;
        int maxY = y + h - 4;
        List<NavalFcBoard.NavalFcBankView> banks = board.banks;
        if (banks.isEmpty()) {
            HmdSymbology.textScaled(g, font, "等待火控", x + 10, y + 36, MUTED, 1.2f);
            HmdSymbology.textScaled(g, font, "AWAITING FC", x + 10, y + 52, EN, 0.75f);
            int p = (int) (pulse() * 40);
            g.fill(x + 10, y + 64, x + 10 + 20 + p, y + 66, 0x333CFF6A);
            return;
        }
        for (int i = scroll; i < banks.size() && row + 52 < maxY; i++) {
            var b = banks.get(i);
            boolean sel = b.pos.equals(board.selectedBank);
            int cardH = 52;
            if (sel) {
                g.fill(x + 2, row - 1, x + w - 2, row + cardH - 1, 0x3320A040);
                HmdSymbology.corners(g, x + 3, row, w - 6, cardH - 3, 5, PHOS);
            } else if (b.green) {
                int a = 0x18 + (int) (0x22 * pulse());
                g.fill(x + 2, row - 1, x + w - 2, row + cardH - 1, (a << 24) | 0x003CFF6A);
            }
            int lampCol = b.green ? PHOS : (b.maxRange ? AMBER : (b.owned ? TEXT : MUTED));
            int lampA = b.green ? (0xA0 + (int) (0x50 * pulse())) : 0xFF;
            g.fill(x + 5, row + 4, x + 11, row + 14, (lampA << 24) | (lampCol & 0x00FFFFFF));
            int ix = x + 14;
            int iy = row + 5;
            HmdSymbology.corners(g, ix, iy, 28, 28, 5, sel ? PHOS : PHOS_DIM);
            StoresVisuals.blitIcon(g, ammoIcon(b), ix + 2, iy + 2, 24, !b.owned);
            String zh = NavalFcWeaponIntel.zhName(b.wpn, b.shell, b.laser);
            HmdSymbology.textScaled(g, font, zh, x + 46, row + 4, lampCol, 1.15f);
            HmdSymbology.textScaled(g, font, NavalFcWeaponIntel.enName(b.wpn, b.laser), x + 46, row + 18, EN, 0.72f);
            String intel = formatRange(b.rangeM)
                    + (b.laser ? "  激光" : (b.wpn == NavalFcWeaponIntel.ORDNANCE ? "  突防" : "  无控"))
                    + (b.blastM > 0 ? String.format("  ⌀%.0f", b.blastM) : "");
            g.drawString(font, intel, x + 46, row + 30, MUTED, false);
            int pips = Math.min(8, Math.max(0, b.guns));
            for (int p = 0; p < pips; p++) {
                int px = x + 46 + p * 6;
                g.fill(px, row + 42, px + 5, row + 47, b.green ? PHOS_DIM : 0xFF1A2A1C);
            }
            row += cardH;
        }
    }

    public static NavalFcCicPlot drawPlot(GuiGraphics g, Font font, int x, int y, int size,
                                NavalFcBoard board, int selectedContact, int mx, int my) {
        return drawPlot(g, font, x, y, size, board, selectedContact, mx, my, null);
    }

    public static NavalFcCicPlot drawPlot(GuiGraphics g, Font font, int x, int y, int size,
                                NavalFcBoard board, int selectedContact, int mx, int my,
                                NavalFcPlotView view) {
        if (view == null) view = new NavalFcPlotView();
        if (view.follow) {
            double[] frame = plotFrame(board, size);
            view.fit(frame[0], frame[1], frame[2]);
        }
        WorldMapEngine.INSTANCE.mapOpen = true;
        g.fill(x, y, x + size, y + size, 0xFF080604);
        WorldMapApi.paint(g, x, y, size, size, view.map, mx, my);
        g.fill(x, y, x + size, y + size, 0x22080608);
        HmdSymbology.corners(g, x, y, size, size, 10, PHOS);

        NavalFcCicPlot plot = new NavalFcCicPlot(x, y, size, view.map);
        double displayRange = Math.max(40, (size * 0.5) / Math.max(0.001, view.map.pxPerBlock));
        double ownX = board.ownWorld != null && board.ownWorld.lengthSqr() > 1
                ? board.ownWorld.x : view.map.camX;
        double ownZ = board.ownWorld != null && board.ownWorld.lengthSqr() > 1
                ? board.ownWorld.z : view.map.camZ;
        int ownPx = plot.px(ownX);
        int ownPz = plot.pz(ownZ);
        boolean ownOn = plot.onDisk(ownPx, ownPz, 6);

        com.mojang.blaze3d.systems.RenderSystem.disableScissor();
        g.enableScissor(x + 1, y + 1, x + size - 1, y + size - 1);
        try {
            for (var c : board.contacts) {
                if (c.name == null || !c.name.startsWith("DL*")) continue;
                NavalFcCicFx.dashedSeg(g, plot, ownPx, ownPz, plot.px(c.x), plot.pz(c.z), 0xAA3D8BFF);
            }

            boolean anyGreen = false;
            for (var b : board.banks) if (b.green) anyGreen = true;
            if (anyGreen && board.cueValid()) {
                int a = 0x40 + (int) (0x50 * pulse());
                NavalFcCicFx.glowSeg(g, plot, ownPx, ownPz,
                        plot.px(board.cuePoint.x), plot.pz(board.cuePoint.z),
                        (a << 24) | 0x003CFF6A);
            }

            drawArcsPpi(g, plot);
            drawLasersPpi(g, font, plot, board);

            NavalFcMission m = board.selected();
            if (m != null && !m.legs.isEmpty()) {
                int prevX = Integer.MIN_VALUE, prevZ = 0;
                int n = 0;
                for (var l : m.legs) {
                    if (n++ > 12) break;
                    int lx = plot.px(l.aim.x);
                    int lz = plot.pz(l.aim.z);
                    int col = l.state == NavalFcMission.LEG_HIT ? MUTED : (l.green ? PHOS : AMBER);
                    if (prevX != Integer.MIN_VALUE) {
                        NavalFcCicFx.dashedSeg(g, plot, prevX, prevZ, lx, lz, 0x88E8A830);
                    }
                    if (plot.onDisk(lx, lz, 4)) {
                        g.fill(lx - 1, lz - 1, lx + 2, lz + 2, col);
                        g.drawString(font, Integer.toString(n), lx + 3, lz - 8, MUTED, false);
                    }
                    prevX = lx;
                    prevZ = lz;
                }
            }
            drawCreepBox(g, font, plot, board, mx, my);

            int i = 0;
            int hover = -1;
            double best = 81;
            for (var c : board.contacts) {
                int[] r0 = plot.rim(c.x, c.z);
                double d = (mx - r0[0]) * (mx - r0[0]) + (my - r0[1]) * (my - r0[1]);
                if (d < best) {
                    best = d;
                    hover = i;
                }
                boolean sel = i == selectedContact;
                if (r0[2] == 1) {
                    drawContact(g, r0[0], r0[1], c.name, sel);
                } else {
                    HmdSymbology.drawCaret(g, r0[0], r0[1], r0[0] - plot.cx(), r0[1] - plot.cy(), sel ? AMBER : TEXT);
                }
                i++;
            }

            NavalFcCicFx.persistDots(g, plot);
            drawShellsPpi(g, font, plot, board);
            drawSplashPpi(g, font, plot, board, ownX, ownZ);

            if (ownOn) {
                NavalFcCicFx.ownShip(g, ownPx, ownPz, NavalFcPlotFxClient.headingDeg(), PHOS);
            } else {
                int[] rim = plot.rim(ownX, ownZ);
                HmdSymbology.drawCaret(g, rim[0], rim[1], rim[0] - plot.cx(), rim[1] - plot.cy(), PHOS);
                g.drawString(font, "OWN", rim[0] + 5, rim[1] - 8, PHOS, false);
            }

            if (hover >= 0 && hover < board.contacts.size()) {
                var c = board.contacts.get(hover);
                String nm = c.name == null || c.name.isEmpty() ? ("#" + c.shipId) : c.name;
                int[] r0 = plot.rim(c.x, c.z);
                g.fill(r0[0] + 8, r0[1] - 10, r0[0] + 10 + font.width(nm), r0[1] + 1, 0xCC020604);
                g.drawString(font, nm, r0[0] + 9, r0[1] - 9, TEXT, false);
            }

            if (plot.contains(mx, my) && view.map.pxPerBlock > 1e-6) {
                var hit = plot.hitWorld(mx, my);
                if (hit != null) {
                    double brg = (Math.toDegrees(Math.atan2(hit.x - ownX, -(hit.z - ownZ))) + 360.0) % 360.0;
                    double rng = Math.hypot(hit.x - ownX, hit.z - ownZ);
                    String cur = String.format("CUR %03.0f/%s  Y%.0f", brg, formatRange(rng), hit.y);
                    g.fill(x + 4, y + size - 14, x + 8 + font.width(cur), y + size - 4, 0xAA020806);
                    g.drawString(font, cur, x + 6, y + size - 13, TEXT, false);
                }
            }
        } finally {
            g.disableScissor();
            com.mojang.blaze3d.systems.RenderSystem.disableScissor();
        }

        g.drawString(font, view.follow ? "GPS  N-UP  CTR" : "GPS  N-UP  HOLD", x + 6, y + 4, MUTED, false);
        g.drawString(font, "N", x + size / 2 - 3, y + 4, AMBER, false);
        int bar = 40;
        int meters = Math.max(1, (int) Math.round(bar / Math.max(0.01, view.map.pxPerBlock)));
        String scale = meters >= 1000 ? String.format("%.1fkm", meters / 1000.0) : meters + "m";
        g.fill(x + size - 8 - bar, y + size - 8, x + size - 8, y + size - 7, AMBER);
        g.drawString(font, scale, x + size - 10 - bar - font.width(scale), y + size - 16, MUTED, false);
        String rngLab = formatRange(displayRange);
        g.drawString(font, rngLab, x + size - font.width(rngLab) - 6, y + 4, MUTED, false);
        WorldMapApi.restoreGuiAfterBlit();
        return plot;
    }

    public static void drawPlan(GuiGraphics g, Font font, int x, int y, int w, int h, NavalFcBoard board) {
        sideFrame(g, font, x, y, w, h, "PG  攻击规划");
        g.enableScissor(x + 1, y + 13, x + w - 1, y + h - 1);
        try {
        int row = y + 16;
        NavalFcMission selM = board.selected();
        drawToolRow(g, font, x + 4, row, w - 8, selM);
        row += TOOL_H;
        drawRackRow(g, font, x + 4, row, w - 8, board, selM);
        row += RACK_H;
        if (board.missions.isEmpty()) {
            HmdSymbology.textScaled(g, font, "点「新建」开任务", x + 10, row + 6, PHOS, 1.2f);
            HmdSymbology.textScaled(g, font, "点左侧炮组选火箭/火炮/弹道导弹", x + 10, row + 22, TEXT, 1.05f);
            HmdSymbology.textScaled(g, font, "覆盖：方框铺满　徐进：A 挨个炸到 B", x + 10, row + 38, TEXT, 1.0f);
            return;
        }
        NavalFcBoard.NavalFcBankView bank = selectedBank(board);
        for (NavalFcMission m : board.missions) {
            boolean sel = m.id == board.selectedId;
            String stZh = switch (m.status) {
                case NavalFcMission.ACTIVE -> "射击中";
                case NavalFcMission.PAUSED -> "暂停";
                case NavalFcMission.DONE -> "完成";
                default -> "编辑";
            };
            if (sel) g.fill(x + 2, row - 1, x + w - 2, row + TAB_H - 1, 0x4420A040);
            if (m.status == NavalFcMission.ACTIVE) {
                int a = 0x40 + (int) (0x50 * pulse());
                g.fill(x + 3, row + 2, x + 7, row + 11, (a << 24) | 0x003CFF6A);
            }
            String barrage = m.pattern == NavalFcMission.PATTERN_CREEP ? "  徐进"
                    : (m.pattern == NavalFcMission.PATTERN_BOX ? "  覆盖" : "");
            String tab = "任务" + m.id + "  " + stZh + barrage;
            HmdSymbology.textScaled(g, font, tab, x + 10, row + 2, sel ? PHOS : MUTED, 1.08f);
            planChip(g, font, x + w - 36, row + 1, 28, TAB_H - 3, "删", false);
            row += TAB_H;
            if (!sel) continue;

            int ix = x + 6;
            int iy = row + 2;
            HmdSymbology.corners(g, ix, iy, ICON, ICON, 7, PHOS);
            g.fill(ix + 1, iy + 1, ix + ICON - 1, iy + ICON - 1, 0x66020808);
            byte wpn = bank == null ? NavalFcWeaponIntel.UNK : bank.wpn;
            String sh = bank == null ? "" : bank.shell;
            boolean laser = bank != null && bank.laser;
            boolean ordBank = bank != null && bank.wpn == NavalFcWeaponIntel.ORDNANCE;
            var firstPy = firstPylon(board);
            if (!ordBank && wpn == NavalFcWeaponIntel.UNK && firstPy != null && firstPy.wpn != NavalFcWeaponIntel.UNK) {
                wpn = firstPy.wpn;
                sh = firstPy.shell;
                laser = firstPy.laser;
            }
            ItemStack icon = ammoIcon(wpn, sh, laser);
            StoresVisuals.blitIcon(g, icon, ix + 3, iy + 3, ICON - 6, false);
            boolean ord = ordBank || wpn == NavalFcWeaponIntel.ORDNANCE;
            boolean cannon = NavalFcWeaponIntel.isCannon(wpn);
            int liveAmmo = (ord || cannon) ? Math.max(0, bank == null ? 0 : bank.ready) : pylonAmmo(board, m);
            HmdSymbology.textScaled(g, font, "x" + liveAmmo,
                    ix + ICON - 20, iy + 2, PHOS, 0.95f);
            int pips = ord ? 1 : Math.min(8, Math.max(1, m.qty));
            int pipY = iy + ICON - 7;
            for (int p = 0; p < pips; p++) {
                int px = ix + 4 + p * 4;
                boolean spent = ord ? liveAmmo <= 0 : p < m.fired;
                g.fill(px, pipY, px + 3, pipY + 5, spent ? MUTED : PHOS);
            }
            String zh;
            String en;
            if (wpn == NavalFcWeaponIntel.UNK) {
                zh = pickArc() != null ? "解算在线 / 炮组扫描中" : "等待火控";
                en = "AWAITING FC";
            } else {
                zh = NavalFcWeaponIntel.zhName(wpn, sh, laser);
                en = NavalFcWeaponIntel.enName(wpn, laser);
            }
            int tx = ix + ICON + 8;
            HmdSymbology.textScaled(g, font, zh, tx, row + 2, PHOS, 1.55f);
            HmdSymbology.textScaled(g, font, en, tx, row + 20, EN, 0.9f);
            String rng = (bank == null || bank.rangeM < 1) ? "--" : formatRange(bank.rangeM);
            if ("--".equals(rng)) {
                NavalFcPlotArc arc = pickArc();
                if (arc != null && arc.rangeM > 1) rng = formatRange(arc.rangeM);
            }
            String laserZh = laser ? "激光制导"
                    : (wpn == NavalFcWeaponIntel.ROCKET ? "无控弹道"
                    : (wpn == NavalFcWeaponIntel.ORDNANCE
                    ? (board.highAngle ? "高空突防 APO 6000m" : "低空突防 AGL 15m")
                    : "弹道"));
            String blast = bank == null || bank.blastM <= 0 ? "--" : String.format("%.0fm", bank.blastM);
            HmdSymbology.textScaled(g, font, "射程 " + rng, tx, row + 36, TEXT, 1.35f);
            HmdSymbology.textScaled(g, font, laserZh + "  爆径 " + blast, tx, row + 54, TEXT, 1.28f);
            row += CARD_H;

            if (ord) {
                planChip(g, font, x + 6, row, 92, MODE_H - 2, "低空突防", !board.highAngle);
                planChip(g, font, x + 102, row, 92, MODE_H - 2, "高空突防", board.highAngle);
                row += MODE_H;
                drawOrdinanceWell(g, font, x + 6, row, w - 12, board);
                row += WELL_H;
            } else if (cannonUi(board)) {
                planChip(g, font, x + 6, row, 64, MODE_H - 2, "低伸", !board.highAngle);
                planChip(g, font, x + 74, row, 64, MODE_H - 2, "高抛", board.highAngle);
                row += MODE_H;
                drawCannonWell(g, font, x + 6, row, w - 12, board);
                row += WELL_H;
                drawSlider(g, font, x + 6, row, w - 12, "发数", "QTY",
                        m.fired + "/" + m.qty + " 发射数", (m.qty - 1) / (float) (NavalFcMission.MAX_QTY - 1));
                row += SLIDER_H;
                drawSlider(g, font, x + 6, row, w - 12, "间隔", "INT",
                        String.format("%.1fs", m.intervalTicks / 20.0),
                        (m.intervalTicks - 1) / 399f);
                row += SLIDER_H;
            } else {
                boolean salvo = m.salvo;
                boolean allPy = m.pylons.isEmpty();
                planChip(g, font, x + 6, row, 64, MODE_H - 2, "齐射", salvo);
                planChip(g, font, x + 74, row, 64, MODE_H - 2, "顺序", !salvo);
                planChip(g, font, x + 142, row, 56, MODE_H - 2, "全管", allPy);
                row += MODE_H;

                drawPylonGrid(g, font, x + 6, row, w - 12, board, m);
                row += PYLON_H;

                if (!salvo) {
                    drawSlider(g, font, x + 6, row, w - 12, "管间隔", "SEQ",
                            String.format("%.1fs", m.staggerTicks / 20.0),
                            (m.staggerTicks) / 400f);
                    row += SLIDER_H;
                }

                drawSlider(g, font, x + 6, row, w - 12, "发数", "QTY",
                        m.fired + "/" + m.qty + " 发射数", (m.qty - 1) / (float) (NavalFcMission.MAX_QTY - 1));
                row += SLIDER_H;
                drawSlider(g, font, x + 6, row, w - 12, "间隔", "INT",
                        String.format("%.1fs", m.intervalTicks / 20.0),
                        (m.intervalTicks - 1) / 399f);
                row += SLIDER_H;
                if (!NavalFcWeaponIntel.skipMissionDelay(board)) {
                    drawSlider(g, font, x + 6, row, w - 12, "延迟", "DLY",
                            String.format("%.1fs", m.delayTicks / 20.0),
                            m.delayTicks / 1200f);
                    row += SLIDER_H;
                }
            }

            boolean bSet = m.aimB != null && m.aimB.lengthSqr() > 1;
            String ab;
            if (m.pattern == NavalFcMission.PATTERN_CREEP) {
                ab = bSet ? "徐进 A→B 已设" : "点地图定徐进终点 B";
            } else if (m.pattern == NavalFcMission.PATTERN_BOX) {
                ab = bSet ? "覆盖区已设" : "点地图定覆盖对角 B";
            } else {
                ab = board.cueValid() ? "A●" : "A○";
            }
            g.drawString(font, ab, x + 8, row + 3, m.needsB() ? PHOS : MUTED, false);
            if (m.status == NavalFcMission.ACTIVE && m.armed && m.waitTicks > 0) {
                g.drawString(font, String.format("T+%.1f", m.waitTicks / 20.0),
                        x + w - 48, row + 12, AMBER, false);
            }
            row += BTN_H;
            int barW = Math.max(24, w - 16);
            g.fill(x + 8, row + 3, x + 8 + barW, row + 8, 0xFF0A1810);
            if (m.qty > 0 && m.fired > 0) {
                int fill = Math.min(barW, barW * m.fired / Math.max(1, m.qty));
                g.fill(x + 8, row + 3, x + 8 + fill, row + 8, 0xAA3CFF6A);
            }
            row += BAR_H;
        }
        } finally {
            g.disableScissor();
            com.mojang.blaze3d.systems.RenderSystem.disableScissor();
        }
    }

    public static NavalFcPlanClick hitPlan(int x, int y, int w, int h, NavalFcBoard board, double mx, double my) {
        try {
            return hitPlanInner(x, y, w, h, board, mx, my);
        } catch (Throwable t) {
            return NavalFcPlanClick.of(NavalFcPlanClick.NONE, (byte) 0, 0);
        }
    }

    private static NavalFcPlanClick hitPlanInner(int x, int y, int w, int h, NavalFcBoard board, double mx, double my) {
        if (mx < x || mx >= x + w || my < y || my >= y + h) {
            return NavalFcPlanClick.of(NavalFcPlanClick.NONE, (byte) 0, 0);
        }
        int row = y + 16;
        if (my >= row && my < row + TOOL_H) {
            int tw = Math.max(28, (w - 8) / 5);
            int i = (int) ((mx - (x + 4)) / tw);
            byte mid = board.selectedId;
            return switch (Mth.clamp(i, 0, 4)) {
                case 0 -> NavalFcPlanClick.of(NavalFcPlanClick.TOOL_NEW, mid, 0);
                case 1 -> NavalFcPlanClick.of(NavalFcPlanClick.TOOL_GO, mid, 0);
                case 2 -> NavalFcPlanClick.of(NavalFcPlanClick.TOOL_PAU, mid, 0);
                case 3 -> NavalFcPlanClick.of(NavalFcPlanClick.TOOL_DEL, mid, 0);
                default -> NavalFcPlanClick.of(NavalFcPlanClick.TOOL_AUTO, mid, 0);
            };
        }
        row += TOOL_H;
        if (my >= row && my < row + RACK_H) {
            return hitRackRow(x + 4, w - 8, board, mx);
        }
        row += RACK_H;
        for (NavalFcMission m : board.missions) {
            if (my >= row && my < row + TAB_H) {
                if (mx >= x + w - 36 && mx < x + w - 4) {
                    return NavalFcPlanClick.of(NavalFcPlanClick.TOOL_DEL, m.id, 0);
                }
                return NavalFcPlanClick.of(NavalFcPlanClick.SELECT, m.id, 0);
            }
            row += TAB_H;
            if (m.id != board.selectedId) continue;
            row += CARD_H;
            if (ordinanceUi(board)) {
                if (my >= row && my < row + MODE_H) {
                    if (mx >= x + 6 && mx < x + 98) {
                        return NavalFcPlanClick.of(NavalFcPlanClick.TRAJ, m.id, 0);
                    }
                    if (mx >= x + 102 && mx < x + 194) {
                        return NavalFcPlanClick.of(NavalFcPlanClick.TRAJ, m.id, 1);
                    }
                }
                row += MODE_H + WELL_H;
                row += BTN_H + BAR_H;
                continue;
            }
            if (cannonUi(board)) {
                if (my >= row && my < row + MODE_H) {
                    if (mx >= x + 6 && mx < x + 70) {
                        return NavalFcPlanClick.of(NavalFcPlanClick.TRAJ, m.id, 0);
                    }
                    if (mx >= x + 74 && mx < x + 138) {
                        return NavalFcPlanClick.of(NavalFcPlanClick.TRAJ, m.id, 1);
                    }
                }
                row += MODE_H + WELL_H;
                if (my >= row && my < row + SLIDER_H) {
                    return NavalFcPlanClick.slide(NavalFcPlanClick.QTY, m.id, qtyAt(x, w, mx));
                }
                row += SLIDER_H;
                if (my >= row && my < row + SLIDER_H) {
                    return NavalFcPlanClick.slide(NavalFcPlanClick.INTERVAL, m.id, intervalAt(x, w, mx));
                }
                row += SLIDER_H;
                row += BTN_H + BAR_H;
                continue;
            }
            if (my >= row && my < row + MODE_H) {
                if (mx >= x + 6 && mx < x + 70) {
                    return NavalFcPlanClick.of(NavalFcPlanClick.SALVO, m.id, 1);
                }
                if (mx >= x + 74 && mx < x + 138) {
                    return NavalFcPlanClick.of(NavalFcPlanClick.RIPPLE, m.id, 0);
                }
                if (mx >= x + 142 && mx < x + 198) {
                    return NavalFcPlanClick.of(NavalFcPlanClick.PYLON_ALL, m.id, 0);
                }
            }
            row += MODE_H;
            if (my >= row && my < row + PYLON_H) {
                int idx = hitPylonIndex(x + 6, row, w - 12, PYLON_H, board, mx, my);
                if (idx >= 0) return NavalFcPlanClick.of(NavalFcPlanClick.PYLON, m.id, idx);
            }
            row += PYLON_H;
            if (!m.salvo) {
                if (my >= row && my < row + SLIDER_H) {
                    return NavalFcPlanClick.slide(NavalFcPlanClick.STAGGER, m.id, staggerAt(x, w, mx));
                }
                row += SLIDER_H;
            }
            if (my >= row && my < row + SLIDER_H) {
                return NavalFcPlanClick.slide(NavalFcPlanClick.QTY, m.id, qtyAt(x, w, mx));
            }
            row += SLIDER_H;
            if (my >= row && my < row + SLIDER_H) {
                return NavalFcPlanClick.slide(NavalFcPlanClick.INTERVAL, m.id, intervalAt(x, w, mx));
            }
            row += SLIDER_H;
            if (!NavalFcWeaponIntel.skipMissionDelay(board)) {
                if (my >= row && my < row + SLIDER_H) {
                    return NavalFcPlanClick.slide(NavalFcPlanClick.DELAY, m.id, delayAt(x, w, mx));
                }
                row += SLIDER_H;
            }
            row += BTN_H + BAR_H;
        }
        return NavalFcPlanClick.of(NavalFcPlanClick.NONE, (byte) 0, 0);
    }

    private static NavalFcPlanClick hitRackRow(int x, int w, NavalFcBoard board, double mx) {
        byte mid = board.selectedId;
        if (mx >= x && mx < x + 42) {
            return NavalFcPlanClick.of(NavalFcPlanClick.BOX, mid, 0);
        }
        if (mx >= x + 44 && mx < x + 86) {
            return NavalFcPlanClick.of(NavalFcPlanClick.CREEP, mid, 0);
        }
        if (mx >= x + 88 && mx < x + 130) {
            return NavalFcPlanClick.of(NavalFcPlanClick.CANCEL, mid, 0);
        }
        int bx = x + 134;
        int n = Math.max(1, board.banks.size());
        int cw = Math.max(36, (x + w - bx) / n);
        for (int i = 0; i < board.banks.size(); i++) {
            if (mx >= bx + i * cw && mx < bx + (i + 1) * cw) {
                return NavalFcPlanClick.of(NavalFcPlanClick.BANK, mid, i);
            }
        }
        return NavalFcPlanClick.of(NavalFcPlanClick.NONE, (byte) 0, 0);
    }

    private static void drawToolRow(GuiGraphics g, Font font, int x, int y, int w, NavalFcMission sel) {
        String[] zh = {"新建", "开火", "暂停", "删除", "自动"};
        String[] en = {"NEW", "GO", "PAU", "DEL", "AUTO"};
        int tw = Math.max(28, w / 5);
        for (int i = 0; i < 5; i++) {
            int cx = x + i * tw;
            boolean on = i == 4 && sel != null && sel.autoFire;
            if (i == 1 && sel != null && sel.status == NavalFcMission.ACTIVE) on = true;
            g.fill(cx, y, cx + tw - 2, y + TOOL_H - 2, on ? 0x553CFF6A : 0x3308100C);
            g.fill(cx, y, cx + 2, y + TOOL_H - 2, on ? PHOS : MUTED);
            HmdSymbology.textScaled(g, font, zh[i], cx + 4, y + 1, on ? PHOS : TEXT, 1.05f);
            HmdSymbology.textScaled(g, font, en[i], cx + 4, y + 11, EN, 0.62f);
        }
    }

    private static void drawRackRow(GuiGraphics g, Font font, int x, int y, int w, NavalFcBoard board,
                                      NavalFcMission sel) {
        boolean box = sel != null && sel.pattern == NavalFcMission.PATTERN_BOX;
        boolean creep = sel != null && sel.pattern == NavalFcMission.PATTERN_CREEP;
        boolean can = sel != null && (sel.status == NavalFcMission.ACTIVE || sel.status == NavalFcMission.PAUSED);
        planChip(g, font, x, y, 40, RACK_H - 2, "覆盖", box);
        planChip(g, font, x + 44, y, 40, RACK_H - 2, "徐进", creep);
        planChip(g, font, x + 88, y, 40, RACK_H - 2, "取消", can);
        int bx = x + 134;
        int n = Math.max(1, board.banks.size());
        int cw = Math.max(36, (x + w - bx) / n);
        if (board.banks.isEmpty()) {
            HmdSymbology.textScaled(g, font, board.banks.isEmpty() ? "扫描炮组…" : "无挂架", bx, y + 4, MUTED, 0.95f);
            return;
        }
        for (int i = 0; i < board.banks.size(); i++) {
            var b = board.banks.get(i);
            boolean on = b.pos.equals(board.selectedBank);
            int cx = bx + i * cw;
            g.fill(cx, y, cx + cw - 2, y + RACK_H - 2, on ? 0x553CFF6A : 0x3308100C);
            g.fill(cx, y, cx + 2, y + RACK_H - 2, on ? PHOS : MUTED);
            String zh = NavalFcWeaponIntel.zhName(b.wpn, b.shell, b.laser);
            if (zh.length() > 6) zh = zh.substring(0, 6);
            HmdSymbology.textScaled(g, font, (i + 1) + " " + zh, cx + 4, y + 3, on ? PHOS : TEXT, 0.95f);
        }
    }

    public static int qtyAt(int x, int w, double mx) {
        return 1 + Math.round(slideT(x, w, mx) * (NavalFcMission.MAX_QTY - 1));
    }

    public static int intervalAt(int x, int w, double mx) {
        return Mth.clamp(1 + Math.round(slideT(x, w, mx) * 399), 1, 400);
    }

    public static int delayAt(int x, int w, double mx) {
        return Mth.clamp(Math.round(slideT(x, w, mx) * 1200), 0, 1200);
    }

    public static int staggerAt(int x, int w, double mx) {
        return Mth.clamp(Math.round(slideT(x, w, mx) * 400), 0, 400);
    }

    private static float slideT(int x, int w, double mx) {
        int sx = x + 8;
        int sw = Math.max(32, w - 16);
        return Mth.clamp((float) ((mx - sx) / (double) sw), 0f, 1f);
    }

    private static void drawSlider(GuiGraphics g, Font font, int x, int y, int w,
                                    String zh, String en, String val, float t) {
        t = Mth.clamp(t, 0f, 1f);
        HmdSymbology.textScaled(g, font, zh, x, y, PHOS, 1.05f);
        HmdSymbology.textScaled(g, font, en, x + font.width(zh) + 10, y + 2, EN, 0.7f);
        int vw = font.width(val);
        g.drawString(font, val, x + w - vw, y, TEXT, false);
        int bx = x;
        int by = y + 12;
        int bw = w;
        int bh = 6;
        g.fill(bx, by, bx + bw, by + bh, 0xFF06100A);
        int fill = Math.max(2, Math.round(bw * t));
        g.fill(bx, by, bx + fill, by + bh, 0xAA3CFF6A);
        int kx = bx + fill;
        g.fill(kx - 2, by - 2, kx + 3, by + bh + 2, PHOS);
    }

    private static void planChip(GuiGraphics g, Font font, int x, int y, int w, int h, String lab, boolean on) {
        g.fill(x, y, x + w, y + h, on ? 0x553CFF6A : 0x3308100C);
        g.fill(x, y, x + 2, y + h, on ? PHOS : MUTED);
        HmdSymbology.textScaled(g, font, lab, x + 6, y + 1, on ? PHOS : TEXT, 1.05f);
    }

    private static boolean ordinanceUi(NavalFcBoard board) {
        NavalFcBoard.NavalFcBankView b = selectedBank(board);
        return b != null && b.wpn == NavalFcWeaponIntel.ORDNANCE;
    }

    private static boolean cannonUi(NavalFcBoard board) {
        NavalFcBoard.NavalFcBankView b = selectedBank(board);
        return b != null && NavalFcWeaponIntel.isCannon(b.wpn);
    }

    private static NavalFcBoard.NavalFcBankView selectedBank(NavalFcBoard board) {
        NavalFcBoard.NavalFcBankView cur = null;
        if (board.selectedBank != null && !net.minecraft.core.BlockPos.ZERO.equals(board.selectedBank)) {
            for (var b : board.banks) {
                if (b.pos.equals(board.selectedBank)) {
                    cur = b;
                    break;
                }
            }
        }
        if (cur != null) return cur;
        for (var b : board.banks) {
            if (b.wpn == NavalFcWeaponIntel.ROCKET) return b;
        }
        for (var b : board.banks) {
            if (b.wpn == NavalFcWeaponIntel.ORDNANCE) return b;
        }
        return board.banks.isEmpty() ? null : board.banks.get(0);
    }

    private static ItemStack ammoIcon(NavalFcBoard.NavalFcBankView b) {
        byte wpn = b == null ? NavalFcWeaponIntel.UNK : b.wpn;
        String sh = b == null || b.shell == null ? "" : b.shell;
        boolean laser = b != null && b.laser;
        return ammoIcon(wpn, sh, laser);
    }

    private static ItemStack ammoIcon(byte wpn, String sh, boolean laser) {
        if (sh == null) sh = "";
        try {
            if (wpn == NavalFcWeaponIntel.ROCKET) {
                if (laser || sh.contains("制导") || sh.contains("激光")) {
                    return new ItemStack(MianbaosModernwarfareModItems.FARROCKETLASERGUIDED.get());
                }
                if (sh.contains("燃烧") || sh.contains("火")) {
                    return new ItemStack(MianbaosModernwarfareModItems.FARROCKETSFIRE.get());
                }
                if (sh.contains("白磷") || sh.contains("WP") || sh.contains("wp")) {
                    return new ItemStack(MianbaosModernwarfareModItems.FARROCKETSWP.get());
                }
                if (sh.contains("集束") || sh.contains("子母")) {
                    return new ItemStack(MianbaosModernwarfareModItems.FARROCKETSCLUSTER.get());
                }
                return new ItemStack(MianbaosModernwarfareModItems.FARROCKETSEXPLOSION.get());
            }
            if (wpn == NavalFcWeaponIntel.ORDNANCE) {
                return new ItemStack(RadarAddonMod.ORDINANCE_CORE_ITEM.get());
            }
            if (wpn == NavalFcWeaponIntel.CBCMS) {
                ItemStack ms = cbcmsIcon(sh);
                if (!ms.isEmpty()) return ms;
            }
            if (wpn == NavalFcWeaponIntel.NAVAL) {
                ItemStack naval = navalIcon(sh);
                if (!naval.isEmpty()) return naval;
            }
            if (wpn == NavalFcWeaponIntel.CBC) {
                ItemStack cbc = cbcIcon(sh);
                if (!cbc.isEmpty()) return cbc;
            }
            if (wpn == NavalFcWeaponIntel.UNK) {
                Item mount = ForgeRegistries.ITEMS.getValue(new ResourceLocation("createbigcannons", "cannon_mount"));
                if (mount != null && mount != Items.AIR) return new ItemStack(mount);
            }
            return new ItemStack(Items.FIREWORK_ROCKET);
        } catch (Throwable ignored) {
            return new ItemStack(Items.FIREWORK_ROCKET);
        }
    }

    private static ItemStack navalIcon(String sh) {
        String id = shellItemId(sh);
        if (!id.isEmpty()) {
            Item it = ForgeRegistries.ITEMS.getValue(new ResourceLocation("radaraddon", id));
            if (it != null && it != Items.AIR) return new ItemStack(it);
        }
        String[] tryIds = sh != null && (sh.toLowerCase().contains("he") || sh.contains("榴"))
                ? new String[]{"naval_he_shell", "naval_ap_shell", "naval_ap_shot"}
                : (sh != null && sh.toLowerCase().contains("shot")
                ? new String[]{"naval_ap_shot", "naval_ap_shell", "naval_he_shell"}
                : new String[]{"naval_ap_shell", "naval_he_shell", "naval_ap_shot"});
        for (String t : tryIds) {
            Item it = ForgeRegistries.ITEMS.getValue(new ResourceLocation("radaraddon", t));
            if (it != null && it != Items.AIR) return new ItemStack(it);
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack cbcIcon(String sh) {
        String id = shellItemId(sh);
        if (!id.isEmpty()) {
            Item it = ForgeRegistries.ITEMS.getValue(new ResourceLocation("createbigcannons", id));
            if (it != null && it != Items.AIR) return new ItemStack(it);
        }
        String[] tryIds = sh != null && sh.toLowerCase().contains("ap")
                ? new String[]{"ap_shot", "ap_shell", "he_shell"}
                : new String[]{"he_shell", "ap_shot", "solid_shot"};
        for (String t : tryIds) {
            Item it = ForgeRegistries.ITEMS.getValue(new ResourceLocation("createbigcannons", t));
            if (it != null && it != Items.AIR) return new ItemStack(it);
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack cbcmsIcon(String sh) {
        String id = shellItemId(sh);
        if (!id.isEmpty()) {
            Item it = ForgeRegistries.ITEMS.getValue(new ResourceLocation("cbcmoreshells", id));
            if (it != null && it != Items.AIR) return new ItemStack(it);
        }
        String[] tryIds = {
                "medium_he", "normal_he", "small_he",
                "medium_ap", "normal_ap_shot", "small_ap",
                "he_shell", "ap_shot"
        };
        for (String t : tryIds) {
            Item it = ForgeRegistries.ITEMS.getValue(new ResourceLocation("cbcmoreshells", t));
            if (it != null && it != Items.AIR) return new ItemStack(it);
        }
        return cbcIcon(sh);
    }

    private static String shellItemId(String sh) {
        if (sh == null || sh.isBlank()) return "";
        String s = sh.replace('\\', '/');
        int colon = s.lastIndexOf(':');
        if (colon >= 0 && colon < s.length() - 1) s = s.substring(colon + 1);
        s = s.replace(' ', '_').toLowerCase();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_') b.append(c);
        }
        return b.toString();
    }

    private static java.util.List<NavalFcPylonView> pylonsOf(NavalFcBoard board) {
        NavalFcBoard.NavalFcBankView bank = selectedBank(board);
        if (bank != null && bank.wpn == NavalFcWeaponIntel.ORDNANCE) return java.util.List.of();
        if (bank != null && !bank.pylons.isEmpty()) return bank.pylons;
        for (var b : board.banks) {
            if (b.wpn == NavalFcWeaponIntel.ORDNANCE) continue;
            if (!b.pylons.isEmpty()) return b.pylons;
        }
        return java.util.List.of();
    }

    private static void drawOrdinanceWell(GuiGraphics g, Font font, int x, int y, int w, NavalFcBoard board) {
        NavalFcBoard.NavalFcBankView b = selectedBank(board);
        boolean rdy = b != null && b.ready > 0;
        boolean fuel = b != null && "WAIT FUEL".equals(b.status);
        g.fill(x, y, x + w, y + WELL_H - 2, rdy ? 0x553CFF6A : 0x2208100C);
        g.fill(x, y, x + 2, y + WELL_H - 2, rdy ? PHOS : MUTED);
        HmdSymbology.textScaled(g, font, "发射井", x + 8, y + 4, rdy ? PHOS : MUTED, 1.2f);
        String st = rdy ? "RDY  x1" : (fuel ? "WAIT FUEL" : "WAIT STACK");
        HmdSymbology.textScaled(g, font, st, x + 72, y + 6, rdy ? PHOS : AMBER, 1.05f);
    }

    private static void drawCannonWell(GuiGraphics g, Font font, int x, int y, int w, NavalFcBoard board) {
        NavalFcBoard.NavalFcBankView b = selectedBank(board);
        boolean rdy = b != null && b.ready > 0 && !b.maxRange;
        boolean green = b != null && b.green;
        g.fill(x, y, x + w, y + WELL_H - 2, green ? 0x553CFF6A : 0x2208100C);
        g.fill(x, y, x + 2, y + WELL_H - 2, green ? PHOS : MUTED);
        String kind = b == null ? "火炮" : NavalFcWeaponIntel.zhName(b.wpn, b.shell, b.laser);
        HmdSymbology.textScaled(g, font, kind, x + 8, y + 4, green ? PHOS : TEXT, 1.15f);
        String guns = b == null ? "--" : (b.guns + "门");
        String st = b == null ? "WAIT" : (b.status == null || b.status.isEmpty() ? (green ? "GREEN" : "STANDBY") : b.status);
        HmdSymbology.textScaled(g, font, guns + "  " + st, x + 8, y + 16, rdy ? PHOS : AMBER, 0.95f);
    }

    private static NavalFcPylonView firstPylon(NavalFcBoard board) {
        var ps = pylonsOf(board);
        return ps.isEmpty() ? null : ps.get(0);
    }

    private static int pylonAmmo(NavalFcBoard board, NavalFcMission m) {
        int n = 0;
        for (var p : pylonsOf(board)) {
            if (m != null && !m.pylonOn(p.pos)) continue;
            n += Math.max(0, p.ammo);
        }
        return n;
    }

    private static int hitPylonIndex(int x, int y, int w, int h, NavalFcBoard board, double mx, double my) {
        var ps = pylonsOf(board);
        int n = Math.min(NavalFcPylonView.MAX, ps.size());
        if (n <= 0) return -1;
        int cols = Math.min(8, n);
        int rows = (n + cols - 1) / cols;
        int cellW = Math.max(20, w / cols);
        int cellH = Math.max(16, (h - 16) / Math.max(1, rows));
        int col = (int) ((mx - x) / cellW);
        int row = (int) ((my - y) / cellH);
        if (col < 0 || col >= cols || row < 0) return -1;
        int idx = row * cols + col;
        return idx < n ? idx : -1;
    }

    private static void drawPylonGrid(GuiGraphics g, Font font, int x, int y, int w,
                                        NavalFcBoard board, NavalFcMission m) {
        var ps = pylonsOf(board);
        int n = Math.min(NavalFcPylonView.MAX, ps.size());
        int innerH = hOfPylonCells();
        if (n <= 0) {
            g.fill(x, y, x + w, y + innerH, 0x2208100C);
            HmdSymbology.textScaled(g, font, "未探测到发射管", x + 4, y + 8, MUTED, 1.05f);
            HmdSymbology.textScaled(g, font, "开视线火控或等扫描", x + 4, y + 22, MUTED, 0.9f);
            drawFireTimeline(g, font, x, y + PYLON_H - 14, w, m, ps);
            return;
        }
        int cols = Math.min(8, n);
        int rows = (n + cols - 1) / cols;
        int cw = Math.max(22, w / cols);
        int ch = Math.max(18, innerH / rows);
        int firing = m != null && m.status == NavalFcMission.ACTIVE ? (m.rippleIndex & 0xFF) : -1;
        for (int i = 0; i < n; i++) {
            NavalFcPylonView p = ps.get(i);
            boolean on = m == null || m.pylonOn(p.pos);
            int cx = x + (i % cols) * cw;
            int cy = y + (i / cols) * ch;
            int bg = on ? (p.ready ? 0x553CFF6A : 0x44202810) : 0x2208100C;
            if (on && firing == i) {
                int a = 0x40 + (int) (0x50 * pulse());
                bg = (a << 24) | 0x003CFF6A;
            }
            g.fill(cx, cy, cx + cw - 2, cy + ch - 2, bg);
            g.fill(cx, cy, cx + 2, cy + ch - 2, on ? (p.ready ? PHOS : AMBER) : MUTED);
            String lab = "T" + (i + 1);
            HmdSymbology.textScaled(g, font, lab, cx + 4, cy + 1, on ? PHOS : MUTED, 0.95f);
            int mag = Math.max(1, Math.min(4, p.ammoMax <= 0 ? 4 : p.ammoMax));
            int pipY = cy + ch - 7;
            for (int k = 0; k < mag; k++) {
                int px = cx + 4 + k * 5;
                int col = k < p.ammo ? (on ? PHOS : PHOS_DIM) : 0xFF142018;
                g.fill(px, pipY, px + 4, pipY + 4, col);
            }
            String st = !p.assembled ? "未组" : (p.ammo <= 0 ? "空" : (p.cool > 0 ? String.format("CD%.1f", p.cool / 20.0) : "RDY"));
            int stc = !p.assembled ? MUTED : (p.ammo <= 0 ? MUTED : (p.ready ? PHOS : AMBER));
            HmdSymbology.textScaled(g, font, st, cx + 22, cy + 1, stc, 0.72f);
        }
        drawFireTimeline(g, font, x, y + PYLON_H - 14, w, m, ps);
    }

    private static int hOfPylonCells() {
        return PYLON_H - 16;
    }

    private static void drawFireTimeline(GuiGraphics g, Font font, int x, int y, int w,
                                           NavalFcMission m, java.util.List<NavalFcPylonView> ps) {
        boolean salvo = m == null || m.salvo;
        HmdSymbology.textScaled(g, font, salvo ? "齐射 同时出管" : "顺序 一管一发",
                x, y, TEXT, 0.85f);
        int n = 0;
        for (var p : ps) {
            if (m == null || m.pylonOn(p.pos)) n++;
        }
        if (n <= 0) n = Math.max(1, ps.size());
        n = Math.min(8, n);
        int tx = x + 92;
        int tw = Math.max(40, w - 96);
        int gap = Math.max(10, tw / Math.max(1, n));
        for (int i = 0; i < n; i++) {
            int px = tx + i * gap;
            int col = PHOS;
            if (m != null && m.status == NavalFcMission.ACTIVE && (m.rippleIndex & 0xFF) == i) {
                col = AMBER;
            }
            g.fill(px, y + 3, px + 7, y + 10, col);
            if (!salvo && i < n - 1) {
                g.fill(px + 8, y + 6, px + gap - 2, y + 7, PHOS_DIM);
            }
        }
        if (!salvo && m != null) {
            HmdSymbology.textScaled(g, font, String.format("%.1fs", m.staggerTicks / 20.0),
                    tx + n * gap, y, AMBER, 0.8f);
        }
    }

    private static void drawCreepBox(GuiGraphics g, Font font, NavalFcCicPlot plot, NavalFcBoard board,
                                       int mx, int my) {
        NavalFcMission m = board.selected();
        if (m == null || !m.needsB()) return;
        Vec3 a = board.cueValid() ? board.cuePoint : null;
        if (a == null) return;
        boolean bSet = m.aimB != null && m.aimB.lengthSqr() > 1;
        Vec3 b = bSet ? m.aimB : null;
        if (!bSet && plot.contains(mx, my)) {
            b = plot.hitWorld(mx, my);
        }
        if (b == null || b.lengthSqr() < 1) return;
        float p = pulse();
        int aWhite = bSet ? 0xE8FFFFFF : HmdSymbology.withAlpha(0xFFFFFFFF, 0.45f + 0.50f * p);
        int ax = plot.px(a.x);
        int az = plot.pz(a.z);
        int bx = plot.px(b.x);
        int bz = plot.pz(b.z);
        if (plot.onDisk(ax, az, 4)) {
            HmdSymbology.drawBox(g, ax, az, 5, aWhite, true);
            g.drawString(font, "A", ax + 6, az - 8, aWhite, false);
        }
        if (plot.onDisk(bx, bz, 4)) {
            int half = bSet ? 5 : 4 + (int) (2 * p);
            HmdSymbology.drawBox(g, bx, bz, half, aWhite, true);
            g.drawString(font, bSet ? "B" : "B?", bx + 6, bz - 8, aWhite, false);
        }
        NavalFcCicFx.dashedSeg(g, plot, ax, az, bx, bz, aWhite);
        if (m.pattern == NavalFcMission.PATTERN_CREEP) {
            int marks = Math.max(2, Math.min(m.qty, 20));
            int next = Mth.clamp(m.fired, 0, Math.max(0, m.qty - 1));
            for (int i = 0; i < marks; i++) {
                double t = i / (double) Math.max(1, marks - 1);
                int idx = Math.round((float) (t * Math.max(1, m.qty - 1)));
                Vec3 pnt = a.lerp(b, t);
                int px = plot.px(pnt.x);
                int pz = plot.pz(pnt.z);
                if (!plot.onDisk(px, pz, 3)) continue;
                boolean here = idx == next || (m.status == NavalFcMission.ACTIVE && i == Math.min(marks - 1, next * (marks - 1) / Math.max(1, m.qty - 1)));
                int col = here ? AMBER : (i * (m.qty - 1) / Math.max(1, marks - 1) < m.fired ? MUTED : aWhite);
                g.fill(px - 2, pz - 2, px + 2, pz + 2, col);
            }
            if (m.status == NavalFcMission.ACTIVE && m.qty > 1) {
                Vec3 now = a.lerp(b, Mth.clamp(m.fired / (double) Math.max(1, m.qty - 1), 0, 1));
                int px = plot.px(now.x);
                int pz = plot.pz(now.z);
                if (plot.onDisk(px, pz, 6)) {
                    int aPulse = 0x80 + (int) (0x70 * p);
                    g.fill(px - 3, pz - 3, px + 3, pz + 3, (aPulse << 24) | 0x00FFB020);
                    g.drawString(font, "→", px + 5, pz - 4, AMBER, false);
                }
            }
            return;
        }
        float blast = 16f;
        var bank = selectedBank(board);
        if (bank != null && bank.blastM > 0) blast = Math.max(16f, bank.blastM);
        double dx = b.x - a.x;
        double dz = b.z - a.z;
        double len = Math.hypot(dx, dz);
        if (len < 8) return;
        double nx = -dz / len * blast;
        double nz = dx / len * blast;
        int x0 = plot.px(a.x + nx);
        int z0 = plot.pz(a.z + nz);
        int x1 = plot.px(b.x + nx);
        int z1 = plot.pz(b.z + nz);
        int x2 = plot.px(b.x - nx);
        int z2 = plot.pz(b.z - nz);
        int x3 = plot.px(a.x - nx);
        int z3 = plot.pz(a.z - nz);
        NavalFcCicFx.dashedSeg(g, plot, x0, z0, x1, z1, aWhite);
        NavalFcCicFx.dashedSeg(g, plot, x1, z1, x2, z2, aWhite);
        NavalFcCicFx.dashedSeg(g, plot, x2, z2, x3, z3, aWhite);
        NavalFcCicFx.dashedSeg(g, plot, x3, z3, x0, z0, aWhite);
        int dots = Math.min(m.qty, 24);
        for (int i = 0; i < dots; i++) {
            Vec3 cell = NavalFcMission.boxCell(a, b, i, m.qty);
            int px = plot.px(cell.x);
            int pz = plot.pz(cell.z);
            if (!plot.onDisk(px, pz, 2)) continue;
            g.fill(px - 1, pz - 1, px + 2, pz + 2, i < m.fired ? MUTED : PHOS);
        }
    }

    public static void drawCbrPlot(GuiGraphics g, Font font, int x, int y, int size, CbrSyncPacket p, int selected) {
        g.fill(x, y, x + size, y + size, 0xFF080402);
        HmdSymbology.corners(g, x, y, size, size, 10, WARN);
        int cx = x + size / 2;
        int cy = y + size / 2;
        int R = size / 2 - 6;
        double ox = p.ownX;
        double oz = p.ownZ;
        double span = 80;
        for (var t : p.tracks) {
            span = Math.max(span, Math.abs(t.x() - ox));
            span = Math.max(span, Math.abs(t.z() - oz));
            span = Math.max(span, Math.abs(t.ox() - ox));
            span = Math.max(span, Math.abs(t.oz() - oz));
        }
        for (var b : p.batteries) {
            span = Math.max(span, Math.abs(b.x() - ox));
            span = Math.max(span, Math.abs(b.z() - oz));
        }
        float scale = (float) ((R - 4) / Math.max(40, span));
        g.enableScissor(x + 1, y + 1, x + size - 1, y + size - 1);
        for (int pct : new int[]{33, 66, 100}) {
            ring(g, cx, cy, Math.max(3, R * pct / 100), 0x44E8A830);
        }
        drawSweep(g, cx, cy, R, WARN);
        HmdSymbology.drawWaterlineW(g, cx, cy, PHOS);

        for (var t : p.tracks) {
            int px = cx + (int) ((t.x() - ox) * scale);
            int pz = cy + (int) ((t.z() - oz) * scale);
            int qx = cx + (int) ((t.ox() - ox) * scale);
            int qz = cy + (int) ((t.oz() - oz) * scale);
            int mx = (px + qx) / 2;
            int mz = (pz + qz) / 2;
            int nx = -(pz - qz) / 6;
            int nz = (px - qx) / 6;
            HmdSymbology.dashedLine(g, qx, qz, mx + nx, mz + nz, 0xAAFF6040);
            HmdSymbology.line(g, mx + nx, mz + nz, px, pz, 0xCCE8A830);
            HmdSymbology.drawDiamond(g, px, pz, 4, AMBER);
            g.fill(qx - 1, qz - 1, qx + 2, qz + 2, WARN);
        }
        int i = 0;
        for (var b : p.batteries) {
            int px = cx + (int) ((b.x() - ox) * scale);
            int pz = cy + (int) ((b.z() - oz) * scale);
            int r = 5 + Math.min(6, b.conf() / 20);
            if (i == selected) {
                HmdSymbology.drawBox(g, px, pz, r + 3, WARN, true);
            }
            g.fill(px - r / 2, pz - r / 2, px + r / 2 + 1, pz + r / 2 + 1, WARN);
            HmdSymbology.line(g, px - r, pz - r, px + r, pz + r, 0xAAFF6040);
            HmdSymbology.line(g, px + r, pz - r, px - r, pz + r, 0xAAFF6040);
            i++;
        }
        if (p.tracks.isEmpty()) {
            g.drawString(font, p.antOk ? "NO TRACKS" : "NO ANTENNA", cx - 36, cy - 24, MUTED, false);
        }
        g.disableScissor();
        g.drawString(font, "CBR  N-UP", x + 6, y + 4, MUTED, false);
    }

    public static void drawCbrTickets(GuiGraphics g, Font font, int x, int y, int w, int h,
                                      CbrSyncPacket p, int selected) {
        sideFrame(g, font, x, y, w, h, "EMITTERS");
        int row = y + 16;
        List<CbrSyncBattery> bat = p.batteries;
        if (bat.isEmpty()) {
            g.drawString(font, p.antOk ? "无截获" : "无天线", x + 10, y + 36, MUTED, false);
            return;
        }
        for (int i = 0; i < bat.size() && row + 28 < y + h; i++) {
            var b = bat.get(i);
            boolean sel = i == selected;
            if (sel) {
                g.fill(x + 2, row - 1, x + w - 2, row + 27, 0x44A03020);
                HmdSymbology.corners(g, x + 3, row, w - 6, 26, 5, WARN);
            }
            String id = b.shipId() != 0L ? ("#" + b.shipId()) : "GPS";
            g.drawString(font, id + "  " + b.rpm() + "/min", x + 8, row + 2, AMBER, false);
            g.drawString(font, "INFL " + b.inflight(), x + 8, row + 12, MUTED, false);
            int bar = x + w - 58;
            g.fill(bar, row + 14, bar + 44, row + 20, 0xFF140806);
            g.fill(bar, row + 14, bar + Math.min(44, b.conf() * 44 / 100), row + 20, WARN);
            g.drawString(font, b.conf() + "%", bar, row + 3, MUTED, false);
            row += 30;
        }
    }

    private static void drawContact(GuiGraphics g, int px, int pz, String name, boolean sel) {
        boolean cbr = name != null && name.startsWith("CBR");
        boolean dl = NavalFcBoard.isDatalinkName(name);
        boolean linked = name != null && name.startsWith("DL*");
        if (dl) {
            HmdSymbology.drawIffFriend(g, px, pz, linked ? 7 : 5, FRIEND);
        } else if (cbr) {
            g.fill(px - 3, pz - 3, px + 4, pz + 4, 0x44FF6040);
            HmdSymbology.line(g, px - 4, pz - 4, px + 4, pz + 4, WARN);
            HmdSymbology.line(g, px + 4, pz - 4, px - 4, pz + 4, WARN);
            g.fill(px - 1, pz - 1, px + 2, pz + 2, WARN);
        } else {
            HmdSymbology.drawDiamond(g, px, pz, sel ? 6 : 4, sel ? AMBER : TEXT);
            g.fill(px - 1, pz - 1, px + 2, pz + 2, sel ? AMBER : TEXT);
        }
        if (sel && !dl) {
            HmdSymbology.drawBox(g, px, pz, 8, AMBER, true);
        }
    }

    private static void drawSweep(GuiGraphics g, int cx, int cy, int R, int col) {
        float head = sweepDeg();
        for (int k = 0; k < 8; k++) {
            double a = Math.toRadians(head - k * 5.5);
            float fade = 1f - k / 8f;
            int c = HmdSymbology.withAlpha(col, 0.04f + 0.22f * fade * fade);
            int reach = Math.max(8, R - 4);
            int ex = cx + (int) (reach * Math.cos(a));
            int ey = cy + (int) (R * Math.sin(a));
            HmdSymbology.line(g, cx, cy, ex, ey, c);
        }
        double a = Math.toRadians(head);
        int ex = cx + (int) ((R - 4) * Math.cos(a));
        int ey = cy + (int) (R * Math.sin(a));
        HmdSymbology.line(g, cx, cy, ex, ey, HmdSymbology.withAlpha(col, 0.35f));
    }

    private static void ring(GuiGraphics g, int cx, int cy, int r, int argb) {
        int step = Math.max(8, 360 / Math.max(12, r));
        int prevX = cx + r, prevY = cy;
        for (int a = step; a <= 360; a += step) {
            double rad = Math.toRadians(a);
            int px = cx + (int) (r * Math.cos(rad));
            int py = cy + (int) (r * Math.sin(rad));
            HmdSymbology.line(g, prevX, prevY, px, py, argb);
            prevX = px;
            prevY = py;
        }
    }

    public static double[] plotFrame(NavalFcBoard board, int size) {
        double cx = board.ownWorld != null && board.ownWorld.lengthSqr() > 1
                ? board.ownWorld.x
                : (board.cueValid() ? board.cuePoint.x
                : (board.contacts.isEmpty() ? 0 : board.contacts.get(0).x));
        double cz = board.ownWorld != null && board.ownWorld.lengthSqr() > 1
                ? board.ownWorld.z
                : (board.cueValid() ? board.cuePoint.z
                : (board.contacts.isEmpty() ? 0 : board.contacts.get(0).z));
        double span = 80;
        if (board.cueValid()) {
            span = Math.max(span, Math.abs(board.cuePoint.x - cx));
            span = Math.max(span, Math.abs(board.cuePoint.z - cz));
        }
        for (var c : board.contacts) {
            span = Math.max(span, Math.abs(c.x - cx));
            span = Math.max(span, Math.abs(c.z - cz));
        }
        NavalFcMission m = board.selected();
        if (m != null) {
            for (var l : m.legs) {
                span = Math.max(span, Math.abs(l.aim.x - cx));
                span = Math.max(span, Math.abs(l.aim.z - cz));
            }
            if (m.aimB != null && m.aimB.lengthSqr() > 1) {
                span = Math.max(span, Math.abs(m.aimB.x - cx));
                span = Math.max(span, Math.abs(m.aimB.z - cz));
            }
        }
        for (NavalFcPlotArc a : NavalFcPlotFxClient.arcs()) {
            span = Math.max(span, Math.abs(a.splashX - cx));
            span = Math.max(span, Math.abs(a.splashZ - cz));
            span = Math.max(span, Math.abs(a.muzzleX - cx));
            span = Math.max(span, Math.abs(a.muzzleZ - cz));
        }
        for (NavalFcPlotShell s : NavalFcPlotFxClient.shellsNow()) {
            span = Math.max(span, Math.abs(s.x - cx));
            span = Math.max(span, Math.abs(s.z - cz));
        }
        for (NavalFcPlotLaser l : NavalFcPlotFxClient.lasers()) {
            span = Math.max(span, Math.abs(l.ax - cx));
            span = Math.max(span, Math.abs(l.az - cz));
            span = Math.max(span, Math.abs(l.ox - cx));
            span = Math.max(span, Math.abs(l.oz - cz));
        }
        span *= 1.12;
        span = Math.min(12000, Math.max(60, span));
        double pxPerBlock = (size * 0.5) / span;
        return new double[]{cx, cz, pxPerBlock};
    }

    private static void drawLasersPpi(GuiGraphics g, Font font, NavalFcCicPlot plot, NavalFcBoard board) {
        List<NavalFcPlotLaser> lasers = NavalFcPlotFxClient.lasers();
        if (lasers.isEmpty()) return;
        float p = pulse();
        NavalFcPlotShell sel = NavalFcPlotFxClient.selectedShell();
        for (NavalFcPlotLaser l : lasers) {
            boolean friend = board.iffCode != 0 && l.iff != 0 && l.iff == board.iffCode;
            int col = friend ? PHOS : WARN;
            NavalFcCicFx.dashedSeg(g, plot,
                    plot.px(l.ox), plot.pz(l.oz),
                    plot.px(l.ax), plot.pz(l.az),
                    HmdSymbology.withAlpha(col, 0.40f + 0.35f * p));
            int ox = plot.px(l.ox);
            int oz = plot.pz(l.oz);
            if (plot.onDisk(ox, oz, 4)) {
                HmdSymbology.drawDiamond(g, ox, oz, 3, col);
            }
            int[] rim = plot.rim(l.ax, l.az);
            if (rim[2] == 1) {
                NavalFcCicFx.bloomPipper(g, rim[0], rim[1], 6, col, p);
                String lab = l.kind == NavalFcPlotLaser.KIND_POD ? "LAS POD" : "LST";
                g.fill(rim[0] + 6, rim[1] - 10, rim[0] + 8 + font.width(lab), rim[1], 0xAA040806);
                g.drawString(font, lab, rim[0] + 7, rim[1] - 9, col, false);
            } else {
                HmdSymbology.drawCaret(g, rim[0], rim[1], rim[0] - plot.cx(), rim[1] - plot.cy(), col);
            }
        }
        if (sel != null && sel.kind == NavalFcPlotShell.KIND_ROCKET) {
            NavalFcPlotLaser nearest = null;
            double best = 8000 * 8000;
            for (NavalFcPlotLaser l : lasers) {
                double dx = l.ax - sel.x;
                double dz = l.az - sel.z;
                double d = dx * dx + dz * dz;
                if (d < best) {
                    best = d;
                    nearest = l;
                }
            }
            if (nearest != null) {
                NavalFcCicFx.dashedSeg(g, plot,
                        plot.px(sel.x), plot.pz(sel.z),
                        plot.px(nearest.ax), plot.pz(nearest.az),
                        HmdSymbology.withAlpha(WARN, 0.55f));
            }
        }
    }

    private static void drawArcsPpi(GuiGraphics g, NavalFcCicPlot plot) {
        List<NavalFcPlotArc> arcs = NavalFcPlotFxClient.arcs();
        NavalFcPlotArc primary = pickArc();
        for (NavalFcPlotArc a : arcs) {
            int n = a.n();
            if (n < 2) continue;
            boolean main = a == primary;
            float minY = a.y[0];
            float maxY = a.y[0];
            for (int i = 1; i < n; i++) {
                if (a.y[i] < minY) minY = a.y[i];
                if (a.y[i] > maxY) maxY = a.y[i];
            }
            float spanY = Math.max(4f, maxY - minY);
            int prevX = plot.px(a.x[0]);
            int prevZ = plot.pz(a.z[0]);
            for (int i = 1; i < n; i++) {
                int sx = plot.px(a.x[i]);
                int sz = plot.pz(a.z[i]);
                float t = (a.y[i] - minY) / spanY;
                int col;
                if (!main) {
                    col = HmdSymbology.withAlpha(MUTED, 0.45f);
                    NavalFcCicFx.dashedSeg(g, plot, prevX, prevZ, sx, sz, col);
                } else {
                    col = lerpPhosAmber(t);
                    NavalFcCicFx.glowSeg(g, plot, prevX, prevZ, sx, sz, col);
                }
                prevX = sx;
                prevZ = sz;
            }
            if (main) {
                NavalFcCicFx.dashedSeg(g, plot,
                        plot.px(a.muzzleX), plot.pz(a.muzzleZ),
                        plot.px(a.splashX), plot.pz(a.splashZ),
                        HmdSymbology.withAlpha(AMBER, 0.55f));
            }
        }
    }

    private static int lerpPhosAmber(float t) {
        float u = Math.max(0f, Math.min(1f, t));
        int r = (int) (0x3C + (0xE8 - 0x3C) * u);
        int gch = (int) (0xFF + (0xA8 - 0xFF) * u);
        int b = (int) (0x6A + (0x30 - 0x6A) * u);
        return 0xFF000000 | (r << 16) | (gch << 8) | b;
    }

    private static void drawSplashPpi(GuiGraphics g, Font font, NavalFcCicPlot plot, NavalFcBoard board,
                                      double ownX, double ownZ) {
        NavalFcPlotArc best = ordinanceUi(board) ? null : pickArc();
        double sx, sz, sy, tof, qe, rng;
        boolean fromSol = best != null;
        if (fromSol) {
            sx = best.splashX;
            sy = best.splashY;
            sz = best.splashZ;
            tof = best.tofSec;
            qe = best.pitchDeg;
            rng = best.rangeM;
        } else if (board.cueValid()) {
            sx = board.cuePoint.x;
            sy = board.cuePoint.y;
            sz = board.cuePoint.z;
            tof = 0;
            qe = 0;
            double ox = board.ownWorld != null ? board.ownWorld.x : sx;
            double oz = board.ownWorld != null ? board.ownWorld.z : sz;
            rng = Math.hypot(sx - ox, sz - oz);
        } else {
            return;
        }
        int[] r0 = plot.rim(sx, sz);
        float p = pulse();
        int col = fromSol ? (best.maxRange ? AMBER : WARN) : WARN;
        if (r0[2] == 1) {
            NavalFcCicFx.bloomPipper(g, r0[0], r0[1], 7, col, p);
        } else {
            HmdSymbology.drawCaret(g, r0[0], r0[1], r0[0] - plot.cx(), r0[1] - plot.cy(), col);
            HmdSymbology.drawCircle(g, r0[0], r0[1], 5, col, 12);
        }
        double brg = (Math.toDegrees(Math.atan2(sx - ownX, -(sz - ownZ))) + 360.0) % 360.0;
        String tag = fromSol
                ? String.format("FOS %03.0f/%s  TOF %.1fs  QE %.0f°", brg, formatRange(rng), tof, qe)
                : String.format("CUE %03.0f/%s", brg, formatRange(rng));
        int tx = Math.min(plot.x() + plot.size() - font.width(tag) - 4, Math.max(plot.x() + 4, r0[0] + 8));
        int ty = Math.min(plot.y() + plot.size() - 14, Math.max(plot.y() + 14, r0[1] - 12));
        g.fill(tx - 2, ty - 1, tx + font.width(tag) + 2, ty + 10, 0xCC040806);
        g.drawString(font, tag, tx, ty, col, false);
        if (fromSol) {
            String alt = String.format("ALT %.0f", sy);
            g.drawString(font, alt, tx, ty + 10, MUTED, false);
        }
    }

    private static void drawShellsPpi(GuiGraphics g, Font font, NavalFcCicPlot plot, NavalFcBoard board) {
        List<NavalFcPlotShell> shells = NavalFcPlotFxClient.shellsNow();
        if (shells.isEmpty()) return;
        float p = pulse();
        int nShow = 0;
        Vec3 cue = board != null && board.cueValid() ? board.cuePoint : null;
        for (NavalFcPlotShell s : shells) {
            NavalFcPlotFxClient.stamp(s.x, s.z);
            int tn = s.trailN();
            int prevX = Integer.MIN_VALUE, prevZ = 0;
            for (int i = 0; i < tn; i++) {
                int sx = plot.px(s.trailX[i]);
                int sz = plot.pz(s.trailZ[i]);
                if (prevX != Integer.MIN_VALUE) {
                    float fade = (i + 1f) / Math.max(1, tn);
                    NavalFcCicFx.glowSeg(g, plot, prevX, prevZ, sx, sz,
                            HmdSymbology.withAlpha(AMBER, 0.20f + 0.70f * fade));
                }
                prevX = sx;
                prevZ = sz;
            }
            int sx = plot.px(s.x);
            int sz = plot.pz(s.z);
            int col = s.kind == NavalFcPlotShell.KIND_MSL ? PHOS
                    : (s.kind == NavalFcPlotShell.KIND_ROCKET ? PHOS : AMBER);
            boolean sel = s.id != 0 && s.id == NavalFcPlotFxClient.selectedShellId();
            if (sel) col = WARN;
            if (plot.onDisk(sx, sz, 4)) {
                int vx = plot.px(s.x + s.vx * 20);
                int vz = plot.pz(s.z + s.vz * 20);
                NavalFcCicFx.glowSeg(g, plot, sx, sz, vx, vz, col);
                NavalFcCicFx.shellBlip(g, sx, sz, col, p,
                        s.kind == NavalFcPlotShell.KIND_ROCKET || s.kind == NavalFcPlotShell.KIND_MSL);
                if (sel) HmdSymbology.drawBox(g, sx, sz, 8, WARN, true);
            } else {
                int[] rim = plot.rim(s.x, s.z);
                HmdSymbology.drawCaret(g, rim[0], rim[1], rim[0] - plot.cx(), rim[1] - plot.cy(), col);
                sx = rim[0];
                sz = rim[1];
            }
            if (nShow < 5) {
                String kind = s.kind == NavalFcPlotShell.KIND_MSL ? "MSL"
                        : (s.kind == NavalFcPlotShell.KIND_ROCKET ? "RKT" : "SHL");
                float tti = NavalFcPlotFxClient.ttiSec(s, cue);
                String lab = tti < 0f ? kind
                        : (tti <= 0.05f ? kind + " IMPACT" : String.format("%s TTI %.1f", kind, tti));
                g.fill(sx + 4, sz - 10, sx + 6 + font.width(lab), sz, 0xAA020604);
                g.drawString(font, lab, sx + 5, sz - 9, col, false);
                nShow++;
            }
        }
    }

    public static void drawSolution(GuiGraphics g, Font font, int x, int y, int w, int h, NavalFcBoard board) {
        if (ordinanceUi(board)) {
            drawOrdinanceSolution(g, font, x, y, w, h, board);
            return;
        }
        sideFrame(g, font, x, y, w, h, "SOLUTION");
        NavalFcPlotArc a = pickArc();
        int green = 0;
        for (var b : board.banks) if (b.green) green++;
        String inLab = a != null && a.maxRange ? "MAX" : "IN RNG";
        String goLab = a != null && a.green ? "GREEN" : "WAIT";
        int inW = font.width(inLab) + 10;
        int goW = font.width(goLab) + 10;
        lamp(g, font, x + w - 6 - inW, y + 1, inLab, a != null && a.maxRange ? AMBER : PHOS, a != null);
        lamp(g, font, x + w - 10 - inW - goW, y + 1, goLab, a != null && a.green ? PHOS : MUTED, a != null && a.green);
        g.drawString(font, green + "/" + board.banks.size(), x + 6 + font.width("SOLUTION") + 8, y + 3, MUTED, false);
        g.enableScissor(x + 1, y + 13, x + w - 1, y + h - 1);
        try {
            if (a == null) {
                g.drawString(font, "NO SOLUTION  CUE / FIRE", x + 8, y + 18, MUTED, false);
                return;
            }
            int col = a.green ? PHOS : (a.maxRange ? AMBER : TEXT);
            NavalFcCicFx.solDigit(g, font, "QE", String.format("%.0f°", a.pitchDeg), x + 8, y + 16, col);
            NavalFcCicFx.solDigit(g, font, "TOF", String.format("%.1fs", a.tofSec), x + 70, y + 16, col);
            NavalFcCicFx.solDigit(g, font, "RNG", formatRange(a.rangeM), x + 140, y + 16, col);
        } finally {
            g.disableScissor();
            com.mojang.blaze3d.systems.RenderSystem.disableScissor();
        }
    }

    private static void drawOrdinanceSolution(GuiGraphics g, Font font, int x, int y, int w, int h, NavalFcBoard board) {
        sideFrame(g, font, x, y, w, h, "SOLUTION");
        NavalFcBoard.NavalFcBankView bank = selectedBank(board);
        boolean hi = board.highAngle;
        boolean rdy = bank != null && bank.ready > 0;
        boolean cue = board.cueValid();
        double rng = cueRange(board);
        boolean max = rng > OrdinanceBallisticFlight.RANGE_M;
        boolean green = rdy && cue && !max;
        boolean fuel = bank != null && "WAIT FUEL".equals(bank.status);
        String inLab = max ? "MAX" : (cue ? "IN RNG" : "NO TGT");
        String goLab = green ? "GREEN" : (fuel ? "FUEL" : (rdy ? "WAIT" : "STACK"));
        int inW = font.width(inLab) + 10;
        int goW = font.width(goLab) + 10;
        lamp(g, font, x + w - 6 - inW, y + 1, inLab, max ? AMBER : PHOS, cue);
        lamp(g, font, x + w - 10 - inW - goW, y + 1, goLab, green ? PHOS : MUTED, green);
        g.drawString(font, hi ? "AH" : "LOW", x + 6 + font.width("SOLUTION") + 8, y + 3, MUTED, false);
        g.enableScissor(x + 1, y + 13, x + w - 1, y + h - 1);
        try {
            double apo = hi ? OrdinanceBallisticFlight.highApo(rng) : 0.0;
            double spd = hi ? OrdinanceBallisticFlight.HIGH_CRUISE : OrdinanceBallisticFlight.LOW_SPEED;
            double tof = rng > 1 ? rng / Math.max(1.0, spd * 20.0) : 0.0;
            if (hi && rng > 1) {
                tof += apo / Math.max(1.0, spd * 20.0 * 0.85);
            }
            int col = green ? PHOS : (max ? AMBER : TEXT);
            NavalFcCicFx.solDigit(g, font, hi ? "APO" : "AGL",
                    hi ? String.format("%.0fm", apo)
                            : String.format("%.0fm", OrdinanceTerrain.AGL),
                    x + 8, y + 16, col);
            NavalFcCicFx.solDigit(g, font, "TOF", rng > 1 ? String.format("%.1fs", tof) : "--", x + 70, y + 16, col);
            NavalFcCicFx.solDigit(g, font, "RNG", rng > 1 ? formatRange(rng) : "--", x + 140, y + 16, col);
        } finally {
            g.disableScissor();
            com.mojang.blaze3d.systems.RenderSystem.disableScissor();
        }
    }

    public static void drawRangeHeight(GuiGraphics g, Font font, int x, int y, int w, int h,
                                          NavalFcBoard board) {
        if (ordinanceUi(board)) {
            drawOrdinanceRh(g, font, x, y, w, h, board);
            return;
        }
        boolean selSh = NavalFcPlotFxClient.selectedShell() != null;
        sideFrame(g, font, x, y, w, h, selSh ? "BALLISTIC  RH  SEL" : "BALLISTIC  RH");
        NavalFcPlotArc a = NavalFcPlotFxClient.rhArc();
        List<NavalFcPlotShell> shells = NavalFcPlotFxClient.shellsNow();
        int focusId = NavalFcPlotFxClient.selectedShellId();
        if (a == null || a.n() < 2) {
            g.drawString(font, selSh ? "NO TRACK" : "NO SOL", x + 22, y + h / 2 - 4, MUTED, false);
            g.drawString(font, "左键点弹体", x + 18, y + h / 2 + 8, MUTED, false);
            return;
        }
        double maxR = Math.max(40, a.rangeM);
        double maxY = 40;
        double minY = 0;
        int apoI = 0;
        double apoAlt = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < a.n(); i++) {
            double rng = Math.hypot(a.x[i] - a.muzzleX, a.z[i] - a.muzzleZ);
            maxR = Math.max(maxR, rng);
            double alt = a.y[i] - a.muzzleY;
            if (alt > apoAlt) {
                apoAlt = alt;
                apoI = i;
            }
            maxY = Math.max(maxY, alt);
            minY = Math.min(minY, alt);
        }
        for (NavalFcPlotShell s : shells) {
            maxR = Math.max(maxR, Math.hypot(s.x - a.muzzleX, s.z - a.muzzleZ));
            maxY = Math.max(maxY, s.y - a.muzzleY);
        }
        maxY = Math.max(20, maxY * 1.18);
        int left = x + 28;
        int right = x + w - 8;
        int top = y + 18;
        int bot = y + h - 8;
        int innerW = Math.max(8, right - left);
        int innerH = Math.max(6, bot - top);
        if (innerH < 6) innerH = 6;
        g.enableScissor(x + 2, y + 14, x + w - 2, y + h - 1);
        try {
        g.fill(left, bot, right, bot + 1, MUTED);
        g.fill(left, top, left + 1, bot, MUTED);
        String rngLab = formatRange(maxR);
        g.drawString(font, rngLab, right - font.width(rngLab), top - 2, MUTED, false);
        g.drawString(font, String.format("%.0f", maxY), x + 4, top, MUTED, false);

        int prevX = Integer.MIN_VALUE, prevY = 0;
        int col = a.green ? PHOS : AMBER;
        for (int i = 0; i < a.n(); i++) {
            double rng = Math.hypot(a.x[i] - a.muzzleX, a.z[i] - a.muzzleZ);
            double alt = a.y[i] - a.muzzleY;
            int px = left + (int) (rng / maxR * innerW);
            int py = bot - (int) ((alt - minY) / Math.max(1, maxY - minY) * innerH);
            if (prevX != Integer.MIN_VALUE) {
                NavalFcCicFx.rhFill(g, prevX, prevY, px, py, bot, col);
                HmdSymbology.line(g, prevX, prevY, px, py, col);
            }
            prevX = px;
            prevY = py;
        }
        int apoX = left + (int) (Math.hypot(a.x[apoI] - a.muzzleX, a.z[apoI] - a.muzzleZ) / maxR * innerW);
        int apoY = bot - (int) ((a.y[apoI] - a.muzzleY - minY) / Math.max(1, maxY - minY) * innerH);
        HmdSymbology.drawDiamond(g, apoX, apoY, 3, AMBER);
        g.drawString(font, "APO", apoX + 4, apoY - 8, MUTED, false);

        int spx = left + (int) (a.rangeM / maxR * innerW);
        int spy = bot - (int) ((a.splashY - a.muzzleY - minY) / Math.max(1, maxY - minY) * innerH);
        HmdSymbology.drawCircle(g, spx, spy, 4, WARN, 8);
        g.fill(spx - 1, spy - 1, spx + 2, spy + 2, WARN);

        for (NavalFcPlotShell s : shells) {
            double rng = Math.hypot(s.x - a.muzzleX, s.z - a.muzzleZ);
            double alt = s.y - a.muzzleY;
            int px = left + (int) (rng / maxR * innerW);
            int py = bot - (int) ((alt - minY) / Math.max(1, maxY - minY) * innerH);
            boolean sel = s.id != 0 && s.id == focusId;
            NavalFcCicFx.shellBlip(g, px, py, sel ? WARN : AMBER, pulse(),
                    s.kind == NavalFcPlotShell.KIND_ROCKET || s.kind == NavalFcPlotShell.KIND_MSL);
            if (sel) HmdSymbology.drawBox(g, px, py, 6, WARN, true);
        }
        } finally {
            g.disableScissor();
            com.mojang.blaze3d.systems.RenderSystem.disableScissor();
        }
    }

    private static NavalFcPlotArc pickArc() {
        return NavalFcPlotFxClient.pickArc();
    }

    private static double cueRange(NavalFcBoard board) {
        if (board == null || !board.cueValid() || board.ownWorld == null || board.cuePoint == null) return 0;
        return Math.hypot(board.cuePoint.x - board.ownWorld.x, board.cuePoint.z - board.ownWorld.z);
    }

    private static void drawOrdinanceRh(GuiGraphics g, Font font, int x, int y, int w, int h, NavalFcBoard board) {
        boolean hi = board.highAngle;
        sideFrame(g, font, x, y, w, h, hi ? "PENETRATE  AH" : "PENETRATE  LOW");
        int left = x + 28;
        int right = x + w - 8;
        int top = y + 18;
        int bot = y + h - 8;
        int innerW = Math.max(8, right - left);
        int innerH = Math.max(6, bot - top);
        g.enableScissor(x + 2, y + 14, x + w - 2, y + h - 1);
        try {
            g.fill(left, bot, right, bot + 1, MUTED);
            g.fill(left, top, left + 1, bot, MUTED);
            double ownX = board.ownWorld != null ? board.ownWorld.x : 0;
            double ownY = board.ownWorld != null ? board.ownWorld.y : 64;
            double ownZ = board.ownWorld != null ? board.ownWorld.z : 0;
            double rng = cueRange(board);
            if (rng < 1) rng = hi ? OrdinanceBallisticFlight.RANGE_M : 800;
            double cueY = board.cueValid() ? board.cuePoint.y : ownY;
            double cruiseY = hi ? OrdinanceBallisticFlight.highApo(rng) : ownY + OrdinanceTerrain.AGL;
            List<NavalFcPlotShell> shells = NavalFcPlotFxClient.shellsNow();
            double minAlt = Math.min(ownY, cueY) - 8;
            double maxAlt = Math.max(cruiseY, Math.max(ownY, cueY));
            for (NavalFcPlotShell s : shells) {
                if (s.kind != NavalFcPlotShell.KIND_MSL && s.kind != NavalFcPlotShell.KIND_ROCKET) continue;
                maxAlt = Math.max(maxAlt, s.y);
                minAlt = Math.min(minAlt, s.y);
                int tn = s.trailN();
                for (int i = 0; i < tn; i++) {
                    maxAlt = Math.max(maxAlt, s.trailY[i]);
                    minAlt = Math.min(minAlt, s.trailY[i]);
                }
            }
            maxAlt = Math.max(minAlt + 24, maxAlt * 1.06);
            String rngLab = formatRange(rng);
            g.drawString(font, rngLab, right - font.width(rngLab), top - 2, MUTED, false);
            String altLab = String.format("%.0fm", maxAlt);
            g.drawString(font, altLab, x + 2, top, MUTED, false);
            double climbR = rng * (hi ? 0.06 : 0.10);
            double diveRemain = hi
                    ? OrdinanceBallisticFlight.highDiveRemain(rng, cruiseY)
                    : rng * 0.14;
            double diveR = Math.min(rng * 0.85, Math.max(40.0, diveRemain));
            int[] xs = new int[]{
                    left,
                    left + (int) (climbR / rng * innerW),
                    left + (int) ((rng - diveR) / rng * innerW),
                    right - 2
            };
            int[] ys = new int[]{
                    rhY(bot, innerH, minAlt, maxAlt, ownY),
                    rhY(bot, innerH, minAlt, maxAlt, cruiseY),
                    rhY(bot, innerH, minAlt, maxAlt, cruiseY),
                    rhY(bot, innerH, minAlt, maxAlt, cueY)
            };
            int planCol = MUTED;
            for (int i = 1; i < xs.length; i++) {
                NavalFcCicFx.rhFill(g, xs[i - 1], ys[i - 1], xs[i], ys[i], bot, planCol);
                HmdSymbology.line(g, xs[i - 1], ys[i - 1], xs[i], ys[i], planCol);
            }
            if (hi) {
                int apoX = left + (int) (0.45 * innerW);
                int apoY = rhY(bot, innerH, minAlt, maxAlt, cruiseY);
                HmdSymbology.drawDiamond(g, apoX, apoY, 3, AMBER);
                g.drawString(font, "APO", apoX + 4, apoY - 8, MUTED, false);
            } else {
                g.drawString(font, "AGL", left + innerW * 40 / 100,
                        rhY(bot, innerH, minAlt, maxAlt, cruiseY) - 10, MUTED, false);
            }
            HmdSymbology.drawCircle(g, right - 2, ys[ys.length - 1], 4, WARN, 8);
            NavalFcPlotShell live = null;
            for (NavalFcPlotShell s : shells) {
                if (s.kind != NavalFcPlotShell.KIND_MSL && s.kind != NavalFcPlotShell.KIND_ROCKET) continue;
                int tn = s.trailN();
                int prevX = Integer.MIN_VALUE, prevY = 0;
                for (int i = 0; i < tn; i++) {
                    double tr = Math.hypot(s.trailX[i] - ownX, s.trailZ[i] - ownZ);
                    int px = left + (int) (Math.min(rng, Math.max(0, tr)) / rng * innerW);
                    int py = rhY(bot, innerH, minAlt, maxAlt, s.trailY[i]);
                    if (prevX != Integer.MIN_VALUE) {
                        HmdSymbology.line(g, prevX, prevY, px, py, PHOS);
                    }
                    prevX = px;
                    prevY = py;
                }
                double sr = Math.hypot(s.x - ownX, s.z - ownZ);
                int px = left + (int) (Math.min(rng, Math.max(0, sr)) / rng * innerW);
                int py = rhY(bot, innerH, minAlt, maxAlt, s.y);
                if (prevX != Integer.MIN_VALUE) {
                    HmdSymbology.line(g, prevX, prevY, px, py, PHOS);
                }
                NavalFcCicFx.shellBlip(g, px, py, WARN, pulse(), true);
                live = s;
            }
            if (live != null) {
                String liveAlt = String.format("ALT %.0f", live.y);
                int lx = Math.min(right - font.width(liveAlt) - 2, left + innerW / 2);
                g.drawString(font, liveAlt, lx, top + 8, PHOS, false);
            }
        } finally {
            g.disableScissor();
            com.mojang.blaze3d.systems.RenderSystem.disableScissor();
        }
    }

    private static int rhY(int bot, int innerH, double minAlt, double maxAlt, double alt) {
        double span = Math.max(1, maxAlt - minAlt);
        return bot - (int) ((alt - minAlt) / span * innerH);
    }

    private static String formatRange(double m) {
        if (m >= 1000) return String.format("%.1fkm", m / 1000.0);
        return String.format("%.0fm", m);
    }

    private static String shortId(String id, int max) {
        int dot = id.lastIndexOf(':');
        String s = dot >= 0 ? id.substring(dot + 1) : id;
        return s.length() > max ? s.substring(0, max) : s;
    }

}
