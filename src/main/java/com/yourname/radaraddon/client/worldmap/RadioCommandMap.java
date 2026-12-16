package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.client.RadioSelection;
import com.yourname.radaraddon.client.RegionLink;
import com.yourname.radaraddon.network.RegionRequest;
import com.yourname.radaraddon.network.RadioNetChannel;
import com.yourname.radaraddon.network.RadioNetOpPacket;
import com.yourname.radaraddon.radionet.AirSupportCatalog;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static com.yourname.radaraddon.client.screen.RadarWorkstationUi.*;
import static com.yourname.radaraddon.radionet.RadioMarkSnap.*;

/** Direct manipulation of the station map. Uses the station's own view, friendly symbols and marker menu. */
public final class RadioCommandMap {
    private final RadioSelection selection;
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
    private boolean right,shiftOrder;
    private int editIndex,flash=-30,rosterUntil,rosterChangedAt;
    private String editKey="",placeArgs="",pendingRoster="";
    private static final String[] ORGANIZE={"split","merge","balance"};
    private List<CompoundTag> targets(){return rows.stream().filter(this::selected).toList();}
    private boolean footOnly(){return !selection.automatic() && types(true)==1 && link.mayOrder() && !handheld;}
    private void clearTools(){
        placeArgs=pendingRoster="";editIndex=0;right=false;movement.cancel();movement.follow=false;
    }
    private List<CompoundTag> rows=List.of();
    private String lastPick="";
    private int pickTick=-20,groupTick=-20,lastGroup;
    private boolean rejected;
    private String echoText="";
    private final Map<String,int[]> badges=new LinkedHashMap<>();
    private final WorldMapView view;
    private final BlockPos station;
    private RegionLink link;
    private int x,y,w,h,rail,rw,mode,tab,scroll,age,noticeUntil,confirm,revision;
    private int startX,startY;
    private boolean box,pan,extend,initialized;
    private boolean landing,handheld;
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
    private int rowHeight(){return h>=265 && tab==0?28:19;}

    public RadioCommandMap(WorldMapView view,BlockPos station) {
        this(view,station,null);
    }
    public RadioCommandMap(WorldMapView view,BlockPos station,Object world) {
        this(view,station,world,pitch->{});
    }
    public RadioCommandMap(WorldMapView view,BlockPos station,Object world,java.util.function.Consumer<Float> sound) {
        this.view=view; this.station=station;
        this.cue=sound;movement=new RadioMovement(view);lots=new RadioLots(view);
        roster=RadioRoster.in(world);
        selection=new RadioSelection(roster.groups);
    }
    public void layout(int x,int y,int w,int h,int rail,int rw) {
        this.x=x;this.y=y;this.w=w;this.h=h;this.rail=rail;this.rw=rw;
        box=pan=right=false;movement.layout(x,y,w,h);lots.layout(x,y,w,h);
    }
    public boolean enabled(){return link!=null;}
    public void toggle() {
        flushTap();RadioCopHandoff.close();clearTools();
        link=enabled()?null:new RegionLink(handheld?RegionRequest.CABIN:RegionRequest.RADIO,station);
        selection.clear();rows=List.of();lastPick="";lastGroup=0;badges.clear();waypoints.clear();inFlight=null;echo=null;initialized=box=pan=false;landing=false;
        mode=tab=scroll=noticeUntil=confirm=revision=0;planId=null;
    }
    private void removeDependent(String keys){
        String members=keys.split("[|]",2)[0];
        waypoints.removeIf(q->(q.action().startsWith("+") || q.action().equals("lineAdd"))
            && q.keys().split("[|]",2)[0].equals(members));
    }
    public void tick() {
        if(!enabled())return;
        age++;if(tap!=null && late())flushTap();link.tick();
        if(!link.ready()){tap=null;waypoints.clear();inFlight=null;rows=List.of();clearTools();return;}
        if(inFlight!=null && !link.busy() && !inFlight.action().equals(link.data.getString("op"))){
            String keys=inFlight.keys();
            removeDependent(keys);
            inFlight=null;rejected=true;note("未收到回执，请核对路线");
        }
        if(revision!=link.generation)sync();
        var active=targets();
        if(!handheld && !landing && !box && !pan && !switchHit(mx,my))lots.tick(link,age,mx,my);
        movement.tick(age,mx,my,!box && !pan && !right && !landing && !switchHit(mx,my),active,link,
            ground() && placeArgs.isEmpty() && badges.values().stream().noneMatch(p->Math.abs(mx-p[0])<11 && Math.abs(my-p[1])<11));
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
    private String label(CompoundTag u){
        return u.getBoolean("transport")?"CH-53":TYPES[Integer.numberOfTrailingZeros(u.getInt("type"))];
    }
    private int groupWidth(){return Math.min(40,(rail+rw-x-92)/9);}
    private int groupAt(double a,double b){
        int dx=(int)Math.floor(a-x-36);
        return b>=5 && b<y-3 && dx>=0 && dx<9*groupWidth()?1+dx/groupWidth():0;
    }
    private void header(GuiGraphics g,Font f){
        int width=groupWidth(),hot=groupAt(mx,my);
        g.drawString(f,"编组",x+3,10,MIL_PHOS,false);
        for(int n=1;n<=9;n++){
            int l=x+36+(n-1)*width,r=l+width-2;
            boolean on=selection.focus()==0 && selection.solo()==null && selection.matches(n);
            int size=selection.group(n).size();
            int color=hot==n?MIL_AMBER:on?MIL_PHOS:size>0?MIL_TEXT:MIL_MUTED;
            g.fill(l,5,r,y-3,hot==n?0x88604016:on?0xff153b24:0xf2101418);
            g.fill(l,y-4,r,y-3,color);
            String text=String.valueOf(n);
            if(size>0 && f.width(n+"·"+size)<=width-5)text=n+"·"+size;
            g.drawString(f,text,(l+r-f.width(text))/2,10,color,false);
        }
        int left=x+36+9*width+4;
        String status=hot>0?(selection.group(hot).isEmpty()?"Ctrl 存组":"连按定位"):
            (inFlight!=null || !waypoints.isEmpty()?"待回执 "+(waypoints.size()+(inFlight==null?0:1)):
            !link.ready()?"同步中":link.mayOrder()?"指挥":"只读");
        if(rail+rw-left>f.width(status)+84 && link.data.contains("iff"))
            g.drawString(f,"IFF "+link.data.getInt("iff"),left+4,10,MIL_TEXT,false);
        String out=f.plainSubstrByWidth(status,rail+rw-left-3);
        g.drawString(f,out,rail+rw-3-f.width(out),10,hot>0 || inFlight!=null?MIL_AMBER:MIL_TEXT,false);
    }
    private void centerSelection(){
        double l=Double.POSITIVE_INFINITY,r=-l,t=l,b=-l;
        for(var unit:rows)if(selected(unit)){
            double a=unit.getDouble("x"),z=unit.getDouble("z");
            l=Math.min(l,a);r=Math.max(r,a);t=Math.min(t,z);b=Math.max(b,z);
        }
        if(l>r){note("请先选中班组");return;}
        view.center((l+r)*.5,(t+b)*.5);
        double fit=Math.min((w-32)/Math.max(1,r-l),(h-64)/Math.max(1,b-t));
        view.pxPerBlock=Math.max(.008,Math.min(view.pxPerBlock,fit));
    }
    private void reveal(){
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
    private boolean inside(double a,double b){return a>=x && a<x+w && b>=y && b<y+h;}
    public boolean switchHit(double a,double b){return a>=x+4 && a<x+78 && b>=y+4 && b<y+21;}
    public void switchLabel(GuiGraphics g,Font f,int a,int b) {
        boolean hot=switchHit(a,b);
        g.fill(x+4,y+4,x+78,y+21,0xf2101418);
        g.fill(x+4,y+4,x+7,y+21,enabled()?MIL_AMBER:MIL_PHOS);
        if(hot)g.fill(x+7,y+4,x+78,y+21,0x88c87818);
        g.drawString(f,enabled()?"‹ 电台网":"区域指挥 ›",x+12,y+8,hot?MIL_AMBER:MIL_TEXT,false);
    }
    private int[] pixel(CompoundTag row) {
        return view.worldToScreen(row.getDouble("x"),row.getDouble("z"),x,y,w,h);
    }
    private byte symbol(int type) {
        return switch(type){case 1->FN_INF;case 2->FN_ARMOR;default->FN_AIR;};
    }
    private void badge(GuiGraphics g,Font f,CompoundTag u,int a,int b,boolean chosen,boolean hot) {
        if(chosen || hot)g.fill(a-10,b-10,a+11,b+11,chosen?0x6646b451:0x665d4616);
        RadioNatoSymbology.drawSymbol(g,f,a,b,AFF_FRIEND,symbol(u.getInt("type")),"",null,6);
        if(chosen || hot)g.renderOutline(a-10,b-10,21,21,hot?MIL_AMBER:MIL_PHOS);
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
            if(inside(p[0],p[1])) {
                RadioCopChrome.ring(g,p[0],p[1],i==0?11:8,1,MIL_AMBER);
                String symbol=route.getBoolean("house")?"驻":route.hasUUID("fastBatch")?">>":"◆";
                g.drawCenteredString(f,i==0?symbol:Integer.toString(i),p[0],p[1]-4,MIL_AMBER);
            }
            last=p;
        }
    }
    public void overlay(GuiGraphics g,Font f,int a,int b) {
        mx=a;my=b;badges.clear();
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
        if(!targets().isEmpty() && w>=252){
            int l=x+w-158,t=y+5;
            g.fill(l,t,l+153,t+15,0xe8101418);
            int i=0;
            for(String label:new String[]{"导航","规划","航迹"}){
                int col=i==0?MIL_FRIEND:i==1?MIL_AMBER:MIL_PHOS_DIM;
                int px=l+5+i++*49;
                for(int k=0;k<11;k++)if(i!=2 || k%4<2)g.fill(px+k,t+6,px+k+1,t+8,col);
                g.drawString(f,label,px+15,t+3,MIL_TEXT,false);
            }
        }
        if(echo!=null && age-orderTick<20 && !rejected) {
            int[] point=view.worldToScreen(echo.getX()+.5,echo.getZ()+.5,x,y,w,h);
            if(inside(point[0],point[1])){
                int color=inFlight!=null || !waypoints.isEmpty()?MIL_AMBER:MIL_PHOS;
                RadioCopChrome.ring(g,point[0],point[1],Math.max(7,20-(age-orderTick)),1,color);
                int tx=Math.max(x+3,Math.min(point[0]+12,x+w-f.width(echoText)-4)),ty=Math.max(y+3,point[1]-13);
                g.fill(tx-2,ty-2,tx+f.width(echoText)+2,ty+10,0xf2101418);
                g.drawString(f,echoText,tx,ty,color,false);
            }
        }
        String hover="";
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
            if(!inside(p[0],p[1]) || switchHit(p[0],p[1]) || p[1]>=y+h-19) {
                p=RadioSelection.position(Math.max(x+12,Math.min(x+w-12,raw[0])),
                    Math.max(y+34,Math.min(y+h-31,raw[1])),badges.values());
            }
            badges.put(key,p);
            if(p[0]!=raw[0] || p[1]!=raw[1])RadioCopChrome.line(g,raw[0],raw[1],p[0],p[1],MIL_FRIEND);
            boolean hot=Math.abs(p[0]-a)<=9 && Math.abs(p[1]-b)<=9;
            boolean selected=selected(u);
            if(preview && boxed(p,a,b) && selectable(u))projected.add(key);
            boolean marked=preview?projected.contains(key):selected;
            boolean overRow=tab==0 && a>=rail && a<rail+rw && i>=scroll && i<scroll+visible()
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
            if(marked && age-flash<7)RadioCopChrome.ring(g,p[0],p[1],12+age-flash,1,MIL_PHOS);
            if(marked || hot || overRow){
                String id=Integer.toString(roster.number(u));
                int tx=p[0]+10-f.width(id),ty=p[1]-11;
                g.fill(tx-1,ty,p[0]+11,ty+10,0xff101418);
                g.drawString(f,id,tx,ty+1,hot || overRow?MIL_AMBER:MIL_PHOS,false);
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
            if(hot)hover=roster.number(u)+"  "+description(u)+(u.getInt("eta")>0?" · 约 "+u.getInt("eta")+" 秒":"");
        }
        var active=targets();
        if(link.ready() && !landing && !box && !pan){
            boolean building=!handheld && !right && mode==0 && placeArgs.isEmpty() && !switchHit(a,b)
                && hover.isEmpty() && (active.isEmpty() || (types(true)&1)!=0) && lots.draw(g,f,a,b,ground());
            if(!building)movement.draw(g,f,a,b,link,active.isEmpty()?0:roster.number(active.get(0)));
        }
        if(box) {
            int l=Math.min(startX,a),t=Math.min(startY,b),right=Math.max(startX,a),bottom=Math.max(startY,b);
            g.fill(l,t,right,bottom,0x303cff6a);
            int count=projected.size();
            int color=count>8?MIL_AMBER:MIL_PHOS;
            g.renderOutline(l,t,right-l+1,bottom-t+1,color);
            if(preview){
                String text=count>8?"超过 8 组":count+" 组";
                int tx=Math.max(x+3,Math.min(x+w-f.width(text)-4,right+4)),ty=Math.max(y+2,t-13);
                g.fill(tx-2,ty-1,tx+f.width(text)+2,ty+10,0xf2101418);
                g.drawString(f,text,tx,ty,color,false);
            }
        } else if(!hover.isEmpty()) {
            String text=f.plainSubstrByWidth(hover,w-16);
            int tx=Math.max(x+4,Math.min(x+w-f.width(text)-6,a+14)),ty=Math.max(y+3,b-24);
            g.fill(tx-3,ty-2,tx+f.width(text)+4,ty+11,0xf2101418);
            g.drawString(f,text,tx,ty,MIL_TEXT,false);
        }
    }

    private int bottom(){return y+h-74;}
    private int visible(){return Math.max(1,(bottom()-y-54)/rowHeight());}
    private int total(){return switch(tab) {
        case 0,3 -> rows.size();
        case 1 -> hasRoute()?queue().size()+1:link.options().size();
        default -> link.active()?6:0;
    };}
    private void clamp(){scroll=Math.min(Math.max(0,scroll),Math.max(0,total()-visible()));}
    private void cell(GuiGraphics g,Font f,int top,int i,int n,String name,boolean selected,boolean available) {
        int l=rail+4+(rw-4)*i/n,r=rail+4+(rw-4)*(i+1)/n;
        boolean hot=available && mx>=l && mx<r && my>=top && my<top+17;
        g.fill(l,top,r-1,top+16,hot?0x88c87818:selected?0x80307042:0xff111d1a);
        g.fill(l,top+16,r-1,top+17,selected?MIL_PHOS:MIL_PHOS_DIM);
        String label=f.plainSubstrByWidth(name,r-l-4);
        g.drawString(f,label,(l+r-f.width(label))/2,top+4,
            !available?MIL_MUTED:hot?MIL_AMBER:selected?MIL_PHOS:MIL_TEXT,false);
    }
    private void line(GuiGraphics g,Font f,int offset,int top,String name,int color) {
        g.drawString(f,f.plainSubstrByWidth(name,rw-offset-4),rail+offset,top,color,false);
    }
    private static String description(CompoundTag u){
        String info=u.contains("mood")?u.getString("profile")+" · "+u.getString("mood")+"  ":"";
        return info+u.getString("state")+" "+u.getString("activity")+" "+u.getString("detail")+"  "+u.getString("name");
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
    private void drawMember(GuiGraphics g,Font f,CompoundTag u,int top,boolean hot) {
        boolean on=selected(u),enabled=selectable(u),large=rowHeight()>20;
        boolean linked=selection.contains(u.getString("key"));
        int left=rail+5,right=rail+rw-5,end=top+rowHeight()-1;
        int color=!enabled?MIL_MUTED:hot?MIL_AMBER:on?MIL_PHOS:MIL_TEXT;
        g.fill(left,top,right,end,hot?0xff493619:on?0xff113323:0xff101b19);
        g.fill(left+2,top,left+23,end,hot?0xff342b1d:on?0xff102819:0xff0b1317);
        if(on || hot){
            g.fill(right-6,top,right,top+1,color);
            g.fill(right-1,top,right,top+6,color);
        }
        if(linked)g.fill(left,top,left+2,end,on?MIL_PHOS:MIL_PHOS_DIM);
        badge(g,f,u,left+12,top+rowHeight()/2,false,false);
        var current=u.getCompound("route");
        String state=u.contains("detail") && !current.getBoolean("house")?u.getString("detail"):u.getString("state");
        if(current.hasUUID("fastBatch") && u.getBoolean("active"))state="快移 · "+state;
        String id=roster.number(u)+" "+label(u)+" ×"+u.getInt("count");
        String mood=u.getString("mood");
        int level=mood.equals("被压制")?3:mood.equals("慌张")?2:mood.equals("冷静")?1:0;
        int moodColor=level>1?MIL_AMBER:MIL_PHOS;
        if(level>0){
            for(int i=0;i<level;i++)g.fill(left+20,top+3+i*4,left+22,top+6+i*4,moodColor);
            if(u.contains("activity") && !current.getBoolean("house"))state=u.getString("activity");
        }
        int tx=left+24,ty=top+(large?3:5);
        if(large){
            String owner=f.plainSubstrByWidth(u.getString("owner"),(right-tx-6)/3);
            int sx=right-6-f.width(owner);
            String withProfile=id+" · "+u.getString("profile");
            if(level>0 && f.width(withProfile)<=sx-tx-3)id=withProfile;
            g.fill(sx-2,ty-1,right-4,ty+9,0x66101418);
            g.drawString(f,f.plainSubstrByWidth(id,sx-tx-3),tx,ty,color,false);
            g.drawString(f,owner,sx,ty,MIL_TEXT,false);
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
        g.drawString(f,status,sx,ty,!enabled?MIL_MUTED:u.contains("detail")?MIL_AMBER:u.getBoolean("active")?MIL_PHOS:MIL_TEXT,false);
    }
    public void draw(GuiGraphics g,Font f,int a,int b) {
        mx=a;my=b;
        header(g,f);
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
        RadioNatoMenu.frame(g,f,rail,y,rw,h,title);
        if(count>0){
            int n=Math.min(8,count),dx=rw<166?3:5;
            for(int k=0;k<8;k++){
                int px=rail+rw-6-dx*(8-k);
                g.fill(px,y+21,px+dx-1,y+25,k<n?MIL_PHOS:MIL_PHOS_DIM);
            }
        }
        String summary=blocked>0?"不可用 "+blocked+" 组，请重选":count==0?link.status():count>1?
            "执行 "+active+"   待命 "+(count-active):hasRoute()?"执行中   后续 "+queue().size():"右键移动   F 定位";
        String mix=count>1?moods():"";
        if(!mix.isEmpty() && blocked==0)summary=mix;
        int cap=rw-(count>0?(rw<166?39:59):12);
        if(f.width(summary)>cap && !mix.isEmpty() && blocked==0)summary=mix.replace(" ","");
        line(g,f,8,y+18,f.plainSubstrByWidth(link.ready()?summary:link.status(),cap),link.ready() && blocked==0?MIL_TEXT:MIL_AMBER);
        cell(g,f,y+32,0,4,"班组",tab==0,true);
        cell(g,f,y+32,1,4,hasRoute()?"路线":"同队",tab==1,true);
        cell(g,f,y+32,2,4,"调度",tab==2,true);
        cell(g,f,y+32,3,4,"编制",tab==3,!handheld);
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
                drawMember(g,f,u,top,hot);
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
        if(tab==0 && count>0 && bottom()-(y+52+rows.size()*rowHeight())>=46){
            int top=bottom()-44;
            g.fill(rail+6,top,rail+rw-4,top+1,MIL_PHOS_DIM);
            StringJoiner ids=new StringJoiner("  ");
            for(var u:rows)if(selected(u))ids.add(Integer.toString(roster.number(u)));
            line(g,f,9,top+5,"接令  "+ids,MIL_PHOS);
            if(count==1){
                for(var u:rows)if(selected(u)){
                    line(g,f,9,top+18,u.contains("mood")?description(u):"位置  "+u.getInt("x")+", "+u.getInt("z"),MIL_TEXT);
                    CompoundTag target=u.getCompound("route");
                    line(g,f,9,top+30,target.contains("x")?"目标  "+target.getInt("x")+", "+target.getInt("z"):u.getString("state"),MIL_AMBER);
                }
            }else{
                boolean mixed=(types(true)&3)==3;
                line(g,f,9,top+18,mixed?"双击右键  ·  车辆优先走公路":"Tab 轮选   Shift 加选",MIL_TEXT);
                line(g,f,9,top+30,mixed?"步兵自动搭乘，满员后步行":"双击兵牌选中视野内同类",mixed?MIL_AMBER:MIL_TEXT);
            }
        }
        if(total()>visible()) {
            int length=visible()*rowHeight();
            g.fill(rail+rw-3,y+52+length*scroll/total(),rail+rw,y+52+length*(scroll+visible())/total(),MIL_AMBER);
        }

        if((tab==0 || tab==3) && a>=rail && a<rail+rw && b>=y+52 && b<y+52+visible()*rowHeight()){
            int index=scroll+(b-y-52)/rowHeight();
            if(index<rows.size() && rows.get(index).contains("mood")){
                String text=f.plainSubstrByWidth(description(rows.get(index)),w-12);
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
            boolean unload=lift(true)!=null || selection.automatic() && !handheld;
            if(unload)cell(g,f,bottom()+38,0,board?2:1,lift(true)!=null?"U 降落 / 卸载":"呼叫 CH-53",landing,true);
            if(board)cell(g,f,bottom()+38,unload?1:0,unload?2:1,"登机",false,link.mayOrder());
            if(!unload && !board){
                cell(g,f,bottom()+38,0,2,"I 选步兵",false,true);
                cell(g,f,bottom()+38,1,2,"F 定位",false,count>0);
            }
            line(g,f,7,bottom()+59,age<noticeUntil?notice:landing?"点选降落位置":tab==0?"单击选组 · 右击定位":tab==1?"左击定位或加入":"滚轮浏览 · 点击切换",MIL_AMBER);
        }
        g.fill(x,y+h-19,x+w,y+h,0xe8101418);
        String hint=landing?"左键指定降落点  ·  Esc 取消"+(lift(false)==null?"  ·  新机 "+AirSupportCatalog.COST+" 券":""):
            link.mayOrder()?"框选  ·  右键"+(mode==0?"移动":RegionLink.PRESETS[mode])+"  ·  Shift 追加  ·  双击选同类  ·  中键平移":"区域指挥  /  "+link.status();
        if(!landing && link.mayOrder() && f.width(hint)>w-10)
            hint="右键"+(mode==0?"移动":RegionLink.PRESETS[mode])+"   Shift 追加";
        if(!placeArgs.isEmpty())hint="左键指定新位置   Esc 取消";
        else if(movement.follow)hint="跟随中   G 解除跟随";
        else if(ground())hint="右键移动  双击快移"+((types(true)&1)!=0?"  点楼进驻":"  公路优先")+(footOnly()?"  右拖队形":"")+(w>300?"  Shift 追加":"");
        if(ground() && f.width(hint)>w-10 && !movement.follow && placeArgs.isEmpty())
            hint=(types(true)&1)!=0?"右键移动  双击快移  点楼进驻":"右键移动  双击快移";
        g.drawString(f,f.plainSubstrByWidth(hint,w-10),x+5,y+h-14,MIL_TEXT,false);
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
            line(g,f,8,bottom()+22,"拆一班 · 合班上限 5 人",MIL_TEXT);
            line(g,f,8,bottom()+38,"均分保留班数，重排成员",MIL_TEXT);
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
    private void toolClick(int col,double a,double b){
        if(tab==3){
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
            if(a<rail+rw/2)view.center(row.getDouble("x"),row.getDouble("z"));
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
        echoText=action.endsWith("fast")?"快速移动":action.endsWith("enter")?"进驻建筑":action.startsWith("line")?"队形":action.equals("place")?"改点":action.endsWith("board")?"登机":action.endsWith("unload")?"降落":
            (append?"追加 ":"")+(mode==0?"移动":RegionLink.PRESETS[mode]);
    }
    private void issue(double a,double b,boolean append) {
        Vec3 at=view.screenToWorld(a,b,x,y,w,h);
        if(at==null)return;
        CompoundTag ch=lift(false);
        if(ch!=null && (types(true)&1)!=0){
            int[] icon=badges.get(ch.getString("key"));
            if(icon!=null && Math.abs(icon[0]-a)<=10 && Math.abs(icon[1]-b)<=10){
                submit("board",BlockPos.containing(ch.getDouble("x"),0,ch.getDouble("z")),recipients(true),append);
                return;
            }
        }
        String keys=recipients(false);
        if(keys!=null && ground())groundClick(BlockPos.containing(at),keys,append,a,b);
        else submit(RegionLink.ORDERS[mode],BlockPos.containing(at),keys,append);
        mode=0;
    }
    private void pickType(int type,boolean add){
        List<String> keys=new ArrayList<>();
        for(var u:rows)if(u.getInt("type")==type && selectable(u) && badges.containsKey(u.getString("key")))
            keys.add(u.getString("key"));
        if(keys.isEmpty()){note("视野内没有可选单位");return;}
        pick(keys,add,false);reveal();
    }
    private void pick(List<String> keys,boolean add,boolean toggle) {
        confirm=0;clearTools();cue.accept(.93f);flash=age;
        if(!selection.pick(keys,add,toggle))note("每次最多 8 组");
        else if(selection.size()==0)selection.restore(List.of(),true);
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
        if(button==0 && b>=bottom() && b<bottom()+17 && link.mayOrder()) {
            landing=false;mode=Math.min(3,Math.max(0,(int)((a-rail-4)*4/(rw-4))));return;
        }
        if(button==0 && b>=bottom()+38 && b<bottom()+55){
            boolean both=lift(true)!=null;
            if(!both && !(selection.automatic() && !handheld) && ((types(true)&1)==0 || lift(false)==null)){
                if(a<rail+4+(rw-4)/2)pickType(1,Screen.hasShiftDown());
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
                selection.clear();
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
            if(button==1){movement.follow=false;view.center(u.getDouble("x"),u.getDouble("z"));}
            else if(selectable(u))pick(List.of(u.getString("key")),Screen.hasShiftDown(),true);
            else note("独立指令或类别未启用");
        } else if(tab==1) {
            if(!hasRoute()){if(button==0)link.join(link.options().getCompound(i));return;}
            editIndex=i;placeArgs="";movement.follow=false;
            CompoundTag p=i==0?route():queue().getCompound(i-1);
            view.center(p.getInt("x"),p.getInt("z"));
        } else if(link.leader() && button==0)link.send(i==5?"priority":"type",null,""+(1<<i));
    }
    public boolean press(double a,double b,int button) {
        if(button!=1 || a>=rail || b<y)flushTap();
        if(b<y){
            int n=groupAt(a,b);
            if(n!=0 && button==0)shortcut(n);
            return true;
        }
        if(a>=rail && b>=y){if(a<rail+rw && b<y+h && button<=1)sideClick(a,b,button);return true;}
        if(!inside(a,b))return b>=y;
        if(button==2){pan=true;right=false;movement.cancel();movement.follow=false;return true;}
        if(b>=y+h-19)return true;
        if(!placeArgs.isEmpty()){
            var point=view.screenToWorld(a,b,x,y,w,h);
            if(button==0 && point!=null)submit("place",BlockPos.containing(point),placeArgs,false);
            placeArgs="";return true;
        }
        if(landing && button==0){requestShuttle(a,b);return true;}
        if(button==1 && landing){landing=false;return true;}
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
                MapOrder line=movement.finish(a,b,mode);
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
        lastPick=extend?"":key;pickTick=age;
        pick(keys,extend,tap);
        if(!keys.isEmpty())reveal();
        return true;
    }
    public boolean scroll(double a,double b,double delta) {
        if(a<rail || b<y)return false;
        scroll-=Math.signum(delta);clamp();return true;
    }
    public boolean key(int key) {
        if(key!=340 && key!=344)flushTap();
        if(key==256){
            if(!placeArgs.isEmpty() || right || age<rosterUntil && !pendingRoster.isEmpty()){
                clearTools();noticeUntil=0;return true;
            }
            if(landing || box || mode!=0 || confirm>age){landing=box=false;mode=confirm=0;}
            else toggle();
            return true;
        }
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
        if(key==85){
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
