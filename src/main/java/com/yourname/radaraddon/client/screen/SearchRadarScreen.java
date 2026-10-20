package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.client.AntennaBindClient;
import com.yourname.radaraddon.client.ClientDisconnectGuard;
import com.yourname.radaraddon.client.display.GuiPpiBlit;
import com.yourname.radaraddon.client.display.SearchPpiPainter;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.radar.RadarAperture;
import com.yourname.radaraddon.menu.SearchRadarMenu;
import com.yourname.radaraddon.network.AntennaBindPacket;
import com.yourname.radaraddon.network.AntennaDirectoryPacket;
import com.yourname.radaraddon.network.LockShipPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RequestSyncPacket;
import com.yourname.radaraddon.network.SearchRadiusPacket;
import com.yourname.radaraddon.network.SetIffCodePacket;
import com.yourname.radaraddon.network.SetAntennaCallsignPacket;
import com.yourname.radaraddon.network.SetRadarModePacket;
import com.yourname.radaraddon.network.SetScanAnglePacket;
import com.yourname.radaraddon.network.TogglePowerPacket;
import com.yourname.radaraddon.vs2.ShipScanResult;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.yourname.radaraddon.client.screen.RadarGuiTheme.C_ACCENT;
import static com.yourname.radaraddon.client.screen.RadarGuiTheme.C_AMBER;
import static com.yourname.radaraddon.client.screen.RadarGuiTheme.C_GREEN;
import static com.yourname.radaraddon.client.screen.RadarGuiTheme.C_GRID;
import static com.yourname.radaraddon.client.screen.RadarGuiTheme.C_TEXT;
import static com.yourname.radaraddon.client.screen.RadarGuiTheme.C_WARN;
import com.yourname.radaraddon.network.AntennaDirectoryRow;

public class SearchRadarScreen extends AbstractContainerScreen<SearchRadarMenu> {

static {
    // 开 GUI 时就把 PPI 画家钉进类加载器，避免退档那一帧才首次解析。
    SearchPpiPainter.clearGuiNarrow();
}

public List<ShipScanResult> lastReceivedResults = new ArrayList<>();
public int lastReceivedRadius = 100;
public BlockPos lastReceivedPos = BlockPos.ZERO;
public Vec3 lastReceivedRadarWorldPos = Vec3.ZERO;
public boolean lastReceivedJammed = false;
public boolean powered = true;
public boolean warmingUp = false;
public int warmUpTicks = 0;
public boolean coolingDown = false;
public int coolDownTicks = 0;
public String lastReceivedChannelShort = "";

public RadarBand lastReceivedBand = RadarBand.L;
public SearchRadarBlockEntity.RadarMode lastReceivedMode = SearchRadarBlockEntity.RadarMode.SCAN;
public float lastReceivedScanAngle = 0.0f;
public int lastReceivedBandCooldown = 0;
public int ownIffCode = 0;
public boolean lastReceivedFeedOk = true;
public int lastReceivedAperture = 9;
public float lastReceivedBeamHalf = 40f;
public float lastReceivedFreqGHz = 3.0f;
public float lastReceivedFeedHpbw = 90f;
public int lastReceivedApW = 1;
public int lastReceivedApH = 1;

private List<ShipScanResult> displayResults = new ArrayList<>();
private int displayRadius = 100;
private int scrollOffset = 0;
private boolean narrowScanMode = false;
private double manualScanAngle = 0.0;
private float lastSweepHeading = Float.NaN;
private int selectedIndex = -1;
private Button powerButton;
private Button narrowScanButton;
private IffXpdrPanel iff;
private EditBox csInput;
private Button csSetBtn;
private EditBox antCsInput;
private Button antCsSet;
private Button antCsShare;
private Button antCsExcl;
private boolean antPage;
private boolean antLost;
private byte antBindResult;
private boolean antRemoteRf;
private int antSelected = -1;
private List<AntennaDirectoryRow> antRows = new ArrayList<>();
private boolean useNm = false;
private String handoffFlash = "";
private long handoffFlashUntilMs = 0L;
public java.util.List<com.yourname.radaraddon.navalfc.NavalFcSlewBridge.HandoffDest> handoffDests = new java.util.ArrayList<>();
public int handoffDestIndex;
private net.minecraft.client.gui.components.Button toHandoffBtn;

private static final int[] RADIUS_OPTIONS = {75, 500, 1500, 3500, 5000, 9000};

/** 随窗口 / 界面尺寸自适应的布局（GUI 坐标）。 */
private int radarX = 14;
private int radarY = 28;
private int radarSize = 200;
private int radarCenter = 100;
private int panelX = 220;
private int panelW = 240;
private int listY = 100;
private int listMaxLines = 12;
private int lineHeight = 12;
private int btnBarY = 245;
private int powerY = 270;
private int modeBtnY = 25;

private static final double SWEEP_HALF_WIDTH = 15.0;

private final Set<Long> sweptThisPeriod = new HashSet<>();
private int lastSweepPeriodId = Integer.MIN_VALUE;

public SearchRadarScreen(SearchRadarMenu menu, Inventory inventory, Component title) {
    super(menu, inventory, title);
    this.imageWidth = 560;
    this.imageHeight = 340;
}

public SearchRadarMenu getRadarMenu() { return this.menu; }

/** 按当前屏幕 GUI 尺寸：大盘主视区 + 右侧控制/航迹填满，底栏状态条。 */
private void applyAdaptiveLayout() {
    int[] wh = RadarGuiTheme.fitWindow(this.width, this.height, 0.98f, 560, 340);
    this.imageWidth = wh[0];
    this.imageHeight = wh[1];

    int chromeTop = 18;
    int softH = 40;
    // 右侧栏加宽，吃掉原先预留的空白
    int railW = Mth.clamp(this.imageWidth * 38 / 100, 200, 280);
    int pad = 8;
    int innerH = this.imageHeight - chromeTop - softH - 4;

    this.radarSize = Mth.clamp(Math.min(this.imageWidth - railW - pad * 3, innerH - 4), 200, 480);
    this.radarX = pad;
    this.radarY = chromeTop + (innerH - this.radarSize) / 2;
    this.radarCenter = this.radarSize / 2;

    this.panelX = this.radarX + this.radarSize + pad;
    this.panelW = this.imageWidth - this.panelX - pad;
    this.modeBtnY = chromeTop + 2;
    // BAND+RANGE 两行后接航迹表（IFF/DL 已并入 ANT）
    this.listY = chromeTop + 76;
    this.lineHeight = 11;
    int listH = this.imageHeight - softH - this.listY - 8;
    this.listMaxLines = Math.max(6, listH / this.lineHeight);

    this.btnBarY = this.imageHeight - softH + 4;
    this.powerY = this.imageHeight - 22;
}

private final java.util.List<Button> radiusButtons = new ArrayList<>();

@Override
protected void init() {
    applyAdaptiveLayout();
    super.init();
    radiusButtons.clear();

    int softY = this.topPos + btnBarY;
    int bh = 14;
    int railX = this.leftPos + panelX;
    int ry = this.topPos + modeBtnY;

    int yBand = ry;
    // MODE 顶栏；波段改由馈源频率只读
    int modeX = railX;
    this.addRenderableWidget(new RadarGuiTheme.SelectableButton(modeX, yBand, 40, bh,
            Component.literal("SCAN"), b -> RadarAddonNetwork.INSTANCE.sendToServer(new SetRadarModePacket(menu.getBlockPos(), "SCAN", false)),
            () -> lastReceivedMode == SearchRadarBlockEntity.RadarMode.SCAN));
    this.addRenderableWidget(new RadarGuiTheme.SelectableButton(modeX + 42, yBand, 36, bh,
            Component.literal("TWS"), b -> {
                narrowScanMode = false;
                RadarAddonNetwork.INSTANCE.sendToServer(new SetRadarModePacket(menu.getBlockPos(), "TWS", false));
            }, () -> lastReceivedMode == SearchRadarBlockEntity.RadarMode.TWS));
    narrowScanButton = new RadarGuiTheme.SelectableButton(modeX + 80, yBand, 36, bh,
            Component.literal("SEC"),
            btn -> {
                if (lastReceivedMode != SearchRadarBlockEntity.RadarMode.SCAN) return;
                narrowScanMode = !narrowScanMode;
                if (narrowScanMode) {
                    manualScanAngle = lastReceivedScanAngle;
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new SetScanAnglePacket(menu.getBlockPos(), (float) manualScanAngle));
                }
            },
            () -> narrowScanMode && lastReceivedMode == SearchRadarBlockEntity.RadarMode.SCAN);
    this.addRenderableWidget(narrowScanButton);

    int yRng = yBand + 18;
    for (int i = 0; i < RADIUS_OPTIONS.length; i++) {
        final int radius = RADIUS_OPTIONS[i];
        String lab = radius >= 1000
                ? (radius % 1000 == 0 ? (radius / 1000) + "k" : String.format("%.1fk", radius / 1000.0))
                : String.valueOf(radius);
        var btn = new RadarGuiTheme.SelectableButton(
                railX + i * 34, yRng, 32, bh,
                Component.literal(lab),
                b -> {
                    if (radius > dishMaxRange()) return;
                    displayRadius = radius;
                    RadarAddonNetwork.INSTANCE.sendToServer(new SearchRadiusPacket(menu.getBlockPos(), radius));
                },
                () -> displayRadius == radius);
        radiusButtons.add(btn);
        this.addRenderableWidget(btn);
    }
    this.addRenderableWidget(new RadarGuiTheme.SelectableButton(railX + RADIUS_OPTIONS.length * 34, yRng, 28, bh,
            Component.literal(useNm ? "NM" : "m"),
            btn -> { useNm = !useNm; btn.setMessage(Component.literal(useNm ? "NM" : "m")); },
            () -> useNm));

    powerButton = new RadarGuiTheme.StyledButton(this.leftPos + 6, softY + 12, 44, 16,
            Component.literal(powered ? "PWR" : "OFF"),
            btn -> {
                boolean currentlyOn = powered || warmingUp;
                RadarAddonNetwork.INSTANCE.sendToServer(new TogglePowerPacket(menu.getBlockPos(), !currentlyOn));
            });
    this.addRenderableWidget(powerButton);

    this.addRenderableWidget(new RadarGuiTheme.StyledButton(
            this.leftPos + this.imageWidth - 114, softY + 12, 16, 16,
            Component.literal("<"),
            btn -> cycleHandoff(-1)));
    toHandoffBtn = this.addRenderableWidget(new RadarGuiTheme.PrimaryButton(
            this.leftPos + this.imageWidth - 96, softY + 12, 56, 16,
            Component.literal("TO FC"),
            btn -> sendHandoff()));
    this.addRenderableWidget(new RadarGuiTheme.StyledButton(
            this.leftPos + this.imageWidth - 38, softY + 12, 16, 16,
            Component.literal(">"),
            btn -> cycleHandoff(1)));
    this.addRenderableWidget(new RadarGuiTheme.SelectableButton(
            this.leftPos + this.imageWidth - 150, softY + 12, 32, 16,
            Component.literal("ANT"),
            btn -> {
                antPage = !antPage;
                RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos()));
            },
            () -> antPage));

    this.antCsInput = new EditBox(this.font, this.leftPos + panelX, this.topPos + listY - 28, 52, 12, Component.literal("DISH ID"));
    this.antCsInput.setMaxLength(8);
    this.antCsInput.visible = false;
    RadarFieldFocus.style(this.antCsInput, "ID");
    this.addRenderableWidget(this.antCsInput);
    this.antCsSet = new RadarGuiTheme.StyledButton(this.leftPos + panelX + 54, this.topPos + listY - 28, 28, 12,
            Component.literal("SET"),
            btn -> {
                if (antSelected >= 0 && antSelected < antRows.size()) {
                    RadarAddonNetwork.INSTANCE.sendToServer(new SetAntennaCallsignPacket(
                            menu.getBlockPos(), antRows.get(antSelected).pos(), antCsInput.getValue().trim()));
                }
            });
    this.antCsSet.visible = false;
    this.addRenderableWidget(this.antCsSet);
    this.antCsShare = new RadarGuiTheme.StyledButton(this.leftPos + panelX + 84, this.topPos + listY - 28, 28, 12,
            Component.literal("SHR"),
            btn -> AntennaBindUi.sendCallsign(menu.getBlockPos(), antCsInput.getValue(),
                    AntennaBindPacket.SHARE));
    this.antCsShare.visible = false;
    this.addRenderableWidget(this.antCsShare);
    this.antCsExcl = new RadarGuiTheme.StyledButton(this.leftPos + panelX + 114, this.topPos + listY - 28, 28, 12,
            Component.literal("EXC"),
            btn -> AntennaBindUi.sendCallsign(menu.getBlockPos(), antCsInput.getValue(),
                    AntennaBindPacket.EXCL));
    this.antCsExcl.visible = false;
    this.addRenderableWidget(this.antCsExcl);

    this.iff = new IffXpdrPanel().create(this.font, this::commitIff);
    this.addRenderableWidget(this.iff.box);
    this.addRenderableWidget(this.iff.setBtn);
    this.addRenderableWidget(this.iff.clrBtn);
    this.csInput = new EditBox(this.font, this.leftPos + panelX + 118, this.topPos + listY, 52, 14, Component.literal("DL"));
    this.csInput.setMaxLength(8);
    this.csInput.setValue(lastReceivedChannelShort);
    RadarFieldFocus.style(this.csInput, "DL");
    this.addRenderableWidget(this.csInput);
    this.csSetBtn = new RadarGuiTheme.StyledButton(this.leftPos + panelX + 172, this.topPos + listY, 28, 14,
            Component.literal("SET"),
            btn -> {
                if (csInput == null) return;
                String cs = csInput.getValue().trim();
                lastReceivedChannelShort = cs;
                SensorFeedCache.patchSearchIdent(menu.getBlockPos(), ownIffCode, cs);
                RadarAddonNetwork.INSTANCE.sendToServer(
                        new com.yourname.radaraddon.network.SetDataLinkCallsignPacket(
                                menu.getBlockPos(), cs));
            });
    this.csSetBtn.visible = false;
    this.addRenderableWidget(this.csSetBtn);

    AntennaBindClient.setOpen(menu.getBlockPos());

    RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos()));
}

private void clampRadiusToDish() {
    int max = dishMaxRange();
    if (displayRadius > max) {
        displayRadius = max;
        RadarAddonNetwork.INSTANCE.sendToServer(new SearchRadiusPacket(menu.getBlockPos(), max));
    }
}

private int dishMaxRange() {
    if (!lastReceivedFeedOk) return CombatRangeConfig.SEARCH_MIN_EFFECTIVE;
    double area = Math.max(1, lastReceivedApW * lastReceivedApH);
    return (int) Math.round(RadarAperture.rangeFromArea(area));
}

private void refreshRadiusButtonStates() {
    int max = dishMaxRange();
    for (int i = 0; i < radiusButtons.size() && i < RADIUS_OPTIONS.length; i++) {
        radiusButtons.get(i).active = RADIUS_OPTIONS[i] <= max;
    }
}

public void onHandoffAck(boolean ok, String message) {
    handoffFlash = (ok ? "§a" : "§c") + (message != null ? message : "");
    handoffFlashUntilMs = System.currentTimeMillis() + 3500;
}

public void applyHandoffDests(java.util.List<com.yourname.radaraddon.navalfc.NavalFcSlewBridge.HandoffDest> dests) {
    this.handoffDests = dests != null ? dests : new java.util.ArrayList<>();
    if (handoffDestIndex >= this.handoffDests.size()) handoffDestIndex = 0;
    refreshToLabel();
}

private void cycleHandoff(int dir) {
    if (handoffDests.isEmpty()) return;
    handoffDestIndex = Math.floorMod(handoffDestIndex + dir, handoffDests.size());
    refreshToLabel();
}

private void refreshToLabel() {
    if (toHandoffBtn == null) return;
    if (handoffDests.isEmpty()) {
        toHandoffBtn.setMessage(Component.literal("NO DST"));
        return;
    }
    var d = handoffDests.get(Math.min(handoffDestIndex, handoffDests.size() - 1));
    String lab;
    if (d.kind() == com.yourname.radaraddon.navalfc.NavalFcSlewBridge.HandoffDest.COMP) {
        lab = (d.label() != null && !d.label().isEmpty()) ? "TO " + d.label() : "TO 计算机";
    } else {
        lab = "TO FC";
    }
    if (handoffDests.size() > 1) lab = lab + " " + (handoffDestIndex + 1) + "/" + handoffDests.size();
    toHandoffBtn.setMessage(Component.literal(lab));
}

private void sendHandoff() {
    if (selectedIndex < 0 || selectedIndex >= displayResults.size()) return;
    ShipScanResult ship = displayResults.get(selectedIndex);
    if (handoffDests.isEmpty()) {
        RadarAddonNetwork.INSTANCE.sendToServer(new LockShipPacket(menu.getBlockPos(), ship.shipId));
        return;
    }
    var d = handoffDests.get(Math.min(handoffDestIndex, handoffDests.size() - 1));
    RadarAddonNetwork.INSTANCE.sendToServer(new com.yourname.radaraddon.network.SensorHandoffPacket(
            menu.getBlockPos(), ship.shipId, d.kind(), d.pos()));
}

/** TRACKS = 服务端航迹；窄扇是操作员收扇，不是 RCS 掷骰。 */
private void syncDisplayResults() {
    long keepId = -1L;
    if (selectedIndex >= 0 && selectedIndex < displayResults.size()) {
        keepId = displayResults.get(selectedIndex).shipId;
    }

    displayResults.clear();
    displayResults.addAll(lastReceivedResults);

    if (narrowScanMode && lastReceivedMode == SearchRadarBlockEntity.RadarMode.SCAN) {
        displayResults.removeIf(ship -> {
            if (ship.iffFriend) return false;
            double relX = ship.center.x - lastReceivedRadarWorldPos.x;
            double relZ = ship.center.z - lastReceivedRadarWorldPos.z;
            double shipAngle = Math.toDegrees(Math.atan2(relZ, relX));
            double diff = normalizeAngle(shipAngle - manualScanAngle);
            return Math.abs(diff) > 30;
        });
    }

    selectedIndex = -1;
    if (keepId != -1L) {
        for (int i = 0; i < displayResults.size(); i++) {
            if (displayResults.get(i).shipId == keepId) {
                selectedIndex = i;
                break;
            }
        }
    }
    if (scrollOffset > 0 && scrollOffset >= displayResults.size()) {
        scrollOffset = Math.max(0, displayResults.size() - listMaxLines);
    }
}

private com.yourname.radaraddon.radar.SearchEchoQuality.Echo echoFor(ShipScanResult ship) {
    var echo = com.yourname.radaraddon.radar.SearchEchoQuality.of(
            lastReceivedRadarWorldPos != null ? lastReceivedRadarWorldPos : Vec3.ZERO,
            ship,
            Minecraft.getInstance().level,
            lastReceivedBand,
            Math.max(1, displayRadius),
            lastReceivedJammed,
            false);
    if (ship != null && !ship.iffFriend && lastReceivedFeedOk) {
        float tx = com.yourname.radaraddon.radar.RadarWaveQuality.txFromKnobs(
                lastReceivedFeedHpbw, Math.max(1, lastReceivedAperture));
        echo = echo.scaled(com.yourname.radaraddon.radar.RadarWaveQuality.echoMul(tx));
    }
    return echo;
}

private String echoType(ShipScanResult ship) {
    return com.yourname.radaraddon.radar.SearchEchoQuality.listType(ship, echoFor(ship));
}

@Override
public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    if (ClientDisconnectGuard.closeIfSessionGone()) return;
    hydrateFromCache();
    if (!lastReceivedResults.isEmpty() || lastReceivedPos.equals(menu.getBlockPos())) {
        this.displayRadius = lastReceivedRadius;
    }
    this.renderBackground(graphics);
    RadarWorkstationUi.drawMilFrame(graphics, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);

    String title = "ASR  " + rfTitle()
            + (ownIffCode > 0 ? "  IFF " + String.format("%04d", ownIffCode) : "");
    graphics.drawString(this.font, title, this.leftPos + 8, this.topPos + 4, RadarWorkstationUi.MIL_PHOS, false);
    RadarGuiTheme.drawLamp(graphics, this.leftPos + this.imageWidth - 38, this.topPos + 5, 5,
            warmingUp ? C_AMBER : (powered ? RadarWorkstationUi.MIL_PHOS : C_WARN), powered || warmingUp);
    RadarGuiTheme.drawLamp(graphics, this.leftPos + this.imageWidth - 28, this.topPos + 5, 5,
            RadarWorkstationUi.MIL_PHOS, powered && !lastReceivedChannelShort.isEmpty());
    RadarGuiTheme.drawLamp(graphics, this.leftPos + this.imageWidth - 18, this.topPos + 5, 5,
            RadarWorkstationUi.MIL_WARN, lastReceivedJammed);
    if (csInput != null && !csInput.isFocused()
            && lastReceivedChannelShort != null
            && !csInput.getValue().equals(lastReceivedChannelShort)) {
        csInput.setValue(lastReceivedChannelShort);
    }
    if (iff != null) iff.syncFrom(ownIffCode);

    boolean live = powered || warmingUp || coolingDown;
    applyWidgetPowerVisibility(live);
    layoutAntIdentWidgets(live && powered && !warmingUp && !coolingDown);

    RadarWorkstationUi.drawSoftKeyRail(graphics, this.leftPos + 2, this.topPos + btnBarY - 2,
            this.imageWidth - 4, this.imageHeight - btnBarY);

    if (!live) {
        RadarWorkstationUi.drawStandbyOverlay(graphics, this.font,
                this.leftPos + 4, this.topPos + 18, this.imageWidth - 8, this.imageHeight - 22 - (this.imageHeight - btnBarY),
                false, false, 0f, "RADAR OFFLINE");
        super.render(graphics, mouseX, mouseY, partialTick);
        updatePowerButtonLabel();
        return;
    }

    if (warmingUp || coolingDown) {
        float prog = warmingUp ? (1.0f - warmUpTicks / 60.0f) : (coolDownTicks / 100.0f);
        RadarWorkstationUi.drawStandbyOverlay(graphics, this.font,
                this.leftPos + 4, this.topPos + 18, this.imageWidth - 8, btnBarY - 20,
                coolingDown, warmingUp, prog,
                warmingUp ? "SPINNING UP…" : "COOLING…");
        super.render(graphics, mouseX, mouseY, partialTick);
        updatePowerButtonLabel();
        return;
    }

    if (!VS2ReflectionHelper.isVS2Present()) {
        graphics.drawCenteredString(this.font, "NO VS2", this.leftPos + this.imageWidth / 2, this.topPos + 22, C_WARN);
    }

    drawRadarMap(graphics);
    syncDisplayResults();
    refreshRadiusButtonStates();

    int railX = this.leftPos + panelX;
    int ry = this.topPos + modeBtnY;
    RadarWorkstationUi.drawGroupBox(graphics, this.font, railX - 2, ry - 2, 122, 18, "MODE");
    RadarWorkstationUi.drawGroupBox(graphics, this.font, railX + 122, ry - 2, Math.max(48, panelW - 122), 18, "RF");
    // C10-3: RF is feed-derived; no band button.
    graphics.drawString(this.font, String.format("%s %.2fGHz 由馈源决定",
                    lastReceivedBand != null ? lastReceivedBand.code : "S",
                    lastReceivedFreqGHz),
            railX + 126, ry + 2, RadarWorkstationUi.MIL_MUTED, false);
    RadarWorkstationUi.drawGroupBox(graphics, this.font, railX - 2, ry + 16, panelW + 4, 18, "RANGE");
    graphics.drawString(this.font, "max " + dishMaxRange() + "m",
            railX + 170, ry + 20, RadarWorkstationUi.MIL_MUTED, false);

    graphics.fill(railX - 2, this.topPos + listY - 14, this.leftPos + this.imageWidth - 4, this.topPos + btnBarY - 4, 0x44040A06);
    graphics.drawString(this.font, antPage ? "ANTENNA  IDENT / DISH" : ("TRACKS " + displayResults.size()
                    + (narrowScanMode ? " SEC" : "")),
            railX, this.topPos + listY - 12, RadarWorkstationUi.MIL_MUTED, false);
    int txX = railX + 90;
    if (lastReceivedMode == SearchRadarBlockEntity.RadarMode.TWS) {
        graphics.drawString(this.font, String.format("GATE %.0f", lastReceivedScanAngle),
                txX, this.topPos + listY - 12, RadarWorkstationUi.MIL_PHOS, false);
        txX += 58;
    }
    if (!antPage && !lastReceivedChannelShort.isEmpty()) {
        graphics.drawString(this.font, "DL " + lastReceivedChannelShort,
                txX, this.topPos + listY - 12, RadarWorkstationUi.MIL_PHOS, false);
    }

    drawIdentStrip(graphics);
    if (antPage) {
        drawAntennaPage(graphics);
    } else {
        drawShipList(graphics);
    }
    overlayScopeHud(graphics);
    overlayContactTags(graphics);
    // 底栏中间状态条填空白
    int softY = this.topPos + btnBarY;
    int sx = this.leftPos + 56;
    int sw = this.imageWidth - 140;
    if (sw > 40) {
        String status = String.format("%s  RNG %s  TK %d%s%s",
                rfTitle(),
                useNm ? String.format("%.1fNM", displayRadius / 1850.0) : displayRadius + "m",
                displayResults.size(),
                lastReceivedJammed ? "  JAM" : "",
                ownIffCode > 0 ? "  IFF " + String.format("%04d", ownIffCode) : "");
        graphics.drawCenteredString(this.font, status, sx + sw / 2, softY + 16, RadarWorkstationUi.MIL_TEXT);
    }
    if (System.currentTimeMillis() < handoffFlashUntilMs && !handoffFlash.isEmpty()) {
        graphics.drawCenteredString(this.font, handoffFlash,
                this.leftPos + radarX + radarSize / 2, this.topPos + radarY + radarSize - 22, RadarWorkstationUi.MIL_AMBER);
    }

    super.render(graphics, mouseX, mouseY, partialTick);
    updatePowerButtonLabel();
    if (narrowScanButton != null) {
        narrowScanButton.active = (lastReceivedMode == SearchRadarBlockEntity.RadarMode.SCAN);
        narrowScanButton.setMessage(Component.literal(narrowScanMode ? "SEC*" : "SEC"));
    }
}

private void applyWidgetPowerVisibility(boolean live) {
    for (var w : this.renderables) {
        if (w instanceof net.minecraft.client.gui.components.AbstractWidget aw) {
            if (aw == powerButton) {
                aw.visible = true;
                continue;
            }
            // 关机只留电源；暖机/关机过程也隐藏分区按钮
            aw.visible = live && powered && !warmingUp && !coolingDown;
        }
    }
    if (powerButton != null) powerButton.visible = true;
}

private static final int ANT_TOOL_H = 16;

private int identStripY() {
    return this.topPos + modeBtnY + 36;
}

private int identDlY() {
    int xNeed = IffXpdrPanel.W + 80;
    if (panelW >= xNeed) return identStripY();
    return identStripY() + IffXpdrPanel.H + 2;
}

private void drawIdentStrip(GuiGraphics g) {
    int x = this.leftPos + panelX;
    if (iff != null) iff.draw(g, this.font, ownIffCode);
    int dlX = panelW >= IffXpdrPanel.W + 80 ? x + IffXpdrPanel.W + 6 : x;
    g.drawString(this.font, "DL", dlX + 2, identDlY() + 3, RadarWorkstationUi.MIL_MUTED, false);
}

private void layoutAntIdentWidgets(boolean live) {
    boolean showIdent = live;
    boolean showAnt = live && antPage;
    int x = this.leftPos + panelX;
    int identY = identStripY();
    int toolY = this.topPos + listY;
    if (iff != null) {
        iff.layout(x, identY);
        iff.setVisible(showIdent);
    }
    int dlY = identDlY();
    int dlX = panelW >= IffXpdrPanel.W + 80 ? x + IffXpdrPanel.W + 6 : x;
    if (csInput != null) {
        csInput.visible = showIdent;
        csInput.active = showIdent;
        csInput.setX(dlX + 16);
        csInput.setY(dlY);
        csInput.setWidth(48);
        csInput.setHeight(14);
    }
    if (csSetBtn != null) {
        csSetBtn.visible = showIdent;
        csSetBtn.setX(dlX + 66);
        csSetBtn.setY(dlY);
    }
    if (antCsInput != null) {
        antCsInput.visible = showAnt;
        antCsInput.active = showAnt;
        antCsInput.setX(x + 22);
        antCsInput.setY(toolY);
        antCsInput.setWidth(52);
    }
    if (antCsSet != null) {
        antCsSet.visible = showAnt;
        antCsSet.setX(x + 76);
        antCsSet.setY(toolY);
    }
    if (antCsShare != null) {
        antCsShare.visible = showAnt;
        antCsShare.setX(x + 106);
        antCsShare.setY(toolY);
    }
    if (antCsExcl != null) {
        antCsExcl.visible = showAnt;
        antCsExcl.setX(x + 136);
        antCsExcl.setY(toolY);
    }
}

private void commitIff() {
    int code = iff != null ? iff.parseCode() : 0;
    ownIffCode = code;
    SensorFeedCache.patchSearchIdent(menu.getBlockPos(), code, null);
    RadarAddonNetwork.INSTANCE.sendToServer(new SetIffCodePacket(menu.getBlockPos(), code));
}

private int antListTop() {
    return this.topPos + listY + ANT_TOOL_H + 4;
}

private void updatePowerButtonLabel() {
    if (powerButton == null) return;
    String expected = (powered || warmingUp) ? "PWR" : "OFF";
    if (!powerButton.getMessage().getString().equals(expected)) {
        powerButton.setMessage(Component.literal(expected));
    }
    powerButton.active = !coolingDown;
}

private void drawProgressBar(GuiGraphics g, int x, int y, int w, int h, int fillColor, float progress) {
    RadarGuiTheme.drawProgressBar(g, x, y, w, h, fillColor, progress);
}

private double normalizeAngle(double angle) {
    while (angle > 180) angle -= 360;
    while (angle < -180) angle += 360;
    return angle;
}

private double signedTrail(double trailAbs, int scanAngle) {
    if (Float.isNaN(lastSweepHeading)) return trailAbs;
    return com.yourname.radaraddon.radar.RadarAntennaMotion.signedTrail(
            scanAngle, lastSweepHeading, (float) trailAbs);
}

/**
 * 用原版 Font 叠在 SCOPE 边框上，随界面尺寸清晰缩放（替代模糊的 PPI 点阵字）。
 */
private void overlayScopeHud(GuiGraphics g) {
    int rx = this.leftPos + radarX;
    int ry = this.topPos + radarY;
    // 角注：军用 PPI 角上读数，不另开 STATUS
    String mode = rfTitle()
            + String.format(" ±%.0f", lastReceivedBeamHalf);
    int rfCol = com.yourname.radaraddon.radar.RadarFeedFx.bandArgb(
            lastReceivedBand != null ? lastReceivedBand : com.yourname.radaraddon.RadarBand.S);
    g.drawString(this.font, mode, rx + 6, ry + 4, rfCol, false);
    String range = useNm
            ? String.format("%.1fNM", displayRadius / 1850.0)
            : displayRadius + "m";
    g.drawString(this.font, range, rx + radarSize - this.font.width(range) - 6, ry + 4, RadarWorkstationUi.MIL_TEXT, false);

    int footY = ry + radarSize - 12;
    g.drawString(this.font, "TRK " + displayResults.size(), rx + 6, footY, RadarWorkstationUi.MIL_TEXT, false);
    String hdg = String.format("%03.0f", lastReceivedScanAngle);
    g.drawCenteredString(this.font, hdg, rx + radarSize / 2, footY, RadarWorkstationUi.MIL_PHOS);
    String ok = lastReceivedJammed ? "JAM"
            : (!lastReceivedFeedOk ? "NO FEED"
            : (com.yourname.radaraddon.radar.RadarAntennaMotion.isStaring(
                    Minecraft.getInstance().level, menu.getBlockPos()) ? "ILLUM" : "RDY"));
    g.drawString(this.font, ok, rx + radarSize - this.font.width(ok) - 6, footY,
            lastReceivedJammed || !lastReceivedFeedOk || "ILLUM".equals(ok) ? RadarWorkstationUi.MIL_WARN : RadarWorkstationUi.MIL_PHOS, false);
    if (narrowScanMode && lastReceivedMode == SearchRadarBlockEntity.RadarMode.SCAN) {
        g.drawString(this.font, String.format("SEC %03.0f", manualScanAngle),
                rx + 6, ry + 16, RadarWorkstationUi.MIL_AMBER, false);
    }
}

/** Font 叠字：仅跟随本帧真正画出的光点，绝无「有字无标」。 */
private void overlayContactTags(GuiGraphics g) {
    if (lastReceivedRadarWorldPos == null || displayResults.isEmpty()) return;
    int cx = this.leftPos + radarX + radarCenter;
    int cy = this.topPos + radarY + radarCenter;
    double scale = radarCenter / (double) Math.max(1, displayRadius);
    int drawn = 0;
    java.util.ArrayList<ShipScanResult> tagged = new java.util.ArrayList<>(displayResults);
    tagged.sort((a, b) -> Boolean.compare(b.iffFriend, a.iffFriend));
    for (int i = 0; i < tagged.size() && drawn < 8; i++) {
        ShipScanResult ship = tagged.get(i);
        if (!SearchPpiPainter.isPainted(menu.getBlockPos(), ship.shipId)) continue;
        double relX = ship.center.x - lastReceivedRadarWorldPos.x;
        double relZ = ship.center.z - lastReceivedRadarWorldPos.z;
        double range = Math.hypot(relX, relZ);
        if (range > displayRadius) continue;
        int px = cx + (int) (relX * scale);
        int py = cy + (int) (relZ * scale);
        if (Math.hypot(px - cx, py - cy) > radarCenter - 6) continue;
        double brg = Math.toDegrees(Math.atan2(relZ, relX));
        if (brg < 0) brg += 360;
        boolean sel = selectedIndex >= 0 && selectedIndex < displayResults.size()
                && displayResults.get(selectedIndex).shipId == ship.shipId;
        int col = ship.iffFriend ? RadarWorkstationUi.MIL_FRIEND : (sel ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_PHOS);
        String l1 = String.format("%03.0f/%.0f", brg, range);
        String l2 = ship.iffFriend ? "FND"
                : com.yourname.radaraddon.radar.SearchEchoQuality.listType(ship, echoFor(ship));
        int tw = Math.max(this.font.width(l1), this.font.width(l2)) + 4;
        int tx = Math.min(this.leftPos + radarX + radarSize - tw - 2, Math.max(this.leftPos + radarX + 2, px + 8));
        int ty = Math.min(this.topPos + radarY + radarSize - 22, Math.max(this.topPos + radarY + 14, py - 8));
        g.fill(tx - 1, ty - 1, tx + tw, ty + 18, 0xCC020805);
        g.drawString(this.font, l1, tx, ty, col, false);
        g.drawString(this.font, l2, tx, ty + 9, ship.iffFriend ? RadarWorkstationUi.MIL_FRIEND : RadarWorkstationUi.MIL_TEXT, false);
        drawn++;
    }
}

private void drawRadarMap(GuiGraphics g) {
    int rx = this.leftPos + radarX;
    int ry = this.topPos + radarY;

    RadarGuiTheme.drawScopeWell(g, rx, ry, radarSize);

    boolean narrow = narrowScanMode && lastReceivedMode == SearchRadarBlockEntity.RadarMode.SCAN;
    try {
        SearchPpiPainter.setGuiNarrow(narrow, manualScanAngle);
        try {
            if (GuiPpiBlit.blitSearch(g, rx, ry, radarSize, menu.getBlockPos())) {
                return;
            }
        } finally {
            SearchPpiPainter.clearGuiNarrow();
        }
    } catch (LinkageError ignored) {
        return;
    }

    int cx = rx + radarCenter;
    int cy = ry + radarCenter;

    RadarGuiTheme.drawCircle(g, cx, cy, radarCenter - 1, C_ACCENT);
    RadarGuiTheme.drawCircle(g, cx, cy, radarCenter, C_GRID);

    int[] rings = {25, 50, 75, 100};
    for (int ring : rings) {
        int r = (int) (ring / 100.0 * radarCenter);
        RadarGuiTheme.drawCircle(g, cx, cy, r, C_GRID);
        if (powered) {
            int meters = displayRadius * ring / 100;
            String lab = meters >= 1000 ? String.format("%.1fk", meters / 1000.0) : Integer.toString(meters);
            g.drawString(this.font, lab, cx + 3, cy - r + 2, RadarGuiTheme.C_MUTED, false);
        }
    }
    g.fill(cx, ry + 2, cx + 1, ry + radarSize - 2, C_GRID);
    g.fill(rx + 2, cy, rx + radarSize - 2, cy + 1, C_GRID);
    g.fill(cx - 2, cy - 2, cx + 3, cy + 3, C_ACCENT);
    g.drawCenteredString(this.font, "N", cx, ry + 4, RadarGuiTheme.C_MUTED);

    long t = Minecraft.getInstance().level != null ? Minecraft.getInstance().level.getGameTime() : 0;
    float pt = Minecraft.getInstance().getFrameTime();
    float rate = com.yourname.radaraddon.radar.RadarAntennaMotion.liveRateDegPerTick(
            Minecraft.getInstance().level, menu.getBlockPos());
    boolean illum = com.yourname.radaraddon.radar.RadarAntennaMotion.isStaring(
            Minecraft.getInstance().level, menu.getBlockPos());
    int scanAngle;
    if (lastReceivedMode == SearchRadarBlockEntity.RadarMode.TWS) {
        float live = com.yourname.radaraddon.radar.RadarAntennaMotion.liveInSector(
                Minecraft.getInstance().level, menu.getBlockPos(),
                lastReceivedScanAngle, SearchRadarBlockEntity.TWS_HALF_ANGLE,
                lastReceivedScanAngle, pt);
        scanAngle = Math.round(live);
        drawTwsSector(g, cx, cy, radarCenter - 2, lastReceivedScanAngle);
        double trail = illum ? 18 : com.yourname.radaraddon.radar.RadarAntennaMotion.trailForRate(28f, rate);
        RadarGuiTheme.drawSweepTrail(g, cx, cy, radarCenter - 2, scanAngle, signedTrail(trail, scanAngle));
    } else {
        float live = com.yourname.radaraddon.radar.RadarAntennaMotion.liveOrPacket(
                Minecraft.getInstance().level, menu.getBlockPos(), Float.NaN, pt);
        scanAngle = !Float.isNaN(live) ? Math.round(live)
                : (narrowScanMode
                ? Math.round(com.yourname.radaraddon.radar.RadarAntennaMotion.sectorHeading(
                        (float) manualScanAngle, 30.0f, t))
                : Math.round(com.yourname.radaraddon.radar.RadarAntennaMotion.spinHeading(t)));
        if (narrowScanMode) {
            drawSectorLines(g, cx, cy, radarCenter - 2, manualScanAngle);
        }
        double base = narrowScanMode ? 22.0 : 52.0;
        double trail = illum ? 18 : com.yourname.radaraddon.radar.RadarAntennaMotion.trailForRate((float) base, rate);
        RadarGuiTheme.drawSweepTrail(g, cx, cy, radarCenter - 2, scanAngle, signedTrail(trail, scanAngle));
    }
    float prevSweep = lastSweepHeading;
    lastSweepHeading = scanAngle;

    int periodTicks = Math.max(6, (int) (360.0f / Math.max(1.2f, Math.abs(rate))));
    int periodId = (int) (t / periodTicks);
    if (periodId != lastSweepPeriodId) {
        sweptThisPeriod.clear();
        lastSweepPeriodId = periodId;
    }

    // 回退路径也填充列表用的 RCS（无墙屏 painter 时）
    List<ShipScanResult> candidates = new ArrayList<>(lastReceivedResults);
    if (narrowScanMode && lastReceivedMode == SearchRadarBlockEntity.RadarMode.SCAN) {
        candidates.removeIf(ship -> {
            double relX = ship.center.x - lastReceivedRadarWorldPos.x;
            double relZ = ship.center.z - lastReceivedRadarWorldPos.z;
            double shipAngle = Math.toDegrees(Math.atan2(relZ, relX));
            double diff = normalizeAngle(shipAngle - manualScanAngle);
            return Math.abs(diff) > 30;
        });
    }

    Vec3 radarPos = lastReceivedRadarWorldPos;
    double scale = radarCenter / (double) Math.max(1, displayRadius);
    double sweepHalf = lastReceivedMode == SearchRadarBlockEntity.RadarMode.TWS ? 8.0 : SWEEP_HALF_WIDTH;

    for (ShipScanResult ship : candidates) {
        double relX = ship.center.x - radarPos.x;
        double relZ = ship.center.z - radarPos.z;
        double dist = Math.hypot(relX, relZ);
        if (dist > displayRadius) continue;

        double shipAngle = Math.toDegrees(Math.atan2(relZ, relX));
        if (shipAngle < 0) shipAngle += 360;
        boolean inBeam = Float.isNaN(prevSweep)
                ? Math.abs(normalizeAngle(shipAngle - scanAngle)) <= sweepHalf
                : com.yourname.radaraddon.radar.RadarAntennaMotion.onSweptArc(
                        shipAngle, prevSweep, scanAngle, (float) sweepHalf);

        if (lastReceivedMode == SearchRadarBlockEntity.RadarMode.TWS) {
            double twsDiff = Math.abs(normalizeAngle(shipAngle - lastReceivedScanAngle));
            if (twsDiff > 75 && !ship.iffFriend) continue;
        }

        if (ship.iffFriend) {
            int px = (int) (cx + relX * scale);
            int py = (int) (cy + relZ * scale);
            if (Math.hypot(px - cx, py - cy) > radarCenter - 3) continue;
            RadarWorkstationUi.drawIffFriendBlip(g, this.font, px, py);
            if (selectedIndex >= 0 && selectedIndex < displayResults.size()
                    && displayResults.get(selectedIndex).shipId == ship.shipId) {
                drawCircle(g, px, py, 8, C_ACCENT);
            }
            continue;
        }

        if (inBeam) sweptThisPeriod.add(ship.shipId);
        var q = echoFor(ship);
        float snr = com.yourname.radaraddon.radar.SearchEchoQuality.flicker(q, System.currentTimeMillis(), ship.shipId);
        int px = (int) (cx + relX * scale);
        int py = (int) (cy + relZ * scale);
        if (Math.hypot(px - cx, py - cy) > radarCenter - 3) continue;

        int blip = Math.max(2, Math.min(6, (int) (ship.maxDim / 8)));
        int alpha = Math.max(0x48, Math.min(0xFF, (int) (0x40 + snr * 0xBF)));
        int col = (alpha << 24) | (ship.getColor() & 0x00FFFFFF);

        if (inBeam) {
            g.fill(px - blip - 1, py - blip - 1, px + blip + 2, py + blip + 2, 0x3300E5FF);
        }
        g.fill(px - blip / 2, py - blip / 2, px + blip / 2 + 1, py + blip / 2 + 1, col);
        if (selectedIndex >= 0 && selectedIndex < displayResults.size()
                && displayResults.get(selectedIndex).shipId == ship.shipId) {
            drawCircle(g, px, py, blip + 3, C_ACCENT);
        }
    }

    if (lastReceivedJammed) {
        RadarWorkstationUi.drawJamSnow(g, this.font, rx, ry, radarSize);
    }
}

private void drawTwsSector(GuiGraphics g, int cx, int cy, int radius, double centerAngle) {
    double startRad = Math.toRadians(centerAngle - 75.0);
    double endRad = Math.toRadians(centerAngle + 75.0);
    for (double a = startRad; a <= endRad; a += 0.02) {
        int x = (int)(cx + radius * Math.cos(a));
        int y = (int)(cy + radius * Math.sin(a));
        g.fill(x, y, x + 1, y + 1, 0xAA00FFFF);
    }
    int x1 = (int)(cx + radius * Math.cos(startRad));
    int y1 = (int)(cy + radius * Math.sin(startRad));
    int x2 = (int)(cx + radius * Math.cos(endRad));
    int y2 = (int)(cy + radius * Math.sin(endRad));
    drawLine(g, cx, cy, x1, y1, C_ACCENT);
    drawLine(g, cx, cy, x2, y2, C_ACCENT);
}

private void drawSectorLines(GuiGraphics g, int cx, int cy, int radius, double angle) {
    double startRad = Math.toRadians(angle - 30);
    double endRad = Math.toRadians(angle + 30);
    for (double a = startRad; a <= endRad; a += 0.02) {
        int x = cx + (int)(radius * Math.cos(a));
        int y = cy + (int)(radius * Math.sin(a));
        g.fill(x, y, x + 1, y + 1, 0x6600FFFF);
    }
    int x1 = cx + (int)(radius * Math.cos(startRad));
    int y1 = cy + (int)(radius * Math.sin(startRad));
    int x2 = cx + (int)(radius * Math.cos(endRad));
    int y2 = cy + (int)(radius * Math.sin(endRad));
    drawLine(g, cx, cy, x1, y1, C_ACCENT);
    drawLine(g, cx, cy, x2, y2, C_ACCENT);
}

private void drawLine(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
    int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
    int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
    int err = dx - dy;
    while (true) {
        g.fill(x0, y0, x0 + 1, y0 + 1, color);
        if (x0 == x1 && y0 == y1) break;
        int e2 = 2 * err;
        if (e2 > -dy) { err -= dy; x0 += sx; }
        if (e2 < dx) { err += dx; y0 += sy; }
    }
}

private void drawCircle(GuiGraphics g, int cx, int cy, int r, int color) {
    for (int i = 0; i < 360; i += 10) {
        double rad = Math.toRadians(i);
        int x = (int) (cx + r * Math.cos(rad));
        int y = (int) (cy + r * Math.sin(rad));
        g.fill(x, y, x + 1, y + 1, color);
    }
}

private void drawShipList(GuiGraphics g) {
    int listX = this.leftPos + panelX;
    int listTop = this.topPos + listY;
    int listWidth = panelW;
    int bottom = this.topPos + btnBarY - 6;
    int detailH = 78;
    int listBodyH = Math.max(lineHeight * 3, bottom - listTop - detailH - 8);
    int rows = Math.max(3, listBodyH / lineHeight);
    listMaxLines = rows;

    // 表头
    g.fill(listX - 2, listTop - 14, listX + listWidth, listTop - 2, 0xFF06140C);
    g.drawString(this.font, "ID", listX + 2, listTop - 12, RadarWorkstationUi.MIL_MUTED, false);
    g.drawString(this.font, "BRG", listX + 28, listTop - 12, RadarWorkstationUi.MIL_MUTED, false);
    g.drawString(this.font, "RNG", listX + 58, listTop - 12, RadarWorkstationUi.MIL_MUTED, false);
    g.drawString(this.font, "TYP", listX + 96, listTop - 12, RadarWorkstationUi.MIL_MUTED, false);
    if (listWidth > 160) {
        g.drawString(this.font, "CRS", listX + 124, listTop - 12, RadarWorkstationUi.MIL_MUTED, false);
        g.drawString(this.font, "SPD", listX + 156, listTop - 12, RadarWorkstationUi.MIL_MUTED, false);
    }

    g.fill(listX - 2, listTop - 2, listX + listWidth, listTop + listBodyH + 2, 0xFF040A06);
    g.fill(listX - 2, listTop - 2, listX + listWidth, listTop - 1, RadarWorkstationUi.MIL_PHOS_DIM);

    if (displayResults.isEmpty()) {
        if (VS2ReflectionHelper.isVS2Present()) {
            g.drawCenteredString(this.font, "SCANNING…", listX + listWidth / 2,
                    listTop + listBodyH / 2 - 4, RadarWorkstationUi.MIL_MUTED);
            g.drawCenteredString(this.font, "等待扫线照射", listX + listWidth / 2,
                    listTop + listBodyH / 2 + 8, RadarWorkstationUi.MIL_MUTED);
        } else {
            g.drawString(this.font, "NO VS2", listX + 4, listTop + 8, RadarWorkstationUi.MIL_WARN, false);
        }
    } else {
        Vec3 origin = lastReceivedRadarWorldPos != null ? lastReceivedRadarWorldPos : Vec3.ZERO;
        for (int i = 0; i < rows; i++) {
            int idx = i + scrollOffset;
            if (idx >= displayResults.size()) break;
            ShipScanResult ship = displayResults.get(idx);
            int color = ship.iffFriend ? RadarWorkstationUi.MIL_FRIEND
                    : (ship.volume > 5000 ? RadarWorkstationUi.MIL_WARN
                    : (ship.volume > 500 ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_PHOS));
            int rowY = listTop + i * lineHeight;
            if (idx == selectedIndex) {
                g.fill(listX - 1, rowY - 1, listX + listWidth - 1, rowY + lineHeight - 1, 0x3322AA44);
                g.fill(listX - 1, rowY - 1, listX + 1, rowY + lineHeight - 1, RadarWorkstationUi.MIL_PHOS);
            }
            double brg = ship.bearingFrom(origin);
            String rng = useNm ? String.format("%.1f", ship.distance / 1850.0) : String.format("%.0f", ship.distance);
            double spd = Math.hypot(ship.velocity.x, ship.velocity.z);
            g.drawString(this.font, String.format("%02d", idx + 1), listX + 2, rowY, color, false);
            g.drawString(this.font, String.format("%03.0f", brg), listX + 28, rowY, color, false);
            g.drawString(this.font, rng, listX + 58, rowY, color, false);
            g.drawString(this.font, echoType(ship), listX + 96, rowY, color, false);
            if (listWidth > 160) {
                g.drawString(this.font, String.format("%03.0f", ship.courseDeg()), listX + 124, rowY, RadarWorkstationUi.MIL_TEXT, false);
                g.drawString(this.font, String.format("%.1f", spd), listX + 156, rowY, RadarWorkstationUi.MIL_TEXT, false);
            }
        }
    }

    // 下方详情区填满空白
    int dy = listTop + listBodyH + 6;
    RadarWorkstationUi.drawGroupBox(g, this.font, listX - 2, dy, listWidth + 4, detailH, "HOOK");
    g.fill(listX, dy + 8, listX + listWidth, dy + detailH - 2, 0xFF040A06);
    if (selectedIndex >= 0 && selectedIndex < displayResults.size()) {
        ShipScanResult s = displayResults.get(selectedIndex);
        Vec3 origin = lastReceivedRadarWorldPos != null ? lastReceivedRadarWorldPos : Vec3.ZERO;
        int tx = listX + 4;
        int ty = dy + 12;
        int lw = 28;
        RadarWorkstationUi.drawReadout(g, this.font, tx, ty, lw, "TK",
                String.format("#%d", s.shipId), s.iffFriend ? RadarWorkstationUi.MIL_FRIEND : RadarWorkstationUi.MIL_AMBER);
        ty += 11;
        RadarWorkstationUi.drawReadout(g, this.font, tx, ty, lw, "BRG",
                String.format("%03.0f°", s.bearingFrom(origin)), RadarWorkstationUi.MIL_TEXT);
        ty += 11;
        String rng = useNm ? String.format("%.2fNM", s.distance / 1850.0) : String.format("%.0fm", s.distance);
        RadarWorkstationUi.drawReadout(g, this.font, tx, ty, lw, "RNG", rng, RadarWorkstationUi.MIL_TEXT);
        ty += 11;
        RadarWorkstationUi.drawReadout(g, this.font, tx, ty, lw, "CRS",
                String.format("%03.0f°", s.courseDeg()), RadarWorkstationUi.MIL_TEXT);
        int tx2 = listX + listWidth / 2;
        ty = dy + 12;
        RadarWorkstationUi.drawReadout(g, this.font, tx2, ty, lw, "SPD",
                String.format("%.1fm/s", Math.hypot(s.velocity.x, s.velocity.z)), RadarWorkstationUi.MIL_TEXT);
        ty += 11;
        RadarWorkstationUi.drawReadout(g, this.font, tx2, ty, lw, "ALT",
                String.format("%.0f", s.center.y), RadarWorkstationUi.MIL_TEXT);
        ty += 11;
        RadarWorkstationUi.drawReadout(g, this.font, tx2, ty, lw, "CLS",
                s.iffFriend ? s.typeCode() + "/FND" : echoType(s),
                s.iffFriend ? RadarWorkstationUi.MIL_FRIEND : RadarWorkstationUi.MIL_AMBER);
        ty += 11;
        RadarWorkstationUi.drawReadout(g, this.font, tx2, ty, lw, "VOL",
                String.format("%.0f", s.volume), RadarWorkstationUi.MIL_MUTED);
    } else {
        g.drawCenteredString(this.font, "选择航迹查看详情", listX + listWidth / 2, dy + detailH / 2, RadarWorkstationUi.MIL_MUTED);
        g.drawCenteredString(this.font, "或点 PPI 目标 / TO FC 移交", listX + listWidth / 2, dy + detailH / 2 + 12, RadarWorkstationUi.MIL_MUTED);
    }
}

private void drawAntennaPage(GuiGraphics g) {
    int listX = this.leftPos + panelX;
    int toolY = this.topPos + listY;
    int listWidth = panelW;
    g.drawString(this.font, "ID", listX + 2, toolY + 2, RadarWorkstationUi.MIL_MUTED, false);
    int listTop = antListTop();
    int bottom = this.topPos + btnBarY - 6;
    int h = Math.max(AntennaBindUi.ROW_H * 3, bottom - listTop - 8);
    AntennaBindUi.draw(g, this.font, listX, listTop, listWidth, h, antRows, antSelected, antLost,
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

@Override
public boolean mouseClicked(double mouseX, double mouseY, int button) {
    if (iff != null && iff.clickDigits(this, mouseX, mouseY)) return true;
    if (RadarFieldFocus.click(this, mouseX, mouseY, button, iff != null ? iff.box : null, csInput, antCsInput)) {
        return true;
    }
    if (button == 0 && antPage) {
        int listX = this.leftPos + panelX;
        int listTop = antListTop();
        var hit = AntennaBindUi.hit(mouseX, mouseY, listX, listTop, panelW, antRows.size());
        if (hit != null) {
            antSelected = hit.row();
            if (antSelected >= 0 && antSelected < antRows.size()) {
                if (antCsInput != null) antCsInput.setValue(antRows.get(antSelected).callsign());
                AntennaBindUi.send(menu.getBlockPos(), antRows.get(antSelected), hit.action());
            }
            return true;
        }
    }
    if (button == 0) {
        if (lastReceivedMode == SearchRadarBlockEntity.RadarMode.TWS) {
            int rx = this.leftPos + radarX;
            int ry = this.topPos + radarY;
            int cx = rx + radarCenter;
            int cy = ry + radarCenter;
            if (mouseX >= rx && mouseX <= rx + radarSize && mouseY >= ry && mouseY <= ry + radarSize) {
                double dx = mouseX - cx;
                double dy = mouseY - cy;
                double angle = Math.toDegrees(Math.atan2(dy, dx));
                lastReceivedScanAngle = (float) angle;
                SensorFeedCache.setSearchScanAngle(menu.getBlockPos(), (float) angle);
                RadarAddonNetwork.INSTANCE.sendToServer(new SetScanAnglePacket(menu.getBlockPos(), (float) angle));
                return true;
            }
        } else if (narrowScanMode && lastReceivedMode == SearchRadarBlockEntity.RadarMode.SCAN) {
            int rx = this.leftPos + radarX;
            int ry = this.topPos + radarY;
            int cx = rx + radarCenter;
            int cy = ry + radarCenter;
            if (mouseX >= rx && mouseX <= rx + radarSize && mouseY >= ry && mouseY <= ry + radarSize) {
                double dx = mouseX - cx;
                double dy = mouseY - cy;
                double angle = Math.toDegrees(Math.atan2(dy, dx));
                if (angle < 0) angle += 360;
                this.manualScanAngle = angle;
                lastReceivedScanAngle = (float) angle;
                SensorFeedCache.setSearchScanAngle(menu.getBlockPos(), (float) angle);
                RadarAddonNetwork.INSTANCE.sendToServer(new SetScanAnglePacket(menu.getBlockPos(), (float) angle));
                return true;
            }
        }
        if (!antPage) {
            int listX = this.leftPos + panelX;
            int listTop = this.topPos + listY;
            if (mouseX >= listX && mouseX <= listX + panelW
                    && mouseY >= listTop && mouseY <= listTop + listMaxLines * lineHeight) {
                int row = (int) ((mouseY - listTop) / lineHeight);
                int idx = row + scrollOffset;
                if (idx >= 0 && idx < displayResults.size()) {
                    selectedIndex = idx;
                    return true;
                }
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
    if (RadarFieldFocus.keyPressed(this, key, scan, mods, iff != null ? iff.box : null, csInput, antCsInput)) {
        return true;
    }
    return super.keyPressed(key, scan, mods);
}

@Override
public boolean charTyped(char code, int mods) {
    if (RadarFieldFocus.charTyped(code, mods, iff != null ? iff.box : null, csInput, antCsInput)) {
        return true;
    }
    return super.charTyped(code, mods);
}

@Override
protected void containerTick() {
    super.containerTick();
    RadarFieldFocus.tick(iff != null ? iff.box : null, csInput, antCsInput);
}

@Override
public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
    if (displayResults.size() > listMaxLines) {
        scrollOffset = (int) Math.max(0, Math.min(displayResults.size() - listMaxLines, scrollOffset - delta));
    }
    return super.mouseScrolled(mouseX, mouseY, delta);
}

@Override
public void removed() {
    AntennaBindClient.setOpen(null);
    com.yourname.radaraddon.client.ShaderPipelineCompat.restoreAfterGui();
    super.removed();
}

@Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}
@Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {}

/** 与墙屏共用 SensorFeedCache。 */
private void hydrateFromCache() {
    SensorFeedCache.SearchFeed f = SensorFeedCache.getSearch(menu.getBlockPos());
    if (f == null) return;
    lastReceivedResults = new ArrayList<>(f.results);
    lastReceivedRadius = f.radius;
    lastReceivedPos = f.pos;
    lastReceivedRadarWorldPos = f.radarWorldPos;
    lastReceivedJammed = f.jammed;
    powered = f.powered;
    warmingUp = f.warmingUp;
    warmUpTicks = f.warmUpTicks;
    coolingDown = f.coolingDown;
    coolDownTicks = f.coolDownTicks;
    lastReceivedBand = f.band;
    lastReceivedMode = f.mode;
    lastReceivedScanAngle = f.scanAngle;
    ownIffCode = f.ownIffCode;
    lastReceivedFeedOk = f.feedOk;
    lastReceivedAperture = f.aperture;
    lastReceivedBeamHalf = f.beamHalfDeg;
    lastReceivedFreqGHz = f.freqGHz;
    lastReceivedFeedHpbw = f.feedHpbw;
    lastReceivedApW = f.apW;
    lastReceivedApH = f.apH;
    if (f.channelShortName != null && !f.channelShortName.isEmpty()) {
        lastReceivedChannelShort = f.channelShortName;
    }
}

private String rfTitle() {
    return String.format("%s %.2f GHz · HPBW %.0f° · %s",
            lastReceivedBand != null ? lastReceivedBand.code : "S",
            lastReceivedFreqGHz,
            lastReceivedFeedHpbw,
            lastReceivedMode != null ? lastReceivedMode.name() : "SCAN");
}
}
