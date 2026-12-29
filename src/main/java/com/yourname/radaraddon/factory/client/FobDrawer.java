package com.yourname.radaraddon.factory.client;

import com.yourname.radaraddon.factory.FactoryBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import static com.yourname.radaraddon.client.screen.RadarGuiTheme.*;
import static com.yourname.radaraddon.factory.client.FobCopMap.TOP;
import static com.yourname.radaraddon.logistics.SupplyRules.*;

final class FobDrawer {
    private static final int START=TOP+29, DIM=0xFF91B2A2;
    private static final String[] MODES={"auto","truck","heli","plane","walk"};
    private static final String[] LABELS={"自动","卡车","空运","飞机","徒步"};
    private final FobTerminalScreen ui;
    private GuiGraphics g;
    private CompoundTag data;
    private Font font;
    private int x,w,y,bottom,slider=-100,amount=1,mode;
    private String cargo=FUEL;
    boolean dragging;
    int threshold;

    FobDrawer(FobTerminalScreen screen){ui=screen;}
    void draw(GuiGraphics graphics,Font f,int left,int width,int height,int mx,int my){
        g=graphics;font=f;x=left;w=width;bottom=height-6;
        data=ui.state;slider=-100;y=START-ui.scroll;
        g.enableScissor(x,START,x+w,bottom);
        try{
            switch(ui.page){
                case 0->roster();
                case 1->stores();
                case 2->areas();
                default->journal();
            }
        }finally{g.disableScissor();}
        ui.maxScroll=Math.max(0,y+ui.scroll-bottom+3);
        ui.scroll=Math.min(ui.maxScroll,ui.scroll);
        if(ui.maxScroll>0){
            int h=bottom-START,bar=Math.max(12,h*h/(h+ui.maxScroll));
            int a=START+ui.scroll*(h-bar)/ui.maxScroll;
            g.fill(x+w+1,a,x+w+3,a+bar,C_ACCENT_DIM);
        }
        g=null;
    }
    private boolean visible(int h){return y+h>START&&y<bottom;}
    private void line(String text,int color){
        if(visible(13))g.drawString(font,FobControl.fit(font,text,w-6),x+3,y+2,color,false);
        y+=13;
    }
    private void wrap(String text,int color){
        while(!text.isEmpty()){
            var s=font.plainSubstrByWidth(text,w-7);
            if(s.isEmpty())return;
            line(s,color);text=text.substring(s.length());
        }
    }
    private void title(String text){
        y+=4;
        if(visible(16)){
            g.fill(x,y,x+2,y+12,C_ACCENT_DIM);
            g.drawString(font,FobControl.fit(font,text,w-9),x+6,y+2,C_BRASS_HI,false);
            int end=x+font.width(text)+12;
            if(end<x+w)g.fill(end,y+6,x+w,y+7,C_BORDER);
        }
        y+=16;
    }
    private void part(int i,int total,String text,int color,Runnable run){
        if(visible(18))ui.button(x+i*w/total,y,w/total-2,18,text,color,run);
        if(i+1==total)y+=21;
    }
    private void button(String text,int color,Runnable run){part(0,1,text,color,run);}
    private void hire(boolean vehicle){
        String prefix=vehicle?"vehicle":"infantry";
        int cd=data.getInt(prefix+"Cd");
        String name=vehicle?DepotPanel.unitName(data.getString(prefix)):data.getString(prefix);
        String cost=cd>0?cd+"s":data.getInt(prefix+"Price")+" 券";
        boolean ready=cd==0&&data.getBoolean("ready")&&(data.getBoolean("field")||data.getBoolean("barracks"));
        button("招募 "+name+"  ·  "+cost,C_TEXT,ready?()->ui.send("hire_"+prefix,"",0):null);
    }
    private void roster(){
        title(ui.manifest.summary());
        var selected=ui.find("pool",ui.unit);
        if(selected!=null){
            String id=ui.unit;
            line(DepotPanel.poolName(selected)+"  /  "+DepotPanel.poolStatus(selected),C_ACCENT);
            for(var entry:selected.getList("kit",10)){
                var kit=(CompoundTag)entry;
                wrap(FobCopMap.weapon(kit),C_TEXT);
                if(kit.contains("reload")){
                    String mag=kit.contains("mag")?"弹匣 "+kit.getInt("mag")+"   ":"";
                    line(mag+"装填 "+FobCopMap.number(kit.getInt("reload")/20f)+"s"+(kit.getBoolean("pellets")?" · 基伤随弹丸衰减":""),DIM);
                }
            }
            var missing=selected.getCompound("missing");
            for(String key:missing.getAllKeys())wrap("缺"+ui.manifest.label(key)+" ×"+missing.getInt(key),C_AMBER);
            if(!missing.isEmpty())button("补齐缺料",C_AMBER,()->ui.send("resupply_units",id,0));
            boolean force=selected.getBoolean("force");
            boolean recall=ui.canRecall(selected);
            part(0,2,ui.land(selected)?"靠岸投送":"立即派出",C_ACCENT,ui.canDeploy(selected)?()->ui.send("deploy",id,1):null);
            part(1,2,force?"强制收回":"收回待命",C_TEXT,force||recall?()->ui.send(force?"force_recall":"recall",id,1):null);
            if(recall&&!ui.land(selected))button("返营整备后再派出",C_TEXT,()->ui.send("service",id,1));
            if(selected.contains("recallHint"))wrap(selected.getString("recallHint"),C_AMBER);
            if(ui.land(selected)&&selected.getBoolean("home"))wrap(data.getString("landingHint"),C_AMBER);
            if(ui.canDeploy(selected)&&!selected.getBoolean("mercenary")&&!data.getBoolean("sea")){
                if(ui.confirm.equals(id)){
                    line("交战区 AI 托管后不可撤回",C_WARN);
                    part(0,2,"确认移交",C_WARN,()->ui.send("fill",id,1));
                    part(1,2,"取消",C_TEXT,()->ui.confirm="");
                }else button("交战区 AI 托管",C_AMBER,()->ui.confirm=id);
            }
        }else line("暂无部队，可招募或调入",DIM);
        title("独立招募"+(data.getBoolean("fastcd")?"   FAST CD":""));
        hire(false);hire(true);
        title("待命 / 驻留部队");
        for(var entry:data.getList("pool",10)){
            var row=(CompoundTag)entry;
            if(!visible(18)){y+=21;continue;}
            String id=row.getString("id");
            button(DepotPanel.poolName(row)+"  ·  "+DepotPanel.poolStatus(row),ui.unit.equals(id)?C_ACCENT:C_TEXT,()->ui.choose(id));
        }
    }
    private void deposit(String key,Item item,String name){
        var player=Minecraft.getInstance().player;
        long n=0;
        if(player!=null)for(var stack:player.getInventory().items)if(stack.is(item))n+=stack.getCount();
        var row=ui.find("cargo",key);
        boolean full=row==null||row.getInt("free")<=0;
        String why=full?"已满":n==0?"无持有":"";
        button("提交背包"+name+" (×"+n+")  "+why,C_ACCENT,why.isEmpty()?()->ui.send("deposit",key,0):null);
    }
    String ammo(){
        if(ammunition(cargo)&&count(cargo)>=64)return cargo;
        for(var entry:ui.state.getList("cargo",10)){
            var row=(CompoundTag)entry;
            if(ammunition(row.getString("id"))&&row.getInt("count")>=64)return row.getString("id");
        }
        return "";
    }
    private int count(String key){
        var row=ui.find("cargo",key);return row==null?0:row.getInt("count");
    }
    private void stores(){
        title("背包直存   /   主背包与快捷栏");
        deposit(MATERIALS,FactoryBlocks.MATERIALS_ITEM.get(),"建材");
        deposit(FUEL,FactoryBlocks.FUEL_ITEM.get(),"燃料");
        if(!dragging)threshold=data.getInt("threshold");
        title("物资   /   现有量与补货基准");
        for(var entry:ui.state.getList("cargo",10)){
            var row=(CompoundTag)entry;
            if(!visible(22)){y+=22;continue;}
            String key=row.getString("id");
            int n=row.getInt("count"),target=row.getInt("nominal");
            boolean picked=key.equals(cargo);
            String count=n+" / "+target;
            int left=w-font.width(count)-11;
            ui.button(x,y,left,16,ui.manifest.label(key),picked?C_ACCENT:C_TEXT,()->{cargo=key;amount=1;});
            g.drawString(font,count,x+w-font.width(count)-3,y+4,C_TEXT,false);
            g.fill(x,y+17,x+w-2,y+19,C_BORDER);
            g.fill(x,y+17,x+(w-2)*Math.min(target,n)/target,y+19,n*100<target*threshold?C_AMBER:C_ACCENT_DIM);
            y+=22;
        }
        var current=ui.find("cargo",cargo);
        if(current!=null){
            line("单项仓容 "+current.getInt("storageCap")+"   可存 "+current.getInt("free"),DIM);
            if(data.getBoolean("field")){
                int nominal=current.getInt("nominal");
                line(threshold==0?"自动补货已关闭":threshold+"%   低于 "+((nominal*threshold+99)/100)+" 自动补到 "+nominal,C_TEXT);
                slider=y;
                int thumb=x+4+(w-10)*threshold/100;
                g.fill(x+4,y+6,x+w-6,y+9,C_BORDER);g.fill(x+4,y+6,thumb,y+9,C_ACCENT_DIM);
                g.fill(thumb-3,y+2,thumb+3,y+13,C_BRASS_HI);y+=17;
            }
        }
        title("战损待补   /   绿宝石券");
        line("空闲  卡车 "+data.getInt("trucks")+"   CH-53 "+data.getInt("helis")+"   IL-76 "+data.getInt("planes"),DIM);
        buy(true);buy(false);
        boolean auto=data.getBoolean("auto");
        button("自动补购运力  "+(auto?"开":"关"),auto?C_ACCENT:C_TEXT,()->ui.send("auto","",auto?0:1));
        if(!data.getBoolean("field"))transfer();
        title("在途运输");
        if(data.getList("freight",10).isEmpty())line("暂无运输任务",DIM);
        for(var entry:data.getList("freight",10)){
            var row=(CompoundTag)entry;
            if(!visible(26)){y+=26;continue;}
            line((row.getBoolean("blocked")?"受阻":row.getBoolean("back")?"返航":row.getBoolean("out")?"发往":"来自")+"  "+row.getString("other"),C_TEXT);
            line(DepotPanel.unitName(row.getString("carrier"))+"  "+(row.contains("goods")?ui.manifest.label(row.getString("goods"))+" ×"+row.getInt("amount"):DepotPanel.unitName(row.getString("unit"))),DIM);
        }
    }
    private void buy(boolean truck){
        String type=truck?"truck":"heli";
        int n=data.getInt(truck?"needTruck":"needHeli");
        button((truck?"卡车":"CH-53")+"  战损待补 "+n+"  ·  "+data.getInt(type+"Price")+" 券",C_TEXT,
                truck&&data.getBoolean("sea")?null:()->ui.send("buy_"+type,"",1));
    }
    private void transfer(){
        title("调拨   /   选择接收基地");
        var target=ui.find("targets",ui.destination);
        if(target==null)line("可在地图点选基地或在下方选择",DIM);
        else{
            String id=ui.destination;
            line(target.getString("name")+"  "+(target.getBoolean("direct")?"岸舰直调":"运输"),C_ACCENT);
            for(int i=0;i<MODES.length;i++){
                int k=i;part(i,MODES.length,LABELS[k],i==mode?C_ACCENT:C_TEXT,()->mode=k);
            }
            int max=Math.min(256,count(cargo));
            amount=Math.max(1,Math.min(amount,max));
            line(ui.manifest.label(cargo)+" ×"+amount,C_TEXT);
            part(0,4,"−16",C_TEXT,()->amount-=16);part(1,4,"−1",C_TEXT,()->amount--);
            part(2,4,"+1",C_TEXT,()->amount++);part(3,4,"+16",C_TEXT,()->amount+=16);
            button("调拨所选物资",C_ACCENT,max>0?()->ui.transfer(id,cargo,amount,MODES[mode],false):null);
            var unit=ui.find("pool",ui.unit);
            if(unit!=null&&unit.getBoolean("home")){
                button((ui.autoDeploy?"[✓] ":"[ ] ")+"到达后自动派出",ui.autoDeploy?C_ACCENT:C_TEXT,()->ui.autoDeploy=!ui.autoDeploy);
                button("调拨 "+DepotPanel.poolName(unit),C_TEXT,()->ui.transfer(id,ui.unit,1,MODES[mode],ui.autoDeploy));
            }
        }
        for(var entry:data.getList("targets",10)){
            if(!visible(18)){y+=21;continue;}
            var row=(CompoundTag)entry;
            String id=row.getString("id");
            button(row.getString("name"),id.equals(ui.destination)?C_ACCENT:C_TEXT,row.getBoolean("ready")?()->{ui.destination=id;ui.map.selection=id;}:null);
        }
    }
    boolean slide(double mouseX,double mouseY){
        if(ui.page!=1||slider<START-16||mouseX<x||mouseX>x+w||mouseY<slider||mouseY>=slider+16)return false;
        dragging=true;adjust(mouseX);return true;
    }
    void adjust(double mouseX){threshold=Math.max(0,Math.min(100,(int)Math.round(100*(mouseX-x-4)/(w-10))));}
    private void areas(){
        title("功能区  /  半径 "+data.getInt("radius")+"m");
        button("一键自动贴合",C_ACCENT,()->ui.send("auto_zone","",0));
        line("保留手动区域，点击区名定位",DIM);
        for(int slot=0;slot<5;slot++){
            if((data.getInt("zoneMask")&1<<slot)==0)continue;
            int k=slot;String status="待划定";
            for(var entry:data.getList("areas",10)){
                var area=(CompoundTag)entry;
                if(area.getInt("type")==slot)status=area.getBoolean("automatic")?"自动":"手动";
            }
            boolean located=!status.equals("待划定");
            line(WrenchOverlay.NAMES[k]+"  ·  "+status,located?C_TEXT:C_AMBER);
            part(0,2,"定位范围",C_ACCENT,located?()->locate(k,false):null);
            part(1,2,"手动微调",C_TEXT,()->locate(k,true));
        }
        wrap("手持机械动力扳手，Shift + 右键选择两个角点，Shift + 滚轮换区。",DIM);
    }
    private void locate(int slot,boolean manual){ui.onClose();WrenchOverlay.locate(data,slot,manual);}
    private void journal(){
        title("电台日志   /   最新回执在前");
        if(ui.log.isEmpty())line("暂无指令回执",DIM);
        for(String text:ui.log){wrap(text,C_TEXT);y+=5;}
    }
}
