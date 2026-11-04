package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.aps.*;
import com.yourname.radaraddon.block.entity.MissileWarningTrack;
import com.yourname.radaraddon.client.ecs2.Ecs2ClientState;
import com.yourname.radaraddon.client.worldmap.*;
import com.yourname.radaraddon.ecs2.*;
import com.yourname.radaraddon.menu.MissileWarningMenu;
import com.yourname.radaraddon.network.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/**
 * ECS-2 defence console on the radar-workstation palette. Pages: situation (PPI, threat ladder, semi-auto
 * plan cards), doctrine editor, weapons, antenna, log. Measured contacts only; a row click only selects,
 * every shot needs the explicit engage key, a confirmation, or the doctrine's automatic mode.
 */
public class MissileWarningScreen extends AbstractContainerScreen<MissileWarningMenu> {
    public static final int PAGE_SITUATION = 0, PAGE_DOCTRINE = 1, PAGE_WEAPONS = 2, PAGE_ANTENNA = 3, PAGE_LOG = 4;
    private static final String[] PAGES = {"态势", "准则", "武器", "天线", "日志"};
    private static final ApsMode[] MODES = {ApsMode.OFF, ApsMode.MANUAL, ApsMode.SEMI, ApsMode.AUTO};
    private static final String[] MODE_LABELS = {"观察", "手动", "半自动", "全自动"};

    public List<MissileWarningTrack> lastReceivedTracks = List.of();
    public Vec3 lastReceivedRadarWorldPos = Vec3.ZERO;
    public int lastReceivedRadius = 1000, lastApsMode = ApsMode.AUTO.ordinal(), lastReadyRounds, lastReadyCells;
    public boolean lastVsEngage, lastPowered;
    private EcsSensorState sensor = EcsSensorState.UNBOUND;
    private Vec3 antennaOrigin = Vec3.ZERO;
    private String callsign = "";
    private float effectiveRange, heading;
    private long receivedNanos;
    private boolean received;
    private BlockPos bound;
    private List<AntennaDirectoryRow> antennas = List.of();
    private List<EcsWeaponStock> weapons = List.of();
    private byte bindResult;
    private UUID selected;
    private int page, ladderScroll, cardScroll, weaponScroll, antennaScroll, logScroll, doctrineScroll, pollTicks;
    private EcsLayout layout;
    private final WorldMapView map = new WorldMapView();
    private double displayRange = -1, panX, panZ;
    private boolean terrain, dragging;
    private double dragDistance;
    private final List<EcsHot> hots = new ArrayList<>();
    private EcsHot dragHot;
    private EcsDoctrine edit;
    private boolean editDirty;
    /** Doctrine preview scale: the outer ring while it is being set, otherwise the VLS / CIWS rings. */
    private boolean previewOuter;
    private long frameSeen;
    /** ECS-UI deployment plan: focused weapon (clicked on the plan), hovered weapon, scale mode, last mouse. */
    private long focusShooter, hoverShooter;
    private int planMode = EcsDeployPlan.MODE_HULL, mouseX, mouseY;
    private final List<EcsButton> tabs = new ArrayList<>(), modes = new ArrayList<>();
    private EcsButton power, engage, confirmAll, zoomOut, zoomIn, center, mapStyle, close, bindBest, share, exclusive, unlink;
    private EditBox callsignInput;

    public MissileWarningScreen(MissileWarningMenu menu, Inventory inv, Component title) { super(menu, inv, title); }
    public MissileWarningMenu getMenu() { return menu; }

    // ------------------------------------------------------------------ data in

    public void receive(MissileWarningDataPacket p) {
        received = true; receivedNanos = System.nanoTime(); sensor = p.sensorState; bound = p.antenna;
        antennaOrigin = p.antennaOrigin; callsign = p.callsign; effectiveRange = p.effectiveRange; heading = p.heading;
        lastReceivedTracks = p.tracks; lastReceivedRadarWorldPos = p.radarWorldPos; lastReceivedRadius = p.radius;
        lastApsMode = p.apsMode & 7; lastVsEngage = (p.apsMode & 0x40) != 0;
        lastReadyRounds = p.readyRounds; lastReadyCells = p.readyCells; lastPowered = p.powered;
        weapons = p.weapons;
        if (displayRange < 0) displayRange = Math.max(500, p.radius);
        if (selected != null && p.tracks.stream().noneMatch(t -> selected.equals(t.id()))) selected = null;
    }

    public void updateAntennaDirectory(AntennaDirectoryPacket p) {
        antennas = List.copyOf(p.rows); bindResult = p.bindResult; bound = p.bound;
    }

    private Ecs2Frame frame() {
        Ecs2Frame f = Ecs2ClientState.frameFor(menu.getBlockPos());
        return f == null ? Ecs2Frame.empty() : f;
    }

    private EcsDoctrine doctrine() {
        Ecs2Frame f = frame();
        if (edit == null || (!editDirty && f.logSeq() != frameSeen)) {
            edit = EcsDoctrine.decode(f.doctrine());
            frameSeen = f.logSeq();
        }
        return edit;
    }

    private Map<UUID, EcsFrameTrack> notes() {
        Map<UUID, EcsFrameTrack> m = new HashMap<>();
        for (EcsFrameTrack t : frame().tracks()) m.put(t.id(), t);
        return m;
    }

    // ------------------------------------------------------------------ widgets

    private EcsButton key(int x, int y, int w, String label, net.minecraft.client.gui.components.Button.OnPress press) {
        return addRenderableWidget(new EcsButton(x, y, w, EcsLayout.KEY_H, label, press));
    }

    @Override protected void init() {
        String typedCallsign = callsignInput == null ? "" : callsignInput.getValue();
        layout = EcsLayout.fit(width, height); imageWidth = layout.w(); imageHeight = layout.h();
        super.init();
        tabs.clear(); modes.clear();
        int tw = Math.max(34, Math.min(52, (layout.bodyW() - 10) / (layout.twoRowHeader() ? 5 : 10)));
        for (int i = 0; i < PAGES.length; i++) {
            int p = i;
            tabs.add(key(layout.bodyX() + i * (tw + 3), layout.tabsY(), tw, PAGES[i], b -> changePage(p)));
        }
        int mw = Math.max(34, Math.min(50, (layout.bodyW() - 10) / (layout.twoRowHeader() ? 5 : 10)));
        int mx0 = layout.twoRowHeader() ? layout.bodyX() : layout.bodyX() + layout.bodyW() - 4 * (mw + 3) - 20;
        for (int i = 0; i < MODES.length; i++) {
            ApsMode m = MODES[i];
            EcsButton b = key(mx0 + i * (mw + 3), layout.modeY(), mw, MODE_LABELS[i], x -> sendMode(m));
            b.accent(m == ApsMode.AUTO ? EcsUi.WARN : m == ApsMode.SEMI ? EcsUi.AMBER : m == ApsMode.MANUAL ? EcsUi.CYAN : EcsUi.MUTED);
            modes.add(b);
        }
        close = key(layout.x() + layout.w() - 16, layout.y() + 1, 14, "×", b -> onClose());
        // Bottom keys: shared by all pages, page-specific ones hidden.
        int by = layout.barY(), bx = layout.bodyX(), gap = 3;
        int slot = Math.max(28, (layout.bodyW() - 6 * gap) / 7);
        power = key(bx, by, slot, "电源", b -> RadarAddonNetwork.INSTANCE.sendToServer(new TogglePowerPacket(menu.getBlockPos(), !lastPowered)));
        engage = key(bx + (slot + gap), by, slot, "交战所选", b -> fireSelected());
        confirmAll = key(bx + 2 * (slot + gap), by, slot * 2 + gap, "全部确认", b -> sendSimple(Ecs2CommandPacket.CONFIRM_ALL));
        confirmAll.accent(EcsUi.AMBER);
        zoomOut = key(bx + 4 * (slot + gap), by, (slot - gap) / 2, "−", b -> zoom(1.25));
        zoomIn = key(bx + 4 * (slot + gap) + (slot + gap) / 2, by, (slot - gap) / 2, "+", b -> zoom(0.8));
        center = key(bx + 5 * (slot + gap), by, slot, "回中", b -> { panX = 0; panZ = 0; });
        mapStyle = key(bx + 6 * (slot + gap), by, Math.max(20, layout.bodyX() + layout.bodyW() - (bx + 6 * (slot + gap))), "底图", b -> terrain = !terrain);
        // Antenna page keys.
        int ay = layout.barY() - EcsLayout.KEY_H - 4;
        int aw = Math.max(40, (layout.bodyW() - 4 * gap - 70) / 4);
        callsignInput = new EditBox(font, bx, ay, 66, EcsLayout.KEY_H, Component.literal("天线呼号"));
        callsignInput.setMaxLength(8); callsignInput.setValue(typedCallsign); addRenderableWidget(callsignInput);
        bindBest = key(bx + 70, ay, aw, "一键绑定推荐", b -> sendSimple(Ecs2CommandPacket.BIND_RECOMMENDED));
        bindBest.accent(EcsUi.PHOS);
        share = key(bx + 70 + (aw + gap), ay, aw, "共享绑定", b -> bindCallsign(AntennaBindPacket.SHARE));
        exclusive = key(bx + 70 + 2 * (aw + gap), ay, aw, "独占绑定", b -> bindCallsign(AntennaBindPacket.EXCL));
        unlink = key(bx + 70 + 3 * (aw + gap), ay, aw, "解除绑定", b -> RadarAddonNetwork.INSTANCE.sendToServer(new AntennaBindPacket(menu.getBlockPos(), null, AntennaBindPacket.UNBIND)));
        WorldMapEngine.INSTANCE.mapOpen = terrain && page == PAGE_SITUATION;
        requestSync();
        widgets();
    }

    private void requestSync() { RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos())); }
    private void changePage(int p) { page = Math.max(0, Math.min(PAGES.length - 1, p)); dragging = false; dragHot = null; widgets(); if (p >= PAGE_WEAPONS) requestSync(); }
    @Override public void containerTick() { super.containerTick(); if (++pollTicks >= 20) { pollTicks = 0; requestSync(); } }
    private void bindCallsign(byte m) { AntennaBindUi.sendCallsign(menu.getBlockPos(), callsignInput.getValue(), m); }
    private void sendSimple(int op) { Ecs2Network.sendToServer(Ecs2CommandPacket.simple(menu.getBlockPos(), op)); }
    private void sendTarget(int op, UUID id, int arg) { if (id != null) Ecs2Network.sendToServer(Ecs2CommandPacket.target(menu.getBlockPos(), op, id, arg)); }
    private void sendMode(ApsMode m) { Ecs2Network.sendToServer(new Ecs2CommandPacket(menu.getBlockPos(), Ecs2CommandPacket.SET_MODE, null, m.ordinal(), 0L, null)); }
    private void sendDoctrine(EcsDoctrine d) {
        d.preset = EcsDoctrine.PRESET_CUSTOM;
        d.sanitize();
        Ecs2Network.sendToServer(new Ecs2CommandPacket(menu.getBlockPos(), Ecs2CommandPacket.SET_DOCTRINE, null, 0, 0L, d.encode()));
        editDirty = true;
        frameSeen = -1;
    }
    private void zoom(double f) { displayRange = Math.max(120, Math.min(12000, (displayRange < 0 ? lastReceivedRadius : displayRange) * f)); }

    private long elapsedTicks() { return received ? Math.max(0, (System.nanoTime() - receivedNanos) / 50_000_000L) : Long.MAX_VALUE; }
    private boolean linkFresh() { return received && elapsedTicks() <= 30 && sensor == EcsSensorState.ACTIVE; }
    private long age(MissileWarningTrack t) { return received ? Math.min(Integer.MAX_VALUE, t.ageTicks() + elapsedTicks()) : Integer.MAX_VALUE; }
    private MissileWarningTrack selectedTrack() { return lastReceivedTracks.stream().filter(t -> t.id().equals(selected)).findFirst().orElse(null); }
    private int pendingCount() { return frame().cards().size(); }

    private int readyOf(EcsShooterKind k) {
        int n = 0;
        for (EcsShooterState s : frame().shooters()) if (s.kind() == k && s.enabled()) n += s.ready();
        return n;
    }

    private boolean canEngage() {
        var t = selectedTrack();
        if (!linkFresh() || !lastPowered || lastApsMode == ApsMode.OFF.ordinal() || t == null || age(t) > EcsRadarMemory.FIRE_AGE) return false;
        var cls = EcsThreatClass.fromTag(t.type());
        if (cls == EcsThreatClass.FRIENDLY || cls == EcsThreatClass.SHELL) return false;
        EcsFrameTrack n = notes().get(t.id());
        if (n != null && (n.liveMask() & (EcsShooterKind.VLS.bit() | EcsShooterKind.FLEET_SAM.bit())) != 0) return false;
        if (t.engStatus() == 1 || t.engStatus() == 2) return false;
        return cls.platform() ? readyOf(EcsShooterKind.FLEET_SAM) > 0 : (lastReadyRounds > 0 || readyOf(EcsShooterKind.VLS) > 0);
    }

    private void fireSelected() { if (canEngage()) RadarAddonNetwork.INSTANCE.sendToServer(new MissileWarningEngagePacket(menu.getBlockPos(), selected)); }

    private void widgets() {
        if (layout == null || power == null) return;
        for (int i = 0; i < tabs.size(); i++) tabs.get(i).selected = i == page;
        for (int i = 0; i < modes.size(); i++) modes.get(i).selected = MODES[i].ordinal() == lastApsMode;
        power.selected = lastPowered; power.setMessage(Component.literal(lastPowered ? "已开机" : "已关机"));
        boolean situ = page == PAGE_SITUATION;
        engage.active = canEngage(); engage.visible = situ;
        int pend = pendingCount();
        confirmAll.setMessage(Component.literal(pend > 0 ? "全部确认 " + pend : "全部确认"));
        confirmAll.active = pend > 0 && linkFresh(); confirmAll.urgent = pend > 0; confirmAll.visible = page != PAGE_ANTENNA;
        zoomIn.visible = zoomOut.visible = center.visible = mapStyle.visible = situ;
        mapStyle.setMessage(Component.literal(terrain ? "底图 开" : "底图 关")); mapStyle.selected = terrain;
        boolean ant = page == PAGE_ANTENNA;
        callsignInput.visible = share.visible = exclusive.visible = unlink.visible = bindBest.visible = ant;
        share.active = exclusive.active = ant && !callsignInput.getValue().isBlank();
        unlink.active = bound != null;
        bindBest.active = EcsAntennaPick.best(frame().antennas()) >= 0;
        if (!ant) callsignInput.setFocused(false);
        WorldMapEngine.INSTANCE.mapOpen = terrain && situ;
    }

    // ------------------------------------------------------------------ paint

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g); widgets(); hots.clear(); mouseX = mx; mouseY = my;
        EcsUi.milFrame(g, layout.x(), layout.y(), layout.w(), layout.h());
        EcsUi.text(g, font, "ECS-2  防御控制台  ·  " + modeTitle(), layout.x() + 8, layout.y() + 4, layout.w() - 40, EcsUi.PHOS);
        status(g);
        switch (page) {
            case PAGE_DOCTRINE -> doctrinePage(g);
            case PAGE_WEAPONS -> weaponPage(g);
            case PAGE_ANTENNA -> antennaPage(g);
            case PAGE_LOG -> logPage(g);
            default -> situationPage(g, mx, my);
        }
        super.render(g, mx, my, partial);
        if (engage.visible && !engage.active && mx >= engage.getX() && mx < engage.getX() + engage.getWidth()
                && my >= engage.getY() && my < engage.getY() + EcsLayout.KEY_H)
            g.renderTooltip(font, Component.literal(fireReason()), mx, my);
    }

    private String modeTitle() {
        return switch (ApsMode.fromOrdinal(lastApsMode)) {
            case OFF -> "仅观察"; case MANUAL -> "手动"; case SEMI -> "半自动"; case AUTO -> "全自动";
        };
    }

    private String sensorText() {
        if (!received) return "等待控制台同步";
        if (elapsedTicks() > 30) return "连接更新中断";
        return switch (sensor) {
            case OFF -> "控制台已关机"; case UNBOUND -> "未绑定雷达天线 · 天线页一键绑定"; case UNAVAILABLE -> "天线不可用 / 未加载";
            case OUT_OF_RANGE -> "天线连接超距"; case DENIED -> "天线连接权限失效"; case BUSY -> "天线被其他台独占";
            case NO_FEED -> "天线缺少馈源"; case FLOODED -> "雷达浸没"; case JAMMED -> "雷达受到压制";
            case ACTIVE -> "雷达在线" + (callsign.isEmpty() ? "" : " · " + callsign);
        };
    }

    private int alertLevel() {
        int a = 0;
        for (var t : lastReceivedTracks) {
            if (age(t) > EcsRadarMemory.FIRE_AGE) continue;
            a = Math.max(a, 1);
            if (t.closing() && t.ttiSec() >= 0) { a = Math.max(a, 2); if (t.ttiSec() < 8) a = 3; }
        }
        return a;
    }

    private void status(GuiGraphics g) {
        int x = layout.bodyX(), y = layout.statusY(), w = layout.bodyW();
        g.fill(x, y, x + w, y + 12, EcsUi.PANEL);
        int cx = x + 2;
        cx += EcsUi.lamp(g, font, cx, y + 1, linkFresh() ? "RADAR" : "NO RDR", linkFresh() ? EcsUi.PHOS : EcsUi.AMBER, true);
        int alert = alertLevel();
        boolean blink = alert == 3 && (System.currentTimeMillis() / 300L) % 2 == 0;
        cx += EcsUi.lamp(g, font, cx, y + 1, alert == 3 ? "末端" : alert == 2 ? "来袭" : alert == 1 ? "航迹" : "静默",
                alert >= 3 ? EcsUi.WARN : alert == 2 ? EcsUi.AMBER : EcsUi.PHOS, alert > 0 && !blink);
        int pend = pendingCount();
        if (pend > 0) cx += EcsUi.lamp(g, font, cx, y + 1, "待确认 " + pend, EcsUi.AMBER, (System.currentTimeMillis() / 400L) % 2 == 0);
        String ready = "V" + readyOf(EcsShooterKind.VLS) + " S" + readyOf(EcsShooterKind.FLEET_SAM)
                + " C" + countKind(EcsShooterKind.CIWS) + " R" + countKind(EcsShooterKind.RCWS);
        int rw = font.width(ready);
        String st = sensorText();
        EcsUi.text(g, font, st, cx + 2, y + 2, Math.max(0, w - (cx - x) - rw - 10), linkFresh() ? EcsUi.TEXT : EcsUi.AMBER);
        EcsUi.textRight(g, font, ready, x + w - 3, y + 2, EcsUi.MUTED);
    }

    private int countKind(EcsShooterKind k) {
        int n = 0;
        for (EcsShooterState s : frame().shooters()) if (s.kind() == k && s.enabled() && s.health() > 0) n++;
        return n;
    }

    private EcsPpiView ppiView(int x, int y, int size, boolean zonesOnly, EcsDoctrine d) {
        Ecs2Frame f = frame();
        double range = displayRange < 0 ? Math.max(500, lastReceivedRadius) : displayRange;
        return new EcsPpiView(x, y, size, range, panX, panZ, lastReceivedRadarWorldPos, lastReceivedTracks, notes(), d,
                linkFresh(), antennaOrigin, heading, effectiveRange, f.interceptors(), f.flashes(), f.shooters(), selected,
                System.nanoTime() / 1e9, zonesOnly);
    }

    private void situationPage(GuiGraphics g, int mx, int my) {
        int px = layout.ppiX(), py = layout.ppiY(), ps = layout.ppiSize();
        EcsPpiView v = ppiView(px, py, ps, false, doctrine());
        g.enableScissor(px, py, px + ps, py + ps);
        try {
            if (terrain && received) {
                map.center(lastReceivedRadarWorldPos.x + panX, lastReceivedRadarWorldPos.z + panZ);
                map.pxPerBlock = v.scale();
                com.yourname.radaraddon.client.ShaderPipelineCompat.pushPipeline();
                try { WorldMapEngine.INSTANCE.noteView(map, ps, ps); WorldMapPainter.draw(g, px, py, ps, ps, map); }
                finally { WorldMapApi.restoreGuiAfterBlit(); com.yourname.radaraddon.client.ShaderPipelineCompat.popPipeline(); }
                g.fill(px, py, px + ps, py + ps, 0xA0020805);
            }
            EcsPpi.draw(g, font, v, !(terrain && received));
            if (terrain) EcsUi.text(g, font, WorldMapEngine.INSTANCE.status(), px + 3, py + ps - 11, ps - 6, EcsUi.MUTED);   // GPS-02: the map's source / loading state
        } finally { g.disableScissor(); WorldMapApi.restoreGuiAfterBlit(); }
        if (layout.side()) {
            ladder(g, layout.sideX(), layout.bodyY(), layout.sideW(), layout.ladderH());
            cards(g, layout.sideX(), layout.cardsY(), layout.sideW(), layout.cardsH());
        }
    }

    private String reasonText(EcsFrameTrack n) {
        if (n == null) return linkFresh() ? "等待 ECS-2 数据" : sensorText();
        EcsRejectReason r = EcsRejectReason.fromCode(n.reason());
        if (r == EcsRejectReason.NONE) return n.liveMask() != 0 ? "交战中" : "本拍发射";
        return r.label;
    }

    private int zoneColor(double dist, EcsDoctrine d) {
        return dist <= d.innerR ? EcsUi.WARN : dist <= d.midR ? EcsUi.CYAN : dist <= d.outerR ? EcsUi.FRIEND : EcsUi.MUTED;
    }

    private void ladder(GuiGraphics g, int x, int y, int w, int h) {
        EcsUi.group(g, font, x, y + 4, w, h - 4, "威胁梯 " + lastReceivedTracks.size());
        int rowH = 22, top = y + 9, rows = Math.max(1, (h - 12) / rowH);
        var notes = notes();
        EcsDoctrine d = doctrine();
        List<MissileWarningTrack> list = new ArrayList<>(lastReceivedTracks);
        list.removeIf(t -> age(t) > EcsRadarMemory.DISPLAY_AGE);
        Map<UUID, Integer> rank = EcsDeployPlan.ranks(list, notes);
        ladderScroll = Math.max(0, Math.min(ladderScroll, Math.max(0, list.size() - rows)));
        g.enableScissor(x + 1, top, x + w - 1, y + h - 1);
        try {
            if (list.isEmpty()) EcsUi.text(g, font, linkFresh() ? "无已测来袭目标" : "先接通有效雷达天线", x + 6, top + 4, w - 12, EcsUi.MUTED);
            for (int i = 0; i < rows && ladderScroll + i < list.size(); i++) {
                var t = list.get(ladderScroll + i);
                int ry = top + i * rowH;
                EcsFrameTrack n = notes.get(t.id());
                EcsThreatClass cls = n == null ? EcsThreatClass.fromTag(t.type()) : EcsThreatClass.fromCode(n.cls());
                boolean stale = age(t) > EcsRadarMemory.FIRE_AGE;
                int col = stale ? EcsUi.MUTED : EcsUi.threatColor(n == null ? cls.baseValue : n.value());
                if (t.id().equals(selected)) g.fill(x + 2, ry, x + w - 2, ry + rowH - 1, 0x4430A050);
                EcsUi.symbol(g, cls, x + 7, ry + 5, col);
                Integer pr = rank.get(t.id());
                String head = (pr == null ? "" : "#" + pr + " ") + cls.tag + " " + t.id().toString().substring(0, 4).toUpperCase(Locale.ROOT) + "  " + EcsUi.range(t.distance());
                EcsUi.text(g, font, head, x + 13, ry + 1, w - 60, EcsUi.TEXT);
                String tti = t.closing() && t.ttiSec() >= 0 ? EcsUi.seconds(t.ttiSec()) : "--";
                EcsUi.textRight(g, font, tti, x + w - 5, ry + 1, col);
                // Countdown bar: full at 30 s, colour = the zone the threat is in now.
                double frac = t.closing() && t.ttiSec() >= 0 ? Math.min(1, t.ttiSec() / 30.0) : 0;
                EcsUi.bar(g, x + 13, ry + 10, w - 20, 2, frac, zoneColor(t.distance(), d));
                int cx = x + 13;
                if (n != null) {
                    for (EcsShooterKind k : EcsShooterKind.values()) {
                        boolean live = (n.liveMask() & k.bit()) != 0, planned = (n.intentMask() & k.bit()) != 0;
                        if (live || planned) cx += EcsUi.chip(g, font, cx, ry + 12, k, live);
                    }
                    if (n.opportunities() >= 0) { EcsUi.text(g, font, "机会" + n.opportunities(), cx + 1, ry + 13, 40, EcsUi.MUTED); cx += 30; }
                }
                EcsUi.text(g, font, stale ? "余迹 · 禁新交战" : reasonText(n), cx + 2, ry + 13, x + w - 4 - cx - 2, stale ? EcsUi.MUTED : EcsUi.AMBER);
                UUID id = t.id();
                hots.add(new EcsHot(x + 1, ry, w - 2, rowH - 1, () -> selected = id, null));
            }
        } finally { g.disableScissor(); }
    }

    private void cards(GuiGraphics g, int x, int y, int w, int h) {
        if (h < 24) return;
        List<EcsFrameCard> cards = frame().cards();
        boolean semi = lastApsMode == ApsMode.SEMI.ordinal();
        EcsUi.group(g, font, x, y + 4, w, h - 4, semi ? "推荐方案 " + cards.size() : "推荐方案");
        int top = y + 9, cardH = 28, rows = Math.max(1, (h - 12) / cardH);
        cardScroll = Math.max(0, Math.min(cardScroll, Math.max(0, cards.size() - rows)));
        g.enableScissor(x + 1, top, x + w - 1, y + h - 1);
        try {
            if (cards.isEmpty()) {
                String hint = semi ? "无待确认方案 · 近防炮" + (doctrine().ciwsAlwaysAuto ? "始终自动" : "也需确认")
                        : lastApsMode == ApsMode.AUTO.ordinal() ? "全自动：按准则直接发射" : lastApsMode == ApsMode.MANUAL.ordinal()
                        ? "手动：选目标后按“交战所选”" : "仅观察：不发射";
                EcsUi.text(g, font, hint, x + 6, top + 4, w - 12, EcsUi.MUTED);
                if (semi && doctrine().autoConfirmSec > 0)
                    EcsUi.text(g, font, "未确认 " + doctrine().autoConfirmSec + " 秒后自动执行", x + 6, top + 15, w - 12, EcsUi.AMBER);
            }
            for (int i = 0; i < rows && cardScroll + i < cards.size(); i++) {
                EcsFrameCard c = cards.get(cardScroll + i);
                int cy = top + i * cardH;
                EcsShooterKind k = EcsShooterKind.fromCode(c.kind());
                EcsThreatClass cls = EcsThreatClass.fromCode(c.cls());
                g.fill(x + 3, cy, x + w - 3, cy + cardH - 2, c.confirmed() ? 0x403CFF6A : 0x30E8A830);
                EcsUi.frame(g, x + 3, cy, w - 6, cardH - 2, c.confirmed() ? EcsUi.PHOS : EcsUi.AMBER);
                int cx = x + 6 + EcsUi.chip(g, font, x + 6, cy + 3, k, c.confirmed());
                EcsUi.text(g, font, k.label + " → " + cls.tag + " " + c.threat().toString().substring(0, 4).toUpperCase(Locale.ROOT)
                        + (c.confirmed() ? " 已确认" : ""), cx + 2, cy + 3, w - (cx - x) - 8, EcsUi.TEXT);
                if (c.timeoutTicks() > 0 && !c.confirmed()) {
                    double left = Math.max(0, c.timeoutTicks() - c.ageTicks()) / (double) c.timeoutTicks();
                    EcsUi.bar(g, x + 6, cy + 13, w - 12, 2, left, EcsUi.AMBER);
                }
                int bw = Math.max(26, (w - 16) / 3);
                String[] labels = {"确认", "改派", "否决"};
                int[] colors = {EcsUi.PHOS, EcsUi.CYAN, EcsUi.WARN};
                for (int b = 0; b < 3; b++) {
                    int bx = x + 6 + b * (bw + 2), byy = cy + 16;
                    g.fill(bx, byy, bx + bw, byy + 9, EcsUi.alpha(colors[b], 0x30));
                    EcsUi.frame(g, bx, byy, bw, 9, colors[b]);
                    g.drawString(font, labels[b], bx + (bw - font.width(labels[b])) / 2, byy + 1, colors[b], false);
                    UUID id = c.threat();
                    int which = b;
                    hots.add(new EcsHot(bx, byy, bw, 9, () -> {
                        if (which == 0) sendTarget(Ecs2CommandPacket.CONFIRM, id, 0);
                        else if (which == 2) sendTarget(Ecs2CommandPacket.VETO, id, 0);
                        else sendTarget(Ecs2CommandPacket.REASSIGN, id, nextKind(k, cls).code);
                    }, null));
                }
            }
        } finally { g.disableScissor(); }
    }

    /** Reassign cycles to the next weapon family that can engage this class. */
    private static EcsShooterKind nextKind(EcsShooterKind k, EcsThreatClass cls) {
        EcsShooterKind[] order = cls.platform() ? new EcsShooterKind[]{EcsShooterKind.FLEET_SAM, EcsShooterKind.RCWS}
                : new EcsShooterKind[]{EcsShooterKind.VLS, EcsShooterKind.CIWS};
        for (int i = 0; i < order.length; i++) if (order[i] == k) return order[(i + 1) % order.length];
        return order[0];
    }

    // ------------------------------------------------------------------ doctrine page

    private void doctrinePage(GuiGraphics g) {
        EcsDoctrine d = doctrine();
        int x = layout.bodyX(), y = layout.bodyY(), w = layout.bodyW(), h = layout.bodyH();
        boolean preview = w >= 420;
        int pv = preview ? Math.min(h, (int) (w * 0.36)) : 0;
        if (preview) {
            EcsPpiView v = ppiView(x, y + (h - pv) / 2, pv, true, d);
            g.enableScissor(x, v.y(), x + pv, v.y() + pv);
            double range = previewOuter ? Math.max(d.outerR * 1.08, 600) : Math.max(d.midR * 1.6, 300);
            try { EcsPpi.draw(g, font, true, new EcsPpiView(v.x(), v.y(), v.size(), range, 0, 0, v.own(),
                    List.of(), Map.of(), d, false, null, 0, 0, List.of(), List.of(), List.of(), null, v.anim(), true)); }
            finally { g.disableScissor(); }
        }
        int cx = x + pv + (preview ? 6 : 0), cw = w - pv - (preview ? 6 : 0);
        g.enableScissor(cx, y, cx + cw, y + h);
        try {
            int yy = y + 2 - doctrineScroll;
            // presets
            EcsUi.text(g, font, "预设", cx + 2, yy + 2, 30, EcsUi.MUTED);
            int pw = Math.max(36, (cw - 34 - 4 * 3) / 5);
            Ecs2Frame f = frame();
            for (int i = 0; i < 4; i++) {
                int bx = cx + 32 + i * (pw + 3);
                boolean sel = d.preset == i, en = i != EcsDoctrine.PRESET_CUSTOM || f.customSaved();
                pill(g, bx, yy, pw, EcsDoctrine.PRESET_LABELS[i], sel, en ? EcsUi.PHOS : 0xFF3A5444);
                int id = i;
                if (en) hots.add(new EcsHot(bx, yy, pw, 12, () -> {
                    Ecs2Network.sendToServer(new Ecs2CommandPacket(menu.getBlockPos(), Ecs2CommandPacket.PRESET, null, id, 0L, null));
                    editDirty = false; frameSeen = -1;
                }, null));
            }
            int sx = cx + 32 + 4 * (pw + 3);
            pill(g, sx, yy, Math.max(30, cx + cw - sx - 2), "另存自定义", false, EcsUi.AMBER);
            hots.add(new EcsHot(sx, yy, Math.max(30, cx + cw - sx - 2), 12, () -> sendSimple(Ecs2CommandPacket.SAVE_CUSTOM), null));
            yy += 18;
            // zone sliders (preview follows while dragging; sent on release)
            yy = slider(g, cx, yy, cw, "外层·舰空", d.outerR, d.midR + 100, EcsDoctrine.OUTER_MAX, 100, EcsUi.FRIEND, val -> { d.outerR = val; previewOuter = true; });
            yy = slider(g, cx, yy, cw, "中层·垂发", d.midR, Math.min(EcsDoctrine.VLS_SEEK_LIMIT, d.innerR + 20), EcsDoctrine.VLS_SEEK_LIMIT, 10, EcsUi.CYAN, val -> { d.midR = val; previewOuter = false; });
            yy = slider(g, cx, yy, cw, "内层·近防", d.innerR, 40, EcsDoctrine.CIWS_RANGE + 120, 10, EcsUi.WARN, val -> { d.innerR = val; previewOuter = false; });
            EcsUi.text(g, font, "垂发拦截弹导引头 400 格外丢锁，中层最大 400", cx + 2, yy, cw - 4, 0xFF2F5A3C);
            yy += 12;
            // class x response matrix
            yy = matrix(g, cx, yy, cw, d);
            // options
            yy = options(g, cx, yy, cw, d);
            int content = yy + doctrineScroll - y;
            doctrineScroll = Math.max(0, Math.min(doctrineScroll, Math.max(0, content - h + 4)));
        } finally { g.disableScissor(); }
    }

    private void pill(GuiGraphics g, int x, int y, int w, String label, boolean sel, int color) {
        g.fill(x, y, x + w, y + 12, sel ? EcsUi.alpha(color, 0x50) : 0xFF07140D);
        EcsUi.frame(g, x, y, w, 12, sel ? color : EcsUi.PHOS_DIM);
        String s = font.plainSubstrByWidth(label, Math.max(1, w - 4));
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + 2, sel ? color : EcsUi.TEXT, false);
    }

    private int slider(GuiGraphics g, int x, int y, int w, String label, int value, int min, int max, int step, int color,
                       java.util.function.IntConsumer set) {
        EcsUi.text(g, font, label, x + 2, y + 1, 54, EcsUi.TEXT);
        int tx = x + 58, tw = Math.max(20, w - 58 - 44);
        g.fill(tx, y + 5, tx + tw, y + 7, 0xFF0A1810);
        double frac = max <= min ? 0 : (value - min) / (double) (max - min);
        int kx = tx + (int) Math.round(frac * tw);
        g.fill(tx, y + 5, kx, y + 7, EcsUi.alpha(color, 0xC0));
        g.fill(kx - 2, y + 1, kx + 3, y + 11, color);
        EcsUi.textRight(g, font, EcsUi.range(value), x + w - 3, y + 1, color);
        hots.add(new EcsHot(tx - 3, y, tw + 6, 12, null, mx -> {
            double f = Math.max(0, Math.min(1, (mx - tx) / tw));
            int v = (int) Math.round((min + f * (max - min)) / step) * step;
            set.accept(Math.max(min, Math.min(max, v)));
            editDirty = true;
        }));
        return y + 14;
    }

    private int matrix(GuiGraphics g, int x, int y, int w, EcsDoctrine d) {
        EcsResponse[] rs = EcsResponse.values();
        int lw = 56, cw = Math.max(22, (w - lw - 4) / rs.length);
        for (int c = 0; c < rs.length; c++) {
            String s = font.plainSubstrByWidth(rs[c].label, cw - 2);
            g.drawString(font, s, x + lw + c * cw + (cw - font.width(s)) / 2, y + 1, EcsUi.MUTED, false);
        }
        y += 11;
        for (EcsThreatClass cls : EcsThreatClass.values()) {
            boolean locked = cls == EcsThreatClass.FRIENDLY;
            EcsUi.text(g, font, cls.label, x + 2, y + 1, lw - 4, locked ? EcsUi.MUTED : EcsUi.TEXT);
            for (int c = 0; c < rs.length; c++) {
                int bx = x + lw + c * cw + 1;
                boolean on = d.response(cls) == rs[c];
                int col = rs[c] == EcsResponse.IGNORE ? EcsUi.MUTED : rs[c] == EcsResponse.GUN_ONLY ? EcsUi.AMBER
                        : rs[c] == EcsResponse.SALVO ? EcsUi.WARN : EcsUi.CYAN;
                g.fill(bx, y, bx + cw - 2, y + 10, on ? EcsUi.alpha(col, 0x80) : 0xFF061009);
                EcsUi.frame(g, bx, y, cw - 2, 10, on ? col : 0xFF173323);
                if (on) g.fill(bx + cw / 2 - 2, y + 4, bx + cw / 2 + 1, y + 7, 0xFF020805);
                EcsResponse r = rs[c];
                if (!locked) hots.add(new EcsHot(bx, y, cw - 2, 10, () -> { d.response[cls.code] = r; sendDoctrine(d); }, null));
            }
            y += 12;
        }
        return y + 4;
    }

    private int options(GuiGraphics g, int x, int y, int w, EcsDoctrine d) {
        int[] protects = {0, 300, 800, 1500};
        int[] timeouts = {0, 5, 10, 20};
        int[] radii = {500, 1000, 2000, 3000};
        List<EcsOption> opts = List.of(
                new EcsOption("交战优先", d.priority.label, () -> { d.priority = d.priority.next(); sendDoctrine(d); }),
                new EcsOption("武器状态", d.status.label, () -> { d.status = d.status.next(); sendDoctrine(d); }),
                new EcsOption("每威胁弹数", d.shots + " 发", () -> { d.shots = d.shots % 3 + 1; sendDoctrine(d); }),
                new EcsOption("射法", d.shootLookShoot ? "射-看-射" : "连射", () -> { d.shootLookShoot = !d.shootLookShoot; sendDoctrine(d); }),
                new EcsOption("弹药保留", d.reserve + " 发自卫", () -> { d.reserve = (d.reserve + 2) % 10; sendDoctrine(d); }),
                new EcsOption("超时自动", d.autoConfirmSec == 0 ? "关（等确认）" : d.autoConfirmSec + " 秒", () -> { d.autoConfirmSec = cycle(timeouts, d.autoConfirmSec); sendDoctrine(d); }),
                new EcsOption("近防炮", d.ciwsAlwaysAuto ? "始终自动" : "随模式", () -> { d.ciwsAlwaysAuto = !d.ciwsAlwaysAuto; sendDoctrine(d); }),
                new EcsOption("保护范围", d.protectR == 0 ? "本舰" : "半径 " + d.protectR, () -> { d.protectR = cycle(protects, d.protectR); sendDoctrine(d); }),
                new EcsOption("搜索半径", lastReceivedRadius + " 格", () -> RadarAddonNetwork.INSTANCE.sendToServer(new MissileWarningRadiusPacket(menu.getBlockPos(), cycle(radii, lastReceivedRadius)))),
                new EcsOption("近防打敌舰", lastVsEngage ? "开" : "关", () -> RadarAddonNetwork.INSTANCE.sendToServer(new MissileWarningApsModePacket(menu.getBlockPos(),
                        lastVsEngage ? MissileWarningApsModePacket.CIWS_VS_OFF : MissileWarningApsModePacket.CIWS_VS_ON))),
                new EcsOption("近防打未知VS", (frame().vsFlags() & 2) != 0 ? "开·非友即打" : "关", () -> Ecs2Network.sendToServer(new Ecs2CommandPacket(
                        menu.getBlockPos(), Ecs2CommandPacket.SET_UNKNOWN_VS, null, (frame().vsFlags() & 2) != 0 ? 0 : 1, 0L, null))));
        int cols = w >= 300 ? 2 : 1, colW = (w - 4) / cols;
        for (int i = 0; i < opts.size(); i++) {
            EcsOption o = opts.get(i);
            int ox = x + 2 + (i % cols) * colW, oy = y + (i / cols) * 14;
            EcsUi.text(g, font, o.label(), ox, oy + 2, 56, EcsUi.MUTED);
            int vx = ox + 58, vw = Math.max(30, colW - 62);
            pill(g, vx, oy, vw, o.value(), false, EcsUi.PHOS);
            hots.add(new EcsHot(vx, oy, vw, 12, o.next(), null));
        }
        y += ((opts.size() + cols - 1) / cols) * 14 + 2;
        // weapon families
        EcsUi.text(g, font, "受控武器", x + 2, y + 2, 56, EcsUi.MUTED);
        int kx = x + 60;
        for (EcsShooterKind k : EcsShooterKind.values()) {
            boolean on = d.kindEnabled(k);
            int kw = font.width(k.label) + 10;
            pill(g, kx, y, kw, k.label, on, EcsUi.kindColor(k));
            hots.add(new EcsHot(kx, y, kw, 12, () -> { d.kindMask ^= k.bit(); sendDoctrine(d); }, null));
            kx += kw + 3;
            if (kx > x + w - 40) { kx = x + 60; y += 14; }
        }
        return y + 16;
    }

    private static int cycle(int[] values, int current) {
        for (int i = 0; i < values.length; i++) if (values[i] == current) return values[(i + 1) % values.length];
        return values[0];
    }

    // ------------------------------------------------------------------ weapons page

    private void weaponPage(GuiGraphics g) {
        int x = layout.bodyX(), y = layout.bodyY(), w = layout.bodyW(), h = layout.bodyH();
        List<EcsShooterState> list = frame().shooters();
        String head = "受控武器 " + list.size() + "  ·  点格子启用/停用  ·  垂发 " + readyOf(EcsShooterKind.VLS)
                + " 舰空 " + readyOf(EcsShooterKind.FLEET_SAM) + " 近防 " + countKind(EcsShooterKind.CIWS) + " 武器站 " + countKind(EcsShooterKind.RCWS);
        // ECS-UI: wide screens get the deployment plan on the right (hull top view, weapon places, ranges, coverage, priority).
        boolean plan = w >= 420 && h >= 120;
        // list column: two cells wide at most; the plan takes the rest of the page
        int listW = plan ? Math.min(w - 230, Math.max(232, Math.min(2 * 116 + 4, (int) (w * 0.38)))) : w;
        int planW = plan ? w - listW - 8 : 0;
        EcsUi.text(g, font, head, x + 2, y + 1, listW - 4, EcsUi.TEXT);
        int cellW = 112, cellH = 46, cols = Math.max(1, (listW + 4) / (cellW + 4));
        cellW = (listW - (cols - 1) * 4) / cols;
        int top = y + 12, rows = Math.max(1, (h - 12) / (cellH + 4));
        int totalRows = (list.size() + cols - 1) / cols;
        weaponScroll = Math.max(0, Math.min(weaponScroll, Math.max(0, totalRows - rows)));
        hoverShooter = 0;
        g.enableScissor(x, top, x + listW, y + h);
        try {
            if (list.isEmpty()) {
                EcsUi.text(g, font, "附近未发现受控武器 · 垂发头、舰队防空发射器、近防炮、遥控武器站需在控制台 3 区块内（同船，或同在陆地）", x + 4, top + 6, listW - 8, EcsUi.AMBER);
                if (!weapons.isEmpty()) EcsUi.text(g, font, "垂发库存：" + weaponName(weapons.get(0)) + " 就绪 " + weapons.get(0).ready(), x + 4, top + 18, listW - 8, EcsUi.MUTED);
            }
            for (int i = weaponScroll * cols; i < list.size() && i < (weaponScroll + rows) * cols; i++) {
                EcsShooterState s = list.get(i);
                int cx = x + (i % cols) * (cellW + 4), cy = top + (i / cols - weaponScroll) * (cellH + 4);
                if (mouseX >= cx && mouseX < cx + cellW && mouseY >= cy && mouseY < cy + cellH) hoverShooter = s.key();
                cell(g, s, cx, cy, cellW, cellH, s.key() == focusShooter || s.key() == hoverShooter);
                long key = s.key();
                hots.add(new EcsHot(cx, cy, cellW, cellH, () -> Ecs2Network.sendToServer(
                        new Ecs2CommandPacket(menu.getBlockPos(), Ecs2CommandPacket.TOGGLE_SHOOTER, null, 0, key, null)), null));
            }
        } finally { g.disableScissor(); }
        if (plan) deployPlan(g, x + listW + 8, y, planW, h);
    }

    private void deployPlan(GuiGraphics g, int x, int y, int size, int h) {
        // size = plan width; the plan is a rectangle using the page height (a long hull fills it)
        Ecs2Frame f = frame();
        boolean ground = !f.hull().present();
        EcsUi.text(g, font, ground ? "部署图 · 陆基阵地" : planMode == EcsDeployPlan.MODE_HULL ? "部署图 · 本舰俯视（沿船体轴线）" : "部署图 · 射界（北向上）", x + 2, y + 1, size - 96, EcsUi.TEXT);
        String[] labels = {"舰体", "射界"};
        for (int i = 0; i < 2; i++) {
            int px = x + size - 2 * 44 + i * 44, m = i;
            pill(g, px, y, 42, labels[i], planMode == i, EcsUi.CYAN);
            hots.add(new EcsHot(px, y, 42, 12, () -> planMode = m, null));
        }
        int py = y + 14, ph = Math.max(40, h - 26), ps = ph;
        long focus = hoverShooter != 0 ? hoverShooter : focusShooter;
        List<long[]> markers = EcsDeployPlan.draw(g, font, x, py, size, ph, f, lastReceivedTracks, lastReceivedRadarWorldPos, notes(), focus, planMode);
        for (long[] m : markers) {
            long key = m[0];
            int mx = (int) m[1], my = (int) m[2];
            if (mx < x || my < py || mx >= x + size || my >= py + ph) continue;
            if (mouseX >= mx - 9 && mouseX < mx + 9 && mouseY >= my - 9 && mouseY < my + 9) hoverShooter = key;
            hots.add(new EcsHot(mx - 9, my - 9, 18, 18, () -> focusShooter = focusShooter == key ? 0 : key, null));
        }
        EcsUi.text(g, font, planMode == EcsDeployPlan.MODE_RANGE ? "绿底深浅=覆盖层数 · 红扇区=低空遮挡盲区 · 实线=射程 · 红虚线=近界 · 方块数字=拦截优先级"
                : "深浅=甲板层高 · 炮外环红段=低空被本舰遮挡 · 白线=炮口 · 虚线=正在打 · 方块数字=拦截优先级", x + 2, py + ps + 2, size - 4, EcsUi.MUTED);
    }

    private void cell(GuiGraphics g, EcsShooterState s, int x, int y, int w, int h, boolean focus) {
        int c = EcsUi.kindColor(s.kind());
        boolean on = s.enabled();
        g.fill(x, y, x + w, y + h, on ? 0xFF06120C : 0xFF050807);
        EcsUi.frame(g, x, y, w, h, focus ? EcsUi.TEXT : on ? EcsUi.alpha(c, 0xC0) : 0xFF1B2A22);
        // ECS-UI: the weapon's own inventory icon in a family-coloured well; the chip only when no icon resolves.
        g.fill(x + 2, y + 2, x + 20, y + 20, EcsUi.alpha(c, on ? 0x38 : 0x14));
        EcsUi.frame(g, x + 2, y + 2, 18, 18, EcsUi.alpha(c, on ? 0xA0 : 0x40));
        if (!EcsWeaponIcons.draw(g, s, x + 3, y + 3)) EcsUi.chip(g, font, x + 7, y + 7, s.kind(), on && s.ready() > 0);
        if (!on) g.fill(x + 3, y + 3, x + 19, y + 19, 0x90000000);
        EcsUi.text(g, font, s.label() + (on ? "" : " · 已停用"), x + 23, y + 3, w - 26, on ? EcsUi.TEXT : EcsUi.MUTED);
        String ammo = s.kind() == EcsShooterKind.CIWS || s.kind() == EcsShooterKind.RCWS ? "弹 " + s.loaded() : "弹 " + s.ready() + "/" + s.loaded();
        EcsUi.text(g, font, ammo, x + 23, y + 12, w / 2 - 20, s.ready() > 0 ? EcsUi.PHOS : EcsUi.AMBER);
        EcsUi.textRight(g, font, s.cooldown() > 0 ? "冷却" : s.firing() ? "开火" : s.ready() > 0 ? "就绪" : s.loaded() <= 0 ? "需装弹" : "无弹", x + w - 4, y + 12,
                s.firing() ? EcsUi.WARN : s.cooldown() > 0 ? EcsUi.AMBER : s.loaded() <= 0 ? EcsUi.WARN : EcsUi.MUTED);
        double ammoFrac = s.kind() == EcsShooterKind.CIWS ? s.loaded() / 256.0 : s.kind() == EcsShooterKind.RCWS ? s.loaded() / 100.0
                : s.loaded() <= 0 ? 0 : s.ready() / (double) Math.max(1, s.loaded());
        EcsUi.bar(g, x + 4, y + 25, w - 30, 3, ammoFrac, c);
        EcsUi.bar(g, x + 4, y + 30, w - 30, 2, s.health() / 100.0, s.health() >= 80 ? EcsUi.PHOS : s.health() >= 40 ? EcsUi.AMBER : EcsUi.WARN);
        EcsUi.text(g, font, (int) s.minRange() + "–" + EcsUi.range(s.maxRange()), x + 4, y + 35, w - 32, EcsUi.MUTED);
        // pointing compass for guns
        int px = x + w - 13, py = y + 31;
        EcsUi.circle(g, px, py, 8, EcsUi.alpha(c, 0x60));
        if (s.kind() == EcsShooterKind.CIWS || s.kind() == EcsShooterKind.RCWS) {
            double a = Math.toRadians(s.yawDeg() + 90);
            EcsUi.line(g, px, py, px + (int) (Math.cos(a) * 7), py + (int) (Math.sin(a) * 7), s.firing() ? EcsUi.WARN : c);
        } else {
            g.fill(px - 1, py - 1, px + 2, py + 2, c);
        }
    }

    private String weaponName(EcsWeaponStock w) { return Component.translatable(w.translationKey()).getString(); }

    // ------------------------------------------------------------------ antenna page

    private void antennaPage(GuiGraphics g) {
        int x = layout.bodyX(), y = layout.bodyY(), w = layout.bodyW(), h = layout.bodyH() - EcsLayout.KEY_H - 6;
        List<EcsAntennaOption> opts = frame().antennas();
        int best = EcsAntennaPick.best(opts);
        String ack = AntennaDirectoryPacket.resultLabel(bindResult);
        EcsUi.text(g, font, "雷达天线 · " + (bound == null ? "未绑定" : callsign) + "  " + sensorText() + (ack.isEmpty() ? "" : " · " + ack),
                x + 2, y + 1, w - 4, linkFresh() ? EcsUi.PHOS : EcsUi.AMBER);
        boolean preview = w >= 420;
        int pv = preview ? Math.min(h - 14, (int) (w * 0.32)) : 0;
        int lx = x, lw = w - (preview ? pv + 6 : 0), top = y + 13, rowH = 24;
        int rows = Math.max(1, (h - 14) / rowH);
        int count = opts.isEmpty() ? antennas.size() : opts.size();
        antennaScroll = Math.max(0, Math.min(antennaScroll, Math.max(0, count - rows)));
        g.enableScissor(lx, top, lx + lw, y + h);
        try {
            if (count == 0) EcsUi.text(g, font, "附近没有已组装的雷达天线 · 先组装天线并装馈源（不回退全知扫描）", lx + 4, top + 4, lw - 8, EcsUi.AMBER);
            for (int i = 0; i < rows && antennaScroll + i < count; i++) {
                int idx = antennaScroll + i, ry = top + i * rowH;
                if (!opts.isEmpty()) {
                    EcsAntennaOption o = opts.get(idx);
                    boolean sel = o.callsign().equals(callsignInput.getValue());
                    g.fill(lx + 1, ry, lx + lw - 1, ry + rowH - 2, o.bound() ? 0x4030A050 : idx == best ? 0x2A3CFF6A : sel ? 0x3030A050 : 0x18000000);
                    EcsUi.frame(g, lx + 1, ry, lw - 2, rowH - 2, o.bound() || idx == best ? EcsUi.PHOS : sel ? EcsUi.PHOS_DIM : 0xFF14261B);
                    if (idx == best) EcsUi.lamp(g, font, lx + lw - 34, ry + 1, "推荐", EcsUi.PHOS, true);
                    EcsUi.text(g, font, o.callsign() + (o.bound() ? " · 已绑定" : "") + "  " + EcsUi.range(o.rangeM()) + " 格 · "
                            + (o.drive() == 0 ? "360°" : o.drive() == 1 ? "扇扫" : "凝视"), lx + 4, ry + 1, lw - 44, o.bound() ? EcsUi.PHOS : EcsUi.TEXT);
                    String why = EcsAntennaPick.REASONS[Math.max(0, Math.min(EcsAntennaPick.REASONS.length - 1, o.reason()))];
                    EcsUi.text(g, font, String.format(Locale.ROOT, "%.0f 格 · %s · %s · %s", o.distM(), o.sameShip() ? "本舰" : "外部",
                            o.feed() ? "馈源正常" : "缺馈源", why), lx + 4, ry + 12, lw - 60, o.reason() == 0 ? EcsUi.MUTED : EcsUi.AMBER);
                    EcsUi.bar(g, lx + lw - 54, ry + 15, 50, 3, Math.max(0, o.score()) / 820.0, idx == best ? EcsUi.PHOS : EcsUi.PHOS_DIM);
                    String cs = o.callsign();
                    hots.add(new EcsHot(lx + 1, ry, lw - 2, rowH - 2, () -> callsignInput.setValue(cs), null));
                } else {
                    var a = antennas.get(idx);
                    g.fill(lx + 1, ry, lx + lw - 1, ry + rowH - 2, a.mine() ? 0x4030A050 : 0x18000000);
                    EcsUi.text(g, font, a.callsign() + "  ·  " + (a.mine() ? "已绑定" : a.otherExcl() ? "已被独占" : "可选择"), lx + 4, ry + 1, lw - 8, a.mine() ? EcsUi.PHOS : EcsUi.TEXT);
                    EcsUi.text(g, font, String.format(Locale.ROOT, "%.0f 格   %s   %s", a.distM(), a.shipLabel(), a.occupant()), lx + 4, ry + 12, lw - 8, EcsUi.MUTED);
                    String cs = a.callsign();
                    hots.add(new EcsHot(lx + 1, ry, lw - 2, rowH - 2, () -> callsignInput.setValue(cs), null));
                }
            }
        } finally { g.disableScissor(); }
        if (preview) {
            int px = x + w - pv, py = top;
            EcsAntennaOption focus = null;
            for (EcsAntennaOption o : opts) if (o.callsign().equals(callsignInput.getValue())) focus = o;
            if (focus == null && best >= 0) focus = opts.get(best);
            double range = focus == null ? 1000 : Math.max(200, focus.rangeM() * 1.1);
            EcsPpiView v = new EcsPpiView(px, py, pv, range, 0, 0, lastReceivedRadarWorldPos, List.of(), Map.of(), null,
                    false, null, 0, 0, List.of(), List.of(), List.of(), null, System.nanoTime() / 1e9, true);
            g.enableScissor(px, py, px + pv, py + pv);
            try {
                EcsPpi.draw(g, font, v, true);
                if (focus != null) {
                    BlockPos fp = BlockPos.of(focus.key());
                    int ax = v.sx(fp.getX() + .5), ay = v.sy(fp.getZ() + .5);
                    int rr = (int) Math.round(focus.rangeM() * v.scale());
                    EcsUi.circle(g, ax, ay, rr, EcsUi.alpha(EcsUi.PHOS, 0xB0));
                    EcsUi.circle(g, ax, ay, Math.max(1, rr - 1), EcsUi.alpha(EcsUi.PHOS, 0x40));
                    g.fill(ax - 2, ay - 2, ax + 3, ay + 3, EcsUi.PHOS);
                    EcsUi.text(g, font, "覆盖 " + EcsUi.range(focus.rangeM()), px + 3, py + 3, pv - 6, EcsUi.PHOS);
                }
            } finally { g.disableScissor(); }
        }
    }

    // ------------------------------------------------------------------ log page

    private void logPage(GuiGraphics g) {
        int x = layout.bodyX(), y = layout.bodyY(), w = layout.bodyW(), h = layout.bodyH();
        Ecs2Frame f = frame();
        boolean split = w >= 400;
        int lw = split ? w * 55 / 100 : w, sw = split ? w - lw - 6 : w;
        int sx = split ? x + lw + 6 : x, sy = split ? y : y + Math.max(40, h / 2);
        int lh = split ? h : sy - y - 4;
        EcsUi.group(g, font, x, y + 4, lw, lh - 4, "交战日志");
        List<EcsLogEntry> log = new ArrayList<>(f.log());
        Collections.reverse(log);
        int rows = Math.max(1, (lh - 14) / 11);
        logScroll = Math.max(0, Math.min(logScroll, Math.max(0, log.size() - rows)));
        long newest = log.isEmpty() ? 0 : log.get(0).tick();
        g.enableScissor(x + 1, y + 9, x + lw - 1, y + lh - 1);
        try {
            if (log.isEmpty()) EcsUi.text(g, font, "暂无交战记录", x + 6, y + 12, lw - 12, EcsUi.MUTED);
            for (int i = 0; i < rows && logScroll + i < log.size(); i++) {
                EcsLogEntry e = log.get(logScroll + i);
                int ly = y + 10 + i * 11;
                int col = switch (e.code()) {
                    case HIT -> EcsUi.PHOS; case LOST, RECOMMEND, VETO -> EcsUi.AMBER; case MISS, FIRE_FAILED -> EcsUi.WARN;
                    case AUTO_FIRE, CONFIRMED, MANUAL_FIRE, TIMEOUT_FIRE, GUN_ENGAGE -> EcsUi.CYAN; default -> EcsUi.MUTED;
                };
                String kind = e.kind() >= 0 ? EcsShooterKind.fromCode(e.kind()).tag + " " : "";
                String cls = e.cls() >= 0 ? EcsThreatClass.fromCode(e.cls()).tag + " " : "";
                String arg = switch (e.code()) {
                    case DETECT -> " @" + e.arg();
                    case AUTO_FIRE, MANUAL_FIRE, TIMEOUT_FIRE, CONFIRMED -> e.arg() > 1 ? " ×" + e.arg() : "";
                    case MODE -> " → " + MODE_LABELS[Math.max(0, Math.min(3, modeIndex(e.arg())))];
                    case DOCTRINE -> " → " + EcsDoctrine.PRESET_LABELS[Math.max(0, Math.min(3, e.arg()))];
                    default -> "";
                };
                String t = String.format(Locale.ROOT, "%5.1fs ", (e.tick() - newest) / 20.0);
                EcsUi.text(g, font, t + e.code().label + " " + kind + cls + ("----".equals(e.target()) ? "" : e.target()) + arg,
                        x + 5, ly, lw - 10, col);
            }
        } finally { g.disableScissor(); }
        EcsUi.group(g, font, sx, sy + 4, sw, y + h - sy - 4, "命中率 / 耗弹");
        long[] st = f.stats();
        int yy = sy + 10;
        String rate = st.length > 9 && st[9] >= 0 ? st[9] + "%" : "--";
        g.drawString(font, "命中率", sx + 6, yy + 2, EcsUi.MUTED, false);
        g.drawString(font, rate, sx + 46, yy + 2, st.length > 9 && st[9] >= 60 ? EcsUi.PHOS : EcsUi.AMBER, false);
        yy += 12;
        if (st.length >= 9) {
            EcsUi.text(g, font, "垂发 " + st[0] + "  舰空 " + st[1] + "  近防接战 " + st[2] + "  武器站 " + st[3], sx + 6, yy, sw - 12, EcsUi.TEXT);
            yy += 11;
            EcsUi.text(g, font, "命中 " + st[4] + "  近防击毁 " + st[5] + "  未中 " + st[6] + "  丢失待核 " + st[7] + "  他武器先毁 " + st[8], sx + 6, yy, sw - 12, EcsUi.MUTED);
            yy += 11;
            long fired = Math.max(1, st[0] + st[1]);
            EcsUi.bar(g, sx + 6, yy, sw - 12, 3, st[4] / (double) fired, EcsUi.PHOS);
            yy += 7;
        }
        EcsUi.text(g, font, "未发射原因（累计）", sx + 6, yy, sw - 12, EcsUi.MUTED);
        yy += 11;
        int[] tally = f.tally();
        Integer[] order = new Integer[tally.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> Integer.compare(tally[b], tally[a]));
        int max = tally.length == 0 ? 1 : Math.max(1, tally[order[0]]);
        for (int k = 0; k < order.length && k < 6 && yy < y + h - 14; k++) {
            int code = order[k];
            if (tally[code] <= 0 || code == 0) continue;
            EcsUi.text(g, font, EcsRejectReason.fromCode(code).label, sx + 6, yy, 76, EcsUi.TEXT);
            EcsUi.bar(g, sx + 84, yy + 3, Math.max(10, sw - 120), 3, tally[code] / (double) max, EcsUi.AMBER);
            EcsUi.textRight(g, font, Integer.toString(tally[code]), sx + sw - 6, yy, EcsUi.MUTED);
            yy += 11;
        }
        int rx = sx + sw - 58, ry = y + h - 15;
        if (ry > yy - 2) {
            pill(g, rx, ry, 52, "统计清零", false, EcsUi.AMBER);
            hots.add(new EcsHot(rx, ry, 52, 12, () -> sendSimple(Ecs2CommandPacket.RESET_STATS), null));
        }
    }

    private static int modeIndex(int ordinal) {
        for (int i = 0; i < MODES.length; i++) if (MODES[i].ordinal() == ordinal) return i;
        return 0;
    }

    private String fireReason() {
        if (!linkFresh()) return sensorText();
        if (!lastPowered) return "控制台已关机";
        if (lastApsMode == ApsMode.OFF.ordinal()) return "仅观察模式：不发射";
        var t = selectedTrack();
        if (t == null) return "请先在态势图或威胁梯选择一个目标";
        if (age(t) > EcsRadarMemory.FIRE_AGE) return "观测过期，等待雷达重新发现";
        var cls = EcsThreatClass.fromTag(t.type());
        if (cls == EcsThreatClass.SHELL) return "炮弹/火箭交由近防炮";
        if (cls == EcsThreatClass.FRIENDLY) return "友方/非威胁";
        EcsFrameTrack n = notes().get(t.id());
        if (n != null && n.liveMask() != 0) return "已在交战，等待结果";
        if (cls.platform() && readyOf(EcsShooterKind.FLEET_SAM) <= 0) return "没有就绪的舰队防空弹";
        if (!cls.platform() && lastReadyRounds <= 0 && readyOf(EcsShooterKind.VLS) <= 0) return "没有就绪的垂发反导弹";
        return n == null ? "条件就绪 · 点击交战" : reasonText(n);
    }

    // ------------------------------------------------------------------ input

    private boolean inPpi(double x, double y) {
        return page == PAGE_SITUATION && x >= layout.ppiX() && x < layout.ppiX() + layout.ppiSize()
                && y >= layout.ppiY() && y < layout.ppiY() + layout.ppiSize();
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 0) {
            if (inPpi(x, y)) { dragging = true; dragDistance = 0; return true; }
            for (int i = hots.size() - 1; i >= 0; i--) {
                EcsHot h = hots.get(i);
                if (!h.contains(x, y)) continue;
                if (h.drag() != null) { dragHot = h; h.drag().accept(x); return true; }
                if (h.click() != null) { h.click().run(); return true; }
            }
        }
        return super.mouseClicked(x, y, button);
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (dragHot != null && button == 0) { dragHot.drag().accept(x); return true; }
        if (dragging && button == 0) {
            EcsPpiView v = ppiView(layout.ppiX(), layout.ppiY(), layout.ppiSize(), false, doctrine());
            panX -= dx / v.scale(); panZ -= dy / v.scale();
            dragDistance += Math.abs(dx) + Math.abs(dy);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (dragHot != null && button == 0) { dragHot = null; if (edit != null && editDirty) sendDoctrine(edit); return true; }
        boolean was = dragging; dragging = false;
        if (was && button == 0 && dragDistance < 4 && inPpi(x, y)) {
            selected = EcsPpi.pick(ppiView(layout.ppiX(), layout.ppiY(), layout.ppiSize(), false, doctrine()), x, y);
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override public boolean mouseScrolled(double x, double y, double delta) {
        int step = -(int) Math.signum(delta);
        if (inPpi(x, y)) { zoom(delta > 0 ? 0.8 : 1.25); return true; }
        if (layout.bodyContains(x, y, layout.bodyX(), layout.bodyW())) {
            switch (page) {
                case PAGE_DOCTRINE -> doctrineScroll = Math.max(0, doctrineScroll + step * 14);
                case PAGE_WEAPONS -> weaponScroll = Math.max(0, weaponScroll + step);
                case PAGE_ANTENNA -> antennaScroll = Math.max(0, antennaScroll + step);
                case PAGE_LOG -> logScroll = Math.max(0, logScroll + step);
                default -> {
                    if (y < layout.cardsY()) ladderScroll = Math.max(0, ladderScroll + step);
                    else cardScroll = Math.max(0, cardScroll + step);
                }
            }
            return true;
        }
        return super.mouseScrolled(x, y, delta);
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (callsignInput != null && callsignInput.isFocused()) return super.keyPressed(key, scan, mods);
        if (key == 32 && pendingCount() > 0) { sendSimple(Ecs2CommandPacket.CONFIRM_ALL); return true; }       // space
        if (key == 257 || key == 335) { fireSelected(); return true; }                                            // enter
        if (key >= 49 && key <= 53) { changePage(key - 49); return true; }                                        // 1..5
        return super.keyPressed(key, scan, mods);
    }

    @Override public void removed() { WorldMapEngine.INSTANCE.mapOpen = false; com.yourname.radaraddon.client.ShaderPipelineCompat.restoreAfterGui(); super.removed(); }
    @Override protected void renderLabels(GuiGraphics g, int x, int y) {}
    @Override protected void renderBg(GuiGraphics g, float partial, int x, int y) {}
}
