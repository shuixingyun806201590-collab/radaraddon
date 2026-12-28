package com.yourname.radaraddon.client.worldmap;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Command map-only artwork. Coordinates are GUI pixels, including the hit boxes. */
public final class RadioMapChrome {
    static final int INK=0xff091310, EDGE=0xff30453d, GREEN=0xff79f49f, WHITE=0xffdfebe4,
        GRAY=0xffa4b9b0, FADE=0xff688176, SELECT=0xff193c2b, GOLD=0xffffc968;
    static final int RAW=1, RELIEF=2, PLUS=3, MINUS=4, CENTER=5, GRID=6, OPEN=7;
    private static final String[] TIPS={"","原色地图  M","战术地图  M","放大","缩小","定位选中单位","坐标网格","展开单位栏"};
    // Nine-pixel glyphs keep their edges at every Minecraft GUI scale.
    private static final int[][] ICONS={
        {124,130,313,68,16,40,40,124,130}, // antenna
        {511,257,261,289,337,393,261,257,511},
        {28,34,73,149,165,293,265,242,12},
        {0,16,16,16,254,16,16,16,0},
        {0,0,0,0,254,0,0,0,0},
        {455,257,313,68,68,68,313,257,455},
        {511,273,273,273,511,273,273,273,511},
        {0,8,16,32,64,32,16,8,0},
        {0,136,68,34,17,34,68,136,0},
        {0,63,3,5,9,17,33,64,128},
        {16,108,257,273,273,130,130,68,56},
        {257,146,124,68,0,68,124,146,257},
        {0,32,64,254,65,33,1,0,0},
        {0,0,1,2,132,72,48,0,0},
        {16,16,56,56,124,124,238,198,130}
    };
    static void icon(GuiGraphics g,int id,int x,int y,int col){
        int j=0;
        for(int row:ICONS[id]){
            for(int i=0;i<9;){
                if((row&(256>>i))==0){i++;continue;}
                int start=i++;
                while(i<9 && (row&(256>>i))!=0)i++;
                g.fill(x+start,y+j,x+i,y+j+1,col);
            }
            j++;
        }
    }
    static void plate(GuiGraphics g,int x,int y,int w,int h){
        g.fill(x+1,y+2,x+w+2,y+h+2,0x48000000);
        g.fill(x,y,x+w,y+h,0xfa091310);
        g.renderOutline(x,y,w,h,EDGE);
    }
    static void brackets(GuiGraphics g,int a,int b,int c){
        brackets(g,a,b,11,9,c);
    }
    public static void brackets(GuiGraphics g,int a,int b,int rx,int ry,int c){
        for(int i=-1;i<=1;i+=2)for(int j=-1;j<=1;j+=2){
            int l=a+i*rx,t=b+j*ry;
            g.fill(i<0?l:l-4,t,i<0?l+5:l+1,t+1,c);
            g.fill(l,j<0?t:t-4,l+1,j<0?t+5:t+1,c);
        }
    }
    static void node(GuiGraphics g,int x,int y){
        for(int j=-8;j<=8;j++){
            int r=(int)Math.sqrt(72-j*j);
            g.fill(x-r,y+j,x+r+1,y+j+1,GOLD);
            if(Math.abs(j)<8){
                int a=(int)Math.sqrt(55-j*j);
                g.fill(x-a,y+j,x+a+1,y+j+1,0xff241d11);
            }
        }
    }
    private static int sw(int w){return w<220?34:46;}
    static int hit(double a,double b,int x,int y,int w,boolean open){
        double dx=a-x-6,dy=b-y-6;
        if(dx<0 || dy<0)return 0;
        if(dy<20){
            if(dx<sw(w)*2)return dx<sw(w)?RAW:RELIEF;
            if(!open && dx>=w-83 && dx<w-12)return OPEN;
        }
        if(dx<20 && dy>=25 && dy<101)return PLUS+(int)((dy-25)/19);
        return 0;
    }
    static void controls(GuiGraphics g,Font f,int x,int y,int w,boolean open,boolean relief,boolean grid,int count,int selected,int hot){
        int l=x+6,t=y+6,d=sw(w);
        plate(g,l,t,2*d,20);
        for(int i=0;i<2;i++){
            boolean on=(i==1)==relief;
            int color=hot==i+1?GOLD:on?GREEN:GRAY,k=l+i*d;
            if(on)g.fill(k+2,t+2,k+d-2,t+18,SELECT);
            if(d>35)icon(g,i+1,k+6,t+5,color);
            String s=i==0?"原色":"战术";
            g.drawString(f,s,k+(d+(d>35?11:0)-f.width(s))/2,t+6,color,false);
        }
        plate(g,l,t+25,20,76);
        for(int i=PLUS;i<=GRID;i++){
            int k=t+25+19*(i-PLUS);
            if(hot==i)g.fill(l+1,k+1,l+19,k+18,SELECT);
            if(i!=PLUS)g.fill(l+1,k,l+19,k+1,EDGE);
            icon(g,i,l+6,k+5,hot==i?GOLD:i==GRID&&grid?GREEN:WHITE);
        }
        if(!open){
            int k=x+w-77;
            plate(g,k,t,71,20);
            String text=(selected>0?"已选 "+selected:"单位 "+count);
            g.drawString(f,f.plainSubstrByWidth(text,46),k+8,t+6,hot==OPEN?GOLD:selected>0?GREEN:WHITE,false);
            icon(g,OPEN,k+54,t+5,GRAY);
        }
        if(hot>0){
            String s=TIPS[hot];
            int px=hot==OPEN?x+w-f.width(s)-15:l+25,py=t+(hot<PLUS || hot==OPEN?24:25+(hot-PLUS)*19);
            plate(g,px,py,f.width(s)+10,16);
            g.drawString(f,s,px+5,py+4,WHITE,false);
        }
    }
    static void marginalia(GuiGraphics g,Font f,int x,int y,int w,int h,int visible,WorldMapView v){
        if(visible<330 || h<275)return;
        double step=WorldMapPresentation.rulerMeters(v.pxPerBlock,96);
        if(step<=0)return;
        double left=v.camX-w*.5/v.pxPerBlock,top=v.camZ-h*.5/v.pxPerBlock;
        double px=step*v.pxPerBlock;
        int skip=(int)Math.ceil(68/px);
        for(double wx=Math.ceil(left/step)*step;wx<left+visible/v.pxPerBlock;wx+=step*skip){
            int a=x+(int)Math.round((wx-left)*v.pxPerBlock);
            if(a<x+106 || a>x+visible-90)continue;
            String s=Integer.toString((int)Math.round(wx));
            g.fill(a,y,a+f.width(s)+5,y+12,0x82081310);
            g.drawString(f,s,a+3,y+2,0xffb4c7ba,false);
        }
        for(double wz=Math.ceil(top/step)*step;wz<top+h/v.pxPerBlock;wz+=step*skip){
            int b=y+(int)Math.round((wz-top)*v.pxPerBlock);
            if(b<y+115 || b>y+h-56)continue;
            String s=Integer.toString((int)Math.round(wz));
            g.fill(x,b-12,x+f.width(s)+5,b,0x82081310);
            g.drawString(f,s,x+2,b-10,0xffb4c7ba,false);
        }
    }
    static void instruments(GuiGraphics g,Font f,int x,int y,int w,int h,WorldMapView v,int a,int b,String hint){
        int l=x+6,t=y+h-21;
        var at=v.screenToWorld(a,b,x,y,w,h);
        int wx=(int)Math.floor(at==null?v.camX:at.x),wz=(int)Math.floor(at==null?v.camZ:at.z);
        var engine=WorldMapEngine.INSTANCE;
        String alt=engine.heightKnownAt(wx,wz)?engine.heightAt(wx,wz)+" m":"--";
        String txt="X "+wx+"   Z "+wz+"   地高 "+alt;
        if(f.width(txt)+26>w)txt="X"+wx+"  Z"+wz+"  Y"+alt;
        if(f.width(txt)+26>w)txt=wx+"  "+wz+"  "+alt;
        int bar=Math.min(w-12,f.width(txt)+14);
        plate(g,l,t,bar,17);
        g.drawString(f,f.plainSubstrByWidth(txt,bar-10),l+6,t+4,WHITE,false);
        if(h>=240 && w>=230){
            double meters=WorldMapPresentation.rulerMeters(v.pxPerBlock,48);
            int len=(int)Math.round(meters*v.pxPerBlock);
            String scale=WorldMapPresentation.distance(meters);
            plate(g,l,t-24,34+Math.max(f.width(scale),len),21);
            icon(g,14,l+5,t-18,GREEN);
            g.drawString(f,"N",l+16,t-18,GRAY,false);
            g.drawString(f,scale,l+28,t-21,WHITE,false);
            g.fill(l+28,t-10,l+28+len,t-8,WHITE);
            g.fill(l+28+len/2,t-10,l+28+len,t-9,INK);
        }
        if(!hint.isEmpty()){
            String s=f.plainSubstrByWidth(hint,w-24);
            int px=x+w-16-f.width(s),py=t;
            if(px<l+bar+12){px=l+5;py=t-(h>=240 && w>=230?46:21);}
            plate(g,px-5,py,f.width(s)+10,17);
            g.drawString(f,s,px,py+4,GOLD,false);
        }else if(w>=bar+148){
            int k=x+w-134;
            plate(g,k,t,128,17);
            for(int i=0;i<3;i++){
                int px=k+6+41*i;
                if(i==1)for(int j=0;j<3;j++)g.fill(px+j*4,t+8,px+j*4+2,t+9,GOLD);
                else g.fill(px,t+8,px+11,t+9,i==0?0xff57aaff:0xff65c88a);
                g.drawString(f,i==0?"导航":i==1?"规划":"航迹",px+14,t+4,WHITE,false);
            }
        }
    }
}
