package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.aps.*;
import com.yourname.radaraddon.block.entity.MissileWarningTrack;
import com.yourname.radaraddon.client.worldmap.*;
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

/** ECS defensive picture: measured contacts only, explicit antenna connection and explicit fire action. */
public class MissileWarningScreen extends AbstractContainerScreen<MissileWarningMenu> {
    private static final int BG=0xFF09121C, PANEL=0xFF101E2A, TEXT=0xFFDCEAF1, MUTED=0xFF9BAFBD;
    private static final int GREEN=0xFF79E4BF, CYAN=0xFF69CFE8, AMBER=0xFFFFCA77, RED=0xFFFF8C82;
    public List<MissileWarningTrack> lastReceivedTracks = List.of();
    public Vec3 lastReceivedRadarWorldPos = Vec3.ZERO;
    public int lastReceivedRadius=1000, lastApsMode=ApsMode.AUTO.ordinal(), lastReadyRounds, lastReadyCells;
    public boolean lastVsEngage, lastPowered;
    private EcsSensorState sensor=EcsSensorState.UNBOUND;
    private Vec3 antennaOrigin=Vec3.ZERO;
    private String callsign="";
    private float effectiveRange, heading;
    private long receivedNanos;
    private boolean received;
    private BlockPos bound;
    private List<AntennaDirectoryRow> antennas=List.of();
    private List<EcsWeaponStock> weapons=List.of();
    private byte bindResult;
    private UUID selected;
    private int page, scroll, antennaScroll, weaponScroll, pollTicks;
    private EcsLayout layout;
    private final WorldMapView map = new WorldMapView();
    private boolean centered, follow=true, terrain=true, dragging;
    private double dragDistance;
    private EcsButton power, mode, vs, engage, center, mapStyle, tabMap, tabTracks, tabAnt, tabWeapons, share, exclusive, unlink;
    private final List<EcsButton> ranges = new ArrayList<>();
    private EditBox callsignInput;

    public MissileWarningScreen(MissileWarningMenu menu, Inventory inv, Component title) { super(menu, inv, title); }
    public MissileWarningMenu getMenu() { return menu; }
    public void receive(MissileWarningDataPacket p) {
        received=true; receivedNanos=System.nanoTime(); sensor=p.sensorState; bound=p.antenna;
        antennaOrigin=p.antennaOrigin; callsign=p.callsign; effectiveRange=p.effectiveRange; heading=p.heading;
        lastReceivedTracks=p.tracks; lastReceivedRadarWorldPos=p.radarWorldPos; lastReceivedRadius=p.radius;
        lastApsMode=p.apsMode & 7; lastVsEngage=(p.apsMode & 0x40)!=0;
        lastReadyRounds=p.readyRounds; lastReadyCells=p.readyCells; lastPowered=p.powered;
        weapons=p.weapons;
        if (selected != null && p.tracks.stream().noneMatch(t -> selected.equals(t.id()))) selected=null;
        scroll=Math.max(0,Math.min(scroll,Math.max(0,p.tracks.size()-visibleRows())));
    }
    public void updateAntennaDirectory(AntennaDirectoryPacket p) {
        antennas=List.copyOf(p.rows); bindResult=p.bindResult; bound=p.bound;
        antennaScroll=Math.max(0,Math.min(antennaScroll,Math.max(0,antennas.size()-antennaRows())));
    }
    private EcsButton button(int x,int y,int w,String label, net.minecraft.client.gui.components.Button.OnPress press) {
        return addRenderableWidget(new EcsButton(x,y,w,label,press));
    }
    @Override protected void init() {
        String typedCallsign = callsignInput == null ? "" : callsignInput.getValue();
        layout=EcsLayout.fit(width,height); imageWidth=layout.w(); imageHeight=layout.h();
        super.init();
        int x=layout.bodyX(), y=layout.y()+28;
        tabMap=button(x,y,64,"态势", b -> changePage(0));
        tabTracks=button(x+68,y,64,"航迹", b -> changePage(1));
        tabAnt=button(x+136,y,76,"雷达天线", b -> changePage(2));
        tabWeapons=button(x+216,y,60,"弹药", b -> changePage(3));
        button(layout.x()+layout.w()-30,layout.y()+5,20,"×", b -> onClose());
        int by=layout.row1();
        ranges.clear();
        int[] rr={500,1000,3000};
        for(int i=0;i<rr.length;i++) { int r=rr[i]; ranges.add(button(x+i*48,by,44,Integer.toString(r),
                b -> RadarAddonNetwork.INSTANCE.sendToServer(new MissileWarningRadiusPacket(menu.getBlockPos(),r)))); }
        center=button(x+148,by,60,"回到本舰", b -> { follow=true; centered=false; });
        mapStyle=button(x+212,by,64,"底图 开", b -> terrain=!terrain);
        by=layout.row2();
        power=button(x,by,44,"电源", b -> RadarAddonNetwork.INSTANCE.sendToServer(new TogglePowerPacket(menu.getBlockPos(),!lastPowered)));
        mode=button(x+48,by,64,"全自动", b -> RadarAddonNetwork.INSTANCE.sendToServer(new MissileWarningApsModePacket(menu.getBlockPos(),ApsMode.fromOrdinal(lastApsMode).next().ordinal())));
        vs=button(x+116,by,68,"对舰 关", b -> RadarAddonNetwork.INSTANCE.sendToServer(new MissileWarningApsModePacket(menu.getBlockPos(),lastVsEngage ? MissileWarningApsModePacket.CIWS_VS_OFF : MissileWarningApsModePacket.CIWS_VS_ON)));
        engage=button(x+188,by,Math.max(86,Math.min(120,layout.bodyW()-188)),"交战所选目标", b -> fireSelected());
        int fy=layout.bodyY()+layout.bodyH()-22;
        callsignInput=new EditBox(font,x+6,fy+1,66,18,Component.literal("天线呼号"));
        callsignInput.setMaxLength(8); callsignInput.setValue(typedCallsign); addRenderableWidget(callsignInput);
        share=button(x+78,fy,58,"共享绑定", b -> bindCallsign(AntennaBindPacket.SHARE));
        exclusive=button(x+140,fy,58,"独占绑定", b -> bindCallsign(AntennaBindPacket.EXCL));
        unlink=button(x+202,fy,68,"解除绑定", b -> RadarAddonNetwork.INSTANCE.sendToServer(new AntennaBindPacket(menu.getBlockPos(),null,AntennaBindPacket.UNBIND)));
        WorldMapEngine.INSTANCE.mapOpen=terrain && page==0;
        requestSync();
        widgets();
    }
    private void requestSync() { RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos())); }
    private void changePage(int p) { page=p; dragging=false; widgets(); if(p>=2) requestSync(); }
    @Override public void containerTick() { super.containerTick(); if(++pollTicks>=20){pollTicks=0;requestSync();} }
    private void bindCallsign(byte m) { AntennaBindUi.sendCallsign(menu.getBlockPos(),callsignInput.getValue(),m); }
    private long elapsedTicks() { return received ? Math.max(0,(System.nanoTime()-receivedNanos)/50_000_000L) : Long.MAX_VALUE; }
    private boolean linkFresh() { return received && elapsedTicks()<=30 && sensor==EcsSensorState.ACTIVE; }
    private long age(MissileWarningTrack t) { return received ? Math.min(Integer.MAX_VALUE,t.ageTicks()+elapsedTicks()) : Integer.MAX_VALUE; }
    private MissileWarningTrack selectedTrack() { return lastReceivedTracks.stream().filter(t -> t.id().equals(selected)).findFirst().orElse(null); }
    private boolean canEngage() {
        var t=selectedTrack();
        return linkFresh() && lastPowered && lastApsMode!=ApsMode.OFF.ordinal() && lastReadyRounds>0
                && t!=null && age(t)<=EcsRadarMemory.FIRE_AGE && t.engStatus()!=1 && t.engStatus()!=2 && !"SHELL".equals(t.type());
    }
    private void fireSelected() { if(canEngage()) RadarAddonNetwork.INSTANCE.sendToServer(new MissileWarningEngagePacket(menu.getBlockPos(),selected)); }
    private void widgets() {
        if(layout==null || power==null) return;
        boolean ant=page==2;
        tabMap.selected=page==0; tabTracks.selected=page==1; tabAnt.selected=ant;
        tabWeapons.selected=page==3;
        power.selected=lastPowered; power.setMessage(Component.literal(lastPowered?"已开机":"已关机"));
        mode.setMessage(Component.literal(switch(ApsMode.fromOrdinal(lastApsMode)){case OFF -> "仅观察"; case SEMI -> "半自动"; case AUTO -> "全自动";}));
        vs.setMessage(Component.literal(lastVsEngage?"对舰 开":"对舰 关")); vs.selected=lastVsEngage;
        engage.active=canEngage(); engage.visible=page<2;
        mapStyle.setMessage(Component.literal(terrain?"底图 开":"底图 关"));
        center.visible=mapStyle.visible=page==0;
        int[] rr={500,1000,3000}; for(int i=0;i<ranges.size();i++){ranges.get(i).selected=rr[i]==lastReceivedRadius;ranges.get(i).visible=page<2;}
        callsignInput.visible=share.visible=exclusive.visible=unlink.visible=ant;
        share.active=exclusive.active=ant && !callsignInput.getValue().isBlank(); unlink.active=bound!=null;
        if(!ant) callsignInput.setFocused(false);
        WorldMapEngine.INSTANCE.mapOpen=terrain && page==0;
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        renderBackground(g); widgets();
        g.fill(layout.x(),layout.y(),layout.x()+layout.w(),layout.y()+layout.h(),BG);
        g.fill(layout.x(),layout.y(),layout.x()+layout.w(),layout.y()+2,CYAN);
        text(g,"ECS / 防御控制台",layout.bodyX(),layout.y()+10,layout.bodyW()-35,TEXT);
        status(g);
        if(page==2) antennaPanel(g,mx,my);
        else if(page==3) weaponPanel(g);
        else if(page==1) trackPanel(g,layout.bodyX(),layout.bodyW());
        else { mapPanel(g,mx,my); if(layout.wide()) trackPanel(g,layout.sideX(),layout.sideW()); }
        super.render(g,mx,my,partial);
        if(engage.visible && mx>=engage.getX() && mx<engage.getX()+engage.getWidth() && my>=engage.getY() && my<engage.getY()+20 && !engage.active)
            g.renderTooltip(font,Component.literal(fireReason()),mx,my);
    }
    private void text(GuiGraphics g,String value,int x,int y,int max,int col) {
        g.drawString(font,font.plainSubstrByWidth(value,Math.max(0,max)),x,y,col,false);
    }
    private String sensorText() {
        if(!received) return "等待控制台同步";
        if(elapsedTicks()>30) return "连接更新中断";
        return switch(sensor) {
            case OFF -> "控制台已关机"; case UNBOUND -> "未绑定雷达天线"; case UNAVAILABLE -> "天线不可用 / 未加载";
            case OUT_OF_RANGE -> "天线连接超距"; case DENIED -> "天线连接权限失效"; case BUSY -> "天线被其他台独占";
            case NO_FEED -> "天线未就绪 / 缺少馈源"; case FLOODED -> "雷达浸没"; case JAMMED -> "雷达受到压制";
            case ACTIVE -> "雷达在线"+(callsign.isEmpty()?"":" · "+callsign);
        };
    }
    private void status(GuiGraphics g) {
        int x=layout.bodyX(),y=layout.y()+54,w=layout.bodyW();
        g.fill(x,y,x+w,y+26,PANEL);
        text(g,sensorText(),x+7,y+4,w-14,linkFresh()?GREEN:AMBER);
        String ammo=weapons.isEmpty()?"未装载反导弹":weaponName(weapons.get(0))+(weapons.size()>1?" 等 "+weapons.size()+" 种":"");
        String s=linkFresh()?String.format(Locale.ROOT,"雷达 %.0f 格   就绪 %d · %s",effectiveRange,lastReadyRounds,ammo):"禁止新交战 · 弹药页可查看装载情况";
        text(g,s,x+7,y+15,w-14,MUTED);
    }
    private String weaponName(EcsWeaponStock w) { return Component.translatable(w.translationKey()).getString(); }
    private int weaponRows(){return layout==null?1:Math.max(1,(layout.bodyH()-38)/38);}
    private void weaponPanel(GuiGraphics g){
        int x=layout.bodyX(),y=layout.bodyY(),w=layout.bodyW(),h=layout.bodyH();
        g.fill(x,y,x+w,y+h,PANEL);
        text(g,"可发射弹种 / 垂发库存",x+7,y+5,w-14,TEXT);
        text(g,elapsedTicks()>30?"库存同步中断 · 等待更新":"就绪为装载状态；交战仍需雷达与目标",x+7,y+18,w-14,MUTED);
        weaponScroll=Math.max(0,Math.min(weaponScroll,Math.max(0,weapons.size()-weaponRows())));
        g.enableScissor(x,y+32,x+w,y+h);
        try{
            if(weapons.isEmpty())text(g,"未装载可用弹种 · 请检查本舰垂发库存",x+8,y+38,w-16,AMBER);
            for(int i=0;i<weaponRows() && weaponScroll+i<weapons.size();i++){
                var a=weapons.get(weaponScroll+i);int ry=y+35+i*38;
                text(g,weaponName(a),x+9,ry,w-18,TEXT);
                text(g,String.format(Locale.ROOT,"就绪 %d / 装载 %d · 冷却中 %d",a.ready(),a.loaded(),a.cooling()),x+9,ry+13,w-18,
                        elapsedTicks()<=30&&a.ready()>0?GREEN:AMBER);
            }
        }finally{g.disableScissor();}
    }
    private void mapPanel(GuiGraphics g,int mx,int my) {
        int x=layout.bodyX(),y=layout.bodyY(),w=layout.mapW(),h=layout.bodyH();
        g.fill(x,y,x+w,y+h,PANEL);
        text(g,"态势图 / 北向上",x+7,y+5,terrain?w/2-12:w-14,MUTED);
        if(terrain)text(g,WorldMapEngine.INSTANCE.status(),x+w/2,y+5,w/2-7,MUTED);
        int py=y+19,ph=h-34;
        if(!centered && received){map.center(lastReceivedRadarWorldPos.x,lastReceivedRadarWorldPos.z);map.pxPerBlock=Math.max(.008,Math.min(w,ph)/(2.2*lastReceivedRadius));centered=true;}
        if(follow && received) map.center(lastReceivedRadarWorldPos.x,lastReceivedRadarWorldPos.z);
        g.enableScissor(x,py,x+w,py+ph);
        try {
            if(terrain){
                com.yourname.radaraddon.client.ShaderPipelineCompat.pushPipeline();
                try {WorldMapEngine.INSTANCE.noteView(map,w,ph);WorldMapPainter.draw(g,x,py,w,ph,map);}
                finally {WorldMapApi.restoreGuiAfterBlit();com.yourname.radaraddon.client.ShaderPipelineCompat.popPipeline();}
                g.fill(x,py,x+w,py+ph,0x5507101B);
            }
            for(int i=1;i<4;i++){g.fill(x+w*i/4,py,x+w*i/4+1,py+ph,0x333C697C);g.fill(x,py+ph*i/4,x+w,py+ph*i/4+1,0x333C697C);}
            if(received){int[] p=map.worldToScreen(lastReceivedRadarWorldPos.x,lastReceivedRadarWorldPos.z,x,py,w,ph);
                g.fill(p[0]-3,p[1]-3,p[0]+4,p[1]+4,GREEN);text(g,"本舰",p[0]+6,p[1]+5,50,GREEN);}
            if(linkFresh()) {int[] a=map.worldToScreen(antennaOrigin.x,antennaOrigin.z,x,py,w,ph);
                int r=(int)Math.min(4096,effectiveRange*map.pxPerBlock);
                if(r>1 && r<2048) RadarGuiTheme.drawCircle(g,a[0],a[1],r,0x7758B8CB);
                double angle=Math.toRadians(heading);line(g,a[0],a[1],a[0]+(int)(Math.cos(angle)*r),a[1]+(int)(Math.sin(angle)*r),0xAA69CFE8);
            }
            for(var t:lastReceivedTracks){if(age(t)>EcsRadarMemory.DISPLAY_AGE) continue;
                int[] p=map.worldToScreen(t.pos().x,t.pos().z,x,py,w,ph);
                if(p[0]<x-10 || p[0]>x+w+10 || p[1]<py-10 || p[1]>py+ph+10)continue;
                int col=age(t)>EcsRadarMemory.FIRE_AGE?MUTED:AMBER;
                g.fill(p[0]-2,p[1]-3,p[0]+3,p[1]+4,col);
                if(t.id().equals(selected)){g.fill(p[0]-6,p[1]-7,p[0]+7,p[1]-6,CYAN);g.fill(p[0]-6,p[1]+6,p[0]+7,p[1]+7,CYAN);}
                text(g,t.type()+(age(t)>EcsRadarMemory.FIRE_AGE?" 余迹":""),p[0]+6,p[1]-8,90,col);
            }
        } finally {g.disableScissor();WorldMapApi.restoreGuiAfterBlit();}
        text(g,"拖动平移 · 滚轮缩放 · 单击选择",x+6,y+h-11,w-12,MUTED);
    }
    private static void line(GuiGraphics g,int x,int y,int tx,int ty,int color){
        int n=Math.min(512,Math.max(Math.abs(tx-x),Math.abs(ty-y)));if(n==0)return;
        for(int i=0;i<=n;i++){int px=x+(int)((tx-x)*(i/(double)n)),py=y+(int)((ty-y)*(i/(double)n));g.fill(px,py,px+1,py+1,color);}
    }
    private int visibleRows(){return layout==null?1:Math.max(1,(layout.bodyH()-86)/26);}
    private String engLabel(MissileWarningTrack t){if(age(t)>20)return "余迹";return switch(t.engStatus()){case 1->"已分配";case 2->"已发射";case 4->"结果待核";default->"已观测";};}
    private void trackPanel(GuiGraphics g,int x,int w){
        int y=layout.bodyY(),h=layout.bodyH();g.fill(x,y,x+w,y+h,PANEL);
        text(g,"威胁航迹  /  "+lastReceivedTracks.size(),x+7,y+5,w-14,TEXT);
        int rows=visibleRows();scroll=Math.max(0,Math.min(scroll,Math.max(0,lastReceivedTracks.size()-rows)));
        g.enableScissor(x,y+18,x+w,y+h);
        try{
            if(lastReceivedTracks.isEmpty())text(g,linkFresh()?"当前无有效威胁观测":"先接通有效雷达天线",x+8,y+25,w-16,MUTED);
            for(int i=0;i<rows && scroll+i<lastReceivedTracks.size();i++){
                var t=lastReceivedTracks.get(scroll+i);int ry=y+20+i*26;
                if(t.id().equals(selected))g.fill(x+4,ry-2,x+w-4,ry+23,0xFF203F4B);
                text(g,t.type()+" · "+t.id().toString().substring(0,4),x+9,ry,w/2-12,TEXT);
                text(g,engLabel(t),x+w/2,ry,w/2-8,age(t)>20?MUTED:AMBER);
                text(g,String.format(Locale.ROOT,"%.0f 格   信息 %.1f 秒",t.distance(),age(t)/20.0),x+9,ry+11,w-18,MUTED);
            }
            var t=selectedTrack();int dy=y+h-56;
            if(h>=126){g.fill(x+5,dy-5,x+w-5,dy-4,0xFF304653);
                text(g,t==null?"选择航迹查看详情":"所选 / "+t.type(),x+9,dy,w-18,CYAN);
                if(t!=null){text(g,String.format(Locale.ROOT,"速度 %.0f 格/秒",t.vel().length()*20),x+9,dy+12,w-18,TEXT);
                    text(g,"接近时间估计 "+(t.ttiSec()<0?"未知":String.format(Locale.ROOT,"%.1f 秒",t.ttiSec())),x+9,dy+24,w-18,MUTED);}
                text(g,fireReason(),x+9,dy+38,w-18,engage.active?GREEN:AMBER);
            }
        }finally{g.disableScissor();}
    }
    private String fireReason(){
        if(!linkFresh())return sensorText();if(!lastPowered)return "控制台已关机";
        if(lastApsMode==ApsMode.OFF.ordinal())return "仅观察模式：不发射";
        var t=selectedTrack();if(t==null)return "请先选择一个目标";
        if(age(t)>20)return "观测过期，等待雷达重新发现";
        if("SHELL".equals(t.type()))return "炮弹交由近防炮处理";
        if(t.engStatus()==1||t.engStatus()==2)return "已在交战，等待结果";
        if(lastReadyRounds<=0)return "没有可用拦截弹";
        return "条件就绪 · 点击交战按钮";
    }
    private int antennaRows(){return layout==null?1:Math.max(1,(layout.bodyH()-70)/26);}
    private void antennaPanel(GuiGraphics g,int mx,int my){
        int x=layout.bodyX(),y=layout.bodyY(),w=layout.bodyW(),h=layout.bodyH();g.fill(x,y,x+w,y+h,PANEL);
        String ack=AntennaDirectoryPacket.resultLabel(bindResult);
        text(g,"天线连接  /  "+(bound==null?"未绑定":callsign)+ (ack.isEmpty()?"":" · "+ack),x+7,y+5,w-14,TEXT);
        text(g,"列表选择后共享或独占；远程天线可输入呼号",x+7,y+18,w-14,MUTED);
        int rows=antennaRows();
        g.enableScissor(x,y+31,x+w,y+h-26);
        try{
            if(antennas.isEmpty())text(g,"未发现附近天线 · 请先组装天线及馈源",x+8,y+37,w-16,AMBER);
            for(int i=0;i<rows && i+antennaScroll<antennas.size();i++){
                var a=antennas.get(i+antennaScroll);int ry=y+33+i*26;
                boolean sel=a.callsign().equals(callsignInput.getValue());
                if(sel||a.mine())g.fill(x+4,ry-2,x+w-4,ry+23,0xFF203F4B);
                text(g,a.callsign()+"  ·  "+(a.mine()?"已绑定":a.otherExcl()?"已被独占":"可选择"),x+9,ry,w-18,a.mine()?GREEN:TEXT);
                text(g,String.format(Locale.ROOT,"%.0f 格   %s   %s",a.distM(),a.shipLabel(),a.occupant()),x+9,ry+11,w-18,MUTED);
            }
        }finally{g.disableScissor();}
    }
    private boolean inMap(double x,double y){return page==0 && x>=layout.bodyX() && x<layout.bodyX()+layout.mapW() && y>=layout.bodyY()+19 && y<layout.bodyY()+layout.bodyH()-15;}
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button==0){
            if(inMap(x,y)){dragging=true;dragDistance=0;return true;}
            if(page==2 && y>=layout.bodyY()+33 && y<layout.bodyY()+layout.bodyH()-26 && x>=layout.bodyX() && x<layout.bodyX()+layout.bodyW()){
                int i=(int)((y-layout.bodyY()-33)/26)+antennaScroll;
                if(i>=0 && i<antennas.size() && i<antennaScroll+antennaRows()){callsignInput.setValue(antennas.get(i).callsign());return true;}
            }
            int bx=page==1?layout.bodyX():layout.sideX(),bw=page==1?layout.bodyW():layout.sideW();
            if((page==1||page==0&&layout.wide()) && x>=bx && x<bx+bw && y>=layout.bodyY()+20 && y<layout.bodyY()+20+visibleRows()*26){
                int i=scroll+(int)((y-layout.bodyY()-20)/26);if(i>=0&&i<lastReceivedTracks.size()){selected=lastReceivedTracks.get(i).id();return true;}
            }
        }
        return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(dragging&&button==0){map.panPixels(dx,dy);follow=false;dragDistance+=Math.abs(dx)+Math.abs(dy);return true;}
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        boolean was=dragging;dragging=false;
        if(was && button==0 && dragDistance<4 && inMap(x,y)){
            UUID hit=null;double best=100;
            for(var t:lastReceivedTracks){if(age(t)>EcsRadarMemory.DISPLAY_AGE)continue;
                int[] p=map.worldToScreen(t.pos().x,t.pos().z,layout.bodyX(),layout.bodyY()+19,layout.mapW(),layout.bodyH()-34);
                double d=(p[0]-x)*(p[0]-x)+(p[1]-y)*(p[1]-y);if(d<best){best=d;hit=t.id();}}
            selected=hit;return true;
        }
        return super.mouseReleased(x,y,button);
    }
    @Override public boolean mouseScrolled(double x,double y,double delta){
        if(page==3 && layout.bodyContains(x,y,layout.bodyX(),layout.bodyW())){weaponScroll=Math.max(0,Math.min(Math.max(0,weapons.size()-weaponRows()),weaponScroll-(int)Math.signum(delta)));return true;}
        if(inMap(x,y)){follow=false;map.zoomAt(x,y,layout.bodyX(),layout.bodyY()+19,layout.mapW(),layout.bodyH()-34,delta>0?1.25:.8);return true;}
        if(page==2 && layout.bodyContains(x,y,layout.bodyX(),layout.bodyW())){antennaScroll=Math.max(0,Math.min(Math.max(0,antennas.size()-antennaRows()),antennaScroll-(int)Math.signum(delta)));return true;}
        int bx=page==1?layout.bodyX():layout.sideX(),bw=page==1?layout.bodyW():layout.sideW();
        if((page==1||page==0&&layout.wide()) && layout.bodyContains(x,y,bx,bw)){scroll=Math.max(0,Math.min(Math.max(0,lastReceivedTracks.size()-visibleRows()),scroll-(int)Math.signum(delta)));return true;}
        return super.mouseScrolled(x,y,delta);
    }
    @Override public void removed(){WorldMapEngine.INSTANCE.mapOpen=false;com.yourname.radaraddon.client.ShaderPipelineCompat.restoreAfterGui();super.removed();}
    @Override protected void renderLabels(GuiGraphics g,int x,int y){}
    @Override protected void renderBg(GuiGraphics g,float partial,int x,int y){}
}
