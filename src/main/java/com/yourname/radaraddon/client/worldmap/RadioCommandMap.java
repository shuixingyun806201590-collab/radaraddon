package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.client.RadioSelection;
import com.yourname.radaraddon.campaign.client.HeliMap;
import com.yourname.radaraddon.campaign.client.OperationView;
import com.yourname.radaraddon.client.RegionLink;
import com.yourname.radaraddon.network.RegionRequest;
import com.yourname.radaraddon.network.RadioNetChannel;
import com.yourname.radaraddon.network.RadioNetOpPacket;
import com.yourname.radaraddon.client.RadioStockView;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static com.yourname.radaraddon.client.screen.RadarWorkstationUi.*;
import static com.yourname.radaraddon.client.worldmap.RadioMapChrome.*;
import static com.yourname.radaraddon.radionet.RadioMarkSnap.*;

/** Direct manipulation of the station map. Uses the station's own view, friendly symbols and marker menu. */
public final class RadioCommandMap {
    private final RadioSelection selection;
    private final HeliMap heli=new HeliMap();
    private OperationView heliView;
    private boolean heliLayer(){
        return !handheld && !network && !plotting && !landing && !signalPoint && placeArgs.isEmpty()
            && mode==0 && link!=null && link.ready() && heliView!=null;
    }
    private final RadioRoster roster;
    private final RadioMovement movement;
    private final RadioLots lots;
    private MapOrder tap;
    private double tapX,tapY;
    private long tapTime;
    private int tapTick;
    private boolean late(){return age-tapTick>=6 || net.minecraft.Util.getMillis()-tapTime>260;}
    public void flushTap(){
        MapOrder saved=tap;tap=null;
        if(saved==null || !enabled())return;
        boolean append=saved.action().startsWith("+");
        if(ground() && (types(true)&1)!=0 && saved.keys().equals(recipients(false)) && lots.hit(saved.point())!=null){
            enter(saved.point(),append);
        }else submit("advance",saved.point(),saved.keys(),append);
    }
    private boolean ground(){return mode==0 && !handheld && !selection.automatic() && (types(true)&3)!=0 && link.mayOrder();}
    private void enter(BlockPos point,boolean append){
        StringJoiner foot=new StringJoiner(",");
        for(var row:targets())if(row.getInt("type")==1)foot.add(row.getString("key"));
        if(foot.length()>0)submit("enter",point,foot.toString(),append);
    }
    private void groundClick(BlockPos point,String keys,boolean append,double a,double b){
        if((types(true)&1)!=0 && lots.hit(point)!=null){
            flushTap();
            enter(point,append);
            return;
        }
        String op=append?"+advance":"advance";
        if(tap!=null && !late() && tap.action().equals(op) && tap.keys().equals(keys)
            && Math.hypot(tapX-a,tapY-b)<=6 && Math.hypot(point.getX()-tap.point().getX(),point.getZ()-tap.point().getZ())<=Math.max(3,6/view.pxPerBlock)){
            tap=null;
            submit("fast",point,keys,append);
            return;
        }
        flushTap();
        tap=new MapOrder(op,point,keys);tapTime=net.minecraft.Util.getMillis();tapTick=age;tapX=a;tapY=b;
        echo=point;orderTick=age;echoText="移动";rejected=false;
    }
    private final java.util.function.Consumer<Float> cue;
    private double pressX,pressY;
    private boolean right,shiftOrder,signalPoint;
    private int editIndex,flash=-30,rosterUntil,rosterChangedAt;
    private String editKey="",placeArgs="",pendingRoster="";
    private static final String[] ORGANIZE={"split","merge","balance"};
    private List<CompoundTag> targets(){return rows.stream().filter(this::selected).toList();}
    private boolean footOnly(){return !selection.automatic() && types(true)==1 && link.mayOrder() && !handheld;}
    private void clearTools(){
        signalPoint=false;placeArgs=pendingRoster="";editIndex=0;right=false;movement.cancel();movement.follow=false;
    }
    private List<CompoundTag> rows=List.of();
    private String lastPick="";
    private int pickTick=-20,groupTick=-20,lastGroup;
    private boolean rejected;
    private String echoText="";
    private final Map<String,int[]> badges=new LinkedHashMap<>();
    private final WorldMapView view;
    private final BlockPos station;
    private final com.yourname.radaraddon.factory.client.RadioDepotLayer depots;
    private RegionLink link;
    private int x,y,w,h,rail,rw,mode,tab,scroll,age,noticeUntil,confirm,revision;
    private int startX,startY;
    private int reopenX,reopenY;
    private List<String> reopenKeys=List.of();
    private boolean box,pan,extend,initialized;
    private boolean landing,handheld,drawer;
    private static boolean relief=true,lines=true;
    public void ownship(GuiGraphics g,int cx,int cy,float yaw){
        if(!inside(cx,cy))return;
        double rad=Math.toRadians(yaw),fx=-Math.sin(rad),fy=Math.cos(rad);
        for(int dy=-8;dy<=8;dy++){
            int half=(int)Math.sqrt(72-dy*dy);
            g.fill(cx-half,cy+dy,cx+half+1,cy+dy+1,0xbb091310);
            for(int dx=-half;dx<=half;dx++){
                double fore=fx*dx+fy*dy,side=Math.abs(fy*dx-fx*dy);
                if(fore>=-3-side*.55 && fore<=7-2.2*side)
                    g.fill(cx+dx,cy+dy,cx+dx+1,cy+dy+1,GREEN);
            }
        }
    }
    public boolean tactical(){return relief;}
    public boolean grid(){return lines;}
    private int visibleW(){return drawer?Math.min(w,rail-x-4):w;}
    private double offset(){return (w-visibleW())*.5/view.pxPerBlock;}
    private void drawer(boolean open){
        boolean opening=open && !drawer;
        drawer=open;
        movement.inset=lots.inset=w-visibleW();
        if(!opening || movement.inset==0)return;
        // Keep the original world transform unless a newly covered selection needs room.
        int left=x+w,right=x;
        for(var u:rows)if(selected(u)){
            int[] p=pixel(u);
            if(p[0]<x || p[0]>=x+w || p[1]<y || p[1]>=y+h)continue;
            left=Math.min(left,p[0]);right=Math.max(right,p[0]);
        }
        int overlap=right-(x+visibleW()-15);
        if(overlap>0){
            if(left-overlap<x+14)centerSelection();
            else view.panPixels(-overlap,0);
        }
    }
    private int control(double a,double b){return RadioMapChrome.hit(a,b,x,y,visibleW(),drawer);}
    private void activate(int tool){
        switch(tool){
            case RAW,RELIEF -> relief=tool==RELIEF;
            case GRID -> lines=!lines;
            case CENTER -> centerSelection();
            case PLUS,MINUS -> view.zoomAt(x+visibleW()*.5,y+h*.5,x,y,w,h,tool==PLUS?1.25:.8);
            case OPEN -> {heli.cancel();drawer(true);}
        }
    }
    public void openCabinMap(){
        handheld=true;
        if(!enabled())toggle();
        landing=false;
    }
    private final Deque<MapOrder> waypoints=new ArrayDeque<>();
    private MapOrder inFlight;
    private int orderTick=-100;
    private BlockPos echo;
    private long waitUntil;
    private String notice="";
    private int mx,my;
    private UUID planId;
    private static final String[] TYPES={"步兵","车辆","直升机","战斗机","轰炸机"};
    private static final String[] PRIORITY={"低","中","高"};
    private int rowHeight(){return h>=265 && tab==0?Math.min(37,Math.max(28,(h-172)/5)):19;}

    public RadioCommandMap(WorldMapView view,BlockPos station) {
        this(view,station,null);
    }
    public RadioCommandMap(WorldMapView view,BlockPos station,Object world) {
        this(view,station,world,pitch->{});
    }
    public RadioCommandMap(WorldMapView view,BlockPos station,Object world,java.util.function.Consumer<Float> sound) {
        this.view=view; this.station=station;
        depots=new com.yourname.radaraddon.factory.client.RadioDepotLayer(station,view);
        this.cue=sound;movement=new RadioMovement(view);lots=new RadioLots(view);
        roster=RadioRoster.in(world);
        selection=new RadioSelection(roster.groups);
    }
    public void layout(int x,int y,int w,int h,int rail,int rw) {
        this.x=x;this.y=y;this.w=w;this.h=h;this.rail=rail;this.rw=rw;
        heliView=new OperationView(view,x,y,w,h);
        box=pan=right=false;movement.layout(x,y,w,h);lots.layout(x,y,w,h);drawer(drawer);
    }
    private boolean network, plotting;
    private BlockPos startSurvey, endSurvey;
    private int predicted;
    public boolean network(){return network;}
    public boolean radioPoint(double a,double b){
        return !handheld && !depots.owns(a,b) && !plotting && !landing && !signalPoint && placeArgs.isEmpty() && inside(a,b) && control(a,b)==0
            && (network || Screen.hasAltDown() || !heli.active() && mode==0 && selection.automatic() && !link.active());
    }
    public void showNetwork(boolean open){
        if(handheld)return;
        if(plotting){plotting=false;startSurvey=null;}
        depots.clear();flushTap();heli.reset();network=open;drawer(open);pan=box=right=false;movement.cancel();clearTools();
    }
    public void surveyButton(){
        if(handheld || !link.ready())return;
        if(link.surveyStatus.startsWith("航测中") || link.surveyStatus.startsWith("等待航测")){
            link.survey(BlockPos.ZERO,null);link.surveyStatus="已请求停止";startSurvey=endSurvey=null;return;
        }
        showNetwork(false);movement.follow=false;plotting=true;startSurvey=endSurvey=null;link.surveyStatus="";
    }
    public String flight(){return link.surveyStatus;}
    public void closeSurvey(){
        if(!handheld && link!=null && endSurvey!=null)link.survey(BlockPos.ZERO,null);
    }
    private void previewFlight(){
        if(startSurvey==null || endSurvey==null || !flight().startsWith("航测中"))return;
        int dx=endSurvey.getX()-startSurvey.getX(),dz=endSurvey.getZ()-startSurvey.getZ();
        int n=Math.max(1,(int)Math.ceil(Math.hypot(dx,dz)/48));
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(predicted<=n && age%4==0 && !WorldMapPreview.unavailable()
            && WorldMapPreview.request(mc,mc.level,startSurvey.getX()+dx*predicted/n,startSurvey.getZ()+dz*predicted/n,8))predicted++;
    }
    private void drawFlight(GuiGraphics g,int a,int b){
        if(startSurvey==null || !view.valid())return;
        var target=endSurvey==null?BlockPos.containing(view.screenToWorld(a,b,x,y,w,h)):endSurvey;
        int dx=target.getX()-startSurvey.getX(),dz=target.getZ()-startSurvey.getZ();
        double length=Math.hypot(dx,dz);
        int color=length>1536?0xffff725c:GOLD;
        for(int side=-1;side<=1;side++){
            int sx=Math.abs(dx)<Math.abs(dz)?side*24:0,sz=sx==0?side*24:0;
            var p=view.worldToScreen(startSurvey.getX()+sx,startSurvey.getZ()+sz,x,y,w,h);
            var q=view.worldToScreen(target.getX()+sx,target.getZ()+sz,x,y,w,h);
            if(p==null || q==null)continue;
            int steps=Math.max(1,Math.min(600,(int)(Math.hypot(q[0]-p[0],q[1]-p[1])/(side==0?6:2))));
            for(int i=0;i<=steps;i++){
                int xx=p[0]+(int)(((double)q[0]-p[0])*i/steps),yy=p[1]+(int)(((double)q[1]-p[1])*i/steps);
                if(inside(xx,yy))g.fill(xx,yy,xx+2,yy+2,side==0?color:0x998aded0);
            }
        }
    }
    public boolean enabled(){return link!=null;}
    public void toggle() {
        flushTap();heli.reset();RadioCopHandoff.close();clearTools();contacts.clear();
        depots.clear();link=enabled()?null:new RegionLink(handheld?RegionRequest.CABIN:RegionRequest.RADIO,station);
        reopenKeys=List.of();selection.clear();drawer(false);rows=List.of();lastPick="";lastGroup=0;badges.clear();waypoints.clear();inFlight=null;echo=null;initialized=box=pan=false;landing=false;
        mode=tab=scroll=noticeUntil=confirm=revision=0;planId=null;
    }
    private void removeDependent(String keys){
        String members=keys.split("[|]",2)[0];
        waypoints.removeIf(q->(q.action().startsWith("+") || q.action().equals("lineAdd"))
            && q.keys().split("[|]",2)[0].equals(members));
    }
    public void tick() {
        if(!enabled())return;
        age++;previewFlight();if(tap!=null && late())flushTap();link.tick();
        if(!link.ready()){depots.clear();heli.reset();tap=null;waypoints.clear();inFlight=null;rows=List.of();clearTools();return;}
        if(inFlight!=null && !link.busy() && !inFlight.action().equals(link.data.getString("op"))){
            String keys=inFlight.keys();
            removeDependent(keys);
            inFlight=null;rejected=true;note("未收到回执，请核对路线");
        }
        if(!handheld&&!network)depots.tick(age);
        if(revision!=link.generation)sync();
        if(heliLayer() && age%10==1)heli.poll();
        var active=targets();
        boolean map=inside(mx,my) && control(mx,my)==0;
        lots.tick(link,age,mx,my,!handheld && !landing && !box && !pan && map);
        movement.tick(age,mx,my,!box && !pan && !right && !landing && (map || movement.follow),active,link,
            map && ground() && placeArgs.isEmpty() && badges.values().stream().noneMatch(p->Math.abs(mx-p[0])<11 && Math.abs(my-p[1])<11));
        if(!waypoints.isEmpty() && !link.busy() && age>=waitUntil) {
            MapOrder next=waypoints.peekFirst();
            if(link.send(next.action(),next.point(),next.keys())){
                inFlight=waypoints.removeFirst();waitUntil=age+2;
            }
        }
    }
    private void sync() {
        revision=link.generation;
        rows=roster.rows(link.members());movement.sample(rows);
        UUID id=link.active()?link.plan.getUUID("id"):RegionRequest.NEW;
        if(initialized && link.active() && !id.equals(planId) && !RegionRequest.NEW.equals(planId)){tap=null;waypoints.clear();}
        if(!initialized) {
            List<String> keys=new ArrayList<>();
            for(int i=0;i<rows.size();i++) {
                CompoundTag u=rows.get(i);
                if(u.getBoolean("chosen"))keys.add(u.getString("key"));
            }
            selection.restore(keys,link.data.getBoolean("manual"));
            initialized=true;
        }
        planId=id;
        String reply=link.data.getString("reply");
        if(!reply.isEmpty())note(reply);
        if(inFlight!=null && inFlight.action().equals(link.data.getString("op"))){
            rejected=!link.data.getBoolean("accepted");
            cue.accept(rejected?.62f:1.35f);
            if(!rejected){
                flash=age;
                if(link.data.contains("roster") && age-rosterChangedAt<50 && selectionStillMatches(inFlight.keys())){
                    selection.pick(Arrays.asList(link.data.getString("roster").split(",")),false,false);clearTools();reveal();
                }
                if(Set.of("place","omit","earlier").contains(inFlight.action()))editIndex=0;
            }
            if(rejected){
                String keys=inFlight.keys();
                removeDependent(keys);
            }
            inFlight=null;
        }
    }

    private void note(String text){notice=text;noticeUntil=age+48;}
    private CompoundTag repairCandidate(){
        if(handheld || selection.automatic() || !link.mayOrder())return null;
        CompoundTag tank=null;
        for(var row:rows)if(selected(row)){
            if(tank!=null || !row.getBoolean("repair") || !selectable(row))return null;
            tank=row;
        }
        return tank;
    }
    private String label(CompoundTag u){
        if(u.contains("model"))return u.getString("model");
        return u.getBoolean("transport")?"CH-53":TYPES[Integer.numberOfTrailingZeros(u.getInt("type"))];
    }
    private int menuX(){return x+(rail+rw-x>=490?76:0);}
    private int groupX(){return menuX()+(rail+rw-x>=490?134:rail+rw-x>=375?100:52);}
    private int groupWidth(){return Math.max(11,Math.min(22,(rail+rw-groupX()-51)/9));}
    private int groupAt(double a,double b){
        int dx=(int)Math.floor(a-groupX());
        return b>=5 && b<y-3 && dx>=0 && dx<9*groupWidth()?1+dx/groupWidth():0;
    }
    private void header(GuiGraphics g,Font f){
        int width=groupWidth(),hot=groupAt(mx,my),l=menuX();
        g.fill(x,0,rail+rw,y,INK);
        if(l>x){
            icon(g,0,x+4,8,GREEN);
            g.drawString(f,"战术电台",x+20,9,WHITE,false);
            g.fill(l-6,6,l-5,y-6,EDGE);
        }
        if(!handheld){
            if(network){g.fill(l,3,l+45,y,SELECT);g.fill(l,y-2,l+45,y,GREEN);}
            g.drawString(f,"电台网",l+6,9,network || switchHit(mx,my)?GREEN:GRAY,false);
        }
        if(groupX()-l>=100 && !network){
            g.fill(l+47,3,l+96,y,0xff10231b);
            g.fill(l+47,y-2,l+96,y,GREEN);
            g.drawString(f,"指挥地图",l+54,9,GREEN,false);
        }
        if(groupX()-l>=134)g.drawString(f,"编组",groupX()-25,9,GRAY,false);
        for(int n=1;n<=9;n++){
            int k=groupX()+(n-1)*width,r=k+width-2;
            boolean on=selection.focus()==0 && selection.solo()==null && selection.matches(n);
            boolean saved=!selection.group(n).isEmpty();
            int color=hot==n?GOLD:on?GREEN:saved?WHITE:FADE;
            if(saved || hot==n)g.fill(k,5,r,y-3,on?SELECT:0xff142820);
            g.renderOutline(k,5,r-k,y-8,on?GREEN:EDGE);
            if(saved)g.fill(k+2,y-4,r-2,y-3,color);
            String text=Integer.toString(n);
            g.drawString(f,text,(k+r-f.width(text))/2,9,color,false);
        }
        int left=groupX()+9*width+4,end=rail+rw-3;
        String status=hot>0?(selection.group(hot).isEmpty()?"Ctrl 存组":"连按定位"):
            (inFlight!=null || !waypoints.isEmpty()?"待回执 "+(waypoints.size()+(inFlight==null?0:1)):
            !link.ready()?"同步中":link.mayOrder()?"指挥":"只读");
        String out=f.plainSubstrByWidth(status,Math.max(1,end-left));
        g.drawString(f,out,end-f.width(out),9,hot>0 || inFlight!=null?GOLD:GRAY,false);
        String iff="IFF "+link.data.getInt("iff");
        int pos=end-f.width(out)-f.width(iff)-18;
        if(pos>left+19 && link.data.contains("iff")){
            for(int i=0;i<4;i++)g.fill(pos-17+i*3,15-2*i,pos-15+i*3,17,link.ready()?GREEN:FADE);
            g.drawString(f,iff,pos,9,WHITE,false);
        }
    }
    private void centerSelection(){
        if(heliLayer() && heli.active()){heli.center(heliView);return;}
        double l=Double.POSITIVE_INFINITY,r=-l,t=l,b=-l;
        for(var unit:rows)if(selected(unit)){
            double a=unit.getDouble("x"),z=unit.getDouble("z");
            l=Math.min(l,a);r=Math.max(r,a);t=Math.min(t,z);b=Math.max(b,z);
        }
        if(l>r){note("请先选中班组");return;}
        double fit=Math.min((visibleW()-36)/Math.max(1,r-l),(h-64)/Math.max(1,b-t));
        view.pxPerBlock=Math.max(.008,Math.min(view.pxPerBlock,fit));
        view.center((l+r)*.5+offset(),(t+b)*.5);
    }
    private void reveal(){
        heli.cancel();
        if(selection.size()>0)drawer(true);
        tab=0;
        for(int i=0;i<rows.size();i++)if(selected(rows.get(i))){
            if(i<scroll || i>=scroll+visible())scroll=i;
            return;
        }
    }
    private void shortcut(int n){
        if(!link.ready() || !initialized){note("等待成员同步");return;}
        clearTools();
        if(Screen.hasControlDown()){
            List<String> targets=new ArrayList<>();
            for(var u:rows)if(selected(u) && selectable(u))targets.add(u.getString("key"));
            if(targets.isEmpty() || recipients(false)==null)note("先选择可用班组");
            else {roster.groups.put(n,List.copyOf(targets));note("已存入编组 "+n);}
            lastGroup=0;return;
        }
        Set<String> available=new HashSet<>();
        for(var u:rows)if(selectable(u))available.add(u.getString("key"));
        if(!selection.recall(n,Screen.hasShiftDown(),available)){
            note(selection.group(n).isEmpty()?"空编组 · Ctrl + "+n+" 保存":"成员不可用或超过 8 组");return;
        }
        landing=box=false;mode=confirm=0;reveal();
        if(lastGroup==n && age-groupTick<=7)centerSelection();
        lastGroup=n;groupTick=age;lastPick="";
    }
    private boolean boxed(int[] p,double a,double b){
        return p[0]>=Math.min(a,startX) && p[0]<=Math.max(a,startX)
            && p[1]>=Math.min(b,startY) && p[1]<=Math.max(b,startY);
    }
    private boolean inside(double a,double b){return a>=x && a<x+visibleW() && b>=y && b<y+h;}
    public boolean switchHit(double a,double b){
        if(enabled())return !handheld && a>=menuX() && a<menuX()+45 && b>=2 && b<y;
        return a>=x+4 && a<x+78 && b>=y+4 && b<y+21;}
    public void switchLabel(GuiGraphics g,Font f,int a,int b) {
        if(enabled())return;
        boolean hot=switchHit(a,b);
        g.fill(x+4,y+4,x+78,y+21,0xf2101418);
        g.fill(x+4,y+4,x+7,y+21,MIL_PHOS);
        if(hot)g.fill(x+7,y+4,x+78,y+21,0x88c87818);
        g.drawString(f,"区域指挥 ›",x+12,y+8,hot?MIL_AMBER:MIL_TEXT,false);
    }
    private int[] pixel(CompoundTag row) {
        return view.worldToScreen(row.getDouble("x"),row.getDouble("z"),x,y,w,h);
    }
    private byte symbol(int type) {
        return switch(type){case 1->FN_INF;case 2->FN_ARMOR;default->FN_AIR;};
    }
    private void badge(GuiGraphics g,Font f,CompoundTag u,int a,int b,boolean chosen,boolean hot) {
        g.fill(a-9,b-7,a+10,b+8,0xef07101a);
        RadioNatoSymbology.drawSymbol(g,f,a,b,AFF_FRIEND,symbol(u.getInt("type")),"",null,6);
        if(chosen || hot)brackets(g,a,b,hot?GOLD:GREEN);
        if(u.getBoolean("active"))g.fill(a+5,b+5,a+9,b+9,MIL_PHOS);
    }
    private boolean selected(CompoundTag row){return selection.includes(row.getString("key"),row.getInt("type"));}
    private int types(boolean focused){
        int mask=0;
        for(var u:rows){
            if(focused?selected(u):selection.contains(u.getString("key")))mask|=u.getInt("type");
        }
        return mask;
    }
    private CompoundTag lift(boolean requireSelected){
        for(var u:rows){
            if(u.getBoolean("lift") && (!requireSelected || selected(u)))return u;
        }
        return null;
    }
    private List<CompoundTag> editable(){
        return rows.stream().filter(u->selected(u) && u.getInt("type")==1 && u.getCompound("route").hasUUID("id")).toList();
    }
    private CompoundTag editing(){
        var list=editable();
        if(list.isEmpty())return null;
        for(var u:list)if(editKey.equals(u.getString("key")))return u;
        return list.get(0);
    }
    private CompoundTag route(){
        if(tab==1){
            var current=editing();
            if(current!=null)return current.getCompound("route");
        }
        for(var u:rows){
            if(selected(u) && u.contains("route"))return u.getCompound("route");
        }
        return selection.automatic() && !link.data.getBoolean("scoped")?link.plan:new CompoundTag();
    }
    private boolean hasRoute(){return route().contains("x");}
    private ListTag queue(){return route().getList("queue",10);}
    private void route(GuiGraphics g,Font f,CompoundTag route) {
        if(!route.contains("x"))return;
        int[] last=null;
        ListTag queue=route.getList("queue",10);
        for(int i=0;i<=queue.size();i++) {
            int[] p=pixel(i==0?route:queue.getCompound(i-1));
            // Bound cost by the viewport even for widely separated waypoints.
            if(last!=null) {
                double dx=(double)p[0]-last[0],dy=(double)p[1]-last[1];
                int steps=(int)Math.min(w+h,Math.hypot(dx,dy)/6);
                for(int j=1;j<steps;j++) {
                    int ax=(int)(last[0]+dx*j/steps),ay=(int)(last[1]+dy*j/steps);
                    if(inside(ax,ay))g.fill(ax,ay,ax+2,ay+2,MIL_AMBER);
                }
            }
            if(inside(p[0],p[1]) && !(i==0 && route.getBoolean("house") && view.pxPerBlock>=.5 && lots.hit(new BlockPos(route.getInt("x"),0,route.getInt("z")))!=null)) {
                RadioMapChrome.node(g,p[0],p[1]);
                String symbol=route.getBoolean("house")?"驻":route.hasUUID("fastBatch")?">>":"◆";
                g.drawCenteredString(f,i==0?symbol:Integer.toString(i),p[0],p[1]-4,MIL_AMBER);
            }
            last=p;
        }
    }
    // Informational flags only. They never enter the selection or enemy hit lists.
    private String formations(GuiGraphics g,Font f,int a,int b){
        if(!link.ready() || !link.data.contains("armorFronts"))return "";
        ListTag fronts=link.data.getList("armorFronts",10);
        String tip="";
        for(int i=0;i<fronts.size();i++){
            CompoundTag line=fronts.getCompound(i);
            int[] p=pixel(line);
            int left=p[0]+5,top=p[1]-21;
            if(!inside(left,top) || !inside(left+28,top+19))continue;
            boolean hot=a>=left && a<left+28 && b>=top && b<top+13;
            int color=hot?MIL_AMBER:MIL_FRIEND;
            g.fill(left,top,left+27,top+13,INK);
            g.fill(left,top,left+2,top+19,color);
            g.drawString(f,"协同",left+5,top+2,color,false);
            if(hot)tip=line.getString("state");
        }
        return tip;
    }
    public void overlay(GuiGraphics g,Font f,int a,int b) {
        mx=a;my=b;badges.clear();drawFlight(g,a,b);
        if(lines && view.valid())marginalia(g,f,x,y,w,h,visibleW(),view);
        if(link.ready()){
            if(selection.automatic())route(g,f,route());
            for(var row:rows){
                if(selected(row)){
                    CompoundTag plan=row.getCompound("route");
                    route(g,f,plan);
                    if(plan.contains("sx")){
                        var goal=new com.yourname.radaraddon.ai.coordination.RegionGoal(plan.getInt("x"),plan.getInt("z"),-1,-1,plan.getInt("sx"),plan.getInt("sz"));
                        int slots=Math.min(5,row.getInt("count"));
                        for(int i=0;i<slots;i++){
                            int[] slot=view.worldToScreen(goal.slotX(i,slots),goal.slotZ(i,slots),x,y,w,h);
                            if(inside(slot[0],slot[1]))g.renderOutline(slot[0]-2,slot[1]-2,5,5,MIL_AMBER);
                        }
                    }
                    movement.paths(g,row);
                    if(plan.getBoolean("house"))lots.progress(g,f,plan,roster.number(row),row.getString("state"));
                }
                if(row.contains("stop")){
                    int[] dest=pixel(row.getCompound("stop"));
                    if(inside(dest[0],dest[1])){
                        RadioCopChrome.ring(g,dest[0],dest[1],7,1,MIL_PHOS);
                        g.drawString(f,"实际落点",dest[0]+9,dest[1]-4,MIL_PHOS,true);
                    }
                }
            }
        }
        if(echo!=null && age-orderTick<20 && !rejected) {
            int[] point=view.worldToScreen(echo.getX()+.5,echo.getZ()+.5,x,y,w,h);
            if(inside(point[0],point[1])){
                int color=inFlight!=null || !waypoints.isEmpty()?MIL_AMBER:MIL_PHOS;
                RadioCopChrome.ring(g,point[0],point[1],Math.max(7,20-(age-orderTick)),1,color);
                int tx=Math.max(x+3,Math.min(point[0]+12,x+visibleW()-f.width(echoText)-4)),ty=Math.max(y+3,point[1]-13);
                g.fill(tx-2,ty-2,tx+f.width(echoText)+2,ty+10,0xf2101418);
                g.drawString(f,echoText,tx,ty,color,false);
            }
        }
        String formationTip=formations(g,f,a,b);
        drawContacts(g,f);
        int sight=inside(a,b) && control(a,b)==0 && !right && !pan && !landing && !signalPoint?contacts.hit(a,b,true):-1;
        String hover=sight>=0?contacts.hover(sight)+(sight<contacts.live && ground()?"  ·  右击攻击":""):"";
        boolean preview=box && Math.hypot(startX-a,startY-b)>=4;
        Set<String> projected=new HashSet<>();
        if(preview && extend)for(var u:rows)if(selection.contains(u.getString("key")))projected.add(u.getString("key"));
        for(int i=0;i<rows.size();i++) {
            CompoundTag u=rows.get(i);
            String key=u.getString("key");
            if(key.isEmpty())continue;
            int[] raw=pixel(u);
            if(!inside(raw[0],raw[1]))continue;
            int[] p=RadioSelection.position(raw[0],raw[1],badges.values());
            if(!inside(p[0],p[1]) || control(p[0],p[1])!=0 || p[1]>=y+h-21 || p[0]>=x+visibleW()-11) {
                p=RadioSelection.position(Math.max(raw[1]<y+118?x+39:x+12,Math.min(x+visibleW()-14,raw[0])),
                    Math.max(y+39,Math.min(y+h-33,raw[1])),badges.values());
            }
            badges.put(key,p);
            if(p[0]!=raw[0] || p[1]!=raw[1])RadioCopChrome.line(g,raw[0],raw[1],p[0],p[1],MIL_FRIEND);
            boolean hot=inside(a,b) && control(a,b)==0 && Math.abs(p[0]-a)<=9 && Math.abs(p[1]-b)<=9;
            boolean selected=selected(u);
            if(preview && boxed(p,a,b) && selectable(u))projected.add(key);
            boolean marked=preview?projected.contains(key):selected;
            boolean overRow=drawer && tab==0 && a>=rail && a<rail+rw && i>=scroll && i<scroll+visible()
                && b>=y+52+(i-scroll)*rowHeight() && b<y+52+(i-scroll+1)*rowHeight();
            if((marked || hot || overRow) && u.contains("route") && !u.contains("legX") && u.getInt("type")!=1
                && u.getIntArray("drive").length==0 && u.getIntArray("road").length==0){
                int[] target=pixel(u.getCompound("route"));
                int steps=(int)Math.min(w+h,Math.hypot((double)target[0]-raw[0],(double)target[1]-raw[1])/6);
                for(int j=2;j<steps;j++){
                    int ax=(int)(raw[0]+((double)target[0]-raw[0])*j/steps);
                    int ay=(int)(raw[1]+((double)target[1]-raw[1])*j/steps);
                    if(inside(ax,ay))g.fill(ax,ay,ax+2,ay+2,MIL_AMBER);
                }
            }
            badge(g,f,u,p[0],p[1],marked,hot || overRow);
            if(u.getBoolean("damage")){
                int color=u.getBoolean("service")?MIL_PHOS:MIL_AMBER;
                g.fill(p[0]-13,p[1]-11,p[0]-4,p[1]-2,INK);
                g.fill(p[0]-10,p[1]-10,p[0]-7,p[1]-3,color);
                g.fill(p[0]-12,p[1]-8,p[0]-5,p[1]-5,color);
            }
            if(marked && age-flash<7)RadioCopChrome.ring(g,p[0],p[1],12+age-flash,1,MIL_PHOS);
            if(marked || hot || overRow || view.pxPerBlock>=.25){
                String id=Integer.toString(roster.number(u));
                int tx=p[0]+10-f.width(id),ty=p[1]-11;
                g.fill(tx-1,ty,p[0]+11,ty+10,0xff101418);
                g.drawString(f,id,tx,ty+1,hot || overRow?GOLD:marked?GREEN:WHITE,false);
            }
            if((hot || selected) && u.contains("legX")){
                int[] next=view.worldToScreen(u.getDouble("legX"),u.getDouble("legZ"),x,y,w,h);
                double dx=(double)next[0]-raw[0],dy=(double)next[1]-raw[1];
                int steps=(int)Math.min(w+h,Math.hypot(dx,dy)/6);
                for(int j=2;j<steps;j++){
                    int ax=(int)(raw[0]+dx*j/steps),ay=(int)(raw[1]+dy*j/steps);
                    if(inside(ax,ay))g.fill(ax,ay,ax+2,ay+2,MIL_FRIEND);
                }
                if(inside(next[0],next[1]) && steps>2)RadioCopChrome.ring(g,next[0],next[1],4,1,MIL_FRIEND);
            }
            if(hot)hover=(footOnly() && selectable(u) && (u.getBoolean("ride") || u.getBoolean("lift"))?
                    (u.getBoolean("lift")?"右键降落接人 · ":"右键登车 · "):"")+roster.number(u)+"  "+description(u)+(u.getInt("eta")>0?" · 约 "+u.getInt("eta")+" 秒":"");
        }
        var active=targets();
        if(!heli.active() && link.ready() && !landing && !box && !pan && (right || inside(a,b) && control(a,b)==0)){
            boolean building=sight<0 && !handheld && !right && mode==0 && placeArgs.isEmpty() && !switchHit(a,b)
                && (hover.isEmpty() || ground() && (types(true)&1)!=0)
                && (active.isEmpty() || (types(true)&1)!=0) && lots.draw(g,f,a,b,ground());
            if(building)hover="";
            if(!building && sight<0)movement.draw(g,f,a,b,link,active.isEmpty()?0:roster.number(active.get(0)));
        }
        if(box) {
            int l=Math.min(startX,a),t=Math.min(startY,b),right=Math.max(startX,a),bottom=Math.max(startY,b);
            g.fill(l,t,right,bottom,0x303cff6a);
            int count=projected.size();
            int color=count>8?MIL_AMBER:MIL_PHOS;
            g.renderOutline(l,t,right-l+1,bottom-t+1,color);
            if(preview){
                String text=count>8?"超过 8 组":count+" 组";
                int tx=Math.max(x+3,Math.min(x+visibleW()-f.width(text)-4,right+4)),ty=Math.max(y+2,t-13);
                g.fill(tx-2,ty-1,tx+f.width(text)+2,ty+10,0xf2101418);
                g.drawString(f,text,tx,ty,color,false);
            }
        } else if(hover.isEmpty() && !formationTip.isEmpty() && !pan && !right && !landing){
            int cap=Math.max(1,Math.min(220,visibleW()-16));
            var lines=f.split(net.minecraft.network.chat.Component.literal(formationTip),cap);
            int height=lines.size()*11+6;
            int tx=Math.max(x+3,Math.min(a+12,x+visibleW()-cap-10));
            int ty=Math.max(y+3,Math.min(b+14,y+h-height-3));
            g.fill(tx,ty,tx+cap+7,ty+height,0xf2101418);
            g.fill(tx,ty,tx+2,ty+height,MIL_FRIEND);
            for(int j=0;j<lines.size();j++)g.drawString(f,lines.get(j),tx+5,ty+3+j*11,MIL_TEXT,false);
        } else if(!hover.isEmpty()) {
            String text=f.plainSubstrByWidth(hover,visibleW()-16);
            int tx=Math.max(x+4,Math.min(x+visibleW()-f.width(text)-6,a+14)),ty=Math.max(y+3,b-24);
            g.fill(tx-3,ty-2,tx+f.width(text)+4,ty+11,0xf2101418);
            g.drawString(f,text,tx,ty,MIL_TEXT,false);
        }
    }

    private int bottom(){return y+h-74;}
    private int primaryTop(){return bottom()-(tab==0 && h>=355?15:0);}
    private int visible(){return Math.max(1,(primaryTop()-y-54)/rowHeight());}
    private int total(){return switch(tab) {
        case 0,3 -> rows.size();
        case 1 -> hasRoute()?queue().size()+1:link.options().size();
        default -> link.active()?6:0;
    };}
    private void clamp(){scroll=Math.min(Math.max(0,scroll),Math.max(0,total()-visible()));}
    private void cell(GuiGraphics g,Font f,int top,int i,int n,String name,boolean selected,boolean available) {
        int l=rail+4+(rw-4)*i/n,r=rail+4+(rw-4)*(i+1)/n;
        if(top==bottom() && n==4 && top!=primaryTop()){
            int k=primaryTop();
            boolean hot=available && mx>=l && mx<r && my>=k && my<top+17;
            int color=!available?FADE:hot?GOLD:selected?GREEN:WHITE;
            g.fill(l,k,r-2,top+17,hot?0xff393220:selected?SELECT:0xff11211d);
            g.renderOutline(l,k,r-l-2,32,selected?0xff4e9e69:EDGE);
            icon(g,9+i,(l+r)/2-6,k+5,color);
            g.drawString(f,name,(l+r-2-f.width(name))/2,k+18,color,false);
            return;
        }
        boolean hot=available && mx>=l && mx<r && my>=top && my<top+17;
        boolean tabs=top==y+32;
        int color=!available?FADE:hot?GOLD:selected?GREEN:WHITE;
        g.fill(l,top,r-1,top+17,hot?0xff393220:selected?SELECT:tabs?INK:0xff11211d);
        if(!tabs)g.renderOutline(l,top,r-l-1,17,selected?0xff4e9e69:EDGE);
        if(selected && tabs)g.fill(l+3,top+16,r-4,top+17,GREEN);
        boolean glyph=top==bottom() && n==4 && tab!=3 && (tab!=1 || editing()==null)
            && r-l>=f.width(name)+16;
        String text=f.plainSubstrByWidth(name,r-l-5);
        int tx=(l+r-f.width(text)-(glyph?12:0))/2;
        if(glyph)icon(g,9+i,tx,top+4,color);
        g.drawString(f,text,tx+(glyph?12:0),top+4,color,false);
    }
    private void line(GuiGraphics g,Font f,int offset,int top,String name,int color) {
        g.drawString(f,f.plainSubstrByWidth(name,rw-offset-4),rail+offset,top,color,false);
    }
    private static String description(CompoundTag u){
        return RadioContacts.describe(u);
    }
    private String moods(){
        int calm=0,nervous=0,pinned=0;
        for(var u:rows)if(selected(u))switch(u.getString("mood")){
            case "冷静"->calm++;
            case "慌张"->nervous++;
            case "被压制"->pinned++;
        }
        StringJoiner parts=new StringJoiner("  ");
        if(calm>0)parts.add("冷静 "+calm);
        if(nervous>0)parts.add("慌张 "+nervous);
        if(pinned>0)parts.add("被压制 "+pinned);
        return parts.toString();
    }
    private void drawMember(GuiGraphics g,Font f,CompoundTag u,int top,boolean hot,boolean shared) {
        boolean on=selected(u),enabled=selectable(u),large=rowHeight()>20;
        boolean linked=selection.contains(u.getString("key"));
        int left=rail+5,right=rail+rw-5,end=top+rowHeight()-1;
        int color=!enabled?FADE:hot?GOLD:WHITE;
        g.fill(left,top,right,end,hot?0xff392e1a:on?0xff143225:INK);
        g.fill(left+6,end,right-4,end+1,0xff1d322b);
        if(linked)g.fill(left,top,left+2,end,on?GREEN:FADE);
        int mid=top+rowHeight()/2;
        if(large){
            g.renderOutline(right-12,mid-4,9,9,on?GREEN:EDGE);
            if(on)icon(g,13,right-12,mid-4,GREEN);
            right-=12;
            int n=Math.max(1,Math.min(6,u.getInt("count")));
            int start=left+13-(3*n)/2;
            for(int i=0;i<n;i++)g.fill(start+i*3,mid+7,start+i*3+2,mid+9,on?GREEN:0xff75bde8);
        }
        badge(g,f,u,left+13,mid-(large?3:0),false,false);
        var current=u.getCompound("route");
        String state=u.contains("detail") && !current.getBoolean("house")?u.getString("detail"):u.getString("state");
        if(current.hasUUID("fastBatch") && u.getBoolean("active"))state="快移 · "+state;
        String id=roster.number(u)+" "+label(u)+" ×"+u.getInt("count");
        String mood=u.getString("mood");
        int level=mood.equals("被压制")?3:mood.equals("慌张")?2:mood.equals("冷静")?1:0;
        int moodColor=level==3?0xffff9957:level==2?GOLD:GREEN;
        if(level>0){
            if(u.contains("activity") && !current.getBoolean("house"))state=u.getString("activity");
        }
        String remote=RadioContacts.remoteStatus(u);
        if(!remote.isEmpty() && !current.getBoolean("house"))state=remote;
        if(u.getBoolean("damage"))state=u.getString("detail");
        boolean danger=u.getBoolean("damage") || state.startsWith("受压") || state.startsWith("受击");
        int tx=left+26,ty=top+(large?(rowHeight()-21)/2:5);
        if(large){
            String owner=shared?"":f.plainSubstrByWidth(u.getString("owner"),(right-tx-6)/3);
            int sx=right-6-f.width(owner);
            String withProfile=id+" · "+u.getString("profile");
            if(level>0 && f.width(withProfile)<=sx-tx-3)id=withProfile;
            g.drawString(f,f.plainSubstrByWidth(id,sx-tx-3),tx,ty,color,false);
            g.drawString(f,owner,sx,ty,GRAY,false);
            ty+=12;
            int dist=u.getInt("distance");
            String extra=u.getInt("eta")>0?u.getInt("eta")+"s":
                dist>0 && u.contains("route")?dist+"m":"";
            if(level>0){
                g.drawString(f,mood,tx,ty,moodColor,false);
                tx+=f.width(mood)+5;
                if(f.width(state)+f.width(extra)+9>right-tx)extra="";
            }
            if(!extra.isEmpty()){
                right-=3+f.width(extra);
                g.drawString(f,extra,right,ty,MIL_AMBER,false);
            }
        }
        if(!large && level>0){
            id=roster.number(u)+" "+label(u);
            if(state.startsWith("进楼 "))state=state.replace("进楼 ","入").replace(" · 就位 "," 位");
            state=mood+" "+state;
        }
        String status=f.plainSubstrByWidth(state,large?right-tx-4:level>0?right-tx-f.width(id)-5:rw/3);
        int sx=large?tx:right-2-f.width(status);
        if(!large)g.drawString(f,f.plainSubstrByWidth(id,sx-tx-2),tx,ty,color,false);
        g.drawString(f,status,sx,ty,!enabled?FADE:danger?0xffff8068:state.contains("交战") ||
                remote.isEmpty() && u.contains("detail")?GOLD:0xffbed2c9,false);
    }
    public void draw(GuiGraphics g,Font f,int a,int b) {
        mx=a;my=b;
        header(g,f);
        String hint=landing?"左键指定降落点  ·  Esc 取消"+(lift(false)==null?"  ·  可用 CH-53 ×"+RadioStockView.lift():""):
            !placeArgs.isEmpty()?"左键指定新位置   Esc 取消":movement.follow?"跟随中   G 解除跟随":
            !drawer && age<noticeUntil?notice:!link.mayOrder()?link.status():
            mode!=0?"右键"+RegionLink.PRESETS[mode]+"  ·  Esc 取消":"";
        if(!handheld && hint.isEmpty() && selection.automatic() && !link.active())hint="右击放置兵牌  ·  选组后右击敌标攻击";
        if(plotting)hint=startSurvey==null?"航测  ·  左击起点   Esc 取消":"左击终点  ·  最长 1536 米   右击取消";
        else if(!network && !flight().isEmpty() && hint.isEmpty())hint=flight();
        boolean cursor=inside(a,b) && control(a,b)==0;
        if(hint.isEmpty() && link.ready() && contacts.size>0){
            hint="红色目击  ·  灰色旧位置";
        }
        if(heliLayer() && heli.visible()){
            if(heli.active())hint="";
            else if(selection.automatic() && age>=noticeUntil && !drawer && !link.active())hint=heli.hint();
            g.enableScissor(x,y,x+visibleW(),y+h-21);
            g.pose().pushPose();
            try{
                g.pose().translate(0,0,70);
                heli.draw(g,heliView,a,b);
            }finally{g.pose().popPose();g.disableScissor();}
        }
        instruments(g,f,x,y,visibleW(),h,view,cursor?a:-1,cursor?b:-1,hint);
        controls(g,f,x,y,visibleW(),drawer,relief,lines,rows.size(),selection.size(),control(a,b));
        if(!handheld&&!network&&link.ready()){
            depots.draw(g,f,a,b,x,y,w,h,visibleW(),!plotting&&!signalPoint&&!landing&&placeArgs.isEmpty()
                    && !heli.active()&&mode==0&&selection.automatic()&&!box&&!right);
            if(depots.modal())return;
        }
        if(!drawer || network)return;
        int count=0,men=0,active=0,blocked=0;
        String focus="全部";
        for(var u:rows)if(selected(u)){
            count++;
            if(!selectable(u))blocked++;
            else if(u.getBoolean("active"))active++;
            if(u.getInt("type")==1)men+=u.getInt("count");
            if(selection.solo()!=null)focus=roster.number(u)+"  "+label(u);
        }
        if(selection.focus()!=0)focus=TYPES[Integer.numberOfTrailingZeros(selection.focus())];
        if(selection.solo()==null && selection.focus()==0 && types(true)==1)focus="步兵";
        String title=selection.automatic()?"自动调度":count==0?"选择班组":focus+"  /  "+count+" 组"+(men>0?"  "+men+" 人":"");
        plate(g,rail,y,rw,h);
        g.fill(rail,y,rail+27,y+2,GREEN);
        g.drawString(f,f.plainSubstrByWidth(title,rw-30),rail+8,y+6,WHITE,false);
        icon(g,8,rail+rw-16,y+6,a>=rail+rw-21 && b>=y && b<y+19?GREEN:GRAY);
        String summary=blocked>0?"不可用 "+blocked+" 组，请重选":count==0?link.status():count>1?
            "执行 "+active+"   待命 "+(count-active):hasRoute()?"执行中   后续 "+queue().size():"右键移动   F 定位";
        String mix=count>1?moods():"";
        if(!mix.isEmpty() && blocked==0)summary=mix;
        int cap=rw-14;
        if(f.width(summary)>cap && !mix.isEmpty() && blocked==0)summary=mix.replace(" ","");
        line(g,f,8,y+18,f.plainSubstrByWidth(link.ready()?summary:link.status(),cap),link.ready() && blocked==0?GRAY:GOLD);
        cell(g,f,y+32,0,4,"班组",tab==0,true);
        cell(g,f,y+32,1,4,hasRoute()?"路线":"同队",tab==1,true);
        cell(g,f,y+32,2,4,"调度",tab==2,true);
        cell(g,f,y+32,3,4,"编制",tab==3,!handheld);
        String common=rows.isEmpty()?"":rows.get(0).getString("owner");
        for(var row:rows)if(!common.equals(row.getString("owner"))){common="";break;}
        boolean shared=!common.isEmpty() && tab==0 && rowHeight()>20 && f.width(common)+f.width(title)+38<=rw;
        if(shared)g.drawString(f,common,rail+rw-24-f.width(common),y+6,GRAY,false);
        clamp();
        if(total()==0)line(g,f,8,y+60,tab==0?"暂无可用成员":tab==1?"暂无同队任务":"下令后可调度",MIL_MUTED);
        for(int i=0;i<visible() && i+scroll<total();i++) {
            int index=i+scroll,top=y+52+i*rowHeight();
            boolean hot=a>=rail && a<rail+rw && b>=top && b<top+rowHeight();
            if(hot)g.fill(rail+3,top,rail+rw,top+rowHeight(),0x88c87818);
            int color=hot?MIL_AMBER:MIL_TEXT;
            if(tab==0 || tab==3) {
                CompoundTag u=rows.get(index);
                String k=u.getString("key");
                if(k.isEmpty()){line(g,f,8,top+5,u.getString("name")+" · "+u.getString("state"),MIL_MUTED);continue;}
                drawMember(g,f,u,top,hot,shared);
            } else if(tab==1) {
                CompoundTag p=hasRoute()?(index==0?route():queue().getCompound(index-1)):link.options().getCompound(index);
                String head=hasRoute()?(index==0?"当前":Integer.toString(index)):"加入 "+p.getString("name");
                if(editing()!=null){
                    if(index==editIndex)g.fill(rail+4,top,rail+rw-3,top+18,0x553cff6a);
                    head+=p.getBoolean("house")?" 进驻":p.hasUUID("fastBatch")?" 快移":" "+RegionLink.PRESETS[Math.max(0,Math.min(3,p.getInt("order")))];
                }
                line(g,f,9,top+5,head+"   "+p.getInt("x")+", "+p.getInt("z"),color);
            } else {
                int priority=link.plan.getInt("priority");
                String label=index==5?"优先级    "+PRIORITY[priority]:
                    ((link.plan.getInt("mask")&(1<<index))!=0?"[+]  ":"[–]  ")+TYPES[index];
                line(g,f,10,top+5,label,link.leader()?color:MIL_MUTED);
            }
        }
        if(tab==0 && count>0 && primaryTop()-(y+52+rows.size()*rowHeight())>=46){
            int top=primaryTop()-44;
            g.fill(rail+6,top,rail+rw-4,top+1,EDGE);
            StringJoiner ids=new StringJoiner("  ");
            for(var u:rows)if(selected(u))ids.add(Integer.toString(roster.number(u)));
            line(g,f,9,top+5,"指令   "+ids,WHITE);
            if(count==1){
                for(var u:rows)if(selected(u)){
                    line(g,f,9,top+18,u.contains("mood") || u.contains("model")?description(u):"位置  "+u.getInt("x")+", "+u.getInt("z"),MIL_TEXT);
                    CompoundTag target=u.getCompound("route");
                    line(g,f,9,top+30,target.contains("x")?"目标  "+target.getInt("x")+", "+target.getInt("z"):u.getString("state"),MIL_AMBER);
                }
            }else{
                if(targets().stream().filter(row->row.getInt("type")==2).count()>1){
                    line(g,f,9,top+18,"车队 · 自动分配停车位",MIL_TEXT);
                    line(g,f,9,top+30,"按车宽留距 · Shift 追加",MIL_AMBER);
                }else{
                    boolean mixed=(types(true)&3)==3;
                    line(g,f,9,top+18,mixed?"双击右键  ·  车辆优先走公路":"Tab 轮选   Shift 加选",MIL_TEXT);
                    line(g,f,9,top+30,mixed?"步兵自动搭乘，满员后步行":footOnly()?"右键载具搭乘 · J 合班":"双击兵牌选中视野内同类",mixed?MIL_AMBER:MIL_TEXT);
                }
            }
        }
        if(total()>visible()) {
            int length=visible()*rowHeight();
            g.fill(rail+rw-3,y+52+length*scroll/total(),rail+rw,y+52+length*(scroll+visible())/total(),MIL_AMBER);
        }

        if((tab==0 || tab==3) && a>=rail && a<rail+rw && b>=y+52 && b<y+52+visible()*rowHeight()){
            int index=scroll+(b-y-52)/rowHeight();
            if(index<rows.size() && rows.get(index).contains("mood")){
                String text=f.plainSubstrByWidth(description(rows.get(index)),visibleW()-12);
                int tx=rail-f.width(text)-9;
                g.fill(tx-3,b-4,rail-4,b+9,0xf2101418);
                g.drawString(f,text,tx,b-2,MIL_TEXT,false);
            }
        }
        if(tab==3 || tab==1 && editing()!=null)drawTools(g,f);
        else {
            for(int i=0;i<4;i++)cell(g,f,bottom(),i,4,i==0?"移动":RegionLink.PRESETS[i],!landing && mode==i,link.mayOrder());
            cell(g,f,bottom()+19,0,3,"自动",selection.automatic(),link.mayOrder());
            cell(g,f,bottom()+19,1,3,"撤尾",false,link.mayOrder()&&!queue().isEmpty());
            cell(g,f,bottom()+19,2,3,link.mayOrder()?(age<confirm?"确认":"取消"):"退出",false,link.active() || hasRoute());
            boolean board=(types(true)&1)!=0 && lift(false)!=null;
            if(footOnly()){
                boolean riding=targets().stream().anyMatch(u->u.getInt("riders")>0);
                cell(g,f,bottom()+38,0,2,riding?"U 下车":board?"登机":"右键载具",false,riding || board);
                cell(g,f,bottom()+38,1,2,"J 合班",false,canOrganize(1));
                line(g,f,7,bottom()+59,age<noticeUntil?notice:"右键载具搭乘 · 满员拆队",age<noticeUntil?GOLD:GRAY);
                return;
            }
            boolean unload=lift(true)!=null || selection.automatic() && !handheld;
            if(unload)cell(g,f,bottom()+38,0,board?2:1,lift(true)!=null?"U 降落 / 卸载":"呼叫 CH-53",landing,true);
            if(board)cell(g,f,bottom()+38,unload?1:0,unload?2:1,"登机",false,link.mayOrder());
            if(!unload && !board){
                cell(g,f,bottom()+38,0,2,repairCandidate()!=null?"请求维修":"I 选步兵",false,true);
                cell(g,f,bottom()+38,1,2,"F 定位",false,count>0);
            }
            line(g,f,7,bottom()+59,age<noticeUntil?notice:landing?"点选降落位置":tab==0?"单击选组 · 右击定位":tab==1?"左击定位或加入":"滚轮浏览 · 点击切换",age<noticeUntil || landing?GOLD:GRAY);
        }
    }
    public void footer(GuiGraphics g,Font f,int width,int top){
        if(heliLayer() && heli.active()){
            g.drawString(f,f.plainSubstrByWidth(heli.hint()+"   F 自由开火   H 禁火   R 返航   Esc 取消",width-16),8,top,GOLD,false);
            return;
        }
        if(width>=575){
            int px=x+2;
            for(String pair:new String[]{"右键 移动/攻击","双击 快移","Shift 追加","M 底图","Tab 轮选","F 居中","Esc 返回","Ctrl+数字 存组","I 步兵","G 跟随","B 边移"}){
                int split=pair.indexOf(' ');
                String key=pair.substring(0,split),name=pair.substring(split+1);
                int len=f.width(key)+6;
                if(px+len+f.width(name)+5>width-8)break;
                g.fill(px,top-1,px+len,top+10,0xff183026);
                g.drawString(f,key,px+3,top,GREEN,false);
                g.drawString(f,name,px+len+3,top,WHITE,false);
                px+=len+f.width(name)+14;
            }
            return;
        }
        String keys=width<440?"右键移动   双击快移   M 底图   Tab 轮选   Esc 返回":
            "右键移动   双击快移   Shift 追加   M 底图   F 居中   Ctrl+数字存组   Tab 轮选   Esc 返回";
        g.drawString(f,f.plainSubstrByWidth(keys,width-16),8,top,GRAY,false);
    }

    private boolean selectionStillMatches(String keys){
        StringJoiner ids=new StringJoiner(",");
        for(var u:rows)if(selected(u))ids.add(u.getString("key"));
        // Old squads usually disappear in the same snapshot as the reorganization acknowledgement.
        return selection.size()==keys.split(",").length && Arrays.stream(keys.split(",")).allMatch(selection::contains)
            || ids.toString().equals(keys);
    }
    private boolean canOrganize(int col){
        if(!footOnly() || inFlight!=null || !waypoints.isEmpty())return false;
        int n=0,men=0;
        for(var u:rows)if(selected(u)){
            if(!u.getBoolean("mine") || !selectable(u))return false;
            men+=u.getInt("count");n++;
        }
        return col==0?n==1 && men>1:n>1 && (col==2 || men<=5);
    }
    private void drawTools(GuiGraphics g,Font f){
        if(tab==3){
            String[] names={"拆班","合班","均分"};
            for(int i=0;i<3;i++){
                boolean armed=age<rosterUntil && pendingRoster.equals(ORGANIZE[i]);
                cell(g,f,bottom(),i,3,armed?"确认":names[i],armed,canOrganize(i));
            }
            cell(g,f,bottom()+19,0,2,"投掷烟幕",false,footOnly());
            cell(g,f,bottom()+19,1,2,"标记橙烟",signalPoint,footOnly());
            line(g,f,8,bottom()+40,signalPoint?"左键选标记点 · 右键取消":"全班投烟仅一次 · 合班上限 5 人",MIL_TEXT);
            line(g,f,8,bottom()+57,age<noticeUntil?notice:"仅限自己的步兵",MIL_AMBER);
            return;
        }
        CompoundTag row=editing();
        if(row==null)return;
        int size=queue().size();
        editIndex=Math.min(editIndex,size);
        cell(g,f,bottom(),0,2,roster.number(row)+" 班",true,true);
        cell(g,f,bottom(),1,2,"切换班组",false,editable().size()>1);
        boolean ok=link.mayOrder() && selectable(row);
        cell(g,f,bottom()+19,0,3,"改点",!placeArgs.isEmpty(),ok);
        cell(g,f,bottom()+19,1,3,"前移",false,ok && editIndex>1);
        cell(g,f,bottom()+19,2,3,editIndex==0?"跳过":"删除",false,ok && size>0);
        line(g,f,8,bottom()+41,"当前目标 + "+size+" 个后续点",MIL_TEXT);
        line(g,f,8,bottom()+56,age<noticeUntil?notice:"点击节点选择并定位",MIL_AMBER);
    }
    private void mergeSelected(){
        if(!canOrganize(1)){note("选中至少两支己方步兵班 · 合计最多 5 人");return;}
        rosterChangedAt=age;submit("merge",null,recipients(false),false);
    }
    private void toolClick(int col,double a,double b){
        if(tab==3){
            if(b>=bottom()+19 && b<bottom()+36){
                if(!footOnly()){note("请单独选中步兵班组");return;}
                signalPoint=a>=rail+4+(rw-4)/2;
                if(!signalPoint)submit("smoke",null,recipients(false),false);
                return;
            }
            if(b>=bottom()+17 || !canOrganize(col)){note("请检查归属、人数和选组");return;}
            String op=ORGANIZE[col];
            if(age<rosterUntil && op.equals(pendingRoster)){
                rosterChangedAt=age;submit(op,null,recipients(false),false);pendingRoster="";
            }else{
                pendingRoster=op;rosterUntil=age+48;note("重编清除本组路线，再点确认");
            }
            return;
        }
        CompoundTag row=editing();
        if(row==null)return;
        if(b<bottom()+17){
            if(a<rail+rw/2)view.center(row.getDouble("x")+offset(),row.getDouble("z"));
            else{
                var list=editable();
                editKey=list.get((list.indexOf(row)+1)%list.size()).getString("key");
                scroll=editIndex=0;placeArgs="";
            }
            return;
        }
        if(b<bottom()+19 || b>=bottom()+36 || !link.mayOrder() || !selectable(row))return;
        CompoundTag t=row.getCompound("route");
        String args=row.getString("key")+"|"+t.getUUID("id")+"|"+t.getLong("version")+"|"+editIndex;
        placeArgs="";
        if(col==0){placeArgs=args;noticeUntil=0;}
        else if(col==1 && editIndex>1)submit("earlier",null,args,false);
        else if(col==2 && !queue().isEmpty())submit("omit",null,args,false);
    }
    private boolean selectable(CompoundTag u) {
        return !u.getString("key").isEmpty() && u.getBoolean("available") &&
            (!link.active() || (link.plan.getInt("mask")&u.getInt("type"))!=0);
    }
    private String recipients(boolean transport){
        if(selection.automatic())return transport?null:"*";
        Set<String> available=new HashSet<>();
        List<String> keys=new ArrayList<>();
        for(var u:rows){
            if(!selectable(u))continue;
            String key=u.getString("key");
            available.add(key);
            if(selected(u) && (!transport || u.getInt("type")==1))keys.add(key);
        }
        if(keys.isEmpty() && !transport)return null;
        if(selection.focus()==0 && selection.solo()==null && !transport && selection.encode(available)==null)return null;
        if(transport && (types(true)&1)!=0 && keys.isEmpty())return null;
        if(transport){
            CompoundTag ch=lift(false);
            if(ch==null || !selectable(ch))return null;
            keys.add(ch.getString("key"));
        }
        return String.join(",",keys);
    }
    private void submit(String action,BlockPos point,String keys,boolean append){
        if(tap!=null)flushTap();
        if(!link.mayOrder() || !initialized){note(link.ready()?"仅发起人可下令":link.status());return;}
        if(keys==null){note(selection.size()==0?"请先选择班组":"编组变化，请重新选择");return;}
        if(waypoints.size()>=12){note("等待指令回执");return;}
        lastPick="";lastGroup=confirm=0;
        if(append && keys.equals("*")){
            if(!action.equals("advance")){note("请先选中单位");return;}
            action="enqueue";keys="";
        }else if(append)action="+"+action;
        cue.accept(1.05f);
        MapOrder click=new MapOrder(action,point,keys);
        if(waypoints.isEmpty() && !link.busy() && age>=waitUntil && link.send(action,point,keys)){
            inFlight=click;waitUntil=age+2;
        }else waypoints.addLast(click);
        echo=point;orderTick=age;rejected=false;
        echoText=action.startsWith("atk")?"攻击":action.equals("signal")?"橙烟":action.equals("smoke")?"烟幕":action.endsWith("fast")?"快速移动":action.endsWith("enter")?"进驻建筑":action.startsWith("line")?"队形":action.equals("place")?"改点":action.equals("embark")?"搭乘":action.equals("dismount")?"下车":action.endsWith("board")?"登机":action.endsWith("unload")?"降落":
            (append?"追加 ":"")+(mode==0?"移动":RegionLink.PRESETS[mode]);
    }
    private final RadioContacts contacts=new RadioContacts();
    private void drawContacts(GuiGraphics g,Font f){
        contacts.clear();
        if(!link.ready())return;
        ListTag reports=link.data.getList("contacts",10);
        // Prefer an observed vehicle as the anchor. A cluster never snaps an
        // order to an average position or to an old report behind a live one.
        for(int priority=5;priority>=0;priority--)for(int j=0;j<reports.size();j++){
            CompoundTag r=reports.getCompound(j);
            boolean stale=r.getBoolean("lost");
            int kind=r.getInt("vehicle76");
            if((stale?0:RadioContacts.priority(kind))!=priority)continue;
            int wx=r.getInt("x"),wz=r.getInt("z");
            int[] pt=view.worldToScreen(wx+.5,wz+.5,x,y,w,h);
            int cx=pt[0],cy=pt[1];
            if(!inside(cx,cy)||control(cx,cy)!=0||cy<y+12||cy>=y+h-29||cx<x+10||cx>x+visibleW()-11)continue;
            if(!stale && r.getBoolean("inside")){
                var lot=lots.hit(new BlockPos(wx,0,wz));
                if(lot!=null)lots.occupied(g,lot);
            }
            contacts.add(cx,cy,wx,wz,kind,stale,r.getInt("contact"));
        }
        for(int i=contacts.size-1;i>=0;i--){
            int cx=contacts.x(i),cy=contacts.y(i);
            boolean live=i<contacts.live;
            int radius=live?9:4,ink=live?0xffff7965:0x999faeae;
            for(int row=-radius;row<=radius;row++){
                int off=radius-Math.abs(row);
                if(live && off>0)g.fill(cx-off+1,cy+row,cx+off,cy+row+1,0xff241a1a);
                g.fill(cx-off,cy+row,cx-off+1,cy+row+1,ink);
                if(off>0)g.fill(cx+off,cy+row,cx+off+1,cy+row+1,ink);
            }
            if(!live)continue;
            g.drawCenteredString(f,contacts.glyph(i),cx,cy-4,0xffffe6df);
            int n=contacts.count(i);
            if(n>1){
                String number=Integer.toString(n);
                int left=Math.min(cx+5,x+visibleW()-f.width(number)-5);
                g.fill(left,cy-10,left+f.width(number)+4,cy,0xff8f312b);
                g.drawString(f,number,left+2,cy-9,0xffffffff,false);
            }
        }
    }
    private void issue(double a,double b,boolean append) {
        int hit=ground()?contacts.hit(a,b,false):-1;
        if(hit>=0){
            String keys=recipients(false);
            if(keys!=null)groundClick(new BlockPos(contacts.worldX(hit),0,contacts.worldZ(hit)),keys,append,a,b);
            return;
        }
        Vec3 at=view.screenToWorld(a,b,x,y,w,h);
        if(at==null)return;
        if(ground() && (types(true)&1)!=0 && lots.hit(BlockPos.containing(at))!=null){
            String recipients=recipients(false);
            if(recipients==null){note("请重新选择步兵");return;}
            groundClick(BlockPos.containing(at),recipients,append,a,b);
            return;
        }
        if(footOnly()){
            CompoundTag vehicle=null;
            double nearest=11;
            for(var u:rows){
                if(!selectable(u) || !(u.getBoolean("ride") || u.getBoolean("lift")))continue;
                int[] icon=badges.get(u.getString("key"));
                if(icon==null)continue;
                double d=Math.max(Math.abs(icon[0]-a),Math.abs(icon[1]-b));
                if(d<nearest){nearest=d;vehicle=u;}
            }
            if(vehicle!=null){
                String foot=recipients(false);
                if(foot==null){note("请重新选择步兵");return;}
                tap=null;
                submit("embark",BlockPos.containing(vehicle.getDouble("x"),0,vehicle.getDouble("z")),
                        foot+","+vehicle.getString("key"),false);
                return;
            }
        }
        String keys=recipients(false);
        if(keys!=null && ground())groundClick(BlockPos.containing(at),keys,append,a,b);
        else submit(RegionLink.ORDERS[mode],BlockPos.containing(at),keys,append);
        mode=0;
    }
    private List<String> visibleKeys(int type){
        List<String> keys=new ArrayList<>();
        for(var u:rows)if(u.getInt("type")==type && selectable(u) && badges.containsKey(u.getString("key")))
            keys.add(u.getString("key"));
        return keys;
    }
    private void pickType(int type,boolean add){
        List<String> keys=visibleKeys(type);
        if(keys.isEmpty()){note("视野内没有可选单位");return;}
        pick(keys,add,false);reveal();
    }
    private void pick(List<String> keys,boolean add,boolean toggle) {
        heli.cancel();
        confirm=0;clearTools();cue.accept(.93f);flash=age;
        if(!selection.pick(keys,add,toggle))note("每次最多 8 组");
        else if(selection.size()==0){selection.restore(List.of(),true);drawer(false);}
        else drawer(true);
        mode=0;landing=false;
    }
    private void requestShuttle(double a,double b) {
        Vec3 at=view.screenToWorld(a,b,x,y,w,h);
        if(at==null)return;
        if(lift(true)!=null)submit("unload",BlockPos.containing(at),recipients(true),Screen.hasShiftDown());
        else if(selection.automatic() && !handheld){
            RadioNetChannel.sendToServer(RadioNetOpPacket.shuttle(station,at.x,at.z,""));
            echo=BlockPos.containing(at);orderTick=age;
        }else note("请选中 CH-53");
        landing=false;
    }
    private void sideClick(double a,double b,int button) {
        int rel=(int)b-y;
        int col=Math.min(2,Math.max(0,(int)((a-rail-4)*3/(rw-4))));
        if(rel>=32 && rel<49){
            int next=Math.min(3,Math.max(0,(int)((a-rail-4)*4/(rw-4))));
            if(next==3 && handheld)return;
            tab=next;scroll=confirm=0;clearTools();cue.accept(1f);return;
        }
        if(b>=bottom() && (tab==3 || tab==1 && editing()!=null)){
            if(button==0)toolClick(col,a,b);
            return;
        }
        if(button==0 && b>=primaryTop() && b<bottom()+17 && link.mayOrder()) {
            landing=false;mode=Math.min(3,Math.max(0,(int)((a-rail-4)*4/(rw-4))));return;
        }
        if(button==0 && b>=bottom()+38 && b<bottom()+55){
            if(footOnly()){
                if(a>=rail+4+(rw-4)/2){mergeSelected();return;}
                if(targets().stream().anyMatch(u->u.getInt("riders")>0)){
                    submit("dismount",null,recipients(false),false);return;
                }
                if(lift(false)==null){note("请右键点击友军载具图标");return;}
            }
            boolean both=lift(true)!=null;
            if(!both && !(selection.automatic() && !handheld) && ((types(true)&1)==0 || lift(false)==null)){
                CompoundTag repair=repairCandidate();
                if(a<rail+4+(rw-4)/2 && repair!=null){
                    submit("repair",null,repair.getString("key"),false);
                }else if(a<rail+4+(rw-4)/2)pickType(1,Screen.hasShiftDown());
                else centerSelection();
                return;
            }
            if((types(true)&1)!=0 && lift(false)!=null && (!both || a>=rail+4+(rw-4)/2)){
                var ch=lift(false);
                submit("board",BlockPos.containing(ch.getDouble("x"),0,ch.getDouble("z")),recipients(true),Screen.hasShiftDown());
                landing=false;
            }else if(both || selection.automatic() && !handheld){
                landing=!landing;box=false;noticeUntil=0;
            }
            return;
        }
        if(b>=bottom()+19 && b<bottom()+36 && button==0) {
            if(col==0 && link.mayOrder()) {
                selection.clear();drawer(false);
                landing=false;mode=confirm=0;
                if(link.data.getBoolean("scoped"))note("自动指令会替换独立路线");
            } else if(col==1 && link.mayOrder() && !queue().isEmpty())
                submit("pop",null,selection.automatic()?"":recipients(false),false);
            else if(col==2 && (link.active() || hasRoute())) {
                if(!link.mayOrder())link.send("leave",null,"");
                else if(age<confirm){submit("cancel",null,selection.automatic()?"":recipients(false),false);confirm=0;noticeUntil=0;}
                else {confirm=age+50;note("再点一次取消任务");}
            }
            return;
        }
        if(rel<52 || rel>=52+visible()*rowHeight())return;
        int i=scroll+(rel-52)/rowHeight();
        if(i>=total())return;
        if(tab==0 || tab==3) {
            CompoundTag u=rows.get(i);
            if(u.getString("key").isEmpty())return;
            lastPick="";
            if(button==1){movement.follow=false;view.center(u.getDouble("x")+offset(),u.getDouble("z"));}
            else if(selectable(u))pick(List.of(u.getString("key")),Screen.hasShiftDown(),true);
            else note("独立指令或类别未启用");
        } else if(tab==1) {
            if(!hasRoute()){if(button==0)link.join(link.options().getCompound(i));return;}
            editIndex=i;placeArgs="";movement.follow=false;
            CompoundTag p=i==0?route():queue().getCompound(i-1);
            view.center(p.getInt("x")+offset(),p.getInt("z"));
        } else if(link.leader() && button==0)link.send(i==5?"priority":"type",null,""+(1<<i));
    }
    public boolean press(double a,double b,int button) {
        if(!handheld&&!network&&link.ready()&&depots.press(a,b,button)){
            tap=null;box=pan=right=false;movement.cancel();movement.follow=false;return true;
        }
        int tool=control(a,b);
        if(button!=1 || drawer && a>=rail || b<y || tool!=0)flushTap();
        // A new drawer may open exactly under the first click. Treat the second
        // click as a map double-click, never as a command on the newly exposed rail.
        if(!reopenKeys.isEmpty()){
            List<String> saved=reopenKeys;reopenKeys=List.of();
            if(button==0 && !Screen.hasShiftDown() && age-pickTick<=6 && !lastPick.isEmpty()
                && Math.hypot(a-reopenX,b-reopenY)<4){
                lastPick="";
                List<String> allowed=rows.stream().filter(this::selectable).map(u->u.getString("key"))
                    .filter(saved::contains).toList();
                if(!allowed.isEmpty()){pick(allowed,false,false);reveal();}
                return true;
            }
        }
        if(b<y){
            int n=groupAt(a,b);
            if(n!=0 && button==0)shortcut(n);
            return true;
        }
        if(drawer && a>=rail){
            if(button==0 && b<y+19 && a>=rail+rw-21 && a<rail+rw)drawer(false);
            else if(a<rail+rw && b<y+h && button<=1)sideClick(a,b,button);
            return true;
        }
        if(tool!=0){if(button==0)activate(tool);return true;}
        if(!inside(a,b))return b>=y;
        if(button==2){pan=true;right=false;movement.cancel();movement.follow=false;return true;}
        if(b>=y+h-19)return true;
        if(plotting && button!=2){
            if(button!=0){plotting=false;startSurvey=null;return true;}
            var point=BlockPos.containing(view.screenToWorld(a,b,x,y,w,h));
            if(startSurvey==null)startSurvey=point;
            else if(Math.hypot(point.getX()-startSurvey.getX(),point.getZ()-startSurvey.getZ())<=1536){
                endSurvey=point;plotting=false;predicted=0;link.surveyStatus="等待航测";link.survey(startSurvey,point);
            }
            return true;
        }
        if(!placeArgs.isEmpty()){
            var point=view.screenToWorld(a,b,x,y,w,h);
            if(button==0 && point!=null)submit("place",BlockPos.containing(point),placeArgs,false);
            placeArgs="";return true;
        }
        if(signalPoint){
            var point=view.screenToWorld(a,b,x,y,w,h);
            if(button==0 && point!=null && footOnly())submit("signal",BlockPos.containing(point),recipients(false),false);
            signalPoint=false;return true;
        }
        if(landing && button==0){requestShuttle(a,b);return true;}
        if(button==1 && landing){landing=false;return true;}
        if(heliLayer() && !box && !right && heli.click(heliView,a,b,button,Screen.hasShiftDown())){
            if(button==0 && heli.active()){
                clearTools();selection.clear();drawer(false);lastPick="";confirm=noticeUntil=0;
            }
            return true;
        }
        if(button==1 && ground()){
            int hit=contacts.hit(a,b,false);
            if(hit>=0){
                submit("atk"+contacts.key(hit),new BlockPos(contacts.worldX(hit),0,contacts.worldZ(hit)),recipients(false),false);
                return true;
            }
        }
        if(button==1 && footOnly()){
            String recipients=recipients(false);
            if(recipients==null){note("请重选可用班组");return true;}
            pressX=a;pressY=b;right=true;shiftOrder=Screen.hasShiftDown();
            movement.start(a,b,recipients,targets().stream().map(u->u.getInt("count")).toList(),shiftOrder);
        }else if(button==1)issue(a,b,Screen.hasShiftDown());
        else if(button==0) {
            startX=(int)a;startY=(int)b;extend=Screen.hasShiftDown();box=true;
        }
        return true;
    }
    public boolean drag(double dx,double dy) {
        if(pan)view.panPixels(dx,dy);
        return box || pan || right;
    }
    public boolean release(double a,double b,int button) {
        if(button==1 && right){
            right=false;
            if(Math.hypot(a-pressX,b-pressY)<5){
                String start=movement.keys();movement.cancel();
                if(start.equals(recipients(false)))issue(pressX,pressY,shiftOrder);else note("班组已变化，请重选");
            }else if(movement.dragging()){
                MapOrder line=control(a,b)==0?movement.finish(a,b,mode):null;
                movement.cancel();
                if(line!=null){submit(line.action(),line.point(),line.keys(),false);mode=0;}
            }
            return true;
        }
        if(button==2 && pan){pan=false;return true;}
        if(!box || button!=0)return false;
        box=false;
        boolean tap=Math.hypot(startX-a,startY-b)<4;
        List<String> keys=new ArrayList<>();
        for(var entry:badges.entrySet()) {
            int[] p=entry.getValue();
            if(tap?Math.abs(p[0]-a)<=9 && Math.abs(p[1]-b)<=9:
                boxed(p,a,b)) {
                keys.add(entry.getKey());if(tap)break;
            }
        }
        if(!keys.isEmpty()) {
            for(var u:rows)if(!selectable(u))keys.remove(u.getString("key"));
            if(keys.isEmpty()){note("成员不可用");return true;}
        }
        String key=tap && keys.size()==1?keys.get(0):"";
        if(!key.isEmpty() && !extend && key.equals(lastPick) && age-pickTick<=6){
            lastPick="";
            for(var u:rows)if(key.equals(u.getString("key"))){pickType(u.getInt("type"),false);break;}
            return true;
        }
        if(!drawer && !extend && !key.isEmpty() && a>=rail-17 && rail<x+w){
            reopenX=(int)a;reopenY=(int)b;
            for(var u:rows)if(key.equals(u.getString("key"))){
                reopenKeys=visibleKeys(u.getInt("type"));break;
            }
        }
        lastPick=extend?"":key;pickTick=age;
        pick(keys,extend,tap);
        if(!keys.isEmpty())reveal();
        return true;
    }
    public boolean scroll(double a,double b,double delta) {
        if(depots.modal())return true;
        if(control(a,b)!=0)return true;
        if(!drawer || a<rail || b<y)return false;
        scroll-=Math.signum(delta);clamp();return true;
    }
    public boolean key(int key) {
        if(depots.key(key))return true;
        if(key!=340 && key!=344)flushTap();
        if(heliLayer() && heli.key(key))return true;
        if(key==256){
            if(plotting){plotting=false;startSurvey=null;return true;}
            if(signalPoint || !placeArgs.isEmpty() || right || age<rosterUntil && !pendingRoster.isEmpty()){
                clearTools();noticeUntil=0;return true;
            }
            if(landing || box || mode!=0 || confirm>age){landing=box=false;mode=confirm=0;}
            else if(drawer)drawer(false);else return false;
            return true;
        }
        if(key==77){relief=!relief;return true;}
        if(key==71){
            if(targets().isEmpty())note("请先选中班组");
            else{movement.follow=!movement.follow;if(movement.follow)centerSelection();}
            return true;
        }
        if(key==66){movement.edge=!movement.edge;note(movement.edge?"边缘平移已开":"边缘平移已关");return true;}
        if(key==70){centerSelection();return true;}
        if(key==73 && !handheld){pickType(1,Screen.hasShiftDown());return true;}
        if(key==258){
            clearTools();lastPick="";
            List<String> keys=new ArrayList<>();
            for(var u:rows)if(selection.contains(u.getString("key")))keys.add(u.getString("key"));
            selection.cycle(types(false),keys);confirm=0;landing=false;mode=0;reveal();
            return true;
        }
        if(key==74 && footOnly()){mergeSelected();return true;}
        if(key==85){
            if(footOnly() && targets().stream().anyMatch(u->u.getInt("riders")>0)){
                submit("dismount",null,recipients(false),false);return true;
            }
            if(lift(true)!=null){landing=true;box=false;noticeUntil=0;}
            else note("请先选中 CH-53");
            return true;
        }
        if(key>=49 && key<=57) {
            shortcut(key-48);
            return true;
        }
        return false;
    }
}
