package com.yourname.radaraddon.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import java.util.Locale;

/** Fixed, preprinted 16:10 photographs. The resource manager owns all twenty textures. */
final class FieldDispatchPlate {
    private static final ResourceLocation[] PHOTOS=new ResourceLocation[20];
    static {
        for(int i=0;i<PHOTOS.length;i++) PHOTOS[i]=new ResourceLocation("radaraddon",
                String.format(Locale.ROOT,"textures/gui/dispatch/%02d.png",i+1));
    }

    void blit(GuiGraphics g,int plate,int x,int y,int width,int height) {
        if(width<=0 || height<=0) return;
        float aspect=width/(float)height;
        int u=Math.max(1,Math.min(640,Math.round(400*aspect)));
        int v=Math.max(1,Math.min(400,Math.round(640/aspect)));
        g.blit(PHOTOS[plate-1],x,y,width,height,(640-u)/2f,(400-v)/3f,u,v,640,400);
    }
}
