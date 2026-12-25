package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.campaign.client.HallSituation;
import com.yourname.radaraddon.campaign.client.OperationView;
import com.yourname.radaraddon.client.lesson.GalLessonClient;
import org.lwjgl.glfw.GLFW;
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
import com.yourname.radaraddon.company.tech.ResearchStages;
import com.yourname.radaraddon.company.tech.ResearchLayout;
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

/** 全息电台与公司业务入口。 */
public class CompanyHallScreen extends Screen {

    private final HallCutscenePlayer cutscene=new HallCutscenePlayer();
    private HallCanvas desk;
    private int deskWidth,deskHeight;
    private boolean quickList, introChecked;
    private long clickAt=-1000, syncUntil;
    private Button toggleList,btnFill;
    private int cursorInk=MINT;

    /** CALL-1：合同板空时的提示（公司门槛已去掉）。 */
    static final String EMPTY_OFFERS = "今日暂无合同，明天再来（也可点「刷新合同」）";

    private CompanySnapshot snap;
    private TechSnapshot tech = new TechSnapshot();
    private final BlockPos hallPos;
    private HallTab tab = HallTab.HALL;
    private int selectedContact;
    private int selectedOffer = -1;
    private int selectedContract = -1;
    private int contactScroll;
    private long openAt;
    private String selectedNodeId = "radar_search";
    private String selectedRecipeId = "search_radar";
    private int techTick;
    private ResearchStages phases=new ResearchStages(java.util.Map.of(),id->false);
    private final List<TechSnapshot.NodeView> studies=new java.util.ArrayList<>();
    private int studyStage=-1,studyScroll;
    private boolean treeView;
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
    private int briefingX, briefingW;
    private final MiluProjection projection = new MiluProjection();
    private boolean petting;
    private static final String[] REPLIES = {"", "耳朵听得见哦。", "镜片上有指纹了。", "我在听，指挥官。", "要检查我的徽章吗？", "头发都要打结了。", "再摸一下就好。"};

    private HallTerminalButton railTalk, railTech, railFactory, railNews, railContracts, railOperations;
    private Button btnRefresh, btnBack, btnCampaign;
    private String claimFeedback = "";
    private int feedbackTicks;
    private Button btnFund, btnFundRp, btnFundItems, btnDeliver, btnMake, btnTake, btnFactoryAll, btnPark;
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
        updateResearch();
        rebuildTree();
        if (tech.node(selectedNodeId) == null && !tech.nodes.isEmpty()) {
            selectedNodeId = tech.nodes.get(0).id;
        }
        if (tech.recipe(selectedRecipeId) == null && !tech.recipes.isEmpty() && factoryShowAll) {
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
        if (tab == HallTab.HALL) {
            if(desk==null || width!=deskWidth || height!=deskHeight) { desk=HallCanvas.fit(width,height); deskWidth=width; deskHeight=height; }
            railX = width - Math.max(94, Math.min(224, width / 4)) - 8;
            briefingW = Math.max(92, (railX - 24) * 40 / 100);
            briefingX = railX - 10 - briefingW;
            portraitH = Math.min(height - 56, (briefingX - 12) * GalPortraits.TEX_H / GalPortraits.TEX_W);
            portraitW = portraitH * GalPortraits.TEX_W / GalPortraits.TEX_H;
            portraitX = (briefingX - portraitW) / 2;
            portraitY = 29 + (height - 56 - portraitH) / 2;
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
            if(tab==HallTab.TECH && !treeView) {
                panelX=0;
                panelY=2;
                panelW=width;
                panelH=height-2;
            } else if (tab == HallTab.TECH || tab == HallTab.FACTORY) {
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
        petting=false;
        centerTree=true;
        clearWidgets();

        int pitch = (height - 49) / 8;
        int railY = 28 + (height - 49 - pitch * 8) / 2;
        int rowH = pitch - Math.min(6, pitch / 8);
        int w = width - railX - 8;
        railTalk = addRenderableWidget(new HallTerminalButton(railX, railY, w, rowH, 0, "对话", "CHANNEL 07", b -> playTalk()));
        railTech = addRenderableWidget(new HallTerminalButton(railX, railY+pitch, w, rowH, 1, "科技", "RESEARCH", b -> setTab(HallTab.TECH)));
        railFactory = addRenderableWidget(new HallTerminalButton(railX, railY+pitch*2, w, rowH, 2, "工厂", "PRODUCTION", b -> setTab(HallTab.FACTORY)));
        railNews = addRenderableWidget(new HallTerminalButton(railX, railY+pitch*3, w, rowH, 3, "报纸", "DAILY", b -> openNews()));
        railContracts = addRenderableWidget(new HallTerminalButton(railX, railY+pitch*4, w, rowH, 4, "合同", "CONTRACTS", b -> setTab(HallTab.CONTRACTS)));
        railOperations = addRenderableWidget(new HallTerminalButton(railX, railY+pitch*5, w, rowH, 5, "战略计划", "OPERATIONS", b ->
                minecraft.setScreen(new com.yourname.radaraddon.campaign.client.OperationScreen(this, hallPos))));
        addRenderableWidget(new HallTerminalButton(railX,railY+pitch*6,w,rowH,6,"教程","MANUAL",
                b->GalLessonClient.open("lesson:radar_station"))).visible=tab==HallTab.HALL && quickList;
        btnRefresh = addRenderableWidget(new HallTerminalButton(railX,railY+pitch*7,w,rowH,7,"同步","REFRESH",b->refreshSituation()));
        toggleList=addRenderableWidget(new RadarGuiTheme.StyledButton(width-63,height-18,56,15,
                Component.literal(quickList ? "回指挥室" : "快捷列表"), b->toggleQuickList()));

        btnBack = addRenderableWidget(new RadarGuiTheme.StyledButton(
                Math.max(panelX + 8, panelX + panelW - 64), panelY + 2, 52, 14, Component.literal("← 大厅"), b -> setTab(HallTab.HALL)));

        if(tab==HallTab.HALL) {
            syncHall();
            if(!introChecked) {
                introChecked=true;
                if(!cutscene.seen("intro")) cutscene.play("intro",this::rebuildActions);
            }
        }
        rebuildActions();
        cursorMode(tab==HallTab.HALL);
    }

    private void cursorMode(boolean hidden) {
        GLFW.glfwSetInputMode(minecraft.getWindow().getWindow(),GLFW.GLFW_CURSOR,
                hidden ? GLFW.GLFW_CURSOR_HIDDEN : GLFW.GLFW_CURSOR_NORMAL);
    }

    @Override public void removed() {
        cutscene.cancel();
        cursorMode(false);
        super.removed();
    }

    private void toggleQuickList() {
        quickList=!quickList;
        init();
    }

    private void refreshSituation() {
        syncHall();
        OperationView.poll();
        syncUntil=net.minecraft.Util.getMillis()+1800;
    }

    private void openNews() {
        HallSituation.current().markRead();
        RadarAddonNetwork.sendToServer(new GalActionPacket(GalActionPacket.Op.NEWS_OPEN,"","","auto"));
    }

    private void activate(HallDeskHotspot target,boolean factory) {
        if(target==HallDeskHotspot.MILU) { playTalk(); return; }
        cutscene.play(target.script,()->{
            rebuildActions();
            switch(target) {
                case BOOKSHELF -> GalLessonClient.open("lesson:radar_station");
                case TERMINAL -> setTab(factory ? HallTab.FACTORY : HallTab.TECH);
                case MAP -> minecraft.setScreen(new com.yourname.radaraddon.campaign.client.OperationScreen(this,hallPos));
                case FOLDER -> setTab(HallTab.CONTRACTS);
                case RADAR -> refreshSituation();
                case NEWS -> openNews();
                default -> { }
            }
        });
        toggleList.visible=tab==HallTab.HALL && !cutscene.playing();
    }

    @Override public boolean keyPressed(int key,int scan,int mods) {
        if(getFocused()!=null && !children().contains(getFocused())) setFocused(null);
        if(tab==HallTab.HALL) {
            if(cutscene.playing() && key!=GLFW.GLFW_KEY_ESCAPE) {
                if(key==GLFW.GLFW_KEY_SPACE) cutscene.finish();
                return true;
            }
            if(key==GLFW.GLFW_KEY_ESCAPE && quickList) { toggleQuickList(); return true; }
        }
        return super.keyPressed(key,scan,mods);
    }

    private void syncHall() {
        RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.REFRESH, ""));
        RadarAddonNetwork.sendToServer(act(CompanyHallActionPacket.Action.REFRESH, null, 0, ""));
    }

    private void setTab(HallTab t) {
        if(tab==HallTab.HALL && t==HallTab.FACTORY) {
            factoryShowAll=true;
            factoryScroll=0;
        }
        tab = t;
        if(t==HallTab.TECH && !treeView && phases.enabled) browseStage(phases.current);
        if (t == HallTab.TECH || t == HallTab.FACTORY) {
            RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.REFRESH, ""));
        }
        init();
    }

    private void rebuildActions() {
        removeIfPresent(btnFill);
        removeIfPresent(btnFund);
        removeIfPresent(btnFundRp);
        removeIfPresent(btnFundItems);
        removeIfPresent(btnDeliver);
        removeIfPresent(btnMake);
        removeIfPresent(btnTake);
        removeIfPresent(btnFactoryAll);
        removeIfPresent(btnPark);
        removeIfPresent(btnAccept);
        removeIfPresent(btnClaim);
        removeIfPresent(btnAbandon);
        removeIfPresent(btnCampaign);
        removeIfPresent(btnNewOffers);
        removeIfPresent(btnPhoto);
        removeIfPresent(btnPhotoBig);

        boolean home = tab == HallTab.HALL;
        boolean shortcuts=home && quickList && !cutscene.playing();
        railTalk.visible=railTech.visible=railFactory.visible=railContracts.visible=shortcuts;
        railNews.visible=railOperations.visible=btnRefresh.visible=shortcuts;
        btnBack.visible=!home;
        toggleList.visible=home && !cutscene.playing();
        if (home) return;
        int y = panelY + panelH - 22;
        int x = panelX + 10;
        if (tab == HallTab.TECH) {
            int pitch=Math.min(75,(panelW-16)/6);
            x=panelX+8;
            addRenderableWidget(new RadarGuiTheme.StyledButton(x+5*pitch,y,pitch-3,16,
                    Component.literal(treeView ? "蓝图" : "树图"),b->{
                        treeView=!treeView;
                        rebuildTree();
                        studyStage=phases.stage(selectedNodeId);
                        filterStudy();
                        studyScroll=Math.max(0,studies.indexOf(tech.node(selectedNodeId)));
                        init();
                    }));
            btnFund = addRenderableWidget(new RadarGuiTheme.PrimaryButton(x, y, pitch-3, 16,
                    Component.literal("投券"),
                    b -> RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.FUND, selectedNodeId))));
            btnFundRp = addRenderableWidget(new RadarGuiTheme.StyledButton(x+pitch,y,pitch-3,16,
                    Component.literal(pitch>=52 ? "投研发点" : "投点"),
                    b -> RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.FUND_RP, selectedNodeId))));
            btnFundItems = addRenderableWidget(new RadarGuiTheme.StyledButton(x+2*pitch,y,pitch-3,16,
                    Component.literal("投材料"),
                    b -> RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.FUND_ITEMS, selectedNodeId))));
            btnDeliver = addRenderableWidget(new RadarGuiTheme.StyledButton(x+3*pitch,y,pitch-3,16,
                    Component.literal("交货"),
                    b -> RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.DELIVER, ""))));
            btnFill=addRenderableWidget(new RadarGuiTheme.PrimaryButton(x+4*pitch,y,pitch-3,16,
                    Component.literal(pitch>=52 ? "一键补满" : "补满"),b->fundMissing()));
        } else if (tab == HallTab.CONTRACTS) {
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
        } else if (tab == HallTab.FACTORY) {
            if(com.yourname.radaraddon.industry.Industry.ENABLED) btnPark = addRenderableWidget(new RadarGuiTheme.StyledButton(x+218,y,60,16,Component.literal("工业园"),
                    b -> minecraft.setScreen(new com.yourname.radaraddon.campaign.client.ParkScreen(this))));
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
        if(cutscene.playing()) { cutscene.tick(); return; }
        if (feedbackTicks > 0) feedbackTicks--;
        if (tab == HallTab.CONTRACTS) {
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
        if (tab == HallTab.TECH || tab == HallTab.FACTORY || tab == HallTab.HALL) {
            int interval = tab == HallTab.HALL ? 40 : 20;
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
        if (tab == HallTab.HALL) {
            if(quickList) { cursorInk=MINT; renderTerminal(g,mx,my); }
            else renderDesk(g,mx,my);
        } else if(tab==HallTab.TECH && !treeView) {
            g.fill(0,0,width,height,0xff04100c);
            g.fill(8,23,width-8,24,0xff1c7152);
            String funds="券 "+tech.walletCheque+"    研发点 "+tech.walletRp;
            int fx=width-75-font.width(funds);
            label(g,width<420 ? "OKB-07  /  蓝图室" : "OKB-07   /   航空与军工蓝图室",9,8,fx-14,MINT);
            g.drawString(font,funds,fx,8,PALE,false);
            renderTech(g,panelY+26,panelY+panelH-28,mx,my);
        } else {
            renderBackground(g);
            g.fillGradient(0, 0, width, height, 0xE0010302, 0xF8020806);
            g.fillGradient(0, height / 4, width, height, 0x00000000, 0xE0031208);
            g.drawManaged(() -> RadarGuiTheme.drawHexWash(g, 0, 0, width, height));
            RadarGuiTheme.drawScanlines(g, 0, 0, width, height);
            g.drawManaged(() -> {
                RadarGuiTheme.drawLetterbox(g, width, height);
                RadarGuiTheme.drawCinematicFrame(g, width, height);
            });
            int topBar = RadarGuiTheme.letterboxH(height) + 4;
            int chipRight = width - 16;
            int chipY = topBar + 4;
            boolean contracts = tab == HallTab.CONTRACTS;
            boolean compact = contracts && width < 410;
            chipRight -= RadarGuiTheme.drawResourceChip(g, font, compact ? "研 " : "研发点 ",
                    String.valueOf(contracts ? snap.walletRp : tech.walletRp), chipRight, chipY);
            chipRight -= RadarGuiTheme.drawResourceChip(g, font, compact ? "券 " : "绿宝石券 ",
                    String.valueOf(contracts ? snap.chequePoints : tech.walletCheque), chipRight, chipY);
            if (contracts) renderCampaignBalance(chipRight);
            String en = tab == HallTab.FACTORY ? "FACTORY  //  PRODUCTION" : tab == HallTab.CONTRACTS ? "CONTRACTS  //  ORDERS" : "WORLD TECH  //  TREE";
            String zh = tab == HallTab.FACTORY ? "制造序列" : tab == HallTab.CONTRACTS ? "合同板" : "全服科技";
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
        if(tab==HallTab.HALL) {
            boolean hot=(!quickList && desk.hit(mx,my)!=null) || getChildAt(mx,my).isPresent();
            HallDeskArt.cursor(g,mx,my,cursorInk,hot,cutscene.playing(),net.minecraft.Util.getMillis()-clickAt);
        }
        if(tab==HallTab.TECH && btnFill.isHovered())
            g.renderTooltip(font,Component.literal("按缺口投入背包里的券和研发点，材料需单独投入。"),mx,my);
        if (tab == HallTab.CONTRACTS && btnCampaign.isHovered()) {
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

    private static final int MINT = 0xff71ffb2, PALE = 0xffdaffeb, DIM = 0xff86b9a2;

    private void label(GuiGraphics g, String value, int x, int y, int limit, int color) {
        String fit = font.width(value) <= limit ? value : font.plainSubstrByWidth(value, Math.max(0,limit-9))+"…";
        g.drawString(font,fit,x,y,color,false);
    }

    private void renderDesk(GuiGraphics g,int mx,int my) {
        long now=net.minecraft.Util.getMillis();
        var report=HallSituation.current();
        cursorInk=switch(report.alert()) {
            case 2 -> 0xffff7960;
            case 1 -> 0xffffbd61;
            default -> MINT;
        };
        g.fill(0,0,width,height,0xff04100c);
        if(cutscene.playing()) {
            cutscene.render(g,desk,now,cursorInk);
            g.drawString(font,"空格或左键跳过",9,7,cursorInk,true);
            return;
        }
        var hover=toggleList.isMouseOver(mx,my) ? null : desk.hit(mx,my);
        HallDeskArt.desk(g,desk,hover,now,cursorInk);
        int scan=desk.y()+ (int)(now%5200*desk.h()/5200);
        g.fill(desk.x(),scan,desk.x(1),scan+1,0x25000000|(cursorInk&0xffffff));
        if(report.alert()>0) HallDeskArt.pulse(g,desk.x(.88),desk.y(.16),cursorInk,now);
        if(report.shortage()) HallDeskArt.pulse(g,desk.x(.53),desk.y(.84),cursorInk,now);
        if(report.unread()) HallDeskArt.pulse(g,desk.x(.9),desk.y(.68),cursorInk,now);
        if(snap.pendingMoney>0 || snap.pendingRp>0) HallDeskArt.pulse(g,desk.x(.14),desk.y(.82),0xffffcf73,now);
        for(var order:tech.lines) if(order.outputReady>0) {
            HallDeskArt.pulse(g,desk.x(.18),desk.y(.48),cursorInk,now);
            break;
        }
        g.fillGradient(0,0,width,19,0xf004100c,0x3004100c);
        String funds="券 "+tech.walletCheque+"    研发点 "+tech.walletRp+"    声望 "+snap.tradeRep;
        int fx=width-font.width(funds)-9;
        label(g,"CHANNEL 07    /    米露指挥室",9,5,fx-16,cursorInk);
        g.drawString(font,funds,fx,5,PALE,false);
        String line=now<syncUntil ? "米露  /  正在同步战场态势…" :
                report.shortage() && report.focus()!=null && now%7000<2800 ? "米露  /  敌方工兵补给点已停摆，位置标在图上了。" :
                !report.text().isBlank() ? "米露  /  "+report.text() :
                snap.pendingMoney>0 || snap.pendingRp>0 ? "有战役奖励待领，翻开左边的文件夹吧。" :
                "米露  /  频道已接通，点桌上的物件就能查看。";
        g.fillGradient(0,height-20,width,height,0x3004100c,0xf004100c);
        label(g,line,9,height-13,width-80,cursorInk);
    }

    private void renderTerminal(GuiGraphics g, int mx, int my) {
        long now = net.minecraft.Util.getMillis();
        g.fillGradient(0,0,width,height,0xff061916,0xff010907);
        int step = Math.max(14,height/18);
        g.drawManaged(() -> {
            for (int x=briefingX%step; x<railX; x+=step) g.fill(x,24,x+1,height,0x103bf792);
            for (int y=26; y<height; y+=step) g.fill(0,y,railX,y+1,0x103bf792);
            g.fill(8,22,width-8,23,0xff205843);
            g.fill(8,22,68,24,MINT);
        });
        g.drawString(font,width>=520 ? "指挥大厅   /   CHANNEL 07" : "指挥大厅",9,7,PALE,false);
        String funds = "券 "+snap.chequePoints+"    研发 "+tech.walletRp+"    声望 "+snap.tradeRep;
        int fx = Math.max(width>=520 ? 169 : 66,width-9-font.width(funds));
        label(g,funds,fx,7,width-fx-8,MINT);

        boolean ready = snap.pendingMoney > 0 || snap.pendingRp > 0;
        railContracts.alert = ready;
        int x=briefingX, w=briefingW;
        int row = Math.min(45,(height-34)/6);
        int bottom=height-9, base=bottom-row*3;
        g.fill(x,28,x+w,bottom,0xe3061916);
        g.fill(x,28,x+w,29,0xff327656);
        label(g,snap.taovOk ? "CH 07  /  在线" : "缺少 taov_core",x+6,35,w-10,snap.taovOk ? MINT : 0xffffbc77);
        int radius=Math.min((w-16)/2,(base-62)/2);
        int cx=x+w/2, cy=49+radius+(base-62-radius*2)/2;
        if (radius>=12) drawCompass(g,cx,cy,radius);
        if (minecraft.player != null) {
            String pos="X "+minecraft.player.getBlockX()+"   Z "+minecraft.player.getBlockZ();
            label(g,pos,x+Math.max(4,(w-font.width(pos))/2),base-12,w-8,DIM);
        }
        terminalRow(g,base,row,"研究",briefingResearch(),PALE);
        terminalRow(g,base+row,row,"生产",briefingFactory(),PALE);
        terminalRow(g,base+2*row,row,"合同",ready ? "战役奖励待领" : "暂无待领奖励",ready ? 0xffffcf73 : DIM);
        drawProjection(g,mx,my,now);
    }

    private void terminalRow(GuiGraphics g,int y,int h,String title,String value,int color) {
        int x=briefingX, w=briefingW;
        g.fill(x,y,x+w,y+1,0xff194536);
        g.drawString(font,title,x+6,y+5,DIM,false);
        label(g,value,x+6,y+h-13,w-10,color);
    }

    // North is -Z. Only the player's heading is shown, never simulated contacts.
    private void drawCompass(GuiGraphics g,int x,int y,int r) {
        double yaw = minecraft.player == null ? 0 : Math.toRadians(minecraft.player.getYRot());
        g.drawManaged(() -> {
            g.fill(x-r,y,x+r,y+1,0xff20513e);
            g.fill(x,y-r,x+1,y+r,0xff20513e);
            for (int i=0;i<72;i++) {
                double a=i*Math.PI/36;
                int dx=(int)Math.round(Math.sin(a)*r), dy=(int)Math.round(Math.cos(a)*r);
                int d=i%9==0 ? 2 : 1;
                g.fill(x+dx,y+dy,x+dx+d,y+dy+d,d==2 ? MINT : 0xff398363);
                if (r>25) g.fill(x+dx/2,y+dy/2,x+dx/2+1,y+dy/2+1,0xff256047);
            }
            for (int i=0;i<r-2;i++) {
                int px=x-(int)Math.round(Math.sin(yaw)*i), py=y+(int)Math.round(Math.cos(yaw)*i);
                g.fill(px,py,px+2,py+2,MINT);
            }
            g.fill(x-2,y-2,x+3,y+3,PALE);
        });
        if (r>22) g.drawString(font,"N",x-3,y-r+4,PALE,false);
    }

    private double artX(double mx) { return (mx-portraitX)*1200/portraitW; }
    private double artY(double my) { return (my-portraitY)*1600/portraitH; }

    private int hitPart(double mx,double my) {
        return projection.rig.hit(artX(mx),artY(my));
    }

    private void drawProjection(GuiGraphics g,int mx,int my,long now) {
        int x=portraitX,y=portraitY,w=portraitW,h=portraitH;
        int hover=hitPart(mx,my);
        boolean stroke=petting && (hover==MiluRig.HEAD || hover==MiluRig.EAR);
        int part=projection.rig.advance(now,artX(mx),artY(my),stroke);
        g.fillGradient(x,y,x+w,y+h,0x001aff8f,0x3423ff8b);
        projection.draw(g,x,y,w,h,.25f+.75f*enterT());
        int scan=y+(int)((now%4800)*h/4800);
        g.fillGradient(x,scan-9,x+w,scan,0x003bff90,0x163bff90);
        g.fill(x,scan,x+w,scan+1,0x353bff90);
        g.fillGradient(4,y+h-32,briefingX-4,y+h+4,0x00030e0c,0xff030e0c);
        g.fill(x+w/6,y+h,x+w*5/6,y+h+1,MINT);
        String line=stroke ? "嗯……" : part!=0 ? REPLIES[part] :
                hover==MiluRig.HEAD ? "按住摸头" : hover!=0 ? "点击互动" : "频道已接通";
        g.drawString(font,"米露",8,height-17,MINT,false);
        label(g,line,35,height-17,briefingX-39,PALE);
    }

    private String briefingResearch() {
        for (TechSnapshot.NodeView n : tech.nodes) {
            if (n == null || n.complete || !n.unlocked) continue;
            if (n.cheque > 0 || n.rp > 0 || n.mat > 0 || n.time > 0) {
                String label = n.name == null || n.name.isBlank() ? n.id : n.name;
                return clip(label, 12);
            }
        }
        if(phases.enabled) return phases.title(phases.current);
        return "待机";
    }

    private String briefingFactory() {
        int busy = 0;
        int total = Math.max(1,tech.lines.size());
        for (TechSnapshot.LineView line : tech.lines) {
            if (line != null && line.busy) busy++;
        }
        return busy + "/" + total + " 运转";
    }

    private void updateResearch() {
        var graph=new java.util.LinkedHashMap<String,List<String>>();
        for(var n:tech.nodes) graph.put(n.id,n.prereqs);
        phases=new ResearchStages(graph,id->tech.node(id).complete);
        if(tech.nodes.isEmpty()) { studies.clear(); studyStage=-1; return; }
        if(studyStage<0 || tech.node(selectedNodeId)==null) browseStage(phases.current);
        studyStage=phases.stage(selectedNodeId);
        filterStudy();
    }

    private void filterStudy() {
        studies.clear();
        for(var n:tech.nodes) if(phases.stage(n.id)==studyStage) studies.add(n);
        studies.sort(java.util.Comparator.comparingInt(n->phases.isCore(n.id)?0:1));
    }

    private void chooseStudy(String id) {
        selectedNodeId=id;
        var recipes=TechCatalog.recipesForTech(id);
        selectedRecipeId=recipes.isEmpty() ? "" : recipes.get(0).id();
        factoryScroll=0;
    }

    private void browseStage(int stage) {
        studyStage=stage;
        studyScroll=0;
        filterStudy();
        if(!studies.isEmpty()) {
            var first=studies.stream().filter(n->n.unlocked && !n.complete).findFirst().orElse(studies.get(0));
            chooseStudy(first.id);
            studyScroll=studies.indexOf(first);
        }
    }

    private String statusOf(TechSnapshot.NodeView n) {
        if(n.complete) return "完成";
        if(!n.unlocked) return phases.stage(n.id)>phases.current ? "未开放" : "缺前置";
        return n.time+n.cheque+n.rp+n.mat>0 ? "研究中" : "可研究";
    }

    private TechSnapshot.NodeView missing(TechSnapshot.NodeView n) {
        for(String id:n.prereqs) {
            var p=tech.node(id);
            if(p!=null && !p.complete) return p;
        }
        return null;
    }

    private int studySplit() { return panelX+Mth.clamp(panelW*26/100,102,255); }
    private int stageWidth() { return (panelW-16)/(phases.enabled ? 4 : 1); }
    private int studyBudget(int bot) { return bot-56; }
    private int studyHeight(int top,int bot) { return Mth.clamp((studyBudget(bot)-top-24)/7,18,37); }
    private int studyRows(int top,int bot) { return Math.max(1,(studyBudget(bot)-top-24)/studyHeight(top,bot)); }

    private void meter(GuiGraphics g,int x,int y,int w,String name,int value,int need,int color) {
        String count=need==0 ? "无需" : value+"/"+need;
        label(g,name,x,y,w-font.width(count)-2,DIM);
        g.drawString(font,count,x+w-font.width(count),y,PALE,false);
        g.fill(x,y+10,x+w,y+12,0xff193d34);
        g.fill(x,y+10,x+(need==0 ? w : (int)(w*Mth.clamp(value/(float)need,0,1))),y+12,color);
    }

    private void fundMissing() {
        var n=tech.node(selectedNodeId);
        if(n==null || !n.unlocked || n.complete) return;
        // Each existing server action takes at most the current shortfall, even if others invested meanwhile.
        if(n.cheque<n.chequeNeed && tech.walletCheque>0)
            RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.FUND,n.id));
        if(n.rp<n.rpNeed && tech.walletRp>0)
            RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.FUND_RP,n.id));
    }

    private void renderStudies(GuiGraphics g,int top,int bot,int mx,int my) {
        int x=panelX+8, right=panelX+panelW-8, split=studySplit();
        int count=phases.enabled ? 4 : 1;
        for(int i=0;i<count;i++) {
            int a=x+i*stageWidth();
            boolean hot=i==studyStage;
            boolean hover=mx>=a && mx<a+stageWidth() && my>=top && my<top+18;
            g.fill(a,top,a+stageWidth()-2,top+18,hot ? 0xff18543e : hover ? 0xff0e372b : 0xff09201a);
            if(i==phases.current) g.fill(a,top+17,a+stageWidth()-2,top+18,MINT);
            label(g,phases.title(i),a+5,top+5,stageWidth()-8,i>phases.current ? DIM : PALE);
        }
        int y=top+23,row=studyHeight(top,bot),rows=studyRows(top,bot);
        studyScroll=Mth.clamp(studyScroll,0,Math.max(0,studies.size()-rows));
        TechSnapshot.NodeView hovered=null;
        for(int i=0;i<rows && i+studyScroll<studies.size();i++) {
            var n=studies.get(i+studyScroll);
            int a=y+i*row;
            boolean selected=n.id.equals(selectedNodeId), core=phases.isCore(n.id);
            boolean hover=mx>=x && mx<split && my>=a && my<a+row;
            if(hover) hovered=n;
            int accent=core ? 0xffffd486 : n.complete ? MINT : n.unlocked ? PALE : DIM;
            g.fill(x,a,split-5,a+row-2,selected ? 0xff18543e : hover ? 0xff123e30 : 0xff09221b);
            g.fill(x,a,x+2,a+row-2,accent);
            float progress=TechBlueprintRenderer.progress(n);
            label(g,n.name,x+6,a+(row>=29 ? 3 : (row-12)/2),split-x-15,accent);
            if(row>=29) {
                String value=Math.round(100*progress)+"%";
                label(g,branchName(n.branch)+" / "+statusOf(n),x+6,a+15,split-x-font.width(value)-18,DIM);
                g.drawString(font,value,split-10-font.width(value),a+15,MINT,false);
            }
            g.fill(x+2,a+row-4,x+2+(int)((split-x-7)*progress),a+row-3,MINT);
        }
        if(studies.size()>rows) {
            int sy=y+row*rows*studyScroll/studies.size();
            g.fill(split-4,sy,split-2,sy+row*rows*rows/studies.size(),MINT);
        }
        var n=tech.node(selectedNodeId);
        if(n==null || phases.stage(n.id)!=studyStage) {
            label(g,"等待科研目录同步…",split+12,y+10,right-split-20,DIM);
            return;
        }
        int w=split-x-11,b=studyBudget(bot);
        g.fill(x,b,split-5,bot,0xff09221b);
        meter(g,x+3,b+5,w,"券",n.cheque,n.chequeNeed,MINT);
        meter(g,x+3,b+22,w,"研发点",n.rp,n.rpNeed,0xff6cd9f4);
        meter(g,x+3,b+39,w,"秒",n.time,n.timeNeed,0xffffcd79);
        TechBlueprintRenderer.render(g,n,split+2,y,right-split-2,bot-y-21);
        var pre=missing(n);
        String hint=pre!=null ? "前置  >  "+pre.name : !n.unlocked ? "需进入时代 "+(studyStage+1)
                : n.complete ? "已完成 · 全服共享" : n.matNeed>0 ? "材料 "+n.mat+"/"+n.matNeed
                : n.questNeed>0 ? questLine(TechCatalog.node(n.id),tech.questFor(n.id)) : phases.summary(phases.current);
        int recipes=TechCatalog.recipesForTech(n.id).size();
        label(g,hint,split+4,bot-12,right-split-(recipes>0 ? 85 : 8),pre!=null ? 0xffffd486 : DIM);
        if(recipes>0) {
            g.fill(right-76,bot-17,right,bot,0xff15513e);
            g.drawCenteredString(font,"工厂  "+recipes+" 项  >",right-38,bot-13,MINT);
        }
        if(hovered!=null || mx>=split && mx<right-76 && my>=bot-17 && my<bot) {
            var h=hovered==null ? n : hovered;
            var lines=new java.util.ArrayList<String>();
            lines.add(branchName(h.branch)+"    "+statusOf(h)+"    "+Math.round(100*TechBlueprintRenderer.progress(h))+"%");
            if(!h.blurb.isBlank()) lines.add(h.blurb);
            for(String id:h.prereqs) {
                var p=tech.node(id);
                if(p!=null) lines.add("前置 "+p.name+" · "+statusOf(p));
            }
            for(var c:h.extraMats) lines.add(itemZh(c.itemId())+" × "+c.count());
            if(h.questNeed>0) lines.add(questLine(TechCatalog.node(h.id),tech.questFor(h.id)));
            RadarGuiTheme.drawTnoTooltip(g,font,mx,my,width,height,h.name,lines.toArray(String[]::new),h.media);
        }
    }

    private boolean clickStudy(double mx,double my,int top,int bot) {
        int x=panelX+8,split=studySplit(),right=panelX+panelW-8;
        if(mx<x || mx>=right || my<top || my>=bot) return false;
        if(my<top+18) {
            browseStage(Math.min(phases.enabled ? 3 : 0,(int)(mx-x)/stageWidth()));
            return true;
        }
        int y=top+23;
        if(my<y) return false;
        if(mx<split) {
            int i=(int)(my-y)/studyHeight(top,bot);
            if(i<studyRows(top,bot) && i+studyScroll<studies.size()) chooseStudy(studies.get(i+studyScroll).id);
            return true;
        }
        var n=tech.node(selectedNodeId);
        if(n==null || phases.stage(n.id)!=studyStage || my<bot-17) return false;
        var pre=missing(n);
        if(mx>=right-76 && !TechCatalog.recipesForTech(n.id).isEmpty()) {
            chooseStudy(n.id);
            factoryShowAll=false;
            setTab(HallTab.FACTORY);
        } else if(pre!=null) {
            browseStage(phases.stage(pre.id));
            chooseStudy(pre.id);
            studyScroll=studies.indexOf(pre);
        }
        return true;
    }

    private void renderTech(GuiGraphics g, int contentTop, int contentBot, int mx, int my) {
        var selected=tech.node(selectedNodeId);
        boolean can=selected!=null && selected.unlocked && !selected.complete
                && (treeView || phases.stage(selected.id)==studyStage);
        btnFund.active=can && selected.cheque<selected.chequeNeed;
        btnFundRp.active=can && selected.rp<selected.rpNeed;
        btnFill.active=can && (selected.cheque<selected.chequeNeed && tech.walletCheque>0
                || selected.rp<selected.rpNeed && tech.walletRp>0);
        btnFundItems.active=can && selected.mat<selected.matNeed;
        if(!treeView) {
            renderStudies(g,contentTop,contentBot,mx,my);
            return;
        }
        renderTree(g,mx,my);
    }

    private final java.util.List<String> branches=new java.util.ArrayList<>();
    private ResearchLayout diagram;
    private String branch="";
    private boolean centerTree=true;
    private static final int PITCH=128, ROW=46, CARD=104, HIGH=32;

    private static String branchName(String s) {
        return switch(s) {
            case "industry" -> "工业";
            case "field" -> "工具";
            case "vehicle" -> "载具";
            case "radar" -> "雷达防空";
            case "aviation" -> "航空对地";
            case "naval" -> "海军远程";
            case "ground" -> "陆战工程";
            case "ecm" -> "电子战";
            case "missile" -> "导弹";
            case "bomb" -> "航弹";
            default -> "扩展";
        };
    }

    private void rebuildTree() {
        branches.clear();
        for (var n:tech.nodes) {
            String group=branchName(n.branch);
            if(!branches.contains(group)) branches.add(group);
        }
        var order=List.of("工业","雷达防空","航空对地","海军远程","陆战工程","工具","载具","电子战","导弹","航弹","扩展");
        branches.sort(java.util.Comparator.comparingInt(order::indexOf));
        var selected=tech.node(selectedNodeId);
        String next=selected==null ? "" : branchName(selected.branch);
        if(!next.equals(branch)) centerTree=true;
        branch=next;
        var graph=new java.util.LinkedHashMap<String,List<String>>();
        for(var n:tech.nodes) if(branchName(n.branch).equals(branch)) graph.put(n.id,n.prereqs);
        diagram=new ResearchLayout(graph,phases);
    }

    private void focusTree(String id) {
        chooseStudy(id);
        studyStage=phases.stage(id);
        filterStudy();
        rebuildTree();
        centerTree=true;
    }

    private int tabWidth() { return (panelW-16)/(branches.size()+1); }
    private int treeTop() { return panelY+48; }
    private int treeBottom() { return panelY+panelH-28-treeHFooter(); }
    private int treeX() { return panelX+8; }
    private int treeW() { return panelW-16; }
    private int treeH() { return treeBottom()-treeTop(); }
    private int mapX(String id) { return diagram.columns.get(id)*PITCH; }
    private int mapY(String id) { return diagram.halfRows.get(id)*ROW/2; }

    private static int constrain(int pan,int view,int extent) {
        return extent+12<=view ? (view-extent)/2 : Mth.clamp(pan,view-extent-6,6);
    }

    private void clampTechPan() {
        if(diagram==null || diagram.columns.isEmpty()) return;
        if(centerTree && diagram.columns.containsKey(selectedNodeId)) {
            techPanX=Math.round(treeW()/2f-(mapX(selectedNodeId)+CARD/2)*techZoom);
            techPanY=Math.round(treeH()/2f-(mapY(selectedNodeId)+HIGH/2)*techZoom);
            centerTree=false;
        }
        techPanX=constrain(techPanX,treeW(),Math.round(((diagram.width-1)*PITCH+CARD)*techZoom));
        techPanY=constrain(techPanY,treeH(),Math.round(((diagram.height-1)*ROW+HIGH)*techZoom));
    }

    private void applyTechZoom(double mx,double my,double delta) {
        if (delta==0 || my<treeTop() || my>=treeBottom()) return;
        float next=Mth.clamp(techZoom*(delta>0 ? 1.12f : 1/1.12f),.62f,1.65f);
        double ratio=next/techZoom;
        techPanX=(int)Math.round(mx-treeX()-(mx-treeX()-techPanX)*ratio);
        techPanY=(int)Math.round(my-treeTop()-(my-treeTop()-techPanY)*ratio);
        techZoom=next;
        clampTechPan();
    }

    private String treeHit(double mx,double my) {
        if(mx<treeX() || mx>=treeX()+treeW() || my<treeTop() || my>=treeBottom()) return null;
        double x=(mx-treeX()-techPanX)/techZoom, y=(my-treeTop()-techPanY)/techZoom;
        for(String id:diagram.columns.keySet())
            if(x>=mapX(id) && x<mapX(id)+CARD && y>=mapY(id) && y<mapY(id)+HIGH) return id;
        return null;
    }

    private void treeEdge(GuiGraphics g,String parent,String child,boolean lit) {
        int x=mapX(parent)+CARD,y=mapY(parent)+HIGH/2;
        int u=mapX(child),v=mapY(child)+HIGH/2;
        // Long links rise to the shared gutter even when both cards are below the viewport.
        if(u<=x || u*techZoom+techPanX<0 || x*techZoom+techPanX>treeW()
                || (Math.max(y,v)+2)*techZoom+techPanY<0
                || (u-x>PITCH ? -5 : Math.min(y,v)-1)*techZoom+techPanY>treeH()) return;
        int color=lit ? 0xff86ffc1 : 0xff31604f;
        int join=x+10;
        g.fill(x,y,join+1,y+1,color);
        if(u-x>PITCH) {
            // Route long links above intermediate cards, on a shared gutter.
            int lane=-5;
            g.fill(join,lane,join+1,y+1,color);
            g.fill(join,lane,u-9,lane+1,color);
            join=u-10;
            y=lane;
        }
        g.fill(join,Math.min(y,v),join+1,Math.max(y,v)+1,color);
        g.fill(join,v,u,v+1,color);
        g.fill(u-4,v-1,u-2,v+2,color);
    }

    private void renderTree(GuiGraphics g,int mx,int my) {
        if(diagram==null) rebuildTree();
        clampTechPan();
        int x=treeX(), top=treeTop(), bot=treeBottom();
        for(int i=0;i<=branches.size();i++) {
            int a=x+i*tabWidth();
            String name=i==branches.size() ? "定位" : branches.get(i);
            boolean on=name.equals(branch);
            boolean hover=mx>=a && mx<a+tabWidth() && my>=top-22 && my<top;
            g.fill(a,top-22,a+tabWidth()-2,top-4,on ? 0xff226347 : hover ? 0xff194639 : 0xff0b2923);
            if(on) g.fill(a,top-5,a+tabWidth()-2,top-3,MINT);
            g.drawCenteredString(font,name,a+tabWidth()/2,top-17,on ? PALE : DIM);
        }
        g.enableScissor(x,top,x+treeW(),bot);
        g.drawManaged(() -> {
            g.fill(x,top,x+treeW(),bot,0xff041511);
            for(int a=x+Math.floorMod(techPanX,18);a<x+treeW();a+=18)
                g.fill(a,top,a+1,bot,0xff0b271f);
            for(int b=top+Math.floorMod(techPanY,18);b<bot;b+=18) g.fill(x,b,x+treeW(),b+1,0xff0b271f);
        });
        String hover=treeHit(mx,my), focus=hover==null ? selectedNodeId : hover;
        g.pose().pushPose();
        g.pose().translate(x+techPanX,top+techPanY,0);
        g.pose().scale(techZoom,techZoom,1);
        g.drawManaged(() -> {
            for(int pass=0;pass<2;pass++) for(String id:diagram.columns.keySet()) {
                for(String pre:tech.node(id).prereqs) {
                    boolean lit=id.equals(focus)||pre.equals(focus);
                    if(diagram.columns.containsKey(pre) && lit==(pass==1)) treeEdge(g,pre,id,lit);
                }
            }
        });
        for(String id:diagram.columns.keySet()) {
            var n=tech.node(id);
            int a=mapX(id), b=mapY(id);
            if((a+CARD)*techZoom+techPanX<0 || a*techZoom+techPanX>treeW()
                    || (b+HIGH)*techZoom+techPanY<0 || b*techZoom+techPanY>treeH()) continue;
            boolean selected=id.equals(selectedNodeId);
            int tint=n.complete ? MINT : !n.unlocked ? 0xff73958d : phases.isCore(id) ? 0xffffcc76 : 0xff82dfff;
            g.drawManaged(() -> {
                g.fill(a,b,a+CARD,b+HIGH,selected ? MINT : id.equals(hover) ? PALE : 0xff285145);
                g.fill(a+1,b+1,a+CARD-1,b+HIGH-1,selected ? 0xff144d37 : n.unlocked ? 0xff0d2c25 : 0xff091c19);
                g.fill(a,b,a+3,b+HIGH,tint);
            });
            blitTechIcon(g,id,a+6,b+7,1.1f);
            label(g,n.name,a+28,b+5,CARD-31,n.unlocked ? PALE : DIM);
            label(g,(phases.stage(id)+1)+(phases.isCore(id) ? " 核心 " : "  ")+statusOf(n),a+28,b+18,CARD-31,tint);
            if(n.time>0 && n.timeNeed>0) g.fill(a,b+HIGH-2,a+Math.min(CARD,Math.round(CARD*n.time/(float)n.timeNeed)),b+HIGH,tint);
        }
        g.pose().popPose();
        g.disableScissor();
        var n=tech.node(selectedNodeId);
        if(n==null) return;
        var pre=missing(n);
        if(pre==null && !n.prereqs.isEmpty()) pre=tech.node(n.prereqs.get(0));
        int end=x+treeW();
        g.fill(x,bot+2,end,bot+treeHFooter(),0xff0c2821);
        label(g,n.name+"  /  "+statusOf(n),x+6,bot+7,treeW()-119,PALE);
        var recipes=TechCatalog.recipesForTech(n.id);
        if(!recipes.isEmpty()) {
            g.fill(end-102,bot+5,end-3,bot+20,0xff18543e);
            g.drawCenteredString(font,"工厂配方  "+recipes.size()+"  >",end-52,bot+8,MINT);
        }
        String info="券 "+n.cheque+"/"+n.chequeNeed+"   点 "+n.rp+"/"+n.rpNeed+"   剩余 "+TechCatalog.formatSec(Math.max(0,n.timeNeed-n.time));
        if(n.matNeed>0) info+="   料 "+n.mat+"/"+n.matNeed;
        if(n.questNeed>0) info+="   任务 "+n.quest+"/"+n.questNeed;
        label(g,info,x+6,bot+21,treeW()-10,DIM);
        label(g,pre==null ? "起始研究" : "前置  >  "+pre.name+"  ·  "+branchName(pre.branch),x+6,bot+33,treeW()-10,pre==null ? DIM : 0xffffd38c);
        if(treeHFooter()>44) {
            int help=treeW()>470 ? 158 : 0;
            label(g,n.blurb,x+6,bot+46,treeW()-10-help,DIM);
            if(help>0) label(g,"拖动画布  /  滚轮缩放",end-help,bot+46,help-4,DIM);
        }
        if(hover!=null) {
            var hn=tech.node(hover);
            var lines=new java.util.ArrayList<String>();
            lines.add(phases.title(phases.stage(hover))+"   "+statusOf(hn));
            for(String id:hn.prereqs) if(tech.node(id)!=null) lines.add("前置 "+tech.node(id).name+" · "+statusOf(tech.node(id)));
            for(var cost:hn.extraMats) lines.add(itemZh(cost.itemId())+" × "+cost.count());
            if(hn.questNeed>0) lines.add(questLine(TechCatalog.node(hover),tech.questFor(hover)));
            var list=TechCatalog.recipesForTech(hover);
            for(int i=0;i<Math.min(4,list.size());i++) lines.add("· "+list.get(i).name());
            if(list.size()>4) lines.add("共 "+list.size()+" 项，点击工厂配方查看");
            RadarGuiTheme.drawTnoTooltip(g,font,mx,my,width,height,hn.name,lines.toArray(String[]::new),hn.media);
        }
    }

    private int treeHFooter() { return panelH<215 ? 44 : 61; }

    private boolean clickTree(double mx,double my) {
        if(diagram==null || mx<treeX() || mx>=treeX()+treeW()) return false;
        if(my>=treeTop()-22 && my<treeTop()) {
            int index=(int)(mx-treeX())/tabWidth();
            if(index>=branches.size()) {
                techZoom=1;
                centerTree=true;
            } else {
                String group=branches.get(index);
                var choices=tech.nodes.stream().filter(n->branchName(n.branch).equals(group)).toList();
                focusTree(choices.stream().filter(n->n.unlocked&&!n.complete).findFirst().orElse(choices.get(0)).id);
            }
            return true;
        }
        if(my>=treeTop() && my<treeBottom()) {
            String id=treeHit(mx,my);
            if(id!=null) chooseStudy(id);
            else {
                techDrag=true;
                techDragMx=mx;
                techDragMy=my;
            }
            return true;
        }
        var n=tech.node(selectedNodeId);
        if(n==null) return false;
        if(my>=treeBottom()+32 && my<treeBottom()+45) {
            var pre=missing(n);
            if(pre==null && !n.prereqs.isEmpty()) pre=tech.node(n.prereqs.get(0));
            if(pre!=null) focusTree(pre.id);
            return true;
        }
        if(my>=treeBottom()+5 && my<treeBottom()+20 && mx>=treeX()+treeW()-102
                && !TechCatalog.recipesForTech(n.id).isEmpty()) {
            chooseStudy(n.id);
            factoryShowAll=false;
            setTab(HallTab.FACTORY);
            return true;
        }
        return false;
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
        for (int i = 0; i < tech.lines.size(); i++) {
            TechSnapshot.LineView line = i < tech.lines.size() ? tech.lines.get(i) : null;
            if (line == null || (!line.busy && line.outputReady <= 0)) idle++;
            else if (line.outputReady > 0) ready++;
            else busy++;
        }
        int tileW = Math.max(86, (panelW - 48) / 3);
        int tileH = 32;
        RadarGuiTheme.drawMetricTile(g, font, panelX + 10, contentTop + 4, tileW, tileH,
                "空闲", idle + "/" + Math.max(1,tech.lines.size()), RadarGuiTheme.C_MUTED);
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
                String time = unlocked ? TechCatalog.formatSecShort(rec.seconds() * (tech.lines.size()==1?2:1)) : "锁定";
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
            int totalSec = selRec.seconds() * factoryQty * (tech.lines.size()==1?2:1);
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
        for (int i = 0; i < tech.lines.size(); i++) {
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
                    int total = Math.max(1, rec.seconds() * 20 * batches * (tech.lines.size()==1?2:1));
                    prog = Math.max(0,1f - line.ticksLeft / (float) total);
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

    private List<TechCatalog.Recipe> factoryRecipes() {
        if (factoryShowAll) return TechCatalog.recipes();
        return TechCatalog.recipesForTech(selectedNodeId);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if(tab==HallTab.HALL) {
            if(button==0) clickAt=net.minecraft.Util.getMillis();
            if(cutscene.playing()) {
                if(button==0) cutscene.finish();
                return true;
            }
            if(!quickList && !toggleList.isMouseOver(mx,my)) {
                var target=desk.hit(mx,my);
                if(target==null || button!=0 && !(button==1 && target==HallDeskHotspot.TERMINAL)) return false;
                activate(target,button==1);
                return true;
            }
        }
        if (super.mouseClicked(mx, my, button)) return true;
        if (button != 0) return false;
        if (tab == HallTab.HALL) {
            if(!quickList) return false;
            int part = hitPart(mx, my);
            if (part == 0) return false;
            projection.rig.touch(part,artX(mx));
            petting=part==MiluRig.HEAD || part==MiluRig.EAR;
            return true;
        }
        int contentTop = panelY + 26;
        int contentBot = panelY + panelH - 28;
        if (tab == HallTab.CONTRACTS) {
            return clickContractTab(mx, my, contentTop, contentBot);
        }
        if (tab == HallTab.TECH) {
            if(!treeView) return clickStudy(mx,my,contentTop,contentBot);
            return clickTree(mx,my);
        }
        if (tab == HallTab.FACTORY) {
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
                for (int i = 0; i < tech.lines.size(); i++) {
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
        if (tab == HallTab.FACTORY && factoryQtyDrag && button == 0) {
            applyFactoryQty(mx);
            return true;
        }
        if (tab == HallTab.TECH && treeView && techDrag && button == 0) {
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
        if (button == 0) petting=false;
        techDrag = false;
        factoryQtyDrag = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        int contentTop = panelY + 26;
        int contentBot = panelY + panelH - 28;
        if (tab == HallTab.TECH && mx >= panelX && mx <= panelX + panelW && my >= contentTop && my <= contentBot) {
            if(!treeView) {
                studyScroll=Mth.clamp(studyScroll-(int)Math.signum(delta),0,
                        Math.max(0,studies.size()-studyRows(contentTop,contentBot)));
                return true;
            }
            if (Screen.hasShiftDown()) {
                int step = (int) Math.round(delta * 36);
                techPanX += step;
            } else {
                applyTechZoom(mx, my, delta);
            }
            return true;
        }
        if (tab == HallTab.FACTORY && mx >= panelX && mx <= panelX + panelW && my >= contentTop && my <= contentBot) {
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
