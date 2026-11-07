package com.yourname.radaraddon.client.observer;

import com.yourname.radaraddon.client.screen.EcsUi;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;

/** Replay soft keys share the radar workstation palette and preserve vanilla input/narration. */
final class ReplayKey extends Button {
    private final BooleanSupplier selected;
    ReplayKey(Builder builder){this(builder,()->false);}
    ReplayKey(Builder builder,BooleanSupplier selected){super(builder);this.selected=selected;}
    @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt) {
        int x=getX(),y=getY(),w=getWidth(),h=getHeight();
        boolean lit=active&&selected.getAsBoolean(), hot=active&&isHoveredOrFocused();
        int edge=lit||hot?EcsUi.PHOS:active?EcsUi.PHOS_DIM:EcsUi.alpha(EcsUi.PHOS_DIM,90);
        g.fill(x,y,x+w,y+h,lit?0xff183d25:hot?0xff10291c:EcsUi.PANEL);
        EcsUi.frame(g,x,y,w,h,edge);
        if(lit)g.fill(x+2,y+h-3,x+w-2,y+h-1,EcsUi.PHOS);
        var font=Minecraft.getInstance().font;
        String title=font.plainSubstrByWidth(getMessage().getString(),Math.max(0,w-4));
        g.drawString(font,title,x+(w-font.width(title))/2,y+(h-8)/2,
                active?(lit||hot?EcsUi.PHOS:EcsUi.TEXT):EcsUi.MUTED,false);
    }
}
