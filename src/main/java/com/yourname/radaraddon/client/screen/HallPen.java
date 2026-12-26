package com.yourname.radaraddon.client.screen;

import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** Align rulings with framebuffer pixels, even at non-integral GUI scale. */
final class HallPen {
    final GuiGraphics g;
    final float unit;
    final int bold;

    HallPen(GuiGraphics g,HallCanvas c,double guiScale) {
        this.g=g;
        unit=(float)guiScale*c.scale();
        bold=Math.max(1,Math.round(unit*2));
    }
    int px(double n) { return (int)Math.round(n*unit); }
    void fill(double x,double y,double right,double bottom,int color) {
        g.fill(px(x),px(y),px(right),px(bottom),color);
    }
    void box(double l,double t,double r,double b,int color) {
        int x=px(l),y=px(t),u=px(r),v=px(b);
        g.fill(x,y,u+1,y+1,color);
        g.fill(x,v,u+1,v+1,color);
        g.fill(x,y+1,x+1,v,color);
        g.fill(u,y+1,u+1,v,color);
    }
    void line(double x,double y,double u,double v,int color) { stroke(x,y,u,v,color,1); }
    void strong(double x,double y,double u,double v,int color) { stroke(x,y,u,v,color,bold); }
    private void stroke(double x,double y,double u,double v,int color,int weight) {
        int a=px(x),b=px(y),dx=px(u)-a,dy=px(v)-b;
        if(dx==0 || dy==0) {
            g.fill(Math.min(a,a+dx),Math.min(b,b+dy),Math.max(a,a+dx)+weight,Math.max(b,b+dy)+weight,color);
            return;
        }
        var pose=g.pose();
        pose.pushPose();
        pose.translate(a+.5,b+.5,0);
        pose.mulPose(Axis.ZP.rotation((float)Math.atan2(dy,dx)));
        pose.translate(0,-.5,0);
        g.fill(0,0,(int)Math.ceil(Math.hypot(dx,dy)),weight,color);
        pose.popPose();
    }
    void path(int color,int... points) {
        for(int i=2;i+1<points.length;i+=2) line(points[i-2],points[i-1],points[i],points[i+1],color);
    }
    void ellipse(double x,double y,double rx,double ry,int col) {
        int n=rx>40?64:rx>15?36:16;
        double a=rx,b=0;
        for(int i=1;i<=n;i++) {
            double f=i*(2*Math.PI/n),u=rx*Math.cos(f),v=ry*Math.sin(f);
            line(x+a,y+b,x+u,y+v,col); a=u;b=v;
        }
    }
    void center(String text,double x,double y,double size,int maxWidth,int color) {
        var font=Minecraft.getInstance().font;
        float scale=(float)Math.max(.8,size*unit/9);
        double width=Math.min(maxWidth,font.width(text)*scale/unit);
        label(text,x-width*.5,y,size,maxWidth,color);
    }
    void label(String text,double x,double y,double size,int maxWidth,int color) {
        var font=Minecraft.getInstance().font;
        float scale=(float)Math.max(.8,size*unit/9);
        int width=(int)(maxWidth*unit/scale);
        if(width<4) return;
        if(font.width(text)>width) text=font.plainSubstrByWidth(text,Math.max(0,width-font.width("…")))+"…";
        var p=g.pose(); p.pushPose();
        p.translate(px(x),px(y),0); p.scale(scale,scale,1);
        g.drawString(font,text,0,0,color,false);
        p.popPose();
    }
    void corners(int x,int y,int r,int b,int d,int col) {
        for(int i=0;i<4;i++) {
            int l=(i&1)==0?x:r,t=i<2?y:b;
            strong(l,t,l+((i&1)==0?d:-d),t,col);
            strong(l,t,l,t+(i<2?d:-d),col);
        }
    }
}
