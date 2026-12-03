package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.block.entity.AirborneMissileTrack;
import com.yourname.radaraddon.client.AntennaBindClient;
import com.yourname.radaraddon.client.HeadTrackRenderer;
import com.yourname.radaraddon.client.KeyBindings;
import com.yourname.radaraddon.client.display.AirbornePpiGeom;
import com.yourname.radaraddon.client.display.AirborneContactView;
import com.yourname.radaraddon.client.display.AirborneContactStyle;
import com.yourname.radaraddon.client.display.AirborneDisplayRange;
import com.yourname.radaraddon.client.display.GuiPpiBlit;
import com.yourname.radaraddon.client.display.PpiFx;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.hmd.AirborneHmdHud;
import com.yourname.radaraddon.client.hmd.HudRadarScope;
import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.client.hmd.HudStoresBar;
import com.yourname.radaraddon.menu.AirborneRadarMenu;
import com.yourname.radaraddon.network.AirborneMarkSourcePacket;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.AntennaDirectoryPacket;
import com.yourname.radaraddon.network.LockAirborneTargetPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RemoveCandidatePacket;
import com.yourname.radaraddon.network.RequestSyncPacket;
import com.yourname.radaraddon.network.SetAirborneChannelPacket;
import com.yourname.radaraddon.network.SetAirborneModePacket;
import com.yourname.radaraddon.network.SetGuidanceModePacket;
import com.yourname.radaraddon.network.SetIffCodePacket;
import com.yourname.radaraddon.network.TogglePowerPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public class AirborneRadarScreen extends AbstractContainerScreen<AirborneRadarMenu> {

    public Vec3 lastReceivedRadarWorldPos = Vec3.ZERO;
    public List<AirborneRadarTarget> targets = new ArrayList<>();
    public List<AirborneMissileTrack> missiles = new ArrayList<>();
    public List<Long> lockedShipIds = new ArrayList<>();
    public List<Long> candidates = new ArrayList<>();
    public long primaryLockedId = 0;
    public double antennaAngle = 0;
    public Vec3 targetPos = Vec3.ZERO;
    public Vec3 targetVel = Vec3.ZERO;
    public double targetDistance = 0;
    public boolean burnThrough = false;
    public int threatDirection = -1;
    public boolean isLocked = false;
    public int missileThreatDir = -1;
    public boolean missileThreatActive = false;
    public boolean powered = true;
    private boolean powerKnown;
    private long lastFeedReqMs;
    public AirborneRadarBlockEntity.AirborneMode mode = AirborneRadarBlockEntity.AirborneMode.TWS;
    public float scrScanAngle = 0.0f;
    public float scrScanEl = 0.0f;
    public boolean scanAuto = false;
    private int slewX;
    private int slewY;
    private int slewW;
    /** AR-1 扫描空域（包尾）和面板上两个可点的字。 */
    private float volAzHalf = com.yourname.radaraddon.radar.AirborneScanRaster.DEFAULT_AZ_HALF;
    private float volElHalf = com.yourname.radaraddon.radar.AirborneScanRaster.DEFAULT_EL_HALF;
    private int volAzX = -1;
    private int volElX = -1;
    private int volW;
    private int volElW;
    public String channelShortName = "";
    public GuidanceMode guidanceMode = GuidanceMode.PROPORTIONAL;
    public boolean headTrackEnabled = false;
    public boolean hasLinkedLaserPod = false;
    /** AR-1 光电头瞄锁（包尾）。 */
    public long eoLockId = 0L;
    /** 这块面板刚收到的画面。方块坐标对不上时也接着画。 */
    private BlockPos pictureKey;

    public void holdPicture(BlockPos packetPos) {
        if (packetPos == null || menu == null) return;
        pictureKey = packetPos;
        BlockPos view = menu.getBlockPos();
        if (view != null && !view.equals(packetPos)) {
            SensorFeedCache.aliasAirborne(view, packetPos);
        }
    }

    private enum Format { PPI, AZEL, ATTK }
    private Format format = Format.PPI;

    private int ppiX, ppiY, ppiSize;
    private int attkX, attkY, attkW, attkH;
    private int trkX, trkY, trkW, trkH;
    private int rwrX, rwrY, rwrR;
    private int railY;
    private static final int TRK_LINES = 8;
    private static final int TRK_LH = 11;

    private double rangeMeters = AirborneDisplayRange.DEFAULT_METERS;
    private int rangeTooltipMaximum = Integer.MIN_VALUE;
    private int rangeTooltipMeters = Integer.MIN_VALUE;
    private int selectedIndex = -1;
    private int scrollOffset = 0;
    private long iffFlashUntil;
    private float attkBar01;
    private long rowGlowUntil;
    private Button powerButton;
    private Button modeButton;
    private Button range2, range4, range8;
    private Button guidanceButton;
    private Button headTrackButton;
    private Button rejButton;
    private Button fmtButton;
    private Button resetSearchButton;
    private EditBox channelInput;

    private boolean antPage;
    /** ANT 页：与搜索/火控同一套 {@link AntennaBindPanel}，放在主显示区（打开时盖住 PPI，航迹表照常）。 */
    private AntennaBindPanel ant;
    /** ANT 页里的数据链频道行（机载特有），控件样式与工作站一致。 */
    private EditBox antDlInput;
    private Button antDlBind;
    private Button antDlAuto;
    private IffXpdrPanel iff;

    public AirborneRadarScreen(AirborneRadarMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 640;
        this.imageHeight = 380;
    }

    public AirborneRadarMenu getMenu() { return this.menu; }

    @Override
    protected void init() {
        rangeTooltipMaximum = Integer.MIN_VALUE;
        rangeTooltipMeters = Integer.MIN_VALUE;
        int[] wh = RadarGuiTheme.fitWindow(this.width, this.height, 0.96f, 640, 380);
        this.imageWidth = wh[0];
        this.imageHeight = wh[1];
        super.init();
        relayout();
        resetSearchButton = ddi(this.leftPos + 8, this.topPos + 16, 62, 14, "恢复搜索", btn -> {
            rangeMeters = AirborneDisplayRange.DEFAULT_METERS;
            format = Format.PPI;
            selectedIndex = -1;
            HudRadarScope.resetSearch(menu.getBlockPos());
        });

        int by = this.railY + 8;
        int x = this.leftPos + 8;

        if (this.minecraft != null && this.minecraft.level != null) {
            net.minecraft.world.level.block.entity.BlockEntity be =
                    this.minecraft.level.getBlockEntity(menu.getBlockPos());
            if (be instanceof AirborneRadarBlockEntity radar) {
                powered = radar.isPowered();
            }
        }
        powerButton = new RadarGuiTheme.DdiSoftKey(x, by, 32, 18, Component.literal("PWR"),
                btn -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new TogglePowerPacket(menu.getBlockPos(), powerKnown ? !powered : true)),
                () -> powered);
        this.addRenderableWidget(powerButton);
        x += 36;

        modeButton = ddi(x, by, 36, 18, mode.name(),
                btn -> {
                    AirborneRadarBlockEntity.AirborneMode next = mode.next();
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new SetAirborneModePacket(menu.getBlockPos(), next.name(), scrScanAngle, scrScanEl, false));
                });
        x += 40;

        range2 = addRangeKey(x, by, 2000, "2");
        x += 22;
        range4 = addRangeKey(x, by, 4000, "4");
        x += 22;
        range8 = addRangeKey(x, by, 8000, "8");
        x += 26;

        this.addRenderableWidget(new RadarGuiTheme.DdiSoftKey(x, by, 32, 18,
                Component.literal("ANT"),
                btn -> {
                    antPage = !antPage;
                    RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos()));
                },
                () -> antPage));
        x += 40;

        channelInput = new EditBox(this.font, x, by + 1, 50, 16, Component.literal("CH"));
        channelInput.setMaxLength(12);
        channelInput.setValue(channelShortName);
        this.addRenderableWidget(channelInput);
        x += 54;
        ddi(x, by, 28, 18, "BIND", b ->
                RadarAddonNetwork.INSTANCE.sendToServer(
                        new SetAirborneChannelPacket(menu.getBlockPos(), channelInput.getValue().trim())));
        x += 32;
        ddi(x, by, 28, 18, "AUTO", b -> {
            channelInput.setValue("");
            RadarAddonNetwork.INSTANCE.sendToServer(
                    new SetAirborneChannelPacket(menu.getBlockPos(), "__AUTO__"));
        });
        x += 36;

        headTrackButton = new RadarGuiTheme.DdiSoftKey(x, by, 32, 18,
                Component.literal("HMD"),
                btn -> {
                    boolean next = !HeadTrackRenderer.isActive(menu.getBlockPos());
                    if (next) HeadTrackRenderer.activate(menu.getBlockPos());
                    else HeadTrackRenderer.deactivate();
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new com.yourname.radaraddon.network.ToggleHeadTrackPacket(menu.getBlockPos(), next));
                },
                () -> headTrackEnabled);
        this.addRenderableWidget(headTrackButton);
        x += 36;

        rejButton = ddi(x, by, 32, 18, HeadTrackRenderer.rejLabel(),
                btn -> {
                    HeadTrackRenderer.cycleRej();
                    btn.setMessage(Component.literal(HeadTrackRenderer.rejLabel()));
                });
        x += 36;

        ddi(x, by, 28, 18, "EO", b -> {
            com.yourname.radaraddon.client.LaserPodClientController.armEnterFromGui();
            if (this.minecraft != null) this.minecraft.setScreen(null);
            RadarAddonNetwork.INSTANCE.sendToServer(
                    new com.yourname.radaraddon.network.RequestEnterLaserPodPacket(menu.getBlockPos()));
        });
        x += 32;

        guidanceButton = ddi(x, by, 36, 18, guidanceMode.shortLabel(),
                btn -> {
                    GuidanceMode next = guidanceMode.next();
                    guidanceMode = next;
                    btn.setMessage(Component.literal(next.shortLabel()));
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new SetGuidanceModePacket(menu.getBlockPos(), next.name(), false));
                });
        x += 40;

        ddi(x, by, 36, 18, "ARM", b ->
                RadarAddonNetwork.INSTANCE.sendToServer(new AirborneMarkSourcePacket(menu.getBlockPos())));
        x += 40;

        fmtButton = ddi(x, by, 40, 18, format.name(),
                btn -> {
                    cycleFormat();
                    btn.setMessage(Component.literal(format.name()));
                });

        this.ant = new AntennaBindPanel(this.font, menu.getBlockPos());
        this.addRenderableWidget(this.ant.input);
        this.addRenderableWidget(this.ant.set);
        this.addRenderableWidget(this.ant.share);
        this.addRenderableWidget(this.ant.excl);
        this.antDlInput = new EditBox(this.font, 0, 0, 52, AntennaBindPanel.TOOL_H, Component.literal("DL"));
        this.antDlInput.setMaxLength(12);
        this.antDlInput.setValue(channelShortName);
        RadarFieldFocus.style(this.antDlInput, "DL");
        this.addRenderableWidget(this.antDlInput);
        this.antDlBind = this.addRenderableWidget(new RadarGuiTheme.StyledButton(0, 0, 32, AntennaBindPanel.TOOL_H,
                Component.literal("BIND"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new SetAirborneChannelPacket(menu.getBlockPos(), antDlInput.getValue().trim()))));
        this.antDlAuto = this.addRenderableWidget(new RadarGuiTheme.SelectableButton(0, 0, 32, AntennaBindPanel.TOOL_H,
                Component.literal("AUTO"),
                b -> {
                    antDlInput.setValue("");
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new SetAirborneChannelPacket(menu.getBlockPos(), "__AUTO__"));
                },
                () -> channelShortName.isEmpty()));
        layoutAntPage(false);

        this.iff = new IffXpdrPanel().create(this.font, this::commitIff);
        this.addRenderableWidget(this.iff.box);
        this.addRenderableWidget(this.iff.setBtn);
        this.addRenderableWidget(this.iff.clrBtn);

        RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos()));
        lastFeedReqMs = System.currentTimeMillis();
        AntennaBindClient.setOpen(menu.getBlockPos());
    }

    private Button ddi(int x, int y, int w, int h, String lab, Button.OnPress onPress) {
        Button b = new RadarGuiTheme.DdiSoftKey(x, y, w, h, Component.literal(lab), onPress);
        this.addRenderableWidget(b);
        return b;
    }

    private Button addRangeKey(int x, int y, int meters, String lab) {
        Button b = new RadarGuiTheme.DdiSoftKey(x, y, 20, 18, Component.literal(lab),
                btn -> {
                    int next = meters == AirborneDisplayRange.DEFAULT_METERS
                            ? AirborneDisplayRange.cycleFar(rangeMeters, rangeExtent()) : meters;
                    HudRadarScope.setRange(menu.getBlockPos(), next);
                    rangeMeters = HudRadarScope.hudRangeMeters();
                    syncButtonLabels();
                },
                () -> meters == AirborneDisplayRange.DEFAULT_METERS
                        ? AirborneDisplayRange.farSelected(rangeMeters, rangeExtent())
                        : Math.abs(rangeMeters - meters) < 50);
        this.addRenderableWidget(b);
        return b;
    }

    private void cycleFormat() {
        format = switch (format) {
            case PPI -> Format.AZEL;
            case AZEL -> Format.ATTK;
            case ATTK -> Format.PPI;
        };
    }

    private void relayout() {
        int pad = 8;
        int titleH = 30;
        int railH = 36;
        int innerX = this.leftPos + pad;
        int innerY = this.topPos + titleH + 2;
        int innerW = this.imageWidth - pad * 2;
        int innerH = this.imageHeight - titleH - railH - 4;
        this.railY = this.topPos + this.imageHeight - railH;
        this.ppiSize = Mth.clamp(Math.min(innerH - 6, (int) (innerW * 0.58f) - 4), 220, 400);
        this.ppiX = innerX;
        this.ppiY = innerY + 12;
        this.attkX = this.ppiX + this.ppiSize + 8;
        this.attkW = this.leftPos + this.imageWidth - pad - this.attkX;
        this.attkY = innerY + 12;
        this.attkH = 70;
        this.rwrR = 44;
        int rwrBox = this.rwrR * 2 + 8;
        this.trkX = this.attkX;
        this.trkW = this.attkW;
        this.trkY = this.attkY + this.attkH + 4 + IffXpdrPanel.H + 14;
        this.trkH = Math.max(TRK_LINES * TRK_LH + 6,
                innerY + innerH - rwrBox - 22 - this.trkY);
        this.rwrX = this.attkX + this.attkW - this.rwrR - 4;
        this.rwrY = innerY + innerH - this.rwrR - 10;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        if (com.yourname.radaraddon.client.ClientDisconnectGuard.closeIfSessionGone()) return;
        if (SensorFeedCache.getAirborne(menu.getBlockPos()) == null) {
            BlockPos newest = SensorFeedCache.newestRadarPos(600_000L, menu.getBlockPos());
            if (newest != null) SensorFeedCache.aliasAirborne(menu.getBlockPos(), newest);
        }
        if (SensorFeedCache.getAirborne(menu.getBlockPos()) == null) {
            long now = System.currentTimeMillis();
            if (now - lastFeedReqMs > 1000L) {
                lastFeedReqMs = now;
                RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos()));
            }
        }
        hydrateFromCache();
        syncButtonLabels();
        relayout();
        if (resetSearchButton != null) {
            resetSearchButton.setX(this.leftPos + 8);
            resetSearchButton.setY(this.topPos + 16);
        }
        layoutIffWidgets();
        pullIffFromBe();
        this.renderBackground(g);
        RadarWorkstationUi.drawMilFrame(g, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);
        for (int i = 2; i < this.imageHeight - 2; i += 3) {
            g.fill(this.leftPos + 1, this.topPos + i, this.leftPos + this.imageWidth - 1, this.topPos + i + 1, 0x103CFF6A);
        }
        RadarWorkstationUi.drawSoftKeyRail(g, this.leftPos + 1, this.railY, this.imageWidth - 2, this.topPos + this.imageHeight - this.railY - 1);
        g.fill(this.leftPos + 198, this.railY + 6, this.leftPos + 199, this.railY + 30, RadarWorkstationUi.MIL_PHOS_DIM);
        g.fill(this.leftPos + 322, this.railY + 6, this.leftPos + 323, this.railY + 30, RadarWorkstationUi.MIL_PHOS_DIM);

        g.drawString(this.font, "PLT  AIR RDR  " + mode.name() + "  HDG\u2191",
                this.leftPos + 8, this.topPos + 4, RadarWorkstationUi.MIL_PHOS, false);
        SensorFeedCache.AirborneFeed statusFeed = SensorFeedCache.getAirborne(menu.getBlockPos());
        String radarStatus = AirborneContactView.status(statusFeed);
        if (statusFeed != null && statusFeed.scan != null && statusFeed.scan.profileId != 0)
            radarStatus += "  10 km 参考 / 显示 " + rangeLabel();
        g.drawString(this.font, this.font.plainSubstrByWidth(radarStatus, Math.max(60, this.imageWidth - 90)),
                this.leftPos + 78, this.topPos + 19, RadarWorkstationUi.MIL_PHOS, false);
        if (iff != null) iff.draw(g, this.font, currentIffCode());
        drawCautionLamps(g);
        boolean antLive = antPage && powered && VS2ReflectionHelper.isVS2Present();
        layoutAntPage(antLive);

        if (!powered) {
            RadarWorkstationUi.drawStandbyOverlay(g, this.font, this.leftPos + 4, this.topPos + 17,
                    this.imageWidth - 8, this.railY - this.topPos - 18, false, false, 0f, "RADAR STANDBY");
            super.render(g, mx, my, pt);
            return;
        }
        if (!VS2ReflectionHelper.isVS2Present()) {
            g.drawCenteredString(this.font, "NO VS2", this.leftPos + imageWidth / 2, this.topPos + 24,
                    RadarWorkstationUi.MIL_WARN);
            super.render(g, mx, my, pt);
            return;
        }

        if (antPage) {
            // PPI 上的扫描体积/SLEW 热区不画也不点
            volAzX = -1;
            volElX = -1;
            slewW = 0;
            drawAntennaPage(g);
        } else {
            drawMainDisplay(g);
        }
        drawAttackStrip(g);
        drawTrackTable(g);
        drawRwr(g);

        super.render(g, mx, my, pt);
        if (System.currentTimeMillis() < iffFlashUntil) {
            HmdSymbology.textScaled(g, this.font, "IFF", this.leftPos + imageWidth / 2 - 18, this.topPos + 16,
                    RadarWorkstationUi.MIL_FRIEND, 2f);
        }
    }

    private void drawCautionLamps(GuiGraphics g) {
        int x = this.leftPos + this.imageWidth - 148;
        int y = this.topPos + 3;
        boolean mslBlink = missileThreatActive && ((System.currentTimeMillis() / 125) % 2 == 0);
        lamp(g, x, y, "RWR", isLocked, RadarWorkstationUi.MIL_AMBER);
        lamp(g, x + 36, y, "MSL", mslBlink, RadarWorkstationUi.MIL_WARN);
        lamp(g, x + 72, y, "BT", burnThrough, RadarWorkstationUi.MIL_AMBER);
        lamp(g, x + 108, y, "HMD", headTrackEnabled, RadarWorkstationUi.MIL_PHOS);
    }

    private void lamp(GuiGraphics g, int x, int y, String lab, boolean on, int col) {
        RadarGuiTheme.drawLamp(g, x, y, 10, col, on);
        if (on) {
            g.fill(x - 1, y - 1, x + 11, y, (0x66 << 24) | (col & 0xFFFFFF));
        }
        g.drawString(this.font, lab, x + 12, y + 1, on ? col : RadarWorkstationUi.MIL_MUTED, false);
    }

    private void drawMainDisplay(GuiGraphics g) {
        String slew = scanAuto ? "SLEW AUTO" : "SLEW MAN";
        slewX = ppiX + ppiSize - this.font.width(slew) - 4;
        slewY = ppiY - 12;
        slewW = this.font.width(slew) + 4;
        g.drawString(this.font, slew, slewX, slewY,
                scanAuto ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_MUTED, false);
        String az = String.format("AZ\u00B1%.0f", volAzHalf);
        String el = String.format("EL\u00B1%.0f %+.0f", volElHalf, scrScanEl);
        volW = this.font.width(az) + 4;
        volElW = this.font.width(el) + 4;
        volElX = slewX - volElW - 6;
        volAzX = volElX - volW - 4;
        g.drawString(this.font, az, volAzX, slewY, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(this.font, el, volElX, slewY, RadarWorkstationUi.MIL_MUTED, false);
        if (format != Format.PPI) {
            RadarGuiTheme.drawSectionLabel(g, this.font,
                    format == Format.AZEL ? "AZ / EL" : "ATTK",
                    ppiX - 2, ppiY - 14, ppiSize + 4);
        }
        RadarGuiTheme.drawScopeWell(g, ppiX, ppiY, ppiSize);
        if (format == Format.AZEL) {
            drawAzEl(g);
            return;
        }
        if (format == Format.ATTK) {
            drawAttkMain(g);
            return;
        }
        blitPpiAndLead(g);
    }

    private void blitPpiAndLead(GuiGraphics g) {
        BlockPos view = menu.getBlockPos();
        if (pictureKey != null && view != null && SensorFeedCache.getAirborne(view) == null) {
            SensorFeedCache.aliasAirborne(view, pictureKey);
        }
        SensorFeedCache.bindSoleRecent(view, 5000L);
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(menu.getBlockPos());
        if (feed != null) feed.displayRange = rangeMeters;
        int[] ori = ppiOrigin(feed);
        int cx = ori[0];
        int cy = ori[1];
        int R = ori[2];
        if (!GuiPpiBlit.blitAirborne(g, ppiX, ppiY, ppiSize, menu.getBlockPos())) {
            g.drawCenteredString(this.font, "NO SIGNAL", cx, cy - 4, RadarWorkstationUi.MIL_MUTED);
            boolean remote = Minecraft.getInstance().getSingleplayerServer() == null;
            com.yourname.radaraddon.AirborneRadarTrace.line("nosignal",
                    "client nosignal remote=" + (remote ? 1 : 0)
                            + " look=" + menu.getBlockPos().toShortString()
                            + " held=" + (pictureKey == null ? "-" : pictureKey.toShortString())
                            + " cache=" + com.yourname.radaraddon.client.display.SensorFeedCache.airborneBrief());
            return;
        }
        Vec3 radarPos = lastReceivedRadarWorldPos.lengthSqr() > 0
                ? lastReceivedRadarWorldPos : Vec3.atCenterOf(menu.getBlockPos());
        float ownHdg = AirbornePpiGeom.ownHeadingDeg(Minecraft.getInstance().level, menu.getBlockPos());
        double useRange = feed != null ? AirbornePpiGeom.rangeMeters(feed) : rangeMeters;
        double s = R / useRange;
        int[] xy = new int[2];
        if (primaryLockedId != 0 && targetPos.lengthSqr() > 1 && targetDistance > 1
                && AirborneContactView.stable(findTarget(primaryLockedId), feed)) {
            double ms = Math.max(40.0, targetVel.length() * 2.5 + 30.0);
            Vec3 lead = MissileGuidanceSystem.computeInterceptPoint(radarPos, ms, targetPos, targetVel);
            AirbornePpiGeom.toPixels(lead.x - radarPos.x, lead.z - radarPos.z, ownHdg, s, cx, cy, xy);
            int lx = xy[0], ly = xy[1];
            AirbornePpiGeom.toPixels(targetPos.x - radarPos.x, targetPos.z - radarPos.z, ownHdg, s, cx, cy, xy);
            if ((lx - cx) * (lx - cx) + (ly - cy) * (ly - cy) <= R * R) {
                HmdSymbology.dashedLine(g, xy[0], xy[1], lx, ly, 0x99FFAA33);
                g.fill(lx - 1, ly, lx + 2, ly + 1, RadarWorkstationUi.MIL_AMBER);
                g.fill(lx, ly - 1, lx + 1, ly + 2, RadarWorkstationUi.MIL_AMBER);
                g.drawString(this.font, "LEAD", lx + 4, ly - 4, RadarWorkstationUi.MIL_AMBER, false);
            }
        }
    }

    private int[] ppiOrigin(SensorFeedCache.AirborneFeed feed) {
        int[] origin = GuiPpiBlit.airborneOrigin(ppiSize, feed);
        return new int[]{ppiX + origin[0], ppiY + origin[1], origin[2]};
    }

    private void drawAzEl(GuiGraphics g) {
        int x0 = ppiX, y0 = ppiY, s = ppiSize;
        int cx = x0 + s / 2, cy = y0 + s / 2;
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(menu.getBlockPos());
        int azHalf = AirbornePpiGeom.scanAzHalf(feed);
        int elHalf = AirbornePpiGeom.scanElHalf(feed);
        g.fill(x0, y0, x0 + s, y0 + s, 0xFF040A08);
        for (int az = -azHalf; az <= azHalf; az += 15) {
            int x = cx + az * (s / 2 - 8) / azHalf;
            g.fill(x, y0 + 4, x + 1, y0 + s - 4, 0x553CFF6A);
            g.drawString(this.font, String.valueOf(az), x - 6, y0 + s - 12, RadarWorkstationUi.MIL_MUTED, false);
        }
        for (int el = -elHalf; el <= elHalf; el += 15) {
            int y = cy - el * (s / 2 - 8) / elHalf;
            g.fill(x0 + 4, y, x0 + s - 4, y + 1, 0x553CFF6A);
            g.drawString(this.font, String.valueOf(el), x0 + 4, y - 4, RadarWorkstationUi.MIL_MUTED, false);
        }
        Vec3 origin = lastReceivedRadarWorldPos.lengthSqr() > 0
                ? lastReceivedRadarWorldPos : Vec3.atCenterOf(menu.getBlockPos());
        float ownHdg = AirbornePpiGeom.ownHeadingDeg(Minecraft.getInstance().level, menu.getBlockPos());
        float centerAz = AirbornePpiGeom.scanAzCenter(feed, ownHdg);
        float centerEl = AirbornePpiGeom.scanElCenter(feed);
        for (var t : targets) {
            float confidenceAlpha = AirborneContactView.opacity(t, feed, System.currentTimeMillis());
            if (confidenceAlpha <= 0.01f) continue;
            Vec3 observed = AirborneContactView.position(t, feed);
            if (observed == null) continue;
            if (mode == AirborneRadarBlockEntity.AirborneMode.STT
                    && primaryLockedId != 0 && t.shipId() != primaryLockedId) {
                continue;
            }
            double dx = observed.x - origin.x;
            double dy = observed.y - origin.y;
            double dz = observed.z - origin.z;
            float az = HmdSymbology.wrap180(PpiFx.worldDirToPpiHeading(dx, dz) - centerAz);
            float el = (float) Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))) - centerEl;
            if (Math.abs(az) > azHalf || Math.abs(el) > elHalf) continue;
            int px = cx + (int) (az * (s / 2 - 8) / (float) azHalf);
            int py = cy - (int) (el * (s / 2 - 8) / (float) elHalf);
            int mark = com.yourname.radaraddon.client.display.AirborneScopeMarks.kind(
                    t, primaryLockedId, lockedShipIds, false, candidates.contains(t.shipId()),
                    com.yourname.radaraddon.client.display.AirborneScopeMarks.eo(eoLockId, t) || AirborneContactView.hms(t, feed),
                    AirborneContactView.stable(t, feed));
            if (mark == com.yourname.radaraddon.client.display.AirborneScopeMarks.SKIP) continue;
            int col = mark == com.yourname.radaraddon.client.display.AirborneScopeMarks.FRIEND
                    ? RadarWorkstationUi.MIL_FRIEND : RadarWorkstationUi.MIL_PHOS;
            if (AirborneContactView.degraded(t, feed)) col = RadarWorkstationUi.MIL_AMBER;
            col = HmdSymbology.withAlpha(col, confidenceAlpha);
            com.yourname.radaraddon.client.display.AirborneScopeMarks.gui(g, px, py, mark, col);
            String state = AirborneContactView.label(t, feed);
            if (AirborneContactView.degraded(t, feed) || t.shipId() == primaryLockedId || candidates.contains(t.shipId()))
                g.drawString(this.font, state, px + 8, py + 7, col, false);
            if (com.yourname.radaraddon.client.display.AirborneScopeMarks.inertialOn(missiles, t.shipId())) {
                com.yourname.radaraddon.client.display.AirborneScopeMarks.guiIog(g, px, py, col);
            }
            if (t.shipId() == primaryLockedId) {
                HmdSymbology.line(g, cx, cy, px, py, col);
                Vec3 own = ownVel();
                com.yourname.radaraddon.client.display.AirborneScopeMarks.guiLockReadout(g, this.font, px, py,
                        com.yourname.radaraddon.client.display.AirborneScopeMarks.rangeText(t.distance()),
                        com.yourname.radaraddon.client.display.AirborneScopeMarks.vcText(origin, own, t.pos(), t.vel()),
                        col);
            }
            int hook = candidates.indexOf(t.shipId());
            if (hook >= 0 && hook < 8) {
                g.drawString(this.font, String.valueOf(hook + 1), px + 5, py - 4, col, false);
            }
        }
        if (missiles != null) {
            for (var m : missiles) {
                double dx = m.pos().x - origin.x;
                double dy = m.pos().y - origin.y;
                double dz = m.pos().z - origin.z;
                float az = HmdSymbology.wrap180(PpiFx.worldDirToPpiHeading(dx, dz) - centerAz);
                float el = (float) Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))) - centerEl;
                if (Math.abs(az) > azHalf || Math.abs(el) > elHalf) continue;
                int px = cx + (int) (az * (s / 2 - 8) / (float) azHalf);
                int py = cy - (int) (el * (s / 2 - 8) / (float) elHalf);
                int col = m.friendly() ? RadarWorkstationUi.MIL_FRIEND : RadarWorkstationUi.MIL_WARN;
                com.yourname.radaraddon.client.display.AirborneScopeMarks.guiTriangle(g, px, py, m.vel().x, -m.vel().y, col);
                if (!m.guided() || m.aim() == null) continue;
                double adx = m.aim().x - origin.x;
                double ady = m.aim().y - origin.y;
                double adz = m.aim().z - origin.z;
                float aaz = net.minecraft.util.Mth.clamp(
                        HmdSymbology.wrap180(PpiFx.worldDirToPpiHeading(adx, adz) - centerAz), -(float) azHalf, (float) azHalf);
                float ael = net.minecraft.util.Mth.clamp(
                        (float) Math.toDegrees(Math.atan2(ady, Math.hypot(adx, adz))) - centerEl, -(float) elHalf, (float) elHalf);
                int ax = cx + (int) (aaz * (s / 2 - 8) / (float) azHalf);
                int ay = cy - (int) (ael * (s / 2 - 8) / (float) elHalf);
                if (m.seekerActive()) HmdSymbology.line(g, px, py, ax, ay, col);
                else HmdSymbology.dashedLine(g, px, py, ax, ay, col);
            }
        }
    }

    private void drawAttkMain(GuiGraphics g) {
        int x0 = ppiX, y0 = ppiY, w = ppiSize;
        int barY = y0 + 8;
        double scale = displayedRange();
        String scaleLabel = String.format(java.util.Locale.ROOT, "%.1f km", scale / 1000.0);
        g.fill(x0, y0, x0 + w, y0 + 36, 0xFF050C08);
        g.drawString(this.font, "R 0", x0 + 6, barY, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(this.font, scaleLabel, x0 + w - this.font.width(scaleLabel) - 6, barY, RadarWorkstationUi.MIL_MUTED, false);
        int bx = x0 + 8, bw = w - 16, by = barY + 12;
        g.fill(bx, by, bx + bw, by + 8, 0xFF0A1810);
        g.fill(bx, by, bx + bw, by + 1, RadarWorkstationUi.MIL_PHOS_DIM);
        double d = Math.max(0, Math.min(scale, primaryLockedId != 0 ? targetDistance : 0));
        float target01 = (float) (d / scale);
        attkBar01 += (target01 - attkBar01) * 0.18f;
        int mark = bx + (int) (bw * attkBar01);
        g.fill(bx, by, bx + (int) (bw * attkBar01), by + 8, 0xAA3CFF6A);
        g.fill(mark - 1, by - 2, mark + 2, by + 10, RadarWorkstationUi.MIL_AMBER);
        Vec3 origin = lastReceivedRadarWorldPos.lengthSqr() > 0
                ? lastReceivedRadarWorldPos : Vec3.atCenterOf(menu.getBlockPos());
        int vc = primaryLockedId != 0
                ? (int) Math.round(AirborneHmdHud.closingMs(origin, ownVel(), targetPos, targetVel)) : 0;
        String line = primaryLockedId == 0 ? "NO CONTACT"
                : String.format("VC %+d  %s  %s", vc,
                AirborneContactView.label(findTarget(primaryLockedId), SensorFeedCache.getAirborne(menu.getBlockPos())),
                burnThrough ? "BT" : "");
        g.drawString(this.font, line, x0 + 6, by + 12, RadarWorkstationUi.MIL_TEXT, false);
        int sub = ppiSize - 44;
        int old = this.ppiSize;
        int oldY = this.ppiY;
        this.ppiY = y0 + 40;
        this.ppiSize = sub;
        blitPpiAndLead(g);
        this.ppiSize = old;
        this.ppiY = oldY;
    }

    private Vec3 ownVel() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, menu.getBlockPos());
            if (ship != null) return VS2ReflectionHelper.getShipVelocity(ship);
        }
        return Vec3.ZERO;
    }

    private void drawAttackStrip(GuiGraphics g) {
        RadarGuiTheme.drawSectionLabel(g, this.font, "ATTK", attkX - 2, attkY - 14, attkW + 2);
        RadarGuiTheme.drawInsetPanel(g, attkX - 2, attkY, attkW + 2, attkH);
        int lx = attkX + 4, ly = attkY + 4;
        g.drawString(this.font, guidanceMode.shortLabel(), lx, ly, RadarWorkstationUi.MIL_PHOS, false);
        if (burnThrough) {
            RadarGuiTheme.drawChip(g, this.font, "BT", lx + 40, ly, RadarWorkstationUi.MIL_AMBER);
        }
        int bx = attkX + 4, bw = attkW - 10, by = ly + 14;
        double scale = displayedRange();
        g.fill(bx, by, bx + bw, by + 6, 0xFF0A1810);
        g.fill(bx, by, bx + bw, by + 1, RadarWorkstationUi.MIL_PHOS_DIM);
        double d = Math.max(0, Math.min(scale, primaryLockedId != 0 ? targetDistance : 0));
        float target01 = (float) (d / scale);
        attkBar01 += (target01 - attkBar01) * 0.18f;
        int mark = bx + Math.max(1, (int) (bw * attkBar01));
        g.fill(bx, by, mark, by + 6, 0xAA3CFF6A);
        g.fill(mark - 1, by - 1, mark + 1, by + 7, RadarWorkstationUi.MIL_AMBER);
        g.drawString(this.font, "0", bx, by + 8, RadarWorkstationUi.MIL_MUTED, false);
        String scaleLabel = String.format(java.util.Locale.ROOT, "%.1fKM", scale / 1000.0);
        g.drawString(this.font, scaleLabel, bx + bw - this.font.width(scaleLabel), by + 8, RadarWorkstationUi.MIL_MUTED, false);
        int needleX = bx + (int) (bw * (HmdSymbology.wrap360((float) antennaAngle) / 360f));
        g.fill(needleX, by - 2, needleX + 1, by + 8, RadarWorkstationUi.MIL_AMBER);
        ly = by + 18;
        if (primaryLockedId != 0) {
            Vec3 origin = lastReceivedRadarWorldPos.lengthSqr() > 0
                    ? lastReceivedRadarWorldPos : Vec3.atCenterOf(menu.getBlockPos());
            int vc = (int) Math.round(AirborneHmdHud.closingMs(origin, ownVel(), targetPos, targetVel));
            g.drawString(this.font, String.format("R %.1f  VC %+d", targetDistance / 1000.0, vc),
                    lx, ly, RadarWorkstationUi.MIL_AMBER, false);
            ly += 11;
            SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(menu.getBlockPos());
            AirborneRadarTarget target = findTarget(primaryLockedId);
            g.drawString(this.font, AirborneContactView.label(target, feed), lx, ly,
                    AirborneContactView.stable(target, feed) ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_WARN, false);
        } else {
            g.drawString(this.font, "NO CONTACT", lx, ly, RadarWorkstationUi.MIL_MUTED, false);
        }
        String ch = channelShortName.isEmpty() ? "NO CH" : channelShortName;
        g.drawString(this.font, ch, attkX + attkW - font.width(ch) - 4, attkY + attkH - 12,
                channelShortName.isEmpty() ? RadarWorkstationUi.MIL_WARN : RadarWorkstationUi.MIL_PHOS, false);
    }

    private void drawTrackTable(GuiGraphics g) {
        RadarGuiTheme.drawSectionLabel(g, this.font, "ID  AZ  EL  R  VC  ALT  IFF  ST",
                trkX - 2, trkY - 14, trkW + 2);
        int tableH = TRK_LINES * TRK_LH + 6;
        RadarGuiTheme.drawInsetPanel(g, trkX - 2, trkY, trkW + 2, tableH);
        for (int i = 0; i < TRK_LINES; i++) {
            int rowY = AirborneContactStyle.tableRowTop(trkY, i, TRK_LH) + 1;
            g.fill(trkX - 1, rowY + TRK_LH - 1, trkX + trkW, rowY + TRK_LH, 0x223CFF6A);
        }
        if (candidates.isEmpty()) {
            g.drawString(this.font, "NO TRACKS \u2014 LMB ON PPI", trkX + 6, trkY + 3 * TRK_LH,
                    RadarWorkstationUi.MIL_MUTED, false);
            return;
        }
        Vec3 origin = lastReceivedRadarWorldPos.lengthSqr() > 0
                ? lastReceivedRadarWorldPos : Vec3.atCenterOf(menu.getBlockPos());
        float ownHdg = AirbornePpiGeom.ownHeadingDeg(Minecraft.getInstance().level, menu.getBlockPos());
        Vec3 ov = ownVel();
        int sea = RadarSeaMask.seaLevel(Minecraft.getInstance().level, origin);
        for (int i = 0; i < TRK_LINES; i++) {
            int idx = i + scrollOffset;
            if (idx >= candidates.size()) break;
            long shipId = candidates.get(idx);
            AirborneRadarTarget info = findTarget(shipId);
            int rowY = AirborneContactStyle.tableRowTop(trkY, i, TRK_LH) + 1;
            if (idx == selectedIndex) {
                int glow = System.currentTimeMillis() < rowGlowUntil ? 0x663CFF6A : RadarGuiTheme.C_ROW_HOVER;
                g.fill(trkX - 2, rowY - 1, trkX + trkW, rowY + TRK_LH - 1, glow);
            }
            boolean lock = lockedShipIds.contains(shipId);
            RadarGuiTheme.drawRowAccent(g, trkX - 2, rowY - 1, TRK_LH,
                    lock ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_AMBER);
            String text;
            int color = RadarWorkstationUi.MIL_TEXT;
            if (info != null) {
                double dx = info.pos().x - origin.x;
                double dy = info.pos().y - origin.y;
                double dz = info.pos().z - origin.z;
                float az = HmdSymbology.wrap180(PpiFx.worldDirToPpiHeading(dx, dz) - ownHdg);
                float el = (float) Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
                int vc = (int) Math.round(AirborneHmdHud.closingMs(origin, ov, info.pos(), info.vel()));
                String iff = info.iffFriend() ? "FND" : "UNK";
                boolean eo = com.yourname.radaraddon.client.display.AirborneScopeMarks.eo(eoLockId, info);
                String observationState = AirborneContactView.label(info, SensorFeedCache.getAirborne(menu.getBlockPos()));
                String st = !observationState.isEmpty() ? observationState : (lock ? "LCK" : (eo ? "EO" : "CUE"));
                text = String.format("%d %+04.0f %+03.0f %.1f %+d %.0f %s %s",
                        idx + 1, az, el, info.distance() / 1000.0, vc, info.pos().y - sea, iff, st);
                if (!observationState.isEmpty()) color = RadarWorkstationUi.MIL_AMBER;
                else if (info.iffFriend()) color = RadarWorkstationUi.MIL_FRIEND;
                else if (lock) color = RadarWorkstationUi.MIL_PHOS;
                else if (info.jammed()) color = RadarWorkstationUi.MIL_MUTED;
                else color = RadarWorkstationUi.MIL_AMBER;
            } else {
                text = (idx + 1) + " #" + shipId + " LOST";
                color = RadarWorkstationUi.MIL_MUTED;
            }
            g.drawString(this.font, text, trkX + 4, rowY, color, false);
        }
    }

    private AirborneRadarTarget findTarget(long shipId) {
        for (var t : targets) {
            if (t.shipId() == shipId) return t;
        }
        return null;
    }

    private void drawRwr(GuiGraphics g) {
        int cx = rwrX, cy = rwrY, r = rwrR;
        RadarGuiTheme.drawSectionLabel(g, this.font, "RWR", cx - r - 4, cy - r - 16, r * 2 + 8);
        RadarGuiTheme.drawFloatingWell(g, cx - r, cy - r, r * 2, false);
        HmdSymbology.drawCircle(g, cx, cy, r - 1, 0x663CFF6A, 10);
        for (int i = 0; i < 16; i++) {
            float a = i * 22.5f;
            int x0 = cx + (int) ((r - 3) * Math.sin(Math.toRadians(a)));
            int y0 = cy - (int) ((r - 3) * Math.cos(Math.toRadians(a)));
            int x1 = cx + (int) ((r - 8) * Math.sin(Math.toRadians(a)));
            int y1 = cy - (int) ((r - 8) * Math.cos(Math.toRadians(a)));
            HmdSymbology.line(g, x0, y0, x1, y1, 0x553CFF6A);
        }
        HmdSymbology.drawAircraft(g, cx, cy, RadarWorkstationUi.MIL_PHOS);
        for (int i = 0; i < 8; i++) {
            float a = i * 45f;
            boolean threat = threatDirection == i;
            boolean msl = missileThreatActive && missileThreatDir == i;
            int col = msl ? RadarWorkstationUi.MIL_WARN
                    : (threat && isLocked ? RadarWorkstationUi.MIL_AMBER
                    : (threat ? 0xAA3CFF6A : 0x00000000));
            if (col == 0) continue;
            HmdSymbology.drawArc(g, cx, cy, r - 4, a - 22.5f, 45f, col);
        }
        String chip;
        int chipColor;
        if (missileThreatActive) {
            chip = "MSL";
            chipColor = RadarWorkstationUi.MIL_WARN;
        } else if (isLocked) {
            chip = "AI";
            chipColor = RadarWorkstationUi.MIL_AMBER;
        } else if (threatDirection >= 0) {
            chip = "SRCH";
            chipColor = RadarWorkstationUi.MIL_PHOS;
        } else {
            chip = "SAFE";
            chipColor = RadarWorkstationUi.MIL_PHOS;
        }
        RadarGuiTheme.drawChip(g, this.font, chip, cx - 14, cy + r + 4, chipColor);
    }

    /** ANT 页区域 = 主显示区（PPI 方框，下沿不压软键栏）。 */
    private int antAreaH() { return Math.min(ppiSize, railY - 2 - ppiY); }
    private int antX() { return ppiX + 6; }
    private int antToolY() { return ppiY + 10; }
    private int antW() { return ppiSize - 12; }
    private int antDlY() { return ppiY + antAreaH() - AntennaBindPanel.TOOL_H - 6; }
    private int antBottom() { return antDlY() - 6; }

    private void layoutAntPage(boolean show) {
        if (ant != null) {
            ant.layout(antX(), antToolY(), antW());
            ant.setVisible(show);
        }
        int x = antX();
        int y = antDlY();
        if (antDlInput != null) {
            antDlInput.visible = show;
            antDlInput.active = show;
            antDlInput.setX(x + 22);
            antDlInput.setY(y);
            antDlInput.setWidth(52);
            if (!show) antDlInput.setFocused(false);
        }
        if (antDlBind != null) {
            antDlBind.visible = show;
            antDlBind.setX(x + 76);
            antDlBind.setY(y);
        }
        if (antDlAuto != null) {
            antDlAuto.visible = show;
            antDlAuto.setX(x + 110);
            antDlAuto.setY(y);
        }
    }

    private void drawAntennaPage(GuiGraphics g) {
        RadarWorkstationUi.drawGroupBox(g, this.font, ppiX, ppiY, ppiSize, antAreaH(), "ANTENNA  IDENT / DISH");
        if (ant != null) ant.draw(g, this.font, antBottom());
        int x = antX();
        int y = antDlY();
        g.fill(x - 2, y - 4, x + antW() + 2, y - 3, RadarWorkstationUi.MIL_PHOS_DIM);
        g.drawString(this.font, "DL", x + 2, y + 2, RadarWorkstationUi.MIL_MUTED, false);
        String ch = channelShortName.isEmpty() ? "AUTO" : channelShortName;
        g.drawString(this.font, ch, x + 146, y + 2,
                channelShortName.isEmpty() ? RadarWorkstationUi.MIL_MUTED : RadarWorkstationUi.MIL_PHOS, false);
    }

    private boolean inAntArea(double mx, double my) {
        return antPage && mx >= ppiX && mx <= ppiX + ppiSize && my >= ppiY && my <= ppiY + antAreaH();
    }

    private String rangeLabel() {
        return AirborneDisplayRange.label(rangeMeters, rangeExtent());
    }

    private double displayedRange() {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(menu.getBlockPos());
        return Math.max(1.0, feed != null ? AirbornePpiGeom.rangeMeters(feed) : rangeMeters);
    }

    private double rangeExtent() {
        return Math.max(rangeMeters, AirborneContactView.rangeExtent(SensorFeedCache.getAirborne(menu.getBlockPos())));
    }

    private void syncButtonLabels() {
        if (modeButton != null && !modeButton.getMessage().getString().equals(mode.name())) {
            modeButton.setMessage(Component.literal(mode.name()));
        }
        if (range8 != null) {
            double extent = rangeExtent();
            int maximum = AirborneDisplayRange.maximum(extent);
            String label = AirborneDisplayRange.farLabel(rangeMeters, extent, true);
            if (this.font.width(label) > range8.getWidth() - 2)
                label = AirborneDisplayRange.farLabel(rangeMeters, extent, false);
            if (this.font.width(label) > range8.getWidth() - 2) label = "R+";
            if (!range8.getMessage().getString().equals(label)) range8.setMessage(Component.literal(label));
            int selectedMeters = AirborneDisplayRange.snap(rangeMeters, extent);
            if (rangeTooltipMaximum != maximum || rangeTooltipMeters != selectedMeters) {
                range8.setTooltip(Tooltip.create(Component.literal("当前显示 " + rangeLabel() + "。"
                        + AirborneDisplayRange.farTooltip(extent))));
                rangeTooltipMaximum = maximum;
                rangeTooltipMeters = selectedMeters;
            }
        }
        if (guidanceButton != null) {
            String expected = guidanceMode.shortLabel();
            if (!guidanceButton.getMessage().getString().equals(expected)) {
                guidanceButton.setMessage(Component.literal(expected));
            }
        }
        if (rejButton != null) {
            String expected = HeadTrackRenderer.rejLabel();
            if (!rejButton.getMessage().getString().equals(expected)) {
                rejButton.setMessage(Component.literal(expected));
            }
        }
        if (fmtButton != null && !fmtButton.getMessage().getString().equals(format.name())) {
            fmtButton.setMessage(Component.literal(format.name()));
        }
        if (channelInput != null && !channelInput.isFocused() && !channelInput.getValue().equals(channelShortName)) {
            channelInput.setValue(channelShortName);
        }
        if (antDlInput != null && !antDlInput.isFocused() && !antDlInput.getValue().equals(channelShortName)) {
            antDlInput.setValue(channelShortName);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (iff != null && iff.clickDigits(this, mx, my)) return true;
        if (inAntArea(mx, my)) {
            // ANT 页盖住 PPI：不再落到 SLEW/体积/PPI 点选
            if (RadarFieldFocus.click(this, mx, my, button, fieldBoxes())) return true;
            if (ant != null && ant.click(mx, my, button, antBottom())) return true;
            return super.mouseClicked(mx, my, button);
        }
        if (button == 0 && volAzX >= 0 && my >= slewY && my <= slewY + 12) {
            if (mx >= volAzX && mx <= volAzX + volW) {
                HudRadarScope.cycleVolume(menu.getBlockPos(), true);
                return true;
            }
            if (mx >= volElX && mx <= volElX + volElW) {
                HudRadarScope.cycleVolume(menu.getBlockPos(), false);
                return true;
            }
        }
        if (button == 0 && slewW > 0 && mx >= slewX && mx <= slewX + slewW && my >= slewY && my <= slewY + 12) {
            boolean next = !scanAuto;
            scanAuto = next;
            RadarAddonNetwork.INSTANCE.sendToServer(new SetAirborneModePacket(
                    menu.getBlockPos(), next ? "SCAN_AUTO" : "SCAN_MAN", scrScanAngle, scrScanEl, true));
            return true;
        }
        if (RadarFieldFocus.click(this, mx, my, button, fieldBoxes())) {
            return true;
        }
        if (button == 1 && mx >= ppiX && mx <= ppiX + ppiSize && my >= ppiY && my <= ppiY + ppiSize) {
            cycleFormat();
            return true;
        }
        if (button == 0 && mx >= ppiX && mx <= ppiX + ppiSize && my >= ppiY && my <= ppiY + ppiSize
                && format != Format.AZEL) {
            Vec3 radarPos = lastReceivedRadarWorldPos.lengthSqr() > 0
                    ? lastReceivedRadarWorldPos : Vec3.atCenterOf(menu.getBlockPos());
            SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(menu.getBlockPos());
            if (feed != null) feed.displayRange = rangeMeters;
            double useRange = feed != null ? AirbornePpiGeom.rangeMeters(feed) : rangeMeters;
            float ownHdg = AirbornePpiGeom.ownHeadingDeg(Minecraft.getInstance().level, menu.getBlockPos());
            int plotSize = format == Format.ATTK ? ppiSize - 44 : ppiSize;
            int plotY = format == Format.ATTK ? ppiY + 40 : ppiY;
            if (mx > ppiX + plotSize || my < plotY || my > plotY + plotSize) return true;
            int[] ori = GuiPpiBlit.airborneOrigin(plotSize, feed);
            int cx = ppiX + ori[0];
            int cy = plotY + ori[1];
            int R = ori[2];
            double s = R / useRange;
            int[] xy = new int[2];
            long bestId = 0;
            double bestDist = Double.MAX_VALUE;
            for (var t : targets) {
                if (!AirborneContactView.selectable(t, feed)) continue;
                Vec3 observed = AirborneContactView.position(t, feed);
                if (observed == null) continue;
                double relX = observed.x - radarPos.x, relZ = observed.z - radarPos.z;
                if (!AirbornePpiGeom.inPpiView(feed, t.shipId(), relX, relZ, ownHdg)) continue;
                AirbornePpiGeom.toPixels(relX, relZ, ownHdg, s, cx, cy, xy);
                if (xy[0] < ppiX || xy[0] >= ppiX + plotSize || xy[1] < plotY || xy[1] >= plotY + plotSize) continue;
                if ((xy[0] - cx) * (xy[0] - cx) + (xy[1] - cy) * (xy[1] - cy) > R * R) continue;
                double d = Math.hypot(mx - xy[0], my - xy[1]);
                if (d < bestDist && d <= 14.0) {
                    bestDist = d;
                    bestId = t.shipId();
                }
            }
            if (bestId != 0) {
                AirborneRadarTarget hit = findTarget(bestId);
                if (hit != null && hit.iffFriend()) {
                    iffFlashUntil = System.currentTimeMillis() + 600;
                    return true;
                }
                RadarAddonNetwork.INSTANCE.sendToServer(new LockAirborneTargetPacket(menu.getBlockPos(), bestId));
                return true;
            }
            if (mode == AirborneRadarBlockEntity.AirborneMode.SCR) {
                float angle = AirbornePpiGeom.screenDeltaToWorldHeading(mx - cx, my - cy, ownHdg);
                RadarAddonNetwork.INSTANCE.sendToServer(new SetAirborneModePacket(menu.getBlockPos(), "SCR", angle, scrScanEl, true));
                return true;
            }
        }
        if (button == 0 && mx >= attkX && mx <= attkX + attkW && my >= attkY && my <= attkY + attkH) {
            RadarAddonNetwork.INSTANCE.sendToServer(new LockAirborneTargetPacket(menu.getBlockPos(), 0L));
            return true;
        }
        int row = AirborneContactStyle.tableRowAt(my, trkY, TRK_LH, TRK_LINES);
        if (mx >= trkX && mx < trkX + trkW && row >= 0) {
            int idx = row + scrollOffset;
            if (idx >= 0 && idx < candidates.size()) {
                selectedIndex = idx;
                rowGlowUntil = System.currentTimeMillis() + 80L;
                long sid = candidates.get(idx);
                if (button == 1) {
                    RadarAddonNetwork.INSTANCE.sendToServer(new RemoveCandidatePacket(menu.getBlockPos(), sid));
                    return true;
                }
                AirborneRadarTarget info = findTarget(sid);
                if (info != null && info.iffFriend()) {
                    iffFlashUntil = System.currentTimeMillis() + 600;
                    return true;
                }
                if (!AirborneContactView.selectable(info, SensorFeedCache.getAirborne(menu.getBlockPos()))) return true;
                RadarAddonNetwork.INSTANCE.sendToServer(new LockAirborneTargetPacket(menu.getBlockPos(), sid));
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (candidates.size() > TRK_LINES) {
            scrollOffset = (int) Math.max(0, Math.min(candidates.size() - TRK_LINES, scrollOffset - delta));
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == 257 || key == 335) && iff != null && iff.box != null && iff.box.isFocused()) {
            commitIff();
            return true;
        }
        if (RadarFieldFocus.keyPressed(this, key, scan, mods, fieldBoxes())) {
            return true;
        }
        boolean typing = (iff != null && iff.box != null && iff.box.isFocused())
                || (channelInput != null && channelInput.isFocused())
                || (ant != null && ant.input.isFocused())
                || (antDlInput != null && antDlInput.isFocused());
        if (!typing && KeyBindings.HUD_CUE_LOCK.matches(key, scan)) {
            long sid = 0L;
            if (selectedIndex >= 0 && selectedIndex < candidates.size()) sid = candidates.get(selectedIndex);
            if (sid != 0L) {
                RadarAddonNetwork.INSTANCE.sendToServer(new LockAirborneTargetPacket(menu.getBlockPos(), sid));
            } else if (this.minecraft != null) {
                HudRadarScope.cueOrLock(this.minecraft, menu.getBlockPos());
            }
            return true;
        }
        if (!typing && (KeyBindings.HUD_SCAN_UP.matches(key, scan) || KeyBindings.HUD_SCAN_DOWN.matches(key, scan))) {
            float step = KeyBindings.HUD_SCAN_UP.matches(key, scan) ? 5f : -5f;
            scrScanEl = com.yourname.radaraddon.radar.AirborneScanRaster.clampCenterEl(scrScanEl + step);
            HudRadarScope.slewScanEl(menu.getBlockPos(), step);
            return true;
        }
        if (!typing && KeyBindings.HUD_SCAN_WIDTH.matches(key, scan)) {
            HudRadarScope.cycleVolume(menu.getBlockPos(), true);
            return true;
        }
        if (!typing && KeyBindings.HUD_SCAN_HEIGHT.matches(key, scan)) {
            HudRadarScope.cycleVolume(menu.getBlockPos(), false);
            return true;
        }
        if (KeyBindings.HUD_STORE_PREV.matches(key, scan)) {
            cycleStores(-1);
            return true;
        }
        if (KeyBindings.HUD_STORE_NEXT.matches(key, scan)) {
            cycleStores(1);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private void cycleStores(int dir) {
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(menu.getBlockPos());
        List<AirbornePylonSnap> pylons = feed != null && feed.pylons != null ? feed.pylons : List.of();
        HudStoresBar.cycle(dir, pylons);
    }

    @Override
    public boolean charTyped(char code, int mods) {
        if (RadarFieldFocus.charTyped(code, mods, fieldBoxes())) {
            return true;
        }
        return super.charTyped(code, mods);
    }

    private EditBox[] fieldBoxes() {
        return new EditBox[]{iff != null ? iff.box : null, channelInput, ant != null ? ant.input : null, antDlInput};
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        RadarFieldFocus.tick(fieldBoxes());
        layoutIffWidgets();
        pullIffFromBe();
    }

    private void layoutIffWidgets() {
        if (iff == null) return;
        iff.layout(this.trkX, this.attkY + this.attkH + 2);
    }

    private int currentIffCode() {
        // AR-2: the radar picture carries the ship's IFF code; the client block copy of a shipyard radar never
        // gets a block update and showed the old code after SET.
        var feed = com.yourname.radaraddon.client.display.SensorFeedCache.getAirborne(menu.getBlockPos());
        if (feed != null && feed.fromRadar && feed.scan != null && feed.updatedAtMs > 0) return feed.scan.ownIff;
        if (minecraft != null && minecraft.level != null) {
            var be = minecraft.level.getBlockEntity(menu.getBlockPos());
            if (be instanceof AirborneRadarBlockEntity air) return air.getIffCode();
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

    @Override protected void renderBg(GuiGraphics g, float pt, int mx, int my) {}
    @Override protected void renderLabels(GuiGraphics g, int mx, int my) {}

    public void updateAntennaDirectory(AntennaDirectoryPacket pkt) {
        if (ant != null) ant.update(pkt);
    }

    @Override
    public void removed() {
        AntennaBindClient.setOpen(null);
        com.yourname.radaraddon.client.ShaderPipelineCompat.restoreAfterGui();
        super.removed();
    }

    private void hydrateFromCache() {
        SensorFeedCache.AirborneFeed f = SensorFeedCache.getAirborne(menu.getBlockPos());
        if (f == null) return;
        rangeMeters = AirborneDisplayRange.snap(f.displayRange, AirborneContactView.rangeExtent(f));
        f.displayRange = rangeMeters;
        powerKnown = true;
        lastReceivedRadarWorldPos = f.radarPos;
        targets = new ArrayList<>(f.targets);
        lockedShipIds = new ArrayList<>(f.lockedShipIds);
        primaryLockedId = f.primaryLockedId;
        missiles = new ArrayList<>(f.missiles);
        powered = f.powered;
        mode = f.mode;
        scrScanAngle = f.scrScanAngle;
        scrScanEl = f.scrScanEl;
        scanAuto = f.scanAuto;
        burnThrough = f.burnThrough;
        long selectedCandidate = selectedIndex >= 0 && selectedIndex < candidates.size()
                ? candidates.get(selectedIndex) : 0L;
        candidates = new ArrayList<>(f.candidates);
        scrollOffset = AirborneContactStyle.tableOffset(scrollOffset, candidates.size(), TRK_LINES);
        selectedIndex = AirborneContactStyle.tableSelection(selectedCandidate, candidates);
        threatDirection = f.threatDirection;
        isLocked = f.illuminated;
        missileThreatDir = f.missileThreatDir;
        missileThreatActive = f.missileThreatActive;
        if (f.guidanceMode != null && !f.guidanceMode.isEmpty()) {
            guidanceMode = GuidanceMode.fromString(f.guidanceMode);
        }
        headTrackEnabled = f.headTrackEnabled;
        hasLinkedLaserPod = f.hasLinkedLaserPod;
        eoLockId = f.scan != null ? f.scan.eoLockId : 0L;
        if (f.scan != null) {
            volAzHalf = f.scan.userAzHalf;
            volElHalf = f.scan.userElHalf;
        }
        targetPos = f.targetPos;
        targetVel = f.targetVel;
        targetDistance = f.targetDistance;
    }
}
