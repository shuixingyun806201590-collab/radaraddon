package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.network.PhysDiagActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.ops.OpsDiag;
import com.yourname.radaraddon.vs2.PhysicsAdvisor;
import com.yourname.radaraddon.vs2.PhysicsHistoryLog;
import com.yourname.radaraddon.vs2.PhysicsTelemetryRisk;
import com.yourname.radaraddon.vs2.PhysicsTelemetryShipSample;
import com.yourname.radaraddon.vs2.PhysicsTelemetrySnap;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/**
 * VS 物理诊断台。/vsphys gui（权限 3）。
 * 智诊页：原因/方案 + 按资产风险分级一键执行（安全项可批量，高风险需审核）。
 */
public class PhysDiagScreen extends Screen {

    private static final int W = 420;
    private static final int H = 268;

    private PhysicsTelemetrySnap snap;
    private OpsDiag ops = OpsDiag.EMPTY;
    private PhysicsHistoryLog.ReportView history;
    private List<PhysicsAdvisor.Item> adviceItems = List.of();
    private PhysDiagPage page = PhysDiagPage.ADVISOR;
    private int selected = 0;
    private int selectedAdvice = 0;
    private int selectedIncident = 0;
    private int fleetScroll = 0;
    private int knowledgeScroll = 0;
    private int adviceScroll = 0;
    private int advisorScroll = 0;
    private int incidentScroll = 0;
    private EditBox renameBox;
    private Button btnTp, btnPull, btnDel, btnRename, btnFreeze, btnUnfreeze;
    private Button btnSleepParked, btnAutoSleep, btnYard, btnExtreme, btnBench, btnScore, btnCalm, btnUnfreezeAll;
    private Button btnAutoRemediation, btnRemediateOne, btnAutoReclaim24h;
    private Button btnSwExtreme, btnSwSleep, btnSwSoft, btnSwBoost;
    private Button btnSwAff, btnSwSync, btnSwVoxel, btnSwRem;
    private Button btnSw24h, btnSw7d, btnSwMarket, btnSwExpire;
    private Button btnSwItems, btnSwMobs, btnSwStrike, btnSwWreck, btnSwMyship, btnSwAllOff, btnSwRadarDiag, btnSwBaseRaid;
    private boolean radarDiagOn;
    private Button btnArenaAbort, btnArenaOpen, btnArenaStatus, btnOpsMap;
    private Button btnAiBoost, btnSweepAutoI, btnSweepAutoM, btnSweepInterval, btnItemCap, btnMobCap;
    private Button btnAddFilter, btnDelFilter, btnSweepNowI, btnSweepNowM;
    private EditBox filterBox;
    private int selectedFilter;
    private Button btnAdviceExec, btnAdviceBatch;
    private Button btnAttribAuto, btnAttribShip, btnAttribClear, btnOpsPreset;
    private Button btnExportReport, btnRefreshHistory;
    private int left, top;
    private int deleteConfirmTicks = 0;
    private long deleteConfirmId = -1;
    private int highRiskConfirmTicks = 0;
    private String highRiskConfirmKey = "";
    private int remediateConfirmTicks = 0;

    // 列表热区（供滚轮判定）
    private int listX, listY, listW, listH;
    private int fleetVisible = 8;
    private int knowledgeVisible = 12;
    private int adviceVisible = 5;
    private int advisorVisible = 5;

    public PhysDiagScreen(PhysicsTelemetrySnap snapshot) {
        this(snapshot, OpsDiag.EMPTY);
    }

    public PhysDiagScreen(PhysicsTelemetrySnap snapshot, OpsDiag ops) {
        super(Component.literal("VS Physics Diag"));
        this.snap = snapshot;
        this.ops = ops == null ? OpsDiag.EMPTY : ops;
        rebuildAdvice();
    }

    public void applyRadarDiag(boolean on) {
        this.radarDiagOn = on;
        updateActionButtons();
    }

    public void applyOps(OpsDiag next) {
        this.ops = next == null ? OpsDiag.EMPTY : next;
        updateActionButtons();
    }

    public void applySnapshot(PhysicsTelemetrySnap snapshot) {
        this.snap = snapshot;
        rebuildAdvice();
        if (selected >= snap.topSuspects().size()) selected = Math.max(0, snap.topSuspects().size() - 1);
        if (renameBox != null && selectedShip() != null) {
            renameBox.setValue(selectedShip().name());
        }
        updateActionButtons();
    }

    private void rebuildAdvice() {
        adviceItems = PhysicsAdvisor.analyze(snap);
        if (selectedAdvice >= adviceItems.size()) {
            selectedAdvice = Math.max(0, adviceItems.size() - 1);
        }
        highRiskConfirmTicks = 0;
        highRiskConfirmKey = "";
        remediateConfirmTicks = 0;
    }

    public void applyHistory(PhysicsHistoryLog.ReportView view) {
        this.history = view;
        if (history != null && selectedIncident >= history.incidents().size()) {
            selectedIncident = Math.max(0, history.incidents().size() - 1);
        }
    }

    private void requestHistory() {
        RadarAddonNetwork.INSTANCE.sendToServer(
                new PhysDiagActionPacket(PhysDiagActionPacket.Action.REQUEST_HISTORY, 0, ""));
    }

    private PhysicsAdvisor.Item selectedAdviceItem() {
        if (adviceItems.isEmpty()) return null;
        if (selectedAdvice < 0 || selectedAdvice >= adviceItems.size()) return null;
        return adviceItems.get(selectedAdvice);
    }

    private PhysicsTelemetryShipSample selectedShip() {
        if (snap == null || snap.topSuspects().isEmpty()) return null;
        if (selected < 0 || selected >= snap.topSuspects().size()) return null;
        return snap.topSuspects().get(selected);
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        clearWidgets();

        addRenderableWidget(new RadarGuiTheme.SelectableButton(
                left + 8, top + 24, 32, 16, Component.literal("智诊"),
                b -> { page = PhysDiagPage.ADVISOR; updateActionButtons(); }, () -> page == PhysDiagPage.ADVISOR));
        addRenderableWidget(new RadarGuiTheme.SelectableButton(
                left + 42, top + 24, 32, 16, Component.literal("总览"),
                b -> { page = PhysDiagPage.OVERVIEW; updateActionButtons(); }, () -> page == PhysDiagPage.OVERVIEW));
        addRenderableWidget(new RadarGuiTheme.SelectableButton(
                left + 76, top + 24, 32, 16, Component.literal("舰队"),
                b -> { page = PhysDiagPage.FLEET; updateActionButtons(); }, () -> page == PhysDiagPage.FLEET));
        addRenderableWidget(new RadarGuiTheme.SelectableButton(
                left + 110, top + 24, 32, 16, Component.literal("调度"),
                b -> { page = PhysDiagPage.STRATEGY; updateActionButtons(); }, () -> page == PhysDiagPage.STRATEGY));
        addRenderableWidget(new RadarGuiTheme.SelectableButton(
                left + 144, top + 24, 32, 16, Component.literal("开关"),
                b -> { page = PhysDiagPage.SWITCHES; updateActionButtons(); }, () -> page == PhysDiagPage.SWITCHES));
        addRenderableWidget(new RadarGuiTheme.SelectableButton(
                left + 178, top + 24, 32, 16, Component.literal("清扫"),
                b -> { page = PhysDiagPage.CLEAN; updateActionButtons(); }, () -> page == PhysDiagPage.CLEAN));
        addRenderableWidget(new RadarGuiTheme.SelectableButton(
                left + 212, top + 24, 32, 16, Component.literal("报告"),
                b -> {
                    page = PhysDiagPage.REPORT;
                    requestHistory();
                    updateActionButtons();
                }, () -> page == PhysDiagPage.REPORT));
        addRenderableWidget(new RadarGuiTheme.SelectableButton(
                left + 246, top + 24, 34, 16, Component.literal("知识"),
                b -> { page = PhysDiagPage.KNOWLEDGE; updateActionButtons(); }, () -> page == PhysDiagPage.KNOWLEDGE));
        // PL-010：活动载具管理（独立界面，独立通道 radaraddon:event；"返回"回到本界面）
        addRenderableWidget(new RadarGuiTheme.SelectableButton(
                left + 282, top + 24, 34, 16, Component.literal("活动"),
                b -> com.yourname.radaraddon.eventveh.net.EventVehNetwork.sendToServer(
                        new com.yourname.radaraddon.eventveh.net.EventVehActionPacket(
                                com.yourname.radaraddon.eventveh.EventVehAction.REQUEST_STATE, null, 0L, 1, "")),
                () -> false));

        addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + W - 37, top + 24, 31, 16, Component.literal("刷新"),
                b -> {
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new PhysDiagActionPacket(PhysDiagActionPacket.Action.REFRESH, 0, ""));
                    if (page == PhysDiagPage.REPORT) requestHistory();
                }));

        addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 318, top + 24, 29, 16, Component.literal("HUD"),
                b -> toggleOfficialVsHud()));
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 349, top + 24, 32, 16, Component.literal("耗时"),
                b -> { if(minecraft!=null && minecraft.player!=null) minecraft.player.connection.sendCommand("vsphys profile"); }));

        addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + W - 72, top + H - 24, 64, 16, Component.literal("退出"),
                b -> onClose()));

        renameBox = new EditBox(font, left + 220, top + H - 46, 100, 14, Component.literal("name"));
        renameBox.setMaxLength(48);
        renameBox.setValue(selectedShip() != null ? selectedShip().name() : "");
        renameBox.setTextColor(0xC8E8FF);
        addRenderableWidget(renameBox);

        // 底栏一排，避免冻结键被挤成「像灰掉」
        btnFreeze = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 8, top + H - 24, 40, 16, Component.literal("冻结"),
                b -> act(PhysDiagActionPacket.Action.FREEZE)));
        btnUnfreeze = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 52, top + H - 24, 40, 16, Component.literal("解冻"),
                b -> act(PhysDiagActionPacket.Action.UNFREEZE)));
        btnTp = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 96, top + H - 24, 40, 16, Component.literal("到船"),
                b -> act(PhysDiagActionPacket.Action.TP_TO_SHIP)));
        btnPull = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 140, top + H - 24, 40, 16, Component.literal("拉船"),
                b -> act(PhysDiagActionPacket.Action.PULL_SHIP_HERE)));
        btnDel = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 184, top + H - 24, 40, 16, Component.literal("删除"),
                b -> onDeleteClick()));
        btnRename = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 228, top + H - 24, 40, 16, Component.literal("改名"),
                b -> {
                    String n = renameBox != null ? renameBox.getValue() : "";
                    PhysicsTelemetryShipSample s = selectedShip();
                    if (s == null) return;
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new PhysDiagActionPacket(PhysDiagActionPacket.Action.RENAME, s.id(), n));
                }));

        btnSleepParked = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 8, top + 204, 96, 16, Component.literal("休眠停泊"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.SLEEP_PARKED, 0, ""))));
        btnAutoSleep = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 108, top + 204, 96, 16, Component.literal("自动休眠"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.TOGGLE_AUTO_SLEEP, 0, ""))));
        btnExtreme = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 208, top + 204, 96, 16, Component.literal("极致优化"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.TOGGLE_EXTREME, 0, ""))));
        btnCalm = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 8, top + 222, 96, 16, Component.literal("救急收尾"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.CALM_ALL, 0, ""))));
        btnUnfreezeAll = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 108, top + 222, 96, 16, Component.literal("解冻全部"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.UNFREEZE_ALL, 0, ""))));
        btnBench = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 308, top + 222, 96, 16, Component.literal("自动对比"),
                b -> {
                    String line = snap != null && snap.benchLine() != null ? snap.benchLine() : "";
                    if (line.startsWith("【对比中】")) {
                        RadarAddonNetwork.INSTANCE.sendToServer(
                                new PhysDiagActionPacket(PhysDiagActionPacket.Action.BENCH_CANCEL, 0, ""));
                    } else {
                        RadarAddonNetwork.INSTANCE.sendToServer(
                                new PhysDiagActionPacket(PhysDiagActionPacket.Action.BENCH_START, 0, ""));
                    }
                }));
        btnScore = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 208, top + 222, 96, 16, Component.literal("跑分"),
                b -> {
                    String line = snap != null && snap.benchLine() != null ? snap.benchLine() : "";
                    if (line.startsWith("【跑分中】")) {
                        RadarAddonNetwork.INSTANCE.sendToServer(
                                new PhysDiagActionPacket(PhysDiagActionPacket.Action.SCORE_CANCEL, 0, ""));
                    } else {
                        RadarAddonNetwork.INSTANCE.sendToServer(
                                new PhysDiagActionPacket(PhysDiagActionPacket.Action.SCORE_START, 0, ""));
                    }
                }));
        btnYard = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 308, top + 204, 96, 16, Component.literal("回收站"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.OPEN_RECYCLE_BIN, 0, ""))));
        btnAutoRemediation = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 8, top + 168, 96, 16, Component.literal("排障告警"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.TOGGLE_AUTO_REMEDIATION, 0, ""))));
        btnRemediateOne = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 108, top + 168, 96, 16, Component.literal("审核排障"),
                b -> onRemediateClick()));
        btnAutoReclaim24h = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 208, top + 168, 116, 16, Component.literal("24h自动回收"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.TOGGLE_AUTO_RECLAIM_24H, 0, ""))));

        btnArenaStatus = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 8, top + 186, 110, 16, Component.literal("对战状态"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.ARENA_STATUS, 0, ""))));
        btnArenaAbort = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 126, top + 186, 110, 16, Component.literal("§c中止对战"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.ARENA_ABORT, 0, ""))));
        btnArenaOpen = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 244, top + 186, 80, 16, Component.literal("对战大厅"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.ARENA_OPEN, 0, ""))));
        btnOpsMap = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 328, top + 186, 84, 16, Component.literal("运维图"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new com.yourname.radaraddon.network.OpsMapActionPacket(
                                com.yourname.radaraddon.network.OpsMapActionPacket.Action.OPEN, 0))));

        btnSwExtreme = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 8, top + 58, 98, 16, Component.literal("极致优化"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_EXTREME)));
        btnSwSleep = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 110, top + 58, 98, 16, Component.literal("自动休眠"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_AUTO_SLEEP)));
        btnSwSoft = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 212, top + 58, 98, 16, Component.literal("软调档"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_SOFT)));
        btnSwBoost = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 314, top + 58, 98, 16, Component.literal("线程提权"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_BOOST_PRIORITY)));
        btnSwAff = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 8, top + 76, 98, 16, Component.literal("CPU绑核"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_BOOST_AFFINITY)));
        btnSwSync = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 110, top + 76, 98, 16, Component.literal("同步物理"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_SYNC_PHYS)));
        btnSwVoxel = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 212, top + 76, 98, 16, Component.literal("体素观测"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_VOXEL_LOD)));
        btnSwRem = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 314, top + 76, 98, 16, Component.literal("排障告警"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_AUTO_REMEDIATION)));
        btnSw24h = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 8, top + 94, 98, 16, Component.literal("24h回收"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_AUTO_RECLAIM_24H)));
        btnSw7d = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 110, top + 94, 98, 16, Component.literal("7天离线"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_OWNER_OFFLINE_RECLAIM)));
        btnSwMarket = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 212, top + 94, 98, 16, Component.literal("市场3天"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_MARKET_EXPIRE)));
        btnSwExpire = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 314, top + 94, 98, 16, Component.literal("回收14天"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_UNCLAIMED_EXPIRE)));
        btnSwItems = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 8, top + 112, 98, 16, Component.literal("掉落清扫"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_SWEEP_ITEMS)));
        btnSwMobs = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 110, top + 112, 98, 16, Component.literal("实体清扫"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_SWEEP_MOBS)));
        btnSwStrike = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 212, top + 112, 98, 16, Component.literal("炸战区"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_STRIKE_ZONE)));
        btnSwWreck = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 314, top + 112, 98, 16, Component.literal("AI残骸"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_AI_WRECK)));
        btnSwMyship = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 8, top + 130, 200, 16, Component.literal("玩家myship"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_PLAYER_MYSHIP)));
        btnSwAllOff = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 212, top + 130, 200, 16, Component.literal("§c全部关闭侵入"),
                b -> sendSw(PhysDiagActionPacket.Action.INVASIVE_ALL_OFF)));
        btnSwRadarDiag = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 8, top + 148, 200, 16, Component.literal("诊断记录"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_RADAR_DIAG)));
        btnSwBaseRaid = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 212, top + 148, 200, 16, Component.literal("基地空袭"),
                b -> sendSw(PhysDiagActionPacket.Action.TOGGLE_BASE_RAID)));

        btnAiBoost = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 8, top + 58, 96, 16, Component.literal("AI加速"),
                b -> {
                    int cur = ops == null ? 100 : ops.aiBoost;
                    int next = cur < 150 ? 150 : (cur < 200 ? 200 : (cur < 300 ? 300 : 100));
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new PhysDiagActionPacket(PhysDiagActionPacket.Action.SET_AI_BOOST, next, ""));
                }));
        btnSweepAutoI = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 108, top + 58, 96, 16, Component.literal("自动清掉落"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.TOGGLE_SWEEP_ITEMS, 0, ""))));
        btnSweepAutoM = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 208, top + 58, 96, 16, Component.literal("自动清实体"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.TOGGLE_SWEEP_MOBS, 0, ""))));
        btnSweepInterval = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 308, top + 58, 104, 16, Component.literal("间隔"),
                b -> {
                    int cur = ops == null ? 120 : ops.intervalSec;
                    int next = cur <= 60 ? 120 : (cur <= 120 ? 300 : (cur <= 300 ? 600 : 60));
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new PhysDiagActionPacket(PhysDiagActionPacket.Action.SET_SWEEP_INTERVAL, next, ""));
                }));
        btnItemCap = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 8, top + 78, 96, 16, Component.literal("掉落帽"),
                b -> {
                    int cur = ops == null ? 200 : ops.itemCap;
                    int next = cur < 128 ? 128 : (cur < 200 ? 200 : (cur < 400 ? 400 : 64));
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new PhysDiagActionPacket(PhysDiagActionPacket.Action.SET_ITEM_CAP, next, ""));
                }));
        btnMobCap = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 108, top + 78, 96, 16, Component.literal("实体帽"),
                b -> {
                    int cur = ops == null ? 80 : ops.mobCap;
                    int next = cur < 80 ? 80 : (cur < 160 ? 160 : (cur < 240 ? 240 : 40));
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new PhysDiagActionPacket(PhysDiagActionPacket.Action.SET_MOB_CAP, next, ""));
                }));
        btnSweepNowI = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 208, top + 78, 96, 16, Component.literal("立刻扫掉落"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.SWEEP_ITEMS_NOW, 0, ""))));
        btnSweepNowM = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 308, top + 78, 104, 16, Component.literal("立刻清实体"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.SWEEP_MOBS_NOW, 0, ""))));
        filterBox = new EditBox(font, left + 8, top + 168, 220, 14, Component.literal("filter"));
        filterBox.setMaxLength(96);
        addRenderableWidget(filterBox);
        btnAddFilter = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 232, top + 168, 72, 16, Component.literal("加规则"),
                b -> {
                    String t = filterBox == null ? "" : filterBox.getValue();
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new PhysDiagActionPacket(PhysDiagActionPacket.Action.ADD_MOB_FILTER, 0, t));
                    if (filterBox != null) filterBox.setValue("");
                }));
        btnDelFilter = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 308, top + 168, 104, 16, Component.literal("删规则"),
                b -> {
                    String t = "";
                    if (ops != null && selectedFilter >= 0 && selectedFilter < ops.filters.size()) {
                        t = ops.filters.get(selectedFilter);
                    }
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new PhysDiagActionPacket(PhysDiagActionPacket.Action.REMOVE_MOB_FILTER, 0, t));
                }));

        btnAdviceExec = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 8, top + H - 24, 72, 16, Component.literal("执行此项"),
                b -> executeSelectedAdvice()));
        btnAdviceBatch = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 84, top + H - 24, 64, 16, Component.literal("一键安全"),
                b -> executeAllSafeAdvice()));
        btnOpsPreset = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 152, top + H - 24, 56, 16, Component.literal("运维预设"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.OPS_PRESET, 0, ""))));
        btnAttribAuto = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 212, top + H - 24, 48, 16, Component.literal("自动归因"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.ATTRIB_AUTO, 0, ""))));
        btnAttribShip = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 264, top + H - 24, 40, 16, Component.literal("测此船"),
                b -> {
                    PhysicsTelemetryShipSample s = selectedShip();
                    long id = s != null ? s.id() : (snap != null && !snap.topSuspects().isEmpty()
                            ? snap.topSuspects().get(0).id() : 0);
                    if (id <= 0 && selectedAdviceItem() != null) id = selectedAdviceItem().shipId();
                    if (id <= 0) return;
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new PhysDiagActionPacket(PhysDiagActionPacket.Action.ATTRIB_SHIP, id, ""));
                }));
        btnAttribClear = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 308, top + H - 24, 36, 16, Component.literal("清除"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.ATTRIB_CLEAR, 0, ""))));

        btnExportReport = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 8, top + H - 24, 88, 16, Component.literal("导出报告"),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.EXPORT_REPORT, 0, ""))));
        btnRefreshHistory = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 100, top + H - 24, 72, 16, Component.literal("刷新曲线"),
                b -> requestHistory()));

        updateActionButtons();
    }

    private void updateActionButtons() {
        boolean fleet = page == PhysDiagPage.FLEET;
        boolean strategy = page == PhysDiagPage.STRATEGY;
        boolean has = selectedShip() != null;
        if (renameBox != null) {
            renameBox.visible = fleet;
            renameBox.active = fleet && has;
        }
        if (btnTp != null) { btnTp.visible = fleet; btnTp.active = fleet && has; }
        if (btnPull != null) { btnPull.visible = fleet; btnPull.active = fleet && has; }
        if (btnDel != null) {
            btnDel.visible = fleet;
            btnDel.active = fleet && has;
            if (fleet && has && deleteConfirmTicks > 0 && deleteConfirmId == selectedShip().id()) {
                btnDel.setMessage(Component.literal("§c确认?"));
            } else if (btnDel != null) {
                btnDel.setMessage(Component.literal("删除"));
            }
        }
        if (btnRename != null) { btnRename.visible = fleet; btnRename.active = fleet && has; }
        if (btnFreeze != null) { btnFreeze.visible = fleet; btnFreeze.active = fleet && has; }
        if (btnUnfreeze != null) { btnUnfreeze.visible = fleet; btnUnfreeze.active = fleet && has; }
        if (btnSleepParked != null) { btnSleepParked.visible = strategy; btnSleepParked.active = strategy; }
        if (btnYard != null) { btnYard.visible = strategy; btnYard.active = strategy; }
        if (btnCalm != null) { btnCalm.visible = strategy; btnCalm.active = strategy; }
        if (btnUnfreezeAll != null) { btnUnfreezeAll.visible = strategy; btnUnfreezeAll.active = strategy; }
        if (btnExtreme != null) {
            btnExtreme.visible = strategy;
            btnExtreme.active = strategy;
            if (snap != null) {
                btnExtreme.setMessage(Component.literal(snap.extremeMode() ? "极致:开" : "极致:关"));
            }
        }
        if (btnBench != null) {
            btnBench.visible = strategy;
            btnBench.active = strategy;
            String line = snap != null && snap.benchLine() != null ? snap.benchLine() : "";
            btnBench.setMessage(Component.literal(line.startsWith("【对比中】") ? "取消对比" : "自动对比"));
        }
        if (btnScore != null) {
            btnScore.visible = strategy;
            btnScore.active = strategy;
            String line = snap != null && snap.benchLine() != null ? snap.benchLine() : "";
            btnScore.setMessage(Component.literal(line.startsWith("【跑分中】") ? "取消跑分" : "跑分"));
        }
        if (btnArenaStatus != null) { btnArenaStatus.visible = strategy; btnArenaStatus.active = strategy; }
        if (btnArenaAbort != null) { btnArenaAbort.visible = strategy; btnArenaAbort.active = strategy; }
        if (btnArenaOpen != null) { btnArenaOpen.visible = strategy; btnArenaOpen.active = strategy; }
        if (btnOpsMap != null) { btnOpsMap.visible = strategy; btnOpsMap.active = strategy; }
        boolean clean = page == PhysDiagPage.CLEAN;
        if (btnAiBoost != null) {
            btnAiBoost.visible = clean;
            btnAiBoost.active = clean;
            int b = ops == null ? 100 : ops.aiBoost;
            btnAiBoost.setMessage(Component.literal("AI加速 " + b + "%"));
        }
        if (btnSweepAutoI != null) {
            btnSweepAutoI.visible = clean;
            btnSweepAutoI.active = clean;
            btnSweepAutoI.setMessage(Component.literal(
                    ops != null && ops.autoItems ? "§a掉落自动:开" : "掉落自动:关"));
        }
        if (btnSweepAutoM != null) {
            btnSweepAutoM.visible = clean;
            btnSweepAutoM.active = clean;
            btnSweepAutoM.setMessage(Component.literal(
                    ops != null && ops.autoMobs ? "§a实体自动:开" : "实体自动:关"));
        }
        if (btnSweepInterval != null) {
            btnSweepInterval.visible = clean;
            btnSweepInterval.active = clean;
            int sec = ops == null ? 120 : ops.intervalSec;
            btnSweepInterval.setMessage(Component.literal("间隔 " + sec + "s"));
        }
        if (btnItemCap != null) {
            btnItemCap.visible = clean;
            btnItemCap.active = clean;
            btnItemCap.setMessage(Component.literal("掉落帽 " + (ops == null ? 200 : ops.itemCap)));
        }
        if (btnMobCap != null) {
            btnMobCap.visible = clean;
            btnMobCap.active = clean;
            btnMobCap.setMessage(Component.literal("实体帽 " + (ops == null ? 80 : ops.mobCap)));
        }
        if (btnSweepNowI != null) { btnSweepNowI.visible = clean; btnSweepNowI.active = clean; }
        if (btnSweepNowM != null) { btnSweepNowM.visible = clean; btnSweepNowM.active = clean; }
        if (btnAddFilter != null) { btnAddFilter.visible = clean; btnAddFilter.active = clean; }
        if (btnDelFilter != null) { btnDelFilter.visible = clean; btnDelFilter.active = clean; }
        if (filterBox != null) {
            filterBox.visible = clean;
            filterBox.setEditable(clean);
            if (!clean) filterBox.setFocused(false);
        }
        if (btnAutoSleep != null) {
            btnAutoSleep.visible = strategy;
            btnAutoSleep.active = strategy;
            if (snap != null) {
                btnAutoSleep.setMessage(Component.literal(snap.autoSleep() ? "自动休眠:开" : "自动休眠:关"));
            }
        }
        if (btnAutoRemediation != null) {
            btnAutoRemediation.visible = strategy;
            btnAutoRemediation.active = strategy;
            if (snap != null) {
                btnAutoRemediation.setMessage(Component.literal(
                        snap.autoRemediation() ? "§a排障告警:开" : "排障告警:关"));
            }
        }
        if (btnRemediateOne != null) {
            btnRemediateOne.visible = strategy;
            btnRemediateOne.active = strategy;
            btnRemediateOne.setMessage(Component.literal(
                    remediateConfirmTicks > 0 ? "§c确认删船排障?" : "审核排障"));
        }
        if (btnAutoReclaim24h != null) {
            btnAutoReclaim24h.visible = strategy;
            btnAutoReclaim24h.active = strategy;
            if (snap != null) {
                btnAutoReclaim24h.setMessage(Component.literal(
                        snap.autoReclaim24h() ? "§a24h回收:开" : "24h回收:关"));
            }
        }
        boolean switches = page == PhysDiagPage.SWITCHES;
        setSw(btnSwExtreme, switches, snap != null && snap.extremeMode(), "极致");
        setSw(btnSwSleep, switches, snap != null && snap.autoSleep(), "休眠");
        setSw(btnSwSoft, switches, snap != null && snap.softTuner(), "软调档");
        setSw(btnSwBoost, switches, snap != null && snap.boostPriority(), "提权");
        setSw(btnSwAff, switches, snap != null && snap.boostAffinity(), "绑核");
        setSw(btnSwSync, switches, snap != null && snap.syncPhys(), "同步物理");
        setSw(btnSwVoxel, switches, snap != null && snap.voxelLod(), "体素观测");
        setSw(btnSwRem, switches, snap != null && snap.autoRemediation(), "排障");
        setSw(btnSw24h, switches, snap != null && snap.autoReclaim24h(), "24h回收");
        setSw(btnSw7d, switches, snap != null && snap.autoReclaimOwner7d(), "7天离线");
        setSw(btnSwMarket, switches, snap != null && snap.autoMarketExpire(), "市场3天");
        setSw(btnSwExpire, switches, snap != null && snap.autoExpireUnclaimed(), "回收14天");
        setSw(btnSwItems, switches, ops != null && ops.autoItems, "掉落清扫");
        setSw(btnSwMobs, switches, ops != null && ops.autoMobs, "实体清扫");
        setSw(btnSwStrike, switches, ops != null && ops.strikeZoneEnabled, "炸战区");
        setSw(btnSwWreck, switches, ops == null || ops.aiWreckEnabled, "AI残骸");
        setSw(btnSwMyship, switches, ops == null || ops.allowPlayerMyship, "玩家myship");
        setSw(btnSwRadarDiag, switches, radarDiagOn, "诊断记录");
        setSw(btnSwBaseRaid, switches, ops != null && ops.baseRaidEnabled, "基地空袭");
        if (btnSwAllOff != null) {
            btnSwAllOff.visible = switches;
            btnSwAllOff.active = switches;
        }
        boolean advisor = page == PhysDiagPage.ADVISOR;
        PhysicsAdvisor.Item adv = selectedAdviceItem();
        if (btnAdviceExec != null) {
            btnAdviceExec.visible = advisor;
            boolean can = advisor && adv != null && adv.executable();
            btnAdviceExec.active = can;
            if (adv != null && adv.risk() == PhysicsAdvisor.AssetRisk.HIGH) {
                boolean pending = highRiskConfirmTicks > 0 && highRiskConfirmKey.equals(adv.id());
                btnAdviceExec.setMessage(Component.literal(pending ? "§c确认审核执行?" : "审核执行"));
            } else if (adv != null && !adv.executable()) {
                btnAdviceExec.setMessage(Component.literal("仅指导"));
            } else {
                btnAdviceExec.setMessage(Component.literal("执行此项"));
            }
        }
        if (btnAdviceBatch != null) {
            btnAdviceBatch.visible = advisor;
            int n = PhysicsAdvisor.countBatchable(adviceItems);
            btnAdviceBatch.active = advisor && n > 0;
            btnAdviceBatch.setMessage(Component.literal("一键安全(" + n + ")"));
        }
        if (btnOpsPreset != null) {
            btnOpsPreset.visible = advisor;
            btnOpsPreset.active = advisor;
        }
        if (btnAttribAuto != null) {
            btnAttribAuto.visible = advisor;
            btnAttribAuto.active = advisor;
        }
        if (btnAttribShip != null) {
            btnAttribShip.visible = advisor;
            btnAttribShip.active = advisor;
        }
        if (btnAttribClear != null) {
            btnAttribClear.visible = advisor;
            btnAttribClear.active = advisor;
        }
        boolean report = page == PhysDiagPage.REPORT;
        if (btnExportReport != null) {
            btnExportReport.visible = report;
            btnExportReport.active = report;
        }
        if (btnRefreshHistory != null) {
            btnRefreshHistory.visible = report;
            btnRefreshHistory.active = report;
        }
    }

    private void sendSw(PhysDiagActionPacket.Action action) {
        RadarAddonNetwork.INSTANCE.sendToServer(new PhysDiagActionPacket(action, 0, ""));
    }

    private static void setSw(Button btn, boolean visible, boolean on, String name) {
        if (btn == null) return;
        btn.visible = visible;
        btn.active = visible;
        if (visible) {
            btn.setMessage(Component.literal(on ? "§a" + name + ":开" : name + ":关"));
        }
    }

    private void executeSelectedAdvice() {
        PhysicsAdvisor.Item it = selectedAdviceItem();
        if (it == null || !it.executable() || it.action() == null) return;
        if (it.risk() == PhysicsAdvisor.AssetRisk.HIGH) {
            if (highRiskConfirmTicks > 0 && highRiskConfirmKey.equals(it.id())) {
                highRiskConfirmTicks = 0;
                highRiskConfirmKey = "";
                RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(it.action(), it.shipId(), ""));
                if (minecraft != null && minecraft.player != null) {
                    minecraft.player.displayClientMessage(
                            Component.literal("§c已审核执行: " + it.title()), false);
                }
            } else {
                highRiskConfirmTicks = 80;
                highRiskConfirmKey = it.id();
                if (minecraft != null && minecraft.player != null) {
                    minecraft.player.displayClientMessage(
                            Component.literal("§e高风险操作需人工审核，再点一次确认: " + it.title()), false);
                }
            }
            updateActionButtons();
            return;
        }
        RadarAddonNetwork.INSTANCE.sendToServer(
                new PhysDiagActionPacket(it.action(), it.shipId(), ""));
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.displayClientMessage(
                    Component.literal("§a已执行: " + it.title()), true);
        }
    }

    private void executeAllSafeAdvice() {
        RadarAddonNetwork.INSTANCE.sendToServer(
                new PhysDiagActionPacket(PhysDiagActionPacket.Action.AUTO_SAFE, 0L, ""));
    }

    private void toggleOfficialVsHud() {
        boolean vsOk = false;
        try {
            Class<?> cfg = Class.forName("org.valkyrienskies.mod.common.config.VSGameConfig");
            Object client = cfg.getField("CLIENT").get(null);
            java.lang.reflect.Method get = client.getClass().getMethod("getRenderDebugText");
            java.lang.reflect.Method set = client.getClass().getMethod("setRenderDebugText", boolean.class);
            boolean cur = Boolean.TRUE.equals(get.invoke(client));
            set.invoke(client, !cur);
            vsOk = true;
        } catch (Throwable ignored) {}
        RadarAddonNetwork.INSTANCE.sendToServer(
                new PhysDiagActionPacket(PhysDiagActionPacket.Action.TOGGLE_PHYS_HUD, 0L, ""));
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.displayClientMessage(
                    Component.literal(vsOk
                            ? "§a已切换官方 VS Debug + 服务端 PhysTPS 覆盖层（专用服请看左上角 SRV PhysTPS）"
                            : "§a已切换服务端 PhysTPS 覆盖层（专用服官方 HUD 不可用）"),
                    true);
        }
    }

    private void onDeleteClick() {
        PhysicsTelemetryShipSample s = selectedShip();
        if (s == null) return;
        if (deleteConfirmTicks > 0 && deleteConfirmId == s.id()) {
            deleteConfirmTicks = 0;
            deleteConfirmId = -1;
            RadarAddonNetwork.INSTANCE.sendToServer(
                    new PhysDiagActionPacket(PhysDiagActionPacket.Action.DELETE, s.id(), ""));
            if (btnDel != null) btnDel.setMessage(Component.literal("删除"));
        } else {
            deleteConfirmTicks = 60;
            deleteConfirmId = s.id();
            if (btnDel != null) btnDel.setMessage(Component.literal("§c确认?"));
        }
    }

    private void onRemediateClick() {
        if (remediateConfirmTicks > 0) {
            remediateConfirmTicks = 0;
            RadarAddonNetwork.INSTANCE.sendToServer(
                    new PhysDiagActionPacket(PhysDiagActionPacket.Action.REMEDIATE_ONE, 0, ""));
            if (btnRemediateOne != null) btnRemediateOne.setMessage(Component.literal("审核排障"));
        } else {
            remediateConfirmTicks = 80;
            if (btnRemediateOne != null) btnRemediateOne.setMessage(Component.literal("§c确认删船排障?"));
            if (minecraft != null && minecraft.player != null) {
                minecraft.player.displayClientMessage(
                        Component.literal("§e将处理下一艘高危船（保存→删除→原位+5放出）。再点一次确认。"),
                        false);
            }
        }
    }

    private void act(PhysDiagActionPacket.Action a) {
        PhysicsTelemetryShipSample s = selectedShip();
        if (s == null) return;
        RadarAddonNetwork.INSTANCE.sendToServer(new PhysDiagActionPacket(a, s.id(), ""));
    }

    @Override
    public void tick() {
        super.tick();
        if (deleteConfirmTicks > 0) {
            deleteConfirmTicks--;
            if (deleteConfirmTicks == 0) {
                deleteConfirmId = -1;
                if (btnDel != null) btnDel.setMessage(Component.literal("删除"));
            }
        }
        if (remediateConfirmTicks > 0) {
            remediateConfirmTicks--;
            if (remediateConfirmTicks == 0 && btnRemediateOne != null) {
                btnRemediateOne.setMessage(Component.literal("审核排障"));
            }
        }
        if (highRiskConfirmTicks > 0) {
            highRiskConfirmTicks--;
            if (highRiskConfirmTicks == 0) {
                highRiskConfirmKey = "";
                updateActionButtons();
            }
        }
    }

    @Override
    public void onClose() {
        RadarAddonNetwork.INSTANCE.sendToServer(
                new PhysDiagActionPacket(PhysDiagActionPacket.Action.CLOSE, 0, ""));
        super.onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        RadarGuiTheme.drawWindow(g, left, top, W, H);

        if (snap == null) {
            RadarGuiTheme.drawTitle(g, font, "VS 物理诊断台", left, top, W);
            g.drawCenteredString(font, "无数据", left + W / 2, top + H / 2, RadarGuiTheme.C_MUTED);
            super.render(g, mx, my, pt);
            return;
        }

        // 顶栏：状态芯片左对齐，品牌右对齐（避免与标题抢位）
        int chipX = left + 8;
        int chipY = top + 4;
        int sevColor = switch (snap.severity()) {
            case CRITICAL -> RadarGuiTheme.C_WARN;
            case WARN -> RadarGuiTheme.C_AMBER;
            default -> RadarGuiTheme.C_GREEN;
        };
        chipX += RadarGuiTheme.drawChip(g, font, snap.severity().name(), chipX, chipY, sevColor) + 4;
        chipX += RadarGuiTheme.drawChip(g, font, "船 " + snap.shipCount(), chipX, chipY, RadarGuiTheme.C_ACCENT) + 4;
        chipX += RadarGuiTheme.drawChip(g, font, "活 " + snap.activeCount(), chipX, chipY, RadarGuiTheme.C_GREEN) + 4;
        if (snap.physTps() >= 0) {
            int tpsCol = snap.physTps() >= 55 ? RadarGuiTheme.C_GREEN
                    : snap.physTps() >= 45 ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_WARN;
            chipX += RadarGuiTheme.drawChip(g, font,
                    String.format(java.util.Locale.ROOT, "Phys %.0f", snap.physTps()),
                    chipX, chipY, tpsCol) + 4;
        }
        if (snap.pipelineStall()) {
            chipX += RadarGuiTheme.drawChip(g, font, "PIPE", chipX, chipY, RadarGuiTheme.C_WARN) + 4;
        }
        if (snap.extremeMode() && snap.loadLevel() != null && !"OK".equals(snap.loadLevel())) {
            int lc = "CRITICAL".equals(snap.loadLevel()) ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_AMBER;
            RadarGuiTheme.drawChip(g, font, snap.loadLevel(), chipX, chipY, lc);
        }
        String brand = "PHYS DIAG";
        g.drawString(font, brand, left + W - 8 - font.width(brand), top + 6, RadarGuiTheme.C_MUTED, false);

        switch (page) {
            case ADVISOR -> renderAdvisor(g, mx, my);
            case OVERVIEW -> renderOverview(g, mx, my);
            case FLEET -> renderFleet(g, mx, my);
            case STRATEGY -> renderStrategy(g);
            case SWITCHES -> renderSwitches(g);
            case CLEAN -> renderClean(g, mx, my);
            case REPORT -> renderReport(g, mx, my);
            case KNOWLEDGE -> renderKnowledge(g);
        }

        if (page == PhysDiagPage.FLEET) {
            PhysicsTelemetryShipSample sel = selectedShip();
            if (sel != null) {
                g.drawString(font, "#" + sel.id() + " " + trim(sel.name(), 18),
                        left + 8, top + H - 56, RadarGuiTheme.C_TEXT, false);
                g.drawString(font, glossLife(sel.life(), sel.frozen()) + " · " + glossTag(sel.riskTag()),
                        left + 8, top + H - 44, RadarGuiTheme.C_MUTED, false);
                String forceLine = String.format(java.util.Locale.ROOT,
                        "F%d T%d Mag%.0f ns%.1fms%s",
                        sel.forceHits(), sel.torqueHits(), sel.forceMag(),
                        sel.javaNs() / 1.0e6,
                        sel.closeWith() > 0 ? " 碰#" + sel.closeWith() : "");
                g.drawString(font, forceLine, left + 8, top + H - 34, RadarGuiTheme.C_ACCENT, false);
                g.drawString(font, "名", left + 186, top + H - 42, RadarGuiTheme.C_MUTED, false);
            } else {
                g.drawString(font, "点击列表选中 · 滚轮滚动 · 词典见知识库", left + 8, top + H - 50,
                        RadarGuiTheme.C_MUTED, false);
            }
        }

        updateActionButtons();
        super.render(g, mx, my, pt);
    }

    private void renderAdvisor(GuiGraphics g, int mx, int my) {
        RadarGuiTheme.drawSectionLabel(g, font, "智能运维  点选→看原因/方案  安全可一键  高风险需审核",
                left + 8, top + 44, W - 16);

        listX = left + 8;
        listY = top + 58;
        listW = W - 16;
        listH = 78;
        advisorVisible = 5;
        RadarGuiTheme.drawInsetPanel(g, listX, listY, listW, listH);

        int maxScroll = Math.max(0, adviceItems.size() - advisorVisible);
        advisorScroll = Mth.clamp(advisorScroll, 0, maxScroll);
        int rowH = 14;
        int y = listY + 4;
        for (int i = 0; i < advisorVisible; i++) {
            int idx = advisorScroll + i;
            if (idx >= adviceItems.size()) break;
            PhysicsAdvisor.Item it = adviceItems.get(idx);
            int rowY = y + i * rowH;
            boolean hover = mx >= listX + 2 && mx <= listX + listW - 8 && my >= rowY && my < rowY + rowH;
            boolean sel = idx == selectedAdvice;
            int accent = switch (it.risk()) {
                case SAFE -> RadarGuiTheme.C_GREEN;
                case LOW -> RadarGuiTheme.C_AMBER;
                case HIGH -> RadarGuiTheme.C_WARN;
            };
            RadarGuiTheme.drawListRow(g, listX + 2, rowY - 1, listW - 10, rowH, sel, hover, accent);
            String mark = switch (it.risk()) {
                case SAFE -> "安";
                case LOW -> "低";
                case HIGH -> "审";
            };
            g.drawString(font, "[" + mark + "] " + trim(it.title(), 46),
                    left + 16, rowY, accent, false);
        }
        if (adviceItems.isEmpty()) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, listX + 4, listY + 8, listW - 8, listH - 16, "暂无运维建议");
        }
        RadarGuiTheme.drawScrollbar(g, listX + listW - 6, listY + 4, listH - 8,
                advisorScroll, adviceItems.size(), advisorVisible);

        PhysicsAdvisor.Item cur = selectedAdviceItem();
        RadarGuiTheme.drawSectionLabel(g, font, "原因", left + 8, top + 140, W - 16);
        RadarGuiTheme.drawInsetPanel(g, left + 8, top + 154, W - 16, 28);
        if (cur != null) {
            drawWrapped(g, cur.cause(), left + 12, top + 158, W - 24, 2, RadarGuiTheme.C_TEXT);
        }

        RadarGuiTheme.drawSectionLabel(g, font, "方案 / 归因实验", left + 8, top + 186, W - 16);
        RadarGuiTheme.drawInsetPanel(g, left + 8, top + 200, W - 16, 36);
        if (cur != null) {
            int solCol = cur.risk() == PhysicsAdvisor.AssetRisk.HIGH
                    ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_AMBER;
            drawWrapped(g, cur.solution(), left + 12, top + 204, W - 24, 2, solCol);
        }
        String ap = snap.attribPhase() == null ? "IDLE" : snap.attribPhase();
        String attribLine = "归因[" + ap + "]";
        if (snap.attribShipId() > 0) attribLine += " #" + snap.attribShipId();
        if (snap.attribTpsBefore() >= 0) {
            attribLine += String.format(java.util.Locale.ROOT, " %.0f", snap.attribTpsBefore());
            if (snap.attribTpsAfter() >= 0) {
                attribLine += String.format(java.util.Locale.ROOT, "→%.0f", snap.attribTpsAfter());
            }
        }
        String conc = snap.attribConclusion() == null ? "" : snap.attribConclusion()
                .replace("§a", "").replace("§e", "").replace("§c", "").replace("§f", "");
        if (!conc.isEmpty() && !"IDLE".equals(ap)) {
            attribLine = trim(conc, 50);
        }
        g.drawString(font, trim(attribLine, 52), left + 12, top + 222,
                "DONE".equals(ap) ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_MUTED, false);
    }

    private void renderOverview(GuiGraphics g, int mx, int my) {
        RadarGuiTheme.drawSectionLabel(g, font, "PHYS THREAD  · 服务端管线（专用服官方 HUD 不可用）", left + 8, top + 42, W - 16);
        RadarGuiTheme.drawInsetPanel(g, left + 8, top + 54, W - 16, 48);

        String tpsStr = snap.physTps() < 0 ? "—" : String.format(java.util.Locale.ROOT, "%.1f", snap.physTps());
        int tpsCol = snap.physTps() < 0 ? RadarGuiTheme.C_MUTED
                : snap.physTps() >= 55 ? RadarGuiTheme.C_GREEN
                : snap.physTps() >= 45 ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_WARN;
        g.drawString(font, "PhysTPS " + tpsStr + " / 60", left + 14, top + 58, tpsCol, false);
        int barX = left + 14;
        int barY = top + 70;
        int barW = 168;
        float tpsProg = snap.physTps() < 0 ? 0f : (float) Mth.clamp(snap.physTps() / 60.0, 0, 1);
        RadarGuiTheme.drawProgressBar(g, barX, barY, barW, 7, tpsCol | 0xFF000000, tpsProg);
        g.drawString(font, "体素 " + (snap.voxelChunks() < 0 ? "—" : snap.voxelChunks())
                        + "  PhysEnt " + snap.physEntityCount()
                        + "  CPU~" + (snap.physThreadCpuPct() < 0 ? "—"
                        : String.format(java.util.Locale.ROOT, "%.0f%%", snap.physThreadCpuPct()))
                        + (snap.physRunning() ? "  RUN" : "  STOP"),
                left + 180, top + 58, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, "点「官方HUD」开左上角服务端 PhysTPS（专用服勿信 VS 原版 false）", left + 180, top + 72, RadarGuiTheme.C_MUTED, false);

        String isle = String.format(java.util.Locale.ROOT,
                "岛%d 峰%.1fms 预%.1fms Flush%d%s",
                snap.islandCount(),
                snap.islandStepNsMax() / 1.0e6,
                snap.worldPreNs() / 1.0e6,
                snap.forceFlushHits(),
                snap.hottestIslandShipId() > 0 ? " →#" + snap.hottestIslandShipId() : "");
        g.drawString(font, isle, left + 14, top + 82, RadarGuiTheme.C_ACCENT, false);

        RadarGuiTheme.drawSectionLabel(g, font, "VERDICT", left + 8, top + 98, W - 16);
        RadarGuiTheme.drawInsetPanel(g, left + 8, top + 110, W - 16, 28);
        drawWrapped(g, snap.verdict(), left + 12, top + 114, W - 24, 2, RadarGuiTheme.C_TEXT);

        RadarGuiTheme.drawSectionLabel(g, font, "ADVICE  滚轮", left + 8, top + 148, W - 16);
        listX = left + 8;
        listY = top + 162;
        listW = W - 16;
        listH = 44;
        adviceVisible = 3;
        RadarGuiTheme.drawInsetPanel(g, listX, listY, listW, listH);

        List<String> adviceLines = new ArrayList<>();
        for (String a : snap.advice()) {
            for (String line : wrapLines(a, W - 36)) {
                adviceLines.add(line);
            }
        }
        int maxAdv = Math.max(0, adviceLines.size() - adviceVisible);
        adviceScroll = Mth.clamp(adviceScroll, 0, maxAdv);
        int y = listY + 4;
        for (int i = 0; i < adviceVisible; i++) {
            int idx = adviceScroll + i;
            if (idx >= adviceLines.size()) break;
            g.drawString(font, "· " + adviceLines.get(idx), left + 12, y, RadarGuiTheme.C_AMBER, false);
            y += 12;
        }
        RadarGuiTheme.drawScrollbar(g, left + W - 14, listY + 3, listH - 6,
                adviceScroll, adviceLines.size(), adviceVisible);

        RadarGuiTheme.drawSectionLabel(g, font, "TOP RISK (点选→舰队)", left + 8, top + 210, W - 16);
        int bx = left + 8;
        int by = top + 224;
        int i = 0;
        for (PhysicsTelemetryShipSample s : snap.topSuspects()) {
            if (i >= 3) break;
            int col = riskColor(s.risk());
            int bar = Mth.clamp((int) (s.suspectScore() / 3), 6, 100);
            int rowY = by + i * 9;
            RadarGuiTheme.drawProgressBar(g, bx, rowY, bar, 5, col, 1f);
            String extra = s.inducerHot() ? " HOT"
                    : (s.islandHot() ? " ISL" : (s.closeWith() > 0 ? "↔" + s.closeWith() : ""));
            g.drawString(font, "#" + s.id() + " F" + s.forceHits() + extra, bx + 108, rowY - 1, col, false);
            i++;
        }
        g.drawString(font, "停泊 " + snap.parkedCount()
                        + "  停滞 " + snap.stalledCount()
                        + "  NaN " + snap.nanCount(),
                left + 220, top + 224, RadarGuiTheme.C_MUTED, false);
    }

    private void renderFleet(GuiGraphics g, int mx, int my) {
        RadarGuiTheme.drawSectionLabel(g, font, "FLEET  滚轮上下 · 点击选中", left + 8, top + 44, W - 16);
        listX = left + 8;
        listY = top + 58;
        listW = W - 16;
        listH = 126;
        fleetVisible = 8;
        RadarGuiTheme.drawInsetPanel(g, listX, listY, listW, listH);

        List<PhysicsTelemetryShipSample> list = snap.topSuspects();
        int rowH = 13;
        int maxScroll = Math.max(0, list.size() - fleetVisible);
        fleetScroll = Mth.clamp(fleetScroll, 0, maxScroll);

        int y = listY + 4;
        g.drawString(font, "风险  ID   名称     态  F/T  标签", left + 16, y, RadarGuiTheme.C_MUTED, false);
        y += 12;
        int rowsTop = y;
        for (int i = 0; i < fleetVisible; i++) {
            int idx = fleetScroll + i;
            if (idx >= list.size()) break;
            PhysicsTelemetryShipSample s = list.get(idx);
            int rowY = rowsTop + i * rowH;
            boolean hover = mx >= listX + 2 && mx <= listX + listW - 8 && my >= rowY && my < rowY + rowH;
            boolean sel = idx == selected;
            RadarGuiTheme.drawListRow(g, listX + 2, rowY - 1, listW - 10, rowH, sel, hover, riskColor(s.risk()));
            String life = shortLife(s.life(), s.frozen());
            String ft = s.forceHits() + "/" + s.torqueHits();
            String line = String.format("%-4s #%d %-8s %-4s %-5s %s",
                    shortRisk(s.risk()), s.id(), trim(s.name(), 8), life, ft, s.riskTag());
            g.drawString(font, line, left + 16, rowY, riskColor(s.risk()), false);
        }
        if (list.isEmpty()) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, listX + 4, listY + 20, listW - 8, listH - 28, "无船数据");
        }
        RadarGuiTheme.drawScrollbar(g, listX + listW - 6, listY + 16, listH - 20,
                fleetScroll, list.size(), fleetVisible);
    }

    private void renderReport(GuiGraphics g, int mx, int my) {
        RadarGuiTheme.drawSectionLabel(g, font, "6h PhysTPS / 岛峰  · 卡顿事件溯源", left + 8, top + 44, W - 16);
        RadarGuiTheme.drawInsetPanel(g, left + 8, top + 58, W - 16, 62);

        if (history == null || history.chart().isEmpty()) {
            g.drawString(font, "采样中… 约每 5 秒一点，最多保留 6 小时。点「刷新曲线」",
                    left + 14, top + 82, RadarGuiTheme.C_MUTED, false);
        } else {
            drawHistoryChart(g, left + 14, top + 62, W - 28, 52, history.chart());
            String meta = String.format(java.util.Locale.ROOT, "点%d 事件%d",
                    history.sampleCount(), history.incidentCount());
            g.drawString(font, meta, left + W - 90, top + 44, RadarGuiTheme.C_MUTED, false);
        }

        RadarGuiTheme.drawSectionLabel(g, font, "卡顿事件（新→旧）点击展开嫌疑", left + 8, top + 124, W - 16);
        listX = left + 8;
        listY = top + 138;
        listW = W - 16;
        listH = 78;
        int visible = 5;
        RadarGuiTheme.drawInsetPanel(g, listX, listY, listW, listH);

        List<PhysicsHistoryLog.Incident> incs = history == null ? List.of() : history.incidents();
        int maxScroll = Math.max(0, incs.size() - visible);
        incidentScroll = Mth.clamp(incidentScroll, 0, maxScroll);
        int rowH = 14;
        for (int i = 0; i < visible; i++) {
            int idx = incidentScroll + i;
            if (idx >= incs.size()) break;
            PhysicsHistoryLog.Incident in = incs.get(idx);
            int rowY = listY + 4 + i * rowH;
            boolean sel = idx == selectedIncident;
            boolean hover = mx >= listX + 2 && mx <= listX + listW - 8 && my >= rowY && my < rowY + rowH;
            int accent = in.tps() < 30 ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_AMBER;
            RadarGuiTheme.drawListRow(g, listX + 2, rowY - 1, listW - 10, rowH, sel, hover, accent);
            String line = String.format(java.util.Locale.ROOT, "%tH:%<tM:%<tS TPS%.0f 岛%.1fms #%d %s",
                    in.t(), in.tps(), in.islandMs(), in.hotShip(),
                    trim(in.verdict() == null ? "" : in.verdict(), 24));
            g.drawString(font, line, left + 14, rowY, accent, false);
        }
        if (incs.isEmpty()) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, listX + 4, listY + 8, listW - 8, listH - 16, "尚无卡顿事件");
        }
        RadarGuiTheme.drawScrollbar(g, listX + listW - 6, listY + 4, listH - 8,
                incidentScroll, incs.size(), visible);

        RadarGuiTheme.drawInsetPanel(g, left + 8, top + 220, W - 16, 18);
        if (history != null && selectedIncident >= 0 && selectedIncident < history.incidents().size()) {
            PhysicsHistoryLog.Incident in = history.incidents().get(selectedIncident);
            StringBuilder sb = new StringBuilder("嫌疑:");
            for (PhysicsHistoryLog.SuspectBrief s : in.suspects()) {
                sb.append(" #").append(s.id());
                if (s.hot()) sb.append("HOT");
                if (s.island()) sb.append("ISL");
                if (s.close() > 0) sb.append("↔").append(s.close());
            }
            if (in.suspects().isEmpty()) sb.append(" (无)");
            g.drawString(font, trim(sb.toString(), 56), left + 12, top + 224, RadarGuiTheme.C_ACCENT, false);
        } else {
            g.drawString(font, "选中事件后显示嫌疑船 · 导出到 config/radaraddon/",
                    left + 12, top + 224, RadarGuiTheme.C_MUTED, false);
        }
    }

    private void drawHistoryChart(GuiGraphics g, int x, int y, int w, int h,
                                  List<PhysicsHistoryLog.Sample> chart) {
        g.fill(x, y, x + w, y + h, 0xFF0A1218);
        // 参考线 60 / 45 / 30
        for (float ref : new float[]{60f, 45f, 30f}) {
            int yy = y + h - 1 - (int) ((ref / 60f) * (h - 2));
            int col = ref >= 55 ? 0x3322AA66 : (ref >= 40 ? 0x33CCAA22 : 0x33FF4444);
            g.fill(x, yy, x + w, yy + 1, col);
        }
        if (chart.size() < 2) return;
        // PhysTPS 折线
        for (int i = 1; i < chart.size(); i++) {
            float t0 = Math.max(0, Math.min(60, chart.get(i - 1).tps()));
            float t1 = Math.max(0, Math.min(60, chart.get(i).tps()));
            int x0 = x + (i - 1) * (w - 1) / (chart.size() - 1);
            int x1 = x + i * (w - 1) / (chart.size() - 1);
            int y0 = y + h - 1 - (int) ((t0 / 60f) * (h - 2));
            int y1 = y + h - 1 - (int) ((t1 / 60f) * (h - 2));
            int col = (t0 < 30 || t1 < 30) ? 0xFFFF5533 : ((t0 < 45 || t1 < 45) ? 0xFFFFCC44 : 0xFF33EEAA);
            drawLine(g, x0, y0, x1, y1, col);
        }
        // 岛峰（归一化到 0–20ms → 半高）
        for (int i = 1; i < chart.size(); i++) {
            float a0 = Math.max(0, Math.min(20, chart.get(i - 1).islandMs())) / 20f;
            float a1 = Math.max(0, Math.min(20, chart.get(i).islandMs())) / 20f;
            int x0 = x + (i - 1) * (w - 1) / (chart.size() - 1);
            int x1 = x + i * (w - 1) / (chart.size() - 1);
            int y0 = y + h - 1 - (int) (a0 * (h / 2f));
            int y1 = y + h - 1 - (int) (a1 * (h / 2f));
            drawLine(g, x0, y0, x1, y1, 0x8844AAFF);
        }
        g.drawString(font, "绿TPS 蓝岛峰", x + 2, y + 2, RadarGuiTheme.C_MUTED, false);
    }

    private static void drawLine(GuiGraphics g, int x0, int y0, int x1, int y1, int argb) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        int x = x0, y = y0;
        for (int i = 0; i < 4096; i++) {
            g.fill(x, y, x + 1, y + 1, argb);
            if (x == x1 && y == y1) break;
            int e2 = 2 * err;
            if (e2 > -dy) { err -= dy; x += sx; }
            if (e2 < dx) { err += dx; y += sy; }
        }
    }

    private void renderClean(GuiGraphics g, int mx, int my) {
        RadarGuiTheme.drawSectionLabel(g, font, "TAOV 只加速 · 掉落进回收站 · 规则可加 NBT",
                left + 8, top + 44, W - 16);
        int items = ops == null ? 0 : ops.worldItems;
        int mobs = ops == null ? 0 : ops.worldMobs;
        int bin = ops == null ? 0 : ops.binItems;
        g.drawString(font, "世界掉落 " + items + "  匹配实体 " + mobs + "  回收站掉落 " + bin,
                left + 10, top + 98, RadarGuiTheme.C_ACCENT, false);
        g.drawString(font, "空规则=清敌对；例 minecraft:creeper  或  creeper{powered:1b}  或  {Tags:[\"raid\"]}",
                left + 10, top + 110, RadarGuiTheme.C_MUTED, false);
        RadarGuiTheme.drawSectionLabel(g, font, "清扫规则", left + 8, top + 124, W - 16);
        int lx = left + 8;
        int ly = top + 138;
        int lw = W - 16;
        int lh = 26;
        RadarGuiTheme.drawInsetPanel(g, lx, ly, lw, lh);
        List<String> filters = ops == null ? List.of() : ops.filters;
        if (filters.isEmpty()) {
            g.drawString(font, "（空：默认敌对生物）", lx + 6, ly + 8, RadarGuiTheme.C_MUTED, false);
        } else {
            if (selectedFilter >= filters.size()) selectedFilter = filters.size() - 1;
            String shown = selectedFilter >= 0 ? filters.get(selectedFilter) : filters.get(0);
            g.drawString(font, (selectedFilter + 1) + "/" + filters.size() + "  " + trim(shown, 48),
                    lx + 6, ly + 8, RadarGuiTheme.C_TEXT, false);
        }
        g.drawString(font, "优先清最久的。自动：掉落约 20 秒 / 实体约 30 秒内不扫；立刻清约 5 秒。",
                left + 10, top + 188, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, "超量只削到上限附近，不会把刚丢出的东西一锅端。",
                left + 10, top + 200, RadarGuiTheme.C_MUTED, false);
    }

    private void renderSwitches(GuiGraphics g) {
        RadarGuiTheme.drawSectionLabel(g, font, "自动侵入项  关=恢复原版/不再自动搬船", left + 8, top + 44, W - 16);
        g.drawString(font, "第一排物理：极致削峰 · 远船休眠 · 降subSteps · 线程优先级",
                left + 10, top + 150, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, "第二排：绑核 · synchronizePhysics · 过载抬lod · 排障告警（删船仍须审核）",
                left + 10, top + 162, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, "第三排世界：无人24h回收站 · 主人7天入库 · 市场3天 · 回收站14天删档",
                left + 10, top + 174, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, "第四排：掉落/实体自动清扫、炸战区远刷圈（默认关）、AI残骸（默认开）。玩家myship=普通玩家指令/GUI；OP始终可。",
                left + 10, top + 186, RadarGuiTheme.C_MUTED, false);
        if (snap != null) {
            g.drawString(font, "当前 极致 " + yn(snap.extremeMode())
                            + "  休眠 " + yn(snap.autoSleep())
                            + "  软调 " + yn(snap.softTuner())
                            + "  24h " + yn(snap.autoReclaim24h())
                            + "  战区 " + yn(ops != null && ops.strikeZoneEnabled)
                            + "  残骸 " + yn(ops == null || ops.aiWreckEnabled)
                            + "  myship " + yn(ops == null || ops.allowPlayerMyship),
                    left + 10, top + 204, RadarGuiTheme.C_ACCENT, false);
        }
    }

    private static String yn(boolean on) {
        return on ? "开" : "关";
    }

    private void renderStrategy(GuiGraphics g) {
        RadarGuiTheme.drawSectionLabel(g, font, "极致外围优化  默认关 · 不改 Krunch", left + 8, top + 44, W - 16);
        RadarGuiTheme.drawInsetPanel(g, left + 8, top + 58, W - 16, 110);

        String load = snap.loadLevel() == null ? "OK" : snap.loadLevel();
        int loadCol = switch (load) {
            case "CRITICAL" -> RadarGuiTheme.C_WARN;
            case "WARN" -> RadarGuiTheme.C_AMBER;
            default -> RadarGuiTheme.C_GREEN;
        };
        g.drawString(font, "负载 " + load
                        + "   施力×" + String.format(java.util.Locale.ROOT, "%.0f%%", snap.forceScale() * 100)
                        + "   极致 " + (snap.extremeMode() ? "开" : "关")
                        + "   休眠 " + (snap.autoSleep() ? "开" : "关")
                        + "   告警 " + (snap.autoRemediation() ? "开" : "关")
                        + "   24h " + (snap.autoReclaim24h() ? "开" : "关"),
                left + 14, top + 66, loadCol, false);
        g.drawString(font, "活跃 " + snap.activeCount() + "   停泊/远 " + snap.parkedCount()
                        + "   最近紧急休眠 " + snap.emergencyFrozen() + " 艘",
                left + 14, top + 80, RadarGuiTheme.C_ACCENT, false);

        int optPct = snap.boostOptPercent();
        if (optPct <= 0) {
            // 旧包/本机集成服兜底：无同步字段时读本地 booster
            int local = com.yourname.radaraddon.vs2.PhysicsThreadBooster.optimizedPercent();
            if (local > 0) optPct = local;
        }
        int attain = com.yourname.radaraddon.vs2.PhysicsThreadBooster.physTpsAttainmentPercent(snap.physTps());
        int optCol = optPct >= 90 ? RadarGuiTheme.C_GREEN
                : optPct >= 50 ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_WARN;
        int attCol = attain < 0 ? RadarGuiTheme.C_MUTED
                : attain >= 90 ? RadarGuiTheme.C_GREEN
                : attain >= 75 ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_WARN;
        RadarGuiTheme.drawLabeledBar(g, font, "已优化率", left + 14, top + 96, 80,
                optPct / 100f, optCol | 0xFF000000, optPct + "%", optCol);
        String attTxt = attain < 0 ? "—" : Math.min(100, attain) + "%";
        RadarGuiTheme.drawLabeledBar(g, font, "Phys达成", left + 14 + 140, top + 96, 80,
                attain < 0 ? 0f : Math.min(1f, attain / 100f), attCol | 0xFF000000, attTxt, attCol);

        String boostLine = snap.boostStatus();
        if (boostLine == null || boostLine.isBlank()) {
            boostLine = com.yourname.radaraddon.vs2.PhysicsThreadBooster.status();
        }
        String softLine = snap.softDetail();
        if (softLine == null || softLine.isBlank()) {
            softLine = com.yourname.radaraddon.vs2.VSPhysicsSoftTuner.detailLine();
        }
        g.drawString(font, "· PhysBoost " + trim(boostLine, 40),
                left + 14, top + 112, RadarGuiTheme.C_ACCENT, false);
        g.drawString(font, "· Soft " + trim(softLine, 50),
                left + 14, top + 124, RadarGuiTheme.C_MUTED, false);
        String bench = snap.benchLine() == null ? "" : snap.benchLine();
        if (!bench.isEmpty()) {
            int col = bench.startsWith("【跑分中】") || bench.startsWith("【对比中】")
                    ? RadarGuiTheme.C_AMBER
                    : (bench.startsWith("【跑分】") ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_ACCENT);
            g.drawString(font, "· " + trim(bench, 54), left + 14, top + 136, col, false);
        } else {
            g.drawString(font, "· " + trim(com.yourname.radaraddon.vs2.PhysicsHistoryLog.recentTpsDeltaText(60), 52),
                    left + 14, top + 136, RadarGuiTheme.C_MUTED, false);
        }
        String rem = snap.remediationStatus();
        if (rem != null && !rem.isBlank() && snap.autoRemediation()) {
            g.drawString(font, "· 排障 " + trim(rem, 48),
                    left + 14, top + 148, RadarGuiTheme.C_AMBER, false);
        }
        boolean pipeWarn = snap.pipelineStall() && snap.physTps() >= 0 && snap.physTps() < 45;
        g.drawString(font, "管线 " + snap.pipelineStallTicks()
                        + (pipeWarn ? "  PIPELINE!" : "")
                        + "   PhysTPS " + (snap.physTps() < 0 ? "—"
                        : String.format(java.util.Locale.ROOT, "%.0f", snap.physTps()))
                        + "   体素 " + (snap.voxelChunks() < 0 ? "—" : snap.voxelChunks())
                        + "   PhysEnt " + snap.physEntityCount(),
                left + 14, top + 148,
                pipeWarn || (snap.physTps() >= 0 && snap.physTps() < 45)
                        ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_MUTED, false);

        if (!snap.physThreads().isEmpty()) {
            g.drawString(font, "线程 " + trim(snap.physThreads().get(0), 52),
                    left + 14, top + 160, RadarGuiTheme.C_MUTED, false);
        }

        RadarGuiTheme.drawSectionLabel(g, font, "ARENA  对战管理 (OP3)", left + 8, top + 172, W - 16);
    }

    private void renderKnowledge(GuiGraphics g) {
        RadarGuiTheme.drawSectionLabel(g, font, "VS2.3 社区样本 / 对策  滚轮", left + 8, top + 44, W - 16);
        listX = left + 8;
        listY = top + 58;
        listW = W - 16;
        listH = 170;
        knowledgeVisible = 13;
        RadarGuiTheme.drawInsetPanel(g, listX, listY, listW, listH);

        List<String> all = new ArrayList<>();
        for (String k : snap.knowledge()) {
            all.addAll(wrapLines(k, W - 32));
        }
        int maxScroll = Math.max(0, all.size() - knowledgeVisible);
        knowledgeScroll = Mth.clamp(knowledgeScroll, 0, maxScroll);
        int y = listY + 4;
        for (int i = 0; i < knowledgeVisible; i++) {
            int idx = knowledgeScroll + i;
            if (idx >= all.size()) break;
            g.drawString(font, all.get(idx), left + 12, y, RadarGuiTheme.C_TEXT, false);
            y += 12;
        }
        RadarGuiTheme.drawScrollbar(g, listX + listW - 6, listY + 4, listH - 8,
                knowledgeScroll, all.size(), knowledgeVisible);
        if (!snap.physThreads().isEmpty()) {
            g.drawString(font, "线程: " + trim(snap.physThreads().get(0), 50),
                    left + 12, top + H - 28, RadarGuiTheme.C_MUTED, false);
        }
    }

    private static String shortLife(String life, boolean frozen) {
        if (frozen) return "FRZ";
        if (life == null) return "?";
        return switch (life) {
            case "ACTIVE" -> "ACT";
            case "STANDBY" -> "STB";
            case "PARKED" -> "PRK";
            case "FAR" -> "FAR";
            default -> trim(life, 3);
        };
    }

    private static String glossLife(String life, boolean frozen) {
        if (frozen) return "态:FRZ 已软冻结/休眠";
        if (life == null) return "态:?";
        return switch (life) {
            case "ACTIVE" -> "态:ACT 开船中";
            case "STANDBY" -> "态:STB 附近待命";
            case "PARKED" -> "态:PRK 停泊";
            case "FAR" -> "态:FAR 远离玩家";
            default -> "态:" + life;
        };
    }

    private static String glossTag(String tag) {
        if (tag == null || tag.isEmpty() || "OK".equals(tag)) return "标签:OK 正常";
        StringBuilder sb = new StringBuilder("标签:");
        String[] parts = tag.split(",");
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(switch (parts[i].trim()) {
                case "SLEEP" -> "SLEEP休眠(非故障)";
                case "STALL" -> "STALL异常卡死";
                case "PARK" -> "PARK停泊";
                case "NAN" -> "NAN需重建";
                case "HUGE" -> "HUGE过大";
                case "AABB+" -> "AABB+巨盒";
                case "CLOSE" -> "CLOSE贴近";
                case "HOT" -> "HOT施力狂";
                case "ISLAND" -> "ISLAND最热岛";
                default -> parts[i].trim();
            });
        }
        return sb.toString();
    }

    private static String shortRisk(PhysicsTelemetryRisk r) {
        return switch (r) {
            case CRITICAL -> "CRIT";
            case HIGH -> "HIGH";
            case MED -> "MED";
            default -> "LOW";
        };
    }

    private static int riskColor(PhysicsTelemetryRisk r) {
        return switch (r) {
            case CRITICAL -> RadarGuiTheme.C_WARN;
            case HIGH -> 0xFFFF8844;
            case MED -> RadarGuiTheme.C_AMBER;
            default -> RadarGuiTheme.C_GREEN;
        };
    }

    private List<String> wrapLines(String text, int maxW) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        int maxChars = Math.max(10, maxW / 6);
        int i = 0;
        while (i < text.length()) {
            int end = Math.min(text.length(), i + maxChars);
            out.add(text.substring(i, end));
            i = end;
        }
        return out;
    }

    private void drawWrapped(GuiGraphics g, String text, int x, int y, int maxW, int maxLines, int color) {
        int n = 0;
        for (String line : wrapLines(text, maxW)) {
            if (n >= maxLines) break;
            g.drawString(font, line, x, y + n * 10, color, false);
            n++;
        }
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (page == PhysDiagPage.CLEAN && ops != null && !ops.filters.isEmpty()) {
            int lx = left + 8, ly = top + 138, lw = W - 16, lh = 26;
            if (mx >= lx && mx <= lx + lw && my >= ly && my < ly + lh) {
                selectedFilter = (selectedFilter + 1) % ops.filters.size();
                return true;
            }
        }
        if (page == PhysDiagPage.ADVISOR) {
            int rowH = 14;
            int y = listY + 4;
            for (int i = 0; i < advisorVisible; i++) {
                int idx = advisorScroll + i;
                if (idx >= adviceItems.size()) break;
                int rowY = y + i * rowH;
                if (mx >= listX + 2 && mx <= listX + listW - 8 && my >= rowY && my < rowY + rowH) {
                    selectedAdvice = idx;
                    highRiskConfirmTicks = 0;
                    highRiskConfirmKey = "";
                    updateActionButtons();
                    return true;
                }
            }
        }
        if (page == PhysDiagPage.OVERVIEW) {
            int by = top + 224;
            for (int i = 0; i < Math.min(3, snap.topSuspects().size()); i++) {
                int rowY = by + i * 9;
                if (mx >= left + 8 && mx <= left + W - 8 && my >= rowY && my < rowY + 8) {
                    selected = i;
                    fleetScroll = Math.max(0, selected - 3);
                    page = PhysDiagPage.FLEET;
                    if (renameBox != null) renameBox.setValue(snap.topSuspects().get(selected).name());
                    updateActionButtons();
                    return true;
                }
            }
        }
        if (page == PhysDiagPage.FLEET) {
            int rowsTop = listY + 16;
            int rowH = 13;
            for (int i = 0; i < fleetVisible; i++) {
                int idx = fleetScroll + i;
                if (idx >= snap.topSuspects().size()) break;
                int rowY = rowsTop + i * rowH;
                if (mx >= listX + 2 && mx <= listX + listW - 8 && my >= rowY && my < rowY + rowH) {
                    selected = idx;
                    deleteConfirmTicks = 0;
                    if (renameBox != null) renameBox.setValue(snap.topSuspects().get(idx).name());
                    updateActionButtons();
                    return true;
                }
            }
        }
        if (page == PhysDiagPage.REPORT && history != null) {
            int rowH = 14;
            int visible = 5;
            for (int i = 0; i < visible; i++) {
                int idx = incidentScroll + i;
                if (idx >= history.incidents().size()) break;
                int rowY = listY + 4 + i * rowH;
                if (mx >= listX + 2 && mx <= listX + listW - 8 && my >= rowY && my < rowY + rowH) {
                    selectedIncident = idx;
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        // 取消输入框焦点，避免滚轮被吞；整页可滚列表
        if (renameBox != null && renameBox.isFocused()) {
            renameBox.setFocused(false);
        }
        int step = (int) Math.signum(delta);
        if (step == 0) step = delta > 0 ? 1 : -1;
        // 一次滚轮可多行（高分鼠标）
        int lines = Math.max(1, (int) Math.abs(Math.round(delta)));

        if (page == PhysDiagPage.ADVISOR) {
            int max = Math.max(0, adviceItems.size() - advisorVisible);
            advisorScroll = Mth.clamp(advisorScroll - step * lines, 0, max);
            return true;
        }
        if (page == PhysDiagPage.FLEET) {
            int max = Math.max(0, snap.topSuspects().size() - fleetVisible);
            fleetScroll = Mth.clamp(fleetScroll - step * lines, 0, max);
            return true;
        }
        if (page == PhysDiagPage.KNOWLEDGE) {
            List<String> all = new ArrayList<>();
            for (String k : snap.knowledge()) all.addAll(wrapLines(k, W - 32));
            int max = Math.max(0, all.size() - knowledgeVisible);
            knowledgeScroll = Mth.clamp(knowledgeScroll - step * lines, 0, max);
            return true;
        }
        if (page == PhysDiagPage.OVERVIEW) {
            List<String> adviceLines = new ArrayList<>();
            for (String a : snap.advice()) {
                adviceLines.addAll(wrapLines(a, W - 36));
            }
            int max = Math.max(0, adviceLines.size() - adviceVisible);
            adviceScroll = Mth.clamp(adviceScroll - step * lines, 0, max);
            return true;
        }
        if (page == PhysDiagPage.REPORT && history != null) {
            int max = Math.max(0, history.incidents().size() - 4);
            incidentScroll = Mth.clamp(incidentScroll - step * lines, 0, max);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (renameBox != null && renameBox.isFocused() && page == PhysDiagPage.FLEET) {
            if (key == 256) {
                renameBox.setFocused(false);
                return true;
            }
            return renameBox.keyPressed(key, scan, modifiers) || super.keyPressed(key, scan, modifiers);
        }
        if (filterBox != null && filterBox.isFocused() && page == PhysDiagPage.CLEAN) {
            if (key == 256) {
                filterBox.setFocused(false);
                return true;
            }
            if (key == 257 || key == 335) {
                String t = filterBox.getValue();
                RadarAddonNetwork.INSTANCE.sendToServer(
                        new PhysDiagActionPacket(PhysDiagActionPacket.Action.ADD_MOB_FILTER, 0, t));
                filterBox.setValue("");
                return true;
            }
            return filterBox.keyPressed(key, scan, modifiers) || super.keyPressed(key, scan, modifiers);
        }
        if (key == 256) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
