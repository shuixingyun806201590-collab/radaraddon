package com.yourname.radaraddon.eventplatform.client;

import com.yourname.radaraddon.client.GuiShaderSafeMesh;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

final class EventStyle {
    static final int TEXT = 0xffecf5fb, MUTED = 0xff9eb4c5, DIM = 0xff718998, EDGE = 0xff3c5666,
            CYAN = 0xff66e3eb, RED = 0xffff6164, BLUE = 0xff56bcff, GREEN = 0xff72e2af,
            GOLD = 0xffffc46b, DARK = 0xea0d1822, WELL = 0xce101f2b;

    private EventStyle() {}

    static String side(String team) {
        return "red".equals(team) ? "红方" : "blue".equals(team) ? "蓝方" : "观察者";
    }

    static int tint(String team) {
        return "red".equals(team) ? RED : "blue".equals(team) ? BLUE : MUTED;
    }

    static int alpha(int color, int a) { return (color & 0xffffff) | (Mth.clamp(a,0,255) << 24); }

    static void box(GuiGraphics g, int x, int y, int w, int h, int fill, int border) {
        g.fill(x,y,x+w,y+h,fill);
        g.renderOutline(x,y,w,h,border);
    }

    static void brackets(GuiGraphics g, int x, int y, int w, int h, int ink) {
        for (int i=0;i<4;i++) {
            int u = (i&1)==0 ? x : x+w-1;
            int v = (i&2)==0 ? y : y+h-1;
            g.fill(u,v,u+((i&1)==0 ? 6 : -5),v+1,ink);
            g.fill(u,v,u+1,v+((i&2)==0 ? 6 : -5),ink);
        }
    }

    static void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x-2,y-2,x+w+2,y+h+2,0x42081016);
        g.fillGradient(x,y,x+w,y+h,0xfa213543,0xf50d1822);
        g.renderOutline(x,y,w,h,EDGE);
        brackets(g,x+2,y+2,w-4,h-4,0xb072c4ce);
    }

    static void text(GuiGraphics g, Font f, String s, int x, int y, int ink) {
        g.drawString(f,s,x,y,ink,false);
    }

    static String fit(Font f, String s, int width) {
        return f.width(s)<=width ? s : f.plainSubstrByWidth(s, Math.max(1,width-f.width("…")))+"…";
    }

    static void center(GuiGraphics g, Font f, String s, int x, int y, int ink) {
        text(g,f,s,x-f.width(s)/2,y,ink);
    }

    static void right(GuiGraphics g, Font f, String s, int x, int y, int ink) {
        text(g,f,s,x-f.width(s),y,ink);
    }

    static void progress(GuiGraphics g, int x, int y, int w, double fraction, int ink) {
        g.fill(x,y,x+w,y+3,0xff263846);
        g.fill(x,y,x+(int)(w*Mth.clamp(fraction,0,1)),y+3,ink);
    }

    // Half-outline mirrored about the vertical centre of the two faction cards.
    private static final int[] GLYPH = {0,-24,3,-17,4,-5,18,5,19,11,4,6,3,14,9,19,9,22,0,19};
    static void insignia(GuiGraphics g, int x, int y, int rgb) {
        var buffer=GuiShaderSafeMesh.quads(g);
        var matrix=g.pose().last().pose();
        float r=(rgb>>16&255)/255f,b=(rgb&255)/255f,c=(rgb>>8&255)/255f;
        for (int mirror=-1;mirror<=1;mirror+=2) {
            for (int i=0;i<GLYPH.length-2;i+=2) {
                float ax=x+mirror*GLYPH[i], ay=y+GLYPH[i+1];
                float bx=x+mirror*GLYPH[i+2], by=y+GLYPH[i+3];
                float len=Mth.sqrt((bx-ax)*(bx-ax)+(by-ay)*(by-ay));
                float nx=(ay-by)/len,ny=(bx-ax)/len;
                for (int pass=0;pass<2;pass++) {
                    float half=(pass==0 ? 1.95f : .65f);
                    GuiShaderSafeMesh.quad(buffer,matrix,
                            ax+nx*half,ay+ny*half,bx+nx*half,by+ny*half,
                            bx-nx*half,by-ny*half,ax-nx*half,ay-ny*half,r,c,b,pass==0 ? .14f : 1f);
                }
            }
        }
        GuiShaderSafeMesh.quad(buffer,matrix,x-1,y-14,x-1,y+1,x+1,y+1,x+1,y-14,r,c,b,.65f);
    }
}
