package com.yourname.radaraddon.factory.client;

import com.yourname.radaraddon.client.worldmap.WorldMapView;
import com.yourname.radaraddon.factory.FactoryNetwork;
import java.lang.ref.WeakReference;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import static com.yourname.radaraddon.factory.client.ConsoleCanvas.*;

/** Non-combat overlay. Base markers never enter movement, fire, or unit selection lists. */
public final class RadioDepotLayer {
    private static WeakReference<RadioDepotLayer> current=new WeakReference<>(null);
    private final BlockPos station;
    private final WorldMapView view;
    private final ConsoleCanvas ui=new ConsoleCanvas();
    private final Object player=Minecraft.getInstance().player;
    private ListTag nodes=new ListTag();
    private CompoundTag detail=new CompoundTag();
    private DepotPanel panel;
    private String source="",placing="",notice="";
    private long until;
    private int last=-40,received=-100,now,x,y,w,h,visible;
    private boolean open,painting,canvas;
    private final int[] hitX=new int[512],hitY=new int[512],hitRow=new int[512];
    private final float[] screen=new float[2];
    private int count;

    public RadioDepotLayer(BlockPos station,WorldMapView view){this.station=station;this.view=view;}
    public boolean modal(){return open||!placing.isEmpty();}
    public void clear(){open=canvas=painting=false;placing=source=notice="";count=0;panel=null;detail=new CompoundTag();}
    public void tick(int age){
        if(station==null||player!=Minecraft.getInstance().player)return;
        if(current.get()!=this){current=new WeakReference<>(this);last=age-20;}
        now=age;
        if(now-received>60){nodes.clear();count=0;if(modal())clear();}
        if(age<last || age-last>=20)request("","",0);
    }
    public static void receive(FactoryNetwork.Reply r){
        var layer=current.get();
        if(layer==null||layer.player!=Minecraft.getInstance().player||!r.pos().equals(layer.station))return;
        var d=r.data();
        if(!d.contains("nodes")){layer.clear();layer.nodes.clear();return;}
        layer.received=layer.now;
        layer.nodes=d.getList("nodes",10);
        layer.count=0;
        var data=d.getCompound("detail");
        if(!data.isEmpty()&&layer.source.equals(data.getString("id")))layer.detail=data;
        if(!r.message().isBlank()&&layer.modal()){
            layer.notice=r.message();layer.until=Util.getMillis()+4000;
        }
        if(!layer.source.isEmpty()&&layer.index()<0)layer.clear();
    }
    private int index(){
        for(int i=0;i<nodes.size();i++)if(source.equals(nodes.getCompound(i).getString("id")))return i;
        return -1;
    }
    private void request(String op,String arg,int amount) {
        last=now;
        FactoryNetwork.request(FactoryNetwork.Kind.RADIO,station,op,source+(arg.isEmpty()?"":"|"+arg),amount,false);
    }
    private void select(int i){
        if(nodes.isEmpty())return;
        source=nodes.getCompound(i).getString("id");open=true;canvas=false;placing=notice="";
        detail=new CompoundTag();panel=new DepotPanel();
        request("","",0);
    }
    private int hit(double a,double b){
        int result=-1;
        double best=100;
        for(int i=0;i<count;i++){
            double dx=a-hitX[i],dy=b-hitY[i],d=dx*dx+dy*dy;
            if(d<best){best=d;result=hitRow[i];}
        }
        return result;
    }
    private boolean button(double a,double b){return a>=x+6&&a<x+47&&b>=y+112&&b<y+131&&!nodes.isEmpty();}
    public boolean owns(double a,double b){return modal()||painting&&(button(a,b)||hit(a,b)>=0);}
    public boolean key(int key){
        if(!modal())return false;
        if(key==256){
            if(open)clear();
            else{open=true;placing="";canvas=false;}
        }
        return true;
    }
    public boolean press(double a,double b,int btn){
        if(open){
            if(btn==1)clear();
            else if(canvas)ui.click(a-x,b-y,btn);
            return true;
        }
        if(!placing.isEmpty()){
            if(btn==2)return false;
            if(btn==0){
                if(a<x||b<y||a>=x+visible||b>=y+h-20)return true;
                var pt=view.screenToWorld(a,b,x,y,w,h);
                if(pt==null)return true;
                var at=BlockPos.containing(pt);
                request("land",placing+"|"+at.getX()+"|"+at.getZ(),1);
            }
            open=true;placing="";canvas=false;
            return true;
        }
        if(!painting||btn>1)return false;
        int i=button(a,b)?0:hit(a,b);
        if(i<0||i>=nodes.size())return false;
        select(i);
        return true;
    }

    public void draw(GuiGraphics g,Font font,int mx,int my,int x,int y,int w,int h,int visible,boolean interactive){
        this.x=x;this.y=y;this.w=w;this.h=h;this.visible=visible;
        count=0;painting=interactive;
        if(open){
            g.pose().pushPose();
            try{
                g.pose().translate(x,y,300);
                ui.begin(g,w,h,mx-x,my-y,"后勤指挥","LOGISTICS    /    RTS","返回",this::clear);
                int index=index();
                ui.label(264,11,160,detail.getString("name"),AQUA);
                ui.button(429,6,58,18,"定位",JADE,false,index<0?null:()->{
                    var site=nodes.getCompound(index());
                    view.center(site.getDouble("x"),site.getDouble("z"));clear();
                });
                ui.button(492,6,99,18,"基地 "+(index+1)+"/"+nodes.size()+"  ›",JADE,false,nodes.size()<2?null:()->select((index()+1)%nodes.size()));
                String tip=detail.isEmpty()?"正在核对基地库存…":panel.draw(ui,detail,this::request,()->{
                    placing=panel.unit;open=canvas=false;
                });
                ui.label(12,318,576,Util.getMillis()<until?notice:tip,Util.getMillis()<until?GOLD:MUTED);
                ui.end();canvas=true;
            }finally{g.pose().popPose();}
            return;
        }
        if(!placing.isEmpty()){
            String msg="左击海岸或当前战役城市投送   /   右击取消";
            g.fill(x+4,y+32,x+Math.min(w-3,12+font.width(msg)),y+50,DARK);
            g.drawString(font,font.plainSubstrByWidth(msg,visible-16),x+8,y+37,GOLD,false);
            return;
        }
        if(!interactive)return;
        g.pose().pushPose();
        try{
            g.pose().translate(0,0,95);
            for(int i=0;i<nodes.size()&&count<hitX.length;i++){
                var p=nodes.getCompound(i);
                view.worldToScreenF(p.getDouble("x"),p.getDouble("z"),x,y,w,h,screen);
                int px=Math.round(screen[0]),py=Math.round(screen[1]);
                if(px<x+9||px>=x+visible-9||py<y+32||py>=y+h-31 || (px<x+47 && py<y+139))continue;
                hitX[count]=px;hitY[count]=py;hitRow[count++]=i;
                boolean sea=p.getBoolean("sea"),field=p.getBoolean("field");
                int ink=!p.getBoolean("ready")?MUTED:sea?BLUE:field?GOLD:MINT;
                g.fill(px-8,py-7,px+9,py+8,DARK);
                if(sea){
                    g.fill(px-6,py+1,px+7,py+3,ink);g.fill(px-4,py+3,px+5,py+5,ink);
                    g.fill(px-5,py-2,px+4,py,ink);g.fill(px+1,py-5,px+4,py-2,ink);
                }else if(field){
                    g.fill(px-4,py-5,px-2,py+6,ink);g.fill(px-2,py-5,px+6,py,ink);
                }else{
                    g.renderOutline(px-5,py-5,11,11,ink);g.fill(px-2,py-2,px+3,py+3,ink);
                }
            }
            if(!nodes.isEmpty()){
                g.fill(x+6,y+112,x+47,y+131,DARK);
                g.renderOutline(x+6,y+112,41,19,button(mx,my)?GOLD:LINE);
                g.drawString(font,"后勤",x+15,y+117,MINT,false);
            }
            int i=hit(mx,my);
            if(i>=0){
                String name=nodes.getCompound(i).getString("name")+"  /  库存与调拨";
                int len=Math.min(visible-10,font.width(name)+10);
                int left=Math.max(x+2,Math.min(mx+10,x+visible-len-2));
                g.fill(left,my-20,left+len,my-4,DARK);
                g.drawString(font,font.plainSubstrByWidth(name,len-8),left+4,my-16,PAPER,false);
            }
        }finally{g.pose().popPose();}
    }
}
