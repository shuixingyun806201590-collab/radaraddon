package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.campaign.client.HallSituation;
import com.yourname.radaraddon.campaign.client.HallDeskIntel;
import com.yourname.radaraddon.campaign.client.OperationView;
import com.yourname.radaraddon.client.lesson.GalLessonClient;
import org.lwjgl.glfw.GLFW;
import com.yourname.radaraddon.client.ReconPhotoTextures;
import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.CompanySnapshot;
import com.yourname.radaraddon.company.strike.StrikeContractData;
import com.yourname.radaraddon.company.tech.TechCatalog;
import com.yourname.radaraddon.company.tech.ResearchStages;
import com.yourname.radaraddon.company.tech.ResearchLayout;
import com.yourname.radaraddon.company.tech.TechSnapshot;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.economy.CommodityIds;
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

    private final HallMilu milu=new HallMilu();
    private final CameraRig camera=new CameraRig();
    private final SpriteSheetPlayer operator=new SpriteSheetPlayer();
    private HallCanvas view;
    private boolean factoryRequested,returning;
    private HallInbox inbox=new HallInbox(false,false,-1);
    private HallCanvas desk;
    private boolean quickList, powered;
    private long clickAt=-1000;
    private Button toggleList,btnFill;
    private int lastAlert,deskTicks;
    private HallDeskHotspot lastHover;
    private long hintUntil;

    static final String EMPTY_OFFERS = "本日暂无任务，请等待下一次自动刷新";

    private CompanySnapshot snap;
    private TechSnapshot tech = new TechSnapshot();
    private final BlockPos hallPos;
    private HallTab tab = HallTab.HALL;
    private int selectedContact;
    private final HallOrderBook orders=new HallOrderBook();
    private HallDossier dossier;
    private final HallDossierFlipAnim flip=new HallDossierFlipAnim();
    private int contactScroll;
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
    private final com.yourname.radaraddon.factory.client.FactoryPanel factoryPanel=
            new com.yourname.radaraddon.factory.client.FactoryPanel();

    public void applyFactory(BlockPos pos,net.minecraft.nbt.CompoundTag data,String message) {
        if(tab==HallTab.FACTORY && hallPos.equals(pos)) factoryPanel.update(data,message);
    }

    private int railX;
    private int panelX, panelY, panelW, panelH;
    private HallTerminalButton railTalk, railTech, railFactory, railNews, railContracts, railOperations;
    private Button btnBack;
    private String claimFeedback = "";
    private int feedbackTicks;
    private Button btnFund, btnFundRp, btnFundItems, btnDeliver;
    private int contractTick;

    public CompanyHallScreen(CompanySnapshot snapshot, BlockPos hallPos) {
        super(Component.literal("呼叫电台"));
        readSnapshot(snapshot);
        this.hallPos = hallPos == null ? BlockPos.ZERO : hallPos.immutable();
    }

    public void applySnapshot(CompanySnapshot s) {
        readSnapshot(s);
    }

    private void readSnapshot(CompanySnapshot s) {
        this.snap = s == null ? new CompanySnapshot() : s;
        if (!snap.claimFeedback.isEmpty()) {
            claimFeedback = snap.claimFeedback;
            feedbackTicks = 80;
        }
        for (CompanyContract c : snap.contracts) {
            if (c.strike != null && c.strike.photo != null && c.strike.photo.length > 0) ReconPhotoTextures.remember(c.id, c.strike.photo);
        }
        for (var m:snap.missions) {
            if (m.strike!=null && m.strike.photo!=null && m.strike.photo.length>0)
                ReconPhotoTextures.remember(m.id,m.strike.photo);
        }
        if (selectedContact >= snap.contacts.size()) selectedContact = 0;
        orders.update(snap);
        if (dossier!=null) dossier.update();
    }

    public void applyTech(TechSnapshot s) {
        this.tech = s == null ? new TechSnapshot() : s;
        this.tech.installClientCatalog();
        updateResearch();
        rebuildTree();
        if (tech.node(selectedNodeId) == null && !tech.nodes.isEmpty()) {
            selectedNodeId = tech.nodes.get(0).id;
        }
    }

    private CompanyHallActionPacket act(CompanyHallActionPacket.Action action, UUID target, int i, String s) {
        return new CompanyHallActionPacket(action, target, i, s, hallPos);
    }

    private TechActionPacket techAct(TechActionPacket.Op op, String id) {
        return new TechActionPacket(op,id,hallPos,1);
    }

    private void layout() {
        int lb = RadarGuiTheme.letterboxH(height);
        if (tab == HallTab.HALL) {
            if(desk==null || desk.width()!=width || desk.height()!=height) desk=HallCanvas.fit(width,height);
            railX=width-Mth.clamp(width/4,94,224)-8;
            panelX=panelY=panelW=panelH=0;
        } else {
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
        layout();
        view=desk;
        if(returning && tab==HallTab.HALL) {
            camera.pull(net.minecraft.Util.getMillis());
            returning=false;
        }
        setFocused(null);
        centerTree=true;
        clearWidgets();
        if (tab==HallTab.CONTRACTS) {
            dossier=new HallDossier(this,orders,font,width,height,flip);
            for (var button:dossier.buttons) addRenderableWidget(button);
            cursorMode(false);
            return;
        }
        dossier=null;

        int pitch = (height - 49) / 7;
        int railY = 28 + (height - 49 - pitch * 7) / 2;
        int rowH = pitch - Math.min(6, pitch / 8);
        int w = width - railX - 8;
        railTalk = addRenderableWidget(new HallTerminalButton(railX, railY, w, rowH, 0, "对话", "CHANNEL 07", b -> playTalk()));
        railTech = addRenderableWidget(new HallTerminalButton(railX, railY+pitch, w, rowH, 1, "科技", "RESEARCH", b -> activate(HallDeskHotspot.TERMINAL,false)));
        railFactory = addRenderableWidget(new HallTerminalButton(railX, railY+pitch*2, w, rowH, 2, "工厂", "PRODUCTION", b -> activate(HallDeskHotspot.TERMINAL,true)));
        railNews = addRenderableWidget(new HallTerminalButton(railX, railY+pitch*3, w, rowH, 3, "日报", "DAILY", b -> activate(HallDeskHotspot.NEWS,false)));
        railContracts = addRenderableWidget(new HallTerminalButton(railX, railY+pitch*4, w, rowH, 4, "每日任务", "07-OPS", b -> activate(HallDeskHotspot.FOLDER,false)));
        railOperations = addRenderableWidget(new HallTerminalButton(railX, railY+pitch*5, w, rowH, 5, "战略计划", "OPERATIONS", b -> activate(HallDeskHotspot.MAP,false)));
        addRenderableWidget(new HallTerminalButton(railX,railY+pitch*6,w,rowH,6,"教程","MANUAL",
                b->GalLessonClient.open("lesson:radar_station"))).visible=tab==HallTab.HALL && quickList;
        toggleList=addRenderableWidget(new RadarGuiTheme.StyledButton(width-63,height-18,56,15,
                Component.literal(quickList ? "回指挥室" : "快捷列表"), b->toggleQuickList()));

        btnBack = addRenderableWidget(new RadarGuiTheme.StyledButton(
                Math.max(panelX + 8, panelX + panelW - 64), panelY + 2, 52, 14, Component.literal("← 大厅"), b -> setTab(HallTab.HALL)));

        if(tab==HallTab.HALL) {
            if(!powered) { HallAudio.POWER.play(); powered=true; }
            inbox=HallInbox.read(snap);
            syncHall();
            dailyReport();
        }
        rebuildActions();
        cursorMode(tab==HallTab.HALL);
    }

    private void cursorMode(boolean hidden) {
        GLFW.glfwSetInputMode(minecraft.getWindow().getWindow(),GLFW.GLFW_CURSOR,
                hidden ? GLFW.GLFW_CURSOR_HIDDEN : GLFW.GLFW_CURSOR_NORMAL);
    }

    @Override public void removed() {
        returning=camera.held() && tab==HallTab.HALL;
        cursorMode(false);
        super.removed();
    }

    private void toggleQuickList() {
        quickList=!quickList;
        init();
    }

    private void dailyReport() {
        if(minecraft.level==null) return;
        if(FieldDispatchClient.checkDay(hallPos,minecraft.level.getDayTime())) {
            OperationView.poll();
            if(deskTicks>0) HallAudio.RADAR.play();
        }
    }

    private void activate(HallDeskHotspot target,boolean factory) {
        if(camera.active()) return;
        if(target==HallDeskHotspot.MILU) { FieldDispatchClient.milu(); playTalk(); return; }
        if(!camera.push(target,net.minecraft.Util.getMillis())) return;
        factoryRequested=factory;
        if(quickList) {
            quickList=false;
            for(var child:children()) if(child instanceof HallTerminalButton button) button.visible=false;
            toggleList.setMessage(Component.literal("快捷列表"));
        }
        setFocused(null);
        toggleList.visible=false;
        switch(target) {
            case TERMINAL -> HallAudio.TERMINAL.play();
            case MAP -> HallAudio.MAP.play();
            case NEWS -> HallAudio.FAX.play();
            default -> { }
        }
    }

    private void arrive(HallDeskHotspot target,long now) {
        switch(target) {
            case TERMINAL -> setTab(factoryRequested ? HallTab.FACTORY : HallTab.TECH);
            case FOLDER -> {
                HallAudio.FOLDER.play();
                flip.start(now,snap.missionBoardDay,snap.pendingFlipAnim,snap.carriedOver);
                setTab(HallTab.CONTRACTS);
            }
            case MAP -> minecraft.setScreen(new com.yourname.radaraddon.campaign.client.OperationScreen(this,hallPos));
            case NEWS -> minecraft.setScreen(new FieldDispatchScreen(this));
            default -> camera.pull(now);
        }
    }

    @Override public boolean keyPressed(int key,int scan,int mods) {
        if (tab==HallTab.CONTRACTS) {
            if (key==GLFW.GLFW_KEY_ESCAPE && dossier.dismissPrint()) return true;
            if (flip.active()) {
                if (key==GLFW.GLFW_KEY_SPACE || key==GLFW.GLFW_KEY_ESCAPE) finishFlip();
                if (key!=GLFW.GLFW_KEY_ESCAPE) return true;
            }
        }
        if(getFocused()!=null && !children().contains(getFocused())) setFocused(null);
        if(tab==HallTab.HALL && camera.active()) {
            if(key==GLFW.GLFW_KEY_ESCAPE) {
                camera.pull(net.minecraft.Util.getMillis());
            }
            return true;
        }
        if(key==GLFW.GLFW_KEY_ESCAPE) {
            if(tab!=HallTab.HALL) { setTab(HallTab.HALL); return true; }
            if(quickList) { toggleQuickList(); return true; }
        }
        return super.keyPressed(key,scan,mods);
    }

    void dispatchTimeout() { HallAudio.GLITCH.play(); }

    private void syncHall() {
        RadarAddonNetwork.sendToServer(techAct(TechActionPacket.Op.REFRESH, ""));
        RadarAddonNetwork.sendToServer(act(CompanyHallActionPacket.Action.REFRESH, null, 0, ""));
    }

    private void setTab(HallTab t) {
        if(t==HallTab.HALL) camera.pull(net.minecraft.Util.getMillis());
        if(t==HallTab.FACTORY) factoryPanel.enter(hallPos,tab==HallTab.TECH?selectedRecipeId:"");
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
        boolean home = tab == HallTab.HALL;
        boolean shortcuts=home && quickList;
        railTalk.visible=railTech.visible=railFactory.visible=railContracts.visible=shortcuts;
        railNews.visible=railOperations.visible=shortcuts;
        btnBack.visible=!home && tab!=HallTab.FACTORY;
        toggleList.visible=home && !camera.active();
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
        }
    }

    private void removeIfPresent(Button b) {
        if (b != null) removeWidget(b);
    }

    private TaovFactionBridge.Contact selectedContactObj() {
        if (snap.contacts.isEmpty()) return null;
        int i = Math.max(0, Math.min(selectedContact, snap.contacts.size() - 1));
        return snap.contacts.get(i);
    }

    @Override
    public void tick() {
        if(tab==HallTab.FACTORY) factoryPanel.tick();
        super.tick();
        if(tab==HallTab.HALL) {
            inbox=HallInbox.read(snap);
            dailyReport();
            if(++deskTicks%40==0)
                RadarAddonNetwork.sendToServer(act(CompanyHallActionPacket.Action.REFRESH,null,2,""));
        }
        if (feedbackTicks > 0) feedbackTicks--;
        if (tab == HallTab.CONTRACTS) {
            orders.tick();
            checkFlip();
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
        if(tab==HallTab.FACTORY) {
            factoryPanel.draw(this,g,tech,width,height,mx,my,()->setTab(HallTab.HALL));
            return;
        }
        layout();
        if (tab == HallTab.HALL) {
            renderDesk(g,mx,my);
            if(camera.active()) {
                long now=net.minecraft.Util.getMillis();
                var next=camera.dispatch(now);
                if(next!=null) arrive(next,now);
                return;
            }
        } else if (tab==HallTab.CONTRACTS) {
            checkFlip();
            dossier.render(g,width,height,mx,my,feedbackTicks>0 ? claimFeedback : "");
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
            chipRight -= RadarGuiTheme.drawResourceChip(g, font, "研发点 ", String.valueOf(tech.walletRp), chipRight, chipY);
            RadarGuiTheme.drawResourceChip(g, font, "绿宝石券 ", String.valueOf(tech.walletCheque), chipRight, chipY);
            String en = "WORLD TECH  //  TREE";
            String zh = "全服科技";
            RadarGuiTheme.drawEpicPanel(g, panelX, panelY, panelW, panelH, en, zh, font);
            int contentTop = panelY + 26;
            int contentBot = panelY + panelH - 28;
            switch (tab) {
                case TECH -> renderTech(g, contentTop, contentBot, mx, my);
                default -> {
                }
            }
        }
        super.render(g, mx, my, pt);
        if(tab==HallTab.HALL) {
            var target=quickList?null:view.hit(mx,my);
            boolean hot=(target!=null && target!=HallDeskHotspot.RADAR) || getChildAt(mx,my).isPresent();
            HallDeskArt.cursor(g,mx,my,HallDeskArt.MINT,hot,net.minecraft.Util.getMillis()-clickAt);
        }
        if(tab==HallTab.TECH && btnFill.isHovered())
            g.renderTooltip(font,Component.literal("按缺口投入背包里的券和研发点，材料需单独投入。"),mx,my);
    }

    private static final int MINT = 0xff71ffb2, PALE = 0xffdaffeb, DIM = 0xff86b9a2;

    private void label(GuiGraphics g, String value, int x, int y, int limit, int color) {
        String fit = font.width(value) <= limit ? value : font.plainSubstrByWidth(value, Math.max(0,limit-9))+"…";
        g.drawString(font,fit,x,y,color,false);
    }

    private void renderDesk(GuiGraphics g,int mx,int my) {
        long now=net.minecraft.Util.getMillis();
        var intel=HallDeskIntel.current();
        var report=HallSituation.current();
        view=camera.view(desk,mx,my,now);
        toggleList.visible=!camera.active();
        var hover=camera.active() || quickList || toggleList.isMouseOver(mx,my) ? null : view.hit(mx,my);
        camera.hover(hover,now);
        if(hover!=lastHover) {
            lastHover=hover;
            hintUntil=now+2200;
        }
        boolean hint=hover!=null && now<hintUntil;
        boolean urgent=inbox.urgent() || intel.buffExpiring();
        boolean alarm=urgent || intel.shortage() || intel.justLost() || intel.counterattack()
                || intel.alert()>0 && !"车队".equals(report.marker());
        int alert=alarm ? Math.max(1,intel.alert()) : 0;
        if(alert>lastAlert) HallAudio.ALERT.play();
        lastAlert=alert;
        String line;
        if(hint && hover==HallDeskHotspot.FOLDER && inbox.claimable()) line="每日任务的奖金已经备好，打开档案夹领取吧。";
        else if(hint && hover==HallDeskHotspot.FOLDER && inbox.special()) line="有份每日任务等你签字，目标资料夹在里面。";
        else if(hint && hover==HallDeskHotspot.NEWS && inbox.unread()) line="今天的后方日报送到了，看看头版吧。";
        else if(hint) line=hover.hint;
        else if(urgent) line="行动时限快到了，请尽快核对目标。";
        else if(intel.justLost()) line="刚收到失守报告，先看一眼作战图。";
        else if(intel.shortage()) line="敌方工兵补给点已停摆，我标在图上了。";
        else if(intel.counterattack()) line="敌军开始反推了，留意城防。";
        else if(!report.text().isBlank() && alert>0) line=report.text();
        else if(hover!=null && hover!=HallDeskHotspot.MILU) line=hover.hint;
        else if(inbox.claimable()) line="每日任务有奖金待领，左手边的档案夹里有结算单。";
        else if(inbox.special()) line="有份每日任务，左手边的档案夹里有详情。";
        else if(inbox.unread()) line="新一期后方日报到了。";
        else if(intel.capitalReady()) line="外围城市已拿下，下一站就是首都。";
        else if(snap.pendingMoney>0 || snap.pendingRp>0) line="有战役奖励待领，翻开左边的文件夹吧。";
        else if(!report.text().isBlank() && report.focus()!=null) line=report.text();
        else line="七号电台接通。指挥官，今天从哪里开始？";
        String typed=milu.type(line,now);
        SpriteSheetPlayer.Action action;
        if(camera.pushing() && camera.target()==HallDeskHotspot.TERMINAL) action=SpriteSheetPlayer.Action.FOCUS_LEFT;
        else if(camera.pushing() && camera.target()==HallDeskHotspot.MAP) action=SpriteSheetPlayer.Action.FOCUS_MAP;
        else if(alarm) action=SpriteSheetPlayer.Action.ALERT;
        else if(!camera.active() && milu.speaking(now)) action=SpriteSheetPlayer.Action.TALK;
        else action=SpriteSheetPlayer.Action.IDLE;
        operator.update(action,now);
        HallDeskArt.render(g,view,hover,now,tech,intel,inbox,operator,camera,typed,alert);
        if(quickList) {
            g.fill(railX-5,22,width-4,height-23,0xf004100c);
            railContracts.alert=inbox.special() || inbox.claimable() || inbox.urgent() || snap.pendingMoney>0 || snap.pendingRp>0;
            railNews.alert=inbox.unread();
        }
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
        meter(g,x+3,b+39,w,"秒",n.time,n.displayedTimeNeed(),0xffffcd79);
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
            case "army_logistics" -> "陆军后勤";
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
            if(n.time>0 && n.displayedTimeNeed()>0) g.fill(a,b+HIGH-2,a+Math.min(CARD,Math.round(CARD*n.time/(float)n.displayedTimeNeed())),b+HIGH,tint);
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
        String info="券 "+n.cheque+"/"+n.chequeNeed+"   点 "+n.rp+"/"+n.rpNeed+"   剩余 "+TechCatalog.formatSec(Math.max(0,n.displayedTimeNeed()-n.time));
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

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (tab==HallTab.CONTRACTS && button==0) {
            if (flip.active()) { finishFlip(); return true; }
            if (dossier.dismissPrint()) return true;
        }
        if(tab==HallTab.FACTORY) return factoryPanel.click(mx,my,button);
        if(tab==HallTab.HALL) {
            if(camera.active()) return true;
            if(!quickList && !toggleList.isMouseOver(mx,my)) {
                var target=view.hit(mx,my);
                if(target==HallDeskHotspot.RADAR) return true; // display only, no click feedback or request
                if(target==null || button!=0 && !(button==1 && target==HallDeskHotspot.TERMINAL)) return false;
                if(button==0) clickAt=net.minecraft.Util.getMillis();
                activate(target,button==1);
                return true;
            }
            if(button==0) clickAt=net.minecraft.Util.getMillis();
        }
        if (super.mouseClicked(mx, my, button)) return true;
        if (button != 0) return false;
        if (tab == HallTab.HALL) {
            if(quickList && mx<railX) toggleQuickList();
            return true;
        }
        int contentTop = panelY + 26;
        int contentBot = panelY + panelH - 28;
        if (tab == HallTab.CONTRACTS) {
            setFocused(null);
            return dossier.click(mx,my);
        }
        if (tab == HallTab.TECH) {
            if(!treeView) return clickStudy(mx,my,contentTop,contentBot);
            return clickTree(mx,my);
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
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
        techDrag = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if(tab==HallTab.FACTORY) return factoryPanel.scroll(mx,my,delta);
        if (tab==HallTab.CONTRACTS) return true;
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
        return super.mouseScrolled(mx, my, delta);
    }

    // ------------------------------------------------------------------ STRIKE-1 合同页

    /** A strike contract whose photo the server has developed but whose bytes this client does not hold. */
    private boolean missingPhoto() {
        for (var m:snap.missions) {
            if (m.strike==null || !orders.signed(m) || m.strike.photoState!=StrikeContractData.PHOTO_READY) continue;
            if ((m.strike.photo==null || m.strike.photo.length==0)
                    && (orders.awaitingPhoto(m.id) || ReconPhotoTextures.bytes(m.id)==null)) return true;
        }
        for (CompanyContract c : snap.contracts) {
            if (c.claimed || c.strike == null || c.strike.photoState != StrikeContractData.PHOTO_READY) continue;
            if ((c.strike.photo == null || c.strike.photo.length == 0)
                    && (orders.awaitingPhoto(c.id) || ReconPhotoTextures.bytes(c.id) == null)) return true;
        }
        return false;
    }

    void closeDossier() { setTab(HallTab.HALL); }

    void orderAction(CompanyHallActionPacket.Action action, UUID id, int option) {
        RadarAddonNetwork.sendToServer(act(action,id,option,""));
    }

    private void checkFlip() {
        if (flip.active() && flip.elapsed(net.minecraft.Util.getMillis())>=HallDossierFlipAnim.END) finishFlip();
    }

    private void finishFlip() {
        long day=flip.finish();
        if (snap.missionBoardDay==day) snap.pendingFlipAnim=false;
        orderAction(CompanyHallActionPacket.Action.FLIP_SEEN,null,(int)day);
        dossier.update();
    }

    void signedAction(CompanyHallActionPacket.Action action) {
        var m=orders.mission;
        if (orders.signed(m)) orderAction(action,m.id,0);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
