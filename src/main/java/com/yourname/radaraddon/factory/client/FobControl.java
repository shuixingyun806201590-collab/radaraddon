package com.yourname.radaraddon.factory.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import static com.yourname.radaraddon.client.screen.RadarGuiTheme.*;

/** Unscaled COP controls. Coordinates are also used for input, including clipped scrolling rows. */
record FobControl(int x,int y,int w,int h,String text,int color,Runnable action) {
    boolean hit(double mx,double my){
        return mx>=x&&mx<x+w&&my>=y&&my<y+h;
    }
    void draw(GuiGraphics g,Font font,int mx,int my){
        boolean hover=action!=null&&hit(mx,my);
        boolean selected=color==C_ACCENT;
        int tint=action==null?0xFF88958E:hover?0xFFF0FFF5:color;
        drawRoundedRect(g,x,y,w,h,action==null?C_BTN_DISABLED:hover?C_BTN_HOVER:selected?C_BTN_SELECTED:C_BTN,
                hover?tint:selected?C_ACCENT_DIM:C_BORDER);
        if(selected&&action!=null)g.fill(x+1,y+2,x+3,y+h-2,C_ACCENT);
        String s=fit(font,text,w-6);
        g.drawString(font,s,x+(w-font.width(s))/2,y+(h-8)/2,tint,false);
    }
    static String fit(Font font,String text,int width){
        if(font.width(text)<=width)return text;
        return font.plainSubstrByWidth(text,Math.max(0,width-font.width("…")))+"…";
    }
}
