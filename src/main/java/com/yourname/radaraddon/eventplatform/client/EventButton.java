package com.yourname.radaraddon.eventplatform.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import java.util.function.Supplier;

import static com.yourname.radaraddon.eventplatform.client.EventStyle.*;

final class EventButton extends AbstractButton {
    private final Runnable press;
    private final int color;
    private final Supplier<String> label;
    private final boolean selected;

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
        box(g,x,y,width,height,hover ? alpha(ink,62) : selected ? alpha(ink,36) : 0xa6142330,
                selected || hover ? ink : active ? alpha(ink,100) : 0xff344655);
        if (selected) g.fill(x+1,y+1,x+3,y+height-1,ink);
        var f=Minecraft.getInstance().font;
        center(g,f,fit(f,label.get(),width-6),x+width/2,y+(height-8)/2,hover ? TEXT : ink);
    }
}
