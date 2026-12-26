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
        bold=Math.max(1,Math.round(unit));
    }
    int px(double n) { return (int)Math.round(n*unit); }
    void fill(double x,double y,double right,double bottom,int color) {
        g.fill(px(x),px(y),px(right),px(bottom),color);
    }
    // Opaque silhouettes hide the plane behind a device. Batch rows with equal edges.
    void trapezoid(int top,int bottom,int left,int right,int baseLeft,int baseRight,int color) {
        int start=px(top), end=px(bottom), a=px(left), b=px(right);
        int step=end-start, dl=px(baseLeft)-a, dr=px(baseRight)-b;
        int row=start, l=a, r=b;
        for(int y=start+1;y<end;y++) {
            int x=a+dl*(y-start)/step, x2=b+dr*(y-start)/step;
            if(x==l && x2==r) continue;
            g.fill(l,row,r,y,color);
            row=y; l=x; r=x2;
        }
        if(row<end) g.fill(l,row,r,end,color);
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
    void bezel(int x,int y,int w,int h,int r,int col) {
        path(col,x+r,y,x+w-r,y,x+w,y+r,x+w,y+h-r,x+w-r,y+h,x+r,y+h,x,y+h-r,x,y+r,x+r,y);
    }
    void circle(double x,double y,double r,int col) {
        int n=r>45?72:r>15?40:16;
        double a=r,b=0;
        for(int i=1;i<=n;i++) {
            double f=i*(2*Math.PI/n),u=r*Math.cos(f),v=r*Math.sin(f);
            line(x+a,y+b,x+u,y+v,col); a=u;b=v;
        }
    }
    void label(String text,double x,double y,double size,int maxWidth,int color) {
        var font=Minecraft.getInstance().font;
        float scale=(float)Math.max(.81,size*unit/9);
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
