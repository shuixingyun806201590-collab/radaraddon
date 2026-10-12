package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.blueprint.BlueprintSchematicNotes;
import com.yourname.radaraddon.client.BlueprintImportClient;
import com.yourname.radaraddon.client.BlueprintLocalFiles;
import com.yourname.radaraddon.client.BlueprintReviewHud;
import com.yourname.radaraddon.client.ShipYardPreviewClient;
import com.yourname.radaraddon.network.ArenaActionPacket;
import com.yourname.radaraddon.network.BlueprintImportResultPacket;
import com.yourname.radaraddon.network.DesignBureauPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.ShipYardActionPacket;
import com.yourname.radaraddon.network.ShipYardNotesPacket;
import com.yourname.radaraddon.shipyard.DesignBureauOps;
import com.yourname.radaraddon.shipyard.ShipYardConfig;
import com.yourname.radaraddon.shipyard.ShipYardPreviewData;
import com.yourname.radaraddon.shipyard.ShipYardSnapshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;

/**
 * 玩家船只管理终端。状态与标题分离；共享支持移除/退出。
 */
public class ShipYardScreen extends Screen {

    /** Dynamic window size (filled to ~94% of screen). */
    private int W = 620;
    private int H = 380;
    private static final int TAB_Y = 22;
    private static final int STRIP_Y = 42;
    private static final int BODY_Y = 58;
    private static final int FOOTER_H = 30;

    private enum Page { HOME, VAULT, MARKET, SHARE, LIST, INSURE, AUDIT, UNCLAIMED, BLUEPRINT, BUREAU }

    private static final SimpleDateFormat TIME_FMT = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);
    static {
        TIME_FMT.setTimeZone(TimeZone.getDefault());
    }

    private static String formatTime(long ms) {
        synchronized (TIME_FMT) {
            return TIME_FMT.format(new Date(ms));
        }
    }

    private ShipYardSnapshot snap;
    private Page page = Page.HOME;
    private int left, top;
    private int listScroll;
    private int selectedVault = -1;
    private int selectedBound = 0;
    /** 主页点的是保管槽（否则是世界绑定槽） */
    private boolean homePickVault;
    private int selectedMarket = -1;
    private int selectedUnclaimed = -1;
    private int selectedPartner = -1;
    private int selectedJoined = -1;
    private int abandonConfirmTicks = 0;
    private UUID abandonConfirmId = null;
    private int claimConfirmTicks = 0;

    private int previewPanelX, previewPanelY, previewPanelW, previewPanelH;
    private boolean previewPanelHit;
    private UUID previewSelectionId = null;
    private BlueprintSchematicPainter.ViewState previewState = new BlueprintSchematicPainter.ViewState();
    private boolean previewDragging;
    private double previewDragLastX, previewDragLastY;
    /** Market compare: second selection (Ctrl+click). */
    private int compareMarket = -1;
    private boolean listDraftFilled;

    private EditBox partnerBox, titleBox, descBox, priceBox;
    private EditBox renameBox, transferBox;
    private EditBox noteStampBox;
    private Button btnClaim, btnStore, btnUnbind, btnGotoShip, btnWithdraw, btnExit, btnRefresh, btnClose;
    private Button btnRetrieve, btnAbandon;
    private Button btnBuy, btnUnlist;
    private Button btnAddPartner, btnRemovePartner, btnLeaveShare, btnConfirmList;
    private Button btnRename, btnTransfer;
    private Button btnAdminDeploy, btnAdminDelete;
    private Button btnInsureBuy, btnInsureClaim;
    private Button btnExportBp, btnUploadBp, btnReviewHud, btnPayImport;
    private final List<BlueprintLocalFiles.Entry> localBps = new ArrayList<>();
    private int selectedLocal = -1;
    private BlueprintImportResultPacket lastImport;
    private int selectedBureau = -1;
    private int selectedCatalog = -1;
    private UUID prereqPick = null;
    private EditBox bureauNameBox, bureauTagBox, bureauIntroBox, bureauShipBox, bureauPriceBox, bureauCdBox, bureauNotesBox;
    private final List<ShipYardBureauHit> bureauHits = new ArrayList<>();
    private int catalogScroll;
    private int bureauMidX, bureauMidY, bureauMidW, bureauMidH;


    public ShipYardScreen(ShipYardSnapshot snapshot) {
        super(Component.literal("Ship Yard"));
        this.snap = snapshot;
    }

    public void applySnapshot(ShipYardSnapshot snapshot) {
        this.snap = snapshot;
        if (selectedVault >= snap.vault.size()) selectedVault = Math.max(-1, snap.vault.size() - 1);
        if (selectedBound < 0) selectedBound = 0;
        if (selectedBound > ShipYardConfig.MAX_BOUND_SHIPS - 1) selectedBound = ShipYardConfig.MAX_BOUND_SHIPS - 1;
        if (selectedMarket >= snap.market.size()) selectedMarket = Math.max(-1, snap.market.size() - 1);
        if (selectedUnclaimed >= snap.unclaimed.size()) selectedUnclaimed = Math.max(-1, snap.unclaimed.size() - 1);
        if (selectedPartner >= snap.partners.size()) selectedPartner = Math.max(-1, snap.partners.size() - 1);
        if (selectedJoined >= snap.joinedShares.size()) selectedJoined = Math.max(-1, snap.joinedShares.size() - 1);
        if (selectedBureau >= snap.bureaus.size()) selectedBureau = Math.max(-1, snap.bureaus.size() - 1);
        if (selectedCatalog >= snap.catalog.size()) selectedCatalog = Math.max(-1, snap.catalog.size() - 1);
        if (selectedBureau < 0 && !snap.bureaus.isEmpty()) {
            for (int i = 0; i < snap.bureaus.size(); i++) {
                if (snap.bureaus.get(i).mine()) {
                    selectedBureau = i;
                    break;
                }
            }
            if (selectedBureau < 0) selectedBureau = 0;
        }
        fillBureauBoxes();
        updateActionButtons();
    }

    public void onPreviewLoaded(UUID id) {
        if (id != null && id.equals(currentStorageId())) {
            applyNotesToState(true);
        }
    }

    public void refreshLocalBlueprints() {
        localBps.clear();
        localBps.addAll(BlueprintLocalFiles.list());
        if (selectedLocal >= localBps.size()) selectedLocal = localBps.size() - 1;
        if (selectedLocal < 0 && !localBps.isEmpty()) selectedLocal = 0;
        updateActionButtons();
    }

    public void onImportResult(BlueprintImportResultPacket pkt) {
        lastImport = pkt;
        updateActionButtons();
    }

    private void onUploadBlueprint() {
        if (selectedLocal < 0 || selectedLocal >= localBps.size()) return;
        var e = localBps.get(selectedLocal);
        BlueprintImportClient.upload(e.path, e.name);
    }

    private void onPayImport() {
        if (lastImport == null || !lastImport.passed) return;
        BlueprintImportClient.pay(lastImport.quoteId);
    }

    private void onReviewHud() {
        onClose();
        BlueprintReviewHud.activate();
    }

    @Override
    public void onClose() {
        flushNotesIfDirty();
        super.onClose();
    }

    private int footY() {
        return top + H - 22;
    }

    private int actionY() {
        return top + H - 52;
    }

    /** Left list column width — prioritize list + preview. */
    private int listColW() {
        return Mth.clamp(W * 36 / 100, 210, 300);
    }

    private int previewX() {
        return left + 8 + listColW() + 10;
    }

    private int previewW() {
        return Math.max(220, left + W - 8 - previewX());
    }

    private int bodyH() {
        int gap = page == Page.BUREAU ? 36 : 16;
        return Math.max(80, actionY() - (top + BODY_Y) - gap);
    }

    /** 设计局工具行：三块板下方、底栏输入框上方，避免和黄铜板/输入框抢同一行。 */
    private int bureauToolY() {
        return actionY() - 20;
    }

    @Override
    protected void init() {
        int[] fit = RadarGuiTheme.fitWindow(width, height, 0.94f, 560, 340);
        W = fit[0];
        H = fit[1];
        left = (width - W) / 2;
        top = (height - H) / 2;
        clearWidgets();

        int tx = left + 8;
        addTab(tx, "我的船", Page.HOME, 46); tx += 48;
        addTab(tx, "保管", Page.VAULT, 36); tx += 38;
        addTab(tx, "市场", Page.MARKET, 36); tx += 38;
        addTab(tx, "共享", Page.SHARE, 36); tx += 38;
        addTab(tx, "上架", Page.LIST, 36); tx += 38;
        addTab(tx, "保险", Page.INSURE, 36); tx += 38;
        addTab(tx, "审计", Page.AUDIT, 36); tx += 38;
        addTab(tx, "蓝图", Page.BLUEPRINT, 36); tx += 38;
        addTab(tx, "设计局", Page.BUREAU, 48);

        btnRefresh = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + W - 76, top + TAB_Y, 32, 16, Component.literal("刷新"),
                b -> act(ShipYardActionPacket.Action.REFRESH, null, "", "", 0)));
        btnExit = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + W - 40, top + TAB_Y, 30, 16, Component.literal("×"),
                b -> exitScreen()));

        int fy = footY();
        btnClaim = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 12, fy, 56, 18, Component.literal("认领"),
                b -> act(ShipYardActionPacket.Action.CLAIM, null, "", "", 0)));
        btnStore = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 74, fy, 56, 18, Component.literal("入库"),
                b -> act(ShipYardActionPacket.Action.STORE, null, shipIdText(), "", 0)));
        btnUnbind = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 136, fy, 56, 18, Component.literal("解绑"),
                b -> act(ShipYardActionPacket.Action.UNBIND, null, shipIdText(), "", 0)));
        btnGotoShip = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 198, fy, 64, 18, Component.literal("去船上"),
                b -> act(ShipYardActionPacket.Action.GOTO_SHIP, null, shipIdText(), "", 0)));
        btnWithdraw = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 268, fy, 64, 18, Component.literal("提货款"),
                b -> act(ShipYardActionPacket.Action.WITHDRAW, null, "", "", 0)));
        addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 338, fy, 56, 18, Component.literal("对战"),
                b -> {
                    onClose();
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new ArenaActionPacket(ArenaActionPacket.Action.OPEN, null));
                }));
        btnClose = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + W - 80, fy, 68, 18, Component.literal("关闭"),
                b -> exitScreen()));

        int ay = actionY();
        btnRetrieve = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 12, ay, 60, 18, Component.literal("出库"),
                b -> onRetrieve()));
        btnAbandon = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 78, ay, 60, 18, Component.literal("放弃"),
                b -> onAbandon()));

        btnBuy = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                previewX(), ay, 80, 18, Component.literal("购买"),
                b -> onBuy()));
        btnUnlist = addRenderableWidget(new RadarGuiTheme.StyledButton(
                previewX() + 88, ay, 60, 18, Component.literal("下架"),
                b -> onUnlist()));

        partnerBox = new EditBox(font, left + 14, ay + 1, 120, 16, Component.literal("player"));
        partnerBox.setMaxLength(16);
        partnerBox.setTextColor(0xB8E8FF);
        addRenderableWidget(partnerBox);
        btnAddPartner = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 140, ay, 48, 18, Component.literal("添加"),
                b -> act(ShipYardActionPacket.Action.ADD_PARTNER, null,
                        partnerBox.getValue(), "", 0)));
        btnRemovePartner = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 194, ay, 48, 18, Component.literal("移除"),
                b -> onRemovePartner()));
        btnLeaveShare = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + W - 80, ay, 68, 18, Component.literal("退出"),
                b -> onLeaveShare()));

        int formW = Math.min(280, listColW() + 40);
        titleBox = new EditBox(font, left + 14, top + BODY_Y + 78, formW, 16, Component.literal("title"));
        titleBox.setMaxLength(32);
        titleBox.setValue("待售船只");
        titleBox.setTextColor(0xB8E8FF);
        addRenderableWidget(titleBox);
        descBox = new EditBox(font, left + 14, top + BODY_Y + 114, Math.min(formW + 40, W / 2), 16, Component.literal("desc"));
        descBox.setMaxLength(120);
        descBox.setTextColor(0xB8E8FF);
        addRenderableWidget(descBox);
        priceBox = new EditBox(font, left + 14, top + BODY_Y + 150, 80, 16, Component.literal("price"));
        priceBox.setMaxLength(5);
        priceBox.setValue("100");
        priceBox.setTextColor(0xB8E8FF);
        addRenderableWidget(priceBox);
        btnConfirmList = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 104, top + BODY_Y + 148, 88, 18, Component.literal("确认上架"),
                b -> onConfirmList()));

        renameBox = new EditBox(font, left + 12, ay + 1, 100, 16, Component.literal("rename"));
        renameBox.setMaxLength(ShipYardConfig.MAX_SHIP_NAME);
        renameBox.setHint(Component.literal("新船名"));
        renameBox.setTextColor(0xB8E8FF);
        addRenderableWidget(renameBox);
        btnRename = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 116, ay, 44, 18, Component.literal("改名"),
                b -> onRename()));
        transferBox = new EditBox(font, left + 168, ay + 1, 88, 16, Component.literal("transfer"));
        transferBox.setMaxLength(16);
        transferBox.setHint(Component.literal("过户给…"));
        transferBox.setTextColor(0xB8E8FF);
        addRenderableWidget(transferBox);
        btnTransfer = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 260, ay, 44, 18, Component.literal("过户"),
                b -> onTransfer()));

        btnAdminDeploy = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 12, ay, 60, 18, Component.literal("放出"),
                b -> onAdminDeploy()));
        btnAdminDelete = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 78, ay, 60, 18, Component.literal("删除"),
                b -> onAdminDelete()));

        btnInsureClaim = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 12, ay, 88, 18, Component.literal("理赔"),
                b -> onInsureClaim()));
        btnInsureBuy = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 108, ay, 88, 18, Component.literal("投保"),
                b -> onInsureBuy()));

        btnExportBp = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 12, ay, 64, 18, Component.literal("导出蓝图"),
                b -> act(ShipYardActionPacket.Action.EXPORT_BOUND, null, shipIdText(), "", 0)));
        btnReviewHud = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 80, ay, 72, 18, Component.literal("现场审查"),
                b -> onReviewHud()));
        btnUploadBp = addRenderableWidget(new RadarGuiTheme.StyledButton(
                left + 156, ay, 72, 18, Component.literal("上传卷宗"),
                b -> onUploadBlueprint()));
        btnPayImport = addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                left + 232, ay, 88, 18, Component.literal("支付放出"),
                b -> onPayImport()));

        bureauNameBox = new EditBox(font, left + 14, ay, 90, 14, Component.literal("bureau"));
        bureauNameBox.setMaxLength(ShipYardConfig.MAX_BUREAU_NAME);
        bureauNameBox.setHint(Component.literal("设计局名"));
        bureauNameBox.setTextColor(0xE8D5A0);
        addRenderableWidget(bureauNameBox);
        bureauTagBox = new EditBox(font, left + 108, ay, 110, 14, Component.literal("tag"));
        bureauTagBox.setMaxLength(ShipYardConfig.MAX_TAGLINE);
        bureauTagBox.setHint(Component.literal("简介"));
        bureauTagBox.setTextColor(0xE8D5A0);
        addRenderableWidget(bureauTagBox);
        bureauIntroBox = new EditBox(font, left + 222, ay, 140, 14, Component.literal("intro"));
        bureauIntroBox.setMaxLength(ShipYardConfig.MAX_INTRO);
        bureauIntroBox.setHint(Component.literal("介绍"));
        bureauIntroBox.setTextColor(0xE8D5A0);
        addRenderableWidget(bureauIntroBox);
        bureauShipBox = new EditBox(font, left + 14, ay, 80, 14, Component.literal("ship"));
        bureauShipBox.setMaxLength(ShipYardConfig.MAX_SHIP_NAME);
        bureauShipBox.setHint(Component.literal("舰名"));
        bureauShipBox.setTextColor(0xE8D5A0);
        addRenderableWidget(bureauShipBox);
        bureauPriceBox = new EditBox(font, left + 98, ay, 52, 14, Component.literal("bprice"));
        bureauPriceBox.setMaxLength(5);
        bureauPriceBox.setValue("");
        bureauPriceBox.setHint(Component.literal("空=港口+10%"));
        bureauPriceBox.setTextColor(0xE8D5A0);
        addRenderableWidget(bureauPriceBox);
        bureauCdBox = new EditBox(font, left + 146, ay, 40, 14, Component.literal("cd"));
        bureauCdBox.setMaxLength(4);
        bureauCdBox.setHint(Component.literal("CD秒"));
        bureauCdBox.setTextColor(0xE8D5A0);
        addRenderableWidget(bureauCdBox);
        bureauNotesBox = new EditBox(font, left + 190, ay, 120, 14, Component.literal("notes"));
        bureauNotesBox.setMaxLength(ShipYardConfig.MAX_MANUAL);
        bureauNotesBox.setHint(Component.literal("设计批注"));
        bureauNotesBox.setTextColor(0xE8D5A0);
        addRenderableWidget(bureauNotesBox);
        pickDefaultBureau();
        fillBureauBoxes();

        refreshLocalBlueprints();

        noteStampBox = new EditBox(font, 0, 0, 88, 12, Component.literal("note"));
        noteStampBox.setMaxLength(BlueprintSchematicNotes.MAX_TEXT);
        noteStampBox.setValue("注意");
        noteStampBox.setTextColor(0xFFE6D9C4);
        noteStampBox.setTextColorUneditable(0xFF9A8A78);
        noteStampBox.setBordered(true);
        noteStampBox.setVisible(false);
        noteStampBox.setResponder(s -> {
            if (previewState != null) previewState.noteStamp = s == null ? "" : s;
        });
        addRenderableWidget(noteStampBox);

        updateActionButtons();
    }

    private void addTab(int x, String label, Page p) {
        addTab(x, label, p, 40);
    }

    private void addTab(int x, String label, Page p, int w) {
        addRenderableWidget(new RadarGuiTheme.SelectableButton(
                x, top + TAB_Y, w, 16, Component.literal(label),
                b -> {
                    page = p;
                    listScroll = 0;
                    abandonConfirmTicks = 0;
                    claimConfirmTicks = 0;
                    if (p == Page.HOME && renameBox != null && snap != null) {
                        var bm = selectedBoundMeta();
                        if (bm != null && bm.name() != null) renameBox.setValue(bm.name());
                    }
                    if (p == Page.BLUEPRINT) {
                        refreshLocalBlueprints();
                    }
                    if (p == Page.BUREAU) {
                        fillBureauBoxes();
                    }
                    if (p == Page.MARKET && snap != null && !snap.market.isEmpty()
                            && (selectedMarket < 0 || selectedMarket >= snap.market.size())) {
                        selectedMarket = 0;
                        compareMarket = -1;
                    }
                    if (p == Page.LIST && snap != null) {
                        // 优先选自己保管库中未上架的船
                        for (int i = 0; i < snap.vault.size(); i++) {
                            var v = snap.vault.get(i);
                            if (snap.playerName.equals(v.ownerName()) && !v.listed()) {
                                selectedVault = i;
                                listDraftFilled = false;
                                break;
                            }
                        }
                    }
                    if (p == Page.INSURE && snap != null) {
                        for (int i = 0; i < snap.vault.size(); i++) {
                            var v = snap.vault.get(i);
                            if (snap.playerName.equals(v.ownerName()) && !v.listed()) {
                                selectedVault = i;
                                break;
                            }
                        }
                    }
                    updateActionButtons();
                },
                () -> page == p));
    }

    private void exitScreen() {
        onClose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (previewState != null && previewState.expanded) {
            if (noteStampBox != null && noteStampBox.isVisible() && noteStampBox.isFocused()) {
                if (key == 256) {
                    noteStampBox.setFocused(false);
                    return true;
                }
                if (noteStampBox.keyPressed(key, scan, modifiers)) return true;
            }
            if (key == 256) {
                flushNotesIfDirty();
                hideNoteStampBox();
                previewState.expanded = false;
                return true;
            }
            if (previewState.notesEditing && previewState.notesEditable
                    && Screen.hasControlDown() && (key == 90 || key == 122)) {
                BlueprintSchematicPainter.undoNote(previewState);
                return true;
            }
            return true; // 放大时吞掉其它按键，避免触发底栏
        }
        if (key == 256) {
            if (partnerBox != null && partnerBox.isFocused()) {
                partnerBox.setFocused(false);
                return true;
            }
            if (titleBox != null && titleBox.isFocused()) {
                titleBox.setFocused(false);
                return true;
            }
            if (descBox != null && descBox.isFocused()) {
                descBox.setFocused(false);
                return true;
            }
            if (priceBox != null && priceBox.isFocused()) {
                priceBox.setFocused(false);
                return true;
            }
            if (renameBox != null && renameBox.isFocused()) {
                renameBox.setFocused(false);
                return true;
            }
            if (transferBox != null && transferBox.isFocused()) {
                transferBox.setFocused(false);
                return true;
            }
            exitScreen();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private void hideNoteStampBox() {
        if (noteStampBox == null) return;
        noteStampBox.setVisible(false);
        noteStampBox.setFocused(false);
        noteStampBox.active = false;
    }

    private void syncNoteStampBox() {
        if (noteStampBox == null || previewState == null) return;
        boolean show = previewState.expanded && previewState.notesEditing && previewState.notesEditable;
        noteStampBox.visible = show;
        noteStampBox.active = show;
        if (!show) {
            noteStampBox.setFocused(false);
            return;
        }
        noteStampBox.setX(previewState.noteTextBoxX);
        noteStampBox.setY(previewState.noteTextBoxY);
        noteStampBox.setWidth(Math.max(60, previewState.noteTextBoxW));
        if (!noteStampBox.isFocused()) {
            String cur = previewState.noteStamp == null ? "" : previewState.noteStamp;
            if (!cur.equals(noteStampBox.getValue())) noteStampBox.setValue(cur);
        } else {
            previewState.noteStamp = noteStampBox.getValue();
        }
    }

    private void updateActionButtons() {
        boolean home = page == Page.HOME;
        boolean vault = page == Page.VAULT;
        boolean market = page == Page.MARKET;
        boolean share = page == Page.SHARE;
        boolean list = page == Page.LIST;
        boolean audit = page == Page.AUDIT;
        boolean unc = page == Page.UNCLAIMED;
        boolean insure = page == Page.INSURE;
        boolean hasVault = selectedVault >= 0 && snap != null && selectedVault < snap.vault.size();
        boolean hasMarket = selectedMarket >= 0 && snap != null && selectedMarket < snap.market.size();
        boolean hasUnc = selectedUnclaimed >= 0 && snap != null && selectedUnclaimed < snap.unclaimed.size();
        if (snap == null) {
            setBtn(btnClaim, false, false);
            setBtn(btnStore, false, false);
            setBtn(btnUnbind, false, false);
            setBtn(btnGotoShip, false, false);
            setBtn(btnWithdraw, false, false);
            setBtn(btnRetrieve, false, false);
            setBtn(btnAbandon, false, false);
            setBtn(btnBuy, false, false);
            setBtn(btnUnlist, false, false);
            setBox(partnerBox, false);
            setBtn(btnAddPartner, false, false);
            setBtn(btnRemovePartner, false, false);
            setBtn(btnLeaveShare, false, false);
            setBox(titleBox, false);
            setBox(descBox, false);
            setBox(priceBox, false);
            setBtn(btnConfirmList, false, false);
            setBox(renameBox, false);
            setBox(transferBox, false);
            setBtn(btnRename, false, false);
            setBtn(btnTransfer, false, false);
            setBtn(btnAdminDeploy, false, false);
            setBtn(btnAdminDelete, false, false);
            setBtn(btnInsureBuy, false, false);
            setBtn(btnInsureClaim, false, false);
            setBtn(btnExportBp, false, false);
            setBtn(btnUploadBp, false, false);
            setBtn(btnReviewHud, false, false);
            setBtn(btnPayImport, false, false);
            setBox(bureauNameBox, false);
            setBox(bureauTagBox, false);
            setBox(bureauIntroBox, false);
            setBox(bureauShipBox, false);
            setBox(bureauPriceBox, false);
            setBox(bureauCdBox, false);
            setBox(bureauNotesBox, false);
            return;
        }

        boolean hasBoundSel = selectedBoundMeta() != null;
        int boundN = snap.boundShips.size();
        boolean worldOps = hasBoundSel && !(home && homePickVault);
        setBtn(btnClaim, home || vault, (home || vault) && boundN < ShipYardConfig.MAX_BOUND_SHIPS);
        setBtn(btnStore, home || vault, (home || vault) && worldOps);
        setBtn(btnUnbind, home || vault, (home || vault) && worldOps);
        setBtn(btnGotoShip, home || vault, (home || vault) && worldOps);
        setBtn(btnWithdraw, home || market || list, (home || market || list) && snap.pendingBalance > 0);

        // 保管页或主页点了保管槽：出库/放弃
        boolean vaultPick = vault || (home && homePickVault);
        setBtn(btnRetrieve, vaultPick, vaultPick && hasVault && !snap.vault.get(selectedVault).listed());
        setBtn(btnAbandon, vault, vault && hasVault);
        if (btnRetrieve != null && vault) {
            btnRetrieve.setX(left + W - 140);
            btnRetrieve.setY(actionY());
        } else if (btnRetrieve != null) {
            btnRetrieve.setX(left + 12);
            btnRetrieve.setY(actionY());
        }
        if (btnAbandon != null && vault) {
            btnAbandon.setX(left + W - 72);
            btnAbandon.setY(actionY());
        } else if (btnAbandon != null) {
            btnAbandon.setX(left + 78);
            btnAbandon.setY(actionY());
        }
        if (btnAbandon != null) {
            if (vault && hasVault && abandonConfirmTicks > 0
                    && abandonConfirmId != null
                    && abandonConfirmId.equals(snap.vault.get(selectedVault).id())) {
                btnAbandon.setMessage(Component.literal("§c确认?"));
            } else {
                btnAbandon.setMessage(Component.literal("放弃"));
            }
        }

        setBtn(btnBuy, market, market && hasMarket);
        boolean ownListing = market && hasMarket
                && snap.playerName.equals(snap.market.get(selectedMarket).seller());
        setBtn(btnUnlist, market, ownListing);

        setBox(partnerBox, share);
        setBtn(btnAddPartner, share, share);
        boolean canRemove = share && (selectedPartner >= 0 && selectedPartner < snap.partners.size()
                || (partnerBox != null && !partnerBox.getValue().trim().isEmpty()));
        setBtn(btnRemovePartner, share, canRemove);
        boolean canLeave = share && selectedJoined >= 0 && selectedJoined < snap.joinedShares.size();
        setBtn(btnLeaveShare, share, canLeave);

        setBox(titleBox, list);
        setBox(descBox, list);
        setBox(priceBox, list);
        boolean canList = list && hasVault && isOwnVault(snap.vault.get(selectedVault))
                && !snap.vault.get(selectedVault).listed();
        setBtn(btnConfirmList, list, canList);
        if (list) {
            int formY = actionY() - 20;
            int tw = Math.min(110, Math.max(80, listColW() - 24));
            setBoxPos(titleBox, left + 14, formY, tw);
            setBoxPos(descBox, left + 14 + tw + 6, formY, Math.min(200, listColW() + 20));
            if (priceBox != null) {
                priceBox.setX(left + 14);
                priceBox.setY(actionY() + 1);
            }
            if (btnConfirmList != null) {
                btnConfirmList.setX(left + 100);
                btnConfirmList.setY(actionY());
            }
        }

        boolean ownVaultSel = (vault || (home && homePickVault)) && hasVault && isOwnVault(snap.vault.get(selectedVault));
        boolean canRename = (vault && ownVaultSel && !snap.vault.get(selectedVault).listed())
                || (home && !homePickVault && hasBoundSel);
        setBox(renameBox, (vault && ownVaultSel) || (home && hasBoundSel && !homePickVault));
        setBtn(btnRename, (vault && ownVaultSel) || (home && hasBoundSel && !homePickVault), canRename);
        setBox(transferBox, vault && ownVaultSel);
        setBtn(btnTransfer, vault && ownVaultSel,
                ownVaultSel && !snap.vault.get(selectedVault).listed());
        if (renameBox != null) {
            renameBox.setX(left + 12);
            renameBox.setY(actionY() + 1);
        }
        if (btnRename != null) {
            btnRename.setX(left + 116);
            btnRename.setY(actionY());
        }
        if (transferBox != null) {
            transferBox.setX(left + 168);
            transferBox.setY(actionY() + 1);
        }
        if (btnTransfer != null) {
            btnTransfer.setX(left + 260);
            btnTransfer.setY(actionY());
        }

        setBtn(btnAdminDeploy, unc, unc && hasUnc);
        setBtn(btnAdminDelete, unc, unc && hasUnc);

        // 审计页无额外按钮
        if (audit) {
            setBtn(btnRetrieve, false, false);
            setBtn(btnAbandon, false, false);
            setBox(renameBox, false);
            setBox(transferBox, false);
            setBtn(btnRename, false, false);
            setBtn(btnTransfer, false, false);
        }

        boolean canInsureBuy = false;
        if (insure && hasVault) {
            var v = snap.vault.get(selectedVault);
            canInsureBuy = isOwnVault(v) && !v.listed() && !snap.hasInsurance
                    && snap.invCheque >= ShipYardConfig.insurePrice(v.blocks());
        }
        boolean canInsureClaim = insure && snap.hasInsurance && snap.insuranceClaimsLeft > 0
                && snap.cooldownLeftMs <= 0;
        setBtn(btnInsureBuy, insure, canInsureBuy);
        setBtn(btnInsureClaim, insure, canInsureClaim);
        if (btnInsureClaim != null) {
            if (insure && claimConfirmTicks > 0) {
                btnInsureClaim.setMessage(Component.literal("§c确认删残骸?"));
            } else {
                btnInsureClaim.setMessage(Component.literal("理赔"));
            }
        }
        if (insure) {
            setBtn(btnRetrieve, false, false);
            setBtn(btnAbandon, false, false);
            setBox(renameBox, false);
            setBox(transferBox, false);
            setBtn(btnRename, false, false);
            setBtn(btnTransfer, false, false);
            setBtn(btnBuy, false, false);
            setBtn(btnUnlist, false, false);
        }

        boolean bpPage = page == Page.BLUEPRINT;
        boolean hasLocal = selectedLocal >= 0 && selectedLocal < localBps.size();
        boolean canPay = lastImport != null && lastImport.passed && lastImport.price > 0;
        setBtn(btnExportBp, bpPage, bpPage && selectedBoundMeta() != null);
        setBtn(btnReviewHud, bpPage, bpPage);
        setBtn(btnUploadBp, bpPage, bpPage && hasLocal);
        setBtn(btnPayImport, bpPage, bpPage && canPay);
        if (btnPayImport != null && canPay) {
            btnPayImport.setMessage(Component.literal("支付 " + lastImport.price));
        } else if (btnPayImport != null) {
            btnPayImport.setMessage(Component.literal("支付放出"));
        }
        if (bpPage) {
            setBtn(btnRetrieve, false, false);
            setBtn(btnAbandon, false, false);
            setBox(renameBox, false);
            setBox(transferBox, false);
            setBtn(btnRename, false, false);
            setBtn(btnTransfer, false, false);
        }

        boolean bureau = page == Page.BUREAU;
        boolean mineBureau = bureau && selectedBureauMeta() != null && selectedBureauMeta().mine();
        boolean hasOwnBureau = false;
        if (snap != null) {
            for (var b : snap.bureaus) {
                if (b.mine()) {
                    hasOwnBureau = true;
                    break;
                }
            }
        }
        setBox(bureauNameBox, bureau);
        setBox(bureauTagBox, bureau);
        setBox(bureauIntroBox, bureau);
        setBox(bureauShipBox, bureau && mineBureau);
        setBox(bureauPriceBox, bureau && mineBureau);
        setBox(bureauCdBox, bureau && mineBureau);
        setBox(bureauNotesBox, bureau && mineBureau && selectedCatalogMeta() != null);
        if (bureau) {
            setBtn(btnClaim, false, false);
            setBtn(btnStore, false, false);
            setBtn(btnUnbind, false, false);
            setBtn(btnGotoShip, false, false);
            setBtn(btnRetrieve, false, false);
            setBtn(btnAbandon, false, false);
            setBtn(btnBuy, false, false);
            setBtn(btnUnlist, false, false);
            setBox(renameBox, false);
            setBox(transferBox, false);
            setBtn(btnRename, false, false);
            setBtn(btnTransfer, false, false);
            setBtn(btnExportBp, false, false);
            setBtn(btnUploadBp, false, false);
            setBtn(btnReviewHud, false, false);
            setBtn(btnPayImport, false, false);
            int fy = actionY();
            int nameW = Math.max(72, Math.min(100, (W - 36) / 4));
            int tagW = Math.max(80, Math.min(120, (W - 36) / 3));
            setBoxPos(bureauNameBox, left + 12, fy + 1, nameW);
            setBoxPos(bureauTagBox, left + 16 + nameW, fy + 1, tagW);
            int introX = left + 20 + nameW + tagW;
            setBoxPos(bureauIntroBox, introX, fy + 1, Math.max(72, left + W - 16 - introX));
            if (mineBureau) {
                int toolY = bureauToolY();
                int formX = left + 220;
                int remain = Math.max(120, left + W - 16 - formX);
                int notesW = selectedCatalogMeta() != null ? Math.max(64, remain * 28 / 100) : 0;
                int shipW = Math.max(48, remain * 36 / 100);
                int priceW = 52;
                int cdW = 36;
                if (formX + notesW + shipW + priceW + cdW + 16 > left + W - 8) {
                    shipW = Math.max(40, remain - notesW - priceW - cdW - 16);
                }
                if (notesW > 0) {
                    setBoxPos(bureauNotesBox, formX, toolY, notesW);
                    setBoxPos(bureauShipBox, formX + notesW + 4, toolY, shipW);
                    setBoxPos(bureauPriceBox, formX + notesW + shipW + 8, toolY, priceW);
                    setBoxPos(bureauCdBox, formX + notesW + shipW + priceW + 12, toolY, cdW);
                } else {
                    setBoxPos(bureauShipBox, formX, toolY, shipW);
                    setBoxPos(bureauPriceBox, formX + shipW + 4, toolY, priceW);
                    setBoxPos(bureauCdBox, formX + shipW + priceW + 8, toolY, cdW);
                }
            }
        }
        if (!hasOwnBureau) {
            // keep name/tag/intro for create
        }
    }

    private static void setBtn(Button b, boolean visible, boolean active) {
        if (b == null) return;
        b.visible = visible;
        b.active = visible && active;
    }

    private static void setBox(EditBox b, boolean v) {
        if (b == null) return;
        b.visible = v;
        b.active = v;
    }

    private static void setBoxPos(EditBox b, int x, int y, int w) {
        if (b == null) return;
        b.setX(x);
        b.setY(y);
        b.setWidth(Math.max(40, w));
    }

    private boolean isOwnVault(ShipYardSnapshot.VaultMeta v) {
        return v != null && snap != null && snap.playerName != null && snap.playerName.equals(v.ownerName());
    }

    private ShipYardPreviewClient.Pack vaultPack(ShipYardSnapshot.VaultMeta v, boolean load) {
        if (v == null) return emptyPack();
        if (load) {
            return ShipYardPreviewClient.resolve(v.id(), v.previewTop(), v.previewSide(), v.previewEnd(), v.previewBack(),
                    v.topElev(), v.sideElev(), v.topLayer(), v.sideLayer(), v.notes());
        }
        return ShipYardPreviewClient.peek(v.id(), v.previewTop(), v.previewSide(), v.previewEnd(), v.previewBack(),
                v.topElev(), v.sideElev(), v.topLayer(), v.sideLayer(), v.notes());
    }

    private ShipYardPreviewClient.Pack marketPack(ShipYardSnapshot.MarketMeta m, boolean load) {
        if (m == null) return emptyPack();
        if (load) {
            return ShipYardPreviewClient.resolve(m.storageId(), m.previewTop(), m.previewSide(), m.previewEnd(), m.previewBack(),
                    m.topElev(), m.sideElev(), m.topLayer(), m.sideLayer(), m.notes());
        }
        return ShipYardPreviewClient.peek(m.storageId(), m.previewTop(), m.previewSide(), m.previewEnd(), m.previewBack(),
                m.topElev(), m.sideElev(), m.topLayer(), m.sideLayer(), m.notes());
    }

    private ShipYardPreviewClient.Pack unclaimedPack(ShipYardSnapshot.UnclaimedMeta u, boolean load) {
        if (u == null) return emptyPack();
        if (load) {
            return ShipYardPreviewClient.resolve(u.id(), u.previewTop(), u.previewSide(), u.previewEnd(), u.previewBack(),
                    u.topElev(), u.sideElev(), u.topLayer(), u.sideLayer(), u.notes());
        }
        return ShipYardPreviewClient.peek(u.id(), u.previewTop(), u.previewSide(), u.previewEnd(), u.previewBack(),
                u.topElev(), u.sideElev(), u.topLayer(), u.sideLayer(), u.notes());
    }

    private static ShipYardPreviewClient.Pack emptyPack() {
        return new ShipYardPreviewClient.Pack(new byte[0], new byte[0], new byte[0], new byte[0],
                new byte[0], new byte[0], new byte[0], new byte[0], new byte[0]);
    }

    private void act(ShipYardActionPacket.Action a, UUID id, String t, String t2, int n) {
        if (a == ShipYardActionPacket.Action.STORE || a == ShipYardActionPacket.Action.RETRIEVE) {
            // #region agent log
            boolean lan = minecraft != null && minecraft.hasSingleplayerServer();
            String addr = minecraft != null && minecraft.getCurrentServer() != null
                    ? minecraft.getCurrentServer().ip : "local";
            com.yourname.radaraddon.shipyard.MyshipPhysDebugLog.log(
                    "F",
                    "ShipYardScreen.act",
                    "client click",
                    "{\"action\":\"" + a + "\",\"singleplayer\":" + lan
                            + ",\"server\":\"" + addr.replace("\"", "'") + "\"}");
            // #endregion
        }
        RadarAddonNetwork.INSTANCE.sendToServer(new ShipYardActionPacket(a, id, t, t2, n));
    }

    private void onRetrieve() {
        if (selectedVault < 0 || selectedVault >= snap.vault.size()) return;
        act(ShipYardActionPacket.Action.RETRIEVE, snap.vault.get(selectedVault).id(), "", "", 0);
    }

    private void onRename() {
        String name = renameBox == null ? "" : renameBox.getValue().trim();
        if (name.isEmpty()) return;
        UUID id = new UUID(0, 0);
        String boundId = "";
        if ((page == Page.VAULT || (page == Page.HOME && homePickVault))
                && selectedVault >= 0 && selectedVault < snap.vault.size()) {
            id = snap.vault.get(selectedVault).id();
        } else if (page == Page.HOME && !homePickVault) {
            if (selectedBoundMeta() == null) return;
            boundId = shipIdText();
        } else if (page != Page.HOME) {
            return;
        }
        act(ShipYardActionPacket.Action.RENAME, id, name, boundId, 0);
    }

    private void onTransfer() {
        if (selectedVault < 0 || selectedVault >= snap.vault.size()) return;
        String to = transferBox == null ? "" : transferBox.getValue().trim();
        if (to.isEmpty()) return;
        act(ShipYardActionPacket.Action.TRANSFER, snap.vault.get(selectedVault).id(), to, "", 0);
    }

    private void onAbandon() {
        if (selectedVault < 0 || selectedVault >= snap.vault.size()) return;
        UUID id = snap.vault.get(selectedVault).id();
        if (abandonConfirmTicks > 0 && id.equals(abandonConfirmId)) {
            abandonConfirmTicks = 0;
            abandonConfirmId = null;
            act(ShipYardActionPacket.Action.ABANDON, id, "", "", 0);
        } else {
            abandonConfirmTicks = 60;
            abandonConfirmId = id;
            updateActionButtons();
        }
    }

    private void onBuy() {
        if (selectedMarket < 0 || selectedMarket >= snap.market.size()) return;
        act(ShipYardActionPacket.Action.BUY, snap.market.get(selectedMarket).listingId(), "", "", 0);
    }

    private void onUnlist() {
        if (selectedMarket < 0 || selectedMarket >= snap.market.size()) return;
        act(ShipYardActionPacket.Action.UNLIST, snap.market.get(selectedMarket).listingId(), "", "", 0);
    }

    private void onRemovePartner() {
        String name = partnerBox != null ? partnerBox.getValue().trim() : "";
        if (name.isEmpty() && selectedPartner >= 0 && selectedPartner < snap.partners.size()) {
            name = snap.partners.get(selectedPartner);
        }
        if (name.isEmpty()) return;
        act(ShipYardActionPacket.Action.REMOVE_PARTNER, null, name, "", 0);
    }

    private void onLeaveShare() {
        if (selectedJoined < 0 || selectedJoined >= snap.joinedShares.size()) return;
        act(ShipYardActionPacket.Action.LEAVE_SHARE, null, snap.joinedShares.get(selectedJoined), "", 0);
    }

    private void onConfirmList() {
        if (selectedVault < 0 || selectedVault >= snap.vault.size()) return;
        int price = 100;
        try { price = Integer.parseInt(priceBox.getValue().trim()); } catch (Exception ignored) {}
        act(ShipYardActionPacket.Action.LIST_MARKET, snap.vault.get(selectedVault).id(),
                titleBox.getValue(), descBox.getValue(), price);
    }

    private void onAdminDeploy() {
        if (selectedUnclaimed < 0 || selectedUnclaimed >= snap.unclaimed.size()) return;
        act(ShipYardActionPacket.Action.ADMIN_DEPLOY_UNCLAIMED, snap.unclaimed.get(selectedUnclaimed).id(), "", "", 0);
    }

    private void onAdminDelete() {
        if (selectedUnclaimed < 0 || selectedUnclaimed >= snap.unclaimed.size()) return;
        act(ShipYardActionPacket.Action.ADMIN_DELETE_UNCLAIMED, snap.unclaimed.get(selectedUnclaimed).id(), "", "", 0);
    }

    private void onInsureBuy() {
        if (selectedVault < 0 || selectedVault >= snap.vault.size()) return;
        act(ShipYardActionPacket.Action.INSURE_BUY, snap.vault.get(selectedVault).id(), "", "", 0);
    }

    private void onInsureClaim() {
        if (claimConfirmTicks > 0) {
            claimConfirmTicks = 0;
            act(ShipYardActionPacket.Action.INSURE_CLAIM, null, "", "", 0);
        } else {
            claimConfirmTicks = 60;
            updateActionButtons();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (abandonConfirmTicks > 0) {
            abandonConfirmTicks--;
            if (abandonConfirmTicks == 0) {
                abandonConfirmId = null;
                updateActionButtons();
            }
        }
        if (claimConfirmTicks > 0) {
            claimConfirmTicks--;
            if (claimConfirmTicks == 0) {
                updateActionButtons();
            }
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        // 全屏图纸：只画放大层，绝不调用 super.render（避免底栏按钮透出）
        if (previewState != null && previewState.expanded && currentShipYardPreviewSel() != null) {
            paintExpandedOverlay(g);
            syncNoteStampBox();
            if (noteStampBox != null && noteStampBox.visible) {
                noteStampBox.render(g, mx, my, pt);
            }
            return;
        }
        hideNoteStampBox();

        renderBackground(g);
        RadarGuiTheme.drawWindow(g, left, top, W, H);

        // 顶栏：仅标题，避免与状态 chip 叠字
        g.drawString(font, "船只管理终端", left + 10, top + 6, RadarGuiTheme.C_ACCENT, false);
        g.drawString(font, "ESC 关闭", left + W - 56, top + 6, RadarGuiTheme.C_MUTED, false);

        // 底栏底板
        g.fill(left + 2, top + H - FOOTER_H, left + W - 2, top + H - 2, 0x99000810);
        g.fill(left + 2, top + H - FOOTER_H, left + W - 2, top + H - FOOTER_H + 1, 0x4400E5FF);

        if (snap == null) {
            g.drawCenteredString(font, "无数据", left + W / 2, top + H / 2, RadarGuiTheme.C_MUTED);
            super.render(g, mx, my, pt);
            return;
        }

        // 状态条：与标题分离
        RadarGuiTheme.drawStatusBar(g, left + 6, top + STRIP_Y, W - 12, 14);
        int cx = left + 10;
        RadarGuiTheme.drawChip(g, font, "绑定 " + snap.boundShips.size() + "/" + ShipYardConfig.MAX_BOUND_SHIPS,
                cx, top + STRIP_Y + 1, snap.boundShips.isEmpty() ? RadarGuiTheme.C_MUTED : RadarGuiTheme.C_GREEN);
        cx += font.width("绑定 " + snap.boundShips.size() + "/" + ShipYardConfig.MAX_BOUND_SHIPS) + 14;
        RadarGuiTheme.drawChip(g, font, "保管 " + snap.vaultUsed + "/" + snap.slotCap,
                cx, top + STRIP_Y + 1, RadarGuiTheme.C_ACCENT);
        cx += font.width("保管 " + snap.vaultUsed + "/" + snap.slotCap) + 14;
        if (snap.cooldownLeftMs > 0) {
            RadarGuiTheme.drawChip(g, font, "出库冷却 " + (snap.cooldownLeftMs / 1000) + "s",
                    cx, top + STRIP_Y + 1, RadarGuiTheme.C_AMBER);
            cx += font.width("出库冷却 " + (snap.cooldownLeftMs / 1000) + "s") + 14;
        } else {
            RadarGuiTheme.drawChip(g, font, "就绪", cx, top + STRIP_Y + 1, RadarGuiTheme.C_GREEN);
            cx += font.width("就绪") + 14;
        }
        if (snap.hasInsurance) {
            long left = snap.insuranceExpiresAt - System.currentTimeMillis();
            RadarGuiTheme.drawChip(g, font, "保险剩余 " + formatInsureLeft(left),
                    cx, top + STRIP_Y + 1, RadarGuiTheme.C_ACCENT);
        }
        g.drawString(font, snap.playerName, left + W - 10 - font.width(snap.playerName),
                top + STRIP_Y + 3, RadarGuiTheme.C_MUTED, false);

        switch (page) {
            case HOME -> renderHome(g);
            case VAULT -> renderVault(g, mx, my);
            case MARKET -> renderMarket(g, mx, my);
            case SHARE -> {
                clearPreviewPanel();
                renderShare(g, mx, my);
            }
            case LIST -> renderListPage(g);
            case INSURE -> {
                clearPreviewPanel();
                renderInsure(g);
            }
            case AUDIT -> {
                clearPreviewPanel();
                renderAudit(g);
            }
            case BLUEPRINT -> {
                clearPreviewPanel();
                renderBlueprint(g);
            }
            case BUREAU -> {
                clearPreviewPanel();
                renderBureau(g, mx, my);
            }
            case UNCLAIMED -> renderUnclaimed(g, mx, my);
        }

        updateActionButtons();
        super.render(g, mx, my, pt);

        if (page == Page.SHARE) {
            g.drawString(font, "在线玩家名", left + 14, actionY() - 11, RadarGuiTheme.C_MUTED, false);
        }
        if (page == Page.LIST) {
            g.drawString(font, "标题", left + 14, actionY() - 31, RadarGuiTheme.C_MUTED, false);
            g.drawString(font, "简介", left + 130, actionY() - 31, RadarGuiTheme.C_MUTED, false);
        }
        if (page == Page.MARKET && (selectedMarket < 0 || selectedMarket >= snap.market.size())
                && !snap.market.isEmpty()) {
            g.drawString(font, "先点左侧商品再购买", left + 14, actionY() - 11, RadarGuiTheme.C_AMBER, false);
        }
    }

    private ShipYardSnapshot.BoundMeta selectedBoundMeta() {
        if (snap == null || selectedBound < 0 || selectedBound >= snap.boundShips.size()) return null;
        return snap.boundShips.get(selectedBound);
    }

    private String shipIdText() {
        var m = selectedBoundMeta();
        return m == null || m.shipId() <= 0 ? "" : Long.toString(m.shipId());
    }

    private void renderHome(GuiGraphics g) {
        int by = top + BODY_Y;
        int listW = listColW();
        int listH = bodyH();
        int px = previewX();
        int pw = previewW();
        int boundCap = ShipYardConfig.MAX_BOUND_SHIPS;
        int vaultCap = Math.max(boundCap, snap.slotCap);
        int boundH = 34;
        int vaultH = 22;
        int boundBlock = 12 + boundCap * boundH + 4;
        int vaultBlock = 12 + vaultCap * vaultH + 4;

        RadarGuiTheme.drawSectionLabel(g, font,
                "世界绑定  " + snap.boundShips.size() + "/" + boundCap,
                left + 8, by, listW);
        RadarGuiTheme.drawInsetPanel(g, left + 8, by + 12, listW, boundCap * boundH + 6);
        for (int i = 0; i < boundCap; i++) {
            int rowY = by + 16 + i * boundH;
            boolean sel = !homePickVault && selectedBound == i;
            ShipYardSnapshot.BoundMeta m = i < snap.boundShips.size() ? snap.boundShips.get(i) : null;
            if (sel) g.fill(left + 10, rowY - 1, left + 6 + listW, rowY + boundH - 3, 0x4400E5FF);
            RadarGuiTheme.drawRowAccent(g, left + 10, rowY - 1, boundH - 2,
                    m == null ? RadarGuiTheme.C_MUTED
                            : (m.loaded() ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_AMBER));
            if (m == null) {
                g.drawString(font, "空位 " + (i + 1), left + 16, rowY + 2, RadarGuiTheme.C_MUTED, false);
                g.drawString(font, "认领附近无主船", left + 16, rowY + 14, RadarGuiTheme.C_MUTED, false);
            } else {
                String title = trim(m.name(), 16) + "  #" + m.shipId();
                g.drawString(font, title, left + 16, rowY + 2,
                        sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
                String st = m.loaded()
                        ? String.format("已加载  %.0f %.0f %.0f", m.x(), m.y(), m.z())
                        : (m.dim().isEmpty() ? "未加载 · 点「去船上」尝试" : "未加载  " + shortDim(m.dim()));
                g.drawString(font, st, left + 16, rowY + 14,
                        m.loaded() ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_AMBER, false);
            }
        }

        int vy = by + boundBlock + 4;
        RadarGuiTheme.drawSectionLabel(g, font,
                "保管库  " + snap.vaultUsed + "/" + snap.slotCap,
                left + 8, vy, listW);
        int vaultPanelH = Math.max(40, listH - (vy - by) - 12);
        RadarGuiTheme.drawInsetPanel(g, left + 8, vy + 12, listW, vaultPanelH);
        if (snap.vault.isEmpty()) {
            g.drawCenteredString(font, "空 · 入库占用保管槽",
                    left + 8 + listW / 2, vy + 12 + vaultPanelH / 2, RadarGuiTheme.C_MUTED);
        } else {
            int rowH = vaultH;
            int visible = Math.max(1, (vaultPanelH - 8) / rowH);
            listScroll = Mth.clamp(listScroll, 0, Math.max(0, snap.vault.size() - visible));
            for (int i = 0; i < visible; i++) {
                int idx = listScroll + i;
                if (idx >= snap.vault.size()) break;
                var v = snap.vault.get(idx);
                int rowY = vy + 18 + i * rowH;
                boolean sel = homePickVault && idx == selectedVault;
                if (sel) g.fill(left + 10, rowY - 1, left + 6 + listW, rowY + rowH - 2, 0x4400E5FF);
                RadarGuiTheme.drawRowAccent(g, left + 10, rowY - 1, rowH - 1,
                        v.listed() ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_GREEN);
                String tag = v.listed() ? "售" : "存";
                g.drawString(font, trim(v.name(), 12) + " " + v.blocks() + " [" + tag + "]",
                        left + 16, rowY + 6, sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
            }
        }

        RadarGuiTheme.drawSectionLabel(g, font, "详情", px, by, pw);
        if (homePickVault && selectedVault >= 0 && selectedVault < snap.vault.size()) {
            var v = snap.vault.get(selectedVault);
            loadPreviewState(v.id());
            var p = vaultPack(v, true);
            paintPreviewPair(g, px, by + 12, pw, listH,
                    p.top(), p.side(), p.front(), p.back(),
                    p.topElev(), p.sideElev(), p.topLayer(), p.sideLayer(),
                    v.blocks(), v.sizeX(), v.sizeY(), v.sizeZ(), v.analysis());
        } else {
            clearPreviewPanel();
            RadarGuiTheme.drawInsetPanel(g, px, by + 12, pw, listH);
            var m = selectedBoundMeta();
            int ty = by + 22;
            if (m == null) {
                g.drawString(font, "点左侧选一艘世界船，或认领空位",
                        px + 10, ty, RadarGuiTheme.C_MUTED, false);
                ty += 16;
                g.drawString(font, "每人可同时绑定 " + boundCap + " 艘、保管 "
                                + snap.slotCap + " 艘",
                        px + 10, ty, RadarGuiTheme.C_TEXT, false);
                ty += 16;
                g.drawString(font, "底栏：认领 / 入库 / 出库 / 解绑 / 去船上",
                        px + 10, ty, RadarGuiTheme.C_ACCENT, false);
            } else {
                g.drawString(font, "「" + trim(m.name(), 22) + "」  #" + m.shipId(),
                        px + 10, ty, RadarGuiTheme.C_TEXT, false);
                ty += 14;
                g.drawString(font, m.loaded() ? "状态  已加载" : "状态  未加载（可尝试去船上）",
                        px + 10, ty, m.loaded() ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_AMBER, false);
                ty += 14;
                if (m.loaded() || (m.x() != 0 || m.z() != 0)) {
                    g.drawString(font, String.format("坐标  %.0f %.0f %.0f", m.x(), m.y(), m.z()),
                            px + 10, ty, RadarGuiTheme.C_TEXT, false);
                    ty += 13;
                }
                if (!m.dim().isBlank()) {
                    g.drawString(font, "维度  " + shortDim(m.dim()),
                            px + 10, ty, RadarGuiTheme.C_MUTED, false);
                    ty += 13;
                }
                if (m.sizeX() > 0) {
                    g.drawString(font, "包络  " + m.sizeX() + "×" + m.sizeY() + "×" + m.sizeZ(),
                            px + 10, ty, RadarGuiTheme.C_MUTED, false);
                    ty += 13;
                }
                if (m.sinceMs() > 0) {
                    g.drawString(font, "绑定于  " + formatTime(m.sinceMs()),
                            px + 10, ty, RadarGuiTheme.C_MUTED, false);
                    ty += 14;
                }
                g.drawString(font, "入库：把这艘收进保管库（世界槽腾出）",
                        px + 10, ty, RadarGuiTheme.C_ACCENT, false);
                ty += 13;
                g.drawString(font, "去船上：未加载也会按上次坐标强制加载",
                        px + 10, ty, RadarGuiTheme.C_ACCENT, false);
            }
            if (snap.hasInsurance) {
                ty += 16;
                g.drawString(font, "船体保险：「" + trim(snap.insuranceName, 18) + "」剩余 "
                                + formatInsureLeft(snap.insuranceExpiresAt - System.currentTimeMillis()),
                        px + 10, ty, RadarGuiTheme.C_ACCENT, false);
            }
        }
    }

    private static String shortDim(String dim) {
        if (dim == null || dim.isBlank()) return "-";
        int i = dim.indexOf(':');
        return i >= 0 && i + 1 < dim.length() ? dim.substring(i + 1) : dim;
    }

    private static String formatInsureLeft(long ms) {
        if (ms <= 0) return "0s";
        long s = ms / 1000L;
        if (s >= 86400) return (s / 86400) + "d" + ((s % 86400) / 3600) + "h";
        if (s >= 3600) return (s / 3600) + "h";
        if (s >= 60) return (s / 60) + "m";
        return s + "s";
    }

    private void renderInsure(GuiGraphics g) {
        int by = top + BODY_Y;
        int listW = listColW();
        int listH = Math.max(70, bodyH() / 2 - 8);
        RadarGuiTheme.drawSectionLabel(g, font, "当前保单", left + 8, by, W - 16);
        RadarGuiTheme.drawInsetPanel(g, left + 8, by + 12, W - 16, 72);
        int ty = by + 20;
        if (snap.hasInsurance) {
            g.drawString(font, "「" + trim(snap.insuranceName, 28) + "」  " + snap.insuranceBlocks + " 块  ·  保费 "
                            + snap.insurancePremium + " 支票",
                    left + 16, ty, RadarGuiTheme.C_GREEN, false);
            ty += 13;
            g.drawString(font, "到期 " + formatTime(snap.insuranceExpiresAt)
                            + "  ·  剩余 " + formatInsureLeft(snap.insuranceExpiresAt - System.currentTimeMillis())
                            + "  ·  理赔 " + snap.insuranceClaimsLeft + " 次",
                    left + 16, ty, RadarGuiTheme.C_TEXT, false);
            ty += 13;
            g.drawString(font, "理赔放出投保时冻结的空仓船体，并删除当前绑定残骸（不掉落/不回包）",
                    left + 16, ty, RadarGuiTheme.C_AMBER, false);
        } else {
            g.drawString(font, "当前无保单。每人同时一张，期 2 天，期内可理赔 1 次。",
                    left + 16, ty, RadarGuiTheme.C_MUTED, false);
            ty += 13;
            g.drawString(font, "保费 500～2000 支票（按块数），只扣背包绿宝石券。过期不退款。",
                    left + 16, ty, RadarGuiTheme.C_TEXT, false);
        }

        int ly = by + 92;
        RadarGuiTheme.drawSectionLabel(g, font, "选自己的保管船投保", left + 8, ly, listW);
        int vaultH = actionY() - ly - 24;
        RadarGuiTheme.drawInsetPanel(g, left + 8, ly + 12, listW, Math.max(40, vaultH));
        int rowH = 18;
        int visible = Math.max(1, (vaultH - 8) / rowH);
        listScroll = Mth.clamp(listScroll, 0, Math.max(0, snap.vault.size() - visible));
        int y = ly + 18;
        if (snap.vault.isEmpty()) {
            g.drawString(font, "保管库为空，请先入库", left + 16, y, RadarGuiTheme.C_MUTED, false);
        } else {
            for (int i = 0; i < visible; i++) {
                int idx = listScroll + i;
                if (idx >= snap.vault.size()) break;
                var v = snap.vault.get(idx);
                int rowY = y + i * rowH;
                boolean sel = idx == selectedVault;
                boolean own = isOwnVault(v);
                if (sel) {
                    g.fill(left + 10, rowY - 1, left + 6 + listW, rowY + rowH - 2, 0x4400E5FF);
                }
                int color = !own ? RadarGuiTheme.C_MUTED
                        : (v.listed() ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_TEXT);
                String tag = !own ? "共享" : (v.listed() ? "上架中" : (sel ? "选中" : ""));
                String line = trim(v.name(), 16) + "  " + v.blocks() + "块"
                        + (tag.isEmpty() ? "" : " · " + tag);
                g.drawString(font, line, left + 14, rowY, color, false);
            }
            RadarGuiTheme.drawScrollbar(g, left + listW, ly + 16, vaultH - 8,
                    listScroll, snap.vault.size(), visible);
        }

        int px = previewX();
        int pw = previewW();
        RadarGuiTheme.drawSectionLabel(g, font, "报价", px, ly, pw);
        RadarGuiTheme.drawInsetPanel(g, px, ly + 12, pw, Math.max(40, vaultH));
        int qy = ly + 22;
        if (selectedVault >= 0 && selectedVault < snap.vault.size()) {
            var v = snap.vault.get(selectedVault);
            int price = ShipYardConfig.insurePrice(v.blocks());
            g.drawString(font, "「" + trim(v.name(), 22) + "」", px + 8, qy, RadarGuiTheme.C_TEXT, false);
            qy += 14;
            g.drawString(font, v.blocks() + " 块  →  " + price + " 支票",
                    px + 8, qy, RadarGuiTheme.C_ACCENT, false);
            qy += 14;
            g.drawString(font, "背包支票 " + snap.invCheque,
                    px + 8, qy, snap.invCheque >= price ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_AMBER, false);
            qy += 16;
            if (!isOwnVault(v)) {
                g.drawString(font, "共享库不可投保", px + 8, qy, RadarGuiTheme.C_AMBER, false);
            } else if (v.listed()) {
                g.drawString(font, "请先下架再投保", px + 8, qy, RadarGuiTheme.C_AMBER, false);
            } else if (snap.hasInsurance) {
                g.drawString(font, "已有保单，等过期或理赔完", px + 8, qy, RadarGuiTheme.C_AMBER, false);
            } else if (snap.invCheque < price) {
                g.drawString(font, "支票不足", px + 8, qy, RadarGuiTheme.C_AMBER, false);
            } else {
                g.drawString(font, "点底栏「投保」冻结空仓快照", px + 8, qy, RadarGuiTheme.C_MUTED, false);
            }
        } else {
            g.drawString(font, "左侧点选保管船", px + 8, qy, RadarGuiTheme.C_MUTED, false);
        }
    }

    private void renderBlueprint(GuiGraphics g) {
        int by = top + BODY_Y;
        int listW = listColW();
        int listH = bodyH();
        int px = previewX();
        int pw = previewW();
        RadarGuiTheme.drawSectionLabel(g, font, "本地卷宗  radaraddon/blueprints/", left + 8, by, listW);
        RadarGuiTheme.drawBrassPlate(g, left + 8, by + 12, listW, listH);
        RadarGuiTheme.drawSweepScan(g, left + 8, by + 12, listW, listH, RadarGuiTheme.C_BRASS);
        int rowH = 24;
        int visible = Math.max(1, (listH - 8) / rowH);
        listScroll = Mth.clamp(listScroll, 0, Math.max(0, localBps.size() - visible));
        if (localBps.isEmpty()) {
            g.drawCenteredString(font, "空卷宗 · 先在「我的船」导出",
                    left + 8 + listW / 2, by + 12 + listH / 2, RadarGuiTheme.C_MUTED);
        } else {
            for (int i = 0; i < visible; i++) {
                int idx = listScroll + i;
                if (idx >= localBps.size()) break;
                var e = localBps.get(idx);
                int rowY = by + 18 + i * rowH;
                boolean sel = idx == selectedLocal;
                RadarGuiTheme.drawTechNode(g, font, left + 12, rowY - 1, listW - 12, rowH - 2,
                        sel, false, false, false);
                g.drawString(font, trim(e.name, 16), left + 18, rowY + 2,
                        sel ? RadarGuiTheme.C_BRASS_HI : RadarGuiTheme.C_TEXT, false);
                g.drawString(font, (e.size / 1024) + "KB  " + formatTime(e.mtime),
                        left + 18, rowY + 12, RadarGuiTheme.C_MUTED, false);
            }
        }

        RadarGuiTheme.drawSectionLabel(g, font, "审查台 / 港口报价", px, by, pw);
        RadarGuiTheme.drawBrassPlate(g, px, by + 12, pw, listH);
        RadarGuiTheme.drawSweepScan(g, px, by + 12, pw, listH, RadarGuiTheme.C_ACCENT);
        int ty = by + 22;
        var bound = selectedBoundMeta();
        g.drawString(font, "EXPORT  绑定船 → 本地 .radarship（不删船）",
                px + 10, ty, RadarGuiTheme.C_BRASS, false);
        ty += 14;
        if (bound == null) {
            g.drawString(font, "尚未在「我的船」点选绑定槽", px + 10, ty, RadarGuiTheme.C_AMBER, false);
        } else {
            g.drawString(font, "将导出 「" + trim(bound.name(), 18) + "」 #" + bound.shipId(),
                    px + 10, ty, RadarGuiTheme.C_TEXT, false);
        }
        ty += 16;
        g.drawString(font, "进服后点底栏「现场审查」，对准要上传的 VS 船体。",
                px + 10, ty, RadarGuiTheme.C_MUTED, false);
        ty += 13;
        g.drawString(font, "船体高亮后按住 X 或 Alt 出鼠标，点 HUD「审查」。也可选左侧卷宗上传。",
                px + 10, ty, RadarGuiTheme.C_MUTED, false);
        ty += 18;
        if (lastImport == null) {
            g.drawString(font, "AWAITING SCAN", px + 10, ty, RadarGuiTheme.C_MUTED, false);
        } else if (lastImport.passed) {
            RadarGuiTheme.drawStamp(g, font, px + pw - 48, by + 36, "PASS", RadarGuiTheme.C_GREEN, 0);
            RadarGuiTheme.drawResourceCard(g, font, px + 10, ty, pw - 20, 44,
                    "港口造价（券，不是块数）· 锁定 10 分钟", lastImport.price + " 券",
                    RadarGuiTheme.C_BRASS, 1f, RadarGuiTheme.C_AMBER);
            ty += 50;
            g.drawString(font, "船体 「" + trim(lastImport.name, 16) + "」  " + lastImport.blocks + " 块",
                    px + 12, ty, RadarGuiTheme.C_GREEN, false);
            ty += 14;
            int sug = DesignBureauOps.suggestedListPrice(lastImport.price);
            g.drawString(font, "设计局默认标价 " + sug + " 券 = 港口 " + lastImport.price
                            + " + 分成 " + DesignBureauOps.royaltyShare(lastImport.price),
                    px + 12, ty, RadarGuiTheme.C_BRASS, false);
            ty += 14;
            int have = snap == null ? 0 : snap.invCheque;
            g.drawString(font, "背包 " + have + " 券 · 1捆=9张",
                    px + 12, ty, have >= lastImport.price ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_AMBER, false);
            ty += 16;
            g.drawString(font, "提交设计局时标价留空即按上面默认；已上架的 100 券需下架后重提",
                    px + 12, ty, RadarGuiTheme.C_MUTED, false);
        } else {
            RadarGuiTheme.drawStamp(g, font, px + pw - 48, by + 36, "FAIL", RadarGuiTheme.C_WARN, 0);
            g.drawString(font, "拒收 「" + trim(lastImport.name, 16) + "」",
                    px + 10, ty, RadarGuiTheme.C_WARN, false);
            ty += 14;
            for (String r : lastImport.reasons) {
                if (ty > by + listH) break;
                String full = "· " + r;
                int maxW = pw - 20;
                while (!full.isEmpty() && ty <= by + listH) {
                    String piece = font.plainSubstrByWidth(full, maxW);
                    if (piece == null || piece.isEmpty()) {
                        g.drawString(font, full, px + 10, ty, RadarGuiTheme.C_AMBER, false);
                        ty += 13;
                        break;
                    }
                    g.drawString(font, piece, px + 10, ty, RadarGuiTheme.C_AMBER, false);
                    ty += 13;
                    if (piece.length() >= full.length()) break;
                    full = full.substring(piece.length());
                }
            }
        }
    }

    private void pickDefaultBureau() {
        if (snap == null || snap.bureaus.isEmpty()) return;
        if (selectedBureau >= 0 && selectedBureau < snap.bureaus.size()) return;
        for (int i = 0; i < snap.bureaus.size(); i++) {
            if (snap.bureaus.get(i).mine()) {
                selectedBureau = i;
                return;
            }
        }
        selectedBureau = 0;
    }

    private ShipYardSnapshot.BureauMeta selectedBureauMeta() {
        if (snap == null || selectedBureau < 0 || selectedBureau >= snap.bureaus.size()) return null;
        return snap.bureaus.get(selectedBureau);
    }

    private ShipYardSnapshot.CatalogMeta selectedCatalogMeta() {
        if (snap == null || selectedCatalog < 0 || selectedCatalog >= snap.catalog.size()) return null;
        return snap.catalog.get(selectedCatalog);
    }

    private int suggestedBureauPrice() {
        if (lastImport != null && lastImport.passed && lastImport.price > 0) {
            return DesignBureauOps.suggestedListPrice(lastImport.price);
        }
        return 0;
    }

    private void fillBureauBoxes() {
        var b = selectedBureauMeta();
        if (b != null && b.mine()) {
            if (bureauNameBox != null && !bureauNameBox.isFocused()) bureauNameBox.setValue(b.name());
            if (bureauTagBox != null && !bureauTagBox.isFocused()) bureauTagBox.setValue(b.tagline());
            if (bureauIntroBox != null && !bureauIntroBox.isFocused()) bureauIntroBox.setValue(b.intro());
        }
        var c = selectedCatalogMeta();
        if (lastImport != null && lastImport.passed) {
            if (bureauShipBox != null && !bureauShipBox.isFocused()
                    && (c == null || bureauShipBox.getValue().isBlank() || bureauShipBox.getValue().equals(c.name()))) {
                if (c == null) bureauShipBox.setValue(lastImport.name == null ? "" : lastImport.name);
            }
        }
        if (c != null) {
            if (bureauShipBox != null && !bureauShipBox.isFocused()
                    && (lastImport == null || !lastImport.passed)) {
                bureauShipBox.setValue(c.name());
            }
            if (bureauCdBox != null && !bureauCdBox.isFocused()) {
                bureauCdBox.setValue(c.instant() ? "0" : Long.toString(Math.max(1, c.cdMs() / 1000)));
            }
            if (bureauNotesBox != null && !bureauNotesBox.isFocused()) {
                bureauNotesBox.setValue(c.manual() == null ? "" : c.manual());
            }
        }
        if (bureauPriceBox != null && !bureauPriceBox.isFocused()) {
            int sug = suggestedBureauPrice();
            bureauPriceBox.setHint(Component.literal(sug > 0 ? ("空=" + sug + "券") : "空=港口+10%"));
            String cur = bureauPriceBox.getValue() == null ? "" : bureauPriceBox.getValue().trim();
            if (cur.equals("100")) bureauPriceBox.setValue("");
        }
    }

    private void sendBureau(DesignBureauPacket.Op op, UUID bureau, UUID catalog, UUID extra,
                            String name, String tag, String intro, int price, int cd, int sort, boolean flag) {
        RadarAddonNetwork.INSTANCE.sendToServer(
                new DesignBureauPacket(op, bureau, catalog, extra, name, tag, intro, price, cd, sort, flag));
    }

    private int parseBoxInt(EditBox box, int fallback) {
        if (box == null) return fallback;
        try {
            return Integer.parseInt(box.getValue().trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private void addShipYardBureauHit(int x, int y, int w, int h, String kind, int idx, UUID id) {
        bureauHits.add(new ShipYardBureauHit(x, y, w, h, kind, idx, id));
    }

    private void renderBureau(GuiGraphics g, int mx, int my) {
        bureauHits.clear();
        int by = top + BODY_Y;
        int h = bodyH();
        int leftW = 128;
        int rightW = Math.min(252, Math.max(214, W * 32 / 100));
        int midX = left + 8 + leftW + 6;
        int midW = W - 16 - leftW - rightW - 12;
        int rightX = left + W - 8 - rightW;
        bureauMidX = midX;
        bureauMidY = by + 12;
        bureauMidW = midW;
        bureauMidH = h;

        RadarGuiTheme.drawSectionLabel(g, font, "设计局", left + 8, by, leftW);
        RadarGuiTheme.drawBrassPlate(g, left + 8, by + 12, leftW, h);
        int rowH = 26;
        int vis = Math.max(1, (h - 10) / rowH);
        listScroll = Mth.clamp(listScroll, 0, Math.max(0, snap.bureaus.size() - vis));
        if (snap.bureaus.isEmpty()) {
            g.drawCenteredString(font, "尚无设计局", left + 8 + leftW / 2, by + 12 + h / 2, RadarGuiTheme.C_MUTED);
        }
        for (int i = 0; i < vis; i++) {
            int idx = listScroll + i;
            if (idx >= snap.bureaus.size()) break;
            var b = snap.bureaus.get(idx);
            int rowY = by + 16 + i * rowH;
            boolean sel = idx == selectedBureau;
            g.fill(left + 12, rowY, left + leftW - 4, rowY + rowH - 3, sel ? 0xE0282418 : 0xC0101418);
            RadarGuiTheme.drawBorder(g, left + 12, rowY, leftW - 16, rowH - 3,
                    sel ? RadarGuiTheme.C_BRASS_HI : 0x664A5A48);
            if (sel) g.fill(left + 12, rowY, left + 15, rowY + rowH - 3, RadarGuiTheme.C_BRASS);
            int textW = leftW - 28;
            g.drawString(font, fit(b.name(), textW), left + 18, rowY + 2,
                    sel ? RadarGuiTheme.C_BRASS_HI : RadarGuiTheme.C_TEXT, false);
            g.drawString(font, fit((b.mine() ? "本局 · " : "") + b.owner() + " · " + b.shipCount() + "型", textW),
                    left + 18, rowY + 12, RadarGuiTheme.C_MUTED, false);
            addShipYardBureauHit(left + 12, rowY, leftW - 16, rowH - 3, "BUREAU", idx, b.id());
        }

        boolean hasOwn = false;
        for (var b : snap.bureaus) if (b.mine()) hasOwn = true;
        RadarGuiTheme.drawSectionLabel(g, font, "舰型目录", midX, by, midW);
        RadarGuiTheme.drawBrassPlate(g, midX, by + 12, midW, h);
        if (!hasOwn && selectedBureau < 0) {
            g.drawCenteredString(font, "底栏填写局名 / 简介 / 介绍",
                    midX + midW / 2, by + 12 + h / 2 - 10, RadarGuiTheme.C_BRASS);
            drawBureauBtn(g, mx, my, midX + midW / 2 - 40, by + 12 + h / 2 + 6, 80, 18, "创立设计局", "CREATE", null);
        } else if (snap.catalog.isEmpty()) {
            g.drawCenteredString(font, selectedBureauMeta() != null && selectedBureauMeta().mine()
                            ? "审查通过后，底栏留空标价即按「港口+10%」提交" : "该局尚无公开舰型",
                    midX + midW / 2, by + 12 + h / 2, RadarGuiTheme.C_MUTED);
        } else {
            int entryH = 50;
            int visRows = Math.max(1, (h - 20) / entryH);
            catalogScroll = Mth.clamp(catalogScroll, 0, Math.max(0, snap.catalog.size() - visRows));
            long now = System.currentTimeMillis();
            int hoverIdx = -1;
            for (int visI = 0; visI < visRows; visI++) {
                int i = catalogScroll + visI;
                if (i >= snap.catalog.size()) break;
                var c = snap.catalog.get(i);
                int ny = by + 18 + visI * entryH;
                int nx = midX + 8;
                int nw = midW - 16;
                boolean sel = i == selectedCatalog;
                boolean building = c.readyAtMs() > now;
                g.fill(nx, ny, nx + nw, ny + entryH - 4, sel ? 0xE0242818 : 0xC00C1210);
                RadarGuiTheme.drawBorder(g, nx, ny, nw, entryH - 4,
                        sel ? RadarGuiTheme.C_BRASS_HI : 0x553A4A38);
                if (sel) g.fill(nx, ny, nx + 3, ny + entryH - 4, RadarGuiTheme.C_BRASS);
                var icon = catalogPack(c, false);
                BlueprintSchematicPainter.paintMiniIcon(g, nx + 6, ny + 4, 64, entryH - 12, icon.side());
                int tx = nx + 76;
                int nameC = c.locked() ? RadarGuiTheme.C_MUTED : RadarGuiTheme.C_BRASS_HI;
                g.drawString(font, fit(c.name(), nw - 110), tx, ny + 5, nameC, false);
                g.drawString(font, c.blocks() + " 块", tx, ny + 16, RadarGuiTheme.C_TEXT, false);
                g.drawString(font, c.price() + " 券", tx + 52, ny + 16, RadarGuiTheme.C_BRASS, false);
                String kind = c.instant() ? "现货即时" : ("蓝图 " + (c.cdMs() / 1000) + "s");
                g.drawString(font, kind, tx, ny + 27, RadarGuiTheme.C_MUTED, false);
                if (c.locked()) RadarGuiTheme.drawLockGlyph(g, nx + nw - 12, ny + 12, RadarGuiTheme.C_AMBER);
                else if (c.owned()) g.drawString(font, "已解锁", nx + nw - 40, ny + 6, RadarGuiTheme.C_GREEN, false);
                if (building) {
                    float p = 1f - (float) Math.max(0, c.readyAtMs() - now) / Math.max(1f, c.cdMs());
                    RadarGuiTheme.drawProgressBar(g, tx, ny + entryH - 10, nw - 90, 3, RadarGuiTheme.C_AMBER, p);
                }
                addShipYardBureauHit(nx, ny, nw, entryH - 4, "CATALOG", i, c.id());
                if (mx >= nx && mx < nx + nw && my >= ny && my < ny + entryH - 4) hoverIdx = i;
            }
            if (hoverIdx >= 0 && hoverIdx < snap.catalog.size()) {
                var c = snap.catalog.get(hoverIdx);
                int roy = DesignBureauOps.royaltyShare(c.price());
                String man = c.manual() == null || c.manual().isBlank() ? "（未写批注）" : fit(c.manual(), 36);
                RadarGuiTheme.drawHoiTooltip(g, font, mx, my, this.width, this.height, c.name(), new String[] {
                        "船体 " + c.blocks() + " 块（体积，不是造价）",
                        "买家实付 " + c.price() + " 券（标价）",
                        "设计分成 10% = " + roy + " 券，其余作船坞消耗",
                        man,
                        c.locked() ? "锁定 · 先买前置" : (c.owned() ? "已解锁 · 可再造" : "点选右侧卷宗"),
                        "再点一次打开图纸 / 3D"
                });
            }
        }

        RadarGuiTheme.drawSectionLabel(g, font, "舰船卷宗", rightX, by, rightW);
        RadarGuiTheme.drawBrassPlate(g, rightX, by + 12, rightW, h);
        var bsel = selectedBureauMeta();
        var csel = selectedCatalogMeta();
        int ty = by + 18;
        int rw = rightW - 16;
        if (bsel != null) {
            g.drawString(font, fit(bsel.name(), rw), rightX + 8, ty, RadarGuiTheme.C_BRASS_HI, false);
            ty += 11;
            if (bsel.tagline() != null && !bsel.tagline().isBlank()) {
                g.drawString(font, fit(bsel.tagline(), rw), rightX + 8, ty, RadarGuiTheme.C_MUTED, false);
                ty += 11;
            }
        }
        if (csel != null) {
            loadPreviewState(csel.id());
            var p = catalogPack(csel, true);
            int pvH = Math.min(88, Math.max(64, h / 3));
            paintPreviewPair(g, rightX + 6, ty, rightW - 12, pvH,
                    p.top(), p.side(), p.front(), p.back(),
                    p.topElev(), p.sideElev(), p.topLayer(), p.sideLayer(),
                    csel.blocks(), csel.sizeX(), csel.sizeY(), csel.sizeZ(), csel.analysis());
            ty += pvH + 6;
            int cellW = (rightW - 20) / 2;
            int cellH = 24;
            drawBureauStat(g, rightX + 8, ty, cellW, cellH, "船体", csel.blocks() + " 块", RadarGuiTheme.C_TEXT);
            drawBureauStat(g, rightX + 12 + cellW, ty, cellW, cellH, "标价", csel.price() + " 券", RadarGuiTheme.C_BRASS_HI);
            ty += cellH + 3;
            int roy = DesignBureauOps.royaltyShare(csel.price());
            drawBureauStat(g, rightX + 8, ty, cellW, cellH, "设计分成 10%", roy + " 券", RadarGuiTheme.C_BRASS);
            String cdLab = csel.instant() ? "即时" : ((csel.cdMs() / 1000) + " 秒");
            drawBureauStat(g, rightX + 12 + cellW, ty, cellW, cellH, csel.instant() ? "现货" : "建造工期", cdLab, RadarGuiTheme.C_TEXT);
            ty += cellH + 4;
            g.drawString(font, "背包 " + snap.invCheque + " 券", rightX + 8, ty,
                    snap.invCheque >= csel.price() ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_AMBER, false);
            ty += 12;
            String man = csel.manual() == null ? "" : csel.manual();
            if (!man.isEmpty()) {
                var nlines = font.split(Component.literal(man), rw);
                int cap = Math.max(1, (by + h - ty - 78) / 10);
                for (int i = 0; i < nlines.size() && i < cap; i++) {
                    g.drawString(font, nlines.get(i), rightX + 8, ty, RadarGuiTheme.C_TEXT, false);
                    ty += 10;
                }
            }
            if (csel.freeUnlock()) g.drawString(font, "无需前置 · 可直接下单", rightX + 8, ty, RadarGuiTheme.C_GREEN, false);
            else if (csel.locked()) g.drawString(font, "锁定 · 先买前置舰", rightX + 8, ty, RadarGuiTheme.C_AMBER, false);
            else if (csel.owned()) g.drawString(font, "已列入序列 · 可再造", rightX + 8, ty, RadarGuiTheme.C_GREEN, false);
            ty += 14;
            long now = System.currentTimeMillis();
            UUID claimOrder = orderIdFor(csel.id());
            int btnW = rightW - 16;
            if (claimOrder != null && csel.readyAtMs() > now) {
                long leftSec = Math.max(1, (csel.readyAtMs() - now) / 1000);
                RadarGuiTheme.drawProgressBar(g, rightX + 8, ty, btnW, 6, RadarGuiTheme.C_AMBER,
                        1f - (float) (csel.readyAtMs() - now) / Math.max(1f, csel.cdMs()));
                ty += 10;
                g.drawString(font, "船坞建造中  剩余 " + leftSec + "s", rightX + 8, ty, RadarGuiTheme.C_AMBER, false);
                ty += 14;
            } else if (claimOrder != null && csel.readyAtMs() > 0 && csel.readyAtMs() <= now) {
                drawBureauBtn(g, mx, my, rightX + 8, ty, btnW, 18, "提船出库", "CLAIM", claimOrder);
                ty += 22;
            } else if (!csel.locked()) {
                String lab = csel.owned()
                        ? (csel.instant() ? "再造现货" : "再下单")
                        : (csel.instant() ? "购买现货" : "下单建造");
                drawBureauBtn(g, mx, my, rightX + 8, ty, btnW, 18, lab + "  " + csel.price() + "券", "BUY", csel.id());
                ty += 22;
            }
            drawBureauBtn(g, mx, my, rightX + 8, ty, btnW, 18, "打开图纸 / 3D", "DOSSIER", csel.id());
            ty += 22;
            if (bsel != null && bsel.mine()) {
                int hw = (btnW - 4) / 2;
                drawBureauBtn(g, mx, my, rightX + 8, ty, hw, 14, csel.freeUnlock() ? "需前置" : "可直购", "FREE", csel.id());
                drawBureauBtn(g, mx, my, rightX + 12 + hw, ty, hw, 14,
                        prereqPick != null ? "点前置…" : "设前置", "PREREQ", csel.id());
                ty += 16;
                int tw = (btnW - 8) / 3;
                drawBureauBtn(g, mx, my, rightX + 8, ty, tw, 14, "下架", "UNLIST", csel.id());
                drawBureauBtn(g, mx, my, rightX + 12 + tw, ty, tw, 14, "上移", "SORT_UP", csel.id());
                drawBureauBtn(g, mx, my, rightX + 16 + tw * 2, ty, tw, 14, "下移", "SORT_DOWN", csel.id());
                ty += 16;
                drawBureauBtn(g, mx, my, rightX + 8, ty, btnW, 14, "保存批注", "SAVE_NOTES", csel.id());
            }
        } else {
            g.drawCenteredString(font, "点选左侧目录中的舰型", rightX + rightW / 2, by + 12 + h / 2, RadarGuiTheme.C_MUTED);
        }

        int toolY = bureauToolY();
        RadarGuiTheme.drawBrassPlate(g, left + 8, toolY - 2, W - 16, 20);
        if (!hasOwn) {
            drawBureauBtn(g, mx, my, left + 12, toolY, 88, 16, "创立设计局", "CREATE", null);
        } else if (bsel != null && bsel.mine()) {
            drawBureauBtn(g, mx, my, left + 12, toolY, 64, 16, "保存档案", "SAVE", bsel.id());
            drawBureauBtn(g, mx, my, left + 80, toolY, 72, 16, "提交保管", "SUBMIT_V", null);
            drawBureauBtn(g, mx, my, left + 156, toolY, 72, 16, "提交蓝图", "SUBMIT_Q", null);
        }
        if (!snap.orders.isEmpty()) {
            g.drawString(font, "建造中 " + snap.orders.size(), midX, by, RadarGuiTheme.C_AMBER, false);
        }
        if (prereqPick != null) {
            g.drawString(font, "再点一型船作为前置（再点自己取消）", midX + 8, by + 2, RadarGuiTheme.C_AMBER, false);
        }
    }

    private void drawBureauStat(GuiGraphics g, int x, int y, int w, int h, String label, String value, int valueColor) {
        g.fill(x, y, x + w, y + h, 0xCC0A1214);
        RadarGuiTheme.drawBorder(g, x, y, w, h, 0x553A4A38);
        g.drawString(font, label, x + 4, y + 2, RadarGuiTheme.C_MUTED, false);
        g.drawString(font, value, x + 4, y + 12, valueColor, false);
    }

    private void drawBureauBtn(GuiGraphics g, int mx, int my, int x, int y, int w, int h,
                               String label, String kind, UUID id) {
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, hover ? 0xFF1A2838 : 0xFF101820);
        RadarGuiTheme.drawBorder(g, x, y, w, h, hover ? RadarGuiTheme.C_BRASS_HI : RadarGuiTheme.C_BRASS);
        g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, RadarGuiTheme.C_BRASS_HI);
        addShipYardBureauHit(x, y, w, h, kind, -1, id);
    }

    private int indexOfCatalog(UUID id) {
        if (id == null || snap == null) return -1;
        for (int i = 0; i < snap.catalog.size(); i++) {
            if (id.equals(snap.catalog.get(i).id())) return i;
        }
        return -1;
    }

    private UUID orderIdFor(UUID catalogId) {
        if (catalogId == null || snap == null) return null;
        for (var o : snap.orders) {
            if (catalogId.equals(o.catalogId())) return o.id();
        }
        return null;
    }

    private ShipYardPreviewClient.Pack catalogPack(ShipYardSnapshot.CatalogMeta c, boolean load) {
        if (c == null) return emptyPack();
        if (load) {
            return ShipYardPreviewClient.resolve(c.id(), c.previewTop(), c.previewSide(), c.previewEnd(), c.previewBack(),
                    c.topElev(), c.sideElev(), c.topLayer(), c.sideLayer(), c.notes());
        }
        return ShipYardPreviewClient.peek(c.id(), c.previewTop(), c.previewSide(), c.previewEnd(), c.previewBack(),
                c.topElev(), c.sideElev(), c.topLayer(), c.sideLayer(), c.notes());
    }

    private boolean clickBureau(double mx, double my) {
        for (int i = bureauHits.size() - 1; i >= 0; i--) {
            ShipYardBureauHit h = bureauHits.get(i);
            if (mx < h.x || mx >= h.x + h.w || my < h.y || my >= h.y + h.h) continue;
            switch (h.kind) {
                case "BUREAU" -> {
                    selectedBureau = h.idx;
                    selectedCatalog = snap.catalog.isEmpty() ? -1 : 0;
                    prereqPick = null;
                    sendBureau(DesignBureauPacket.Op.OPEN, h.id, null, null, "", "", "", 0, 0, 0, false);
                    fillBureauBoxes();
                    updateActionButtons();
                }
                case "CATALOG" -> {
                    if (prereqPick != null) {
                        if (prereqPick.equals(h.id)) {
                            prereqPick = null;
                        } else {
                            sendBureau(DesignBureauPacket.Op.TOGGLE_PREREQ, viewedBureauId(),
                                    prereqPick, h.id, "", "", "", 0, 0, 0, false);
                            prereqPick = null;
                        }
                    } else {
                        boolean again = selectedCatalog == h.idx;
                        selectedCatalog = h.idx;
                        fillBureauBoxes();
                        if (again) openDossier(h.id);
                    }
                    updateActionButtons();
                }
                case "DOSSIER" -> openDossier(h.id);
                case "SAVE_NOTES" -> sendBureau(DesignBureauPacket.Op.SET_NOTES, viewedBureauId(), h.id, null,
                        "", "", boxVal(bureauNotesBox), 0, 0, 0, false);
                case "CREATE" -> sendBureau(DesignBureauPacket.Op.CREATE, null, null, null,
                        boxVal(bureauNameBox), boxVal(bureauTagBox), boxVal(bureauIntroBox), 0, 0, 0, false);
                case "SAVE" -> sendBureau(DesignBureauPacket.Op.UPDATE, h.id, null, null,
                        boxVal(bureauNameBox), boxVal(bureauTagBox), boxVal(bureauIntroBox), 0, 0, 0, false);
                case "SUBMIT_V" -> {
                    UUID vaultId = selectedVault >= 0 && selectedVault < snap.vault.size()
                            ? snap.vault.get(selectedVault).id() : new UUID(0, 0);
                    int cd = parseBoxInt(bureauCdBox, 0);
                    sendBureau(DesignBureauPacket.Op.SUBMIT_VAULT, viewedBureauId(), null, vaultId,
                            boxVal(bureauShipBox), "", "", parseBoxInt(bureauPriceBox, 0),
                            cd, 0, cd <= 0);
                }
                case "SUBMIT_Q" -> sendBureau(DesignBureauPacket.Op.SUBMIT_QUOTE, viewedBureauId(), null, null,
                        boxVal(bureauShipBox), "", "", parseBoxInt(bureauPriceBox, 0),
                        parseBoxInt(bureauCdBox, 0), 0, false);
                case "BUY" -> sendBureau(DesignBureauPacket.Op.BUY, viewedBureauId(), h.id, null,
                        "", "", "", 0, 0, 0, false);
                case "CLAIM" -> sendBureau(DesignBureauPacket.Op.CLAIM, viewedBureauId(), null, h.id,
                        "", "", "", 0, 0, 0, false);
                case "UNLIST" -> sendBureau(DesignBureauPacket.Op.UNLIST, viewedBureauId(), h.id, null,
                        "", "", "", 0, 0, 0, false);
                case "FREE" -> sendBureau(DesignBureauPacket.Op.TOGGLE_FREE, viewedBureauId(), h.id, null,
                        "", "", "", 0, 0, 0, false);
                case "PREREQ" -> prereqPick = h.id;
                case "SORT_UP" -> {
                    var c = selectedCatalogMeta();
                    sendBureau(DesignBureauPacket.Op.SET_SORT, viewedBureauId(), h.id, null,
                            "", "", "", 0, 0, c == null ? 0 : Math.max(0, c.sortOrder() - 1), false);
                }
                case "SORT_DOWN" -> {
                    var c = selectedCatalogMeta();
                    sendBureau(DesignBureauPacket.Op.SET_SORT, viewedBureauId(), h.id, null,
                            "", "", "", 0, 0, c == null ? 0 : c.sortOrder() + 1, false);
                }
                default -> {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    private UUID viewedBureauId() {
        if (snap != null && snap.viewedBureauId != null) return snap.viewedBureauId;
        var b = selectedBureauMeta();
        return b == null ? new UUID(0, 0) : b.id();
    }

    private static String boxVal(EditBox box) {
        return box == null ? "" : box.getValue();
    }

    private void renderAudit(GuiGraphics g) {
        int by = top + BODY_Y;
        int listH = bodyH() + 20;
        RadarGuiTheme.drawSectionLabel(g, font, "操作审计（仅自己可见 · 保留约14天）", left + 8, by, W - 16);
        RadarGuiTheme.drawInsetPanel(g, left + 8, by + 12, W - 16, listH);
        int rowH = 14;
        int visible = Math.max(1, (listH - 10) / rowH);
        listScroll = Mth.clamp(listScroll, 0, Math.max(0, snap.audit.size() - visible));
        if (snap.audit.isEmpty()) {
            g.drawCenteredString(font, "暂无记录", left + W / 2, by + 12 + listH / 2, RadarGuiTheme.C_MUTED);
            return;
        }
        int y = by + 18;
        for (int i = 0; i < visible; i++) {
            int idx = listScroll + i;
            if (idx >= snap.audit.size()) break;
            var e = snap.audit.get(idx);
            int rowY = y + i * rowH;
            String line = formatTime(e.atMs) + "  " + e.action + "  " + trim(e.detail, 42)
                    + "  ·" + e.actorName;
            g.drawString(font, line, left + 14, rowY, RadarGuiTheme.C_TEXT, false);
        }
        RadarGuiTheme.drawScrollbar(g, left + W - 18, by + 16, listH - 8,
                listScroll, snap.audit.size(), visible);
    }

    private void renderVault(GuiGraphics g, int mx, int my) {
        int by = top + BODY_Y;
        int listW = listColW();
        int listH = bodyH();
        int px = previewX();
        int pw = previewW();
        int rowH = 20;
        int rowRight = left + 8 + listW - 6;
        int visible = Math.max(1, (listH - 8) / rowH);
        listScroll = Mth.clamp(listScroll, 0, Math.max(0, snap.vault.size() - visible));
        RadarGuiTheme.drawSectionLabel(g, font, "保管库", left + 8, by, listW);
        RadarGuiTheme.drawInsetPanel(g, left + 8, by + 12, listW, listH);
        int y = by + 18;
        if (snap.vault.isEmpty()) {
            g.drawCenteredString(font, "保管库为空", left + 8 + listW / 2, by + 12 + listH / 2, RadarGuiTheme.C_MUTED);
        }
        for (int i = 0; i < visible; i++) {
            int idx = listScroll + i;
            if (idx >= snap.vault.size()) break;
            var v = snap.vault.get(idx);
            int rowY = y + i * rowH;
            boolean sel = idx == selectedVault;
            boolean hover = mx >= left + 10 && mx <= rowRight && my >= rowY && my < rowY + rowH;
            if (sel) g.fill(left + 10, rowY - 1, rowRight, rowY + rowH - 1, 0x4400E5FF);
            else if (hover) g.fill(left + 10, rowY - 1, rowRight, rowY + rowH - 1, RadarGuiTheme.C_ROW_HOVER);
            RadarGuiTheme.drawRowAccent(g, left + 10, rowY - 1, rowH,
                    v.listed() ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_GREEN);
            var icon = vaultPack(v, false);
            BlueprintSchematicPainter.paintMiniIcon(g, left + 14, rowY, 16, 16, icon.top());
            String st = v.listed() ? "售" : "存";
            g.drawString(font, trim(v.name(), 10) + " " + v.blocks() + " [" + st + "]",
                    left + 34, rowY + 4, sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
        }
        RadarGuiTheme.drawScrollbar(g, rowRight, by + 16, listH - 8, listScroll, snap.vault.size(), visible);

        RadarGuiTheme.drawSectionLabel(g, font, "预览", px, by, pw);
        if (selectedVault >= 0 && selectedVault < snap.vault.size()) {
            var v = snap.vault.get(selectedVault);
            loadPreviewState(v.id());
            var p = vaultPack(v, true);
            paintPreviewPair(g, px, by + 12, pw, listH,
                    p.top(), p.side(), p.front(), p.back(),
                    p.topElev(), p.sideElev(), p.topLayer(), p.sideLayer(),
                    v.blocks(), v.sizeX(), v.sizeY(), v.sizeZ(), v.analysis());
        } else {
            clearPreviewPanel();
            RadarGuiTheme.drawInsetPanel(g, px, by + 12, pw, listH);
            g.drawCenteredString(font, "点左侧选中预览", px + pw / 2, by + 12 + listH / 2, RadarGuiTheme.C_MUTED);
        }
    }

    private void renderMarket(GuiGraphics g, int mx, int my) {
        int by = top + BODY_Y;
        int listW = listColW();
        int listH = bodyH();
        int px = previewX();
        int pw = previewW();
        int rowH = 22;
        int rowRight = left + 8 + listW - 6;
        int visible = Math.max(1, (listH - 8) / rowH);
        listScroll = Mth.clamp(listScroll, 0, Math.max(0, snap.market.size() - visible));
        long now = System.currentTimeMillis();
        RadarGuiTheme.drawSectionLabel(g, font, "市场 · Ctrl点对比", left + 8, by, listW);
        RadarGuiTheme.drawInsetPanel(g, left + 8, by + 12, listW, listH);
        int y = by + 18;
        if (snap.market.isEmpty()) {
            g.drawCenteredString(font, "暂无在售", left + 8 + listW / 2, by + 12 + listH / 2, RadarGuiTheme.C_MUTED);
        }
        for (int i = 0; i < visible; i++) {
            int idx = listScroll + i;
            if (idx >= snap.market.size()) break;
            var m = snap.market.get(idx);
            int rowY = y + i * rowH;
            boolean sel = idx == selectedMarket || idx == compareMarket;
            if (sel) g.fill(left + 10, rowY - 1, rowRight, rowY + rowH - 1, 0x4400E5FF);
            else if (mx >= left + 10 && mx <= rowRight && my >= rowY && my < rowY + rowH) {
                g.fill(left + 10, rowY - 1, rowRight, rowY + rowH - 1, RadarGuiTheme.C_ROW_HOVER);
            }
            var icon = marketPack(m, false);
            BlueprintSchematicPainter.paintMiniIcon(g, left + 12, rowY, 16, 16, icon.top());
            g.drawString(font, trim(m.title(), 10), left + 32, rowY + 1, RadarGuiTheme.C_TEXT, false);
            long leftH = Math.max(0, (m.expiresAt() - now) / 3600000L);
            g.drawString(font, m.price() + " · " + leftH + "h", left + 32, rowY + 11, RadarGuiTheme.C_AMBER, false);
        }
        RadarGuiTheme.drawScrollbar(g, rowRight, by + 16, listH - 8, listScroll, snap.market.size(), visible);

        RadarGuiTheme.drawSectionLabel(g, font, "详情", px, by, pw);
        g.drawString(font, "背包支票 " + snap.invCheque,
                px + Math.max(0, pw - font.width("背包支票 " + snap.invCheque)),
                by, RadarGuiTheme.C_AMBER, false);
        if (selectedMarket >= 0 && selectedMarket < snap.market.size()
                && compareMarket >= 0 && compareMarket < snap.market.size()
                && compareMarket != selectedMarket) {
            var a = snap.market.get(selectedMarket);
            var b = snap.market.get(compareMarket);
            var pa = marketPack(a, true);
            var pb = marketPack(b, true);
            clearPreviewPanel();
            RadarGuiTheme.drawInsetPanel(g, px, by + 12, pw, listH - 24);
            BlueprintSchematicPainter.paintCompare(g, font, px + 2, by + 14, pw - 4, listH - 28,
                    pa.top(), a.sizeX(), a.sizeZ(), a.title(),
                    pb.top(), b.sizeX(), b.sizeZ(), b.title());
            g.drawString(font, "同比例俯视对比", px + 4, by + listH - 6, RadarGuiTheme.C_MUTED, false);
        } else if (selectedMarket >= 0 && selectedMarket < snap.market.size()) {
            var m = snap.market.get(selectedMarket);
            int textH = 36;
            int previewH = listH - textH;
            loadPreviewState(m.storageId());
            var p = marketPack(m, true);
            paintPreviewPair(g, px, by + 12, pw, previewH,
                    p.top(), p.side(), p.front(), p.back(),
                    p.topElev(), p.sideElev(), p.topLayer(), p.sideLayer(),
                    m.blocks(), m.sizeX(), m.sizeY(), m.sizeZ(), m.analysis());
            int ty = by + 16 + previewH;
            g.drawString(font, trim(m.title(), 22), px + 4, ty, RadarGuiTheme.C_ACCENT, false);
            g.drawString(font, m.price() + "支票 · " + m.blocks() + "块 · " + trim(m.seller(), 8),
                    px + 4, ty + 11, RadarGuiTheme.C_AMBER, false);
            String ana = m.analysis() == null || m.analysis().isEmpty()
                    ? trim(m.desc(), 28)
                    : trim(BlueprintSchematicPainter.splitCompact(m.analysis()), 28);
            if (!ana.isEmpty()) {
                g.drawString(font, ana, px + 4, ty + 22, RadarGuiTheme.C_MUTED, false);
            }
        } else {
            clearPreviewPanel();
            RadarGuiTheme.drawInsetPanel(g, px, by + 12, pw, listH);
            g.drawCenteredString(font, "选中商品查看", px + pw / 2, by + 12 + listH / 2, RadarGuiTheme.C_MUTED);
        }
    }

    private void renderShare(GuiGraphics g, int mx, int my) {
        int by = top + BODY_Y;
        int panelH = actionY() - by - 18;
        int gap = 10;
        int halfW = (W - 16 - gap) / 2;
        int leftX = left + 8;
        int rightX = left + 8 + halfW + gap;
        RadarGuiTheme.drawSectionLabel(g, font, "我的共享组", leftX, by, halfW);
        RadarGuiTheme.drawInsetPanel(g, leftX, by + 12, halfW, panelH);
        g.drawString(font, "槽位 " + snap.slotCap + " · 主人 " + snap.playerName,
                leftX + 6, by + 18, RadarGuiTheme.C_GREEN, false);
        int y = by + 34;
        int leftRowRight = leftX + halfW - 4;
        if (snap.partners.isEmpty()) {
            g.drawString(font, "（尚未添加成员）", leftX + 6, y, RadarGuiTheme.C_MUTED, false);
        } else {
            for (int i = 0; i < snap.partners.size(); i++) {
                int rowY = y + i * 14;
                boolean sel = i == selectedPartner;
                if (sel) g.fill(leftX + 4, rowY - 1, leftRowRight, rowY + 13, 0x4400E5FF);
                else if (mx >= leftX + 4 && mx <= leftRowRight && my >= rowY && my < rowY + 14) {
                    g.fill(leftX + 4, rowY - 1, leftRowRight, rowY + 13, RadarGuiTheme.C_ROW_HOVER);
                }
                g.drawString(font, "· " + snap.partners.get(i), leftX + 8, rowY + 2,
                        sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
            }
        }

        RadarGuiTheme.drawSectionLabel(g, font, "我加入的 · 点选后退出", rightX, by, halfW);
        RadarGuiTheme.drawInsetPanel(g, rightX, by + 12, halfW, panelH);
        int jy = by + 20;
        int rightRowRight = rightX + halfW - 4;
        if (snap.joinedShares.isEmpty()) {
            g.drawCenteredString(font, "未加入别人的组", rightX + halfW / 2, by + 12 + panelH / 2, RadarGuiTheme.C_MUTED);
        } else {
            for (int i = 0; i < snap.joinedShares.size(); i++) {
                int rowY = jy + i * 14;
                boolean sel = i == selectedJoined;
                if (sel) g.fill(rightX + 4, rowY - 1, rightRowRight, rowY + 13, 0x44FFAA33);
                else if (mx >= rightX + 4 && mx <= rightRowRight && my >= rowY && my < rowY + 14) {
                    g.fill(rightX + 4, rowY - 1, rightRowRight, rowY + 13, RadarGuiTheme.C_ROW_HOVER);
                }
                g.drawString(font, "· " + snap.joinedShares.get(i) + " 的组", rightX + 8, rowY + 2,
                        sel ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_TEXT, false);
            }
        }
    }

    private void renderListPage(GuiGraphics g) {
        int by = top + BODY_Y;
        int listW = listColW();
        int listH = Math.max(80, bodyH() - 8);
        int px = previewX();
        int pw = previewW();
        int rowH = 20;
        int rowRight = left + 8 + listW - 6;
        int visible = Math.max(1, (listH - 8) / rowH);
        listScroll = Mth.clamp(listScroll, 0, Math.max(0, snap.vault.size() - visible));
        RadarGuiTheme.drawSectionLabel(g, font, "选自己的船上架", left + 8, by, listW);
        RadarGuiTheme.drawInsetPanel(g, left + 8, by + 12, listW, listH);
        int y = by + 18;
        if (snap.vault.isEmpty()) {
            g.drawCenteredString(font, "保管库为空，请先入库", left + 8 + listW / 2, by + 12 + listH / 2, RadarGuiTheme.C_MUTED);
        }
        for (int i = 0; i < visible; i++) {
            int idx = listScroll + i;
            if (idx >= snap.vault.size()) break;
            var v = snap.vault.get(idx);
            int rowY = y + i * rowH;
            boolean sel = idx == selectedVault;
            boolean own = isOwnVault(v);
            if (sel) g.fill(left + 10, rowY - 1, rowRight, rowY + rowH - 1, 0x4400E5FF);
            RadarGuiTheme.drawRowAccent(g, left + 10, rowY - 1, rowH,
                    v.listed() ? RadarGuiTheme.C_AMBER : (own ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_MUTED));
            var icon = vaultPack(v, false);
            BlueprintSchematicPainter.paintMiniIcon(g, left + 14, rowY, 16, 16, icon.top());
            String st = v.listed() ? "售" : (own ? "可上架" : "共享");
            g.drawString(font, trim(v.name(), 9) + " [" + st + "]",
                    left + 34, rowY + 4, sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
        }
        RadarGuiTheme.drawScrollbar(g, rowRight, by + 16, listH - 8, listScroll, snap.vault.size(), visible);

        RadarGuiTheme.drawSectionLabel(g, font, "预览", px, by, pw);
        if (selectedVault >= 0 && selectedVault < snap.vault.size()) {
            var v = snap.vault.get(selectedVault);
            fillListDraft(v);
            loadPreviewState(v.id());
            var p = vaultPack(v, true);
            paintPreviewPair(g, px, by + 12, pw, listH,
                    p.top(), p.side(), p.front(), p.back(),
                    p.topElev(), p.sideElev(), p.topLayer(), p.sideLayer(),
                    v.blocks(), v.sizeX(), v.sizeY(), v.sizeZ(), v.analysis());
            if (!isOwnVault(v)) {
                g.drawString(font, "共享库请让主人上架", px + 4, by + listH - 2, RadarGuiTheme.C_AMBER, false);
            } else if (v.listed()) {
                g.drawString(font, "已在售，请先到市场下架", px + 4, by + listH - 2, RadarGuiTheme.C_AMBER, false);
            }
        } else {
            clearPreviewPanel();
            listDraftFilled = false;
            RadarGuiTheme.drawInsetPanel(g, px, by + 12, pw, listH);
            g.drawCenteredString(font, "点左侧选中要上架的船", px + pw / 2, by + 12 + listH / 2, RadarGuiTheme.C_MUTED);
        }
    }

    private void fillListDraft(ShipYardSnapshot.VaultMeta v) {
        if (listDraftFilled || descBox == null || v == null) return;
        String draft = "";
        if (v.sizeX() > 0 && v.sizeY() > 0 && v.sizeZ() > 0) {
            draft = v.sizeX() + "×" + v.sizeY() + "×" + v.sizeZ();
        }
        if (v.blocks() > 0) {
            draft = draft.isEmpty() ? v.blocks() + "块" : draft + " " + v.blocks() + "块";
        }
        if (v.analysis() != null && !v.analysis().isEmpty()) {
            String compact = BlueprintSchematicPainter.splitCompact(v.analysis());
            draft = draft.isEmpty() ? compact : draft + " " + compact;
        }
        if (draft.length() > 120) draft = draft.substring(0, 117) + "…";
        String cur = descBox.getValue();
        if (cur == null || cur.isBlank() || (v.sizeX() > 0 && cur.startsWith(v.sizeX() + "×"))) {
            descBox.setValue(draft);
        }
        if (titleBox != null) {
            String t = titleBox.getValue();
            if (t == null || t.isBlank() || "待售船只".equals(t)) {
                if (v.name() != null && !v.name().isBlank()) {
                    titleBox.setValue(v.name().length() > 32 ? v.name().substring(0, 32) : v.name());
                }
            }
        }
        listDraftFilled = true;
    }

    private void renderUnclaimed(GuiGraphics g, int mx, int my) {
        int by = top + BODY_Y;
        int listW = listColW();
        int listH = bodyH();
        int px = previewX();
        int pw = previewW();
        int rowH = 20;
        int rowRight = left + 8 + listW - 6;
        int visible = Math.max(1, (listH - 8) / rowH);
        listScroll = Mth.clamp(listScroll, 0, Math.max(0, snap.unclaimed.size() - visible));
        RadarGuiTheme.drawSectionLabel(g, font, "无人认领 · 14天", left + 8, by, listW);
        RadarGuiTheme.drawInsetPanel(g, left + 8, by + 12, listW, listH);
        int y = by + 18;
        long now = System.currentTimeMillis();
        for (int i = 0; i < visible; i++) {
            int idx = listScroll + i;
            if (idx >= snap.unclaimed.size()) break;
            var u = snap.unclaimed.get(idx);
            int rowY = y + i * rowH;
            if (idx == selectedUnclaimed) g.fill(left + 10, rowY - 1, rowRight, rowY + rowH - 1, 0x44FF5555);
            var icon = unclaimedPack(u, false);
            BlueprintSchematicPainter.paintMiniIcon(g, left + 12, rowY, 16, 16, icon.top());
            long leftD = Math.max(0, (u.expiresAt() - now) / 86400000L);
            g.drawString(font, trim(u.name(), 9) + " " + u.blocks(),
                    left + 32, rowY + 1, RadarGuiTheme.C_TEXT, false);
            g.drawString(font, formatTime(u.reclaimedAt()) + " 剩" + leftD + "天",
                    left + 32, rowY + 11, RadarGuiTheme.C_MUTED, false);
        }
        RadarGuiTheme.drawScrollbar(g, rowRight, by + 16, listH - 8, listScroll, snap.unclaimed.size(), visible);
        RadarGuiTheme.drawSectionLabel(g, font, "预览", px, by, pw);
        if (selectedUnclaimed >= 0 && selectedUnclaimed < snap.unclaimed.size()) {
            var u = snap.unclaimed.get(selectedUnclaimed);
            loadPreviewState(u.id());
            var p = unclaimedPack(u, true);
            paintPreviewPair(g, px, by + 12, pw, listH,
                    p.top(), p.side(), p.front(), p.back(),
                    p.topElev(), p.sideElev(), p.topLayer(), p.sideLayer(),
                    u.blocks(), u.sizeX(), u.sizeY(), u.sizeZ(), u.analysis());
        } else {
            clearPreviewPanel();
            RadarGuiTheme.drawInsetPanel(g, px, by + 12, pw, listH);
            g.drawCenteredString(font, "选中预览", px + pw / 2, by + 12 + listH / 2, RadarGuiTheme.C_MUTED);
        }
    }

    private void loadPreviewState(UUID newId) {
        if (newId == null) {
            flushNotesIfDirty();
            previewSelectionId = null;
            previewState = new BlueprintSchematicPainter.ViewState();
            return;
        }
        if (!newId.equals(previewSelectionId)) {
            flushNotesIfDirty();
            previewSelectionId = newId;
            previewState = BlueprintSchematicPainter.stateFor(newId);
            listDraftFilled = false;
            applyNotesToState(true);
        } else {
            applyNotesToState(false);
        }
    }

    /** Vault/LIST can edit notes; market/unclaimed view-only. */
    private void applyNotesToState(boolean forceReload) {
        if (previewState == null) return;
        UUID id = currentStorageId();
        boolean editable = page == Page.VAULT || page == Page.LIST;
        previewState.notesEditable = editable;
        if (id == null) return;
        if (!forceReload && previewState.notesShipId != null && previewState.notesShipId.equals(id)
                && (previewState.notesDirty || previewState.notes != null)) {
            return;
        }
        previewState.notesShipId = id;
        previewState.notes = BlueprintSchematicNotes.fromCompressedBytes(currentNotesBytes());
        previewState.notesDirty = false;
        previewState.draft = null;
        if (forceReload) {
            previewState.notesOn = true;
            previewState.notesEditing = false;
        }
    }

    private UUID currentStorageId() {
        if (snap == null) return null;
        if ((page == Page.VAULT || page == Page.LIST) && selectedVault >= 0 && selectedVault < snap.vault.size()) {
            return snap.vault.get(selectedVault).id();
        }
        if (page == Page.BUREAU && selectedCatalog >= 0 && selectedCatalog < snap.catalog.size()) {
            return snap.catalog.get(selectedCatalog).id();
        }
        if (page == Page.MARKET && selectedMarket >= 0 && selectedMarket < snap.market.size()) {
            return snap.market.get(selectedMarket).storageId();
        }
        if (page == Page.UNCLAIMED && selectedUnclaimed >= 0 && selectedUnclaimed < snap.unclaimed.size()) {
            return snap.unclaimed.get(selectedUnclaimed).id();
        }
        return null;
    }

    private byte[] currentNotesBytes() {
        UUID id = currentStorageId();
        ShipYardPreviewData cached = ShipYardPreviewClient.get(id);
        if (cached != null && cached.notes != null && cached.notes.length > 0) return cached.notes;
        if (snap == null) return new byte[0];
        if ((page == Page.VAULT || page == Page.LIST) && selectedVault >= 0 && selectedVault < snap.vault.size()) {
            byte[] n = snap.vault.get(selectedVault).notes();
            return n == null ? new byte[0] : n;
        }
        if (page == Page.MARKET && selectedMarket >= 0 && selectedMarket < snap.market.size()) {
            byte[] n = snap.market.get(selectedMarket).notes();
            return n == null ? new byte[0] : n;
        }
        if (page == Page.UNCLAIMED && selectedUnclaimed >= 0 && selectedUnclaimed < snap.unclaimed.size()) {
            byte[] n = snap.unclaimed.get(selectedUnclaimed).notes();
            return n == null ? new byte[0] : n;
        }
        if (page == Page.BUREAU && selectedCatalog >= 0 && selectedCatalog < snap.catalog.size()) {
            byte[] n = snap.catalog.get(selectedCatalog).notes();
            return n == null ? new byte[0] : n;
        }
        return new byte[0];
    }

    private void flushNotesIfDirty() {
        if (previewState == null || !previewState.notesDirty || !previewState.notesEditable) return;
        UUID id = previewState.notesShipId != null ? previewState.notesShipId : currentStorageId();
        if (id == null) return;
        byte[] packed = previewState.notes == null ? new byte[0] : previewState.notes.toCompressedBytes();
        RadarAddonNetwork.INSTANCE.sendToServer(new ShipYardNotesPacket(id, packed));
        previewState.notesDirty = false;
        previewState.notesSaveFlash = 80;
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.literal("§a图纸笔记已保存"), true);
        }
    }

    private void setPreviewPanel(int x, int y, int w, int h) {
        previewPanelX = x;
        previewPanelY = y;
        previewPanelW = w;
        previewPanelH = h;
        previewPanelHit = true;
    }

    private void clearPreviewPanel() {
        previewPanelHit = false;
        previewDragging = false;
    }

    private void paintPreviewPair(GuiGraphics g, int px, int py, int pw, int ph,
                                    byte[] top, byte[] side, byte[] front, byte[] back,
                                    byte[] topElev, byte[] sideElev, byte[] topLayer, byte[] sideLayer,
                                    int blocks, int sx, int sy, int sz, String analysis) {
        setPreviewPanel(px, py, pw, ph);
        BlueprintSchematicPainter.paintPair(g, font, px, py, pw, ph, top, side, front, back,
                topElev, sideElev, topLayer, sideLayer, previewState,
                new BlueprintSchematicPainter.PreviewInfo(blocks, sx, sy, sz, analysis));
    }

    private void paintExpandedOverlay(GuiGraphics g) {
        ShipYardPreviewSel sel = currentShipYardPreviewSel();
        if (sel == null) return;
        applyNotesToState(false);
        BlueprintSchematicPainter.paintExpanded(g, font, this.width, this.height,
                sel.top, sel.side, sel.front, sel.back,
                sel.topElev, sel.sideElev, sel.topLayer, sel.sideLayer,
                previewState,
                new BlueprintSchematicPainter.PreviewInfo(sel.blocks, sel.sx, sel.sy, sel.sz, sel.analysis));
        if (page == Page.BUREAU) {
            var c = selectedCatalogMeta();
            if (c != null) {
                int y = this.height - 40;
                g.fill(14, y, this.width - 14, this.height - 12, 0xCC10140E);
                String line = c.name() + "  ·  " + c.blocks() + "块  ·  造价 " + c.price()
                        + "券  ·  分成 " + DesignBureauOps.royaltyShare(c.price()) + "券";
                g.drawString(font, line, 20, y + 4, RadarGuiTheme.C_BRASS_HI, false);
                String man = c.manual() == null || c.manual().isBlank() ? "点右上角 3D 看立体  ·  右键关闭卷宗"
                        : fit(c.manual(), 80);
                g.drawString(font, man, 20, y + 16, RadarGuiTheme.C_TEXT, false);
            }
        }
    }

    private void openDossier(UUID catalogId) {
        if (catalogId == null) return;
        int idx = indexOfCatalog(catalogId);
        if (idx >= 0) selectedCatalog = idx;
        fillBureauBoxes();
        loadPreviewState(catalogId);
        if (previewState != null) previewState.expanded = true;
    }


    private ShipYardPreviewSel currentShipYardPreviewSel() {
        if (snap == null) return null;
        if (page == Page.VAULT || page == Page.LIST) {
            if (selectedVault < 0 || selectedVault >= snap.vault.size()) return null;
            var v = snap.vault.get(selectedVault);
            var p = vaultPack(v, true);
            return new ShipYardPreviewSel(p.top(), p.side(), p.front(), p.back(),
                    p.topElev(), p.sideElev(), p.topLayer(), p.sideLayer(),
                    v.blocks(), v.sizeX(), v.sizeY(), v.sizeZ(), v.analysis());
        }
        if (page == Page.MARKET) {
            if (selectedMarket < 0 || selectedMarket >= snap.market.size()) return null;
            var m = snap.market.get(selectedMarket);
            var p = marketPack(m, true);
            return new ShipYardPreviewSel(p.top(), p.side(), p.front(), p.back(),
                    p.topElev(), p.sideElev(), p.topLayer(), p.sideLayer(),
                    m.blocks(), m.sizeX(), m.sizeY(), m.sizeZ(), m.analysis());
        }
        if (page == Page.UNCLAIMED) {
            if (selectedUnclaimed < 0 || selectedUnclaimed >= snap.unclaimed.size()) return null;
            var u = snap.unclaimed.get(selectedUnclaimed);
            var p = unclaimedPack(u, true);
            return new ShipYardPreviewSel(p.top(), p.side(), p.front(), p.back(),
                    p.topElev(), p.sideElev(), p.topLayer(), p.sideLayer(),
                    u.blocks(), u.sizeX(), u.sizeY(), u.sizeZ(), u.analysis());
        }
        if (page == Page.BUREAU) {
            if (selectedCatalog < 0 || selectedCatalog >= snap.catalog.size()) return null;
            var c = snap.catalog.get(selectedCatalog);
            var p = catalogPack(c, true);
            String extra = c.manual() == null || c.manual().isBlank() ? c.analysis()
                    : (c.analysis() == null || c.analysis().isBlank()
                    ? c.manual()
                    : c.analysis() + "\n---\n" + c.manual());
            return new ShipYardPreviewSel(p.top(), p.side(), p.front(), p.back(),
                    p.topElev(), p.sideElev(), p.topLayer(), p.sideLayer(),
                    c.blocks(), c.sizeX(), c.sizeY(), c.sizeZ(), extra);
        }
        return null;
    }

    private boolean handlePreviewClick(double mx, double my, int button) {
        if (previewState != null && previewState.expanded) {
            int margin = 14;
            int px = margin;
            int py = margin;
            int pw = this.width - margin * 2;
            if (button == 0 && BlueprintSchematicPainter.hitExpandButton(mx, my, px, py, pw)) {
                flushNotesIfDirty();
                hideNoteStampBox();
                previewState.expanded = false;
                return true;
            }
            if (button == 0 && BlueprintSchematicPainter.hitNotesToggle(mx, my, previewState)) {
                boolean wasOn = previewState.notesOn || previewState.notesEditing;
                BlueprintSchematicPainter.toggleNotes(previewState);
                if (wasOn) {
                    flushNotesIfDirty();
                    hideNoteStampBox();
                } else if (previewState.notesEditing && noteStampBox != null) {
                    noteStampBox.setValue(previewState.noteStamp == null ? "注意" : previewState.noteStamp);
                }
                return true;
            }
            if (button == 0 && BlueprintSchematicPainter.hitSectionToggle(mx, my, previewState)) {
                BlueprintSchematicPainter.toggleSection(previewState);
                hideNoteStampBox();
                return true;
            }
            if (button == 0 && BlueprintSchematicPainter.hitMesh3dToggle(mx, my, previewState)) {
                UUID id = currentStorageId();
                if (id != null) {
                    com.yourname.radaraddon.client.ShipYardMeshClient.requestOpen(id);
                }
                return true;
            }
            if (button == 0 && BlueprintSchematicPainter.hitSectionAxis(mx, my, previewState)) {
                return true;
            }
            if (button == 0 && BlueprintSchematicPainter.hitNotesUndo(mx, my, previewState)) {
                BlueprintSchematicPainter.undoNote(previewState);
                return true;
            }
            if (button == 0 && BlueprintSchematicPainter.hitNotesToolbar(mx, my, previewState)) {
                return true;
            }
            // 点改字框
            if (button == 0 && noteStampBox != null && noteStampBox.visible
                    && mx >= noteStampBox.getX() && mx < noteStampBox.getX() + noteStampBox.getWidth()
                    && my >= noteStampBox.getY() && my < noteStampBox.getY() + noteStampBox.getHeight()) {
                noteStampBox.setFocused(true);
                return true;
            }
            if (button == 0 && BlueprintSchematicPainter.hitLegendToggle(mx, my, this.width, this.height)) {
                BlueprintSchematicPainter.toggleFuncOverlay(previewState);
                return true;
            }
            if (button == 2) {
                BlueprintSchematicPainter.cycleLayer(previewState);
                return true;
            }
            if (previewState.notesEditing && previewState.notesEditable) {
                if (button == 1) {
                    BlueprintSchematicPainter.toggleNotes(previewState);
                    flushNotesIfDirty();
                    return true;
                }
                if (button == 0) {
                    int[] hit = BlueprintSchematicPainter.pickNotePixel(mx, my, previewState, BlueprintSchematicNotes.VIEW_TOP);
                    if (hit == null) {
                        hit = BlueprintSchematicPainter.pickNotePixel(mx, my, previewState, BlueprintSchematicNotes.VIEW_SIDE);
                    }
                    if (hit != null) {
                        BlueprintSchematicPainter.beginNoteStroke(previewState, hit[2], hit[0], hit[1]);
                        previewDragging = true;
                        previewDragLastX = mx;
                        previewDragLastY = my;
                        return true;
                    }
                    return true;
                }
                return true;
            }
            if (previewState.sectionMode && button == 0) {
                byte[] elev = currentTopElev();
                if (BlueprintSchematicPainter.pickSectionFromTopWithElev(mx, my, previewState, elev)) {
                    return true;
                }
                return true;
            }
            if (button == 0) {
                previewState.rotate = (previewState.rotate + 1) & 3;
                return true;
            }
            if (button == 1) {
                flushNotesIfDirty();
                hideNoteStampBox();
                previewState.expanded = false;
                return true;
            }
            return true; // consume all while expanded
        }
        if (!previewPanelHit) return false;
        if (mx < previewPanelX || mx >= previewPanelX + previewPanelW
                || my < previewPanelY || my >= previewPanelY + previewPanelH) {
            return false;
        }
        if (button == 0 && BlueprintSchematicPainter.hitExpandButton(mx, my, previewPanelX, previewPanelY, previewPanelW)) {
            applyNotesToState(false);
            previewState.expanded = true;
            return true;
        }
        if (button == 0 && BlueprintSchematicPainter.hitOverlayChip(mx, my,
                previewPanelX, previewPanelY, previewPanelW, previewState)) {
            BlueprintSchematicPainter.toggleFuncOverlay(previewState);
            return true;
        }
        if (button == 2) {
            BlueprintSchematicPainter.cycleLayer(previewState);
            return true;
        }
        if (button == 1) {
            previewState.enlarge = (previewState.enlarge + 1) % 3;
            return true;
        }
        if (button == 0) {
            // Try elev pick on top half (or full when enlarge==1)
            int gap = 4;
            int topH = previewState.enlarge == 1 ? previewPanelH
                    : previewState.enlarge == 2 ? 0
                    : (previewPanelH - gap) / 2;
            byte[] topRgb = currentTopRgb();
            byte[] topElev = currentTopElev();
            if (previewState.sectionMode && topH > 0) {
                if (BlueprintSchematicPainter.pickSectionFromTopWithElev(mx, my, previewState, topElev)) {
                    return true;
                }
            }
            if (topH > 0 && topRgb != null) {
                int elev = BlueprintSchematicPainter.pickTopElev(mx, my,
                        previewPanelX, previewPanelY, previewPanelW, topH,
                        topRgb, topElev, previewState.rotate, previewState);
                if (elev >= 0) {
                    previewState.highlightElev = elev;
                    previewDragging = true;
                    previewDragLastX = mx;
                    previewDragLastY = my;
                    return true;
                }
            }
            // empty area / miss → rotate（剖面模式下不旋转）
            if (previewState.sectionMode) return true;
            previewState.rotate = (previewState.rotate + 1) & 3;
            previewState.highlightElev = -1;
            return true;
        }
        return false;
    }

    private byte[] currentTopRgb() {
        ShipYardPreviewSel sel = currentShipYardPreviewSel();
        return sel == null ? null : sel.top;
    }

    private byte[] currentTopElev() {
        ShipYardPreviewSel sel = currentShipYardPreviewSel();
        return sel == null ? null : sel.topElev;
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    private String fit(String s, int maxPx) {
        if (s == null || s.isEmpty()) return "";
        if (maxPx <= 8) return "";
        if (font.width(s) <= maxPx) return s;
        String ell = "…";
        int budget = Math.max(8, maxPx - font.width(ell));
        return font.plainSubstrByWidth(s, budget) + ell;
    }

    private int vaultVisibleRows() {
        return Math.max(1, (bodyH() - 8) / 20);
    }

    private int insureVaultVisibleRows() {
        int ly = top + BODY_Y + 92;
        int vaultH = actionY() - ly - 24;
        return Math.max(1, (vaultH - 8) / 18);
    }

    private int marketVisibleRows() {
        return Math.max(1, (bodyH() - 8) / 22);
    }

    private int unclaimedVisibleRows() {
        return Math.max(1, (bodyH() - 8) / 20);
    }

    @Override
    public boolean charTyped(char code, int modifiers) {
        if (previewState != null && previewState.expanded
                && noteStampBox != null && noteStampBox.visible && noteStampBox.isFocused()) {
            return noteStampBox.charTyped(code, modifiers);
        }
        return super.charTyped(code, modifiers);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (snap == null) return super.mouseClicked(mx, my, button);
        if (previewState != null && previewState.expanded
                && noteStampBox != null && noteStampBox.visible
                && noteStampBox.mouseClicked(mx, my, button)) {
            return true;
        }
        if (handlePreviewClick(mx, my, button)) return true;
        int by = top + BODY_Y;
        if (page == Page.HOME) {
            int listW = listColW();
            int boundCap = ShipYardConfig.MAX_BOUND_SHIPS;
            int boundH = 34;
            int vaultH = 22;
            int boundBlock = 12 + boundCap * boundH + 4;
            for (int i = 0; i < boundCap; i++) {
                int rowY = by + 16 + i * boundH;
                if (mx >= left + 10 && mx <= left + 6 + listW && my >= rowY && my < rowY + boundH - 2) {
                    selectedBound = i;
                    homePickVault = false;
                    var m = selectedBoundMeta();
                    if (renameBox != null && m != null && m.name() != null) {
                        renameBox.setValue(m.name());
                    }
                    updateActionButtons();
                    return true;
                }
            }
            int vy = by + boundBlock + 4;
            int vaultPanelH = Math.max(40, bodyH() - (vy - by) - 12);
            int visible = Math.max(1, (vaultPanelH - 8) / vaultH);
            for (int i = 0; i < visible; i++) {
                int idx = listScroll + i;
                if (idx >= snap.vault.size()) break;
                int rowY = vy + 18 + i * vaultH;
                if (mx >= left + 10 && mx <= left + 6 + listW && my >= rowY && my < rowY + vaultH) {
                    selectedVault = idx;
                    homePickVault = true;
                    listDraftFilled = false;
                    abandonConfirmTicks = 0;
                    if (renameBox != null) {
                        renameBox.setValue(snap.vault.get(idx).name() == null ? "" : snap.vault.get(idx).name());
                    }
                    updateActionButtons();
                    return true;
                }
            }
        }
        if (page == Page.BLUEPRINT) {
            int listW = listColW();
            int rowH = 22;
            int visible = Math.max(1, (bodyH() - 8) / rowH);
            for (int i = 0; i < visible; i++) {
                int idx = listScroll + i;
                if (idx >= localBps.size()) break;
                int rowY = by + 18 + i * rowH;
                if (mx >= left + 10 && mx <= left + 6 + listW && my >= rowY && my < rowY + rowH) {
                    selectedLocal = idx;
                    updateActionButtons();
                    return true;
                }
            }
        }
        if (page == Page.SHARE) {
            int gap = 10;
            int halfW = (W - 16 - gap) / 2;
            int leftX = left + 8;
            int rightX = left + 8 + halfW + gap;
            int leftRowRight = leftX + halfW - 4;
            int rightRowRight = rightX + halfW - 4;
            int y = by + 34;
            for (int i = 0; i < snap.partners.size(); i++) {
                int rowY = y + i * 14;
                if (mx >= leftX + 4 && mx <= leftRowRight && my >= rowY && my < rowY + 14) {
                    selectedPartner = i;
                    if (partnerBox != null) partnerBox.setValue(snap.partners.get(i));
                    updateActionButtons();
                    return true;
                }
            }
            int jy = by + 20;
            for (int i = 0; i < snap.joinedShares.size(); i++) {
                int rowY = jy + i * 14;
                if (mx >= rightX + 4 && mx <= rightRowRight && my >= rowY && my < rowY + 14) {
                    selectedJoined = i;
                    updateActionButtons();
                    return true;
                }
            }
        }
        if (page == Page.VAULT || page == Page.LIST) {
            int rowH = 20;
            int rowRight = left + 8 + listColW() - 6;
            int y = by + 18;
            int visible = vaultVisibleRows();
            for (int i = 0; i < visible; i++) {
                int idx = listScroll + i;
                if (idx >= snap.vault.size()) break;
                int rowY = y + i * rowH;
                if (mx >= left + 10 && mx <= rowRight && my >= rowY && my < rowY + rowH) {
                    selectedVault = idx;
                    listDraftFilled = false;
                    abandonConfirmTicks = 0;
                    if (renameBox != null && idx < snap.vault.size()) {
                        renameBox.setValue(snap.vault.get(idx).name() == null ? "" : snap.vault.get(idx).name());
                    }
                    updateActionButtons();
                    return true;
                }
            }
        }
        if (page == Page.INSURE) {
            int rowH = 18;
            int rowRight = left + 8 + listColW() - 6;
            int y = by + 92 + 18;
            int visible = insureVaultVisibleRows();
            for (int i = 0; i < visible; i++) {
                int idx = listScroll + i;
                if (idx >= snap.vault.size()) break;
                int rowY = y + i * rowH;
                if (mx >= left + 10 && mx <= rowRight && my >= rowY && my < rowY + rowH) {
                    selectedVault = idx;
                    claimConfirmTicks = 0;
                    updateActionButtons();
                    return true;
                }
            }
        }
        if (page == Page.MARKET) {
            int rowH = 22;
            int rowRight = left + 8 + listColW() - 6;
            int y = by + 18;
            int visible = marketVisibleRows();
            boolean ctrl = hasControlDown();
            for (int i = 0; i < visible; i++) {
                int idx = listScroll + i;
                if (idx >= snap.market.size()) break;
                int rowY = y + i * rowH;
                if (mx >= left + 10 && mx <= rowRight && my >= rowY && my < rowY + rowH) {
                    if (ctrl && selectedMarket >= 0 && idx != selectedMarket) {
                        compareMarket = idx;
                    } else {
                        selectedMarket = idx;
                        compareMarket = -1;
                    }
                    updateActionButtons();
                    return true;
                }
            }
        }
        if (page == Page.UNCLAIMED && snap.admin) {
            int rowH = 20;
            int rowRight = left + 8 + listColW() - 6;
            int y = by + 18;
            int visible = unclaimedVisibleRows();
            for (int i = 0; i < visible; i++) {
                int idx = listScroll + i;
                if (idx >= snap.unclaimed.size()) break;
                int rowY = y + i * rowH;
                if (mx >= left + 10 && mx <= rowRight && my >= rowY && my < rowY + rowH) {
                    selectedUnclaimed = idx;
                    updateActionButtons();
                    return true;
                }
            }
        }
        if (page == Page.BUREAU && clickBureau(mx, my)) {
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (previewState != null && previewState.draft != null) {
            BlueprintSchematicPainter.endNoteStroke(previewState);
        }
        previewDragging = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (previewState != null && previewState.expanded && previewState.notesEditing
                && previewState.notesEditable && button == 0 && previewState.draft != null) {
            int view = previewState.draft.view;
            int[] hit = BlueprintSchematicPainter.pickNotePixel(mx, my, previewState, view);
            if (hit != null) {
                BlueprintSchematicPainter.dragNoteStroke(previewState, hit[0], hit[1]);
            }
            previewDragLastX = mx;
            previewDragLastY = my;
            return true;
        }
        if (previewPanelHit && button == 0 && previewState != null && previewState.zoom > 1.01f
                && !(previewState.expanded && previewState.notesEditing)) {
            if (!previewDragging) {
                previewDragging = true;
                previewDragLastX = mx;
                previewDragLastY = my;
            }
            float scale = 1f / Math.max(1, previewPanelW);
            previewState.panX += (float) ((mx - previewDragLastX) * scale);
            previewState.panY += (float) ((my - previewDragLastY) * scale);
            previewState.clampPan();
            previewDragLastX = mx;
            previewDragLastY = my;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (snap == null) return false;
        if (previewState != null && previewState.expanded && previewState.sectionMode) {
            BlueprintSchematicPainter.nudgeSection(previewState, delta > 0 ? -4 : 4);
            return true;
        }
        if (previewPanelHit && mx >= previewPanelX && mx < previewPanelX + previewPanelW
                && my >= previewPanelY && my < previewPanelY + previewPanelH) {
            if (previewState != null && previewState.sectionMode) {
                BlueprintSchematicPainter.nudgeSection(previewState, delta > 0 ? -4 : 4);
                return true;
            }
            float step = delta > 0 ? 0.15f : -0.15f;
            previewState.zoom = Mth.clamp(previewState.zoom + step, 1f, 4f);
            previewState.clampPan();
            return true;
        }
        int step = (int) Math.signum(delta);
        if (step == 0) step = delta > 0 ? 1 : -1;
        if (page == Page.BUREAU && mx >= bureauMidX && mx < bureauMidX + bureauMidW
                && my >= bureauMidY && my < bureauMidY + bureauMidH) {
            catalogScroll = Mth.clamp(catalogScroll - step, 0, 32);
            return true;
        }
        int max = switch (page) {
            case VAULT, LIST -> Math.max(0, snap.vault.size() - vaultVisibleRows());
            case INSURE -> Math.max(0, snap.vault.size() - insureVaultVisibleRows());
            case MARKET -> Math.max(0, snap.market.size() - marketVisibleRows());
            case UNCLAIMED -> Math.max(0, snap.unclaimed.size() - unclaimedVisibleRows());
            case AUDIT -> Math.max(0, snap.audit.size() - Math.max(1, (bodyH() + 10) / 14));
            case BLUEPRINT -> Math.max(0, localBps.size() - Math.max(1, (bodyH() - 8) / 22));
            case BUREAU -> Math.max(0, snap.bureaus.size() - Math.max(1, (bodyH() - 10) / 28));
            default -> 0;
        };
        if (max <= 0 && page != Page.VAULT && page != Page.LIST && page != Page.MARKET
                && page != Page.UNCLAIMED && page != Page.INSURE && page != Page.BLUEPRINT
                && page != Page.BUREAU) {
            return false;
        }
        listScroll = Mth.clamp(listScroll - step, 0, max);
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
