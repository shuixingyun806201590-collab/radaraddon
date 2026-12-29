package com.yourname.radaraddon.factory.client;

import com.yourname.radaraddon.client.worldmap.*;
import java.util.LinkedHashMap;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.client.screen.RadarGuiTheme.*;
import static com.yourname.radaraddon.radionet.RadioMarkSnap.AFF_FRIEND;

final class FobCopMap {
    static final int TOP=RadioCopChrome.HEADER_H;
    final WorldMapView view=new WorldMapView();
    final RadioTerrain terrain=new RadioTerrain();
    final LinkedHashMap<String,FobContact> contacts=new LinkedHashMap<>();
    private final float[] projected=new float[2];
    private final byte[] occupied=new byte[64*1024];
    FobContact base;
    String selection="";
    int w,h;
    void update(CompoundTag state){
        contacts.clear();
        base=new FobContact(state,"base");
        contacts.put(base.id,base);
        for(String key:new String[]{"targets","freight","pool"})for(var entry:state.getList(key,10)){
            var row=(CompoundTag)entry;
            if(!row.contains("x"))continue;
            var mark=new FobContact(row,key);
            contacts.put(mark.id,mark);
        }
        if(!contacts.containsKey(selection))selection="";
    }
    void center(){
        view.center(base.x,base.z);
        view.pxPerBlock=Math.max(.125,Math.min(.75,Math.min(w,h-24)/1120.0));
    }
    FobContact hit(double x,double y){
        double best=16*16;FobContact found=null;
        for(var m:contacts.values())if(m.visible){
            double d=(m.sx-x)*(m.sx-x)+(m.sy-y)*(m.sy-y);
            if(d<=best){found=m;best=d;}
        }
        return found;
    }
    private void project(GuiGraphics g){
        java.util.Arrays.fill(occupied,(byte)0);
        for(var mark:contacts.values()){
            view.worldToScreenF(mark.x,mark.z,0,TOP,w,h,projected);
            int x=Math.round(projected[0]),y=Math.round(projected[1]);
            mark.visible=false;
            if(x<0||x>w||y<TOP||y>TOP+h-20)continue;
            // Keep displaced contacts close to their real anchor. Overflow remains selectable in the roster.
            for(int n=0;n<=20;n++){
                int sx=x,sy=y;
                if(n>0){
                    double a=n*2.39996;
                    int radius=n<=7?33:n<=15?60:84;
                    sx+=(int)(Math.cos(a)*radius);sy+=(int)(Math.sin(a)*radius);
                }
                if(sx<11||sx>w-11||sy<TOP+11||sy>TOP+h-30)continue;
                int cell=(sy/14)*320+sx/14;
                int index=cell&(occupied.length-1);
                if(occupied[index]!=0)continue;
                for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)occupied[(cell+320*i+j)&(occupied.length-1)]=1;
                mark.sx=sx;mark.sy=sy;mark.visible=true;
                if(n>0)RadioCopChrome.line(g,x,y,sx,sy,0x907BBADA);
                break;
            }
        }
    }
    void draw(GuiGraphics g,Font font,int mx,int my,float yaw){
        terrain.mode(true,true);
        WorldMapShips.beginQuiet();
        try{WorldMapApi.paint(g,0,TOP,w,h,view,mx,my,null,terrain);}
        finally{WorldMapShips.endQuiet();}
        g.enableScissor(0,TOP,w,TOP+h-20);
        try{
            var origin=view.worldToScreen(base.x,base.z,0,TOP,w,h);
            int r=(int)Math.round(300*view.pxPerBlock);
            if(origin[0]>-w-3000&&origin[0]<2*w+3000&&origin[1]>-h-3000&&origin[1]<2*h+3000){
                RadioCopChrome.drawRangeAndCompass(g,font,0,TOP,w,h,view,base.x,base.z,yaw);
                if(r>15&&r<=Math.max(w,h)+100){
                    RadioCopChrome.dashedCircle(g,origin[0],origin[1],r,0xDDDFA84C);
                    String text="300m  岸舰";
                    int x=origin[0]-font.width(text)/2,y=origin[1]+r-5;
                    g.fill(x-3,y-2,x+font.width(text)+3,y+11,0xD8051015);
                    g.drawString(font,text,x,y,C_AMBER,false);
                }
            }
            project(g);
            var current=contacts.get(selection);
            if(current!=null&&current.visible&&current!=base&&Math.abs((long)origin[0])<w*3L&&Math.abs((long)origin[1])<h*3L)
                RadioCopChrome.drawLos(g,origin[0],origin[1],current.sx,current.sy);
            var hover=hit(mx,my);
            for(var mark:contacts.values())if(mark.visible){
                if(current==mark||hover==mark)RadioCopChrome.drawHalo(g,mark.sx,mark.sy,current==mark?C_AMBER:C_ACCENT);
                if(mark.kind.equals("freight"))RadioCopChrome.ring(g,mark.sx,mark.sy,14,1,C_AMBER);
                RadioNatoSymbology.drawSymbol(g,font,mark.sx,mark.sy,AFF_FRIEND,mark.symbol,"",null,mark==base?12:9);
            }
        }finally{g.disableScissor();}
        RadioCopChrome.drawMapFrame(g,0,TOP,w,h);
        RadioCopChrome.drawBottomBar(g,font,0,TOP,w,h,view,mx,my,"左键选兵牌 · 右键直接下令");
    }
    void readout(GuiGraphics g,Font font){
        var current=contacts.get(selection);
        if(current==null||w<206)return;
        int y=TOP+(w<310?86:0);
        String title=font.plainSubstrByWidth(current.name,162-font.width(current.status));
        RadioCopChrome.drawReadout(g,font,0,y,w,current.status,title,current.x,current.y,current.z,new Vec3(base.x,base.y,base.z));
        var kit=current.row.getList("kit",10);
        if(kit.isEmpty())return;
        int x=w-196; y+=58;
        for(int i=0;i<kit.size()&&y+14<TOP+h-20;i++){
            var item=kit.getCompound(i);
            g.fill(x,y,x+188,y+14,0xDD050810);
            g.fill(x,y,x+3,y+14,C_AMBER);
            g.drawString(font,font.plainSubstrByWidth(weapon(item),176),x+8,y+2,C_TEXT,false);y+=14;
        }
    }
    static String weapon(CompoundTag item){
        String label=item.getString("name");
        if(item.contains("count"))label+=" ×"+item.getInt("count");
        if(item.contains("player"))label+="  人"+number(item.getFloat("player"))+" 怪"+number(item.getFloat("monster"));
        if(item.contains("range"))label+="  "+item.getInt("range")+"m";
        return label;
    }
    static String number(float v){
        return java.math.BigDecimal.valueOf(Math.round(v*1000)).movePointLeft(3).stripTrailingZeros().toPlainString();
    }
}
