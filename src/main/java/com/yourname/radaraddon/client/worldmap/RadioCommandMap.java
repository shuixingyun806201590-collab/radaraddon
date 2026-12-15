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
    private final RadioSelection selection=new RadioSelection();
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
    private static final int ROW=19;

    public RadioCommandMap(WorldMapView view,BlockPos station) {
        this.view=view; this.station=station;
    }
    public void layout(int x,int y,int w,int h,int rail,int rw) {
        this.x=x;this.y=y;this.w=w;this.h=h;this.rail=rail;this.rw=rw;
        box=pan=false;
    }
    public boolean enabled(){return link!=null;}
    public void toggle() {
        RadioCopHandoff.close();
        link=enabled()?null:new RegionLink(handheld?RegionRequest.CABIN:RegionRequest.RADIO,station);
        selection.clear();badges.clear();waypoints.clear();inFlight=null;echo=null;initialized=box=pan=false;landing=false;
        mode=tab=scroll=noticeUntil=confirm=revision=0;planId=null;
    }
    public void tick() {
        if(!enabled())return;
        age++;link.tick();
        if(!link.ready()){waypoints.clear();return;}
        if(revision!=link.generation)sync();
        if(!waypoints.isEmpty() && !link.busy() && age>=waitUntil) {
            MapOrder next=waypoints.peekFirst();
            if(link.send(next.action(),next.point(),next.keys())){
                inFlight=waypoints.removeFirst();waitUntil=age+2;
            }
        }
    }
    private void sync() {
        revision=link.generation;
        UUID id=link.active()?link.plan.getUUID("id"):RegionRequest.NEW;
        if(initialized && link.active() && !id.equals(planId) && !RegionRequest.NEW.equals(planId))waypoints.clear();
        if(!initialized) {
            List<String> keys=new ArrayList<>();
            for(int i=0;i<link.members().size();i++) {
                CompoundTag u=link.members().getCompound(i);
                if(u.getBoolean("chosen"))keys.add(u.getString("key"));
            }
            selection.restore(keys,link.data.getBoolean("manual"));
            initialized=true;
        }
        planId=id;
        String reply=link.data.getString("reply");
        if(!reply.isEmpty())note(reply);
        if(inFlight!=null && inFlight.action().equals(link.data.getString("op"))){
            if(!link.data.getBoolean("accepted")){
                String keys=inFlight.keys();
                waypoints.removeIf(q->q.action().startsWith("+") && q.keys().equals(keys));
            }
            inFlight=null;
        }
    }

    private void note(String text){notice=text;noticeUntil=age+48;}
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
        for(var tag:link.members()){
            CompoundTag u=(CompoundTag)tag;
            if(focused?selected(u):selection.contains(u.getString("key")))mask|=u.getInt("type");
        }
        return mask;
    }
    private CompoundTag lift(boolean requireSelected){
        for(var tag:link.members()){
            CompoundTag u=(CompoundTag)tag;
            if(u.getBoolean("lift") && (!requireSelected || selected(u)))return u;
        }
        return null;
    }
    private CompoundTag route(){
        for(var tag:link.members()){
            CompoundTag u=(CompoundTag)tag;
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
                g.drawCenteredString(f,i==0?"◆":Integer.toString(i),p[0],p[1]-4,MIL_AMBER);
            }
            last=p;
        }
    }
    public void overlay(GuiGraphics g,Font f,int a,int b) {
        mx=a;my=b;badges.clear();
        if(link.ready()){
            if(selection.automatic())route(g,f,route());
            for(var tag:link.members()){
                CompoundTag row=(CompoundTag)tag;
                if(selected(row))route(g,f,row.getCompound("route"));
                if(row.contains("stop")){
                    int[] dest=pixel(row.getCompound("stop"));
                    if(inside(dest[0],dest[1])){
                        RadioCopChrome.ring(g,dest[0],dest[1],7,1,MIL_PHOS);
                        g.drawString(f,"实际落点",dest[0]+9,dest[1]-4,MIL_PHOS,true);
                    }
                }
            }
        }
        if(echo!=null && age-orderTick<12) {
            int[] point=view.worldToScreen(echo.getX()+.5,echo.getZ()+.5,x,y,w,h);
            if(inside(point[0],point[1]))RadioCopChrome.ring(g,point[0],point[1],24-(age-orderTick),1,MIL_PHOS);
        }
        String hover="";
        ListTag rows=link.members();
        for(int i=0;i<rows.size();i++) {
            CompoundTag u=rows.getCompound(i);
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
            badge(g,f,u,p[0],p[1],selected,hot);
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
            if(hot)hover=u.getString("name")+"  "+u.getString("state")+(u.getInt("eta")>0?" · 约 "+u.getInt("eta")+" 秒":"");
        }
        if(box) {
            int l=Math.min(startX,a),t=Math.min(startY,b),right=Math.max(startX,a),bottom=Math.max(startY,b);
            g.fill(l,t,right,bottom,0x303cff6a);
            g.renderOutline(l,t,right-l+1,bottom-t+1,MIL_PHOS);
        } else if(!hover.isEmpty()) {
            String text=f.plainSubstrByWidth(hover,w-16);
            int tx=Math.max(x+4,Math.min(x+w-f.width(text)-6,a+14)),ty=Math.max(y+3,b-24);
            g.fill(tx-3,ty-2,tx+f.width(text)+4,ty+11,0xf2101418);
            g.drawString(f,text,tx,ty,MIL_TEXT,false);
        }
    }

    private int bottom(){return y+h-74;}
    private int visible(){return Math.max(1,(bottom()-y-54)/ROW);}
    private int total(){return switch(tab) {
        case 0 -> link.members().size();
        case 1 -> hasRoute()?queue().size()+1:link.options().size();
        default -> link.active()?6:0;
    };}
    private void clamp(){scroll=Math.min(Math.max(0,scroll),Math.max(0,total()-visible()));}
    private void cell(GuiGraphics g,Font f,int top,int i,int n,String name,boolean selected,boolean available) {
        int l=rail+4+(rw-4)*i/n,r=rail+4+(rw-4)*(i+1)/n;
        boolean hot=available && mx>=l && mx<r && my>=top && my<top+17;
        if(hot || selected)g.fill(l,top,r-1,top+16,hot?0x88c87818:0x80307042);
        g.fill(l,top+16,r-1,top+17,selected?MIL_PHOS:MIL_PHOS_DIM);
        String label=f.plainSubstrByWidth(name,r-l-4);
        g.drawString(f,label,(l+r-f.width(label))/2,top+4,
            !available?MIL_MUTED:hot?MIL_AMBER:selected?MIL_PHOS:MIL_TEXT,false);
    }
    private void line(GuiGraphics g,Font f,int offset,int top,String name,int color) {
        g.drawString(f,f.plainSubstrByWidth(name,rw-offset-4),rail+offset,top,color,false);
    }
    public void draw(GuiGraphics g,Font f,int a,int b) {
        mx=a;my=b;
        RadioNatoMenu.frame(g,f,rail,y,rw,h,"区域指挥  /  "+(selection.automatic()?"自动":"选中 "+selection.size()+" 组"));
        String focus=selection.focus()==0?"全部":TYPES[Integer.numberOfTrailingZeros(selection.focus())];
        line(g,f,8,y+18,!link.ready() || selection.automatic()?link.status():focus+"  ·  "+(hasRoute()?"后续 "+queue().size():"待命"),link.ready()?MIL_TEXT:MIL_AMBER);
        cell(g,f,y+32,0,3,"编组",tab==0,true);
        cell(g,f,y+32,1,3,hasRoute()?"路线 "+queue().size():"同队",tab==1,true);
        cell(g,f,y+32,2,3,"调度",tab==2,true);
        clamp();
        if(total()==0)line(g,f,8,y+60,tab==0?"暂无可用成员":tab==1?"暂无同队任务":"下令后可调度",MIL_MUTED);
        for(int i=0;i<visible() && i+scroll<total();i++) {
            int index=i+scroll,top=y+52+i*ROW;
            boolean hot=a>=rail && a<rail+rw && b>=top && b<top+ROW;
            if(hot)g.fill(rail+3,top,rail+rw,top+ROW,0x88c87818);
            int color=hot?MIL_AMBER:MIL_TEXT;
            if(tab==0) {
                CompoundTag u=link.members().getCompound(index);
                String k=u.getString("key");
                if(k.isEmpty()){line(g,f,8,top+5,u.getString("name")+" · "+u.getString("state"),MIL_MUTED);continue;}
                boolean sel=selected(u);
                if(sel)g.fill(rail+4,top,rail+rw,top+ROW,0x443cff6a);
                badge(g,f,u,rail+16,top+9,false,false);
                String type=u.getBoolean("transport")?"CH-53":TYPES[Integer.numberOfTrailingZeros(u.getInt("type"))];
                String label=(index+1)+" "+type+" ×"+u.getInt("count");
                if(rw>=188)label+="  "+u.getString("owner");
                String state=f.plainSubstrByWidth(u.getString("state"),rw/3);
                int end=rail+rw-6-f.width(state);
                g.drawString(f,f.plainSubstrByWidth(label,end-rail-31),rail+28,top+5,
                    !u.getBoolean("available")?MIL_MUTED:sel?MIL_PHOS:color,false);
                g.drawString(f,state,end,top+5,u.getBoolean("active")?MIL_PHOS:MIL_TEXT,false);
            } else if(tab==1) {
                CompoundTag p=hasRoute()?(index==0?route():queue().getCompound(index-1)):link.options().getCompound(index);
                String head=hasRoute()?(index==0?"当前":Integer.toString(index)):"加入 "+p.getString("name");
                line(g,f,9,top+5,head+"   "+p.getInt("x")+", "+p.getInt("z"),color);
            } else {
                int priority=link.plan.getInt("priority");
                String label=index==5?"优先级    "+PRIORITY[priority]:
                    ((link.plan.getInt("mask")&(1<<index))!=0?"[+]  ":"[–]  ")+TYPES[index];
                line(g,f,10,top+5,label,link.leader()?color:MIL_MUTED);
            }
        }
        if(total()>visible()) {
            int length=visible()*ROW;
            g.fill(rail+rw-3,y+52+length*scroll/total(),rail+rw,y+52+length*(scroll+visible())/total(),MIL_AMBER);
        }

        for(int i=0;i<4;i++)cell(g,f,bottom(),i,4,i==0?"移动":RegionLink.PRESETS[i],!landing && mode==i,link.mayOrder());
        cell(g,f,bottom()+19,0,3,"自动",selection.automatic(),link.mayOrder());
        cell(g,f,bottom()+19,1,3,"撤尾",false,link.mayOrder()&&!queue().isEmpty());
        cell(g,f,bottom()+19,2,3,link.mayOrder()?(age<confirm?"确认":"取消"):"退出",false,link.active() || hasRoute());
        boolean board=(types(true)&1)!=0 && lift(false)!=null;
        boolean unload=lift(true)!=null || selection.automatic() && !handheld;
        if(unload)cell(g,f,bottom()+38,0,board?2:1,lift(true)!=null?"U 降落 / 卸载":"呼叫 CH-53",landing,true);
        if(board)cell(g,f,bottom()+38,unload?1:0,unload?2:1,"登机",false,link.mayOrder());
        if(!unload && !board)line(g,f,7,bottom()+42,"Tab 切换兵种",MIL_MUTED);
        line(g,f,7,bottom()+59,age<noticeUntil?notice:landing?"点选降落位置":tab==0?"单击选组 · 右击定位":tab==1?"左击定位或加入":"滚轮浏览 · 点击切换",MIL_AMBER);
        g.fill(x,y+h-19,x+w,y+h,0xe8101418);
        String hint=landing?"左键指定降落点  ·  Esc 取消"+(lift(false)==null?"  ·  新机 "+AirSupportCatalog.COST+" 券":""):
            link.mayOrder()?"左键框选  ·  右键"+(mode==0?"移动":RegionLink.PRESETS[mode])+"  ·  Shift 追加  ·  Tab 切换  ·  中键平移":"区域指挥  /  "+link.status();
        g.drawString(f,f.plainSubstrByWidth(hint,w-10),x+5,y+h-14,MIL_TEXT,false);
    }

    private boolean selectable(CompoundTag u) {
        return !u.getString("key").isEmpty() && u.getBoolean("available") &&
            (!link.active() || (link.plan.getInt("mask")&u.getInt("type"))!=0);
    }
    private String recipients(boolean transport){
        if(selection.automatic())return transport?null:"*";
        Set<String> available=new HashSet<>();
        List<String> keys=new ArrayList<>();
        for(var tag:link.members()){
            CompoundTag u=(CompoundTag)tag;
            if(!selectable(u))continue;
            String key=u.getString("key");
            available.add(key);
            if(selected(u) && (!transport || u.getInt("type")==1))keys.add(key);
        }
        if(keys.isEmpty() && !transport)return null;
        if(selection.focus()==0 && !transport && selection.encode(available)==null)return null;
        if(transport && (types(true)&1)!=0 && keys.isEmpty())return null;
        if(transport){
            CompoundTag ch=lift(false);
            if(ch==null || !selectable(ch))return null;
            keys.add(ch.getString("key"));
        }
        return String.join(",",keys);
    }
    private void submit(String action,BlockPos point,String keys,boolean append){
        if(!link.mayOrder() || !initialized){note(link.ready()?"仅发起人可下令":link.status());return;}
        if(keys==null){note("编组变化，请重新选择");return;}
        if(waypoints.size()>=12){note("等待指令回执");return;}
        if(append && keys.equals("*")){
            if(!action.equals("advance")){note("请先选中单位");return;}
            action="enqueue";keys="";
        }else if(append)action="+"+action;
        MapOrder click=new MapOrder(action,point,keys);
        if(waypoints.isEmpty() && !link.busy() && age>=waitUntil && link.send(action,point,keys)){
            inFlight=click;waitUntil=age+2;
        }else waypoints.addLast(click);
        echo=point;orderTick=age;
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
        submit(RegionLink.ORDERS[mode],BlockPos.containing(at),recipients(false),append);
        mode=0;
    }
    private void pick(List<String> keys,boolean add,boolean toggle) {
        confirm=0;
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
        if(rel>=32 && rel<49){tab=col;scroll=0;return;}
        if(button==0 && b>=bottom() && b<bottom()+17 && link.mayOrder()) {
            landing=false;mode=Math.min(3,Math.max(0,(int)((a-rail-4)*4/(rw-4))));return;
        }
        if(button==0 && b>=bottom()+38 && b<bottom()+55){
            boolean both=lift(true)!=null;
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
                landing=false;mode=0;
            } else if(col==1 && link.mayOrder() && !queue().isEmpty())
                submit("pop",null,selection.automatic()?"":recipients(false),false);
            else if(col==2 && (link.active() || hasRoute())) {
                if(!link.mayOrder())link.send("leave",null,"");
                else if(age<confirm){waypoints.clear();submit("cancel",null,selection.automatic()?"":recipients(false),false);confirm=0;}
                else {confirm=age+50;note("再点一次取消任务");}
            }
            return;
        }
        if(rel<52 || rel>=52+visible()*ROW)return;
        int i=scroll+(rel-52)/ROW;
        if(i>=total())return;
        if(tab==0) {
            CompoundTag u=link.members().getCompound(i);
            if(u.getString("key").isEmpty())return;
            if(button==1)view.center(u.getDouble("x"),u.getDouble("z"));
            else if(selectable(u))pick(List.of(u.getString("key")),Screen.hasShiftDown(),true);
            else note("独立指令或类别未启用");
        } else if(tab==1) {
            if(!hasRoute()){if(button==0)link.join(link.options().getCompound(i));return;}
            CompoundTag p=i==0?route():queue().getCompound(i-1);
            view.center(p.getInt("x"),p.getInt("z"));
        } else if(link.leader() && button==0)link.send(i==5?"priority":"type",null,""+(1<<i));
    }
    public boolean press(double a,double b,int button) {
        if(a>=rail && b>=y){if(a<rail+rw && b<y+h && button<=1)sideClick(a,b,button);return true;}
        if(!inside(a,b))return b>=y;
        if(button==2){pan=true;return true;}
        if(b>=y+h-19)return true;
        if(landing && button==0){requestShuttle(a,b);return true;}
        if(button==1)landing=false;
        if(button==1)issue(a,b,Screen.hasShiftDown());
        else if(button==0) {
            startX=(int)a;startY=(int)b;extend=Screen.hasShiftDown();box=true;
        }
        return true;
    }
    public boolean drag(double dx,double dy) {
        if(pan)view.panPixels(dx,dy);
        return box || pan;
    }
    public boolean release(double a,double b,int button) {
        if(button==2 && pan){pan=false;return true;}
        if(!box || button!=0)return false;
        box=false;
        boolean tap=Math.hypot(startX-a,startY-b)<4;
        List<String> keys=new ArrayList<>();
        for(var entry:badges.entrySet()) {
            int[] p=entry.getValue();
            if(tap?Math.abs(p[0]-a)<=9 && Math.abs(p[1]-b)<=9:
                p[0]>=Math.min(a,startX) && p[0]<=Math.max(a,startX) && p[1]>=Math.min(b,startY) && p[1]<=Math.max(b,startY)) {
                keys.add(entry.getKey());if(tap)break;
            }
        }
        if(!keys.isEmpty()) {
            ListTag rows=link.members();
            for(int i=0;i<rows.size();i++)if(!selectable(rows.getCompound(i)))keys.remove(rows.getCompound(i).getString("key"));
            if(keys.isEmpty()){note("成员不可用");return true;}
        }
        pick(keys,extend,tap);return true;
    }
    public boolean scroll(double a,double b,double delta) {
        if(a<rail || b<y)return false;
        scroll-=Math.signum(delta);clamp();return true;
    }
    public boolean key(int key) {
        if(key==256){if(landing)landing=false;else toggle();return true;}
        if(key==258){
            selection.cycle(types(false));confirm=0;landing=false;mode=0;tab=scroll=0;
            return true;
        }
        if(key==85){
            if(lift(true)!=null){landing=true;box=false;noticeUntil=0;}
            else note("请先选中 CH-53");
            return true;
        }
        if(key>=49 && key<=57) {
            landing=false;mode=0;confirm=0;
            boolean save=Screen.hasControlDown();
            note(selection.shortcut(key-48,save)?(save?"保存编组 ":"选中编组 ")+(key-48):"编组为空");
            return true;
        }
        return false;
    }
}
