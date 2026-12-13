package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.ReconPhotoDraw;
import com.yourname.radaraddon.client.ReconPhotoTextures;
import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.CompanyOffer;
import com.yourname.radaraddon.company.CompanyOps;
import com.yourname.radaraddon.company.CompanySnapshot;
import com.yourname.radaraddon.company.strike.StrikeConfig;
import com.yourname.radaraddon.company.strike.StrikeContractData;
import com.yourname.radaraddon.company.strike.StrikeOps;
import com.yourname.radaraddon.company.strike.StrikeGrade;
import com.yourname.radaraddon.company.strike.StrikeResult;
import com.yourname.radaraddon.company.strike.StrikeScoring;
import com.yourname.radaraddon.company.strike.StrikeTarget;
import com.yourname.radaraddon.company.tech.TechCatalog;
import com.yourname.radaraddon.company.tech.TechSnapshot;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.economy.CommodityIds;
import com.yourname.radaraddon.gal.GalPortraits;
import com.yourname.radaraddon.network.CompanyHallActionPacket;
import com.yourname.radaraddon.network.GalActionPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.TechActionPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.UUID;

/** 呼叫电台（原公司电台；CALL-1 起合同按个人结算）：明日方舟主界面比例——大立绘 + 右侧跳转。 */
public class CompanyHallScreen extends Screen {

    private enum Tab { HALL, TECH, FACTORY, CONTRACTS }

    /** CALL-1：合同板空时的提示（公司门槛已去掉）。 */
    static final String EMPTY_OFFERS = "今日暂无合同，明天再来（也可点「刷新合同」）";

    private CompanySnapshot snap;
    private TechSnapshot tech = new TechSnapshot();
    private final BlockPos hallPos;
    private Tab tab = Tab.HALL;
    private int selectedContact;
    private int selectedOffer = -1;
    private int selectedContract = -1;
    private int contactScroll;
    private long openAt;
    private String selectedNodeId = "radar_search";
    private String selectedRecipeId = "search_radar";
    private int techTick;
    private int techPanX;
    private int techPanY;
    private float techZoom = 1f;
    private boolean techDrag;
    private double techDragMx, techDragMy;
    private int factoryScroll;
    private boolean factoryShowAll;
    private int factoryQty = 1;
    private boolean factoryQtyDrag;
    private int fqBarX, fqBarY, fqBarW;

    private int railX;
    private int panelX, panelY, panelW, panelH;
    private int portraitX, portraitY, portraitW, portraitH;
    private int briefingX, briefingY, briefingW, briefingH;

    private RadarGuiTheme.LobbySlantButton railTalk, railTech, railFactory, railNews, railContracts, railOperations, railRoulette;
    private Button btnRefresh, btnBack, btnCampaign;
    private String claimFeedback = "";
    private int feedbackTicks;
    private Button btnFund, btnFundRp, btnFundItems, btnDeliver, btnMake, btnTake, btnFactoryAll;
    private Button btnAccept, btnClaim, btnAbandon, btnNewOffers, btnPhoto, btnPhotoBig;
    private int contractTick;

    public CompanyHallScreen(CompanySnapshot snapshot, BlockPos hallPos) {
        super(Component.literal("呼叫电台"));
        this.snap = snapshot == null ? new CompanySnapshot() : snapshot;
        this.hallPos = hallPos == null ? BlockPos.ZERO : hallPos.immutable();
    }

    public void applySnapshot(CompanySnapshot s) {
        this.snap = s == null ? new CompanySnapshot() : s;
        if (!snap.claimFeedback.isEmpty()) {
            claimFeedback = snap.claimFeedback;
            feedbackTicks = 80;
        }
        for (CompanyContract c : snap.contracts) {
            if (c.strike != null && c.strike.photo != null && c.strike.photo.length > 0) ReconPhotoTextures.remember(c.id, c.strike.photo);
        }
        if (selectedContact >= snap.contacts.size()) selectedContact = 0;
        if (selectedOffer >= snap.offers.size()) selectedOffer = -1;
        if (selectedContract >= snap.contracts.size()) selectedContract = -1;
    }

    public void applyTech(TechSnapshot s) {
        this.tech = s == null ? new TechSnapshot() : s;
        this.tech.installClientCatalog();
        if (tech.node(selectedNodeId) == null && !tech.nodes.isEmpty()) {
            selectedNodeId = tech.nodes.get(0).id;
        }
        if (tech.recipe(selectedRecipeId) == null && !tech.recipes.isEmpty()) {
            selectedRecipeId = tech.recipes.get(0).id;
        }
    }

    private CompanyHallActionPacket act(CompanyHallActionPacket.Action action, UUID target, int i, String s) {
        return new CompanyHallActionPacket(action, target, i, s, hallPos);
    }

    private TechActionPacket techAct(TechActionPacket.Op op, String id) {
        int n = op == TechActionPacket.Op.MAKE ? factoryQty : 1;
        return new TechActionPacket(op, id, hallPos, n);
    }

    private void layout() {
        int lb = RadarGuiTheme.letterboxH(height);
        if (tab == Tab.HALL) {
            int titleReserve = lb + 52;
            railX = width - 220;
            briefingW = 190;
            briefingH = 128;
            briefingX = railX - 16 - briefingW;
            briefingY = titleReserve + 8;
            portraitY = titleReserve;
            portraitH = Math.max(120, height - portraitY - lb - 4);
            portraitW = Math.max(1, portraitH * GalPortraits.TEX_W / GalPortraits.TEX_H);
            portraitX = 10;
            int portraitRight = briefingX - 10;
            if (portraitX + portraitW > portraitRight) {
                portraitX = Math.max(-portraitW / 8, portraitRight - portraitW);
            }
            panelX = 0;
            panelY = 0;
            panelW = 0;
            panelH = 0;
        } else {
            portraitW = 0;
            portraitH = 0;
            portraitX = 0;
            portraitY = 0;
            briefingW = 0;
            if (tab == Tab.TECH || tab == Tab.FACTORY) {
                panelX = 6;
                panelY = lb + 26;
                panelW = width - 12;
                panelH = height - panelY - lb - 4;
            } else {
                int top = lb + 36;
                panelX = 16;
                panelY = top;
                panelW = width - 32;
                panelH = height - panelY - lb - 8;
            }
        }
    }

    @Override
    protected void init() {
        if (openAt == 0L) openAt = System.currentTimeMillis();
        layout();
        clearWidgets();

        int lb = RadarGuiTheme.letterboxH(height);
        int railY = Math.min(Math.max(lb + 42, (int) (height * 0.18f)), Math.max(30, height - lb - 7 * 54 - 32));
        if (height < 460) railY = lb + 32;
        int pitch = Math.min(54, Math.max(15, (height - lb - railY - 28) / 7));
        int rowH = pitch - Math.min(8, pitch / 7);
        railTalk = addRenderableWidget(new RadarGuiTheme.LobbySlantButton(
                railX, railY, 196, rowH, Component.literal("对话"), "TALK / LESSON",
                true, () -> false, "01",
                b -> RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.PLAY, "welcome", "", ""))));
        railTech = addRenderableWidget(new RadarGuiTheme.LobbySlantButton(
                railX, railY + pitch * 1, 196, rowH, Component.literal("科技"), "TECH TREE",
                false, () -> tab == Tab.TECH, "02",
                b -> setTab(Tab.TECH)));
        railFactory = addRenderableWidget(new RadarGuiTheme.LobbySlantButton(
                railX, railY + pitch * 2, 196, rowH, Component.literal("工厂"), "FACTORY",
                false, () -> tab == Tab.FACTORY, "03",
                b -> setTab(Tab.FACTORY)));
        railNews = addRenderableWidget(new RadarGuiTheme.LobbySlantButton(
                railX, railY + pitch * 3, 196, rowH, Component.literal("报纸"), "DAILY",
                false, () -> false, "04",
                b -> RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.NEWS_OPEN, "", "", "auto"))));
        railContracts = addRenderableWidget(new RadarGuiTheme.LobbySlantButton(
                railX, railY + pitch * 4, 196, rowH, Component.literal("合同"), "CONTRACTS",
                false, () -> tab == Tab.CONTRACTS, "05",
                b -> setTab(Tab.CONTRACTS)));
        railOperations = addRenderableWidget(new RadarGuiTheme.LobbySlantButton(
                railX, railY + pitch * 5, 196, rowH, Component.literal("战略计划"), "OPERATIONS",
                false, () -> false, "06",
                b -> minecraft.setScreen(new com.yourname.radaraddon.campaign.client.OperationScreen(this, hallPos))));
        // ROULETTE-1 (user 11-10): 磷光轮盘 with 米露
        railRoulette = addRenderableWidget(new RadarGuiTheme.LobbySlantButton(
                railX, railY + pitch * 6, 196, rowH, Component.literal("轮盘"), "ROULETTE",
                false, () -> false, "07",
                b -> { if (minecraft != null) minecraft.setScreen(new RouletteScreen(this, hallPos)); }));
        int syncY = Math.min(height - RadarGuiTheme.letterboxH(height) - 30, railY + pitch * 7);
        btnRefresh = addRenderableWidget(new RadarGuiTheme.LobbySlantButton(
                railX, syncY, 196, 26, Component.literal("同步"), "SYNC",
                false, () -> false, "",
                b -> RadarAddonNetwork.sendToServer(act(CompanyHallActionPacket.Action.REFRESH, null, 0, ""))));

        btnBack = addRenderableWidget(new RadarGuiTheme.StyledButton(
                Math.max(panelX + 8, panelX + panelW - 64), panelY + 2, 52, 14, Component.literal("← 大厅"), b -> setTab(Tab.HALL)));

        rebuildActions();
        if (tab == Tab.HALL) {
            RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.REFRESH, ""));
        }
    }

    private void setTab(Tab t) {
        tab = t;
        if (t == Tab.TECH || t == Tab.FACTORY) {
            RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.REFRESH, ""));
        }
        init();
    }

    private void rebuildActions() {
        removeIfPresent(btnFund);
        removeIfPresent(btnFundRp);
        removeIfPresent(btnFundItems);
        removeIfPresent(btnDeliver);
        removeIfPresent(btnMake);
        removeIfPresent(btnTake);
        removeIfPresent(btnFactoryAll);
        removeIfPresent(btnAccept);
        removeIfPresent(btnClaim);
        removeIfPresent(btnAbandon);
        removeIfPresent(btnCampaign);
        removeIfPresent(btnNewOffers);
        removeIfPresent(btnPhoto);
        removeIfPresent(btnPhotoBig);

        boolean home = tab == Tab.HALL;
        if (railTalk != null) railTalk.visible = home;
        if (railTech != null) railTech.visible = home;
        if (railFactory != null) railFactory.visible = home;
        if (railContracts != null) railContracts.visible = home;
        if (railNews != null) railNews.visible = home;   // STRIKE-1 fix: the 04 button sat over the contract page
        if (railOperations != null) railOperations.visible = home;
        if (railRoulette != null) railRoulette.visible = home;
        if (btnRefresh != null) btnRefresh.visible = home;
        if (btnBack != null) btnBack.visible = !home;

        if (home) return;
        int y = panelY + panelH - 22;
        int x = panelX + 10;
        if (tab == Tab.TECH) {
            btnFund = addRenderableWidget(new RadarGuiTheme.PrimaryButton(x, y, 56, 16,
                    Component.literal("投券"),
                    b -> RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.FUND, selectedNodeId))));
            btnFundRp = addRenderableWidget(new RadarGuiTheme.StyledButton(x + 60, y, 72, 16,
                    Component.literal("投研发点"),
                    b -> RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.FUND_RP, selectedNodeId))));
            btnFundItems = addRenderableWidget(new RadarGuiTheme.StyledButton(x + 136, y, 56, 16,
                    Component.literal("投材料"),
                    b -> RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.FUND_ITEMS, selectedNodeId))));
            btnDeliver = addRenderableWidget(new RadarGuiTheme.StyledButton(x + 196, y, 44, 16,
                    Component.literal("交货"),
                    b -> RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.DELIVER, ""))));
        } else if (tab == Tab.CONTRACTS) {
            btnAccept = addRenderableWidget(new RadarGuiTheme.PrimaryButton(x, y, 56, 16, Component.literal("接单"), b -> {
                CompanyOffer o = selectedOfferObj();
                if (o != null) RadarAddonNetwork.sendToServer(act(CompanyHallActionPacket.Action.ACCEPT_OFFER, o.id, 0, ""));
            }));
            btnClaim = addRenderableWidget(new RadarGuiTheme.StyledButton(x + 60, y, 56, 16, Component.literal("结算"), b -> {
                CompanyContract c = selectedContractObj();
                if (c != null) RadarAddonNetwork.sendToServer(act(CompanyHallActionPacket.Action.COMPLETE, c.id, 0, ""));
            }));
            btnAbandon = addRenderableWidget(new RadarGuiTheme.StyledButton(x + 120, y, 48, 16, Component.literal("放弃"), b -> {
                CompanyContract c = selectedContractObj();
                if (c != null) RadarAddonNetwork.sendToServer(act(CompanyHallActionPacket.Action.ABANDON, c.id, 0, ""));
            }));
            btnCampaign = addRenderableWidget(new RadarGuiTheme.PrimaryButton(panelX,
                    RadarGuiTheme.letterboxH(height) + 8, 90, 18, Component.literal("领取战役奖励"),
                    b -> RadarAddonNetwork.sendToServer(act(CompanyHallActionPacket.Action.CLAIM_CAMPAIGN, null, 0, ""))));
            btnNewOffers = addRenderableWidget(new RadarGuiTheme.StyledButton(x + 172, y, 64, 16, Component.literal("刷新合同"),
                    b -> RadarAddonNetwork.sendToServer(act(CompanyHallActionPacket.Action.REFRESH, null, 1, ""))));
            btnPhoto = addRenderableWidget(new RadarGuiTheme.StyledButton(x + 240, y, 64, 16, Component.literal("补领照片"), b -> {
                CompanyContract c = selectedContractObj();
                if (c != null) RadarAddonNetwork.sendToServer(act(CompanyHallActionPacket.Action.STRIKE_PHOTO, c.id, 0, ""));
            }));
            btnPhotoBig = addRenderableWidget(new RadarGuiTheme.StyledButton(x + 308, y, 56, 16, Component.literal("看大图"),
                    b -> openBigPhoto()));
        } else if (tab == Tab.FACTORY) {
            btnMake = addRenderableWidget(new RadarGuiTheme.PrimaryButton(x, y, 72, 16,
                    Component.literal("开工"),
                    b -> RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.MAKE, selectedRecipeId))));
            btnTake = addRenderableWidget(new RadarGuiTheme.StyledButton(x + 78, y, 56, 16,
                    Component.literal("取货"),
                    b -> RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.TAKE, ""))));
            btnFactoryAll = addRenderableWidget(new RadarGuiTheme.StyledButton(x + 140, y, 72, 16,
                    Component.literal(factoryShowAll ? "本科技" : "全部配方"),
                    b -> {
                        factoryShowAll = !factoryShowAll;
                        factoryScroll = 0;
                        init();
                    }));
        }
    }

    private void removeIfPresent(Button b) {
        if (b != null) removeWidget(b);
    }

    private CompanyOffer selectedOfferObj() {
        if (selectedOffer < 0 || selectedOffer >= snap.offers.size()) return null;
        return snap.offers.get(selectedOffer);
    }

    private CompanyContract selectedContractObj() {
        if (selectedContract < 0 || selectedContract >= snap.contracts.size()) return null;
        return snap.contracts.get(selectedContract);
    }

    private TaovFactionBridge.Contact selectedContactObj() {
        if (snap.contacts.isEmpty()) return null;
        int i = Math.max(0, Math.min(selectedContact, snap.contacts.size() - 1));
        return snap.contacts.get(i);
    }

    private float enterT() {
        return easeOut((System.currentTimeMillis() - openAt) / 420f);
    }

    private static float easeOut(float t) {
        t = Mth.clamp(t, 0f, 1f);
        float i = 1f - t;
        return 1f - i * i * i;
    }

    @Override
    public void tick() {
        super.tick();
        if (feedbackTicks > 0) feedbackTicks--;
        if (tab == Tab.CONTRACTS) {
            // 合同页每 2 秒轻量同步（不带照片字节）：倒计时、已投当量、精度
            if (++contractTick >= 40) {
                contractTick = 0;
                // user 11-09 "一直在冲洗中": the light sync carries no photo bytes, so a photo developed after the page was
                // opened never arrived. A ready photo the client does not hold asks for one full sync instead.
                RadarAddonNetwork.sendToServer(act(CompanyHallActionPacket.Action.REFRESH, null, missingPhoto() ? 0 : 2, ""));
            }
        } else {
            contractTick = 0;
        }
        if (tab == Tab.TECH || tab == Tab.FACTORY || tab == Tab.HALL) {
            int interval = tab == Tab.HALL ? 40 : 20;
            if (++techTick >= interval) {
                techTick = 0;
                RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.REFRESH, ""));
            }
        } else {
            techTick = 0;
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        layout();
        renderBackground(g);
        g.fillGradient(0, 0, width, height, 0xE0010302, 0xF8020806);
        g.fillGradient(0, height / 4, width, height, 0x00000000, 0xE0031208);
        RadarGuiTheme.drawHexWash(g, 0, 0, width, height);
        RadarGuiTheme.drawScanlines(g, 0, 0, width, height);
        RadarGuiTheme.drawLetterbox(g, width, height);
        RadarGuiTheme.drawCinematicFrame(g, width, height);
        boolean home = tab == Tab.HALL;
        if (home) {
            RadarGuiTheme.drawRailColumn(g, railX - 18, width, height);
            float enter = enterT();
            float slide = (1f - enter) * 90f;
            g.pose().pushPose();
            g.pose().translate(0, slide, 0);
            drawBroker(g, portraitX, portraitY, portraitW, portraitH, 0.55f + 0.45f * enter);
            g.pose().popPose();
        }

        int lb = RadarGuiTheme.letterboxH(height);
        int topBar = lb + 4;
        if (home) {
            int stripeX = 16;
            stripeX += RadarGuiTheme.drawChip(g, font, "CLASSIFIED", stripeX, topBar + 2, RadarGuiTheme.C_ACCENT) + 6;
            RadarGuiTheme.drawChip(g, font, "PHOSPHOR", stripeX, topBar + 2, RadarGuiTheme.C_ACCENT);
            RadarGuiTheme.drawHudTitle(g, font, 16, topBar + 16, "CALL RADIO  //  CHANNEL 07", "呼叫电台");
            int chipRight = railX - 24;
            int chipY = topBar + 4;
            chipRight -= RadarGuiTheme.drawResourceChip(g, font, "声望 ", String.valueOf(snap.tradeRep), chipRight, chipY,
                    RadarGuiTheme.C_AMBER);
            RadarGuiTheme.drawResourceChip(g, font, "券 ", String.valueOf(snap.chequePoints), chipRight, chipY,
                    RadarGuiTheme.C_AMBER);
            renderHomeChrome(g);
        } else {
            int chipRight = width - 16;
            int chipY = topBar + 4;
            boolean contracts = tab == Tab.CONTRACTS;
            boolean compact = contracts && width < 410;
            chipRight -= RadarGuiTheme.drawResourceChip(g, font, compact ? "研 " : "研发点 ",
                    String.valueOf(contracts ? snap.walletRp : tech.walletRp), chipRight, chipY);
            chipRight -= RadarGuiTheme.drawResourceChip(g, font, compact ? "券 " : "绿宝石券 ",
                    String.valueOf(contracts ? snap.chequePoints : tech.walletCheque), chipRight, chipY);
            if (contracts) renderCampaignBalance(chipRight);
            String en = tab == Tab.FACTORY ? "FACTORY  //  PRODUCTION" : tab == Tab.CONTRACTS ? "CONTRACTS  //  ORDERS" : "WORLD TECH  //  TREE";
            String zh = tab == Tab.FACTORY ? "制造序列" : tab == Tab.CONTRACTS ? "合同板" : "全服科技";
            RadarGuiTheme.drawEpicPanel(g, panelX, panelY, panelW, panelH, en, zh, font);
            int contentTop = panelY + 26;
            int contentBot = panelY + panelH - 28;
            switch (tab) {
                case TECH -> renderTech(g, contentTop, contentBot, mx, my);
                case FACTORY -> renderFactory(g, contentTop, contentBot, mx, my);
                case CONTRACTS -> renderContractTab(g, contentTop, contentBot);
                default -> {
                }
            }
        }
        super.render(g, mx, my, pt);
        if (tab == Tab.CONTRACTS && btnCampaign.isHovered()) {
            String detail = "战役待领  " + snap.pendingMoney + " 券 · " + snap.pendingRp + " 研发点";
            if (feedbackTicks > 0) detail += "\n" + claimFeedback;
            g.renderTooltip(font, font.split(Component.literal(detail), Math.min(210, width - 32)), mx, my);
        }
    }

    private void renderCampaignBalance(int right) {
        btnCampaign.active = snap.pendingMoney > 0 || snap.pendingRp > 0;
        String balance = snap.pendingMoney + " 券 · " + snap.pendingRp + " 研发点";
        String summary = btnCampaign.active ? "领取战役奖励   " + balance : "暂无战役奖励";
        String label = feedbackTicks > 0 ? claimFeedback : summary;
        int space = right - panelX - 4;
        if (font.width(label) + 16 > space) label = summary;
        if (font.width(label) + 16 > space) label = btnCampaign.active ? "领取战役奖励" : "暂无奖励";
        if (font.width(label) + 16 > space) label = btnCampaign.active ? "领取" : "无奖励";
        btnCampaign.setWidth(Math.min(Math.max(40, space), font.width(label) + 16));
        btnCampaign.setMessage(Component.literal(label));
    }

    private void renderHomeChrome(GuiGraphics g) {
        RadarGuiTheme.drawBriefingStrip(g, font, briefingX, briefingY, briefingW, briefingH,
                snap.taovOk ? "LIVE" : "NO CORE", briefingResearch(), briefingFactory());
        int plateW = Math.max(font.width("米露"), font.width("BROKER")) + 28;
        int plateX = portraitX + Math.max(12, portraitW / 5);
        if (plateX + plateW > briefingX - 8) {
            plateX = Math.max(portraitX + 8, briefingX - 8 - plateW);
        }
        int plateY = portraitY + portraitH - 36;
        RadarGuiTheme.drawNameplate(g, font, plateX, plateY, "米露", "BROKER");
        if (!snap.taovOk) {
            g.drawString(font, "§c需要 taov_core", 16, RadarGuiTheme.letterboxH(height) + 52, RadarGuiTheme.C_WARN, false);
        }
    }

    private String briefingResearch() {
        for (TechSnapshot.NodeView n : tech.nodes) {
            if (n == null || n.complete || !n.unlocked) continue;
            if (n.cheque > 0 || n.rp > 0 || n.mat > 0 || n.time > 0) {
                String label = n.name == null || n.name.isBlank() ? n.id : n.name;
                return clip(label, 12);
            }
        }
        return "待机";
    }

    private String briefingFactory() {
        int busy = 0;
        int total = TechCatalog.MAX_LINES;
        for (TechSnapshot.LineView line : tech.lines) {
            if (line != null && line.busy) busy++;
        }
        return busy + "/" + total + " 运转";
    }

    private void renderTech(GuiGraphics g, int contentTop, int contentBot, int mx, int my) {
        int gridBot = techGridBot(contentBot);
        clampTechPan();
        RadarGuiTheme.drawTnoGrid(g, panelX + 6, contentTop + 2, panelW - 12, gridBot - contentTop - 4,
                -techPanX, -techPanY);
        g.enableScissor(panelX + 6, contentTop + 2, panelX + panelW - 6, gridBot);

        for (TechCatalog.Node n : TechCatalog.nodes().values()) {
            for (String pre : n.prereqs()) {
                if (TechCatalog.node(pre) != null) linkNodes(g, pre, n.id(), contentTop);
            }
        }

        String hoverId = null;
        for (TechCatalog.Node n : TechCatalog.nodes().values()) {
            int[] b = nodeBox(n.id(), contentTop);
            paintNode(g, n.id(), b[0], b[1], b[2], b[3]);
            if (mx >= b[0] && mx <= b[0] + b[2] && my >= b[1] && my <= b[1] + b[3] + 11
                    && my < gridBot && mx > panelX + 6 && mx < panelX + panelW - 6) {
                hoverId = n.id();
            }
        }
        drawRowLabels(g, contentTop, gridBot);
        g.disableScissor();

        int detailY = contentBot - 62;
        RadarGuiTheme.drawTnoNode(g, panelX + 8, detailY, panelW - 16, 58, false, false, false, false, 0f);
        TechCatalog.Node def = TechCatalog.node(selectedNodeId);
        TechSnapshot.NodeView nv = tech.node(selectedNodeId);
        blitTechIcon(g, selectedNodeId, panelX + 16, detailY + 10, 2.2f);
        String title = def == null ? selectedNodeId : def.name();
        g.drawString(font, title, panelX + 56, detailY + 6, RadarGuiTheme.C_TNO, false);
        int chequeNeed = def == null ? 1 : Math.max(0, def.chequeNeed());
        int rpNeed = def == null ? 1 : Math.max(0, def.rpNeed());
        int timeNeed = def == null ? 1 : Math.max(1, def.timeNeed());
        int matNeed = def == null ? 0 : def.extraMatTotal();
        int questNeed = def == null ? 0 : def.questNeed();
        int cheque = nv == null ? 0 : nv.cheque;
        int rp = nv == null ? 0 : nv.rp;
        int time = nv == null ? 0 : nv.time;
        int quest = nv == null ? 0 : nv.quest;
        int mat = nv == null ? 0 : nv.mat;
        int barW = Math.min(130, Math.max(70, panelW / 4));
        RadarGuiTheme.drawLabeledBar(g, font, "券", panelX + 56, detailY + 18, barW,
                chequeNeed <= 0 ? 1f : cheque / (float) chequeNeed, RadarGuiTheme.C_AMBER,
                cheque + "/" + chequeNeed, RadarGuiTheme.C_TEXT);
        RadarGuiTheme.drawLabeledBar(g, font, "点", panelX + 56, detailY + 30, barW,
                rpNeed <= 0 ? 1f : rp / (float) rpNeed, RadarGuiTheme.C_TNO,
                rp + "/" + rpNeed, RadarGuiTheme.C_TEXT);
        int remain = Math.max(0, timeNeed - time);
        boolean funded = cheque > 0 || rp > 0 || mat > 0;
        RadarGuiTheme.drawLabeledBar(g, font, "时", panelX + 56 + barW + 60, detailY + 18, barW,
                funded ? time / (float) timeNeed : 0f, RadarGuiTheme.C_GREEN,
                funded
                        ? TechCatalog.formatSec(time) + "/" + TechCatalog.formatSec(timeNeed)
                        + (remain > 0 ? " 剩" + TechCatalog.formatSec(remain) : "")
                        : "需 " + TechCatalog.formatSec(timeNeed),
                RadarGuiTheme.C_TEXT);
        if (matNeed > 0) {
            RadarGuiTheme.drawLabeledBar(g, font, "料", panelX + 56 + barW + 60, detailY + 30, barW,
                    mat / (float) matNeed, RadarGuiTheme.C_GREEN, mat + "/" + matNeed, RadarGuiTheme.C_TEXT);
        } else if (questNeed > 0) {
            RadarGuiTheme.drawLabeledBar(g, font, "任", panelX + 56 + barW + 60, detailY + 30, barW,
                    quest / (float) questNeed, RadarGuiTheme.C_GREEN, quest + "/" + questNeed, RadarGuiTheme.C_TEXT);
        }
        String blurb = def == null || def.blurb().isBlank() ? questLine(def, tech.questFor(selectedNodeId)) : def.blurb();
        int maxChars = Math.max(28, (panelW - 80) / 6);
        g.drawString(font, clip(blurb, maxChars),
                panelX + 56, detailY + 44, RadarGuiTheme.C_MUTED, false);

        if (hoverId != null) {
            TechCatalog.Node hd = TechCatalog.node(hoverId);
            TechSnapshot.NodeView hv = tech.node(hoverId);
            String st = hv != null && hv.complete ? "已研发" : (hv != null && hv.unlocked ? "可研究" : "未解锁");
            String product = hd == null || hd.iconId().isBlank() ? "无指定产品" : "产品 " + itemZh(hd.iconId());
            RadarGuiTheme.drawTnoTooltip(g, font, mx, my, width, height,
                    (hd == null ? hoverId : hd.name()) + "  " + st,
                    new String[]{
                            hd == null || hd.blurb().isBlank() ? "" : hd.blurb(),
                            "绿宝石券 " + (hv == null ? 0 : hv.cheque) + "/" + (hd == null ? 0 : hd.chequeNeed()),
                            "研发点 " + (hv == null ? 0 : hv.rp) + "/" + (hd == null ? 0 : hd.rpNeed()),
                            "时间 " + TechCatalog.formatSec(hv == null ? 0 : hv.time)
                                    + "/" + TechCatalog.formatSec(hd == null ? 0 : hd.timeNeed()),
                            hd != null && hd.extraMatTotal() > 0 ? "物品材料 " + (hv == null ? 0 : hv.mat) + "/" + hd.extraMatTotal() : "",
                            product
                    },
                    hd == null ? "" : hd.media());
        }
    }

    private int techGridBot(int contentBot) {
        return contentBot - 66;
    }

    private int techNodeStepX() {
        return Math.max(28, Math.round(68 * techZoom));
    }

    private int techNodeStepY() {
        return Math.max(26, Math.round(62 * techZoom));
    }

    private int techLabelW() {
        return 30;
    }

    private void drawRowLabels(GuiGraphics g, int contentTop, int gridBot) {
        int minRow = Integer.MAX_VALUE;
        int maxRow = Integer.MIN_VALUE;
        for (TechCatalog.Node n : TechCatalog.nodes().values()) {
            minRow = Math.min(minRow, n.row());
            maxRow = Math.max(maxRow, n.row());
        }
        if (minRow == Integer.MAX_VALUE) return;
        for (int row = minRow; row <= maxRow; row++) {
            int y = contentTop + 8 + row * techNodeStepY() + techPanY + 14;
            if (y + 8 < contentTop + 2 || y > gridBot - 4) continue;
            String lab = rowBranchLabel(row);
            if (lab.isEmpty()) continue;
            g.drawString(font, lab, panelX + 8, y, RadarGuiTheme.C_MUTED, false);
        }
    }

    private static String rowBranchLabel(int row) {
        int radar = 0;
        int missile = 0;
        int bomb = 0;
        int ecm = 0;
        for (TechCatalog.Node n : TechCatalog.nodes().values()) {
            if (n.row() != row) continue;
            String b = n.branch();
            if ("missile".equals(b)) missile++;
            else if ("bomb".equals(b)) bomb++;
            else if ("ecm".equals(b)) ecm++;
            else radar++;
        }
        int best = Math.max(Math.max(radar, missile), Math.max(bomb, ecm));
        if (best <= 0) return "";
        if (radar == best) return "雷达";
        if (missile == best) return "导弹";
        if (bomb == best) return "航弹";
        return "电子战";
    }

    private int[] nodeBox(String id, int contentTop) {
        TechCatalog.Node def = TechCatalog.node(id);
        int w = Math.max(24, Math.round(52 * techZoom));
        int h = Math.max(18, Math.round(40 * techZoom));
        int ox = panelX + 12 + techLabelW();
        int col = def == null ? 0 : def.col();
        int row = def == null ? 0 : def.row();
        int y = contentTop + 8 + row * techNodeStepY() + techPanY;
        return new int[]{ox + col * techNodeStepX() + techPanX, y, w, h};
    }

    private void clampTechPan() {
        int lim = TechCatalog.LAYOUT_COORD_MAX * Math.max(techNodeStepX(), techNodeStepY());
        techPanX = Mth.clamp(techPanX, -lim, lim);
        techPanY = Mth.clamp(techPanY, -lim, lim);
    }

    private void applyTechZoom(double mx, double my, double delta) {
        if (delta == 0) return;
        int contentTop = panelY + 26;
        int ox = panelX + 12 + techLabelW();
        int oldX = techNodeStepX();
        int oldY = techNodeStepY();
        float next = Mth.clamp(techZoom * (delta > 0 ? 1.12f : 1f / 1.12f), 0.35f, 2.2f);
        if (Math.abs(next - techZoom) < 0.001f) return;
        double wx = (mx - ox - techPanX) / (double) Math.max(1, oldX);
        double wy = (my - contentTop - 8 - techPanY) / (double) Math.max(1, oldY);
        techZoom = next;
        techPanX = (int) Math.round(mx - ox - wx * techNodeStepX());
        techPanY = (int) Math.round(my - (contentTop + 8) - wy * techNodeStepY());
        clampTechPan();
    }

    private void linkNodes(GuiGraphics g, String from, String to, int contentTop) {
        int[] a = nodeBox(from, contentTop);
        int[] b = nodeBox(to, contentTop);
        int color = RadarGuiTheme.C_TNO_DIM;
        RadarGuiTheme.drawOrthoLink(g,
                a[0] + a[2] / 2, a[1] + a[3] / 2,
                b[0] + b[2] / 2, b[1] + b[3] / 2, color);
    }

    private void paintNode(GuiGraphics g, String id, int x, int y, int w, int h) {
        TechSnapshot.NodeView nv = tech.node(id);
        TechCatalog.Node def = TechCatalog.node(id);
        boolean locked = nv == null || !nv.unlocked;
        boolean owned = nv != null && nv.complete;
        boolean building = nv != null && nv.unlocked && !nv.complete && (nv.cheque > 0 || nv.rp > 0 || nv.mat > 0);
        boolean sel = id.equals(selectedNodeId);
        float prog = 0f;
        if (def != null && nv != null && def.timeNeed() > 0 && building) {
            prog = nv.time / (float) def.timeNeed();
        }
        String name = def == null ? id : def.name();
        RadarGuiTheme.drawTnoNode(g, x, y, w, h, sel, locked, owned, building, prog);
        blitTechIcon(g, id, x + w / 2 - Math.max(6, (int) (16 * techZoom)),
                y + h / 2 - Math.max(5, (int) (14 * techZoom)), Math.max(0.8f, 1.6f * techZoom));
        g.drawString(font, clip(name, techZoom < 0.7f ? 4 : 6), x, y + h + 2, sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
    }

    private void blitTechIcon(GuiGraphics g, String nodeId, int x, int y, float scale) {
        TechCatalog.Node def = TechCatalog.node(nodeId);
        if (def == null || def.iconId() == null || def.iconId().isBlank()) return;
        blitItemId(g, def.iconId(), x, y, scale);
    }

    private void blitItemId(GuiGraphics g, String itemId, int x, int y, float scale) {
        if (itemId == null || itemId.isBlank()) return;
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(itemId));
        if (item == null) return;
        ItemStack stack = new ItemStack(item);
        g.pose().pushPose();
        g.pose().translate(x, y, 150);
        g.pose().scale(scale, scale, scale);
        g.renderItem(stack, 0, 0);
        g.pose().popPose();
    }

    private String questLine(TechCatalog.Node def, TechSnapshot.QuestView q) {
        if (def == null || def.quest() == TechCatalog.QuestKind.NONE) return "无货运 / 击沉任务";
        if (q == null) return "投券或研发点后会刷出航线 / 击沉任务";
        String left = countdown(q.expiresAtMs);
        if (q.kind == TechCatalog.QuestKind.CARGO) {
            return "货运 " + CommodityIds.displayName(q.itemId) + "×" + q.count
                    + "  " + clip(q.fromName, 8) + "→" + clip(q.toName, 8) + "  " + left;
        }
        if (q.kind == TechCatalog.QuestKind.SINK) {
            return "击沉「" + clip(q.toName, 10) + "」附近  " + q.progress + "/" + q.required + "  " + left;
        }
        return left;
    }

    private static String countdown(long expiresAtMs) {
        if (expiresAtMs <= 0) return "";
        long left = Math.max(0, expiresAtMs - System.currentTimeMillis());
        long min = left / 60000;
        long sec = (left / 1000) % 60;
        return String.format("%d:%02d", min, sec);
    }

    private void renderFactory(GuiGraphics g, int contentTop, int contentBot, int mx, int my) {
        factoryQty = Mth.clamp(factoryQty, 1, TechCatalog.MAX_FACTORY_BATCH);
        RadarGuiTheme.drawTnoGrid(g, panelX + 6, contentTop + 2, panelW - 12, contentBot - contentTop - 4);
        RadarGuiTheme.drawFactorySweep(g, panelX + 6, contentTop + 2, panelW - 12, contentBot - contentTop - 4);
        List<TechCatalog.Recipe> recs = factoryRecipes();
        String scope = factoryShowAll ? "全部配方" : (TechCatalog.node(selectedNodeId) == null
                ? selectedNodeId : TechCatalog.node(selectedNodeId).name());
        int idle = 0;
        int busy = 0;
        int ready = 0;
        for (int i = 0; i < TechCatalog.MAX_LINES; i++) {
            TechSnapshot.LineView line = i < tech.lines.size() ? tech.lines.get(i) : null;
            if (line == null || (!line.busy && line.outputReady <= 0)) idle++;
            else if (line.outputReady > 0) ready++;
            else busy++;
        }
        int tileW = Math.max(86, (panelW - 48) / 3);
        int tileH = 32;
        RadarGuiTheme.drawMetricTile(g, font, panelX + 10, contentTop + 4, tileW, tileH,
                "空闲", idle + "/" + TechCatalog.MAX_LINES, RadarGuiTheme.C_MUTED);
        RadarGuiTheme.drawLamp(g, panelX + 10 + tileW - 12, contentTop + 10, 6, RadarGuiTheme.C_MUTED, idle > 0);
        RadarGuiTheme.drawMetricTile(g, font, panelX + 16 + tileW, contentTop + 4, tileW, tileH,
                "运转", String.valueOf(busy), busy > 0 ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_MUTED);
        RadarGuiTheme.drawLamp(g, panelX + 16 + tileW + tileW - 12, contentTop + 10, 6, RadarGuiTheme.C_AMBER, busy > 0);
        RadarGuiTheme.drawMetricTile(g, font, panelX + 22 + tileW * 2, contentTop + 4, tileW, tileH,
                "可取", String.valueOf(ready), ready > 0 ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_MUTED);
        RadarGuiTheme.drawLamp(g, panelX + 22 + tileW * 2 + tileW - 12, contentTop + 10, 6, RadarGuiTheme.C_GREEN, ready > 0);

        int[] geo = factoryGeom(contentTop, contentBot);
        int listTop = geo[0];
        int listBot = geo[1];
        int bayTop = geo[2];
        int detailY = geo[3];
        int rowH = geo[4];
        int vis = geo[5];
        int split = geo[6];
        int detailH = geo[7];
        int bayEach = geo[8];
        int listW = split - panelX - 18;

        RadarGuiTheme.drawSectionLabel(g, font, "订单  //  " + scope + "  " + recs.size(),
                panelX + 10, listTop - 14, listW);
        factoryScroll = clampScroll(factoryScroll, recs.size(), vis);
        g.enableScissor(panelX + 8, listTop, split - 6, listBot);
        if (recs.isEmpty()) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, panelX + 16, listTop + 8, listW - 8, 50,
                    factoryShowAll ? "没有配方" : "该科技没有工厂配方，点「全部配方」");
        } else {
            for (int i = 0; i < vis && i + factoryScroll < recs.size(); i++) {
                TechCatalog.Recipe rec = recs.get(i + factoryScroll);
                TechSnapshot.RecipeView rv = tech.recipe(rec.id());
                boolean unlocked = rv != null && rv.unlocked;
                boolean sel = rec.id().equals(selectedRecipeId);
                int y = listTop + i * rowH;
                boolean hover = mx >= panelX + 10 && mx < split - 10 && my >= y && my < y + rowH - 3;
                RadarGuiTheme.drawFactoryCard(g, panelX + 10, y, listW, rowH - 4, sel || hover, !unlocked);
                RadarGuiTheme.drawItemWell(g, panelX + 16, y + 6, 22, sel);
                blitItemId(g, rec.outputId(), panelX + 19, y + 9, 1.15f);
                g.drawString(font, clip(rec.name(), 12), panelX + 42, y + 6,
                        sel ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_TEXT, false);
                String time = unlocked ? TechCatalog.formatSecShort(rec.seconds()) : "锁定";
                g.drawString(font, time, panelX + 10 + listW - 8 - font.width(time), y + 6,
                        unlocked ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_MUTED, false);
                int ix = panelX + 42;
                for (TechCatalog.Cost c : rec.inputs()) {
                    boolean enough = haveCount(c.itemId()) >= c.count();
                    RadarGuiTheme.drawItemWell(g, ix, y + 22, 16, enough && unlocked);
                    blitItemId(g, c.itemId(), ix + 1, y + 23, 0.85f);
                    String n = "×" + c.count();
                    g.drawString(font, n, ix + 16, y + 26,
                            unlocked ? (enough ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_WARN) : RadarGuiTheme.C_MUTED,
                            false);
                    ix += 36;
                    if (ix > panelX + listW - 8) break;
                }
            }
        }
        g.disableScissor();
        if (recs.size() > vis) {
            RadarGuiTheme.drawScrollbar(g, split - 12, listTop, listBot - listTop, factoryScroll, recs.size(), vis);
        }

        int rightX = split + 2;
        int rightW = panelX + panelW - 12 - rightX;
        RadarGuiTheme.drawSectionLabel(g, font, "图纸  //  SCHEMATIC", rightX, detailY - 14, rightW);
        TechCatalog.Recipe selRec = TechCatalog.recipe(selectedRecipeId);
        boolean unlocked = false;
        if (selRec != null) {
            TechSnapshot.RecipeView rv = tech.recipe(selRec.id());
            unlocked = rv != null && rv.unlocked;
        }
        RadarGuiTheme.drawFactoryCard(g, rightX, detailY, rightW, detailH, true, selRec != null && !unlocked);
        if (selRec == null) {
            fqBarW = 0;
            g.drawString(font, "点左侧订单看图纸", rightX + 12, detailY + detailH / 2 - 4, RadarGuiTheme.C_MUTED, false);
        } else {
            g.drawString(font, clip(selRec.name(), 14), rightX + 10, detailY + 6, RadarGuiTheme.C_TNO, false);
            TechCatalog.Node techDef = TechCatalog.node(selRec.techId());
            String techName = techDef == null ? selRec.techId() : techDef.name();
            String chip = unlocked ? "可制造" : "未研究";
            int chipX = rightX + rightW - 10 - font.width(chip) - 16;
            RadarGuiTheme.drawChip(g, font, chip, Math.max(rightX + 80, chipX), detailY + 4,
                    unlocked ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_AMBER);
            g.drawString(font, "科技  " + clip(techName, 14), rightX + 10, detailY + 18, RadarGuiTheme.C_MUTED, false);
            int wellY = detailY + 32;
            int ix = rightX + 10;
            for (int i = 0; i < TechCatalog.MAX_MAT_SLOTS; i++) {
                RadarGuiTheme.drawItemWell(g, ix, wellY, 20, false);
                if (i < selRec.inputs().size()) {
                    TechCatalog.Cost c = selRec.inputs().get(i);
                    int need = Math.max(1, c.count()) * factoryQty;
                    blitItemId(g, c.itemId(), ix + 2, wellY + 2, 1.0f);
                    boolean enough = haveCount(c.itemId()) >= need;
                    g.drawString(font, "×" + need, ix, wellY + 22,
                            enough ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_WARN, false);
                }
                ix += 28;
            }
            int arrowW = Math.min(78, Math.max(48, rightW / 4));
            int totalSec = selRec.seconds() * factoryQty;
            RadarGuiTheme.drawCraftArrow(g, font, ix + 4, wellY, arrowW, 20,
                    TechCatalog.formatSecShort(totalSec), unlocked);
            int outX = ix + 8 + arrowW;
            int outN = selRec.outputCount() * factoryQty;
            RadarGuiTheme.drawItemWell(g, outX, wellY - 4, 28, unlocked);
            blitItemId(g, selRec.outputId(), outX + 6, wellY + 2, 1.4f);
            g.drawString(font, "×" + outN, outX + 2, wellY + 26, RadarGuiTheme.C_TEXT, false);
            int sliderY = wellY + 38;
            int sliderW = Math.max(80, rightW - 20);
            boolean sliderHot = mx >= rightX + 10 && mx <= rightX + 10 + sliderW
                    && my >= sliderY && my < sliderY + 20;
            int[] bar = RadarGuiTheme.drawQtySlider(g, font, rightX + 10, sliderY, sliderW,
                    factoryQty, TechCatalog.MAX_FACTORY_BATCH, sliderHot || factoryQtyDrag);
            fqBarX = bar[0];
            fqBarW = bar[1];
            fqBarY = bar[2];
            int can = affordableQty(selRec);
            String sum = "工时 " + TechCatalog.formatSec(totalSec)
                    + "   产出 ×" + outN
                    + (can < factoryQty ? "   料不足（最多 ×" + can + "）" : "");
            g.drawString(font, clip(sum, 28), rightX + 10, sliderY + 22,
                    can < factoryQty ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_MUTED, false);
        }

        RadarGuiTheme.drawSectionLabel(g, font, "产线  //  BAYS", rightX, bayTop, rightW);
        for (int i = 0; i < TechCatalog.MAX_LINES; i++) {
            int y = bayTop + 14 + i * bayEach;
            TechSnapshot.LineView line = i < tech.lines.size() ? tech.lines.get(i) : null;
            String title;
            String sub;
            int led = RadarGuiTheme.C_MUTED;
            String iconId = "";
            float prog = 0f;
            boolean hoverBay = mx >= rightX && mx <= rightX + rightW && my >= y && my < y + bayEach - 3;
            if (line == null || (!line.busy && line.outputReady <= 0 && (line.recipeId == null || line.recipeId.isEmpty()))) {
                title = "BAY " + (i + 1);
                sub = "STANDBY";
            } else if (line.outputReady > 0) {
                TechCatalog.Recipe rec = TechCatalog.recipe(line.recipeId);
                String name = rec == null ? line.recipeId : rec.name();
                int items = rec == null ? line.outputReady : rec.outputCount() * line.outputReady;
                title = "BAY " + (i + 1) + "  READY";
                sub = clip(name, 8) + " ×" + items;
                led = RadarGuiTheme.C_GREEN;
                prog = 1f;
                if (rec != null) iconId = rec.outputId();
            } else {
                TechCatalog.Recipe rec = TechCatalog.recipe(line.recipeId);
                String name = rec == null ? line.recipeId : rec.name();
                int sec = Math.max(0, (line.ticksLeft + 19) / 20);
                int batches = Math.max(1, line.batchQty);
                title = "BAY " + (i + 1) + "  RUN";
                sub = clip(name, 8) + " ×" + batches + "  " + TechCatalog.formatSec(sec);
                led = RadarGuiTheme.C_AMBER;
                if (rec != null) {
                    iconId = rec.outputId();
                    int total = Math.max(1, rec.seconds() * 20 * batches);
                    prog = 1f - line.ticksLeft / (float) total;
                } else {
                    prog = 0.15f;
                }
            }
            RadarGuiTheme.drawFactoryLine(g, font, rightX, y, rightW, bayEach - 4, hoverBay, led, title, sub, prog);
            if (!iconId.isEmpty()) {
                int iy = y + Math.max(3, (bayEach - 4 - 20) / 2 - 3);
                blitItemId(g, iconId, rightX + 11, iy + 1, 1.05f);
            }
        }
    }

    private int haveCount(String itemId) {
        if (itemId == null || itemId.isBlank() || minecraft == null || minecraft.player == null) return 0;
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(itemId));
        if (item == null) return 0;
        int n = 0;
        for (ItemStack st : minecraft.player.getInventory().items) {
            if (!st.isEmpty() && st.is(item)) n += st.getCount();
        }
        return n;
    }

    private int affordableQty(TechCatalog.Recipe rec) {
        if (rec == null) return 0;
        if (rec.inputs().isEmpty()) return TechCatalog.MAX_FACTORY_BATCH;
        int max = TechCatalog.MAX_FACTORY_BATCH;
        for (TechCatalog.Cost c : rec.inputs()) {
            int need = Math.max(1, c.count());
            max = Math.min(max, haveCount(c.itemId()) / need);
        }
        return Math.max(0, max);
    }

    private boolean hitFactoryQtyBar(double mx, double my) {
        return fqBarW > 0 && mx >= fqBarX - 4 && mx <= fqBarX + fqBarW + 4
                && my >= fqBarY - 6 && my <= fqBarY + 12;
    }

    private void applyFactoryQty(double mx) {
        factoryQty = RadarGuiTheme.qtyFromBar(mx, fqBarX, fqBarW, TechCatalog.MAX_FACTORY_BATCH);
    }

    private int[] factoryGeom(int contentTop, int contentBot) {
        int workTop = contentTop + 38;
        int split = panelX + Mth.clamp(panelW * 5 / 9, 260, Math.max(261, panelW - 220));
        int listTop = workTop + 14;
        int listBot = contentBot - 2;
        int rowH = 48;
        int vis = Math.max(1, (listBot - listTop) / rowH);
        int detailY = workTop + 14;
        int rightH = Math.max(80, contentBot - workTop);
        int detailH = Mth.clamp(rightH / 3, 108, 140);
        int bayTop = detailY + detailH + 6;
        int bayRoom = Math.max(40, contentBot - bayTop);
        int bayEach = Math.max(30, Math.min(52, (bayRoom - 16) / TechCatalog.MAX_LINES));
        return new int[]{listTop, listBot, bayTop, detailY, rowH, vis, split, detailH, bayEach};
    }

    private static String itemZh(String id) {
        if (id == null) return "";
        return switch (id) {
            case "minecraft:iron_ingot" -> "铁锭";
            case "minecraft:copper_ingot" -> "铜锭";
            case "minecraft:redstone" -> "红石";
            case "minecraft:gunpowder" -> "火药";
            case "minecraft:gold_ingot" -> "金锭";
            case "minecraft:diamond" -> "钻石";
            default -> {
                String n = CommodityIds.displayName(id);
                if (n != null && !n.equals(id)) yield n;
                int i = id.indexOf(':');
                yield i >= 0 ? id.substring(i + 1) : id;
            }
        };
    }

    private void renderContacts(GuiGraphics g, int contentTop, int contentBot) {
        int listW = Math.min(168, panelW / 3);
        RadarGuiTheme.drawSectionLabel(g, font, "联系人", panelX + 8, contentTop, listW - 4);
        int rowH = 18;
        int vis = Math.max(1, (contentBot - contentTop - 18) / rowH);
        contactScroll = clampScroll(contactScroll, snap.contacts.size(), vis);
        if (snap.contacts.isEmpty()) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, panelX + 12, contentTop + 24, panelW - 24, 80, "附近没有 AI 岛");
            return;
        }
        for (int i = 0; i < vis && i + contactScroll < snap.contacts.size(); i++) {
            int idx = i + contactScroll;
            TaovFactionBridge.Contact c = snap.contacts.get(idx);
            int y = contentTop + 16 + i * rowH;
            RadarGuiTheme.drawListRow(g, panelX + 8, y, listW, rowH - 1,
                    idx == selectedContact, false, c.war() ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_ACCENT);
            g.drawString(font, clip(c.name(), 14) + " §7" + TaovFactionBridge.ethicsZh(c.ethics()),
                    panelX + 12, y + 4, RadarGuiTheme.C_TEXT, false);
        }

        int dx = panelX + listW + 14;
        int dw = panelX + panelW - 8 - dx;
        RadarGuiTheme.drawSectionLabel(g, font, "外交档案", dx, contentTop, dw);
        TaovFactionBridge.Contact c = selectedContactObj();
        int y = contentTop + 18;
        if (c == null) return;
        g.drawString(font, "§f" + c.name(), dx + 4, y, RadarGuiTheme.C_TEXT, false);
        y += 12;
        g.drawString(font, "势力  " + c.factionName(), dx + 4, y, RadarGuiTheme.C_MUTED, false);
        y += 12;
        g.drawString(font, "伦理 " + TaovFactionBridge.ethicsZh(c.ethics())
                + "  状态 " + TaovFactionBridge.statusZh(c.status())
                + "  Lv" + c.level(), dx + 4, y, RadarGuiTheme.C_TEXT, false);
        y += 12;
        g.drawString(font, String.format("坐标 %d, %d  距离 %d", c.x(), c.z(), c.dist()),
                dx + 4, y, RadarGuiTheme.C_MUTED, false);
        y += 14;
        drawFriendliness(g, dx + 4, y, Math.max(40, dw - 8), c.friendliness());
        y += 16;
        String flags = (c.ally() ? "§a同盟 " : "") + (c.metro() ? "§6宗主 " : "") + (c.war() ? "§c交战" : "§7和平");
        g.drawString(font, flags, dx + 4, y, RadarGuiTheme.C_TEXT, false);
        y += 14;
        g.drawString(font, String.format("货物  食%.0f 奢%.0f 钢%.0f 件%.0f 材%.0f",
                c.food(), c.luxury(), c.steel(), c.parts(), c.bm()), dx + 4, y, RadarGuiTheme.C_MUTED, false);
    }

    private void drawBroker(GuiGraphics g, int x, int y, int w, int h, float a) {
        RadarGuiTheme.drawPortraitBloom(g, x, y, w, h);
        try {
            RadarGuiTheme.blitBroker(g, "idle", x, y, w, h, a);
        } catch (Throwable ignored) {
            g.fill(x, y, x + w, y + h, 0xFF152030);
        }
        g.fillGradient(x, y + h - 72, x + w, y + h, 0x00000000, 0xCC021008);
        int plateH = 36;
        g.fillGradient(x, y + h - plateH - 8, x + w, y + h - 8, 0x00000000, 0x66021008);
    }

    private void drawFriendliness(GuiGraphics g, int x, int y, int w, double v) {
        int fill = (int) (Math.max(0, Math.min(1, v)) * (w - 2));
        g.fill(x, y, x + w, y + 8, 0xFF102018);
        g.fill(x + 1, y + 1, x + 1 + fill, y + 7, v < 0.35 ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_ACCENT);
        g.drawString(font, String.format("好感 %.0f%%", v * 100), x + 4, y - 1, RadarGuiTheme.C_TEXT, false);
    }

    private String offerLine(CompanyOffer o) {
        String risk = o.risk ? " §c险" : "";
        if (o.kind == CompanyContract.Kind.BOMB) {
            return "§6轰炸§r " + clip(o.strike != null ? o.strike.label() : o.islandName, 14) + " 当量" + o.required
                    + "  §aA档" + o.bonusCheque + "券§7(S" + StrikeScoring.reward(StrikeGrade.S, 1.0) + ")§c 罚" + StrikeConfig.PENALTY_FAIL;
        }
        if (o.kind == CompanyContract.Kind.CARGO) {
            return "§e货运§r " + CommodityIds.displayName(o.itemId) + "×" + o.count
                    + "  " + clip(o.fromName, 8) + "→" + clip(o.toName, 8)
                    + "  §a" + o.bonusCheque + "券" + risk;
        }
        if (o.kind == CompanyContract.Kind.SWEEP) {
            return "§c清剿§r " + clip(o.islandName, 12) + " 击沉 " + o.required
                    + "  §a" + o.bonusCheque + "券" + risk;
        }
        return "§b驻守§r " + clip(o.islandName, 12) + " " + o.holdSec + "秒  §a" + o.bonusCheque + "券" + risk;
    }

    private String contractLine(CompanyContract c) {
        String st = c.failed ? "§c失败" : (c.completed ? "§a可领" : "§e进行中");
        if (c.kind == CompanyContract.Kind.BOMB && c.strike != null) {
            StrikeContractData d = c.strike;
            String bst = !d.settled ? "§e" + StrikeOps.clock(d.remaining(snap.gameTime))
                    : d.result.payout >= 0 ? "§a可领 " + d.result.payout : "§c欠 " + d.debt;
            return "轰炸 " + clip(d.target.label(), 12) + "  " + Math.round(d.delivered) + "/" + (int) StrikeConfig.REQUIRED_YIELD
                    + "  " + bst;
        }
        if (c.kind == CompanyContract.Kind.CARGO) {
            return "货运 " + CommodityIds.displayName(c.itemId) + "  " + clip(c.fromName, 8) + "→" + clip(c.toName, 8)
                    + "  " + st + "  " + c.bonusCheque + "券";
        }
        if (c.kind == CompanyContract.Kind.SWEEP) {
            return "清剿 " + clip(c.islandName, 12) + "  " + c.progress + "/" + c.required + "  " + st;
        }
        return "驻守 " + clip(c.islandName, 12) + "  " + (c.presenceTicks / 20) + "/" + (Math.max(1, c.required) / 20) + "s  " + st;
    }

    private static String clip(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n);
    }

    private static int clampScroll(int s, int total, int vis) {
        int max = Math.max(0, total - vis);
        return Math.max(0, Math.min(s, max));
    }

    private void playTalk() {
        RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.PLAY, "welcome", "", ""));
    }

    private boolean hitNode(double mx, double my, String id, int x, int y, int w, int h) {
        if (mx >= x && mx <= x + w && my >= y && my < y + h) {
            selectedNodeId = id;
            TechCatalog.Node def = TechCatalog.node(id);
            if (def != null && !def.unlockRecipe().isBlank()) {
                selectedRecipeId = def.unlockRecipe();
            }
            return true;
        }
        return false;
    }

    private List<TechCatalog.Recipe> factoryRecipes() {
        if (factoryShowAll) return TechCatalog.recipes();
        return TechCatalog.recipesForTech(selectedNodeId);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button != 0) return false;
        if (tab == Tab.HALL) {
            if (mx >= portraitX && mx <= portraitX + portraitW && my >= portraitY && my <= portraitY + portraitH
                    && mx < briefingX - 4) {
                playTalk();
                return true;
            }
            return false;
        }
        int contentTop = panelY + 26;
        int contentBot = panelY + panelH - 28;
        if (tab == Tab.CONTRACTS) {
            return clickContractTab(mx, my, contentTop, contentBot);
        }
        if (tab == Tab.TECH) {
            int gridBot = techGridBot(contentBot);
            if (my >= contentTop && my < gridBot && mx >= panelX + 6 && mx <= panelX + panelW - 6) {
                for (TechCatalog.Node n : TechCatalog.nodes().values()) {
                    int[] b = nodeBox(n.id(), contentTop);
                    if (hitNode(mx, my, n.id(), b[0], b[1], b[2], b[3] + 12)) return true;
                }
                techDrag = true;
                techDragMx = mx;
                techDragMy = my;
                return true;
            }
            return false;
        }
        if (tab == Tab.FACTORY) {
            List<TechCatalog.Recipe> recs = factoryRecipes();
            int[] geo = factoryGeom(contentTop, contentBot);
            int listTop = geo[0];
            int listBot = geo[1];
            int bayTop = geo[2];
            int rowH = geo[4];
            int vis = geo[5];
            int split = geo[6];
            int bayEach = geo[8];
            if (hitFactoryQtyBar(mx, my)) {
                factoryQtyDrag = true;
                applyFactoryQty(mx);
                return true;
            }
            if (mx >= panelX + 10 && mx < split - 8 && my >= listTop && my < listBot) {
                for (int i = 0; i < vis && i + factoryScroll < recs.size(); i++) {
                    int y = listTop + i * rowH;
                    if (my >= y && my < y + rowH - 3) {
                        selectedRecipeId = recs.get(i + factoryScroll).id();
                        return true;
                    }
                }
            }
            int rightX = split + 2;
            int rightW = panelX + panelW - 12 - rightX;
            if (mx >= rightX && mx <= rightX + rightW) {
                for (int i = 0; i < TechCatalog.MAX_LINES; i++) {
                    int y = bayTop + 14 + i * bayEach;
                    if (my >= y && my < y + bayEach - 3) {
                        TechSnapshot.LineView line = i < tech.lines.size() ? tech.lines.get(i) : null;
                        if (line != null && line.outputReady > 0) {
                            RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.TAKE, ""));
                        }
                        return true;
                    }
                }
            }
            return false;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (tab == Tab.FACTORY && factoryQtyDrag && button == 0) {
            applyFactoryQty(mx);
            return true;
        }
        if (tab == Tab.TECH && techDrag && button == 0) {
            techPanX += (int) Math.round(mx - techDragMx);
            techPanY += (int) Math.round(my - techDragMy);
            techDragMx = mx;
            techDragMy = my;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        techDrag = false;
        factoryQtyDrag = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        int contentTop = panelY + 26;
        int contentBot = panelY + panelH - 28;
        if (tab == Tab.TECH && mx >= panelX && mx <= panelX + panelW && my >= contentTop && my <= contentBot) {
            if (Screen.hasShiftDown()) {
                int step = (int) Math.round(delta * 36);
                techPanX += step;
            } else {
                applyTechZoom(mx, my, delta);
            }
            return true;
        }
        if (tab == Tab.FACTORY && mx >= panelX && mx <= panelX + panelW && my >= contentTop && my <= contentBot) {
            if (hitFactoryQtyBar(mx, my) || factoryQtyDrag) {
                factoryQty = Mth.clamp(factoryQty + (int) Math.signum(delta), 1, TechCatalog.MAX_FACTORY_BATCH);
                return true;
            }
            factoryScroll -= (int) Math.signum(delta);
            factoryScroll = Math.max(0, factoryScroll);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    // ------------------------------------------------------------------ STRIKE-1 合同页

    private int contractListW() {
        return Math.max(180, Math.min(300, (int) (panelW * 0.42)));
    }

    private int offerRowY(int contentTop, int i) {
        return contentTop + 16 + i * 20;
    }

    private int contractTop(int contentTop) {
        return contentTop + 16 + Math.max(1, snap.offers.size()) * 20 + 14;
    }

    private void renderContractTab(GuiGraphics g, int contentTop, int contentBot) {
        int lx = panelX + 8, lw = contractListW();
        RadarGuiTheme.drawSectionLabel(g, font, "可接合同", lx, contentTop, lw);
        if (snap.offers.isEmpty()) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, lx + 4, contentTop + 18, lw - 8, 18, EMPTY_OFFERS);
        }
        for (int i = 0; i < snap.offers.size(); i++) {
            CompanyOffer o = snap.offers.get(i);
            int y = offerRowY(contentTop, i);
            RadarGuiTheme.drawListRow(g, lx + 2, y, lw - 4, 19, i == selectedOffer, false,
                    o.kind == CompanyContract.Kind.BOMB ? RadarGuiTheme.C_WARN : o.risk ? RadarGuiTheme.C_WARN : RadarGuiTheme.C_AMBER);
            g.drawString(font, clip(offerLine(o), 60), lx + 8, y + 5, RadarGuiTheme.C_TEXT, false);
        }
        int ct = contractTop(contentTop);
        RadarGuiTheme.drawSectionLabel(g, font, "进行中 / 待结算", lx, ct - 14, lw);
        if (snap.contracts.isEmpty()) {
            RadarGuiTheme.drawEmptyPlaceholder(g, font, lx + 4, ct + 2, lw - 8, 18, "无");
        }
        for (int i = 0; i < snap.contracts.size(); i++) {
            CompanyContract c = snap.contracts.get(i);
            int y = ct + i * 18;
            if (y + 17 > contentBot) break;
            RadarGuiTheme.drawListRow(g, lx + 2, y, lw - 4, 17, i == selectedContract, false, RadarGuiTheme.C_ACCENT);
            g.drawString(font, clip(contractLine(c), 60), lx + 8, y + 4, RadarGuiTheme.C_TEXT, false);
        }
        int dx = lx + lw + 12, dw = panelX + panelW - 10 - dx;
        CompanyContract c = selectedContractObj();
        CompanyOffer o = selectedOfferObj();
        if (c != null && c.strike != null) {
            renderStrikeDetail(g, c.id, c.strike.target, c.strike, dx, contentTop, dw, contentBot);
        } else if (o != null && o.strike != null) {
            renderStrikeDetail(g, null, o.strike, null, dx, contentTop, dw, contentBot);
        } else {
            RadarGuiTheme.drawSectionLabel(g, font, "详情", dx, contentTop, dw);
            g.drawString(font, c != null ? contractLine(c) : o != null ? offerLine(o) : "选一条合同查看", dx + 4, contentTop + 18,
                    RadarGuiTheme.C_MUTED, false);
        }
    }

    /** A strike contract whose photo the server has developed but whose bytes this client does not hold. */
    private boolean missingPhoto() {
        for (CompanyContract c : snap.contracts) {
            if (c.strike == null || c.strike.photoState != StrikeContractData.PHOTO_READY) continue;
            if ((c.strike.photo == null || c.strike.photo.length == 0) && ReconPhotoTextures.bytes(c.id) == null) return true;
        }
        return false;
    }

    private void renderStrikeDetail(GuiGraphics g, UUID cid, StrikeTarget t, StrikeContractData d, int x, int top, int w, int bot) {
        RadarGuiTheme.drawSectionLabel(g, font, "轰炸合同 · " + t.label() + "  " + t.code, x, top, w);
        // user 11-09 screenshot: the print covered the header and the button row and pushed the text off the right edge. The
        // text column is as wide as its longest line; the print (with its paper border and foot) fits between header and buttons.
        int textW = Math.max(font.width(StrikeScoring.rewardLine()), font.width(StrikeScoring.penaltyLine())) + 8;
        int availH = bot - top - 18;
        int sideByH = (int) Math.floor(availH / (1 + 1.0 / 24 + 1.0 / 8)) - 2;
        int side = Math.max(64, Math.min(w - textW - 24, sideByH));
        int pad = Math.max(4, side / 24);
        int px = x + 6 + pad, py = top + 16 + pad;
        byte[] packed = d == null ? null : (d.photo != null && d.photo.length > 0 ? d.photo : ReconPhotoTextures.bytes(cid));
        if (d == null) {
            g.fill(px, py, px + side, py + side, 0xFF1A140E);
            g.drawCenteredString(font, "接单后侦察机拍摄目标区", px + side / 2, py + side / 2 - 4, 0xFFD8CCB0);
        } else {
            String wait = d.photoState == StrikeContractData.PHOTO_FAILED ? "照片失败，点「补领照片」重拍"
                    : d.photoState == StrikeContractData.PHOTO_READY ? "照片已冲好，取回中…" : "照片冲洗中…";
            ReconPhotoDraw.draw(g, font, cid, t, packed, px, py, side, d.hits, wait);
        }
        int tx = px + side + pad + 12, ty = py;
        int col = RadarGuiTheme.C_TEXT;
        g.drawString(font, String.format("框心 %.0f, %.0f", t.cx, t.cz), tx, ty, col, false);
        ty += 12;
        g.drawString(font, String.format("框约 %.0f 平方格", t.area()), tx, ty, RadarGuiTheme.C_MUTED, false);
        ty += 12;
        g.drawString(font, "需当量 " + (int) StrikeConfig.REQUIRED_YIELD + "（约 " + Math.round(StrikeConfig.REQUIRED_YIELD / 32) + " 颗 32 威力）",
                tx, ty, col, false);
        ty += 12;
        g.drawString(font, "时限 " + StrikeOps.clock(StrikeConfig.DURATION_TICKS) + "（游戏时间）", tx, ty, RadarGuiTheme.C_MUTED, false);
        ty += 12;
        g.drawString(font, StrikeScoring.rewardLine(), tx, ty, RadarGuiTheme.C_AMBER, false);
        ty += 12;
        g.drawString(font, StrikeScoring.penaltyLine(), tx, ty, RadarGuiTheme.C_WARN, false);
        ty += 18;
        if (d == null) {
            g.drawString(font, "只算你本人投的炸弹", tx, ty, RadarGuiTheme.C_MUTED, false);
            return;
        }
        StrikeResult r = d.live();
        g.drawString(font, d.settled ? "§a已结算" : "剩余 " + StrikeOps.clock(d.remaining(snap.gameTime)), tx, ty, col, false);
        ty += 12;
        g.drawString(font, String.format("已投 %.0f / %.0f（%d 次）", d.delivered, StrikeConfig.REQUIRED_YIELD, d.hitCount), tx, ty, col, false);
        ty += 12;
        g.drawString(font, String.format("框内 %.0f%%   CEP %.0f 格", r.hitRatio * 100, r.cep), tx, ty, col, false);
        ty += 12;
        g.drawString(font, String.format("精度 %.0f%%  %s", r.accuracy * 100, d.settled ? r.grade.zh() : "（目前）"), tx, ty,
                r.hitRatio < StrikeConfig.FAIL_HIT_RATIO && d.delivered > 0 ? RadarGuiTheme.C_WARN : col, false);
        ty += 12;
        if (d.settled) {
            g.drawString(font, r.payout >= 0 ? "§a可领 " + r.payout + " 券" : "§c罚款 " + (-r.payout) + "，欠 " + d.debt, tx, ty, col, false);
        } else if (d.reachedTick >= 0) {
            g.drawString(font, "§6当量已达标，即将结算", tx, ty, col, false);
        }
        if (d.photoState == StrikeContractData.PHOTO_FAILED) {
            g.drawString(font, "§c照片失败，点「补领照片」重拍", tx, ty + 14, col, false);
        }
    }

    private boolean clickContractTab(double mx, double my, int contentTop, int contentBot) {
        int lx = panelX + 8, lw = contractListW();
        if (mx < lx || mx > lx + lw) return false;
        for (int i = 0; i < snap.offers.size(); i++) {
            int y = offerRowY(contentTop, i);
            if (my >= y && my < y + 19) {
                selectedOffer = i;
                selectedContract = -1;
                return true;
            }
        }
        int ct = contractTop(contentTop);
        for (int i = 0; i < snap.contracts.size(); i++) {
            int y = ct + i * 18;
            if (my >= y && my < y + 17) {
                selectedContract = i;
                selectedOffer = -1;
                return true;
            }
        }
        return false;
    }

    private void openBigPhoto() {
        CompanyContract c = selectedContractObj();
        if (c == null || c.strike == null || minecraft == null) return;
        StrikeContractData d = c.strike;
        byte[] packed = d.photo != null && d.photo.length > 0 ? d.photo : ReconPhotoTextures.bytes(c.id);
        minecraft.setScreen(new ReconPhotoScreen(this, c.id, d.target, packed, d.target.filmCode(), d.dateText(), d.hits));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
