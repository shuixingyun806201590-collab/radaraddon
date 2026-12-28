package com.yourname.radaraddon.factory.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;

/** Hit targets use the same centered transform as their drawing surface. */
final class ConsoleCanvas {
    static final int W=600,H=336, BASE=0xff0c1618, DARK=0xff071b19, CARD=0xff101f22, WELL=0xff0c2824,
            MINT=0xff61ffc4, AQUA=0xff76ffce, GOLD=0xffffce64, JADE=0xff65dbaf, BLUE=0xff75baff, RED=0xfff68972,
            PAPER=0xffd5ffef, MUTED=0xff88bba9, LINE=0xff235744;
    private record Hit(int x,int y,int w,int h,Runnable action) {
        boolean contains(double a,double b) { return a>=x && b>=y && a<x+w && b<y+h; }
    }
    private final int canvasWidth,canvasHeight;
    ConsoleCanvas() { this(W,H); }
    ConsoleCanvas(int width,int height) { canvasWidth=width; canvasHeight=height; }
    private final List<Hit> hits=new ArrayList<>();
    final Font font=Minecraft.getInstance().font;
    private GuiGraphics g;
    private float scale,ox,oy;
    int mx,my;
    double x(double px) { return (px-ox)/scale; }
    double y(double py) { return (py-oy)/scale; }
    void begin(GuiGraphics gui,int w,int h,int mouseX,int mouseY,String title,String type,String navigation,Runnable back) {
        hits.clear();
        g=gui;
        scale=Math.min((float)w/canvasWidth,(float)h/canvasHeight);
        ox=(w-scale*canvasWidth)*.5f; oy=(h-scale*canvasHeight)*.5f;
        mx=(int)Math.floor(x(mouseX)); my=(int)Math.floor(y(mouseY));
        g.fill(0,0,w,h,DARK);
        g.pose().pushPose();
        g.pose().translate(ox,oy,0); g.pose().scale(scale,scale,1);
        fill(0,0,canvasWidth,canvasHeight,BASE);
        button(9,6,58,18,navigation,MINT,false,back);
        fill(75,8,3,15,MINT);
        label(85,11,48,title,PAPER);
        label(135,11,139,type,MUTED);
        fill(9,29,canvasWidth-18,1,LINE);
    }
    void end() { g.pose().popPose(); g=null; }
    boolean click(double x,double y,int button) {
        if(button!=0 || scale<=0) return false;
        for(int i=hits.size()-1;i>=0;i--) {
            Hit hit=hits.get(i);
            if(hit.contains(x(x),y(y))) { hit.action.run(); return true; }
        }
        return false;
    }
    void fill(int x,int y,int w,int h,int color) { g.fill(x,y,x+w,y+h,color); }
    void card(int x,int y,int w,int h,int color) {
        fill(x,y,w,h,color);
        fill(x+1,y+1,w-2,h-2,CARD);
    }
    boolean over(int x,int y,int w,int h) { return mx>=x && mx<x+w && my>=y && my<y+h; }
    void hit(int x,int y,int w,int h,Runnable action) {
        if(action!=null) hits.add(new Hit(x,y,w,h,action));
    }
    void button(int x,int y,int w,int h,String label,int ink,boolean active,Runnable action) {
        boolean hover=action!=null && over(x,y,w,h);
        int color=action==null?MUTED:ink;
        fill(x,y,w,h,hover||active?color:LINE);
        fill(x+1,y+1,w-2,h-2,active?color:hover?WELL:DARK);
        String text=fit(label,w-4);
        g.drawString(font,text,x+(w-font.width(text))/2,y+(h-8)/2,active?DARK:color,false);
        hit(x,y,w,h,action);
    }
    String fit(String s,int width) {
        return font.width(s)<=width?s:font.plainSubstrByWidth(s,Math.max(0,width-font.width("…")))+"…";
    }
    void label(int x,int y,int w,String text,int color) { g.drawString(font,fit(text,w),x,y,color,false); }
    /** Oversized rack models can extend past a vanilla slot. Clip in screen coordinates. */
    void item(int x,int y,int size,ItemStack stack) {
        g.enableScissor(Math.round(ox+x*scale),Math.round(oy+y*scale),
                Math.round(ox+(x+size)*scale),Math.round(oy+(y+size)*scale));
        g.pose().pushPose();
        try {
            g.pose().translate(x+size*.5f,y+size*.5f,0);
            float zoom=size/34f;
            g.pose().scale(zoom,zoom,zoom);
            g.renderItem(stack,-8,-8);
        } finally {
            g.pose().popPose();
            g.disableScissor();
        }
    }
    void compact(int x,int y,int w,String text,int color) {
        int size=font.width(text);
        if (size<=w) { label(x,y,w,text,color); return; }
        g.pose().pushPose();
        try {
            g.pose().translate(x,y,0);
            g.pose().scale((float)w/size,1,1);
            g.drawString(font,text,0,0,color,false);
        } finally { g.pose().popPose(); }
    }
    void bar(int x,int y,int w,int h,double value,int color) {
        fill(x,y,w,h,LINE);
        int n=(int)Math.round(w*Mth.clamp(value,0,1));
        if(n>0) fill(x,y,n,h,color);
    }
}
