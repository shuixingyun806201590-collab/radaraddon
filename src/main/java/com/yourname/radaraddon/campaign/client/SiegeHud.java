package com.yourname.radaraddon.campaign.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

public final class SiegeHud {
    static final int OURS=0xff3f78b8,FOE=0xffc44348,NEUTRAL=0xff7e8792,GOLD=0xffd98a2b,
            TEXT=0xfff3f3ef,INK=0xd116191d;
    private SiegeHud(){}
    static void clearRings(){SiegeClient.loops.release();}

    public static void render(GuiGraphics g,int w,int h){
        var mc=Minecraft.getInstance();
        var t=SiegeClient.siege;
        var points=SiegeClient.points;
        if(t==null || mc.player==null || mc.options.hideGui || points.length==0)return;
        int here=t.contains("here")?t.getInt("here"):-1;
        if(here<0 && Math.hypot(mc.player.getX()-t.getInt("cx"),mc.player.getZ()-t.getInt("cz"))
                >Math.max(600,SiegeClient.cityRadius+240))return;
        var font=mc.font;
        int mid=w/2,half=Math.min(w/2-2,178),content=38+16*points.length,x=mid-content/2;
        int ours=SiegeClient.scoreOurs,foe=SiegeClient.scoreFoe;
        int cap=Math.max(1,Math.max(ours,foe)),bar=Math.max(0,half-content/2-37);
        long now=System.currentTimeMillis();
        g.fill(mid-half,4,mid+half,26,INK);
        g.fill(mid-half+5,13,mid-half+5+bar,17,0x553f78b8);
        g.fill(mid+half-5-bar,13,mid+half-5,17,0x55c44348);
        g.fill(mid-half+5,13,mid-half+5+bar*ours/cap,17,OURS);
        g.fill(mid+half-5-bar*foe/cap,13,mid+half-5,17,FOE);
        g.drawCenteredString(font,Integer.toString(ours),x-16,11,TEXT);
        g.drawCenteredString(font,Integer.toString(foe),x+content+16,11,TEXT);
        g.drawCenteredString(font,SiegeClient.timer,x+17,11,TEXT);
        x+=38;
        for(int i=0;i<points.length;i++,x+=16){
            var a=points[i];
            int col=a.contested()?((int)(194+61*Math.cos(now*.008))<<24)|(GOLD&0xffffff):a.color();
            g.fill(x,8,x+14,22,col);
            g.drawCenteredString(font,a.code(),x+7,11,TEXT);
            if(i==here)g.fill(x+3,23,x+11,24,TEXT);
        }
        if(here>=0 && here<points.length){
            var a=points[here];
            int end=mid+(int)Math.round(a.progress()*70);
            g.fill(mid-70,28,mid+70,32,INK);
            g.fill(Math.min(end,mid),28,Math.max(end,mid),32,end<mid?FOE:OURS);
            g.fill(mid,28,mid+1,32,TEXT);
            g.drawCenteredString(font,a.name()+"  友 "+t.getInt("hp")+" / 敌 "+t.getInt("he"),mid,33,TEXT);
        }
        if(now<SiegeClient.bannerUntil){
            int r=font.width(SiegeClient.banner)/2+6;
            g.fill(mid-r,42,mid+r,54,INK);
            g.drawCenteredString(font,SiegeClient.banner,mid,44,SiegeClient.bannerColor);
        }
    }

    static double[] circle(double cx, double cy, double r) {
        int n = 24;
        double[] p = new double[2 * n];
        for (int i = 0; i < n; i++) { double a = 2 * Math.PI * i / n; p[2 * i] = cx + Math.cos(a) * r; p[2 * i + 1] = cy + Math.sin(a) * r; }
        return p;
    }

    /** An arc from 12 o'clock covering frac of the circle, clockwise (players) or anticlockwise (enemy). */
    static double[] arc(double cx, double cy, double r, double frac, boolean anticlockwise) {
        int n = Math.max(2, (int) Math.ceil(32 * frac) + 1);
        double[] p = new double[2 * n];
        for (int i = 0; i < n; i++) {
            double a = -Math.PI / 2 + (anticlockwise ? -1 : 1) * 2 * Math.PI * frac * i / (n - 1);
            p[2 * i] = cx + Math.cos(a) * r;
            p[2 * i + 1] = cy + Math.sin(a) * r;
        }
        return p;
    }
}
