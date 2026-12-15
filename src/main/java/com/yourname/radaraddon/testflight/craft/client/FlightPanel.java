package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.testflight.craft.*;
import com.yourname.radaraddon.client.worldmap.*;
import com.yourname.radaraddon.client.RadioNetClient;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import net.minecraft.world.phys.Vec3;

public final class FlightPanel extends Screen {
    static Vec3 waypoint;
    private static final int MINT=0xff69ffc0,INK=0xffe0fff4,DIM=0xff84b4a8,GOLD=0xffffc973;
    private static final String[] TYPES={"喷气发动机","螺旋桨控制器","紧凑舵面","舵面轴承","主旋翼","大型主旋翼","尾桨"};
    private static final String[] MODES={"自动分配","俯仰","滚转","偏航"};
    private int x,y,w,h,left,tab,index;
    private int[] parts={};
    private double scale;
    private int cx,cy;
    private final WorldMapView map=new WorldMapView();
    private boolean centred;
    FlightPanel(){super(Component.literal("飞行管理"));}
    static void clearNavigation(){waypoint=null;}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void removed(){if(tab==2)WorldMapEngine.INSTANCE.mapOpen=false;}
    @Override protected void init(){
        w=Math.min(568,width-12);h=Math.min(344,height-12);x=(width-w)/2;y=(height-h)/2;left=w-148;
        refresh();
    }
    @Override public void tick(){if(CraftClient.state==null)onClose();}
    private void button(int a,int b,int width,String name,Runnable action){
        addRenderableWidget(Button.builder(Component.literal(name),q->action.run()).bounds(x+a,y+b,width,16).build());
    }
    private void send(int op){
        if(CraftClient.state!=null)CraftNetwork.CHANNEL.sendToServer(new CraftSetting(CraftClient.state.token(),op,index));
    }
    private void step(int n){if(parts.length>0)index=Math.floorMod(index+n,parts.length/6);refresh();}
    void refresh(){
        clearWidgets();
        if(CraftClient.state==null)return;
        var cfg=CraftClient.layout;
        parts=cfg.getIntArray("parts");
        if(index>=parts.length/6)index=0;
        for(int i=0;i<3;i++){
            int k=i;
            button(8+i*64,23,61,(tab==i?"§a":"")+new String[]{"机体布局","驾驶设置","导航点"}[i],()->{
                tab=k;WorldMapEngine.INSTANCE.mapOpen=k==2;refresh();
            });
        }
        button(w-54,23,46,"关闭",this::onClose);
        int a=left+8;
        if(tab==2){
            if(!centred){center();centred=true;}
            button(8,h-22,76,"定位飞机",this::center);
            button(88,h-22,76,"清除航点",()->waypoint=null);
        }else if(tab==0){
            button(a,53,24,"<",()->step(-1));button(w-32,53,24,">",()->step(1));
            if(!cfg.getBoolean("legacy") && parts.length>0){
                int i=index*6;
                if(!cfg.getBoolean("rotary"))button(a,123,132,(parts[i+5]&1)!=0?"已反向 · 恢复":"反向输出",()->send(3));
                if(parts[i+3]>=2 && !cfg.getBoolean("rotary"))button(a,143,132,"用途  "+MODES[parts[i+4]],()->send(4));
                button(a,163,132,"旋转机头基准 90°",()->send(2));
            }
            button(a,h-25,132,cfg.getBoolean("primary")?"解除主驾驶席":"指定本座为主驾驶",()->send(1));
        }else{
            String[] text={"辅助力度  "+cfg.getInt("aid")*25+"%",cfg.getBoolean("rotary")?"总距步长 ≤ "+cfg.getInt("step")+"%":"每格调速  "+cfg.getInt("step")+" m/s",
                "鼠标灵敏度  "+cfg.getInt("sense")*50+"%",(cfg.getBoolean("rotary")?"滚转回正  ":"自动回平  ")+cfg.getInt("level")*50+"%"};
            for(int i=0;i<4;i++){int op=i+5;button(a,54+21*i,132,text[i],()->send(op));}
            button(a,148,132,"恢复机体默认设置",()->send(9));
            button(a,h-25,132,"交还原控制器",()->send(0));
        }
        int bound=2;
        for(int i=0;i<parts.length;i+=6)bound=Math.max(bound,Math.max(Math.abs(parts[i]),Math.abs(parts[i+2])));
        cx=x+left/2;cy=y+(h+26)/2;
        scale=Math.min(left-32,h-100)*.5/bound;
    }
    private void center(){
        var pos=VsPhysics.worldPos(VsPhysics.seatedShip(minecraft.player));
        if(pos==null)pos=minecraft.player.position();
        map.center(pos.x,pos.z);map.pxPerBlock=.18;
    }
    private int px(int i){var f=CraftClient.nose();return cx+(int)Math.round((parts[i+2]*f.x-parts[i]*f.z)*scale);}
    private int py(int i){var f=CraftClient.nose();return cy-(int)Math.round((parts[i]*f.x+parts[i+2]*f.z)*scale);}
    private boolean inside(double mx,double my){return mx>x+6&&mx<x+w-6&&my>y+44&&my<y+h-28;}
    @Override public boolean mouseScrolled(double mx,double my,double amount){
        if(tab==2 && inside(mx,my)){map.zoomAt(mx,my,x+6,y+44,w-12,h-72,Math.pow(1.25,amount));return true;}
        return super.mouseScrolled(mx,my,amount);
    }
    @Override public boolean mouseDragged(double mx,double my,int b,double dx,double dy){
        if(tab==2 && b==0 && inside(mx,my)){map.panPixels(dx,dy);return true;}
        return super.mouseDragged(mx,my,b,dx,dy);
    }
    @Override public boolean mouseClicked(double mx,double my,int b){
        if(tab==2 && b==1 && inside(mx,my)){
            waypoint=map.screenToWorld(mx,my,x+6,y+44,w-12,h-72);
            if(waypoint==null)return true;
            for(var m:RadioNetClient.liveMarks())if(Math.hypot(m.x-waypoint.x,m.z-waypoint.z)*map.pxPerBlock<=7){
                waypoint=new Vec3(m.x,m.y,m.z);break;
            }
            return true;
        }
        if(tab==0 && b==0 && inside(mx,my))for(int i=0;i<parts.length;i+=6)
            if(Math.hypot(mx-px(i),my-py(i))<6){index=i/6;refresh();return true;}
        return super.mouseClicked(mx,my,b);
    }
    private void label(GuiGraphics g,int dx,int dy,String text,int color){
        g.drawString(font,font.plainSubstrByWidth(text,w-dx-4),x+dx,y+dy,color,false);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float pt){
        if(CraftClient.state==null)return;
        var cfg=CraftClient.layout;
        g.fill(x,y,x+w,y+h,0xf5081c1a);g.fill(x,y,x+w,y+2,MINT);
        label(g,9,8,"FLIGHT   /   "+(cfg.getBoolean("rotary")?"直升机":cfg.getBoolean("legacy")?"F15C · Lua":"通用固定翼")+"    "+(cfg.getDouble("mass")>0?Math.round(cfg.getDouble("mass"))+" kg":"机重未知"),MINT);
        if(tab==2){
            int ax=x+6,ay=y+44,aw=w-12,ah=h-72;
            g.enableScissor(ax,ay,ax+aw,ay+ah);
            try{
                WorldMapPainter.draw(g,ax,ay,aw,ah,map);
                for(var m:RadioNetClient.liveMarks()){
                    int[] pt2=map.worldToScreen(m.x,m.z,ax,ay,aw,ah);
                    g.drawCenteredString(font,"+"+m.code,pt2[0],pt2[1]-4,INK);
                }
                var p=VsPhysics.worldPos(VsPhysics.seatedShip(minecraft.player));
                if(p!=null){
                    int[] loc=map.worldToScreen(p.x,p.z,ax,ay,aw,ah);
                    g.drawCenteredString(font,"▲",loc[0],loc[1]-4,MINT);
                }
                if(waypoint!=null){
                    int[] mark=map.worldToScreen(waypoint.x,waypoint.z,ax,ay,aw,ah);
                    g.drawCenteredString(font,"◇ NAV",mark[0],mark[1]-4,GOLD);
                }
            }finally{g.disableScissor();}
            label(g,170,h-18,"右键标点 · 拖动平移",INK);
        }else{
            g.fill(x+6,y+44,x+left,y+h-7,0xff061513);
            for(int i=10;i<left;i+=16)g.fill(x+i,y+44,x+i+1,y+h-7,0xff102a25);
            for(int i=46;i<h-7;i+=16)g.fill(x+6,y+i,x+left,y+i+1,0xff102a25);
            if(tab==0){
                g.drawCenteredString(font,"▲ 机头",cx,y+47,MINT);
                g.fill(cx,y+60,cx+1,y+h-29,0xff327663);
                g.fill(cx-3,cy-3,cx+4,cy+4,INK);
                for(int i=0;i<parts.length;i+=6){
                    int u=px(i),v=py(i);
                    if(i==index*6)g.renderOutline(u-5,v-5,11,11,INK);
                    g.fill(u-3,v-2,u+4,v+3,(parts[i+5]&2)==0?0xffff7575:(parts[i+3]<2 || parts[i+3]==4 || parts[i+3]==5)?GOLD:MINT);
                }
                label(g,10,h-21,cfg.getBoolean("rotary")?"§6主旋翼  §a尾桨  §f座椅  §c损坏":"§6动力  §a舵面  §f座椅  §c离线",INK);
                if(parts.length>0){
                    int i=index*6,a=left+9;
                    label(g,a+34,57,(index+1)+" / "+parts.length/6,INK);
                    label(g,a,78,TYPES[parts[i+3]]+((parts[i+5]&4)!=0?" · 矢量":""),MINT);
                    label(g,a,92,"Δ "+parts[i]+"  "+parts[i+1]+"  "+parts[i+2],DIM);
                    label(g,a,107,(parts[i+5]&2)==0?"不可用":cfg.getBoolean("uncertain")?"自动推断 · 可校准":"已连接",GOLD);
                    if(cfg.getBoolean("rotary")){
                        label(g,a,126,parts[i+4]+" 桨叶",INK);
                        label(g,a,141,cfg.getBoolean("tail")?"尾桨联动":cfg.getBoolean("hasTail")?"尾桨停转":"辅助转向",DIM);
                    }
                    if(cfg.getBoolean("legacy"))label(g,a,130,"沿用原机混控",DIM);
                }
            }else{
                String[] rows={"驾驶指引","W / S    抬头 / 低头","A / D    左右滚转","Q / E    方向舵","滚轮    调速 / 油门","右 Ctrl    切换控速","右 Alt    切换驾驶","H    水平飞行","Home    管理页","长按 "+CraftKeys.EJECT.getTranslatedKeyMessage().getString()+"    弹射开伞"};
                if(cfg.getBoolean("rotary"))rows=new String[]{"直升机 · 驾驶指引","鼠标    俯仰 / 转向","W / S    压头 / 抬头","A / D    左右滚转","Q / E    偏航","滚轮    总距","H    切换悬停","悬停    平移 / 升降","右 Alt    切换驾驶","长按 "+CraftKeys.EJECT.getTranslatedKeyMessage().getString()+"    弹射开伞"};
                if(cfg.getBoolean("propeller"))rows[0]=CraftKeys.ENGINE.getTranslatedKeyMessage().getString()+"    发动机启停";
                for(int i=0;i<rows.length;i++)label(g,13,56+i*17,rows[i],i==0?MINT:INK);
            }
        }
        super.render(g,mx,my,pt);
    }
}
