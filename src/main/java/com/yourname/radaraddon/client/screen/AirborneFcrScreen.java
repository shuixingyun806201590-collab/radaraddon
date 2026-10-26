package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.airborne.AirbornePgBoard;
import com.yourname.radaraddon.airborne.AirbornePgMission;
import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.client.AirborneMissionClient;
import com.yourname.radaraddon.client.CrewBusClient;
import com.yourname.radaraddon.client.RadioNetClient;
import com.yourname.radaraddon.client.HeadTrackRenderer;
import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.client.WingmanHudClient;
import com.yourname.radaraddon.client.display.AirbornePpiGeom;
import com.yourname.radaraddon.client.display.PpiFx;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.hmd.AirborneHmdHud;
import com.yourname.radaraddon.client.hmd.HudRadarScope;
import com.yourname.radaraddon.client.hmd.HudStoresBar;
import com.yourname.radaraddon.client.hmd.StoresLoadGlyphs;
import com.yourname.radaraddon.client.hmd.StoresVisuals;
import com.yourname.radaraddon.client.hmd.WsoArScope;
import com.yourname.radaraddon.client.hmd.WsoSmsPainter;
import com.yourname.radaraddon.client.hmd.WsoStrikePainter;
import com.yourname.radaraddon.client.worldmap.WorldMapApi;
import com.yourname.radaraddon.client.worldmap.WorldMapEngine;
import com.yourname.radaraddon.menu.AirborneFcrMenu;
import com.yourname.radaraddon.network.AirborneFcrDataPacket;
import com.yourname.radaraddon.network.AirborneMissionActionPacket;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.CrewHandoffPacket;
import com.yourname.radaraddon.network.FcrWeaponActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RadioNetActionPacket;
import com.yourname.radaraddon.network.RequestEnterLaserPodPacket;
import com.yourname.radaraddon.network.RequestSyncPacket;
import com.yourname.radaraddon.network.SetGpsAimPacket;
import com.yourname.radaraddon.network.SetIffCodePacket;
import com.yourname.radaraddon.network.ToggleHeadTrackPacket;
import com.yourname.radaraddon.network.TogglePowerPacket;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import com.yourname.radaraddon.network.AirborneFcrArmSnap;

/** 武器官座舱：F-15E/DCS WSO 式琥珀 MPD（AR B-scope + SMS + CCRP），不用驾驶员青绿 PPI。 */
public class AirborneFcrScreen extends AbstractContainerScreen<AirborneFcrMenu> {

    public boolean powered = true;
    public boolean headTrackEnabled;
    public boolean paired;
    public boolean hasLinkedLaserPod;
    public boolean eoWso;
    public boolean inBasket;
    public boolean hasGps;
    public long slaveLock;
    public long wsoCue;
    public long gpsShipId;
    public Vec3 gps = Vec3.ZERO;
    public String cueText = "";
    public List<AirborneFcrArmSnap> arms = new ArrayList<>();
    public int selectedArm;
    public List<AirborneRadarTarget> targets = new ArrayList<>();
    public List<Long> cues = new ArrayList<>();
    public List<AirbornePylonSnap> pylons = new ArrayList<>();
    public float desiredAlt;
    public float desiredHdg;
    public float pitchLo;
    public float pitchHi;
    public float tRel;

    private int ppiX, ppiY, ppiSize, ppiH;
    private int smsX, smsY, smsW, smsH;
    private int ccrpX, ccrpY, ccrpW, ccrpH;
    private int armX, armY, armW, armH;
    private int trkX, trkY, trkW, trkH;
    private int stoX, stoY, stoW, stoH;
    private int railY;
    private int selectedTrack = -1;
    private int selectedStore = 0;
    private double rangeMeters = 8000.0;
    private Button hudButton;
    private IffXpdrPanel iff;
    private boolean openingNested;

    private static final int TRK_LH = 11;
    private static final int TRK_LINES = 8;
    private static final int STORE_TILE = 28;
    private static final int STORE_GAP = 4;
    private static final int STORE_ICON = 18;
    private static final int STORE_TAG = 18;
    private final List<AirborneFcrHit> mHits = new ArrayList<>();

    public AirborneFcrScreen(AirborneFcrMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 640;
        this.imageHeight = 380;
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    protected void init() {
        int[] wh = RadarGuiTheme.fitWindow(this.width, this.height, 0.96f, 640, 360);
        this.imageWidth = wh[0];
        this.imageHeight = wh[1];
        super.init();
        relayout();
        WsoStrikePainter.resetFollow();

        int by = this.railY + 8;
        int x = this.leftPos + 8;

        ddi(x, by, 32, 18, "PWR",
                b -> RadarAddonNetwork.INSTANCE.sendToServer(new TogglePowerPacket(menu.getBlockPos(), !powered)),
                () -> powered);
        x += 36;
        ddi(x, by, 32, 18, "HMD", b -> {
            boolean next = !HeadTrackRenderer.isFcrActive(menu.getBlockPos());
            if (next) HeadTrackRenderer.activateFcr(menu.getBlockPos());
            else HeadTrackRenderer.deactivateFcr();
            RadarAddonNetwork.INSTANCE.sendToServer(new ToggleHeadTrackPacket(menu.getBlockPos(), next));
        }, () -> headTrackEnabled);
        x += 36;
        hudButton = ddi(x, by, 36, 18, HeadTrackRenderer.rejLabel(), b -> {
            HeadTrackRenderer.cycleRej();
            b.setMessage(Component.literal(HeadTrackRenderer.rejLabel()));
        }, () -> HeadTrackRenderer.rejLevel != 0);
        x += 40;
        ddi(x, by, 28, 18, "EO", b -> {
            com.yourname.radaraddon.client.LaserPodClientController.armEnterFromGui();
            if (minecraft != null) minecraft.setScreen(null);
            RadarAddonNetwork.INSTANCE.sendToServer(new RequestEnterLaserPodPacket(menu.getBlockPos()));
        }, () -> hasLinkedLaserPod);
        x += 32;
        ddi(x, by, 32, 18, "CUE", b -> designateSelected());
        x += 36;
        ddi(x, by, 36, 18, "H/O", b -> RadarAddonNetwork.INSTANCE.sendToServer(
                new CrewHandoffPacket(menu.getBlockPos(), CrewHandoffPacket.HANDOFF, 0L)));
        x += 40;
        ddi(x, by, 32, 18, "CLR", b -> RadarAddonNetwork.INSTANCE.sendToServer(
                new CrewHandoffPacket(menu.getBlockPos(), CrewHandoffPacket.CLEAR, 0L)));
        x += 36;
        ddi(x, by, 16, 18, "<", b -> cycleArm(-1));
        x += 18;
        ddi(x, by, 32, 18, "ARM", b -> RadarAddonNetwork.INSTANCE.sendToServer(
                new CrewHandoffPacket(menu.getBlockPos(), CrewHandoffPacket.MARK_ARM, 0L)),
                () -> !arms.isEmpty());
        x += 36;
        ddi(x, by, 16, 18, ">", b -> cycleArm(1));
        x += 22;
        ddi(x, by, 36, 18, "FIRE", b -> fireStore());
        x += 40;
        ddi(x, by, 36, 18, "GPS", b -> openMissionMap(),
                () -> hasGps || AirborneMissionClient.fresh(menu.getBlockPos()));
        x += 42;
        ddi(x, by, 40, 18, "RADIO", b -> openRadioCop(),
                () -> RadioNetClient.iff() > 0);
        x += 44;
        addRangeKey(x, by, 2000, "2");
        x += 22;
        addRangeKey(x, by, 4000, "4");
        x += 22;
        addRangeKey(x, by, 8000, "8");
        x += 24;
        if (minecraft != null && minecraft.level != null
                && minecraft.level.getBlockState(menu.getBlockPos()).is(
                com.yourname.radaraddon.RadarAddonMod.DRONE_STATION.get())) {
            int mx = this.leftPos + this.imageWidth - 220;
            int my = this.topPos + 2;
            for (com.yourname.radaraddon.wingman.WingmanMode m : com.yourname.radaraddon.wingman.WingmanMode.values()) {
                final com.yourname.radaraddon.wingman.WingmanMode mode = m;
                ddi(mx, my, 40, 14, m.labelZh(),
                        b -> RadarAddonNetwork.INSTANCE.sendToServer(
                                new com.yourname.radaraddon.network.DroneStationActionPacket(
                                        menu.getBlockPos(),
                                        com.yourname.radaraddon.network.DroneStationActionPacket.Action.MODE,
                                        mode.ordinal())),
                        () -> cueText != null && cueText.startsWith(mode.labelZh()));
                mx += 42;
            }
            int wx = this.leftPos + this.imageWidth - 220;
            int wy = this.topPos + 18;
            ddi(wx, wy, 48, 14, "确认开火",
                    b -> RadarAddonNetwork.INSTANCE.sendToServer(
                            new com.yourname.radaraddon.network.DroneStationActionPacket(
                                    menu.getBlockPos(),
                                    com.yourname.radaraddon.network.DroneStationActionPacket.Action.CONFIRM_FIRE)),
                    () -> com.yourname.radaraddon.client.WingmanHudClient.fireAsk
                            || (cueText != null && cueText.contains("待确认")));
            ddi(wx + 52, wy, 36, 14, "齐射",
                    b -> RadarAddonNetwork.INSTANCE.sendToServer(
                            new com.yourname.radaraddon.network.DroneStationActionPacket(
                                    menu.getBlockPos(),
                                    com.yourname.radaraddon.network.DroneStationActionPacket.Action.SALVO)));
            ddi(wx + 92, wy, 48, 14, "俯视",
                    b -> RadarAddonNetwork.INSTANCE.sendToServer(
                            new com.yourname.radaraddon.network.DroneStationActionPacket(
                                    menu.getBlockPos(),
                                    com.yourname.radaraddon.network.DroneStationActionPacket.Action.TACTICAL)));
        }
        this.iff = new IffXpdrPanel().create(this.font, this::commitIff);
        this.addRenderableWidget(this.iff.box);
        this.addRenderableWidget(this.iff.setBtn);
        this.addRenderableWidget(this.iff.clrBtn);

        RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos()));
        RadarAddonNetwork.sendToServer(RadioNetActionPacket.open(menu.getBlockPos()));
    }

    @Override
    public void removed() {
        WorldMapEngine.INSTANCE.mapOpen = false;
        WsoStrikePainter.resetFollow();
        RenderSystem.disableScissor();
        WorldMapApi.restoreGuiAfterBlit();
        com.yourname.radaraddon.client.ShaderPipelineCompat.restoreAfterGui();
        if (openingNested) {
            openingNested = false;
            return;
        }
        super.removed();
    }

    private Button ddi(int x, int y, int w, int h, String lab, Button.OnPress onPress) {
        return ddi(x, y, w, h, lab, onPress, null);
    }

    private Button ddi(int x, int y, int w, int h, String lab, Button.OnPress onPress,
                       java.util.function.BooleanSupplier on) {
        Button b = on != null
                ? new WsoTheme.OsbKey(x, y, w, h, Component.literal(lab), onPress, on)
                : new WsoTheme.OsbKey(x, y, w, h, Component.literal(lab), onPress);
        this.addRenderableWidget(b);
        return b;
    }

    private void addRangeKey(int x, int y, double meters, String lab) {
        this.addRenderableWidget(new WsoTheme.OsbKey(x, y, 20, 18, Component.literal(lab),
                btn -> {
                    rangeMeters = meters;
                    SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(menu.getBlockPos());
                    if (feed != null) feed.displayRange = meters;
                },
                () -> Math.abs(rangeMeters - meters) < 50));
    }

    private void relayout() {
        int pad = 8;
        int titleH = 16;
        int railH = 36;
        int innerX = this.leftPos + pad;
        int innerY = this.topPos + titleH + 2;
        int innerW = this.imageWidth - pad * 2;
        int innerH = this.imageHeight - titleH - railH - 4;
        this.railY = this.topPos + this.imageHeight - railH;
        this.stoW = innerW;
        int cellH = STORE_TILE + STORE_TAG;
        int cols = Math.max(1, (innerW - 8) / (STORE_TILE + STORE_GAP));
        int n = Math.max(1, StoresVisuals.group(pylons).size());
        int rows = Math.min(2, Math.max(1, (n + cols - 1) / cols));
        this.stoH = rows * (cellH + STORE_GAP) + 10;
        this.ppiX = innerX;
        this.ppiY = innerY + 12;
        this.ppiH = Math.max(140, innerH - this.stoH - 18);
        this.ppiSize = Mth.clamp((int) (innerW * 0.40) - 4, 150, 280);
        int rightX = this.ppiX + this.ppiSize + 6;
        int rightW = Math.max(200, this.leftPos + this.imageWidth - pad - rightX);
        int colW = Math.max(118, (rightW - 6) / 2);
        this.smsX = rightX;
        this.smsY = this.ppiY;
        this.smsW = colW;
        this.smsH = Math.min(56, Math.max(48, this.ppiH / 5));
        this.armX = this.smsX + this.smsW + 6;
        this.armY = this.smsY;
        this.armW = Math.max(80, rightW - this.smsW - 6);
        this.armH = this.smsH;
        this.ccrpX = rightX;
        this.ccrpY = this.smsY + this.smsH + 4;
        this.ccrpW = rightW;
        int iffGap = IffXpdrPanel.H + 4;
        int remain = Math.max(72, this.ppiY + this.ppiH - this.ccrpY);
        int trkMin = 24;
        this.ccrpH = Math.max(80, remain - iffGap - trkMin);
        this.trkX = rightX;
        this.trkY = this.ccrpY + this.ccrpH + 4 + IffXpdrPanel.H + 4;
        this.trkW = rightW;
        this.stoX = innerX;
        this.stoY = innerY + innerH - this.stoH;
        this.stoW = innerW;
        this.trkH = Math.max(36, this.ppiY + this.ppiH - this.trkY);
    }

    public void accept(AirborneFcrDataPacket pkt) {
        powered = pkt.powered;
        headTrackEnabled = pkt.headTrackEnabled;
        paired = pkt.paired;
        hasLinkedLaserPod = pkt.linkedEo;
        eoWso = pkt.eoWso;
        inBasket = pkt.inBasket;
        hasGps = pkt.hasGps;
        slaveLock = pkt.slaveLock;
        wsoCue = pkt.wsoCue;
        gpsShipId = pkt.gpsShipId;
        gps = pkt.gps != null ? pkt.gps : Vec3.ZERO;
        cueText = pkt.cueText != null ? pkt.cueText : "";
        arms = new ArrayList<>(pkt.arms != null ? pkt.arms : List.of());
        selectedArm = pkt.selectedArm;
        targets = new ArrayList<>(pkt.targets != null ? pkt.targets : List.of());
        cues = new ArrayList<>(pkt.cues != null ? pkt.cues : List.of());
        pylons = new ArrayList<>(pkt.pylons != null ? pkt.pylons : List.of());
        desiredAlt = pkt.desiredAlt;
        desiredHdg = pkt.desiredHdg;
        pitchLo = pkt.pitchLo;
        pitchHi = pkt.pitchHi;
        tRel = pkt.tRel;
        if (!pkt.headTrackEnabled) {
            HeadTrackRenderer.deactivateFcrIfMatches(pkt.pos);
        }
        if (selectedStore >= pylons.size()) selectedStore = 0;
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(menu.getBlockPos());
        if (feed != null) feed.displayRange = rangeMeters;
    }

    @Override
    protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        RenderSystem.disableScissor();
        WorldMapApi.restoreGuiAfterBlit();
        hydrateFromCache();
        relayout();
        layoutIffWidgets();
        pullIffFromBe();
        this.renderBackground(g);
        WsoTheme.drawFrame(g, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);
        WsoTheme.drawOsbRail(g, this.leftPos + 1, this.railY, this.imageWidth - 2,
                this.topPos + this.imageHeight - this.railY - 1);

        g.drawString(this.font, "WSO  SMS/AR  " + (paired ? "SLV" : "NO RADAR"),
                this.leftPos + 8, this.topPos + 4, WsoTheme.AMBER, false);
        if (iff != null) iff.draw(g, this.font, currentIffCode());
        drawLamps(g);

        if (!powered) {
            WsoTheme.drawStandby(g, this.font, this.leftPos + 4, this.topPos + 17,
                    this.imageWidth - 8, this.railY - this.topPos - 18, "MASTER ARM SAFE");
            super.render(g, mx, my, pt);
            RenderSystem.disableScissor();
            WorldMapApi.restoreGuiAfterBlit();
            syncHudLabel();
            return;
        }

        drawPpi(g);
        drawSms(g, mx, my);
        if (selectedHeavySam() != null) drawHeavySam(g);
        else drawMission(g, mx, my);
        drawArmPanel(g, mx, my);
        drawTracks(g, mx, my);
        drawStores(g, mx, my);

        super.render(g, mx, my, pt);
        RenderSystem.disableScissor();
        WorldMapApi.restoreGuiAfterBlit();
        syncHudLabel();
        renderHoverTips(g, mx, my);
    }

    private void hydrateFromCache() {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(menu.getBlockPos());
        if (feed == null || !targets.isEmpty() || !pylons.isEmpty()) return;
        powered = feed.powered;
        headTrackEnabled = feed.headTrackEnabled;
        hasLinkedLaserPod = feed.hasLinkedLaserPod;
        slaveLock = feed.primaryLockedId;
        targets = new ArrayList<>(feed.targets != null ? feed.targets : List.of());
        cues = new ArrayList<>(feed.candidates != null ? feed.candidates : List.of());
        pylons = new ArrayList<>(feed.pylons != null ? feed.pylons : List.of());
        if (feed.displayRange > 1) rangeMeters = feed.displayRange;
    }

    private void syncHudLabel() {
        if (hudButton != null) {
            hudButton.setMessage(Component.literal(HeadTrackRenderer.rejLabel()));
        }
    }

    private void drawLamps(GuiGraphics g) {
        int x = this.leftPos + this.imageWidth - 220;
        int y = this.topPos + 3;
        lamp(g, x, y, "PAIR", paired, WsoTheme.AMBER);
        lamp(g, x + 42, y, "HMD", headTrackEnabled, WsoTheme.AMBER);
        lamp(g, x + 84, y, "EO", hasLinkedLaserPod, eoWso ? WsoTheme.AMBER : WsoTheme.TEXT);
        boolean bsktBlink = inBasket && ((System.currentTimeMillis() / 280) % 2 == 0);
        lamp(g, x + 122, y, "BSKT", bsktBlink || inBasket, inBasket ? WsoTheme.AMBER : WsoTheme.MUTED);
        lamp(g, x + 166, y, "GPS", hasGps, WsoTheme.AMBER);
        AirbornePgMission live = AirborneMissionClient.primaryLive();
        boolean pgOn = live != null && live.status == AirbornePgMission.ACTIVE;
        lamp(g, x - 42, y, "PG", pgOn, live != null && live.autoDrop
                ? WsoTheme.AMBER : WsoTheme.TEXT);
    }

    private void lamp(GuiGraphics g, int x, int y, String lab, boolean on, int col) {
        WsoTheme.lamp(g, this.font, x, y, lab, on, col);
    }

    private void drawPpi(GuiGraphics g) {
        WsoTheme.drawSection(g, this.font,
                String.format("AR  AZ\u00B1%d  %.0f km", WsoArScope.AZ_HALF, rangeMeters / 1000.0),
                ppiX - 2, ppiY - 12, ppiSize + 4);
        WsoTheme.drawMpd(g, this.font, ppiX, ppiY, ppiSize, ppiH, "");
        Minecraft mc = Minecraft.getInstance();
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(menu.getBlockPos());
        if (feed != null) feed.displayRange = rangeMeters;
        float ownHdg = wingmanPpiHdg(mc);
        Vec3 origin = ppiOrigin(mc, feed);
        long selId = selectedTrack >= 0 && selectedTrack < targets.size()
                ? targets.get(selectedTrack).shipId() : 0L;
        WsoArScope.paintGui(g, this.font, ppiX + 2, ppiY + 2, ppiSize - 4, ppiH - 4,
                targets, cues, slaveLock, wsoCue, selId,
                origin, ownHdg, rangeMeters, paired, hasGps, gps);
        AirbornePylonSnap fleet = selectedPylonSnap();
        if (fleet != null && com.yourname.radaraddon.fleet.FleetRackKinds.isFleet(fleet.kind())) {
            // B-scope range lines for the selected fleet round's own max / minimum safe range (FCR-W1); same grid as paintGui.
            int gx = ppiX + 2 + 22, gy = ppiY + 2 + 16;
            int gw = Math.max(24, ppiSize - 4 - 28), gh = Math.max(24, ppiH - 4 - 28);
            rangeLine(g, gx, gy, gw, gh, com.yourname.radaraddon.fleet.FleetRackKinds.maxRange(fleet.kind()),
                    WsoTheme.AMBER, com.yourname.radaraddon.fleet.FleetRackKinds.tag(fleet.kind()));
            rangeLine(g, gx, gy, gw, gh, com.yourname.radaraddon.fleet.FleetRackKinds.minRange(fleet.kind()),
                    WsoTheme.MUTED, "MIN");
        }
    }

    private void rangeLine(GuiGraphics g, int gx, int gy, int gw, int gh, double range, int col, String lab) {
        if (!(range > 0) || range >= rangeMeters) return;
        int y = gy + gh - (int) Math.round(range / rangeMeters * gh);
        for (int x = gx; x < gx + gw; x += 4) g.fill(x, y, Math.min(gx + gw, x + 2), y + 1, col);
        if (lab != null) g.drawString(this.font, lab, gx + gw - this.font.width(lab) - 1, y - 9, col, false);
    }

    @org.jetbrains.annotations.Nullable
    private AirbornePylonSnap selectedPylonSnap() {
        if (pylons.isEmpty() || selectedStore < 0 || selectedStore >= pylons.size()) return null;
        return pylons.get(selectedStore);
    }

    @org.jetbrains.annotations.Nullable
    private AirbornePylonSnap selectedHeavySam() {
        AirbornePylonSnap p = selectedPylonSnap();
        return p != null && com.yourname.radaraddon.fleet.FleetRackKinds.isHeavyNavalSam(p.kind()) ? p : null;
    }

    /** Heavy ship-to-air (SM-6) panel in the strike slot while that round is selected (FCR-W1). */
    private void drawHeavySam(GuiGraphics g) {
        mHits.clear();
        AirbornePylonSnap p = selectedHeavySam();
        if (p == null) return;
        String tag = com.yourname.radaraddon.fleet.FleetRackKinds.tag(p.kind());
        WsoTheme.drawSection(g, this.font, "SAM  " + (tag != null ? tag : ""), ccrpX, ccrpY - 12, ccrpW);
        WsoTheme.drawMpd(g, this.font, ccrpX, ccrpY, ccrpW, ccrpH, "");
        long tid = slaveLock != 0L ? slaveLock
                : selectedTrack >= 0 && selectedTrack < targets.size() ? targets.get(selectedTrack).shipId() : 0L;
        double range = Double.NaN;
        for (AirborneRadarTarget t : targets) {
            if (t != null && t.shipId() == tid && tid != 0L) range = t.distance();
        }
        HeavySamPanel.draw(g, this.font, ccrpX + 6, ccrpY + 6, ccrpW - 12, ccrpH - 10,
                com.yourname.radaraddon.fleet.HeavySamReadout.of(p.kind(), p.cells(), range, slaveLock != 0L),
                p.cells(), WsoTheme.TEXT, WsoTheme.AMBER, WsoTheme.MUTED, 0xFFFFC44A, 0xFF3CFF6A);
    }

    private void drawSms(GuiGraphics g, int mx, int my) {
        WsoTheme.drawSection(g, this.font, "SMS", smsX, smsY - 12, smsW);
        WsoTheme.drawMpd(g, this.font, smsX, smsY, smsW, smsH, "");
        WsoSmsPainter.paintGui(g, this.font, smsX + 2, smsY + 2, smsW - 4, smsH - 4,
                pylons, selectedStore, mx, my);
    }

    private Vec3 ppiOrigin(Minecraft mc, SensorFeedCache.AirborneFeed feed) {
        var wm = wingmanEntity(mc);
        if (wm != null) return wm.position();
        if (feed != null && feed.radarPos != null && feed.radarPos.lengthSqr() > 1) return feed.radarPos;
        return AirborneHmdHud.radarWorldPos(mc.level, menu.getBlockPos());
    }

    private float wingmanPpiHdg(Minecraft mc) {
        var wm = wingmanEntity(mc);
        if (wm != null) return PpiFx.playerYawToPpiHeading(wm.getYRot());
        if (Math.abs(this.desiredHdg) > 0.01f) return this.desiredHdg;
        return AirbornePpiGeom.ownHeadingDeg(mc.level, menu.getBlockPos());
    }

    private com.yourname.radaraddon.wingman.LoyalWingmanEntity wingmanEntity(Minecraft mc) {
        if (mc == null || mc.level == null || WingmanHudClient.selectedEntityId == 0) return null;
        if (menu == null || !menu.getBlockPos().equals(WingmanHudClient.station)) return null;
        var e = mc.level.getEntity(WingmanHudClient.selectedEntityId);
        if (e instanceof com.yourname.radaraddon.wingman.LoyalWingmanEntity wm && wm.isAlive()) return wm;
        return null;
    }

    private void drawMission(GuiGraphics g, int mx, int my) {
        mHits.clear();
        WsoTheme.drawSection(g, this.font, "STRIKE  A/G", ccrpX, ccrpY - 12, ccrpW);
        WsoTheme.drawMpd(g, this.font, ccrpX, ccrpY, ccrpW, ccrpH, "");
        int bx = ccrpX + 4;
        int by = ccrpY + 4;
        missionBtn(g, mx, my, bx, by, 28, "+PG", "new");
        missionBtn(g, mx, my, bx + 30, by, 28, "GPS", "gps");
        missionBtn(g, mx, my, bx + 60, by, 28, "RUN", "run");
        missionBtn(g, mx, my, bx + 90, by, 28, "PAU", "pau");
        missionBtn(g, mx, my, bx + 120, by, 24, "DEL", "del");
        AirbornePgMission sel = AirborneMissionClient.selected();
        String autoLab = sel != null && sel.autoDrop ? "AUTO" : "SEMI";
        missionBtn(g, mx, my, bx + 146, by, 32, autoLab, "auto");

        int bodyY = ccrpY + 22;
        int bodyH = Math.max(48, ccrpH - 26);
        WsoStrikePainter.paint(g, this.font, Minecraft.getInstance(), ccrpX, bodyY, ccrpW, bodyH, mx, my,
                tRel, desiredAlt, desiredHdg, paired, inBasket, slaveLock, row -> {
                    mHits.add(new AirborneFcrHit("row", row.x0(), row.y0(), row.x1(), row.y1(), row.id()));
                });
    }

    private void missionBtn(GuiGraphics g, int mx, int my, int x, int y, int w, String lab, String id) {
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + 16;
        g.fill(x, y, x + w, y + 16, hover ? 0x55E8A830 : 0xFF14100C);
        RadarGuiTheme.drawBorder(g, x, y, w, 16, hover ? WsoTheme.AMBER : WsoTheme.MUTED);
        g.drawString(this.font, lab, x + Math.max(1, (w - font.width(lab)) / 2), y + 4,
                WsoTheme.TEXT, false);
        mHits.add(new AirborneFcrHit(id, x, y, x + w, y + 16, (byte) 0));
    }

    private void openMissionMap() {
        if (minecraft == null) return;
        if (AirborneMissionClient.selected() == null) {
            sendMission(AirbornePgBoard.NEW_PG);
        }
        openingNested = true;
        WorldMapApi.openMissionGps(this, menu.getBlockPos());
    }

    public void markOpeningNested() {
        this.openingNested = true;
    }

    private void openRadioCop() {
        if (minecraft == null) return;
        openingNested = true;
        RadarAddonNetwork.sendToServer(RadioNetActionPacket.gui(menu.getBlockPos()));
    }

    private void sendMission(byte op) {
        byte mid = AirborneMissionClient.selectedId;
        RadarAddonNetwork.INSTANCE.sendToServer(
                AirborneMissionActionPacket.op(menu.getBlockPos(), op, mid));
    }

    private void sendMissionSelect(byte id) {
        RadarAddonNetwork.INSTANCE.sendToServer(
                AirborneMissionActionPacket.op(menu.getBlockPos(), AirbornePgBoard.SELECT, id));
    }

    private void addTrackToMission(long shipId) {
        if (shipId == 0L) return;
        RadarAddonNetwork.INSTANCE.sendToServer(
                AirborneMissionActionPacket.ship(menu.getBlockPos(), AirborneMissionClient.selectedId, null, shipId));
    }

    private void drawArmPanel(GuiGraphics g, int mx, int my) {
        WsoTheme.drawSection(g, this.font, "TEWS  " + arms.size(), armX, armY - 12, armW);
        WsoTheme.drawMpd(g, this.font, armX, armY, armW, armH, "");
        int polar = Math.min(armH - 8, Math.max(36, armW / 3));
        int pcx = armX + 8 + polar / 2;
        int pcy = armY + 6 + polar / 2;
        int pr = polar / 2 - 4;
        g.fill(armX + 6, armY + 4, armX + 6 + polar, armY + 4 + polar, 0xFF100C08);
        RadarGuiTheme.drawBorder(g, armX + 6, armY + 4, polar, polar, 0x55E8A830);
        g.fill(pcx, pcy - pr, pcx + 1, pcy + pr, 0x33E8A830);
        g.fill(pcx - pr, pcy, pcx + pr, pcy + 1, 0x33E8A830);
        RadarGuiTheme.drawOwnship(g, pcx, pcy, WsoTheme.AMBER);
        for (int i = 0; i < arms.size(); i++) {
            AirborneFcrArmSnap a = arms.get(i);
            double rad = Math.toRadians(a.bearing());
            float t = Mth.clamp(a.dist() / 8000f, 0.08f, 1f);
            int px = pcx + (int) (Math.sin(rad) * pr * t);
            int py = pcy - (int) (Math.cos(rad) * pr * t);
            int col = i == selectedArm ? WsoTheme.AMBER : WsoTheme.TEXT;
            g.fill(px - 1, py - 1, px + 2, py + 2, col);
        }
        int lx = armX + polar + 12;
        int ly = armY + 6;
        if (arms.isEmpty()) {
            g.drawString(this.font, "NO EMIT", lx, ly, WsoTheme.MUTED, false);
            return;
        }
        for (int i = 0; i < Math.min(6, arms.size()); i++) {
            AirborneFcrArmSnap a = arms.get(i);
            String k = switch (a.kind()) {
                case 0 -> "SRCH";
                case 1 -> "TRK";
                default -> "AIR";
            };
            String line = String.format("%s%s %+05.0f  %.0f", i == selectedArm ? ">" : " ", k, a.bearing(), a.dist());
            int rowY = ly + i * 12;
            boolean hover = mx >= lx && mx < armX + armW - 4 && my >= rowY && my < rowY + 12;
            if (hover) g.fill(lx - 2, rowY - 1, armX + armW - 4, rowY + 11, WsoTheme.ROW_HOVER);
            if (i == selectedArm) g.fill(lx - 2, rowY - 1, armX + armW - 4, rowY + 11, WsoTheme.ROW_SEL);
            g.drawString(this.font, line, lx, rowY, i == selectedArm
                    ? WsoTheme.AMBER : WsoTheme.TEXT, false);
        }
    }

    private void drawTracks(GuiGraphics g, int mx, int my) {
        WsoTheme.drawSection(g, this.font, "DDI  " + targets.size(), trkX, trkY - 12, trkW);
        WsoTheme.drawMpd(g, this.font, trkX, trkY, trkW, trkH, "");
        g.drawString(this.font, "  ID        Rkm   CUE", trkX + 6, trkY + 4, WsoTheme.MUTED, false);
        if (targets.isEmpty()) {
            g.drawString(this.font, paired ? "NO CONTACTS" : "WAITING PILOT RADAR",
                    trkX + 6, trkY + 18, WsoTheme.MUTED, false);
            return;
        }
        int rows = Math.min(TRK_LINES, (trkH - 18) / TRK_LH);
        for (int i = 0; i < Math.min(rows, targets.size()); i++) {
            var t = targets.get(i);
            int y = trkY + 16 + i * TRK_LH;
            boolean hover = mx >= trkX + 4 && mx < trkX + trkW - 4 && my >= y && my < y + TRK_LH;
            boolean sel = i == selectedTrack;
            if (hover) g.fill(trkX + 4, y, trkX + trkW - 4, y + TRK_LH, WsoTheme.ROW_HOVER);
            if (sel) g.fill(trkX + 4, y, trkX + trkW - 4, y + TRK_LH, WsoTheme.ROW_SEL);
            boolean lock = t.shipId() == slaveLock;
            boolean cue = t.shipId() == wsoCue || cues.contains(t.shipId());
            int col = t.iffFriend() ? WsoTheme.FRIEND
                    : (lock ? WsoTheme.AMBER : (cue ? 0xFFFFC44A : WsoTheme.TEXT));
            String mark = lock ? "L" : (cue ? "W" : (sel ? ">" : " "));
            String line = String.format("%s #%-6d  %4.1f  %s", mark, t.shipId(), t.distance() / 1000.0,
                    t.iffFriend() ? "FND" : (t.jammed() ? "JAM" : "   "));
            g.drawString(this.font, line, trkX + 6, y + 1, col, false);
        }
        g.drawString(this.font, "WSO " + (wsoCue == 0 ? "--" : "#" + wsoCue),
                trkX + 6, trkY + trkH - 12, WsoTheme.AMBER, false);
    }

    private void drawStores(GuiGraphics g, int mx, int my) {
        WsoTheme.drawSection(g, this.font, "STORES", stoX, stoY - 12, 64);
        List<StoresVisuals.Group> groups = StoresVisuals.group(pylons);
        if (groups.isEmpty()) {
            g.drawString(this.font, "NO RACKS", stoX + 70, stoY + 8, WsoTheme.MUTED, false);
            return;
        }
        int cellH = STORE_TILE + STORE_TAG;
        int cols = Math.max(1, (stoW - 8) / (STORE_TILE + STORE_GAP));
        if (selectedStore >= pylons.size()) selectedStore = 0;
        int giSel = StoresVisuals.groupIndexOf(groups, selectedStore);
        for (int i = 0; i < groups.size(); i++) {
            StoresVisuals.Group gp = groups.get(i);
            int col = i % cols;
            int row = i / cols;
            int x = stoX + 4 + col * (STORE_TILE + STORE_GAP);
            int y = stoY + 4 + row * (cellH + STORE_GAP);
            boolean hover = mx >= x && mx < x + STORE_TILE && my >= y && my < y + cellH;
            boolean sel = i == giSel;
            int fill = !gp.loaded() ? 0xFF14110E
                    : (sel ? 0xAA8A6020 : (hover ? 0x55E8A830 : 0xFF14100C));
            g.fill(x, y, x + STORE_TILE, y + cellH, fill);
            RadarGuiTheme.drawBorder(g, x, y, STORE_TILE, cellH,
                    sel ? WsoTheme.AMBER : WsoTheme.AMBER_DIM);
            int colTxt = gp.loaded() ? (sel ? 0xFF120E0A : WsoTheme.TEXT) : WsoTheme.MUTED;
            int ix = x + (STORE_TILE - STORE_ICON) / 2;
            StoresVisuals.blitIcon(g, gp.kind(), ix, y + 2, STORE_ICON, !gp.loaded());
            if (gp.ammo() > 1) {
                String cnt = "x" + gp.ammo();
                g.drawString(this.font, cnt, x + STORE_TILE - font.width(cnt) - 1, y + 1, colTxt, false);
            }
            AirbornePylonSnap sample = pylons.get(gp.selectIndex());
            String tag = sample.hudTag();
            if (tag.length() > 5) tag = tag.substring(0, 5);
            g.drawString(this.font, tag, x + Math.max(1, (STORE_TILE - font.width(tag)) / 2),
                    y + STORE_ICON + 3, colTxt, false);
            StoresLoadGlyphs.draw(g, this.font, x + 1, y + STORE_ICON + 11, STORE_TILE - 2, 10, gp.kind(),
                    gp.armingPct(), gp.ready(), gp.tubes(), gp.fuelPct(), gp.fuelTgt(), 1f, false);
        }
        StoresVisuals.Group cur = groups.get(giSel);
        g.drawString(this.font, StoresVisuals.caption(cur), stoX + 70, stoY - 12,
                cur.loaded() ? WsoTheme.TEXT : WsoTheme.MUTED, false);
        if (cur.kind() == 10 || cur.kind() == 11 || cur.kind() == 12) {
            g.drawString(this.font, "[FUEL]", stoX + stoW - 48, stoY - 12, WsoTheme.AMBER, false);
        }
    }

    private void renderHoverTips(GuiGraphics g, int mx, int my) {
        if (hudButton != null && hudButton.isHoveredOrFocused()) {
            g.renderTooltip(this.font, Component.literal("面罩显示 NORM / REJ1 / REJ2"), mx, my);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (iff != null && iff.clickDigits(this, mx, my)) return true;
        if (RadarFieldFocus.click(this, mx, my, button, iff != null ? iff.box : null)) {
            return true;
        }
        if (powered) {
            if (button == 0) {
                for (AirborneFcrHit hit : mHits) {
                    if (!hit.contains((int) mx, (int) my)) continue;
                    switch (hit.id()) {
                        case "new" -> sendMission(AirbornePgBoard.NEW_PG);
                        case "gps" -> openMissionMap();
                        case "run" -> sendMission(AirbornePgBoard.START);
                        case "pau" -> sendMission(AirbornePgBoard.PAUSE);
                        case "del" -> sendMission(AirbornePgBoard.DELETE);
                        case "auto" -> sendMission(AirbornePgBoard.TOGGLE_AUTO);
                        case "row" -> sendMissionSelect(hit.extra());
                        default -> {
                        }
                    }
                    return true;
                }
            }
            if (WsoStrikePainter.beginPan((int) mx, (int) my)) return true;
            if (button == 0 || button == 1) {
            if (hitPpi(mx, my)) {
                long id = pickPpiShip(mx, my);
                if (id != 0L) {
                    selectedTrack = indexOf(id);
                    if (button == 1) {
                        addTrackToMission(id);
                    } else {
                        RadarAddonNetwork.INSTANCE.sendToServer(
                                new CrewHandoffPacket(menu.getBlockPos(), CrewHandoffPacket.CUE, id));
                    }
                    return true;
                }
            }
            if (button == 0) {
                int tr = hitTrack((int) mx, (int) my);
                if (tr >= 0) {
                    selectedTrack = tr;
                    long id = targets.get(tr).shipId();
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new CrewHandoffPacket(menu.getBlockPos(), CrewHandoffPacket.CUE, id));
                    return true;
                }
                if (mx >= stoX + stoW - 52 && mx <= stoX + stoW && my >= stoY - 14 && my <= stoY) {
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new FcrWeaponActionPacket(menu.getBlockPos(), net.minecraft.core.BlockPos.ZERO, 2));
                    return true;
                }
                int ar = hitArm((int) mx, (int) my);
                if (ar >= 0) {
                    selectArm(ar);
                    return true;
                }
                int st = hitStore((int) mx, (int) my);
                if (st >= 0) {
                    selectedStore = st;
                    HudStoresBar.select(st);
                    return true;
                }
            } else {
                int tr = hitTrack((int) mx, (int) my);
                if (tr >= 0) {
                    selectedTrack = tr;
                    addTrackToMission(targets.get(tr).shipId());
                    return true;
                }
            }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (WsoStrikePainter.dragPan((int) mx, (int) my)) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (WsoStrikePainter.endPan()) return true;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (WsoStrikePainter.zoom((int) mx, (int) my, delta)) return true;
        if (mx >= armX && mx < armX + armW && my >= armY && my < armY + armH) {
            cycleArm(delta > 0 ? -1 : 1);
            return true;
        }
        if (mx >= ppiX && mx < ppiX + ppiSize && my >= ppiY && my < ppiY + ppiH) {
            if (delta > 0) {
                rangeMeters = rangeMeters >= 7000 ? 4000 : (rangeMeters >= 3000 ? 2000 : 8000);
            } else {
                rangeMeters = rangeMeters < 3000 ? 4000 : (rangeMeters < 7000 ? 8000 : 2000);
            }
            SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(menu.getBlockPos());
            if (feed != null) feed.displayRange = rangeMeters;
            return true;
        }
        if (!pylons.isEmpty() && mx >= stoX && mx < stoX + stoW && my >= stoY && my < stoY + stoH) {
            HudStoresBar.cycle(delta > 0 ? -1 : 1, pylons);
            selectedStore = HudStoresBar.selectedIndex();
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    private boolean hitPpi(double mx, double my) {
        return WsoArScope.contains((int) mx, (int) my, ppiX, ppiY, ppiSize, ppiH);
    }

    private int hitTrack(int mx, int my) {
        if (targets.isEmpty()) return -1;
        int rows = Math.min(TRK_LINES, (trkH - 18) / TRK_LH);
        for (int i = 0; i < Math.min(rows, targets.size()); i++) {
            int y = trkY + 16 + i * TRK_LH;
            if (mx >= trkX + 4 && mx < trkX + trkW - 4 && my >= y && my < y + TRK_LH) return i;
        }
        return -1;
    }

    private int hitArm(int mx, int my) {
        if (arms.isEmpty()) return -1;
        int polar = Math.min(armH - 8, Math.max(36, armW / 3));
        int lx = armX + polar + 12;
        int ly = armY + 6;
        for (int i = 0; i < Math.min(6, arms.size()); i++) {
            int rowY = ly + i * 12;
            if (mx >= lx && mx < armX + armW - 4 && my >= rowY && my < rowY + 12) return i;
        }
        return -1;
    }

    private int hitStore(int mx, int my) {
        int sms = WsoSmsPainter.hitStore(mx, my, smsX + 2, smsY + 2, smsW - 4, smsH - 4,
                pylons, selectedStore);
        if (sms >= 0) return sms;
        List<StoresVisuals.Group> groups = StoresVisuals.group(pylons);
        if (groups.isEmpty()) return -1;
        int cellH = STORE_TILE + STORE_TAG;
        int cols = Math.max(1, (stoW - 8) / (STORE_TILE + STORE_GAP));
        for (int i = 0; i < groups.size(); i++) {
            int col = i % cols;
            int row = i / cols;
            int x = stoX + 4 + col * (STORE_TILE + STORE_GAP);
            int y = stoY + 4 + row * (cellH + STORE_GAP);
            if (mx >= x && mx < x + STORE_TILE && my >= y && my < y + cellH) {
                return groups.get(i).selectIndex();
            }
        }
        return -1;
    }

    private int indexOf(long id) {
        for (int i = 0; i < targets.size(); i++) {
            if (targets.get(i).shipId() == id) return i;
        }
        return -1;
    }

    private long pickPpiShip(double mx, double my) {
        Minecraft mc = Minecraft.getInstance();
        float ownHdg = wingmanPpiHdg(mc);
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(menu.getBlockPos());
        Vec3 origin = ppiOrigin(mc, feed);
        double useRange = feed != null ? AirbornePpiGeom.rangeMeters(feed) : rangeMeters;
        return WsoArScope.pick((int) mx, (int) my, ppiX + 2, ppiY + 2, ppiSize - 4, ppiH - 4,
                targets, origin, ownHdg, useRange);
    }

    private void designateSelected() {
        long id = 0L;
        if (selectedTrack >= 0 && selectedTrack < targets.size()) {
            id = targets.get(selectedTrack).shipId();
        }
        RadarAddonNetwork.INSTANCE.sendToServer(
                new CrewHandoffPacket(menu.getBlockPos(), CrewHandoffPacket.CUE, id));
    }

    private void setGpsFromSelection() {
        if (selectedTrack >= 0 && selectedTrack < targets.size()) {
            RadarAddonNetwork.INSTANCE.sendToServer(
                    SetGpsAimPacket.ship(menu.getBlockPos(), targets.get(selectedTrack).shipId()));
            return;
        }
        if (wsoCue != 0L) {
            RadarAddonNetwork.INSTANCE.sendToServer(SetGpsAimPacket.ship(menu.getBlockPos(), wsoCue));
            return;
        }
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.literal("§e先在 PPI / 航迹表点选目标"), true);
        }
    }

    private void cycleArm(int dir) {
        RadarAddonNetwork.INSTANCE.sendToServer(
                new CrewHandoffPacket(menu.getBlockPos(), CrewHandoffPacket.CYCLE_ARM, dir >= 0 ? 1L : -1L));
        if (!arms.isEmpty()) {
            selectedArm = Math.floorMod(selectedArm + (dir >= 0 ? 1 : -1), arms.size());
        }
    }

    private void selectArm(int index) {
        if (arms.isEmpty()) return;
        int n = arms.size();
        int steps = Math.floorMod(index - selectedArm, n);
        for (int i = 0; i < steps; i++) {
            RadarAddonNetwork.INSTANCE.sendToServer(
                    new CrewHandoffPacket(menu.getBlockPos(), CrewHandoffPacket.CYCLE_ARM, 1L));
        }
        selectedArm = index;
    }

    private void fireStore() {
        if (pylons.isEmpty()) return;
        if (selectedStore < 0 || selectedStore >= pylons.size()) selectedStore = 0;
        HudStoresBar.select(selectedStore);
        HudRadarScope.fireSelected(menu.getBlockPos());
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == 257 || key == 335) && iff != null && iff.box != null && iff.box.isFocused()) {
            commitIff();
            return true;
        }
        if (RadarFieldFocus.keyPressed(this, key, scan, mods, iff != null ? iff.box : null)) {
            return true;
        }
        if (KeyBindings.HUD_STORE_PREV.matches(key, scan)) {
            HudStoresBar.cycle(-1, pylons);
            selectedStore = HudStoresBar.selectedIndex();
            return true;
        }
        if (KeyBindings.HUD_STORE_NEXT.matches(key, scan)) {
            HudStoresBar.cycle(1, pylons);
            selectedStore = HudStoresBar.selectedIndex();
            return true;
        }
        if (powered && key >= 49 && key <= 57) {
            int i = key - 49;
            List<StoresVisuals.Group> groups = StoresVisuals.group(pylons);
            if (i < groups.size()) {
                selectedStore = groups.get(i).selectIndex();
                HudStoresBar.select(selectedStore);
                return true;
            }
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char code, int mods) {
        if (RadarFieldFocus.charTyped(code, mods, iff != null ? iff.box : null)) {
            return true;
        }
        return super.charTyped(code, mods);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        RadarFieldFocus.tick(iff != null ? iff.box : null);
        layoutIffWidgets();
        pullIffFromBe();
    }

    private void layoutIffWidgets() {
        if (iff == null) return;
        iff.layout(this.ccrpX, this.ccrpY + this.ccrpH + 2);
    }

    private int currentIffCode() {
        if (minecraft == null || minecraft.level == null) return iff != null ? iff.parseCode() : 0;
        net.minecraft.core.BlockPos rp = CrewBusClient.radarPos;
        if (rp == null) {
            var fbe = minecraft.level.getBlockEntity(menu.getBlockPos());
            if (fbe instanceof AirborneFcrBlockEntity fcr) rp = fcr.getPairedRadarPos();
        }
        if (rp != null) {
            var rbe = minecraft.level.getBlockEntity(rp);
            if (rbe instanceof AirborneRadarBlockEntity air) return air.getIffCode();
        }
        return iff != null ? iff.parseCode() : 0;
    }

    private void pullIffFromBe() {
        if (iff == null) return;
        iff.syncFrom(currentIffCode());
    }

    private void commitIff() {
        int code = iff != null ? iff.parseCode() : 0;
        RadarAddonNetwork.INSTANCE.sendToServer(new SetIffCodePacket(menu.getBlockPos(), code));
    }
}
