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
    private int transfer; // 0 normal, 1 passenger shuttle, 2 land existing helicopter
    private final Deque<BlockPos> waypoints=new ArrayDeque<>();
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
        link=enabled()?null:new RegionLink(RegionRequest.RADIO,station);
        selection.clear();badges.clear();waypoints.clear();echo=null;initialized=box=pan=false;transfer=0;
        mode=tab=scroll=noticeUntil=confirm=revision=0;planId=null;
    }
    public void tick() {
        if(!enabled())return;
        age++;link.tick();
        if(!link.ready()){waypoints.clear();return;}
        if(revision!=link.generation)sync();
        if(!waypoints.isEmpty() && !link.busy() && age>=waitUntil) {
            if(!link.leader() || link.plan.getInt("order")!=0) {
                waypoints.clear();note("任务已变化，停止追加");
            } else if(link.send("enqueue",waypoints.getFirst(),"")) {
                waypoints.removeFirst();waitUntil=age+2;
            }
        }
    }
    private void sync() {
        revision=link.generation;
        UUID id=link.active()?link.plan.getUUID("id"):RegionRequest.NEW;
        if(initialized && !id.equals(planId) && !RegionRequest.NEW.equals(planId))waypoints.clear();
        if(!initialized || !id.equals(planId)) {
            List<String> keys=new ArrayList<>();
            for(int i=0;i<link.members().size();i++) {
                CompoundTag u=link.members().getCompound(i);
                if(u.getBoolean("chosen"))keys.add(u.getString("key"));
            }
            selection.restore(keys,link.data.getBoolean("manual"));
            initialized=true;planId=id;
        }
        String reply=link.data.getString("reply");
        if(!reply.isEmpty()) {
            note(reply);
            if(!link.data.getBoolean("accepted"))waypoints.clear();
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
    private void route(GuiGraphics g,Font f) {
        if(!link.active())return;
        int[] last=null;
        ListTag queue=link.queue();
        for(int i=0;i<=queue.size();i++) {
            int[] p=pixel(i==0?link.plan:queue.getCompound(i-1));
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
        if(link.ready())route(g,f);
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
            boolean selected=selection.contains(key);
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
        case 1 -> link.active()?link.queue().size()+1:link.options().size();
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
        line(g,f,8,y+18,link.status(),link.ready()?MIL_TEXT:MIL_AMBER);
        cell(g,f,y+32,0,3,"编组",tab==0,true);
        cell(g,f,y+32,1,3,link.active()?"路线 "+link.queue().size():"同队",tab==1,true);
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
                boolean sel=selection.contains(k);
                if(sel)g.fill(rail+4,top,rail+rw,top+ROW,0x443cff6a);
                badge(g,f,u,rail+16,top+9,false,false);
                String type=TYPES[Integer.numberOfTrailingZeros(u.getInt("type"))];
                String label=(index+1)+" "+type+" ×"+u.getInt("count");
                if(rw>=188)label+="  "+u.getString("owner");
                String state=f.plainSubstrByWidth(u.getString("state"),rw/3);
                int end=rail+rw-6-f.width(state);
                g.drawString(f,f.plainSubstrByWidth(label,end-rail-31),rail+28,top+5,
                    !u.getBoolean("available")?MIL_MUTED:sel?MIL_PHOS:color,false);
                g.drawString(f,state,end,top+5,u.getBoolean("active")?MIL_PHOS:MIL_TEXT,false);
            } else if(tab==1) {
                CompoundTag p=link.active()?(index==0?link.plan:link.queue().getCompound(index-1)):link.options().getCompound(index);
                String head=link.active()?(index==0?"当前":Integer.toString(index)):"加入 "+p.getString("name");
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

        for(int i=0;i<4;i++)cell(g,f,bottom(),i,4,RegionLink.PRESETS[i],transfer==0 && mode==i,link.mayOrder());
        cell(g,f,bottom()+19,0,3,"自动",selection.automatic(),link.mayOrder());
        cell(g,f,bottom()+19,1,3,"撤尾",false,link.leader()&&!link.queue().isEmpty());
        cell(g,f,bottom()+19,2,3,link.leader()?(age<confirm?"确认":"取消"):"退出",false,link.active());
        cell(g,f,bottom()+38,0,2,"CH-53 接送",transfer==1,link.ready());
        cell(g,f,bottom()+38,1,2,"指定降落",transfer==2,link.ready());
        line(g,f,7,bottom()+59,age<noticeUntil?notice:transfer==1?"点目的地 · 新机 "+AirSupportCatalog.COST+" 券":transfer==2?"点地图让现有运输机降落":tab==0?"单击选组 · 右击定位":tab==1?"左击定位或加入":"滚轮浏览 · 点击切换",MIL_AMBER);
        g.fill(x,y+h-19,x+w,y+h,0xe8101418);
        String hint=transfer==2?"点击降落点  ·  Esc 取消":transfer==1?"点地图指定目的地  ·  自己和最多 5 名步兵  ·  已有运输机免费改点  ·  Esc 取消":link.mayOrder()?"左键框选  ·  右键"+RegionLink.PRESETS[mode]+"  ·  Shift 追加  ·  中键平移":"区域指挥  /  "+link.status();
        g.drawString(f,f.plainSubstrByWidth(hint,w-10),x+5,y+h-14,MIL_TEXT,false);
    }

    private boolean selectable(CompoundTag u) {
        return !u.getString("key").isEmpty() && u.getBoolean("available") &&
            (!link.active() || (link.plan.getInt("mask")&u.getInt("type"))!=0);
    }
    private void issue(double a,double b,boolean append) {
        if(!link.mayOrder() || !initialized){note(link.ready()?"仅发起人可下令":link.status());return;}
        Vec3 at=view.screenToWorld(a,b,x,y,w,h);
        if(at==null)return;
        Set<String> available=new HashSet<>();
        ListTag rows=link.members();
        for(int i=0;i<rows.size();i++)if(selectable(rows.getCompound(i)))available.add(rows.getCompound(i).getString("key"));
        String keys=selection.encode(available);
        if(!append && keys==null){note("请重选成员或点自动");return;}
        if(append && !link.startingRoute() && (!link.active() || link.plan.getInt("order")!=0)){note("请先右键推进");return;}
        BlockPos target=BlockPos.containing(at);
        if(append) {
            if(link.queue().size()+waypoints.size()>=12){note("队列最多 12 个目标");return;}
            waypoints.add(target);
        } else {
            if(!link.send(RegionLink.ORDERS[mode],target,keys)){note("等待指令回执");return;}
            waypoints.clear();
        }
        echo=target;orderTick=age;
    }
    private void pick(List<String> keys,boolean add,boolean toggle) {
        if(!selection.pick(keys,add,toggle))note("每次最多 8 组");
    }
    private void requestShuttle(double a,double b) {
        if(!link.ready()){note(link.status());return;}
        Vec3 at=view.screenToWorld(a,b,x,y,w,h);
        if(at==null)return;
        if(transfer==2){
            RadioNetChannel.sendToServer(RadioNetOpPacket.lift(1,at.x,at.z));
            transfer=0;echo=BlockPos.containing(at);orderTick=age;note("已请求降落");return;
        }
        List<String> squads=new ArrayList<>();
        ListTag rows=link.members();
        for(int i=0;i<rows.size();i++){
            String key=rows.getCompound(i).getString("key");
            if(key.startsWith("F") && selection.contains(key))squads.add(key);
        }
        RadioNetChannel.sendToServer(RadioNetOpPacket.shuttle(station,at.x,at.z,String.join(",",squads)));
        transfer=0;echo=BlockPos.containing(at);orderTick=age;
        note("已请求接送 · 等待电台回执");
    }
    private void sideClick(double a,double b,int button) {
        int rel=(int)b-y;
        int col=Math.min(2,Math.max(0,(int)((a-rail-4)*3/(rw-4))));
        if(rel>=32 && rel<49){tab=col;scroll=0;return;}
        if(button==0 && b>=bottom() && b<bottom()+17 && link.mayOrder()) {
            transfer=0;mode=Math.min(3,Math.max(0,(int)((a-rail-4)*4/(rw-4))));return;
        }
        if(button==0 && b>=bottom()+38 && b<bottom()+55){
            if(link.ready()){
                int choice=a<rail+4+(rw-4)/2?1:2;
                transfer=transfer==choice?0:choice;
                box=false;noticeUntil=0;
            }
            return;
        }
        if(b>=bottom()+19 && b<bottom()+36 && button==0) {
            if(col==0 && link.mayOrder()) {
                selection.clear();
                if(transfer==0 && link.leader())link.send("auto",null,"");
            } else if(col==1 && link.leader() && !link.queue().isEmpty())link.send("pop",null,"");
            else if(col==2 && link.active()) {
                if(!link.leader())link.send("leave",null,"");
                else if(age<confirm){waypoints.clear();link.send("cancel",null,"");confirm=0;}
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
            if(!link.active()){if(button==0)link.join(link.options().getCompound(i));return;}
            CompoundTag p=i==0?link.plan:link.queue().getCompound(i-1);
            view.center(p.getInt("x"),p.getInt("z"));
        } else if(link.leader() && button==0)link.send(i==5?"priority":"type",null,""+(1<<i));
    }
    public boolean press(double a,double b,int button) {
        if(a>=rail && b>=y){if(a<rail+rw && b<y+h && button<=1)sideClick(a,b,button);return true;}
        if(!inside(a,b))return b>=y;
        if(button==2){pan=true;return true;}
        if(b>=y+h-19)return true;
        if(transfer!=0 && (button==0 || button==1)){requestShuttle(a,b);return true;}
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
        if(key==256){if(transfer!=0)transfer=0;else toggle();return true;}
        if(key>=49 && key<=57) {
            boolean save=Screen.hasControlDown();
            note(selection.shortcut(key-48,save)?(save?"保存编组 ":"选中编组 ")+(key-48):"编组为空");
            return true;
        }
        return false;
    }
}
