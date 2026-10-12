package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.block.entity.SensorDisplayBlockEntity;
import com.yourname.radaraddon.client.PeriscopeClientController;
import com.yourname.radaraddon.client.worldmap.WorldMapView;
import com.yourname.radaraddon.display.SensorDisplayMode;
import com.yourname.radaraddon.display.ShipSensorScan;
import com.yourname.radaraddon.display.ShipSensorScanResult;
import com.yourname.radaraddon.display.TacOsDesktopSnap;
import com.yourname.radaraddon.display.TacOsGrabLock;
import com.yourname.radaraddon.display.TacOsPlaySnap;
import com.yourname.radaraddon.display.TacOsPointerSnap;
import com.yourname.radaraddon.display.TacOsWinSnap;
import com.yourname.radaraddon.display.TacOsStratSnap;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RequestSyncPacket;
import com.yourname.radaraddon.network.SetSensorDisplayModePacket;
import com.yourname.radaraddon.network.TacOsActionPacket;
import com.yourname.radaraddon.network.TacOsStratActionPacket;
import com.yourname.radaraddon.network.TacOsStratPacket;
import com.yourname.radaraddon.network.TacOsSyncPacket;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.UUID;

/**
 * 墙屏「早期战术小电脑」桌面：图标开窗、标题拖动、角缩放、关闭。
 * 每块墙屏 master 各自一份会话。
 */
public final class ThreatDesktop {

    private static final int LAYOUT_GEN = 12; // GPS 战略桌
    private static final int ICON_COLS = 4;
    private static final int ICON_ROWS = 2;
    private static final int ICONS_PER_PAGE = ICON_COLS * ICON_ROWS;
    private static final int RESIZE_GRIP = 10;
    private static final int MIN_W = 72;
    private static final int MIN_H = 56;
    private static final int MAX_SESSIONS = 24;
    private static final LinkedHashMap<BlockPos, Session> SESSIONS =
            new LinkedHashMap<>(16, 0.75f, true);

    @Nullable private static Session cur;
    @Nullable private static BlockPos curDisplay;
    @Nullable private static PixelCanvas ppiScratch;
    @Nullable private static BlockPos lastLookDisplay;
    private static boolean applyingRemote;

    private ThreatDesktop() {}

    private static Session session(@Nullable BlockPos display) {
        BlockPos key = display != null ? display.immutable() : BlockPos.ZERO;
        Session existing = SESSIONS.get(key);
        if (existing != null) return existing;
        Session created = new Session();
        SESSIONS.put(key, created);
        while (SESSIONS.size() > MAX_SESSIONS) {
            var it = SESSIONS.entrySet().iterator();
            if (!it.hasNext()) break;
            it.next();
            it.remove();
        }
        return created;
    }

    /** 是否正在拖/缩放（贴图池加速刷新） */
    public static boolean isInteracting(@Nullable BlockPos display) {
        if (display == null) return false;
        Session s = SESSIONS.get(display.immutable());
        if (s == null) return false;
        if (s.dragApp != null && (s.dragging || s.resizing)) return true;
        long now = System.currentTimeMillis();
        for (TacOsPointerSnap p : s.peers) {
            if (p != null && p.grabKind != TacOsGrabLock.KIND_NONE && now - p.lastMs <= 1200L) {
                return true;
            }
        }
        // 贪吃蛇 / MSL 实景：加快重绘
        for (Win w : s.wins) {
            if (!w.open) continue;
            if (w.app == App.SNAKE && s.play.snakeLive()) {
                return true;
            }
            if (w.app == App.REACT && (s.play.reactPhase == TacOsPlaySnap.REACT_WAIT
                    || s.play.reactPhase == TacOsPlaySnap.REACT_GO)) {
                return true;
            }
            if (w.app == App.BOARD) return true;
            if (w.app == App.MSL) return true;
        }
        return hasRecentPeers(s);
    }

    /** 桌面 UI 序号，变化时强制 THREAT 重绘 */
    public static int uiSerial(@Nullable BlockPos display) {
        if (display == null) return 0;
        Session s = SESSIONS.get(display.immutable());
        return s == null ? 0 : s.uiSerial;
    }

    private static void bumpUi() {
        Session s = cur;
        if (s != null) {
            s.uiSerial++;
            if (!applyingRemote) {
                if (s.dragApp != null) s.winDirty = s.dragApp;
                else s.deskDirty = true;
                if (!s.bootstrapped) s.deskDirty = true;
            }
        }
    }

    private static void bumpWin(App a) {
        Session s = cur;
        if (s == null) return;
        s.uiSerial++;
        if (!applyingRemote) {
            s.winDirty = a;
            if (!s.bootstrapped) s.deskDirty = true;
        }
    }

    private static void bumpChrome() {
        Session s = cur;
        if (s == null) return;
        s.uiSerial++;
        if (!applyingRemote) {
            s.chromeDirty = true;
            if (!s.bootstrapped) s.deskDirty = true;
        }
    }

    /** 拆墙/解绑时清会话 */
    public static void clearSession(@Nullable BlockPos display) {
        if (display == null) return;
        SESSIONS.remove(display.immutable());
    }

    public static void clearAllSessions() {
        SESSIONS.clear();
        lastLookDisplay = null;
    }

    /** 客户端：块不存在时清幽灵会话 */
    public static void tickCleanup() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || SESSIONS.isEmpty()) return;
        SESSIONS.entrySet().removeIf(e -> {
            if (e.getKey().equals(BlockPos.ZERO)) return false;
            return !(ExistingBlockEntities.get(mc.level, e.getKey()) instanceof SensorDisplayBlockEntity);
        });
    }

    private static void withSession(@Nullable BlockPos display, Runnable r) {
        Session prev = cur;
        BlockPos prevDisp = curDisplay;
        cur = session(display);
        curDisplay = display != null ? display.immutable() : null;
        try {
            r.run();
        } finally {
            cur = prev;
            curDisplay = prevDisp;
        }
    }

    public static void paint(PixelCanvas c,
                             @Nullable BlockPos display,
                             @Nullable BlockPos search,
                             @Nullable BlockPos sonar,
                             @Nullable BlockPos tracking,
                             @Nullable BlockPos peri,
                             @Nullable BlockPos airborne) {
        if (c == null) return;
        withSession(display, () -> paintInner(c, search, sonar, tracking, peri, airborne));
    }

    private static void paintInner(PixelCanvas c,
                                   @Nullable BlockPos search,
                                   @Nullable BlockPos sonar,
                                   @Nullable BlockPos tracking,
                                   @Nullable BlockPos peri,
                                   @Nullable BlockPos airborne) {
        PpiText.begin(c);
        int size = c.size;
        int content = Math.max(64, (int) (size * PpiModeButtons.STRIP_U0));
        Session s = cur;
        if (s != null) {
            s.lastContent = content;
            s.lastSize = size;
        }
        ensureLayout(content, size);
        maybeLogAlerts(peri, tracking);
        if (s != null) {
            s.searchPos = search;
            s.sonarPos = sonar;
            s.trackingPos = tracking;
            s.periPos = peri;
            s.airbornePos = airborne;
        }
        BlockPos anchor = peri != null ? peri
                : (search != null ? search : (tracking != null ? tracking : sonar));
        if (s != null) {
            TacOsPanels.refreshAlertState(s.alertState, peri, search, sonar, tracking,
                    TacShipInstruments.resolve(anchor));
        }

        c.fill(0, 0, content, size, 0xFF1A2A22);
        for (int x = 0; x < content; x += 16) c.vLine(x, 0, size - 1, 0xFF15241E);
        for (int y = 0; y < size; y += 16) c.hLine(0, content - 1, y, 0xFF15241E);
        // 扫描线必须用不透明暗色：hLine/fill 是覆盖写，低 alpha 会把方块底图
        // sensor_display_screen.png 透出来（多联屏会看成「好几个蓝色雷达图」）
        for (int y = 0; y < size; y += 3) c.hLine(0, content - 1, y, 0xFF121C18);

        c.fill(0, 0, content, 11, 0xFF0C1812);
        PpiText.drawTiny(c, "TAC-OS 1.9", 3, 3, 0xFFB8FFE0);
        paintSeats(c, content);
        long t = System.currentTimeMillis() / 1000;
        PpiText.drawTiny(c, String.format("%02d:%02d", (t / 60) % 60, t % 60), content - 28, 3, 0xFF6A8878);

        paintIcons(c, content, size);
        paintWindows(c, content, size, search, sonar, tracking, peri, airborne);
        paintPeers(c, content, size);

        // 底栏：有危急告警优先，否则 LIVE
        c.fill(0, size - 10, content, size, 0xFF0C1812);
        String bar;
        int barCol;
        if (s != null && s.alertState.topLine != null && !s.alertState.topLine.isEmpty()) {
            bar = s.alertState.topLine;
            barCol = s.alertState.topCol;
            if ((System.currentTimeMillis() / 400) % 2 == 0) bar = "* " + bar;
        } else {
            Win top = topOpen();
            bar = top == null ? "CLICK ICON" : (top.app.label + " LIVE");
            barCol = top != null ? top.app.accent : 0xFF6A8878;
        }
        PpiText.drawTiny(c, bar.length() > 14 ? bar.substring(0, 14) : bar, 3, size - 8, barCol);
        int ops = 1 + (s != null ? livePeerCount(s) : 0);
        PpiText.drawTiny(c, openCount() + "W " + ops + "OP", content / 2 - 16, size - 8, 0xFF4A7060);
        PpiText.drawTiny(c, s != null && s.dockCollapsed ? "DOCK" : "SIZE", content - 22, size - 8, 0xFF4A7060);
    }

    private static void maybeLogAlerts(@Nullable BlockPos peri, @Nullable BlockPos tracking) {
        Session s = cur;
        if (s == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        double tipY;
        if (PeriscopeClientController.isActive && peri != null
                && peri.equals(PeriscopeClientController.activePeriscopePos)) {
            tipY = PeriscopeClientController.getTipPos().y;
        } else if (peri != null) {
            PeriscopeViewPose pose = PeriscopePoseHelper.resolve(mc.level, peri);
            tipY = pose != null && pose.tip != null ? pose.tip.y
                    : (mc.player != null ? mc.player.getY() : 64);
        } else {
            tipY = mc.player != null ? mc.player.getY() : 64;
        }
        if (mc.player != null) RadarSeaMask.seaLevelAt(mc.level, mc.player.getX(), mc.player.getZ());
        boolean mask = RadarSeaMask.isSearchRadarFlooded(mc.level, tipY);
        if (mask && !s.lastMaskSeen) {
            TacOsPanels.pushLog(s.log, "RADAR MASK");
        }
        s.lastMaskSeen = mask;

        var tr = SensorFeedCache.getTracking(tracking);
        long lock = tr != null ? tr.lockedShipId : 0;
        if (lock != 0 && lock != s.lastLockSeen) {
            long shown = lock == Long.MIN_VALUE ? 0 : Math.abs(lock) % 10000;
            TacOsPanels.pushLog(s.log, "LOCK " + shown);
        } else if (lock == 0 && s.lastLockSeen != 0) {
            TacOsPanels.pushLog(s.log, "UNLOCK");
        }
        s.lastLockSeen = lock;
    }

    private static void ensureLayout(int content, int size) {
        Session s = cur;
        if (s == null || s.layoutGen == LAYOUT_GEN) return;
        s.layoutGen = LAYOUT_GEN;
        int icon = iconSize(content);
        int iconBand = s.dockCollapsed ? 16 : (14 + ICON_ROWS * (icon + 11) + 12);
        int dockW = s.dockCollapsed ? 28 : (6 + ICON_COLS * (icon + 14));
        int ww = Math.max(96, Math.min(content - dockW - 8, content * 48 / 100));
        int wh = Math.max(88, size * 42 / 100);
        int[][] def = {
                {dockW + 4, Math.max(14, iconBand)},
                {content - ww - 6, Math.max(14, iconBand)},
                {dockW + 4, Math.min(size - wh - 12, iconBand + 8)},
                {content - ww - 6, Math.min(size - wh - 12, iconBand + wh / 3)},
                {dockW + 8, size - wh - 14}
        };
        for (int i = 0; i < s.wins.length; i++) {
            Win w = s.wins[i];
            w.w = ww;
            w.h = wh;
            int[] d = def[Math.min(i % def.length, def.length - 1)];
            w.x = d[0] + (i % 3) * 4;
            w.y = d[1] + (i % 2) * 6;
            w.open = false;
            w.z = 0;
        }
        s.zTop = 1;
        s.missionStartMs = System.currentTimeMillis();
        s.dockCollapsed = false;
        openDefaultDesktop(content, size);
        TacOsPanels.pushLog(s.log, "TAC BOOT");
    }

    /** 开机默认仪表窗（无 SUR/DIV/FCS 预设条） */
    private static void openDefaultDesktop(int content, int size) {
        Session s = cur;
        if (s == null) return;
        for (Win w : s.wins) {
            w.open = false;
            w.offlineStub = false;
            w.z = 0;
        }
        s.zTop = 1;
        int icon = iconSize(content);
        int band = s.dockCollapsed ? 16 : (14 + ICON_ROWS * (icon + 11) + 12);
        int ww = Math.max(100, content * 42 / 100);
        int wh = Math.max(90, size * 40 / 100);
        App[] open = {App.GYRO, App.SPD, App.ALRT, App.MSL};
        int[][] slots = {
                {4, band},
                {content - ww - 4, band},
                {4, Math.min(size - wh - 12, band + wh / 2)},
                {content - ww - 4, Math.min(size - wh - 12, band + 6)}
        };
        for (int i = 0; i < open.length; i++) {
            Win w = winOf(open[i]);
            if (w == null) continue;
            w.open = true;
            w.z = ++s.zTop;
            w.openMs = System.currentTimeMillis();
            w.w = ww;
            w.h = wh;
            int[] sl = slots[Math.min(i, slots.length - 1)];
            w.x = Mth.clamp(sl[0], 0, content - 40);
            w.y = Mth.clamp(sl[1], 12, size - 40);
        }
        syncWallRadioListen(true);
        bumpUi();
    }

    private static void paintIcons(PixelCanvas c, int content, int size) {
        Session s = cur;
        int icon = iconSize(content);
        int gap = 4;
        int x0 = 4;
        int y0 = 14;

        // 收起/展开钮
        boolean collapsed = s != null && s.dockCollapsed;
        c.fill(x0, y0, x0 + 14, y0 + 9, 0xFF0C1812);
        PpiText.drawTiny(c, collapsed ? ">" : "v", x0 + 4, y0 + 1, 0xFF3CFF9A);
        if (collapsed) {
            PpiText.drawTiny(c, "APPS", x0 + 16, y0 + 1, 0xFF6A8878);
            return;
        }

        App[] apps = App.values();
        int pages = Math.max(1, (apps.length + ICONS_PER_PAGE - 1) / ICONS_PER_PAGE);
        int page = s != null ? Mth.clamp(s.iconPage, 0, pages - 1) : 0;
        if (s != null) s.iconPage = page;
        int start = page * ICONS_PER_PAGE;
        int end = Math.min(apps.length, start + ICONS_PER_PAGE);
        for (int i = start; i < end; i++) {
            App a = apps[i];
            int local = i - start;
            int col = local % ICON_COLS;
            int row = local / ICON_COLS;
            int ix = x0 + col * (icon + gap + 6);
            int iy = y0 + 10 + row * (icon + 11);
            if (ix + icon > content - 4 || iy + icon > size - 12) continue;
            boolean open = isOpen(a);
            int bg = open ? 0xFF2A4838 : 0xFF142820;
            int bd = open ? a.accent : 0xFF3A5848;
            c.fill(ix, iy, ix + icon, iy + icon, bg);
            c.hLine(ix, ix + icon - 1, iy, bd);
            c.hLine(ix, ix + icon - 1, iy + icon - 1, bd);
            c.vLine(ix, iy, iy + icon - 1, bd);
            c.vLine(ix + icon - 1, iy, iy + icon - 1, bd);
            c.fill(ix + 3, iy + 3, ix + icon - 3, iy + 6, a.accent);
            PpiText.drawTiny(c, a.label, ix + 1, iy + icon / 2 - 2, 0xFFE8FFE0);
        }
        int py = y0 + 10 + ICON_ROWS * (icon + 11) + 1;
        if (py + 8 < size - 10) {
            c.fill(x0, py, x0 + 48, py + 9, 0xFF0C1812);
            PpiText.drawTiny(c, "<", x0 + 2, py + 1, page > 0 ? 0xFF3CFF9A : 0xFF3A5848);
            PpiText.drawTiny(c, (page + 1) + "/" + pages, x0 + 14, py + 1, 0xFF6A8878);
            PpiText.drawTiny(c, ">", x0 + 40, py + 1, page < pages - 1 ? 0xFF3CFF9A : 0xFF3A5848);
        }
    }

    private static void paintWindows(PixelCanvas c, int content, int size,
                                     @Nullable BlockPos search, @Nullable BlockPos sonar,
                                     @Nullable BlockPos tracking, @Nullable BlockPos peri,
                                     @Nullable BlockPos airborne) {
        Session s = cur;
        if (s == null) return;
        Win[] order = s.wins.clone();
        java.util.Arrays.sort(order, (a, b) -> Integer.compare(a.z, b.z));
        for (Win w : order) {
            if (!w.open) continue;
            paintOneWindow(c, content, size, w, search, sonar, tracking, peri, airborne);
        }
    }

    private static void paintOneWindow(PixelCanvas c, int content, int size, Win w,
                                       @Nullable BlockPos search, @Nullable BlockPos sonar,
                                       @Nullable BlockPos tracking, @Nullable BlockPos peri,
                                       @Nullable BlockPos airborne) {
        Session s = cur;
        int x = Mth.clamp(w.x, 0, content - 20);
        int y = Mth.clamp(w.y, 11, size - 20);
        int ww = Mth.clamp(w.w, MIN_W, content - 4);
        int wh = Mth.clamp(w.h, MIN_H, size - 22);
        if (x + ww > content) ww = content - x;
        if (y + wh > size - 10) wh = size - 10 - y;
        w.x = x;
        w.y = y;
        w.w = ww;
        w.h = wh;

        boolean focus = s != null && w.z == s.zTop;
        TacOsPointerSnap grabber = grabberForWindow(w.app);
        int grabCol = grabber != null ? peerColor(grabber.uuid) : 0;
        int chrome = grabber != null ? grabCol : (focus ? 0xFF3CFF9A : 0xFF1A3830);
        int titleBg = grabber != null ? 0xFF102018 : (focus ? 0xFF1A4030 : 0xFF0E1C16);
        int bodyBg = focus ? 0xFF0A1410 : 0xFF08100C;
        c.fill(x, y, x + ww, y + wh, bodyBg);
        c.fill(x, y, x + ww, y + 10, titleBg);
        c.hLine(x, x + ww - 1, y, chrome);
        c.hLine(x, x + ww - 1, y + wh - 1, chrome);
        c.vLine(x, y, y + wh - 1, chrome);
        c.vLine(x + ww - 1, y, y + wh - 1, chrome);
        if (focus) c.hLine(x + 1, x + ww - 2, y + 1, 0x663CFF9A);

        int titleCol = grabber != null ? grabCol : (focus ? w.app.accent : dim(w.app.accent, 0.55f));
        String title = w.app.label;
        if (grabber != null) title = w.app.label + " " + peerLabel(grabber);
        PpiText.drawTiny(c, title.length() > 10 ? title.substring(0, 10) : title, x + 3, y + 2, titleCol);
        long now = System.currentTimeMillis();
        if (w.openMs > 0 && now - w.openMs < 420) {
            float u = (now - w.openMs) / 420f;
            int sx = x + 2 + (int) (u * (ww - 4));
            c.vLine(sx, y + 1, y + 8, 0xCCB8FFE0);
        }
        int cx0 = x + ww - 10;
        c.fill(cx0, y + 1, x + ww - 1, y + 9, focus ? 0xFF502018 : 0xFF301810);
        PpiText.drawTiny(c, "X", cx0 + 2, y + 2, 0xFFFF8866);

        // 右下角缩放抓手
        int gx = x + ww - RESIZE_GRIP;
        int gy = y + wh - RESIZE_GRIP;
        c.hLine(gx + 2, x + ww - 2, gy + 3, focus ? 0xFF3CFF9A : 0xFF2A4838);
        c.hLine(gx + 4, x + ww - 2, gy + 6, focus ? 0xFF3CFF9A : 0xFF2A4838);
        c.hLine(gx + 6, x + ww - 2, gy + 9, focus ? 0xFF3CFF9A : 0xFF2A4838);

        int bodyX = x + 2;
        int bodyY = y + 11;
        int bodyW = ww - 4;
        int bodyH = wh - 13;
        if (w.offlineStub) {
            paintNoOnline(c, bodyX, bodyY, bodyW, bodyH, w.app);
        } else {
            BlockPos anchor = peri != null ? peri
                    : (search != null ? search : (tracking != null ? tracking : sonar));
            TacShipInstruments.Attitude att = TacShipInstruments.resolve(anchor);

            switch (w.app) {
                case FCS -> embedTracking(c, bodyX, bodyY, bodyW, bodyH, tracking);
                case SEARCH -> embedSearch(c, bodyX, bodyY, bodyW, bodyH, search);
                case SONAR -> embedSonar(c, bodyX, bodyY, bodyW, bodyH, sonar);
                case MARK -> embedMark(c, bodyX, bodyY, bodyW, bodyH, search, sonar);
                case DEPTH -> bodyDepth(c, bodyX, bodyY, bodyY + bodyH, bodyX + bodyW, peri);
                case GYRO, AH, SPD, SAT -> embedInstrument(c, bodyX, bodyY, bodyW, bodyH, w.app,
                        search, sonar, tracking, peri);
                case MSL -> embedMsl(c, bodyX, bodyY, bodyW, bodyH);
                case AIR -> embedAir(c, bodyX, bodyY, bodyW, bodyH, airborne);
                case OP -> TacOsPanels.paintOp(c, bodyX, bodyY, bodyX + bodyW, bodyY + bodyH, peri);
                case LOCK -> TacOsPanels.paintLock(c, bodyX, bodyY, bodyX + bodyW, bodyY + bodyH,
                        tracking, sonar, airborne);
                case HYDRO -> TacOsPanels.paintHydro(c, bodyX, bodyY, bodyW, bodyH, sonar, peri);
                case ALRT -> TacOsPanels.paintAlrt(c, bodyX, bodyY, bodyX + bodyW, bodyY + bodyH,
                        peri, search, sonar, tracking, att, s != null ? s.alertState : null);
                case CLK -> TacOsPanels.paintClk(c, bodyX, bodyY, bodyX + bodyW, bodyY + bodyH,
                        s != null ? s.missionStartMs : now);
                case POS -> TacOsPanels.paintPos(c, bodyX, bodyY, bodyX + bodyW, bodyY + bodyH, att);
                case LOG -> TacOsPanels.paintLog(c, bodyX, bodyY, bodyX + bodyW, bodyY + bodyH,
                        s != null ? s.log : null);
                case RADIO -> TacOsPanels.paintRadio(c, bodyX, bodyY, bodyX + bodyW, bodyY + bodyH,
                        s != null ? s.play : null);
                case REACT, MINE, SNAKE -> TacOsGames.paint(w.app, c, bodyX, bodyY, bodyX + bodyW, bodyY + bodyH,
                        s != null ? s.play : null, now);
                case BOARD -> {
                    if (s != null) ensureStratView(s, att);
                    TacOsStratPainter.paint(c, bodyX, bodyY, bodyX + bodyW, bodyY + bodyH,
                            s != null ? s.stratView : new WorldMapView(),
                            s != null ? s.strat : null,
                            s != null ? s.stratSelect : 0L);
                }
            }
        }
        if (!focus) {
            // 暗化未聚焦窗：覆盖写用不透明灰绿，避免打穿到底图
            for (int yy = bodyY; yy < bodyY + bodyH; yy += 2) {
                c.hLine(bodyX, bodyX + bodyW - 1, yy, 0xFF060A08);
            }
        }
    }

    private static void paintNoOnline(PixelCanvas c, int bx, int by, int bw, int bh, App app) {
        c.fill(bx, by, bx + bw, by + bh, 0xFF080C0A);
        int cx = bx + bw / 2;
        int cy = by + bh / 2;
        PpiText.drawCentered(c, "NO ONLINE", cx, cy - 6, 0xFFFF6644);
        PpiText.drawCentered(c, app.label, cx, cy + 4, 0xFF6A8878);
        PpiText.drawCentered(c, "NO DEVICE", cx, cy + 12, 0xFF4A6058);
    }

    private static int dim(int argb, float mul) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.min(255, (int) (((argb >> 16) & 0xFF) * mul));
        int g = Math.min(255, (int) (((argb >> 8) & 0xFF) * mul));
        int b = Math.min(255, (int) ((argb & 0xFF) * mul));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static void embedInstrument(PixelCanvas c, int bx, int by, int bw, int bh, App app,
                                        @Nullable BlockPos search, @Nullable BlockPos sonar,
                                        @Nullable BlockPos tracking, @Nullable BlockPos peri) {
        BlockPos anchor = peri != null ? peri
                : (search != null ? search : (tracking != null ? tracking : sonar));
        TacShipInstruments.Attitude att = TacShipInstruments.resolve(anchor);
        int side = Math.min(bw, bh);
        PixelCanvas s = scratch(side);
        switch (app) {
            case GYRO -> TacShipInstruments.paintGyro(s, att);
            case AH -> TacShipInstruments.paintHorizon(s, att);
            case SPD -> TacShipInstruments.paintSpeed(s, att);
            case SAT -> TacShipInstruments.paintSatMap(s, att, search, sonar);
            default -> s.clear(0xFF081018);
        }
        c.blitScaled(s, bx, by, bw, bh);
    }

    /** MSL 窗口：有实景则透明留给 GPU 叠层；否则数据板 */
    private static void embedMsl(PixelCanvas c, int bx, int by, int bw, int bh) {
        MissileChaseFeedCapture.requestWall();
        boolean track = MissileChaseFeedCapture.hasTrack();
        boolean live = track && MissileChaseFeedCapture.hasFrame()
                && OptClientSettings.quality() != OptClientSettings.Quality.OFF;

        int cx = bx + bw / 2;
        int cy = by + bh / 2;

        if (!track) {
            c.fill(bx, by, bx + bw, by + bh, 0xFF040810);
            PpiText.drawCentered(c, "NO MSL", cx, cy - 4, 0xFFFF8866);
            PpiText.drawCentered(c, "WAIT FIRE", cx, cy + 6, 0xFF6A8878);
            return;
        }

        if (live) {
            // 透明：BER 叠 GPU feed
            c.fill(bx, by, bx + bw, by + bh, 0x00000000);
        } else {
            c.fill(bx, by, bx + bw, by + bh, 0xFF040810);
        }

        c.hLine(cx - 8, cx + 8, cy, 0xAAFFAA88);
        c.vLine(cx, cy - 6, cy + 6, 0xAAFFAA88);
        PpiText.drawTiny(c, live ? "CHASE" : "TRACK", bx + 3, by + 3, 0xFFFFCCAA);
        String name = MissileChaseFeedCapture.trackName();
        if (name != null && !name.isEmpty()) {
            String clip = name.length() > 14 ? name.substring(0, 14) : name;
            PpiText.drawTiny(c, clip, bx + 3, by + 11, 0xFF88CCAA);
        }
        double d = MissileChaseFeedCapture.trackDist();
        if (d >= 0) {
            PpiText.drawTiny(c, String.format("R %.0fm", d), bx + 3, by + 20, 0xFFB8FFE0);
        }
        double alt = MissileChaseFeedCapture.trackAlt();
        if (!Double.isNaN(alt)) {
            PpiText.drawTiny(c, String.format("ALT %.0f", alt), bx + 3, by + 29, 0xFFFFEE88);
        }
        PpiText.drawTiny(c, live ? (MissileChaseFeedCapture.isSubmergedTrack() ? "HOLD" : "LIVE") : "WAIT",
                bx + 3, by + bh - 10,
                live ? (MissileChaseFeedCapture.isSubmergedTrack() ? 0xFF66CCFF : 0xFF3CFF9A) : 0xFFFFAA66);
        if (MissileChaseFeedCapture.isSubmergedTrack()) {
            PpiText.drawTiny(c, "SUB", bx + bw - 18, by + 3, 0xFF66CCFF);
        }
    }

    /**
     * MSL 窗口内容区（像素），供 BER 叠 GPU feed。
     * @return [x0,y0,x1,y1] 相对整张墙屏画布，或 null
     */
    @Nullable
    public static int[] mslBodyRectPx(@Nullable BlockPos display) {
        if (display == null) return null;
        Session s = SESSIONS.get(display.immutable());
        if (s == null) return null;
        Win best = null;
        for (Win w : s.wins) {
            if (w.app == App.MSL && w.open && !w.offlineStub) {
                if (best == null || w.z > best.z) best = w;
            }
        }
        if (best == null) return null;
        return new int[]{
                best.x + 2,
                best.y + 11,
                best.x + best.w - 2,
                best.y + best.h - 2
        };
    }

    @Nullable
    public static int[] stratBodyRectPx(@Nullable BlockPos display) {
        if (display == null) return null;
        Session s = SESSIONS.get(display.immutable());
        if (s == null) return null;
        Win best = null;
        for (Win w : s.wins) {
            if (w.app == App.BOARD && w.open && !w.offlineStub) {
                if (best == null || w.z > best.z) best = w;
            }
        }
        if (best == null) return null;
        return new int[]{
                best.x + 2,
                best.y + 11,
                best.x + best.w - 2,
                best.y + best.h - 2
        };
    }

    @Nullable
    public static WorldMapView stratView(@Nullable BlockPos display) {
        Session s = display == null ? null : SESSIONS.get(display.immutable());
        return s == null ? null : s.stratView;
    }

    @Nullable
    public static TacOsStratSnap stratSnap(@Nullable BlockPos display) {
        Session s = display == null ? null : SESSIONS.get(display.immutable());
        return s == null ? null : s.strat;
    }

    public static long stratSelected(@Nullable BlockPos display) {
        Session s = display == null ? null : SESSIONS.get(display.immutable());
        return s == null ? 0L : s.stratSelect;
    }

    public static void applyStrat(TacOsStratPacket pkt) {
        if (pkt == null || pkt.display == null || pkt.snap == null) return;
        withSession(pkt.display, () -> {
            Session s = cur;
            if (s == null) return;
            s.strat = pkt.snap;
            if (!s.stratViewLocal) {
                s.stratView.camX = pkt.snap.camX;
                s.stratView.camZ = pkt.snap.camZ;
                s.stratView.pxPerBlock = pkt.snap.pxPerBlock;
            }
            s.uiSerial++;
        });
    }

    private static void ensureStratView(Session s, TacShipInstruments.Attitude att) {
        if (s.stratView.pxPerBlock <= 0.001) s.stratView.pxPerBlock = TacOsStratSnap.DEFAULT_PPB;
        if (s.strat != null && !s.stratViewLocal) {
            s.stratView.camX = s.strat.camX;
            s.stratView.camZ = s.strat.camZ;
            s.stratView.pxPerBlock = s.strat.pxPerBlock;
        } else if (s.stratView.camX == 0 && s.stratView.camZ == 0 && att != null && att.pos != null) {
            s.stratView.center(att.pos.x, att.pos.z);
        }
    }

    private static void centerStrat(Session s) {
        if (s.strat != null && s.strat.ownShip != 0L && s.strat.ships != null) {
            for (var ship : s.strat.ships) {
                if (ship != null && ship.own) {
                    s.stratView.center(ship.x, ship.z);
                    return;
                }
            }
        }
        if (s.strat != null) s.stratView.center(s.strat.camX, s.strat.camZ);
    }

    private static void pushStratView(BlockPos display, Session s) {
        s.lastStratViewMs = System.currentTimeMillis();
        RadarAddonNetwork.sendToServer(TacOsStratActionPacket.view(display,
                (float) s.stratView.camX, (float) s.stratView.camZ, (float) s.stratView.pxPerBlock));
        bumpUi();
    }

    private static void zoomStrat(Session s, BlockPos display, double factor,
                                  int bx, int by, int bw, int bh) {
        int mapY = by + TacOsStratPainter.TOOL_H;
        int mapH = Math.max(8, bh - TacOsStratPainter.TOOL_H);
        s.stratView.zoomAt(bx + bw * 0.5, mapY + mapH * 0.5, bx, mapY, bw, mapH, factor);
        s.stratViewLocal = true;
        pushStratView(display, s);
    }

    /**
     * 墙屏滚轮：对准 GPS 窗缩放，锚在光标处。
     */
    public static boolean scrollBoard(@Nullable BlockPos display, @Nullable float[] uv, double delta) {
        if (display == null || uv == null || Math.abs(delta) < 1e-4) return false;
        Session s = SESSIONS.get(display.immutable());
        if (s == null || s.lastSize < 16) return false;
        int px = Mth.clamp((int) (uv[0] * s.lastSize), 0, s.lastSize - 1);
        int py = Mth.clamp((int) (uv[1] * s.lastSize), 0, s.lastSize - 1);
        Win board = null;
        for (Win w : s.wins) {
            if (w.app != App.BOARD || !w.open || w.offlineStub) continue;
            if (px < w.x || py < w.y || px >= w.x + w.w || py >= w.y + w.h) continue;
            if (board == null || w.z > board.z) board = w;
        }
        if (board == null) return false;
        int bx = board.x + 2;
        int by = board.y + 11;
        int bw = board.w - 4;
        int bh = board.h - 13;
        int mapY = by + TacOsStratPainter.TOOL_H;
        int mapH = Math.max(8, bh - TacOsStratPainter.TOOL_H);
        double factor = delta > 0 ? 1.22 : 1.0 / 1.22;
        if (TacOsStratPainter.inMap(px, py, bx, by, bw, bh)) {
            s.stratView.zoomAt(px, py, bx, mapY, bw, mapH, factor);
        } else {
            s.stratView.zoomAt(bx + bw * 0.5, mapY + mapH * 0.5, bx, mapY, bw, mapH, factor);
        }
        s.stratViewLocal = true;
        pushStratView(display, s);
        return true;
    }

    private static PixelCanvas scratch(int side) {
        side = Mth.clamp(side, 64, 160);
        if (ppiScratch == null || ppiScratch.size != side) {
            if (ppiScratch != null) ppiScratch.close();
            ppiScratch = new PixelCanvas(side);
        }
        return ppiScratch;
    }

    private static void embedSearch(PixelCanvas c, int bx, int by, int bw, int bh,
                                    @Nullable BlockPos search) {
        int side = Math.min(bw, bh);
        PixelCanvas s = scratch(side);
        SearchPpiPainter.paint(s, SensorFeedCache.getSearch(search), search);
        c.blitScaled(s, bx, by, bw, bh);
    }

    private static void embedSonar(PixelCanvas c, int bx, int by, int bw, int bh,
                                   @Nullable BlockPos sonar) {
        int side = Math.min(bw, bh);
        PixelCanvas s = scratch(side);
        SonarPpiPainter.paint(s, SensorFeedCache.getSonar(sonar), sonar);
        c.blitScaled(s, bx, by, bw, bh);
    }

    private static void embedTracking(PixelCanvas c, int bx, int by, int bw, int bh,
                                      @Nullable BlockPos tracking) {
        int side = Math.min(bw, bh);
        PixelCanvas s = scratch(side);
        EchoOccupancyPainter.paintDual(s, SensorFeedCache.getTracking(tracking));
        c.blitScaled(s, bx, by, bw, bh);
    }

    private static void embedAir(PixelCanvas c, int bx, int by, int bw, int bh,
                                 @Nullable BlockPos airborne) {
        int side = Math.min(bw, bh);
        PixelCanvas s = scratch(side);
        AirbornePpiPainter.paint(s, SensorFeedCache.getAirborne(airborne));
        c.blitScaled(s, bx, by, bw, bh);
    }

    private static void embedMark(PixelCanvas c, int bx, int by, int bw, int bh,
                                  @Nullable BlockPos search, @Nullable BlockPos sonar) {
        int side = Math.min(bw, bh);
        PixelCanvas s = scratch(side);
        var sf = SensorFeedCache.getSearch(search);
        SearchPpiPainter.paint(s, sf, search);
        PeriscopeCueOverlay.Cue cue = PeriscopeCueOverlay.find(sonar, search);
        if (cue != null && sf != null && sf.radarWorldPos != null) {
            int pad = Math.max(4, s.size / 40);
            int scope = s.size - pad * 2;
            int cx = pad + scope / 2;
            int cy = pad + scope / 2;
            int R = scope / 2 - 4;
            PeriscopeCueOverlay.drawOnPpi(s, cx, cy, R,
                    sf.radarWorldPos.x, sf.radarWorldPos.z, Math.max(1, sf.radius),
                    cue, 0xFFFFCC66);
        } else if (cue == null) {
            PpiText.begin(s);
            PpiText.drawTiny(s, "NO MARK", 6, s.size - 12, 0xFFFFAA44);
        }
        c.blitScaled(s, bx, by, bw, bh);
    }

    private static void bodyDepth(PixelCanvas c, int x, int y, int maxY, int x1, @Nullable BlockPos peri) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            row(c, x, y, maxY, "NO LVL", 0xFF445544);
            return;
        }
        double tipY;
        if (PeriscopeClientController.isActive && peri != null
                && peri.equals(PeriscopeClientController.activePeriscopePos)) {
            tipY = PeriscopeClientController.getTipPos().y;
        } else if (peri != null) {
            PeriscopeViewPose pose = PeriscopePoseHelper.resolve(mc.level, peri);
            tipY = (pose != null && pose.tip != null) ? pose.tip.y
                    : (mc.player != null ? mc.player.getY() : 64);
        } else if (mc.player != null) {
            tipY = mc.player.getY();
        } else {
            tipY = 64;
        }
        if (mc.player != null) RadarSeaMask.seaLevelAt(mc.level, mc.player.getX(), mc.player.getZ());
        int sea = RadarSeaMask.seaLevel(mc.level);
        double depth = sea - tipY;
        boolean mask = RadarSeaMask.isSearchRadarFlooded(mc.level, tipY);
        y = row(c, x + 2, y + 2, maxY, String.format("SEA %d", sea), 0xFF6A8878);
        y = row(c, x + 2, y, maxY, String.format("D %.0f", depth), 0xFF88AACC);
        String st = mask ? "RADAR MASK" : (depth > RadarSeaMask.SEARCH_RADAR_MAX_DEPTH ? "SONAR PRI" : "SURFACE");
        y = row(c, x + 2, y, maxY, st, mask ? 0xFFFF6644 : 0xFF3CFF9A);
        if (y + 10 < maxY) {
            int barW = Math.max(20, x1 - x - 4);
            int fill = Mth.clamp((int) (barW * Math.min(1.0, depth / 40.0)), 0, barW);
            c.fill(x + 2, y + 2, x + 2 + barW, y + 8, 0xFF203028);
            c.fill(x + 2, y + 2, x + 2 + fill, y + 8, mask ? 0xFFFF6644 : 0xFF3CFF9A);
        }
    }

    private static int row(PixelCanvas c, int x, int y, int maxY, String text, int col) {
        if (y > maxY - 7) return y;
        PpiText.drawTiny(c, text, x, y, col);
        return y + 8;
    }

    private static int iconSize(int content) {
        return content >= 220 ? 16 : 13;
    }

    private static int openCount() {
        Session s = cur;
        if (s == null) return 0;
        int n = 0;
        for (Win w : s.wins) if (w.open) n++;
        return n;
    }

    private static boolean isOpen(App a) {
        Win w = winOf(a);
        return w != null && w.open;
    }

    @Nullable
    private static Win winOf(App a) {
        Session s = cur;
        if (s == null) return null;
        for (Win w : s.wins) if (w.app == a) return w;
        return null;
    }

    private static void openApp(App a) {
        openApp(a, false);
    }

    private static void openApp(App a, boolean offlineStub) {
        Session s = cur;
        Win w = winOf(a);
        if (s == null || w == null) return;
        w.open = true;
        w.offlineStub = offlineStub;
        w.z = ++s.zTop;
        w.openMs = System.currentTimeMillis();
        TacOsPanels.pushLog(s.log, offlineStub ? ("NO ONLINE " + a.label) : ("OPEN " + a.label));
        if (a == App.RADIO && !offlineStub) {
            syncWallRadioListen(true);
        }
        bumpWin(a);
        pushWinIfReady(a);
    }

    /** 传感器类应用：有设备则全屏跳转；无设备则 NO ONLINE 窗口 */
    private static boolean tryLaunchSensorApp(App icon, @Nullable BlockPos display) {
        SensorDisplayMode mode = switch (icon) {
            case SEARCH -> SensorDisplayMode.SEARCH;
            case SONAR -> SensorDisplayMode.SONAR;
            case FCS -> SensorDisplayMode.TRACKING;
            case AIR -> SensorDisplayMode.AIRBORNE;
            case OP -> SensorDisplayMode.PERISCOPE;
            case SAT -> SensorDisplayMode.DESIGNATOR_SAT;
            case HELM -> SensorDisplayMode.HELM;
            // MSL：桌面常开窗口，不走全屏
            default -> null;
        };
        if (mode == null) return false;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return true;

        BlockPos anchor = display;
        if (anchor == null && curDisplay != null) anchor = curDisplay;
        ShipSensorScanResult ship = anchor != null
                ? ShipSensorScan.scan(mc.level, anchor) : new ShipSensorScanResult();
        Session s = cur;
        BlockPos sensor = switch (icon) {
            case SEARCH -> firstNonNull(ship.search, s != null ? s.searchPos : null);
            case SONAR -> firstNonNull(ship.sonar, s != null ? s.sonarPos : null);
            case FCS -> firstNonNull(ship.tracking, s != null ? s.trackingPos : null);
            case AIR -> firstNonNull(ship.airborne, s != null ? s.airbornePos : null);
            case OP -> firstNonNull(ship.periscope, s != null ? s.periPos : null);
            case SAT -> ship.designator;
            case HELM -> anchor; // 飞艇舵系不绑传感器，锚在墙屏本身
            default -> null;
        };

        if (icon == App.HELM) {
            if (display == null) {
                openApp(icon, false);
                return true;
            }
            var be = ExistingBlockEntities.get(mc.level, display);
            if (!(be instanceof SensorDisplayBlockEntity displayBe)) {
                openApp(icon, false);
                return true;
            }
            SensorDisplayBlockEntity master = displayBe.resolveMaster();
            if (master == null) master = displayBe;
            master.setMode(SensorDisplayMode.HELM);
            RadarAddonNetwork.sendToServer(new SetSensorDisplayModePacket(master.getBlockPos(), SensorDisplayMode.HELM));
            PpiHudFlash.flashCode("HELM", 0xFF88FFAA);
            msg("§aHELM → 飞艇舵系");
            bumpUi();
            return true;
        }

        if (sensor == null) {
            openApp(icon, true);
            msg("§c" + icon.label + " · NO ONLINE");
            PpiHudFlash.flashCode("NO ONLINE", 0xFFFF6644);
            return true;
        }

        if (display == null) {
            openApp(icon, false);
            return true;
        }
        var be = ExistingBlockEntities.get(mc.level, display);
        if (!(be instanceof SensorDisplayBlockEntity displayBe)) {
            openApp(icon, false);
            return true;
        }
        SensorDisplayBlockEntity master = displayBe.resolveMaster();
        if (master == null) master = displayBe;

        attachSensorLocal(master, sensor, mode);
        master.setMode(mode);
        RadarAddonNetwork.sendToServer(new SetSensorDisplayModePacket(master.getBlockPos(), mode));
        RadarAddonNetwork.sendToServer(new RequestSyncPacket(sensor));
        PpiHudFlash.flashCode(PpiModeButtons.shortLabel(mode), 0xFF3CFF9A);
        msg("§a" + icon.label + " → 全屏");
        bumpUi();
        return true;
    }

    @Nullable
    private static BlockPos firstNonNull(@Nullable BlockPos a, @Nullable BlockPos b) {
        return a != null ? a : b;
    }

    private static void attachSensorLocal(SensorDisplayBlockEntity master, BlockPos sensor,
                                          SensorDisplayMode mode) {
        if (sensor == null) return;
        if (mode == SensorDisplayMode.PERISCOPE) {
            master.setPeriscopePos(sensor);
            return;
        }
        if (mode == SensorDisplayMode.DESIGNATOR_SAT) {
            master.bindSource(sensor, SensorDisplayMode.DESIGNATOR_SAT);
            return;
        }
        BlockPos cur = master.getSourcePos();
        BlockPos sec = master.getSecondarySourcePos();
        if (sensor.equals(cur) || sensor.equals(sec)) return;
        if (cur == null) {
            master.bindSource(sensor, mode);
        } else {
            master.setSecondarySource(sensor);
        }
    }

    @Nullable
    private static Win topOpen() {
        Session s = cur;
        if (s == null) return null;
        Win best = null;
        for (Win w : s.wins) {
            if (!w.open) continue;
            if (best == null || w.z > best.z) best = w;
        }
        return best;
    }

    private static void closeApp(App a) {
        Session s = cur;
        Win w = winOf(a);
        if (w == null) return;
        w.open = false;
        w.offlineStub = false;
        if (a == App.RADIO) {
            syncWallRadioListen(false);
        }
        if (s != null) {
            TacOsPanels.pushLog(s.log, "CLOSE " + a.label);
            bumpWin(a);
            pushWinIfReady(a);
            if (s.dragApp == a) {
                s.dragging = false;
                s.resizing = false;
                s.dragApp = null;
                sendGrab(TacOsGrabLock.SLOT_NONE, TacOsGrabLock.KIND_NONE);
            }
        }
    }

    /** 墙屏 RADIO 窗开着 = 在听（无需进 CRT） */
    private static void syncWallRadioListen(boolean on) {
        BlockPos display = curDisplay;
        if (display == null || display.equals(BlockPos.ZERO)) {
            display = SensorDisplayPainters.displayOverride;
        }
        if (display == null) return;
        com.yourname.radaraddon.client.radio.RadioClientState.displayPos = display.immutable();
        com.yourname.radaraddon.client.radio.RadioClientState.wallListening = on;
        if (on) {
            com.yourname.radaraddon.network.RadarAddonNetwork.sendToServer(
                    new com.yourname.radaraddon.network.RadioOpenPacket(
                            display, com.yourname.radaraddon.client.radio.RadioClientState.freq, true));
        } else {
            com.yourname.radaraddon.network.RadarAddonNetwork.sendToServer(
                    new com.yourname.radaraddon.network.RadioActionPacket(
                            com.yourname.radaraddon.network.RadioActionPacket.WALL_UNLISTEN));
            if (!com.yourname.radaraddon.client.radio.RadioClientState.crtOpen) {
                com.yourname.radaraddon.client.radio.RadioClientState.linked = false;
            }
        }
    }

    private static void focus(App a) {
        Session s = cur;
        Win w = winOf(a);
        if (s == null || w == null || !w.open) return;
        w.z = ++s.zTop;
        bumpWin(a);
    }

    public static boolean onClick(@Nullable BlockPos display, float u, float v, int canvasSize) {
        if (u >= PpiModeButtons.STRIP_U0) return false;
        boolean[] hit = {false};
        withSession(display, () -> {
            Session s = cur;
            int content = Math.max(64, (int) (canvasSize * PpiModeButtons.STRIP_U0));
            if (s != null) {
                s.lastContent = content;
                s.lastSize = canvasSize;
            }
            ensureLayout(content, canvasSize);
            int px = Mth.clamp((int) (u * canvasSize), 0, content - 1);
            int py = Mth.clamp((int) (v * canvasSize), 0, canvasSize - 1);

            Win top = topMostAt(px, py);
            if (top != null) {
                focus(top.app);
                int cx0 = top.x + top.w - 10;
                if (px >= cx0 && px < top.x + top.w && py >= top.y && py < top.y + 10) {
                    if (grabberForWindow(top.app) != null) {
                        msg("§c占用 " + top.app.label);
                        hit[0] = true;
                        return;
                    }
                    closeApp(top.app);
                    msg("§7关闭 " + top.app.label);
                    hit[0] = true;
                    return;
                }
                if (py >= top.y && py < top.y + 10) {
                    beginDrag(top, false);
                    hit[0] = true;
                    return;
                }
                // 右下角缩放
                if (px >= top.x + top.w - RESIZE_GRIP && py >= top.y + top.h - RESIZE_GRIP) {
                    beginDrag(top, true);
                    msg("§b缩放 " + top.app.label);
                    hit[0] = true;
                    return;
                }
                // CLK 窗体点击：重置任务计时
                if (top.app == App.CLK && s != null) {
                    s.missionStartMs = System.currentTimeMillis();
                    TacOsPanels.pushLog(s.log, "CLK RESET");
                    bumpChrome();
                    pushChromeIfReady();
                    msg("§a计时复位");
                    hit[0] = true;
                    return;
                }
                // RADIO：本机开电报台（别人对着墙不会被拽进 GUI）
                if (top.app == App.RADIO && display != null) {
                    openRadioCrt(display);
                    hit[0] = true;
                    return;
                }
                // 小游戏：窗体 body 点击 → 服务端权威
                if ((top.app == App.REACT || top.app == App.MINE || top.app == App.SNAKE) && s != null
                        && display != null) {
                    int bx = top.x + 2;
                    int by = top.y + 11;
                    int bw = top.w - 4;
                    int bh = top.h - 13;
                    if (px >= bx && px < bx + bw && py >= by && py < by + bh) {
                        byte kind = switch (top.app) {
                            case REACT -> TacOsPlaySnap.KIND_REACT;
                            case MINE -> TacOsPlaySnap.KIND_MINE;
                            default -> TacOsPlaySnap.KIND_SNAKE;
                        };
                        int extra = 0;
                        if (kind == TacOsPlaySnap.KIND_REACT
                                && s.play.reactPhase == TacOsPlaySnap.REACT_GO
                                && s.reactGoSeenMs > 0L) {
                            extra = (int) Math.min(9999, System.currentTimeMillis() - s.reactGoSeenMs);
                        }
                        int slot = TacOsGrabLock.playSlot(kind);
                        if (kind != TacOsPlaySnap.KIND_MINE && peerHolds(slot)) {
                            msg("§c占用 " + top.app.label);
                            hit[0] = true;
                            return;
                        }
                        RadarAddonNetwork.sendToServer(TacOsActionPacket.game(
                                display, kind, px - bx, py - by, bw, bh, extra));
                        sendGrab(slot, TacOsGrabLock.KIND_PLAY);
                        hit[0] = true;
                        return;
                    }
                }
                if (top.app == App.BOARD && s != null && display != null) {
                    int bx = top.x + 2;
                    int by = top.y + 11;
                    int bw = top.w - 4;
                    int bh = top.h - 13;
                    int chrome = TacOsStratPainter.hitChrome(px, py, bx, by);
                    if (chrome == TacOsStratPainter.HIT_PLUS) {
                        zoomStrat(s, display, 1.55, bx, by, bw, bh);
                        hit[0] = true;
                        return;
                    }
                    if (chrome == TacOsStratPainter.HIT_MINUS) {
                        zoomStrat(s, display, 1.0 / 1.55, bx, by, bw, bh);
                        hit[0] = true;
                        return;
                    }
                    if (chrome == TacOsStratPainter.HIT_CTR) {
                        centerStrat(s);
                        s.stratViewLocal = true;
                        pushStratView(display, s);
                        hit[0] = true;
                        return;
                    }
                    if (TacOsStratPainter.inMap(px, py, bx, by, bw, bh)) {
                        long destHit = TacOsStratPainter.pickOrderDest(s.strat, s.stratView, px, py, bx, by, bw, bh);
                        if (destHit != 0L) {
                            RadarAddonNetwork.sendToServer(TacOsStratActionPacket.clear(display, destHit));
                            msg("§7清除示意");
                            hit[0] = true;
                            return;
                        }
                        long ship = TacOsStratPainter.pickShip(s.strat, s.stratView, px, py, bx, by, bw, bh);
                        if (ship != 0L) {
                            if (s.stratSelect == ship) {
                                s.stratSelect = 0L;
                                msg("§7取消选中");
                            } else {
                                s.stratSelect = ship;
                                msg("§a选中兵棋");
                            }
                            bumpUi();
                            hit[0] = true;
                            return;
                        }
                        if (s.stratSelect != 0L) {
                            net.minecraft.world.phys.Vec3 w = TacOsStratPainter.mapWorld(
                                    s.stratView, px, py, bx, by, bw, bh);
                            if (w != null) {
                                RadarAddonNetwork.sendToServer(TacOsStratActionPacket.order(
                                        display, s.stratSelect, Mth.floor(w.x), Mth.floor(w.z)));
                                msg("§bMOVE 示意");
                            }
                            hit[0] = true;
                            return;
                        }
                        s.stratPanning = true;
                        s.stratPanMoved = false;
                        s.stratPanPx = px;
                        s.stratPanPy = py;
                        s.stratViewLocal = true;
                        hit[0] = true;
                        return;
                    }
                }
                hit[0] = true;
                return;
            }

            // 顶栏预设 / 坞收起
            if (hitChrome(px, py, content, canvasSize)) {
                hit[0] = true;
                return;
            }

            // 图标翻页
            if (hitIconPager(px, py, content, canvasSize)) {
                hit[0] = true;
                return;
            }

            App icon = iconAt(px, py, content, canvasSize);
            if (icon != null) {
                // 搜索/声纳/火控/机载/潜望：有设备全屏跳转，否则 NO ONLINE 窗
                if (tryLaunchSensorApp(icon, display)) {
                    hit[0] = true;
                    return;
                }
                if (isOpen(icon)) {
                    focus(icon);
                    bumpUi();
                    msg("§b前台 " + icon.label);
                } else {
                    openApp(icon, false);
                    msg("§a打开 " + icon.label);
                }
                hit[0] = true;
            }
        });
        return hit[0];
    }

    private static boolean hitChrome(int px, int py, int content, int size) {
        Session s = cur;
        if (s == null) return false;
        // 坞收起钮
        if (px >= 4 && px < 18 && py >= 14 && py < 23) {
            s.dockCollapsed = !s.dockCollapsed;
            bumpChrome();
            pushChromeIfReady();
            msg(s.dockCollapsed ? "§7坞收起" : "§a坞展开");
            return true;
        }
        return false;
    }

    public static void tickDrag() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) {
            clearAllDrags();
            return;
        }
        SensorDisplayBlockEntity master = SensorDisplayHitUtil.resolveMasterLooking(mc);
        if (master == null || master.resolveEffectiveMode(mc.level) != SensorDisplayMode.THREAT) {
            clearAllDrags();
            return;
        }
        withSession(master.getBlockPos(), () -> {
            tickDragInner(mc);
            tickStratPan(mc, master.getBlockPos());
        });
    }

    private static void clearAllDrags() {
        boolean had = false;
        for (Session s : SESSIONS.values()) {
            if (s.dragApp != null) had = true;
            s.dragging = false;
            s.resizing = false;
            s.dragApp = null;
            s.stratPanning = false;
            s.stratPanMoved = false;
        }
        if (had) sendGrab(TacOsGrabLock.SLOT_NONE, TacOsGrabLock.KIND_NONE);
    }

    private static void tickDragInner(Minecraft mc) {
        Session s = cur;
        if (s == null || s.dragApp == null || (!s.dragging && !s.resizing)) return;

        long win = mc.getWindow().getWindow();
        if (org.lwjgl.glfw.GLFW.glfwGetMouseButton(win, org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_RIGHT)
                != org.lwjgl.glfw.GLFW.GLFW_PRESS) {
            App done = s.dragApp;
            s.dragging = false;
            s.resizing = false;
            s.dragApp = null;
            if (done != null) {
                pushWinIfReady(done);
                sendGrab(TacOsGrabLock.SLOT_NONE, TacOsGrabLock.KIND_NONE);
            }
            return;
        }
        mc.player.swinging = false;
        mc.player.swingTime = 0;
        mc.player.attackAnim = 0f;
        mc.player.oAttackAnim = 0f;

        double[] cx = new double[1];
        double[] cy = new double[1];
        org.lwjgl.glfw.GLFW.glfwGetCursorPos(win, cx, cy);
        double dx = cx[0] - s.dragLastMx;
        double dy = cy[0] - s.dragLastMy;
        s.dragLastMx = cx[0];
        s.dragLastMy = cy[0];
        if (Math.abs(dx) < 0.2 && Math.abs(dy) < 0.2) return;

        Win w = winOf(s.dragApp);
        if (w == null || !w.open) {
            s.dragging = false;
            s.resizing = false;
            s.dragApp = null;
            return;
        }

        float scaleX = 1.45f;
        float scaleY = 0.75f;
        if (s.resizing) {
            w.w += (int) (dx * scaleX);
            w.h += (int) (dy * scaleY);
            int maxW = Math.max(MIN_W, s.lastContent - w.x - 2);
            int maxH = Math.max(MIN_H, s.lastSize - 10 - w.y);
            w.w = Mth.clamp(w.w, MIN_W, maxW);
            w.h = Mth.clamp(w.h, MIN_H, maxH);
            bumpUi();
        } else {
            w.x += (int) (dx * scaleX);
            w.y += (int) (dy * scaleY);
            w.x = Mth.clamp(w.x, 0, Math.max(0, s.lastContent - 24));
            w.y = Mth.clamp(w.y, 11, Math.max(11, s.lastSize - 30));
            bumpUi();
        }
    }

    private static void tickStratPan(Minecraft mc, BlockPos display) {
        Session s = cur;
        if (s == null || !s.stratPanning || display == null) return;
        long win = mc.getWindow().getWindow();
        if (org.lwjgl.glfw.GLFW.glfwGetMouseButton(win, org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT)
                != org.lwjgl.glfw.GLFW.GLFW_PRESS) {
            if (!s.stratPanMoved) {
                Win board = winOf(App.BOARD);
                if (board != null && board.open) {
                    int bx = board.x + 2;
                    int by = board.y + 11;
                    int bw = board.w - 4;
                    int bh = board.h - 13;
                    net.minecraft.world.phys.Vec3 w = TacOsStratPainter.mapWorld(
                            s.stratView, s.stratPanPx, s.stratPanPy, bx, by, bw, bh);
                    if (w != null) s.stratView.center(w.x, w.z);
                }
            }
            s.stratPanning = false;
            s.stratPanMoved = false;
            s.stratViewLocal = true;
            pushStratView(display, s);
            return;
        }
        float[] uv = SensorDisplayHitUtil.lookingUv(mc);
        if (uv == null || s.lastSize < 16) return;
        int px = Mth.clamp((int) (uv[0] * s.lastSize), 0, s.lastSize - 1);
        int py = Mth.clamp((int) (uv[1] * s.lastSize), 0, s.lastSize - 1);
        int dx = px - s.stratPanPx;
        int dy = py - s.stratPanPy;
        if (Math.abs(dx) < 1 && Math.abs(dy) < 1) return;
        s.stratView.panPixels(dx, dy);
        s.stratPanPx = px;
        s.stratPanPy = py;
        s.stratPanMoved = true;
        s.stratViewLocal = true;
        bumpUi();
    }

    private static void beginDrag(Win w, boolean resize) {
        Session s = cur;
        if (s == null) return;
        if (grabberForWindow(w.app) != null) {
            msg("§c占用 " + w.app.label);
            return;
        }
        s.dragging = !resize;
        s.resizing = resize;
        s.dragApp = w.app;
        Minecraft mc = Minecraft.getInstance();
        double[] cx = new double[1];
        double[] cy = new double[1];
        org.lwjgl.glfw.GLFW.glfwGetCursorPos(mc.getWindow().getWindow(), cx, cy);
        s.dragLastMx = cx[0];
        s.dragLastMy = cy[0];
        focus(w.app);
        sendGrab(w.app.ordinal(), resize ? TacOsGrabLock.KIND_RESIZE : TacOsGrabLock.KIND_DRAG);
        bumpWin(w.app);
    }

    @Nullable
    private static Win topMostAt(int px, int py) {
        Session s = cur;
        if (s == null) return null;
        Win best = null;
        for (Win w : s.wins) {
            if (!w.open) continue;
            if (px < w.x || px >= w.x + w.w || py < w.y || py >= w.y + w.h) continue;
            if (best == null || w.z > best.z) best = w;
        }
        return best;
    }

    private static boolean hitIconPager(int px, int py, int content, int size) {
        Session s = cur;
        if (s == null || s.dockCollapsed) return false;
        int icon = iconSize(content);
        int x0 = 4;
        int y0 = 14;
        int pyBar = y0 + 10 + ICON_ROWS * (icon + 11) + 1;
        if (py < pyBar || py >= pyBar + 9 || px < x0 || px >= x0 + 48) return false;
        App[] apps = App.values();
        int pages = Math.max(1, (apps.length + ICONS_PER_PAGE - 1) / ICONS_PER_PAGE);
        if (px < x0 + 12) {
            if (s.iconPage > 0) {
                s.iconPage--;
                bumpChrome();
                pushChromeIfReady();
                msg("§7页 " + (s.iconPage + 1) + "/" + pages);
            }
            return true;
        }
        if (px >= x0 + 36) {
            if (s.iconPage < pages - 1) {
                s.iconPage++;
                bumpChrome();
                pushChromeIfReady();
                msg("§7页 " + (s.iconPage + 1) + "/" + pages);
            }
            return true;
        }
        return true;
    }

    @Nullable
    private static App iconAt(int px, int py, int content, int size) {
        Session s = cur;
        if (s != null && s.dockCollapsed) return null;
        int icon = iconSize(content);
        int gap = 4;
        int x0 = 4;
        int y0 = 14;
        App[] apps = App.values();
        int pages = Math.max(1, (apps.length + ICONS_PER_PAGE - 1) / ICONS_PER_PAGE);
        int page = s != null ? Mth.clamp(s.iconPage, 0, pages - 1) : 0;
        int start = page * ICONS_PER_PAGE;
        int end = Math.min(apps.length, start + ICONS_PER_PAGE);
        for (int i = start; i < end; i++) {
            int local = i - start;
            int col = local % ICON_COLS;
            int row = local / ICON_COLS;
            int ix = x0 + col * (icon + gap + 6);
            int iy = y0 + 10 + row * (icon + 11);
            if (px >= ix && px < ix + icon + 4 && py >= iy && py < iy + icon + 4) {
                return apps[i];
            }
        }
        return null;
    }

    public static void applySync(TacOsSyncPacket pkt) {
        if (pkt == null || pkt.display == null) return;
        withSession(pkt.display, () -> {
            Session s = cur;
            if (s == null) return;
            if (pkt.hasDesk()) {
                s.shareReady = true;
                if (pkt.desk != null && pkt.desk.hasWindows()) {
                    applyDesk(s, pkt.desk);
                    s.deskDirty = false;
                    s.bootstrapped = true;
                } else {
                    s.deskDirty = true;
                    s.bootstrapped = false;
                }
                s.helloSent = true;
            }
            if (pkt.hasPointers()) {
                applyPeers(s, pkt.pointers);
            }
            if (pkt.hasPlay()) {
                applyPlay(s, pkt.display, pkt.play);
            }
        });
    }

    /** 对准战术电脑墙屏时：拉快照、推桌面、发光标。电报台打开时也继续同步。 */
    public static void tickShare() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            sendLeaveIfNeeded(null);
            return;
        }
        BlockPos radioPos = radioScreenDisplay(mc);
        if (mc.screen != null && radioPos == null) {
            sendLeaveIfNeeded(null);
            return;
        }
        SensorDisplayBlockEntity master;
        if (radioPos != null) {
            if (!(ExistingBlockEntities.get(mc.level, radioPos) instanceof SensorDisplayBlockEntity be)) {
                sendLeaveIfNeeded(null);
                return;
            }
            master = be.resolveMaster();
            if (master == null) master = be;
        } else {
            master = SensorDisplayHitUtil.resolveMasterLooking(mc);
        }
        if (master == null || master.resolveEffectiveMode(mc.level) != SensorDisplayMode.THREAT) {
            sendLeaveIfNeeded(null);
            return;
        }
        BlockPos pos = master.getBlockPos();
        sendLeaveIfNeeded(pos);
        lastLookDisplay = pos.immutable();
        withSession(pos, () -> {
            Session s = cur;
            if (s == null) return;
            long now = System.currentTimeMillis();
            if (!s.helloSent) {
                s.helloSent = true;
                s.helloAtMs = now;
                RadarAddonNetwork.sendToServer(TacOsActionPacket.hello(pos));
            }
            if (now - s.lastPointerMs >= 80L && radioPos == null) {
                float[] uv = SensorDisplayHitUtil.lookingUv(mc);
                if (uv != null) {
                    s.lastPointerMs = now;
                    RadarAddonNetwork.sendToServer(TacOsActionPacket.pointer(pos, uv[0], uv[1]));
                }
            }
            if (!s.shareReady) {
                if (now - s.helloAtMs < 1200L) return;
                s.shareReady = true;
            }
            if (!s.bootstrapped) {
                if (s.deskDirty && now - s.lastDeskPushMs >= 80L) {
                    pushDesk(pos, s);
                    s.bootstrapped = true;
                }
            } else {
                if (s.winDirty != null && now - s.lastWinPushMs >= 80L) {
                    App a = s.winDirty;
                    pushWin(pos, s, a);
                    if (!(s.dragging || s.resizing)) s.winDirty = null;
                }
                if (s.chromeDirty && now - s.lastChromePushMs >= 80L) {
                    pushChrome(pos, s);
                    s.chromeDirty = false;
                }
            }
            maybeFollowRadio(s, pos);
        });
    }

    @Nullable
    private static BlockPos radioScreenDisplay(Minecraft mc) {
        if (mc.screen instanceof com.yourname.radaraddon.client.screen.RadioTelegraphScreen rs) {
            return rs.displayPos();
        }
        return null;
    }

    private static void sendLeaveIfNeeded(@Nullable BlockPos nowLooking) {
        if (lastLookDisplay == null) return;
        if (nowLooking != null && lastLookDisplay.equals(nowLooking)) return;
        RadarAddonNetwork.sendToServer(TacOsActionPacket.leave(lastLookDisplay));
        lastLookDisplay = null;
    }

    private static void pushDesk(BlockPos pos, Session s) {
        TacOsDesktopSnap snap = captureDesk(s);
        if (snap == null || !snap.hasWindows()) return;
        s.deskDirty = false;
        s.lastDeskPushMs = System.currentTimeMillis();
        s.bootstrapped = true;
        RadarAddonNetwork.sendToServer(TacOsActionPacket.desk(pos, snap));
    }

    private static void pushWin(BlockPos pos, Session s, App a) {
        Win w = winOf(a);
        if (w == null) return;
        s.lastWinPushMs = System.currentTimeMillis();
        RadarAddonNetwork.sendToServer(TacOsActionPacket.win(pos, captureWin(w),
                s.iconPage, s.dockCollapsed, s.zTop, s.missionStartMs));
    }

    private static void pushChrome(BlockPos pos, Session s) {
        s.lastChromePushMs = System.currentTimeMillis();
        RadarAddonNetwork.sendToServer(TacOsActionPacket.chrome(pos, s.iconPage, s.dockCollapsed, s.zTop, s.missionStartMs));
    }

    private static void pushWinIfReady(App a) {
        Session s = cur;
        BlockPos pos = curDisplay;
        if (s == null || pos == null || !s.bootstrapped || !s.shareReady) return;
        pushWin(pos, s, a);
        s.winDirty = null;
    }

    private static void pushChromeIfReady() {
        Session s = cur;
        BlockPos pos = curDisplay;
        if (s == null || pos == null || !s.bootstrapped || !s.shareReady) return;
        pushChrome(pos, s);
        s.chromeDirty = false;
    }

    private static void sendGrab(int slot, byte kind) {
        BlockPos pos = curDisplay != null ? curDisplay : lastLookDisplay;
        if (pos == null || applyingRemote) return;
        RadarAddonNetwork.sendToServer(TacOsActionPacket.grab(pos, slot, kind));
    }

    private static TacOsWinSnap captureWin(Win w) {
        return new TacOsWinSnap(w.app.ordinal(), w.open, w.offlineStub, w.x, w.y, w.w, w.h, w.z);
    }

    @Nullable
    private static TacOsDesktopSnap captureDesk(Session s) {
        if (s == null) return null;
        TacOsDesktopSnap snap = new TacOsDesktopSnap();
        snap.iconPage = s.iconPage;
        snap.dockCollapsed = s.dockCollapsed;
        snap.zTop = s.zTop;
        snap.missionStartMs = s.missionStartMs;
        snap.wins = new TacOsWinSnap[s.wins.length];
        for (int i = 0; i < s.wins.length; i++) {
            Win w = s.wins[i];
            snap.wins[i] = new TacOsWinSnap(
                    w.app.ordinal(), w.open, w.offlineStub, w.x, w.y, w.w, w.h, w.z);
        }
        return snap;
    }

    private static void applyDesk(Session s, TacOsDesktopSnap snap) {
        applyingRemote = true;
        try {
            s.layoutGen = LAYOUT_GEN;
            s.iconPage = snap.iconPage;
            s.dockCollapsed = snap.dockCollapsed;
            s.zTop = Math.max(1, snap.zTop);
            if (snap.missionStartMs > 0L) s.missionStartMs = snap.missionStartMs;
            if (snap.wins == null) return;
            App[] apps = App.values();
            App skip = (s.dragging || s.resizing) ? s.dragApp : null;
            long now = System.currentTimeMillis();
            for (TacOsWinSnap src : snap.wins) {
                if (src == null || src.app < 0 || src.app >= apps.length) continue;
                if (skip != null && src.app == skip.ordinal()) continue;
                if (s.winDirty != null && src.app == s.winDirty.ordinal()) continue;
                Win w = s.wins[src.app];
                if (w.open && !src.open && now - w.openMs < 500L) continue;
                w.open = src.open;
                w.offlineStub = src.offlineStub;
                w.x = src.x;
                w.y = src.y;
                w.w = src.w;
                w.h = src.h;
                w.z = src.z;
            }
            s.bootstrapped = true;
            s.uiSerial++;
        } finally {
            applyingRemote = false;
        }
        if (curDisplay != null) maybeFollowRadio(s, curDisplay);
    }

    private static void applyPlay(Session s, BlockPos display, TacOsPlaySnap snap) {
        if (s == null || snap == null) return;
        byte wasReact = s.play.reactPhase;
        s.play.applyFrom(snap);
        if (s.play.reactPhase == TacOsPlaySnap.REACT_GO && wasReact != TacOsPlaySnap.REACT_GO) {
            s.reactGoSeenMs = System.currentTimeMillis();
        }
        if (s.play.reactPhase != TacOsPlaySnap.REACT_GO) {
            s.reactGoSeenMs = 0L;
        }
        maybeFollowRadio(s, display);
        s.uiSerial++;
    }

    private static void openRadioCrt(BlockPos display) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || display == null) return;
        mc.setScreen(new com.yourname.radaraddon.client.screen.RadioTelegraphScreen(display));
        RadarAddonNetwork.sendToServer(TacOsActionPacket.crt(display, true));
    }

    private static void maybeFollowRadio(Session s, BlockPos display) {
        if (s == null || display == null) return;
        Win w = winOf(App.RADIO);
        if (w == null || !w.open) return;
        int f = s.play.radioFreq > 0 ? s.play.radioFreq
                : com.yourname.radaraddon.client.radio.RadioClientState.freq;
        if (f <= 0) f = 1;
        if (s.followFreq == f && com.yourname.radaraddon.client.radio.RadioClientState.wallListening) {
            return;
        }
        s.followFreq = f;
        com.yourname.radaraddon.client.radio.RadioClientState.freq = f;
        syncWallRadioListen(true);
    }

    private static void applyPeers(Session s, java.util.List<TacOsPointerSnap> ptrs) {
        s.peers.clear();
        Minecraft mc = Minecraft.getInstance();
        UUID self = mc.player != null ? mc.player.getUUID() : null;
        if (ptrs != null) {
            for (TacOsPointerSnap p : ptrs) {
                if (p == null || p.uuid == null) continue;
                if (self != null && self.equals(p.uuid)) continue;
                s.peers.add(p);
            }
        }
        s.uiSerial++;
    }

    private static boolean peerHolds(int slot) {
        Session s = cur;
        if (s == null) return false;
        long now = System.currentTimeMillis();
        for (TacOsPointerSnap p : s.peers) {
            if (p == null || p.grabSlot != slot) continue;
            if (p.grabKind == TacOsGrabLock.KIND_NONE) continue;
            if (now - p.lastMs > 1200L) continue;
            return true;
        }
        return false;
    }

    @Nullable
    private static TacOsPointerSnap grabberForWindow(App app) {
        Session s = cur;
        if (s == null) return null;
        int slot = app.ordinal();
        int play = switch (app) {
            case REACT -> TacOsGrabLock.SLOT_REACT;
            case MINE -> TacOsGrabLock.SLOT_MINE;
            case SNAKE -> TacOsGrabLock.SLOT_SNAKE;
            case RADIO -> TacOsGrabLock.SLOT_CRT;
            default -> -1;
        };
        long now = System.currentTimeMillis();
        for (TacOsPointerSnap p : s.peers) {
            if (p == null || p.grabKind == TacOsGrabLock.KIND_NONE) continue;
            if (now - p.lastMs > 1200L) continue;
            if (p.grabSlot == slot || p.grabSlot == play) return p;
        }
        return null;
    }

    private static void paintSeats(PixelCanvas c, int content) {
        Session s = cur;
        Minecraft mc = Minecraft.getInstance();
        int x = 54;
        int y = 2;
        if (mc.player != null) {
            int col = peerColor(mc.player.getUUID());
            c.fill(x, y, x + 4, y + 6, col);
            x += 6;
        }
        if (s == null) return;
        long now = System.currentTimeMillis();
        int n = 0;
        for (TacOsPointerSnap p : s.peers) {
            if (p == null || now - p.lastMs > 2500L) continue;
            if (x + 5 >= content - 36) break;
            int col = peerColor(p.uuid);
            c.fill(x, y, x + 4, y + 6, col);
            if (p.grabKind != TacOsGrabLock.KIND_NONE) {
                c.fill(x, y + 7, x + 4, y + 8, col);
            }
            x += 6;
            if (++n >= 6) break;
        }
    }

    private static boolean hasRecentPeers(Session s) {
        if (s == null || s.peers.isEmpty()) return false;
        long now = System.currentTimeMillis();
        for (TacOsPointerSnap p : s.peers) {
            if (p != null && now - p.lastMs < 800L) return true;
        }
        return false;
    }

    private static int livePeerCount(Session s) {
        if (s == null) return 0;
        long now = System.currentTimeMillis();
        int n = 0;
        for (TacOsPointerSnap p : s.peers) {
            if (p != null && now - p.lastMs < 2500L) n++;
        }
        return n;
    }

    private static void paintPeers(PixelCanvas c, int content, int size) {
        Session s = cur;
        if (s == null || s.peers.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (TacOsPointerSnap p : s.peers) {
            if (p == null || now - p.lastMs > 2500L) continue;
            int px = Mth.clamp((int) (p.u * c.size), 1, content - 2);
            int py = Mth.clamp((int) (p.v * c.size), 12, size - 12);
            int col = peerColor(p.uuid);
            c.hLine(px, Math.min(content - 2, px + 7), py, col);
            c.vLine(px, py, Math.min(size - 12, py + 7), col);
            c.fill(px - 1, py - 1, px + 2, py + 2, col);
            String lab = peerLabel(p);
            if (p.grabKind == TacOsGrabLock.KIND_DRAG || p.grabKind == TacOsGrabLock.KIND_RESIZE) {
                c.hLine(px - 2, Math.min(content - 2, px + 9), py - 2, col);
                lab = lab + "*";
            } else if (p.grabKind == TacOsGrabLock.KIND_PLAY) {
                lab = lab + "+";
            }
            PpiText.drawTiny(c, lab, Math.min(content - 28, px + 8), Math.max(12, py - 6), col);
        }
    }

    private static int peerColor(UUID id) {
        int h = id == null ? 0 : id.hashCode();
        int[] cols = {0xFF3CFF9A, 0xFFE8A830, 0xFF66CCFF, 0xFF88FFAA, 0xFFFF8866, 0xFFB8FFE0};
        return cols[Math.floorMod(h, cols.length)];
    }

    private static String peerLabel(TacOsPointerSnap p) {
        String n = p.name == null ? "" : p.name;
        boolean ascii = true;
        for (int i = 0; i < n.length(); i++) {
            if (n.charAt(i) > 127) {
                ascii = false;
                break;
            }
        }
        if (!ascii || n.isEmpty()) return "OP";
        return n.length() > 8 ? n.substring(0, 8) : n;
    }

    private static void msg(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        long now = System.currentTimeMillis();
        if (now - SensorDisplayClientInteract.lastInteractMsgMs < 200) return;
        SensorDisplayClientInteract.lastInteractMsgMs = now;
        mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(text), true);
        PpiHudFlash.flashCode(text.replaceAll("§.", ""), 0xFFB8FFE0);
    }
}
