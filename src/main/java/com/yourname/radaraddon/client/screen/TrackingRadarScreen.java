package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.DataLinkRegistry;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.menu.TrackingRadarMenu;
import com.yourname.radaraddon.network.FcrStrikeStatusPacket;
import com.yourname.radaraddon.network.FcrWeaponActionPacket;
import com.yourname.radaraddon.network.FcrWeaponListEntry;
import com.yourname.radaraddon.network.LockShipPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RemoveFromQueuePacket;
import com.yourname.radaraddon.network.RequestSyncPacket;
import com.yourname.radaraddon.network.DataLinkStatusPacket;
import com.yourname.radaraddon.network.AntennaBindPacket;
import com.yourname.radaraddon.network.AntennaDirectoryPacket;
import com.yourname.radaraddon.network.CycleDataLinkPacket;
import com.yourname.radaraddon.network.SetDataLinkChannelPacket;
import com.yourname.radaraddon.network.SetRadarModePacket;
import com.yourname.radaraddon.network.SetGuidanceModePacket;
import com.yourname.radaraddon.network.SetIffCodePacket;
import com.yourname.radaraddon.network.SetAntennaCallsignPacket;
import com.yourname.radaraddon.network.TogglePowerPacket;
import com.yourname.radaraddon.client.AntennaBindClient;
import com.yourname.radaraddon.client.display.FcrBarrelFeedCapture;
import com.yourname.radaraddon.client.display.FcrBarrelView;
import com.yourname.radaraddon.client.display.FcrStrikeTrack;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.hmd.StoresLoadGlyphs;
import com.yourname.radaraddon.client.hmd.StoresVisuals;
import com.yourname.radaraddon.network.FcrSaContact;
import com.yourname.radaraddon.vs2.ShipEchoProjector;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import com.yourname.radaraddon.network.AntennaDirectoryRow;
import com.yourname.radaraddon.network.DataLinkStatusRow;

/**
 * 火控终端（军用 CIC 风格）：左密读出 / 中大态势 PPI + 下回波条 / 右窄队列 / 底软键。
 */
public class TrackingRadarScreen extends AbstractContainerScreen<TrackingRadarMenu> {

public boolean powered = true;
public long lockedShipId = 0L;
public double antennaAngle = 0.0;
public Vec3 targetPos = Vec3.ZERO;
public Vec3 targetVel = Vec3.ZERO;
public double targetDistance = 0.0;
public boolean burnThrough = false;
public double targetDx = 0;
public double targetDy = 0;
public double targetDz = 0;
public byte[] echoSide = new byte[0];
public byte[] echoTop = new byte[0];
public boolean echoComplete = false;
public float echoProgress = 0f;
public int echoGridW = 64;
public int echoGridH = 48;

public String dataLinkChannel = "";
public boolean dataLinkActive = false;
public boolean dataLinkAuto = true;
public List<DataLinkStatusRow> linkDir = new ArrayList<>();
public List<AntennaDirectoryRow> antRows = new ArrayList<>();
private boolean antPage;
private boolean antLost;
private byte antBindResult;
private boolean antRemoteRf;
private int antSelected = -1;
private EditBox antCsInput;
private Button antCsSet;
private Button antCsShare;
private Button antCsExcl;
public List<Long> targetQueue = new ArrayList<>();
public List<Long> radarSourceIds = new ArrayList<>();
private int selectedTargetIndex = -1;
private int hoverQueueIndex = -1;

public boolean warmingUp = false;
public int warmUpTicks = 0;
public boolean coolingDown = false;
public int coolDownTicks = 0;
public String manualShortName = "";
private int linkRosterX, linkRosterY, linkRosterW;
private static final int LINK_ROW_H = 10;
private Button powerButton;
private Button guidanceButton;

public RadarBand lastReceivedBand = RadarBand.X;
public TrackingRadarBlockEntity.TrackMode lastReceivedTrackMode = TrackingRadarBlockEntity.TrackMode.STT;
public int lastReceivedBandCooldown = 0;
public float lastReceivedFreqGHz = 9.5f;
public float lastReceivedFeedHpbw = 90f;
public int lastReceivedApW = 1;
public int lastReceivedApH = 1;
public GuidanceMode guidanceMode = GuidanceMode.PROPORTIONAL;
public float inboundCpa = -1f;
public float inboundCpaSec = -1f;
public float trackQuality = 0f;
public boolean jamHint = false;
public int settleRemain = 0;
public int missCount = 0;
public int ownIffCode = 0;
public boolean lockedIffFriend = false;

public float ownHeadingDeg = 90f;
public float lockRelX, lockRelY, lockRelZ;
public List<FcrSaContact> queueContacts = new ArrayList<>();
public List<FcrSaContact> inboundContacts = new ArrayList<>();
private int rangeMode = 0;
private final ArrayDeque<float[]> lockGlow = new ArrayDeque<>();
private long lastGlowMs = 0L;

private boolean echoVisible = true;
private RadarEchoPainter.ViewMode echoView = RadarEchoPainter.ViewMode.SIDE;
private float echoZoom = RadarEchoPainter.ZOOM_DEFAULT;
private long lockAnimShipId = 0L;
private long lockAnimStartMs = 0L;
private IffXpdrPanel iff;
private final float[] qHist = new float[48];
private int qHistHead = 0;

/** 本船武器清单 / 打击读条 */
public List<FcrWeaponListEntry> weapons = new ArrayList<>();
private final java.util.ArrayList<Integer> weaponGroupCount = new java.util.ArrayList<>();
private int selectedWeapon = -1;
private int weaponScroll = 0;
private int weaponPollTicks = 0;
private String strikeLabel = "";
private long strikeTargetId = 0L;
private float strikeEtaSec = 0f;
private long strikeStartMs = 0L;
private byte strikeResult = -2; // -2 none, -1 inflight, 0 miss, 1 hit
private long strikeClearAtMs = 0L;
private long strikeAwayFlashUntil = 0L;
/** 服务端按弹药真实距离同步的进度/剩余；&lt;0 表示仅用本地时钟 */
private float strikeServerProgress = -1f;
private float strikeServerRemain = -1f;
private long strikeServerRemainAtMs = 0L;
/** 打击过程中缓存目标相对位置，避免解锁后导弹视效瞬间消失 */
private Vec3 strikeRelCache = null;
private double strikeDispRCache = 800;
/** HIT 时回波尚未就绪则延后生成损伤闪烁 */
private long pendingDamageSeed = 0L;
private float pendingImpactAlong = -1f;
private float pendingImpactElev = -1f;
private float pendingImpactBeam = -1f;
private int softBandX, softModeX, softViewX, softY, softH;

private static final int C_ACCENT = RadarWorkstationUi.MIL_PHOS;
private static final int C_TEXT = RadarWorkstationUi.MIL_TEXT;
private static final int C_WARN = RadarWorkstationUi.MIL_WARN;
private static final int C_GREEN = RadarWorkstationUi.MIL_PHOS;

/** 自适应布局（相对 leftPos/topPos） */
private int COL_LEFT_W = 128;
private int SA_X = 136;
private int SA_Y = 22;
private int SA_SIZE = 220;
private int ECHO_X = 360;
private int ECHO_Y = 22;
private int ECHO_W = 120;
private int ECHO_H = 140;
private int WEAP_X = 360;
private int WEAP_Y = 22;
private int WEAP_W = 160;
private int QUEUE_X = 490;
private int QUEUE_Y = 22;
private int QUEUE_W = 60;
private int QUEUE_LINES = 14;
private int QUEUE_LH = 11;
private int SOFT_Y = 300;

public TrackingRadarScreen(TrackingRadarMenu menu, Inventory inv, Component title) {
    super(menu, inv, title);
    this.imageWidth = 580;
    this.imageHeight = 340;
}

public TrackingRadarMenu getMenu() { return this.menu; }

private void applyLayout() {
    int[] wh = RadarGuiTheme.fitWindow(this.width, this.height, 0.97f, 580, 340);
    this.imageWidth = wh[0];
    this.imageHeight = wh[1];
    int softH = 48;
    SOFT_Y = this.imageHeight - softH;
    COL_LEFT_W = Math.max(96, Math.min(118, this.imageWidth / 7));
    // 右列只放 QUEUE+ENGAGE；中缝留给 WEAPONS
    QUEUE_W = Math.max(96, Math.min(118, this.imageWidth / 6));
    QUEUE_X = this.imageWidth - QUEUE_W - 6;
    SA_Y = 18;
    SA_X = COL_LEFT_W + 4;
    int gap = 6;
    int midAvail = QUEUE_X - SA_X - gap;
    // WEAPONS 至少占中缝 ~38%，其余给 SA/PROF
    WEAP_W = Math.max(140, Math.min(220, midAvail * 42 / 100));
    int saBudget = midAvail - WEAP_W - gap;
    int availH = SOFT_Y - SA_Y - 4;
    ECHO_H = Math.max(72, Math.min(110, availH / 3));
    SA_SIZE = Math.min(saBudget, availH - ECHO_H - 14);
    SA_SIZE = Math.max(140, SA_SIZE);
    // 若高度限制了 SA，把省下的横向空间并入 WEAPONS
    int leftover = saBudget - SA_SIZE;
    if (leftover > 8) {
        WEAP_W += leftover;
    }
    WEAP_X = SA_X + SA_SIZE + gap;
    WEAP_Y = SA_Y;
    ECHO_X = SA_X;
    ECHO_W = SA_SIZE;
    ECHO_Y = SA_Y + SA_SIZE + 12;
    QUEUE_Y = SA_Y;
    QUEUE_LINES = Math.max(5, Math.min(10, (SOFT_Y - QUEUE_Y - 90) / QUEUE_LH));
}

@Override
protected void init() {
    applyLayout();
    super.init();

    int by = this.topPos + SOFT_Y + 4;
    int cy = this.topPos + SOFT_Y + 24;
    int sx = this.leftPos + 6;
    int bh = 16;
    softY = by - 2;
    softH = 20;
    softBandX = sx + 178;
    softModeX = sx + 252;
    softViewX = sx + 318;

    powerButton = new RadarGuiTheme.StyledButton(sx, by, 36, bh,
            Component.literal(powered ? "PWR" : "OFF"),
            btn -> RadarAddonNetwork.INSTANCE.sendToServer(new TogglePowerPacket(menu.getBlockPos(), !(powered || warmingUp))));
    this.addRenderableWidget(powerButton);

    this.addRenderableWidget(new RadarGuiTheme.StyledButton(sx + 40, by, 40, bh,
            Component.literal("ULK"),
            btn -> RadarAddonNetwork.INSTANCE.sendToServer(new LockShipPacket(menu.getBlockPos(), 0L))));

    this.addRenderableWidget(new RadarGuiTheme.StyledButton(sx + 84, by, 40, bh,
            Component.literal("DEL"),
            btn -> {
                if (selectedTargetIndex >= 0 && selectedTargetIndex < targetQueue.size()) {
                    long shipId = targetQueue.get(selectedTargetIndex);
                    RadarAddonNetwork.INSTANCE.sendToServer(new RemoveFromQueuePacket(menu.getBlockPos(), shipId));
                    selectedTargetIndex = -1;
                }
            }));

    guidanceButton = new RadarGuiTheme.StyledButton(sx + 128, by, 48, bh,
            Component.literal(guidanceMode.shortLabel()),
            btn -> {
                GuidanceMode next = guidanceMode.next();
                guidanceMode = next;
                btn.setMessage(Component.literal(next.shortLabel()));
                RadarAddonNetwork.INSTANCE.sendToServer(new SetGuidanceModePacket(menu.getBlockPos(), next.name(), true));
            });
    this.addRenderableWidget(guidanceButton);

    this.addRenderableWidget(new RadarGuiTheme.SelectableButton(sx + 254, by, 30, bh,
            Component.literal("STT"), b -> RadarAddonNetwork.INSTANCE.sendToServer(new SetRadarModePacket(menu.getBlockPos(), "STT", true)),
            () -> lastReceivedTrackMode == TrackingRadarBlockEntity.TrackMode.STT));
    this.addRenderableWidget(new RadarGuiTheme.SelectableButton(sx + 286, by, 30, bh,
            Component.literal("TWS"), b -> RadarAddonNetwork.INSTANCE.sendToServer(new SetRadarModePacket(menu.getBlockPos(), "TWS", true)),
            () -> lastReceivedTrackMode == TrackingRadarBlockEntity.TrackMode.TWS));

    this.addRenderableWidget(new RadarGuiTheme.SelectableButton(sx + 320, by, 36, bh,
            Component.literal("ECHO"), b -> echoVisible = !echoVisible, () -> echoVisible));
    this.addRenderableWidget(new RadarGuiTheme.SelectableButton(sx + 358, by, 36, bh,
            Component.literal("SIDE"), b -> echoView = RadarEchoPainter.ViewMode.SIDE,
            () -> echoView == RadarEchoPainter.ViewMode.SIDE));
    this.addRenderableWidget(new RadarGuiTheme.SelectableButton(sx + 396, by, 36, bh,
            Component.literal("TOP"), b -> echoView = RadarEchoPainter.ViewMode.TOP,
            () -> echoView == RadarEchoPainter.ViewMode.TOP));
    this.addRenderableWidget(new RadarGuiTheme.StyledButton(sx + 436, by, 40, bh,
            Component.literal(rangeLabel()),
            btn -> {
                rangeMode = (rangeMode + 1) % 4;
                btn.setMessage(Component.literal(rangeLabel()));
            }));

    this.addRenderableWidget(new RadarGuiTheme.SelectableButton(sx, cy, 40, 14,
            Component.literal("AUTO"),
            btn -> RadarAddonNetwork.INSTANCE.sendToServer(new SetDataLinkChannelPacket(menu.getBlockPos(), "__AUTO__")),
            () -> dataLinkAuto));
    this.addRenderableWidget(new RadarGuiTheme.StyledButton(sx + 42, cy, 32, 14,
            Component.literal("CYC"),
            btn -> RadarAddonNetwork.INSTANCE.sendToServer(new CycleDataLinkPacket(menu.getBlockPos()))));
    this.addRenderableWidget(new RadarGuiTheme.SelectableButton(sx + 78, cy, 32, 14,
            Component.literal("ANT"),
            btn -> {
                antPage = !antPage;
                RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos()));
            },
            () -> antPage));

    this.iff = new IffXpdrPanel().create(this.font, this::commitIff);
    this.addRenderableWidget(this.iff.box);
    this.addRenderableWidget(this.iff.setBtn);
    this.addRenderableWidget(this.iff.clrBtn);

    RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos()));
    requestWeapons();
    this.antCsInput = new EditBox(this.font, this.leftPos + QUEUE_X, this.topPos + QUEUE_Y - 2, 48, 12, Component.literal("DISH ID"));
    this.antCsInput.setMaxLength(8);
    this.antCsInput.visible = false;
    RadarFieldFocus.style(this.antCsInput, "ID");
    this.addRenderableWidget(this.antCsInput);
    this.antCsSet = new RadarGuiTheme.StyledButton(this.leftPos + QUEUE_X + 50, this.topPos + QUEUE_Y - 2, 28, 12,
            Component.literal("SET"),
            btn -> {
                if (antSelected >= 0 && antSelected < antRows.size()) {
                    RadarAddonNetwork.INSTANCE.sendToServer(new SetAntennaCallsignPacket(
                            menu.getBlockPos(), antRows.get(antSelected).pos(), antCsInput.getValue().trim()));
                }
            });
    this.antCsSet.visible = false;
    this.addRenderableWidget(this.antCsSet);
    this.antCsShare = new RadarGuiTheme.StyledButton(this.leftPos + QUEUE_X + 80, this.topPos + QUEUE_Y - 2, 28, 12,
            Component.literal("SHR"),
            btn -> AntennaBindUi.sendCallsign(menu.getBlockPos(), antCsInput.getValue(), AntennaBindPacket.SHARE));
    this.antCsShare.visible = false;
    this.addRenderableWidget(this.antCsShare);
    this.antCsExcl = new RadarGuiTheme.StyledButton(this.leftPos + QUEUE_X + 110, this.topPos + QUEUE_Y - 2, 28, 12,
            Component.literal("EXC"),
            btn -> AntennaBindUi.sendCallsign(menu.getBlockPos(), antCsInput.getValue(), AntennaBindPacket.EXCL));
    this.antCsExcl.visible = false;
    this.addRenderableWidget(this.antCsExcl);
    AntennaBindClient.setOpen(menu.getBlockPos());
}

@Override
public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    if (com.yourname.radaraddon.client.ClientDisconnectGuard.closeIfSessionGone()) return;
    hydrateFromCache();
    this.renderBackground(g);
    RadarWorkstationUi.drawMilFrame(g, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);

    String title = "FCR  " + rfTitle()
            + (ownIffCode > 0 ? "  IFF " + String.format("%04d", ownIffCode) : "");
    g.drawString(this.font, title, this.leftPos + 8, this.topPos + 4, RadarWorkstationUi.MIL_PHOS, false);
    RadarGuiTheme.drawLamp(g, this.leftPos + this.imageWidth - 28, this.topPos + 5, 5,
            warmingUp ? RadarGuiTheme.C_AMBER : (powered ? C_GREEN : C_WARN), powered || warmingUp);
    RadarGuiTheme.drawLamp(g, this.leftPos + this.imageWidth - 18, this.topPos + 5, 5, C_GREEN, dataLinkActive);
    if (iff != null) {
        iff.layout(this.leftPos + 120, this.topPos + SOFT_Y + 23);
        iff.syncFrom(ownIffCode);
        iff.draw(g, this.font, ownIffCode);
    }

    RadarWorkstationUi.drawSoftKeyRail(g, this.leftPos + 2, this.topPos + SOFT_Y - 2,
            this.imageWidth - 4, this.imageHeight - SOFT_Y + 2);

    boolean live = powered || warmingUp || coolingDown;
    applyWidgetPowerVisibility(live);

    if (!live) {
        RadarWorkstationUi.drawStandbyOverlay(g, this.font,
                this.leftPos + 4, this.topPos + 18, this.imageWidth - 8, SOFT_Y - 20,
                false, false, 0f, "FCR OFFLINE");
        super.render(g, mouseX, mouseY, partialTick);
        updatePowerButtonLabel();
        return;
    }

    if (warmingUp || coolingDown) {
        float prog = warmingUp ? (1.0f - warmUpTicks / 60.0f) : (coolDownTicks / 100.0f);
        RadarWorkstationUi.drawStandbyOverlay(g, this.font,
                this.leftPos + 4, this.topPos + 18, this.imageWidth - 8, SOFT_Y - 20,
                coolingDown, warmingUp, prog,
                warmingUp ? "SPINNING UP…" : "COOLING…");
        super.render(g, mouseX, mouseY, partialTick);
        updatePowerButtonLabel();
        return;
    }

    if (!VS2ReflectionHelper.isVS2Present()) {
        g.drawCenteredString(this.font, "NO VS2", this.leftPos + imageWidth / 2, this.topPos + 26, C_WARN);
        super.render(g, mouseX, mouseY, partialTick);
        updatePowerButtonLabel();
        return;
    }

    // C10-3 底栏分组框：馈源波段只读 / 模式 / 视图
    RadarWorkstationUi.drawGroupBox(g, this.font, softBandX - 2, softY, 72, softH, "RF");
    String rf = String.format("%s %.1f 由馈源决定", lastReceivedBand != null ? lastReceivedBand.code : "S",
            lastReceivedFreqGHz);
    g.drawString(this.font, rf, softBandX + 4, softY + 6, RadarWorkstationUi.MIL_PHOS, false);
    RadarWorkstationUi.drawGroupBox(g, this.font, softModeX - 2, softY, 64, softH, "MODE");
    RadarWorkstationUi.drawGroupBox(g, this.font, softViewX - 2, softY, 116, softH, "VIEW");
    RadarWorkstationUi.drawGroupBox(g, this.font, this.leftPos + 4, softY, softBandX - this.leftPos - 8, softH, "ACT");
    int statusX = softViewX + 120;
    int statusW = this.leftPos + this.imageWidth - 8 - statusX;
    if (statusW > 80) {
        RadarWorkstationUi.drawGroupBox(g, this.font, statusX, softY, statusW, softH, "WPN");
        String wpnLine;
        if (strikeActive()) {
            var inflight = toiInflight();
            if (inflight != null) {
                wpnLine = String.format("TTG %.1fs %s", strikeRemainSec(),
                        trimToWidth(inflight.label != null && !inflight.label.isEmpty()
                                ? inflight.label : strikeLabel, statusW - 70));
            } else {
                wpnLine = strikeResult == 1 ? "命中 " : "未命中 ";
                wpnLine += trimToWidth(strikeLabel, statusW - 40);
            }
            g.drawString(this.font, wpnLine, statusX + 6, softY + 4, RadarWorkstationUi.MIL_AMBER, false);
            if (inflight != null) {
                RadarGuiTheme.drawProgressBar(g, statusX + 6, softY + 14, statusW - 12, 5, 0xFFE8A830, strikeProgress());
            }
        } else if (selectedWeapon >= 0 && selectedWeapon < weapons.size()) {
            wpnLine = formatWeaponName(weapons.get(selectedWeapon),
                    selectedWeapon < weaponGroupCount.size() ? weaponGroupCount.get(selectedWeapon) : 1);
            g.drawString(this.font, trimToWidth(wpnLine, statusW - 10),
                    statusX + 6, softY + 8, RadarWorkstationUi.MIL_TEXT, false);
        } else if (!weapons.isEmpty()) {
            g.drawString(this.font, weapons.size() + " 槽位",
                    statusX + 6, softY + 8, RadarWorkstationUi.MIL_TEXT, false);
        } else {
            g.drawString(this.font, "无武器",
                    statusX + 6, softY + 8, RadarWorkstationUi.MIL_MUTED, false);
        }
    }

    updateHover(mouseX, mouseY);
    updateLockAnim();

    drawLeftStatus(g);
    drawSituationPpi(g);
    drawEchoPanel(g);
    if (antPage) {
        drawAntennaPage(g);
    } else {
        drawTargetQueue(g);
    }
    if (antCsInput != null) {
        antCsInput.visible = antPage;
        antCsInput.setX(this.leftPos + WEAP_X);
        antCsInput.setY(this.topPos + QUEUE_Y - 2);
    }
    if (antCsSet != null) {
        antCsSet.visible = antPage;
        antCsSet.setX(this.leftPos + WEAP_X + 50);
        antCsSet.setY(this.topPos + QUEUE_Y - 2);
    }
    if (antCsShare != null) {
        antCsShare.visible = antPage;
        antCsShare.setX(this.leftPos + WEAP_X + 80);
        antCsShare.setY(this.topPos + QUEUE_Y - 2);
    }
    if (antCsExcl != null) {
        antCsExcl.visible = antPage;
        antCsExcl.setX(this.leftPos + WEAP_X + 110);
        antCsExcl.setY(this.topPos + QUEUE_Y - 2);
    }

    updatePowerButtonLabel();
    if (guidanceButton != null) {
        String expected = guidanceMode.shortLabel();
        if (!guidanceButton.getMessage().getString().equals(expected)) {
            guidanceButton.setMessage(Component.literal(expected));
        }
    }

    super.render(g, mouseX, mouseY, partialTick);
}

private void commitIff() {
    int code = iff != null ? iff.parseCode() : 0;
    ownIffCode = code;
    SensorFeedCache.patchTrackingIff(menu.getBlockPos(), code);
    RadarAddonNetwork.INSTANCE.sendToServer(new SetIffCodePacket(menu.getBlockPos(), code));
}

private void applyWidgetPowerVisibility(boolean live) {
    for (var w : this.renderables) {
        if (w instanceof AbstractWidget aw) {
            if (aw == powerButton || (iff != null && (aw == iff.box || aw == iff.setBtn || aw == iff.clrBtn))) {
                aw.visible = true;
                continue;
            }
            aw.visible = live && powered && !warmingUp && !coolingDown;
        }
    }
    if (powerButton != null) powerButton.visible = true;
}

private void updatePowerButtonLabel() {
    if (powerButton == null) return;
    String expected = (powered || warmingUp) ? "PWR" : "OFF";
    if (!powerButton.getMessage().getString().equals(expected)) {
        powerButton.setMessage(Component.literal(expected));
    }
    powerButton.active = !coolingDown;
}

private void requestWeapons() {
    RadarAddonNetwork.INSTANCE.sendToServer(
            new FcrWeaponActionPacket(menu.getBlockPos(), BlockPos.ZERO, 0));
}

/** 开着 GUI 时每 20 tick 拉一次挂架/注油，不必关界面。 */
private void pollWeapons() {
    if (++weaponPollTicks < 20) return;
    weaponPollTicks = 0;
    requestWeapons();
}

public void onWeaponList(List<FcrWeaponListEntry> entries) {
    String keep = "";
    if (selectedWeapon >= 0 && selectedWeapon < weapons.size()) {
        keep = weaponGroupKey(weapons.get(selectedWeapon));
    }
    java.util.LinkedHashMap<String, FcrWeaponListEntry> grouped = new java.util.LinkedHashMap<>();
    java.util.LinkedHashMap<String, Integer> counts = new java.util.LinkedHashMap<>();
    if (entries != null) {
        for (FcrWeaponListEntry e : entries) {
            if (e == null) continue;
            String key = weaponGroupKey(e);
            counts.merge(key, 1, Integer::sum);
            FcrWeaponListEntry prev = grouped.get(key);
            if (prev == null || (!prev.loaded() && e.loaded())
                    || (e.loaded() && e.fireReady() && !prev.fireReady())) {
                grouped.put(key, e);
            }
        }
    }
    this.weapons = new ArrayList<>(grouped.values());
    weaponGroupCount.clear();
    for (String key : grouped.keySet()) {
        weaponGroupCount.add(counts.getOrDefault(key, 1));
    }
    selectedWeapon = 0;
    int i = 0;
    for (FcrWeaponListEntry e : weapons) {
        if (weaponGroupKey(e).equals(keep)) {
            selectedWeapon = i;
            break;
        }
        i++;
    }
    if (weapons.isEmpty()) selectedWeapon = -1;
}

private static String weaponGroupKey(FcrWeaponListEntry e) {
    String call = e.call() == null ? "" : e.call();
    return (e.kind() & 0xFF) + "\0" + call;
}

public void onStrikeStatus(FcrStrikeStatusPacket pkt) {
    if (pkt == null) return;
    this.strikeLabel = pkt.weaponLabel;
    if (pkt.launched && pkt.result < 0) {
        long now = System.currentTimeMillis();
        boolean fresh = this.strikeResult != -1 || this.strikeStartMs <= 0
                || this.strikeTargetId != pkt.targetShipId;
        // 同目标飞行中：progress01>=0 为服务端真实进度同步，勿重置计时器
        boolean midSync = !fresh && pkt.progress01 >= 0f;
        this.strikeTargetId = pkt.targetShipId;
        if (fresh) {
            this.strikeEtaSec = Math.max(0.5f, pkt.etaSec);
            this.strikeStartMs = now;
            this.strikeServerProgress = -1f;
            this.strikeServerRemain = -1f;
            this.strikeServerRemainAtMs = 0L;
            this.strikeAwayFlashUntil = now + 2000L;
        } else if (midSync) {
            this.strikeServerProgress = Math.max(0f, Math.min(1f, pkt.progress01));
            this.strikeServerRemain = Math.max(0f, pkt.etaSec);
            this.strikeServerRemainAtMs = now;
            // 校正本地时钟，使断同步时兜底仍接近服务端
            float elapsed = (now - this.strikeStartMs) / 1000f;
            this.strikeEtaSec = Math.max(0.5f, elapsed + this.strikeServerRemain);
        }
        this.strikeResult = -1;
        this.strikeClearAtMs = 0L;
        if (lockedShipId == pkt.targetShipId && targetDistance > 1) {
            double brg = Math.toRadians(displayAzDeg());
            strikeRelCache = new Vec3(Math.cos(brg) * targetDistance, 0, Math.sin(brg) * targetDistance);
            strikeDispRCache = Math.max(200, Math.min(15000, targetDistance * 1.4 + 100));
        }
    } else if (pkt.result >= 0) {
        this.strikeTargetId = pkt.targetShipId;
        this.strikeResult = pkt.result;
        if (this.strikeStartMs == 0L) this.strikeStartMs = System.currentTimeMillis() - 1;
        this.strikeEtaSec = Math.max(0.01f, this.strikeEtaSec);
        this.strikeServerProgress = pkt.result == 1 ? 1f : this.strikeServerProgress;
        this.strikeServerRemain = 0f;
        this.strikeServerRemainAtMs = System.currentTimeMillis();
        this.strikeClearAtMs = System.currentTimeMillis() + 5000L;
        if (pkt.result == 1) {
            long seed = pkt.targetShipId ^ System.currentTimeMillis();
            if (echoSide != null && echoSide.length > 0 && echoTop != null && echoTop.length > 0) {
                EchoDamageFlash.spawnHitAt(echoSide, echoTop, echoGridW, echoGridH, seed,
                        pkt.impactAlong, pkt.impactElev, pkt.impactBeam);
                pendingDamageSeed = 0L;
            } else {
                pendingDamageSeed = seed;
                pendingImpactAlong = pkt.impactAlong;
                pendingImpactElev = pkt.impactElev;
                pendingImpactBeam = pkt.impactBeam;
            }
        }
    }
}

private float strikeProgress() {
    var inflight = toiInflight();
    if (inflight != null) {
        float p = Math.max(0f, Math.min(0.99f, inflight.progress));
        if (inflight.updatedAtMs > 0L && inflight.remainSec > 0.01f) {
            float drift = (System.currentTimeMillis() - inflight.updatedAtMs) / 1000f;
            float add = Math.min(0.08f, drift / Math.max(inflight.remainSec, 0.5f));
            return Math.max(0f, Math.min(0.99f, p + add));
        }
        return p;
    }
    if (strikeResult == -2) return -1f;
    if (strikeResult >= 0) return 1f;
    if (strikeServerProgress >= 0f) {
        // 包间用本地时钟微推进，避免 PPI 弹点卡顿
        if (strikeServerRemainAtMs > 0 && strikeEtaSec > 0.01f) {
            float drift = (System.currentTimeMillis() - strikeServerRemainAtMs) / 1000f;
            float add = Math.min(0.08f, drift / Math.max(strikeEtaSec, 0.5f));
            return Math.max(0f, Math.min(0.99f, strikeServerProgress + add));
        }
        return strikeServerProgress;
    }
    if (strikeStartMs <= 0 || strikeEtaSec <= 0.01f) return -1f;
    float e = (System.currentTimeMillis() - strikeStartMs) / 1000f;
    return Math.max(0f, Math.min(1f, e / strikeEtaSec));
}

private float strikeRemainSec() {
    var inflight = toiInflight();
    if (inflight != null) {
        float remain = inflight.remainSec;
        if (inflight.updatedAtMs > 0L) {
            remain -= (System.currentTimeMillis() - inflight.updatedAtMs) / 1000f;
        }
        return Math.max(0f, remain);
    }
    if (strikeResult >= 0) return 0f;
    if (strikeServerRemain >= 0f && strikeServerRemainAtMs > 0L) {
        float drift = (System.currentTimeMillis() - strikeServerRemainAtMs) / 1000f;
        return Math.max(0f, strikeServerRemain - drift);
    }
    if (strikeStartMs <= 0) return 0f;
    float e = (System.currentTimeMillis() - strikeStartMs) / 1000f;
    return Math.max(0f, strikeEtaSec - e);
}

private FcrStrikeTrack toiInflight() {
    FcrStrikeTrack best = null;
    for (var s : SensorFeedCache.strikes(menu.getBlockPos())) {
        if (s == null || s.result >= 0) continue;
        if (best == null || s.remainSec < best.remainSec) best = s;
    }
    return best;
}

private boolean strikeActive() {
    if (SensorFeedCache.anyStrikeActive(menu.getBlockPos())) return true;
    return strikeResult == -1 || (strikeResult >= 0 && strikeClearAtMs > System.currentTimeMillis());
}

private void updateHover(int mouseX, int mouseY) {
    hoverQueueIndex = -1;
    int listX = this.leftPos + QUEUE_X;
    int listY = this.topPos + QUEUE_Y;
    if (mouseX >= listX && mouseX <= listX + QUEUE_W
            && mouseY >= listY + 12 && mouseY <= listY + 12 + QUEUE_LINES * QUEUE_LH) {
        int row = (mouseY - (listY + 12)) / QUEUE_LH;
        if (row >= 0 && row < targetQueue.size()) hoverQueueIndex = row;
    }
}

private void updateLockAnim() {
    if (lockedShipId != lockAnimShipId) {
        lockAnimShipId = lockedShipId;
        lockAnimStartMs = lockedShipId != 0 ? System.currentTimeMillis() : 0L;
        echoZoom = RadarEchoPainter.ZOOM_DEFAULT;
    }
}

private float lockBuildProgress() {
    if (lockedShipId == 0 || lockAnimStartMs == 0L) return 1f;
    float t = (System.currentTimeMillis() - lockAnimStartMs) / 800f;
    return Math.max(0f, Math.min(1f, t));
}

private void drawLeftStatus(GuiGraphics g) {
    int lx = this.leftPos + 8;
    int y = this.topPos + 22;
    int lw = 36;

    g.drawString(this.font, "TGT DATA", lx, y, RadarWorkstationUi.MIL_MUTED, false);
    y += 12;

    String ch = "----";
    int dlCol = C_WARN;
    if (!linkDir.isEmpty() || dataLinkActive) {
        for (var r : linkDir) {
            if (r.selected()) {
                ch = r.callsign();
                break;
            }
        }
        if ("----".equals(ch) && manualShortName != null && !manualShortName.isEmpty()) ch = manualShortName;
        if ("----".equals(ch) && dataLinkChannel != null && !dataLinkChannel.isEmpty()) {
            ch = DataLinkRegistry.getShortName(dataLinkChannel);
        }
        dlCol = dataLinkActive ? (dataLinkAuto ? C_GREEN : RadarWorkstationUi.MIL_AMBER) : C_WARN;
    }
    RadarWorkstationUi.drawReadout(g, this.font, lx, y, lw, "DL",
            (dataLinkAuto ? "A " : "M ") + ch, dlCol);
    y += 11;
    linkRosterX = lx;
    linkRosterY = y;
    linkRosterW = Math.max(70, COL_LEFT_W - 14);
    int shown = Math.min(4, linkDir.size());
    if (shown == 0) {
        g.drawString(this.font, "NO TX", lx, y, RadarWorkstationUi.MIL_MUTED, false);
        y += LINK_ROW_H;
    } else {
        for (int i = 0; i < shown; i++) {
            var r = linkDir.get(i);
            int ry = y + i * LINK_ROW_H;
            if (r.selected()) {
                g.fill(lx - 1, ry - 1, lx + linkRosterW, ry + LINK_ROW_H - 1, 0x553CFF6A);
            }
            String line = String.format("%s%s %-4s %2d",
                    r.sameShip() ? "=" : " ", r.kindLabel(), r.callsign(), r.contacts());
            int col = r.selected() ? C_GREEN : (r.sameShip() ? C_TEXT : RadarWorkstationUi.MIL_MUTED);
            g.drawString(this.font, line, lx, ry, col, false);
        }
        y += shown * LINK_ROW_H + 2;
    }
    RadarWorkstationUi.drawReadout(g, this.font, lx, y, lw, "AZ", String.format("%03.0f", displayAzDeg()), C_TEXT);
    y += 11;
    RadarWorkstationUi.drawReadout(g, this.font, lx, y, lw, "MD", lastReceivedTrackMode.name(), C_ACCENT);
    y += 14;

    if (warmingUp || coolingDown) {
        RadarGuiTheme.drawProgressBar(g, lx, y, COL_LEFT_W - 12, 5,
                warmingUp ? 0xFFE8A830 : 0xFFFF6040,
                warmingUp ? 1.0f - warmUpTicks / 60.0f : coolDownTicks / 100.0f);
        y += 10;
    }

    if (lockedShipId != 0) {
        String id = lockedIffFriend ? "F#" + lockedShipId : "#" + lockedShipId;
        if (lockedShipId < 0) id = radarSourceIds.contains(lockedShipId) ? "SRC" : "VIRT";
        RadarWorkstationUi.drawReadout(g, this.font, lx, y, lw, "TK", id, lockedIffFriend ? RadarWorkstationUi.MIL_FRIEND : RadarWorkstationUi.MIL_AMBER);
        y += 11;
        RadarWorkstationUi.drawReadout(g, this.font, lx, y, lw, "RG", String.format("%.0f", targetDistance), C_TEXT);
        y += 11;
        double spd = targetVel != null ? targetVel.length() : 0;
        RadarWorkstationUi.drawReadout(g, this.font, lx, y, lw, "SP", String.format("%.1f", spd), C_TEXT);
        y += 11;
        if (settleRemain > 0) {
            RadarWorkstationUi.drawReadout(g, this.font, lx, y, lw, "ST", String.format("%.1fs", settleRemain / 20.0f), C_WARN);
            y += 11;
        }
        if (missCount > 0) {
            RadarWorkstationUi.drawReadout(g, this.font, lx, y, lw, "MS", missCount + "/3", C_WARN);
            y += 11;
        }
        if (inboundCpa >= 0) {
            RadarWorkstationUi.drawReadout(g, this.font, lx, y, lw, "CPA",
                    inboundCpaSec >= 0 ? String.format("%.0f/%.1f", inboundCpa, inboundCpaSec) : String.format("%.0f", inboundCpa),
                    RadarWorkstationUi.MIL_AMBER);
            y += 11;
        }
        if (burnThrough) {
            RadarWorkstationUi.drawReadout(g, this.font, lx, y, lw, "BT", "YES", C_WARN);
            y += 11;
        }
        if (trackQuality > 0.01f) {
            qHist[qHistHead] = trackQuality;
            qHistHead = (qHistHead + 1) % qHist.length;
            RadarWorkstationUi.drawReadout(g, this.font, lx, y, lw, "Q",
                    String.format("%.0f%%%s", trackQuality * 100, jamHint ? "J" : ""),
                    jamHint ? RadarWorkstationUi.MIL_AMBER : C_GREEN);
            y += 12;
            RadarWorkstationUi.drawQualitySparkline(g, lx, y, COL_LEFT_W - 14, 16, qHist, qHistHead);
        }
    } else {
        RadarWorkstationUi.drawReadout(g, this.font, lx, y, lw, "TK", "----", RadarWorkstationUi.MIL_MUTED);
        y += 11;
        g.drawString(this.font, "SELECT", lx, y, RadarWorkstationUi.MIL_MUTED, false);
        y += 11;
        g.drawString(this.font, "QUEUE", lx, y, RadarWorkstationUi.MIL_MUTED, false);
        y += 11;
    }
    if (strikeActive()) {
        String msl = strikeSummary();
        int col = msl.startsWith("HIT") ? C_GREEN : (msl.startsWith("MISS") ? C_WARN : RadarWorkstationUi.MIL_AMBER);
        RadarWorkstationUi.drawReadout(g, this.font, lx, y, lw, "MSL", msl, col);
    }
}

private void drawSituationPpi(GuiGraphics g) {
    int x = this.leftPos + SA_X;
    int y = this.topPos + SA_Y;
    Vec3 lockedRel = lockedRelVec();
    long now = System.currentTimeMillis();
    if (lockedRel != null) {
        if (now - lastGlowMs > 50) {
            lockGlow.addLast(new float[]{(float) lockedRel.x, (float) lockedRel.z, (float) now});
            lastGlowMs = now;
        }
    }
    while (!lockGlow.isEmpty() && now - lockGlow.peekFirst()[2] > 2500f) {
        lockGlow.removeFirst();
    }

    var strikes = SensorFeedCache.strikes(menu.getBlockPos());
    double dispR = computeDisplayRange(lockedRel, strikes);
    long hoverId = (hoverQueueIndex >= 0 && hoverQueueIndex < targetQueue.size())
            ? targetQueue.get(hoverQueueIndex) : -1L;

    float saBeam = saBeamDeg();
    double fovHalf = Math.max(8.0, Math.min(40.0, lastReceivedFeedHpbw * 0.5));
    int wedge = com.yourname.radaraddon.radar.RadarFeedFx.bandArgb(
            lastReceivedBand != null ? lastReceivedBand : RadarBand.X);
    boolean degraded = false;
    try {
        var be = com.yourname.radaraddon.world.ExistingBlockEntities.get(
                Minecraft.getInstance().level, menu.getBlockPos());
        if (be instanceof TrackingRadarBlockEntity t) {
            degraded = t.hasDegradedCue();
        }
    } catch (Throwable ignored) {
    }
    RadarWorkstationUi.drawSituationSa(g, this.font, x, y, SA_SIZE, saBeam, fovHalf, dispR,
            lockedRel, targetVel, lockedIffFriend, trackQuality, ownHeadingDeg,
            queueContacts, inboundContacts, strikes, lockedShipId, hoverId, wedge, degraded);
    if (jamHint) {
        RadarWorkstationUi.drawJamSnow(g, this.font, x, y, SA_SIZE);
    }

    FcrWeaponListEntry fleetSel = selectedFleetRound();
    if (fleetSel != null && dispR > 1) {
        // Own max / minimum-safe range of the selected fleet round (FCR-W1).
        int cx = x + SA_SIZE / 2;
        int cy = y + SA_SIZE / 2;
        double scale = (SA_SIZE / 2.0 - 2) / dispR;
        HeavySamPanel.ring(g, cx, cy, com.yourname.radaraddon.fleet.FleetRackKinds.maxRange(fleetSel.kind()) * scale,
                x, y, x + SA_SIZE, y + SA_SIZE, 0xC03CFF6A);
        HeavySamPanel.ring(g, cx, cy, com.yourname.radaraddon.fleet.FleetRackKinds.minRange(fleetSel.kind()) * scale,
                x, y, x + SA_SIZE, y + SA_SIZE, 0xC0FFB000);
    }

    if (!lockGlow.isEmpty() && dispR > 1) {
        int cx = x + SA_SIZE / 2;
        int cy = y + SA_SIZE / 2;
        double scale = (SA_SIZE / 2.0 - 2) / dispR;
        for (float[] gl : lockGlow) {
            float age = (now - gl[2]) / 2500f;
            int a = (int) ((1f - age) * 70);
            int gx = cx + (int) (gl[0] * scale);
            int gy = cy + (int) (gl[1] * scale);
            g.fill(gx, gy, gx + 1, gy + 1, (a << 24) | 0x3CFF6A);
        }
    }

    g.drawString(this.font, "SA " + rangeLabel(), x + 4, y + 4, RadarWorkstationUi.MIL_MUTED, false);
    if (System.currentTimeMillis() < strikeAwayFlashUntil) {
        g.drawCenteredString(this.font, "WEAPON AWAY", x + SA_SIZE / 2, y + 14, RadarWorkstationUi.MIL_AMBER);
    }
    if (lockedShipId == 0 && strikes.isEmpty()) {
        g.drawCenteredString(this.font, "NO TRACK", x + SA_SIZE / 2, y + SA_SIZE / 2 - 4, RadarWorkstationUi.MIL_MUTED);
    }
}

private Vec3 lockedRelVec() {
    if (lockedShipId == 0) return null;
    if (Math.hypot(lockRelX, lockRelZ) > 0.5) {
        return new Vec3(lockRelX, lockRelY, lockRelZ);
    }
    if (targetDistance > 1) {
        double brg = Math.toRadians(com.yourname.radaraddon.radar.RadarAntennaMotion.bearingOf(null, (float) antennaAngle));
        return new Vec3(Math.cos(brg) * targetDistance, 0, Math.sin(brg) * targetDistance);
    }
    return null;
}

private float displayAzDeg() {
    return com.yourname.radaraddon.radar.RadarAntennaMotion.wrap360(saBeamDeg());
}

/** STT 照射扇区跟锁定目标方位，不跟搜索天线的瞬时朝向。 */
private float saBeamDeg() {
    Vec3 rel = lockedRelVec();
    if (rel != null) {
        return com.yourname.radaraddon.radar.RadarAntennaMotion.bearingOf(rel, (float) antennaAngle);
    }
    return com.yourname.radaraddon.radar.RadarAntennaMotion.liveOrPacket(
            Minecraft.getInstance().level, menu.getBlockPos(), (float) antennaAngle);
}

private double computeDisplayRange(Vec3 lockedRel, java.util.Collection<FcrStrikeTrack> strikes) {
    if (rangeMode == 1) return 2000;
    if (rangeMode == 2) return 5000;
    if (rangeMode == 3) return 10000;
    double far = 0;
    if (lockedRel != null) far = Math.max(far, Math.hypot(lockedRel.x, lockedRel.z));
    if (queueContacts != null) {
        for (FcrSaContact c : queueContacts) {
            if (c != null) far = Math.max(far, c.horizRange());
        }
    }
    if (inboundContacts != null) {
        for (FcrSaContact c : inboundContacts) {
            if (c != null) far = Math.max(far, c.horizRange());
        }
    }
    if (strikes != null) {
        for (var s : strikes) {
            if (s != null && s.hasRel) far = Math.max(far, Math.hypot(s.relX, s.relZ));
        }
    }
    return Math.max(200, Math.min(15000, far * 1.35 + 80));
}

private String rangeLabel() {
    return switch (rangeMode) {
        case 1 -> "2km";
        case 2 -> "5km";
        case 3 -> "10km";
        default -> "AUTO";
    };
}

private String strikeSummary() {
    var strikes = SensorFeedCache.strikes(menu.getBlockPos());
    FcrStrikeTrack inflight = null;
    FcrStrikeTrack done = null;
    for (var s : strikes) {
        if (s.result < 0) inflight = s;
        else done = s;
    }
    if (inflight != null) {
        int n = 0;
        FcrStrikeTrack soonest = inflight;
        for (var s : strikes) {
            if (s.result < 0) {
                n++;
                if (s.remainSec < soonest.remainSec) soonest = s;
            }
        }
        String t = soonest.remainSec > 0 ? String.format("%.0fs", soonest.remainSec) : "FLY";
        return n > 1 ? n + " " + t : t;
    }
    if (done != null) return done.result == 1 ? "HIT" : "MISS";
    if (strikeResult == 1) return "HIT";
    if (strikeResult == 0) return "MISS";
    return String.format("%.0fs", strikeRemainSec());
}

private void drawEchoPanel(GuiGraphics g) {
    int ex = this.leftPos + ECHO_X;
    int ey = this.topPos + ECHO_Y;
    g.drawString(this.font, "PROF", ex, ey - 10, RadarWorkstationUi.MIL_MUTED, false);

    // 飞行中 / 命中：轮廓框脉冲
    if (strikeActive()) {
        int border = strikeResult == 1 ? RadarWorkstationUi.MIL_PHOS
                : (strikeResult == 0 ? RadarWorkstationUi.MIL_WARN : RadarWorkstationUi.MIL_AMBER);
        g.fill(ex - 2, ey - 2, ex + ECHO_W + 2, ey, border);
        g.fill(ex - 2, ey + ECHO_H, ex + ECHO_W + 2, ey + ECHO_H + 2, border);
        g.fill(ex - 2, ey, ex, ey + ECHO_H, border);
        g.fill(ex + ECHO_W, ey, ex + ECHO_W + 2, ey + ECHO_H, border);
    }

    if (!echoVisible) {
        g.fill(ex, ey, ex + ECHO_W, ey + ECHO_H, 0xFF040A06);
        g.drawCenteredString(this.font, "OFF", ex + ECHO_W / 2, ey + ECHO_H / 2, RadarWorkstationUi.MIL_MUTED);
        return;
    }

    long paintId = lockedShipId;
    double pDx = targetDx, pDy = targetDy, pDz = targetDz;
    double pDist = targetDistance;
    Vec3 pVel = targetVel;
    boolean virtual = lockedShipId < 0;
    boolean preview = false;
    float build = lockBuildProgress();

    if (hoverQueueIndex >= 0 && hoverQueueIndex < targetQueue.size()) {
        long hoverId = targetQueue.get(hoverQueueIndex);
        if (hoverId != lockedShipId) {
            paintId = hoverId;
            virtual = hoverId < 0;
            preview = true;
            build = 1f;
            pDx = 32; pDy = 10; pDz = 18;
            pDist = 0;
            pVel = Vec3.ZERO;
        }
    }

    RadarEchoPainter.paint(g, this.font, ex, ey, ECHO_W, ECHO_H,
            paintId, pDx, pDy, pDz, pDist, pVel, virtual,
            echoView, preview, build, burnThrough && !preview,
            !dataLinkActive && lockedShipId != 0 && !preview,
            preview ? new byte[0] : echoSide,
            preview ? new byte[0] : echoTop,
            echoGridW, echoGridH, echoComplete, echoProgress,
            echoZoom);
}

private void drawAntennaPage(GuiGraphics g) {
    int listX = this.leftPos + WEAP_X;
    int listY = this.topPos + QUEUE_Y + 14;
    int w = this.imageWidth - WEAP_X - 6;
    int bottom = this.topPos + SOFT_Y - 4;
    int h = Math.max(AntennaBindUi.ROW_H * 3, bottom - listY - 4);
    AntennaBindUi.draw(g, this.font, listX, listY, w, h, antRows, antSelected, antLost,
            antBindResult, antRemoteRf);
}

public void updateAntennaDirectory(AntennaDirectoryPacket pkt) {
    this.antRows = pkt.rows != null ? new ArrayList<>(pkt.rows) : new ArrayList<>();
    this.antLost = pkt.lost;
    this.antBindResult = pkt.bindResult;
    this.antRemoteRf = pkt.remoteRf;
    if (antSelected >= antRows.size()) antSelected = antRows.isEmpty() ? -1 : 0;
    if (antSelected < 0) {
        for (int i = 0; i < antRows.size(); i++) {
            if (antRows.get(i).mine()) {
                antSelected = i;
                break;
            }
        }
    }
}

private void drawTargetQueue(GuiGraphics g) {
    drawWeaponsMid(g);

    int listX = this.leftPos + QUEUE_X;
    int listY = this.topPos + QUEUE_Y;
    int listH = QUEUE_LINES * QUEUE_LH + 4;
    int bottom = this.topPos + SOFT_Y - 4;

    g.drawString(this.font, "QUEUE", listX, listY, RadarWorkstationUi.MIL_MUTED, false);
    g.fill(listX - 2, listY + 10, listX + QUEUE_W, listY + 10 + listH, 0xFF040A06);
    g.fill(listX - 2, listY + 10, listX + QUEUE_W, listY + 11, RadarWorkstationUi.MIL_PHOS_DIM);

    if (targetQueue.isEmpty()) {
        g.drawCenteredString(this.font, "EMPTY", listX + QUEUE_W / 2, listY + 10 + listH / 2 - 4, RadarWorkstationUi.MIL_MUTED);
    } else {
        for (int i = 0; i < QUEUE_LINES; i++) {
            if (i >= targetQueue.size()) break;
            long shipId = targetQueue.get(i);
            boolean isLocked = (shipId == lockedShipId);
            boolean isHovered = (i == hoverQueueIndex) || (i == selectedTargetIndex);
            boolean isRadarSource = radarSourceIds.contains(shipId);
            boolean isManual = shipId < 0 && !isRadarSource;

            String text;
            if (isRadarSource) text = "SRC" + Math.abs(shipId);
            else if (isManual) text = "MAN" + Math.abs(shipId);
            else text = "#" + shipId;
            if (isLocked) {
                text = ">" + text + (lockedIffFriend ? " FND" : " HST");
            }

            int rowY = listY + 12 + i * QUEUE_LH;
            if (isHovered) g.fill(listX - 1, rowY - 1, listX + QUEUE_W - 1, rowY + QUEUE_LH - 1, 0x3322AA44);
            int color = isLocked
                    ? (lockedIffFriend ? RadarWorkstationUi.MIL_FRIEND : C_GREEN)
                    : (isRadarSource ? C_WARN : (isManual ? RadarWorkstationUi.MIL_AMBER : C_TEXT));
            if (isLocked) g.fill(listX - 1, rowY - 1, listX + 1, rowY + QUEUE_LH - 1,
                    lockedIffFriend ? RadarWorkstationUi.MIL_FRIEND : C_GREEN);
            g.drawString(this.font, text, listX + 4, rowY, color, false);
        }
    }

    int ey = listY + 10 + listH + 6;
    int engH = Math.max(70, bottom - ey - 4);
    g.drawString(this.font, "ENGAGE", listX, ey, RadarWorkstationUi.MIL_MUTED, false);
    g.fill(listX - 2, ey + 10, listX + QUEUE_W, ey + 10 + engH, 0xFF040A06);
    g.fill(listX - 2, ey + 10, listX + QUEUE_W, ey + 11, RadarWorkstationUi.MIL_PHOS_DIM);
    int tx = listX + 4;
    int ty = ey + 14;
    int lw = 28;
    if (lockedShipId != 0) {
        String id = lockedIffFriend ? "FND#" + lockedShipId : "HST#" + lockedShipId;
        RadarWorkstationUi.drawReadout(g, this.font, tx, ty, lw, "TK", id,
                lockedIffFriend ? RadarWorkstationUi.MIL_FRIEND : RadarWorkstationUi.MIL_AMBER);
        ty += 11;
        RadarWorkstationUi.drawReadout(g, this.font, tx, ty, lw, "AZ", String.format("%03.0f", displayAzDeg()), C_TEXT);
        ty += 11;
        RadarWorkstationUi.drawReadout(g, this.font, tx, ty, lw, "RG", String.format("%.0fm", targetDistance), C_TEXT);
        ty += 11;
        RadarWorkstationUi.drawReadout(g, this.font, tx, ty, lw, "Q",
                String.format("%.0f%%%s", trackQuality * 100, jamHint ? "J" : ""),
                jamHint ? RadarWorkstationUi.MIL_AMBER : C_GREEN);
        ty += 11;
        RadarWorkstationUi.drawReadout(g, this.font, tx, ty, lw, "GD",
                guidanceMode.shortLabel(), C_ACCENT);
        ty += 11;
        RadarWorkstationUi.drawReadout(g, this.font, tx, ty, lw, "DL",
                dataLinkActive ? (dataLinkAuto ? "AUTO" : "MAN") : "LOST",
                dataLinkActive ? C_GREEN : C_WARN);
        if (lockedIffFriend) {
            ty += 12;
            g.drawString(this.font, "HOLD FIRE", tx, ty, 0xFF88AAFF, false);
        }
    } else {
        g.drawString(this.font, "NO LOCK", tx, ty, RadarWorkstationUi.MIL_MUTED, false);
        ty += 12;
        RadarWorkstationUi.drawReadout(g, this.font, tx, ty, lw, "MD", lastReceivedTrackMode.name(), C_ACCENT);
        ty += 11;
        RadarWorkstationUi.drawReadout(g, this.font, tx, ty, lw, "RF", rfTitle(), C_TEXT);
    }
}

/** SA/PROF 与 QUEUE 之间的中缝：WEAPONS + OPTIC + TOI */
private void drawWeaponsMid(GuiGraphics g) {
    TrackingRadarMidLayout mid = midLayout();
    int wx = mid.wx();
    int wy = mid.wy();
    int ww = mid.ww();
    int bodyH = mid.bodyH();
    int opticH = mid.opticH();
    int toiH = mid.toiH();

    RadarWorkstationUi.drawGroupBox(g, this.font, wx - 2, wy, ww + 4, bodyH + 2, "WEAPONS");
    g.fill(wx, wy + 8, wx + ww, wy + bodyH, 0xFF040A06);

    int rowH = weaponRowH();
    int rows = Math.max(1, (bodyH - 14) / rowH);
    if (weapons.isEmpty()) {
        g.drawCenteredString(this.font, "无可用武器", wx + ww / 2, wy + bodyH / 2, RadarWorkstationUi.MIL_MUTED);
    } else {
        weaponScroll = Math.max(0, Math.min(weaponScroll, Math.max(0, weapons.size() - rows)));
        for (int i = 0; i < rows; i++) {
            int idx = i + weaponScroll;
            if (idx >= weapons.size()) break;
            FcrWeaponListEntry e = weapons.get(idx);
            int rowY = wy + 12 + i * rowH;
            boolean sel = idx == selectedWeapon;
            boolean showFire = sel && e.loaded() && canFire() && e.fireReady();
            boolean showFuel = sel && (e.kind() == 10 || e.kind() == 11 || e.kind() == 12) && !e.fireReady();
            boolean showAct = showFire || showFuel;
            int slot = 18;
            int glyphW = 24;
            int actW = showAct ? weaponActW() : 0;
            int slotX = wx + ww - 3 - actW - (actW > 0 ? 2 : 0) - glyphW - 3 - slot;
            if (sel) {
                g.fill(wx + 1, rowY - 1, wx + ww - 1, rowY + rowH - 2, 0x5522AA44);
                g.fill(wx + 1, rowY - 1, wx + 3, rowY + rowH - 2, C_GREEN);
            } else {
                int rail = !e.loaded() ? RadarWorkstationUi.MIL_MUTED
                        : (e.fireReady() ? RadarWorkstationUi.MIL_PHOS_DIM : RadarWorkstationUi.MIL_AMBER);
                g.fill(wx + 1, rowY + 2, wx + 2, rowY + rowH - 4, rail);
            }
            String hint = weaponLabelHint(e);
            String raw = formatWeaponName(e, idx < weaponGroupCount.size() ? weaponGroupCount.get(idx) : 1);
            int maxW = Math.max(20, slotX - (wx + 14));
            String lab = trimToWidth(raw, maxW);
            int statusCol = !e.loaded() ? RadarWorkstationUi.MIL_MUTED
                    : (e.fireReady() ? (sel ? C_GREEN : C_TEXT) : RadarWorkstationUi.MIL_AMBER);
            int pipY = rowY + (rowH - 5) / 2;
            if (e.loaded() && e.fireReady()) {
                g.fill(wx + 5, pipY, wx + 10, pipY + 5, statusCol);
            } else {
                g.fill(wx + 5, pipY, wx + 10, pipY + 1, statusCol);
                g.fill(wx + 5, pipY + 4, wx + 10, pipY + 5, statusCol);
                g.fill(wx + 5, pipY, wx + 6, pipY + 5, statusCol);
                g.fill(wx + 9, pipY, wx + 10, pipY + 5, statusCol);
            }
            g.drawString(this.font, lab, wx + 13, rowY + (rowH - 8) / 2, statusCol, false);
            StoresVisuals.blitSlotIcon(g, StoresVisuals.icon(e.kind(), hint), slotX,
                    rowY + (rowH - slot) / 2, slot, !e.loaded());
            StoresLoadGlyphs.draw(g, this.font, slotX + slot + 2, rowY + (rowH - 10) / 2, glyphW, 10,
                    e.kind(), e.armingPct() & 0xFF, e.readyCount() & 0xFF, e.tubeMax() & 0xFF,
                    e.fuelPct() & 0xFF, e.fuelTgt() & 0xFF, 1f, false);
            if (showFire) {
                drawWeaponSoftkey(g, wx + ww - 2 - actW, rowY + 2, actW, rowH - 6, "发射");
            } else if (showFuel) {
                drawWeaponSoftkey(g, wx + ww - 2 - actW, rowY + 2, actW, rowH - 6, "注油");
            }
        }
    }

    int oy = wy + bodyH + 4;
    FcrWeaponListEntry heavySam = selectedHeavySam();
    if (opticH > 0 && heavySam != null) {
        FcrBarrelFeedCapture.clear();
        String tag = com.yourname.radaraddon.fleet.FleetRackKinds.tag(heavySam.kind());
        RadarWorkstationUi.drawGroupBox(g, this.font, wx - 2, oy, ww + 4, opticH + 2, tag != null ? tag : "SAM");
        g.fill(wx, oy + 8, wx + ww, oy + opticH, 0xFF040A06);
        HeavySamPanel.draw(g, this.font, wx + 3, oy + 11, ww - 6, opticH - 12,
                com.yourname.radaraddon.fleet.HeavySamReadout.of(heavySam.kind(), heavySam.cells(),
                        lockedShipId != 0 && targetDistance > 1 ? targetDistance : Double.NaN, lockedShipId != 0),
                heavySam.cells(), C_TEXT, C_GREEN, RadarWorkstationUi.MIL_MUTED, RadarWorkstationUi.MIL_AMBER, C_GREEN);
        oy += opticH + 4;
    } else if (opticH > 0) {
        RadarWorkstationUi.drawGroupBox(g, this.font, wx - 2, oy, ww + 4, opticH + 2, "OPTIC");
        g.fill(wx, oy + 8, wx + ww, oy + opticH, 0xFF040A06);
        drawBarrelOptic(g, wx + 2, oy + 10, ww - 4, opticH - 12);
        oy += opticH + 4;
    } else {
        FcrBarrelFeedCapture.clear();
    }

    RadarWorkstationUi.drawGroupBox(g, this.font, wx - 2, oy, ww + 4, toiH, "TOI");
    g.fill(wx, oy + 8, wx + ww, oy + toiH - 2, 0xFF040A06);
    drawStrikePanel(g, wx + 4, oy + 12, ww - 8);
}

private int weaponRowH() {
    return 22;
}

private int weaponActW() {
    return 26;
}

private void drawWeaponSoftkey(GuiGraphics g, int x, int y, int w, int h, String lab) {
    g.fill(x, y, x + w, y + h, 0xAA2A1808);
    g.fill(x, y, x + w, y + 1, RadarWorkstationUi.MIL_AMBER);
    g.fill(x, y + h - 1, x + w, y + h, RadarWorkstationUi.MIL_AMBER);
    g.fill(x, y, x + 1, y + h, RadarWorkstationUi.MIL_AMBER);
    g.fill(x + w - 1, y, x + w, y + h, RadarWorkstationUi.MIL_AMBER);
    g.drawCenteredString(this.font, lab, x + w / 2, y + (h - 8) / 2, RadarWorkstationUi.MIL_AMBER);
}

private TrackingRadarMidLayout midLayout() {
    int wx = this.leftPos + WEAP_X;
    int wy = this.topPos + WEAP_Y;
    int ww = WEAP_W;
    int bottom = this.topPos + SOFT_Y - 4;
    int toiH = 42;
    boolean showOptic = selectedBarrelEligible();
    int avail = bottom - wy - toiH - 4;
    int opticH = 0;
    if (showOptic) {
        opticH = Math.max(72, Math.min(118, avail * 38 / 100));
    } else if (selectedHeavySam() != null) {
        // Heavy ship-to-air panel takes the optic slot (FCR-W1); the weapon list keeps at least 56 px.
        opticH = Math.max(40, Math.min(HeavySamPanel.PREFERRED_H, avail - 56 - 4));
    }
    int bodyH = Math.max(56, avail - opticH - (opticH > 0 ? 4 : 0));
    return new TrackingRadarMidLayout(wx, wy, ww, bodyH, opticH, toiH);
}

/** Selected row when it is the heavy ship-to-air round (SM-6), else null. */
private FcrWeaponListEntry selectedHeavySam() {
    if (selectedWeapon < 0 || selectedWeapon >= weapons.size()) return null;
    FcrWeaponListEntry e = weapons.get(selectedWeapon);
    return e != null && com.yourname.radaraddon.fleet.FleetRackKinds.isHeavyNavalSam(e.kind()) ? e : null;
}

/** Selected row when it is any fleet-catalog round (own range ring on the situation display). */
private FcrWeaponListEntry selectedFleetRound() {
    if (selectedWeapon < 0 || selectedWeapon >= weapons.size()) return null;
    FcrWeaponListEntry e = weapons.get(selectedWeapon);
    return e != null && com.yourname.radaraddon.fleet.FleetRackKinds.isFleet(e.kind()) ? e : null;
}

private boolean selectedBarrelEligible() {
    if (selectedWeapon < 0 || selectedWeapon >= weapons.size()) return false;
    FcrWeaponListEntry e = weapons.get(selectedWeapon);
    return e != null && FcrBarrelView.kindEligible(e.kind());
}

private void drawBarrelOptic(GuiGraphics g, int x, int y, int w, int h) {
    if (selectedWeapon < 0 || selectedWeapon >= weapons.size() || this.minecraft == null
            || this.minecraft.level == null) {
        FcrBarrelFeedCapture.clear();
        g.fill(x, y, x + w, y + h, 0xFF040A06);
        g.drawCenteredString(this.font, "NO WPN", x + w / 2, y + h / 2 - 4, RadarWorkstationUi.MIL_MUTED);
        return;
    }
    FcrWeaponListEntry e = weapons.get(selectedWeapon);
    BlockPos rack = e.rackPos();
    float pt = this.minecraft.getFrameTime();
    com.yourname.radaraddon.client.display.FcrBarrelPose pose =
            FcrBarrelView.resolve(this.minecraft.level, rack, pt);
    boolean canCap = FcrBarrelView.shouldCapture(this.minecraft.level, rack);
    if (canCap && pose != null) {
        FcrBarrelFeedCapture.request(rack, pose);
    } else {
        FcrBarrelFeedCapture.clear();
    }
    FcrBarrelFeedCapture.draw(g, x, y, w, h, canCap);
    if (pose != null && !canCap) {
        g.drawCenteredString(this.font, "ASSEMBLE MOUNT", x + w / 2, y + h / 2 + 8,
                RadarWorkstationUi.MIL_MUTED);
    }
}

private boolean canFire() {
    if (lockedShipId != 0 && !lockedIffFriend) return true;
    // 反辐射 / 舰载防空 / 模块化弹 / 火箭巢 / 热诱弹 / 非制导航弹：允许无锁定盲射
    if (selectedWeapon >= 0 && selectedWeapon < weapons.size()) {
        FcrWeaponListEntry e = weapons.get(selectedWeapon);
        if (e == null || !e.loaded() || !e.fireReady()) return false;
        byte k = e.kind();
        if (com.yourname.radaraddon.fleet.FleetRackKinds.base(k) == 15 || k == 21) return true;
        if (LaserPodRackScan.isOrdinanceKind(k)) return true;
        if (LaserPodRackScan.isRocketKind(k)) return true;
        if (LaserPodRackScan.isDecoyKind(k)) return true;
        if (LaserPodRackScan.isDumbBombKind(k)) return true;
        if (LaserPodRackScan.isLineChargeKind(k)) return true;
    }
    return false;
}

private String weaponLabelHint(FcrWeaponListEntry e) {
    if (e == null) return "";
    String lab = e.label();
    if (lab != null && lab.startsWith("block.")) {
        String t = net.minecraft.client.resources.language.I18n.get(lab);
        if (t != null && !t.equals(lab)) lab = t;
    }
    if (lab == null) return "";
    return lab.replace("（方块）", "").replace("(方块)", "");
}

private String formatWeaponName(FcrWeaponListEntry e, int count) {
    if (e == null) return "?";
    String zh;
    String call = e.call() == null ? "" : e.call().trim();
    if (!call.isEmpty()) {
        zh = call;
    } else {
        String trans = weaponLabelHint(e);
        zh = com.yourname.radaraddon.LaserPodRackScan.zhName(e.kind(), 0);
        if (zh == null || zh.isEmpty()) zh = "武器";
        if (trans.contains("反坦克")) zh = "防空·反坦克";
    }
    if (count > 1) zh = zh + " x" + count;
    return zh;
}

private String trimToWidth(String s, int maxPx) {
    if (s == null) return "";
    if (this.font.width(s) <= maxPx) return s;
    while (s.length() > 1 && this.font.width(s + "…") > maxPx) {
        s = s.substring(0, s.length() - 1);
    }
    return s + "…";
}

private void drawStrikePanel(GuiGraphics g, int x, int y, int w) {
    long now = System.currentTimeMillis();
    if (strikeClearAtMs > 0 && now >= strikeClearAtMs && toiInflight() == null) {
        strikeResult = -2;
        strikeLabel = "";
        strikeClearAtMs = 0L;
        strikeStartMs = 0L;
        strikeAwayFlashUntil = 0L;
        strikeRelCache = null;
        strikeServerProgress = -1f;
        strikeServerRemain = -1f;
        strikeServerRemainAtMs = 0L;
    }
    var inflight = toiInflight();
    if (inflight != null) {
        String lab = inflight.label != null && !inflight.label.isEmpty() ? inflight.label : strikeLabel;
        float remain = strikeRemainSec();
        float prog = strikeProgress();
        g.drawString(this.font, String.format("TTG %.1fs", remain), x, y, RadarWorkstationUi.MIL_AMBER, false);
        g.drawString(this.font, trimToWidth(lab, w - 8), x, y + 10, RadarWorkstationUi.MIL_TEXT, false);
        RadarGuiTheme.drawProgressBar(g, x, y + 22, w, 8, 0xFFE8A830, Math.max(0f, prog));
        return;
    }
    if (strikeResult == -2) {
        g.drawString(this.font, "待机", x, y, RadarWorkstationUi.MIL_MUTED, false);
        return;
    }
    if (strikeResult >= 0) {
        String msg = strikeResult == 1 ? "命中" : "未命中";
        int col = strikeResult == 1 ? C_GREEN : C_WARN;
        g.drawString(this.font, msg + "  " + trimToWidth(strikeLabel, w - 8), x, y, col, false);
        g.drawString(this.font, "#" + strikeTargetId, x, y + 11, RadarWorkstationUi.MIL_MUTED, false);
        return;
    }
    g.drawString(this.font, "待机", x, y, RadarWorkstationUi.MIL_MUTED, false);
}

@Override
public boolean mouseClicked(double mouseX, double mouseY, int button) {
    if (iff != null && iff.clickDigits(this, mouseX, mouseY)) return true;
    if (RadarFieldFocus.click(this, mouseX, mouseY, button, iff != null ? iff.box : null, antCsInput)) {
        return true;
    }
    int ex = this.leftPos + ECHO_X;
    int ey = this.topPos + ECHO_Y;
    if (button == 2 && echoVisible
            && mouseX >= ex && mouseX <= ex + ECHO_W && mouseY >= ey && mouseY <= ey + ECHO_H) {
        echoZoom = RadarEchoPainter.ZOOM_DEFAULT;
        return true;
    }
    if (button == 0 && powered && !warmingUp && !coolingDown) {
        if (antPage) {
            int listX = this.leftPos + WEAP_X;
            int listY = this.topPos + QUEUE_Y + 14;
            int w = this.imageWidth - WEAP_X - 6;
            var hit = AntennaBindUi.hit(mouseX, mouseY, listX, listY, w, antRows.size());
            if (hit != null) {
                antSelected = hit.row();
                if (antSelected >= 0 && antSelected < antRows.size()) {
                    if (antCsInput != null) antCsInput.setValue(antRows.get(antSelected).callsign());
                    AntennaBindUi.send(menu.getBlockPos(), antRows.get(antSelected), hit.action());
                }
                return true;
            }
        }
        if (linkDir != null && !linkDir.isEmpty()
                && mouseX >= linkRosterX && mouseX <= linkRosterX + linkRosterW
                && mouseY >= linkRosterY && mouseY < linkRosterY + Math.min(4, linkDir.size()) * LINK_ROW_H) {
            int row = (int) ((mouseY - linkRosterY) / LINK_ROW_H);
            if (row >= 0 && row < Math.min(4, linkDir.size())) {
                RadarAddonNetwork.INSTANCE.sendToServer(
                        new SetDataLinkChannelPacket(menu.getBlockPos(), linkDir.get(row).callsign()));
                return true;
            }
        }
        int listX = this.leftPos + QUEUE_X;
        int listY = this.topPos + QUEUE_Y;
        if (mouseX >= listX && mouseX <= listX + QUEUE_W
                && mouseY >= listY + 12 && mouseY <= listY + 12 + QUEUE_LINES * QUEUE_LH) {
            int row = (int) ((mouseY - (listY + 12)) / QUEUE_LH);
            if (row >= 0 && row < targetQueue.size()) {
                selectedTargetIndex = row;
                RadarAddonNetwork.INSTANCE.sendToServer(new LockShipPacket(menu.getBlockPos(), targetQueue.get(row)));
                return true;
            }
        }

        // 中缝 WEAPONS
        TrackingRadarMidLayout mid = midLayout();
        int wx = mid.wx();
        int wy = mid.wy();
        int ww = mid.ww();
        int bodyH = mid.bodyH();
        int rowH = weaponRowH();
        int rows = Math.max(1, (bodyH - 14) / rowH);
        if (mouseX >= wx && mouseX <= wx + ww
                && mouseY >= wy + 12 && mouseY <= wy + 12 + rows * rowH) {
            int row = (int) ((mouseY - (wy + 12)) / rowH);
            int idx = row + weaponScroll;
            if (idx >= 0 && idx < weapons.size()) {
                FcrWeaponListEntry e = weapons.get(idx);
                boolean fireClick = mouseX >= wx + ww - weaponActW() - 4;
                if (fireClick && idx == selectedWeapon && (e.kind() == 10 || e.kind() == 11 || e.kind() == 12)
                        && !e.fireReady()) {
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new FcrWeaponActionPacket(menu.getBlockPos(), e.rackPos(), 2));
                } else if (fireClick && idx == selectedWeapon && e.loaded() && e.fireReady() && canFire()) {
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new FcrWeaponActionPacket(menu.getBlockPos(), e.rackPos(), 1));
                } else {
                    selectedWeapon = idx;
                }
                return true;
            }
        }
    }
    return super.mouseClicked(mouseX, mouseY, button);
}

@Override
public boolean keyPressed(int key, int scan, int mods) {
    if ((key == 257 || key == 335) && iff != null && iff.box != null && iff.box.isFocused()) {
        commitIff();
        return true;
    }
    if (RadarFieldFocus.keyPressed(this, key, scan, mods, iff != null ? iff.box : null, antCsInput)) {
        return true;
    }
    return super.keyPressed(key, scan, mods);
}

@Override
public boolean charTyped(char code, int mods) {
    if (RadarFieldFocus.charTyped(code, mods, iff != null ? iff.box : null, antCsInput)) {
        return true;
    }
    return super.charTyped(code, mods);
}

@Override
protected void containerTick() {
    super.containerTick();
    RadarFieldFocus.tick(iff != null ? iff.box : null, antCsInput);
    pollWeapons();
    if (selectedWeapon >= 0 && selectedWeapon < weapons.size()) {
        FcrWeaponListEntry selected = weapons.get(selectedWeapon);
        if (selected.kind() == 13 || selected.kind() == 16) {
            com.yourname.radaraddon.network.RadarAddonNetwork.INSTANCE.sendToServer(
                    new com.yourname.radaraddon.network.SetHudCuesPacket(
                            menu.getBlockPos(), java.util.List.of(), true, selected.rackPos(), lockedShipId, lockedShipId));
        }
    }
}

@Override
public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
    int ex = this.leftPos + ECHO_X;
    int ey = this.topPos + ECHO_Y;
    if (echoVisible && mouseX >= ex && mouseX <= ex + ECHO_W && mouseY >= ey && mouseY <= ey + ECHO_H) {
        float step = delta > 0 ? 0.12f : -0.12f;
        echoZoom = Math.max(RadarEchoPainter.ZOOM_MIN,
                Math.min(RadarEchoPainter.ZOOM_MAX, echoZoom + step));
        return true;
    }
    TrackingRadarMidLayout mid = midLayout();
    if (mouseX >= mid.wx() && mouseX <= mid.wx() + mid.ww() && mouseY >= mid.wy() && mouseY <= mid.wy() + mid.bodyH()) {
        weaponScroll = Math.max(0, weaponScroll - (int) Math.signum(delta));
        return true;
    }
    return super.mouseScrolled(mouseX, mouseY, delta);
}

@Override
    public void removed() {
        FcrBarrelFeedCapture.clear();
        AntennaBindClient.setOpen(null);
        com.yourname.radaraddon.client.ShaderPipelineCompat.restoreAfterGui();
        super.removed();
    }

@Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {}
@Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}

public void updateDataLink(String channel, boolean active, List<Long> queue, List<Long> radarSources,
                           boolean warmingUp, int warmUpTicks, boolean coolingDown, int coolDownTicks,
                           String manualShortName, boolean powered, boolean autoLink,
                           List<DataLinkStatusRow> directory) {
    this.dataLinkChannel = channel;
    this.dataLinkActive = active;
    this.dataLinkAuto = autoLink;
    this.linkDir = directory != null ? new ArrayList<>(directory) : new ArrayList<>();
    this.targetQueue = queue != null ? queue : new ArrayList<>();
    this.radarSourceIds = radarSources != null ? radarSources : new ArrayList<>();
    this.warmingUp = warmingUp;
    this.warmUpTicks = warmUpTicks;
    this.coolingDown = coolingDown;
    this.coolDownTicks = coolDownTicks;
    this.manualShortName = manualShortName != null ? manualShortName : "";
    this.powered = powered;
    selectedTargetIndex = -1;
    for (int i = 0; i < targetQueue.size(); i++) {
        if (targetQueue.get(i) == lockedShipId) {
            selectedTargetIndex = i;
            break;
        }
    }
}

/** 与墙屏共用 SensorFeedCache，消灭包→屏幕字段双份漂移。 */
private void hydrateFromCache() {
    SensorFeedCache.TrackingFeed f = SensorFeedCache.getTracking(menu.getBlockPos());
    if (f == null) return;
    lockedShipId = f.lockedShipId;
    targetPos = f.targetPos;
    targetVel = f.targetVel;
    targetDistance = f.distance;
    burnThrough = f.burnThrough;
    powered = f.powered;
    warmingUp = f.warmingUp;
    warmUpTicks = f.warmUpTicks;
    coolingDown = f.coolingDown;
    coolDownTicks = f.coolDownTicks;
    lastReceivedTrackMode = f.trackMode;
    targetDx = f.dx;
    targetDy = f.dy;
    targetDz = f.dz;
    echoSide = f.echoSide;
    echoTop = f.echoTop;
    echoComplete = f.echoComplete;
    echoProgress = f.echoProgress;
    echoGridW = ShipEchoProjector.GRID_W;
    echoGridH = ShipEchoProjector.GRID_H;
    if (pendingDamageSeed != 0L && echoSide != null && echoSide.length > 0
            && echoTop != null && echoTop.length > 0) {
        EchoDamageFlash.spawnHitAt(echoSide, echoTop, echoGridW, echoGridH, pendingDamageSeed,
                pendingImpactAlong, pendingImpactElev, pendingImpactBeam);
        pendingDamageSeed = 0L;
    }
    inboundCpa = f.inboundCpa;
    inboundCpaSec = f.inboundCpaSec;
    trackQuality = f.trackQuality;
    jamHint = f.jamHint;
    settleRemain = f.settleRemain;
    missCount = f.missCount;
    ownIffCode = f.ownIffCode;
    lockedIffFriend = f.lockedIffFriend;
    antennaAngle = f.antennaAngle;
    ownHeadingDeg = f.ownHeadingDeg;
    lockRelX = f.lockRelX;
    lockRelY = f.lockRelY;
    lockRelZ = f.lockRelZ;
    queueContacts = f.queueContacts != null ? f.queueContacts : new ArrayList<>();
    inboundContacts = f.inboundContacts != null ? f.inboundContacts : new ArrayList<>();
    lastReceivedBand = f.band != null ? f.band : lastReceivedBand;
    lastReceivedFreqGHz = f.freqGHz;
    lastReceivedFeedHpbw = f.feedHpbw;
    lastReceivedApW = f.apW;
    lastReceivedApH = f.apH;
}

private String rfTitle() {
    return String.format("%s %.2f GHz · HPBW %.0f° · %s",
            lastReceivedBand != null ? lastReceivedBand.code : "X",
            lastReceivedFreqGHz,
            lastReceivedFeedHpbw,
            lastReceivedTrackMode != null ? lastReceivedTrackMode.name() : "STT");
}
}
