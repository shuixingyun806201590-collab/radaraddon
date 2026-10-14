package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.client.MitlFlightRoster;
import com.yourname.radaraddon.client.display.MissileChaseFeedCapture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/** Read-only selected-seeker video. A small view never acquires manual steering authority. */
public final class EoSeekerPreview {
    private EoSeekerPreview(){}
    public static void draw(GuiGraphics g,int width,int height){
        var slot=MitlFlightRoster.selectedSlot();if(slot==null||width<480||height<270)return;
        var mc=Minecraft.getInstance();
        MissileChaseFeedCapture.requestSelected(slot);
        int size=Math.min(112,height/3),x=width-size-9,y=38;
        g.fill(x-2,y-2,x+size+2,y+size+14,0xEC071211);
        if(MissileChaseFeedCapture.selectedFrame(slot.uuid))
            g.blit(MissileChaseFeedCapture.textureLocation(),x,y,size,size,0f,320f,320,-320,320,320);
        else g.drawWordWrap(mc.font,net.minecraft.network.chat.Component.literal("导引头画面准备中\n远距可按 V 连接"),x+8,y+size/3,size-16,0xFFC1D6CA);
        g.drawString(mc.font,"选中弹 · "+(MitlFlightRoster.selectedIndex()+1)+"  [ ] 切换",x,y+size+3,0xFFD3E8DD,false);
    }
}
