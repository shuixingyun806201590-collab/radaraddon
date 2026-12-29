package com.yourname.radaraddon.factory.client;

import com.yourname.radaraddon.factory.FactoryNetwork;
import com.yourname.radaraddon.client.worldmap.WorldMapApi;
import java.util.ArrayList;
import java.util.ArrayDeque;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.client.screen.RadarGuiTheme.*;
import static com.yourname.radaraddon.logistics.SupplyRules.*;
import static com.yourname.radaraddon.factory.client.FobCopMap.TOP;

/** Main-thread UI. The server owns every price, inventory count, route and deployment. */
public final class FobTerminalScreen extends Screen {
    private static final String[] TABS={"编制","物资","划区","回执"};
    private final BlockPos pos;
    final FobCopMap map=new FobCopMap();
    final DepotPanel manifest=new DepotPanel();
    final FobDrawer panel=new FobDrawer(this);
    final ArrayDeque<String> log=new ArrayDeque<>();
    private final ArrayList<FobControl> controls=new ArrayList<>();
    private final ArrayList<FobControl> menu=new ArrayList<>();
    CompoundTag state;
    String unit="",destination="",confirm="";
    boolean autoDeploy,drawer=true;
    int page,scroll,maxScroll;
    private int ticks,mx,my;
    private boolean centered,panning;
    private double drift;
    private long toastUntil;
    private int bodyStart;
    private String tooltip="",menuTitle="",pending="";
    private GuiGraphics graphics;

    FobTerminalScreen(FactoryNetwork.Reply reply){
        super(Component.literal("FOB COP"));
        pos=reply.pos();
        update(reply);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void removed(){map.terrain.close();}
    @Override public void tick(){if(++ticks%20==0)send("","",0);}
    private void layout(){
        map.h=height-TOP;
        map.w=drawer?width-Math.max(192,Math.round(width*.28f)):width;
    }
    @Override protected void init(){
        if(width<410)drawer=false;
        layout();
        if(!centered){map.center();centered=true;}
        menu.clear();
    }
    void update(FactoryNetwork.Reply reply){
        if(reply.kind()!=FactoryNetwork.Kind.FOB||!pos.equals(reply.pos()))return;
        if(reply.data().isEmpty()){onClose();return;}
        state=reply.data();
        manifest.refresh(state);
        map.update(state);
        if(find("pool",unit)==null){
            unit=state.getList("pool",10).getCompound(0).getString("id");confirm="";
        }
        if(find("targets",destination)==null)destination="";
        if(!reply.message().isBlank()){
            String msg=reply.message().replace("§a","").replace("§e","");
            note(msg.equals("指令已执行")&&!pending.isEmpty()?pending:msg);
            pending="";
        }
    }
    void note(String message){
        if(message.isBlank())return;
        log.remove(message);
        if(log.size()>=48)log.removeLast();
        log.addFirst(message);
        toastUntil=Util.getMillis()+3400;
    }
    void send(String action,String key,int value){
        if(!action.isEmpty()){
            pending=switch(action){
                case "threshold"->"自动补货阈值已更新";
                case "hire_vehicle","hire_infantry"->"招募完成，编制已入营";
                case "transfer"->"已受理调拨 ×"+value;
                case "deploy","land","move"->"已下达行动命令";
                case "fill"->"已移交交战区 AI 托管";
                case "recall","force_recall"->"已下令归队";
                case "service"->"已下令返营整备";
                case "buy_truck","buy_heli"->"运力已入库";
                default->"";
            };
            confirm="";
        }
        FactoryNetwork.request(FactoryNetwork.Kind.FOB,pos,action,key,value,false);
    }
    CompoundTag find(String collection,String id){
        if(id.isEmpty())return null;
        for(var tag:state.getList(collection,10)){
            var row=(CompoundTag)tag;
            if(row.getString("id").equals(id))return row;
        }
        return null;
    }
    void transfer(String target,String key,int amount,String mode,boolean deploy){
        send("transfer",DepotPanel.transferKey(target,key,mode,deploy),amount);
    }
    void openPage(int index){
        page=index;drawer=true;scroll=0;confirm="";menu.clear();layout();
    }
    void choose(String id){
        unit=id;map.selection=id;confirm="";scroll=0;
    }
    private void select(FobContact contact){
        map.selection=contact==null?"":contact.id;
        if(contact==null)return;
        if(contact.kind.equals("pool"))choose(contact.id);
        if(contact.kind.equals("targets"))destination=contact.id;
    }
    void button(int x,int y,int w,int h,String label,int color,Runnable click){
        var control=new FobControl(x,y,w,h,label,color,click);
        control.draw(graphics,font,mx,my);
        controls.add(control);
        if(control.hit(mx,my)&&font.width(label)>w-6)tooltip=label;
    }
    private int chip(int x,String label,int color,int limit){
        if(x+font.width(label)+13>limit)return x;
        return x+drawChip(graphics,font,label,x,7,color)+4;
    }
    private void header(){
        graphics.fill(0,0,width,TOP,C_HEADER);graphics.fill(0,TOP-1,width,TOP,C_BORDER);
        int limit=width-75;
        int x=chip(6,"FOB COP",C_ACCENT,limit);
        String name=state.getString("name");
        x=chip(x,width<510&&name.lastIndexOf(' ')>0?name.substring(0,name.lastIndexOf(' ')):name,C_TEXT,limit);
        String road=state.getBoolean("sea")?"岸舰":state.getBoolean("road")?"公路畅通":state.getBoolean("lift")?"无公路 · 空运":"无公路";
        x=chip(x,road,C_TEXT,limit);
        int lost=state.getInt("needTruck")+state.getInt("needHeli");
        x=chip(x,"战损待补 "+lost,lost==0?C_TEXT:C_AMBER,limit);
        chip(x,"绿宝石券 "+state.getLong("balance"),C_BRASS_HI,limit);
        button(width-70,4,64,18,drawer?"电台面板 ×":"电台面板 +",drawer?C_ACCENT:C_TEXT,()->{
            drawer=!drawer;menu.clear();layout();
        });
    }
    private void shortcuts(){
        if(map.w<112)return;
        button(7,TOP+8,87,17,"一键自动划区",C_TEXT,()->send("auto_zone","",0));
        button(7,TOP+28,87,17,"补足低库存",C_TEXT,()->send("resupply","",0));
        button(7,TOP+48,87,17,"补齐缺料单位",C_TEXT,()->send("resupply_units","",0));
        button(7,TOP+68,87,17,"回中本基地",C_ACCENT,map::center);
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        graphics=g;mx=mouseX;my=mouseY;tooltip="";controls.clear();
        layout();
        map.draw(g,font,mx,my,minecraft.player==null?0:minecraft.player.getYRot());
        shortcuts();
        if(menu.isEmpty())map.readout(g,font);
        header();
        if(drawer){
            int x=map.w+6,w=width-x-6;
            g.fill(map.w,TOP,width,height,C_BG_MID);
            g.fill(map.w,TOP,map.w+1,height,C_ACCENT_DIM);
            drawCornerBrackets(g,map.w+2,TOP+2,width-map.w-4,height-TOP-4,C_BORDER,7);
            for(int i=0;i<4;i++){
                int tab=i;
                button(x+w*i/4,TOP+6,w/4-2,18,TABS[i],page==i?C_ACCENT:C_TEXT,()->openPage(tab));
            }
            bodyStart=controls.size();
            panel.draw(g,font,x,w,height,mx,my);
        }
        if(!menu.isEmpty()){
            var first=menu.get(0);
            drawRoundedRect(g,first.x()-4,first.y()-20,first.w()+8,menu.size()*20+23,C_BG_MID,C_AMBER);
            g.drawString(font,FobControl.fit(font,menuTitle,first.w()),first.x()+2,first.y()-14,C_AMBER,false);
            for(var item:menu)item.draw(g,font,mx,my);
        }else if(!log.isEmpty()&&(!drawer||page!=3)&&Util.getMillis()<toastUntil){
            String text=FobControl.fit(font,log.peekFirst(),map.w-24);
            int x=(map.w-font.width(text))/2;
            drawRoundedRect(g,x-6,height-42,font.width(text)+12,17,C_BG_MID,C_BRASS);
            g.drawString(font,text,x,height-38,C_BRASS_HI,false);
        }
        if(!tooltip.isEmpty()&&menu.isEmpty())g.renderTooltip(font,Component.literal(tooltip),mx,my);
        graphics=null;
    }
    private void option(int x,int y,String label,Runnable run){
        menu.add(new FobControl(x,y+menu.size()*20,154,18,label,C_TEXT,run));
    }
    private void context(int mx,int my,FobContact mark){
        menu.clear();
        int x=Math.max(5,Math.min(mx,map.w-163)),y=Math.max(TOP+22,Math.min(my+16,height-107));
        if(mark!=null)select(mark);
        menuTitle=mark==null?"地面指令":mark.name;
        var selected=find("pool",unit);
        String id=unit;
        if(mark!=null&&mark.kind.equals("pool")){
            var row=mark.row;
            option(x,y,"查看配装",()->openPage(0));
            option(x,y,land(row)?"靠岸投送":"立即派出",canDeploy(row)?()->send("deploy",id,1):null);
            option(x,y,"收回待命",canRecall(row)?()->send("recall",id,1):null);
            option(x,y,"补齐缺料",!row.getCompound("missing").isEmpty()?()->send("resupply_units",id,0):null);
        }else if(mark!=null&&mark.kind.equals("targets")){
            boolean send=!state.getBoolean("field")&&mark.row.getBoolean("ready");
            String ammo=panel.ammo();
            option(x,y,"调拨燃料 ×24",send&&state.getInt("fuel")>=24?()->transfer(mark.id,FUEL,24,"auto",false):null);
            option(x,y,"调拨弹药 ×64",send&&!ammo.isEmpty()?()->transfer(mark.id,ammo,64,"auto",false):null);
            option(x,y,(autoDeploy?"[✓] ":"[ ] ")+"到达后自动派出",()->{autoDeploy=!autoDeploy;context(mx,my,mark);});
            option(x,y,selected==null?"请先选择单位":"派遣 "+DepotPanel.poolName(selected),
                send&&selected!=null&&selected.getBoolean("home")?()->transfer(mark.id,id,1,"auto",autoDeploy):null);
            option(x,y,"选择物资与数量",()->openPage(1));
        }else{
            Vec3 at=WorldMapApi.hit(map.view,0,TOP,map.w,map.h,mx,my);
            if(at==null)return;
            int gx=(int)Math.floor(at.x),gz=(int)Math.floor(at.z);
            menuTitle="GRID "+gx+" "+gz;
            option(x,y,"前往该坐标",selected!=null&&(canDeploy(selected)||selected.getInt("group")!=2&&canRecall(selected))
                    ?()->send("move",id+"|"+gx+"|"+gz,1):null);
            option(x,y,"居中地图",()->map.view.center(at.x,at.z));
        }
    }
    boolean land(CompoundTag row){return state.getBoolean("sea")&&row.getInt("group")!=2;}
    boolean canDeploy(CompoundTag row){return row.getBoolean("home")&&!"il76".equals(row.getString("model"));}
    boolean canRecall(CompoundTag row){return "ACTIVE".equals(row.getString("state"));}
    @Override public boolean mouseClicked(double x,double y,int b){
        if(!menu.isEmpty()){
            Runnable click=null;
            for(var item:menu)if(item.hit(x,y))click=item.action();
            menu.clear();
            if(b==0&&click!=null)click.run();
            return true;
        }
        if(drawer&&x>=map.w&&y>=TOP+28){
            if(b==0&&panel.slide(x,y))return true;
            if(y>=height-5)return true;
        }
        for(int i=controls.size()-1;i>=0;i--){
            var item=controls.get(i);
            if(drawer&&i>=bodyStart&&y<TOP+29)continue;
            if(!item.hit(x,y))continue;
            if(b==0&&item.action()!=null)item.action().run();
            return true;
        }
        if(x>=map.w||y<TOP||y>=height-20)return true;
        if(b==1){context((int)x,(int)y,map.hit(x,y));return true;}
        if(b==0){panning=true;drift=0;return true;}
        return false;
    }
    @Override public boolean mouseDragged(double x,double y,int b,double dx,double dy){
        if(panel.dragging){panel.adjust(x);return true;}
        if(panning){drift+=Math.abs(dx)+Math.abs(dy);map.view.panPixels(dx,dy);return true;}
        return false;
    }
    @Override public boolean mouseReleased(double x,double y,int b){
        if(panel.dragging){panel.dragging=false;send("threshold","",panel.threshold);return true;}
        if(panning){panning=false;if(drift<4)select(map.hit(x,y));return true;}
        return false;
    }
    @Override public boolean mouseScrolled(double x,double y,double delta){
        menu.clear();
        if(x>=map.w)scroll=Math.max(0,Math.min(maxScroll,scroll-(int)Math.signum(delta)*35));
        else map.view.zoomAt(x,y,0,TOP,map.w,map.h,Math.pow(1.22,delta));
        return true;
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(key==256&&!menu.isEmpty()){menu.clear();return true;}
        return super.keyPressed(key,scan,modifiers);
    }
}
