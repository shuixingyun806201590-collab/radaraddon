package com.yourname.radaraddon.eventplatform.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import java.util.function.Supplier;
import java.util.function.BooleanSupplier;

import static com.yourname.radaraddon.eventplatform.client.TacticalUiKit.*;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.text;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.center;
import static com.yourname.radaraddon.eventplatform.client.EventStyle.fit;

final class EventButton extends AbstractButton {
    private final Runnable press;
    private final int color;
    private final Supplier<String> label;
    private final boolean selected;

    private int style,badge;
    private BooleanSupplier toggle;
    EventButton tab(int n) { style=1; badge=n; return this; }
    EventButton primary() { style=2; return this; }
    EventButton thumbnail() { style=4; return this; }
    EventButton preset() { style=3; return this; }
    EventButton toggle(BooleanSupplier value) { toggle=value; return this; }

    EventButton(int x, int y, int w, int h, Supplier<String> label, int color, boolean selected, Runnable press) {
        super(x,y,w,h,Component.literal(label.get()));
        this.label=label;
        this.press=press;
        this.color=color;
        this.selected=selected;
        active=press!=null;
    }

    @Override public void onPress() { if (active) press.run(); }
    @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }

    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial) {
        boolean hover=active && isHoveredOrFocused();
        int x=getX(), y=getY(), ink=active ? color : DIM;
        var f=Minecraft.getInstance().font;
        int mid=x+width/2, row=y+(height-8)/2;
        String title=label.get();
        if (toggle!=null) {
            if (hover) g.fill(x,y,x+width,y+height,EDGE);
            text(g,f,fit(f,title,width-38),x+5,row,active?TEXT:MUTED);
            drawToggleSwitch(g,x+width-28,y+(height-12)/2,toggle.getAsBoolean(),active);
            return;
        }
        if (style==4) {
            if (hover) g.fill(x,y,x+width,y+height,0x14ffffff);
            if (selected) g.fill(x,y+height-2,x+width,y+height,GOLD);
            center(g,f,fit(f,title,width-6),mid,y+height-14,selected || hover?TEXT:0xffb6b9bc);
            return;
        }
        if (style==1) {
            if (selected) g.fill(x+3,y+height-2,x+width-3,y+height,GOLD);
            if (badge>0) {
                String n=badge>99?"99+":String.valueOf(badge);
                int w=f.width(n)+6;
                pill(g,x+width-w,row-2,w,12,GOLD);
                center(g,f,n,x+width-w/2,row,INK);
                mid-=w/2;
                title=fit(f,title,width-w-2);
            }
            ink=selected || hover ? TEXT : active?0xffabb0b6:DIM;
        } else if (style==2) {
            drawPrimaryBtn(g,x,y,width,height,active?ink:0xff34383e,hover);
            ink=!active?MUTED:color==GOLD?INK:TEXT;
        } else {
            if (style==3) pill(g,x,y,width,height,hover?0xff41464c:0xff2b3036);
            else drawGhostBtn(g,x,y,width,height,hover,selected);
            if (hover || selected || (active && (color==MUTED || style==3))) ink=TEXT;
        }
        center(g,f,fit(f,title,width-4),mid,row,ink);
    }
}
