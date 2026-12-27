package com.yourname.radaraddon.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import com.yourname.radaraddon.campaign.DispatchEdition;
import java.util.Locale;

/** Fixed, preprinted 16:10 photographs. The resource manager owns all textures and their nearest-neighbour sampler settings. */
final class FieldDispatchPlate {
    private static final ResourceLocation[] PHOTOS=new ResourceLocation[DispatchEdition.PLATES];
    static {
        for(int i=0;i<PHOTOS.length;i++) PHOTOS[i]=new ResourceLocation("radaraddon",
                String.format(Locale.ROOT,"textures/gui/dispatch/%02d.png",i+1));
    }

    void blit(GuiGraphics g,int plate,int x,int y,int width,int height) {
        if(width<=0 || height<=0) return;
        if(plate<1 || plate>PHOTOS.length) plate=1;
        g.blit(PHOTOS[plate-1],x,y,width,height,0f,0f,176,110,176,110);
    }
}
