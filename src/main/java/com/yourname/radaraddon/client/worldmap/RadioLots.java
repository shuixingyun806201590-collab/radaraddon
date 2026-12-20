package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.ai.coordination.HouseLot;
import com.yourname.radaraddon.client.RegionLink;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import java.util.*;
import static com.yourname.radaraddon.client.screen.RadarWorkstationUi.*;

/** One small area around the cursor. The server checks the selected column again on issue. */
final class RadioLots {
    private static final double MIN_SCALE=.125;
    private final WorldMapView view;
    private CompoundTag tile;
    private final List<int[]> shapes=new ArrayList<>();
    private int sent=-100,x,y,w,h;
    RadioLots(WorldMapView view){this.view=view;}
    int inset;
    void layout(int x,int y,int w,int h){this.x=x;this.y=y;this.w=w;this.h=h;}
    void tick(RegionLink link,int age,int a,int b,boolean query){
        if(link.lots!=tile){
            tile=link.lots;shapes.clear();
            for(var tag:tile.getList("lots",10))shapes.add(((CompoundTag)tag).getIntArray("shape"));
        }
        if(!query || age-sent<6 || b>=y+h-19 || view.pxPerBlock<MIN_SCALE)return;
        var point=view.screenToWorld(a,b,x,y,w,h);
        if(point==null)return;
        if(!tile.contains("lots") || Math.abs(point.x-tile.getInt("x"))>27 || Math.abs(point.z-tile.getInt("z"))>27
            || age-sent>=(tile.getBoolean("pending")?12:120)){
            link.buildings(BlockPos.containing(point));sent=age;
        }
    }
    int[] hit(BlockPos point){
        if(view.pxPerBlock>=MIN_SCALE)for(int[] shape:shapes)
            if(HouseLot.contains(shape,point.getX(),point.getZ()))return shape;
        return null;
    }
    private int[] pixel(double a,double b){return view.worldToScreen(a,b,x,y,w,h);}
    private void rect(GuiGraphics g,int l,int t,int r,int b,int color){
        l=Math.max(l,x);t=Math.max(t,y);r=Math.min(x+w-inset,r);b=Math.min(y+h-19,b);
        if(l<r && t<b)g.fill(l,t,r,b,color);
    }
    private boolean hostile;
    void occupied(GuiGraphics g,int[] lot){
        hostile=true;
        try{paint(g,lot);}finally{hostile=false;}
    }
    private void span(GuiGraphics g,int[] lot,int i,int j,int z){
        int[] a=pixel(i,z),b=pixel(j+1,z+1);
        int l=a[0],t=a[1],r=Math.max(l+1,b[0]),d=Math.max(t+1,b[1]);
        rect(g,l,t,r,d,hostile?0x64e64a38:0x565ce894);
        if(!hostile && view.pxPerBlock>=1.5){
            for(int row=Math.max(t,y);row<Math.min(d,y+h-19);row++){
                int first=Math.max(l,x);
                for(int px=first+Math.floorMod(-row-first,6);px<Math.min(r,x+w-inset);px+=6)
                    rect(g,px,row,px+1,row+1,0x6091f5ac);
            }
        }
        rect(g,l,t,l+1,d,hostile?0xffff6751:MIL_PHOS);rect(g,r-1,t,r,d,hostile?0xffff6751:MIL_PHOS);
        for(int k=i;k<=j;k++){
            int p=pixel(k,z)[0],q=Math.max(p+1,pixel(k+1,z)[0]);
            if(!HouseLot.contains(lot,k,z-1))rect(g,p,t,q,t+1,hostile?0xffff6751:MIL_PHOS);
            if(!HouseLot.contains(lot,k,z+1))rect(g,p,d-1,q,d,hostile?0xffff6751:MIL_PHOS);
        }
    }
    boolean draw(GuiGraphics g,Font f,int a,int b,boolean canEnter){
        var pos=view.screenToWorld(a,b,x,y,w,h);
        if(pos==null || b>=y+h-19)return false;
        int[] lot=hit(BlockPos.containing(pos));
        if(lot==null)return false;
        paint(g,lot);
        String label=canEnter?"右键进驻  ·  黄点为入口":"建筑  ·  选中步兵进驻";
        label=f.plainSubstrByWidth(label,w-inset-18);
        int left=Math.max(x+8,Math.min(a+12,x+w-inset-f.width(label)-7)),top=Math.max(y+5,Math.min(b-22,y+h-34));
        rect(g,left-6,top-3,left+f.width(label)+4,top+12,0xf8101418);
        rect(g,left-6,top-3,left-4,top+12,MIL_AMBER);
        g.drawString(f,label,left,top,canEnter?MIL_PHOS:MIL_TEXT,false);
        return true;
    }
    private void paint(GuiGraphics g,int[] lot){
        if(lot.length==6)for(int z=lot[3];z<=lot[5];z++)span(g,lot,lot[2],lot[4],z);
        else for(int i=6;i+2<lot.length;i+=3)span(g,lot,lot[i+1],lot[i+2],lot[i]);
        int[] door=pixel(lot[0]+.5,lot[1]+.5);
        rect(g,door[0]-3,door[1]-3,door[0]+4,door[1]+4,0xff101418);
        rect(g,door[0]-2,door[1]-2,door[0]+3,door[1]+3,MIL_AMBER);
    }
    // Use the received footprint only. A missing/expired shape never turns a roof colour into a building.
    void progress(GuiGraphics g,Font f,CompoundTag order,int number,String state){
        if(state.isBlank() || view.pxPerBlock<.5)return;
        int wx=order.getInt("x"),wz=order.getInt("z");
        int[] p=pixel(wx+.5,wz+.5);
        if(p[0]<x || p[0]>=x+w-inset || p[1]<y+20 || p[1]>y+h-38)return;
        int[] lot=hit(new BlockPos(wx,0,wz));
        int limit=x+w-inset;
        if(lot!=null)paint(g,lot);
        int min=p[1]<y+118?x+31:x+4;
        String label=number+" 班  "+state;
        int space=Math.max(limit-p[0]-20,p[0]-min-18);
        if(f.width(label)+12>space){
            int dot=label.indexOf(" · ");
            if(dot>0)label=label.substring(0,dot);
        }
        int width=f.width(label)+12;
        int l=p[0]+17+width<limit-2?p[0]+17:p[0]-17-width;
        if(l<min || l+width>=limit)return;
        RadioMapChrome.plate(g,l,p[1]-9,width,18);
        g.fill(l,p[1]-9,l+2,p[1]+9,RadioMapChrome.GREEN);
        g.drawString(f,label,l+6,p[1]-4,RadioMapChrome.GREEN,false);
    }
}
