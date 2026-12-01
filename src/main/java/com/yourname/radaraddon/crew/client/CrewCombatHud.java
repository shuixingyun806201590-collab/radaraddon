package com.yourname.radaraddon.crew.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.List;
import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.vs2.VsPhysics;

/** Two compact edge panels; centre reticles and the native EO/flight displays retain their own space. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CrewCombatHud {
    private CrewCombatHud() {}
    static long ship() {
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || !mc.player.isAlive() || mc.player.isSpectator()
            || !(mc.player.getVehicle() instanceof CrewSeatEntity seat) || seat.seatCell()==null
            || (seat.seatRole()!=CrewSeatAssign.ROLE_GUNNER && seat.seatRole()!=CrewSeatAssign.ROLE_COMMANDER))return -1;
        var ship=VsPhysics.shipAt(mc.level,seat.seatCell());return ship==null?-1:VsPhysics.shipId(ship);
    }
    public static boolean visible() {
        var mc=Minecraft.getInstance();
        return mc.screen==null && !mc.options.hideGui && !CrewOpticalClient.inputOwned() && ship()>=0;
    }
    @SubscribeEvent public static void render(RenderGuiEvent.Post event) {
        if(!visible())return;
        var g=event.getGuiGraphics();var s=CrewGunView.status();var list=CrewWeaponsClient.list();
        var keys=Component.translatable("crew.radaraddon.weapon_keys",CrewGunKeys.WEAPONS.getTranslatedKeyMessage(),CrewGunKeys.NEXT_WEAPON.getTranslatedKeyMessage());
        if(!CrewGunView.statusFresh() || s==null || s.shipId!=ship()) {
            CrewCombatCards.waiting(g,keys);return;
        }
        if(list==null || list.ship()!=s.shipId || list.epoch()!=s.weaponEpoch) { CrewCombatCards.waiting(g,keys);return; }
        if(g.guiWidth()>=300 && g.guiHeight()>=224) {
            CrewCombatCards.weapon(g,s,list,Minecraft.getInstance().level.getGameTime());
            CrewCombatCards.sensors(g,s,list,CrewRadarClient.frame(),CrewIrClient.state(),CrewArmClient.state());return;
        }
        panel(g,CrewCombatPanel.weapon(s,list,keys),false);
        panel(g,CrewCombatPanel.sensors(s,list,CrewRadarClient.frame(),CrewIrClient.state(),CrewArmClient.state(),
            CrewGunKeys.RADAR.getTranslatedKeyMessage(),CrewGunKeys.IR_SEARCH.getTranslatedKeyMessage(),CrewGunKeys.ARM_NEXT.getTranslatedKeyMessage()),true);
    }
    static void panel(GuiGraphics g,List<CrewCombatLine> rows,boolean right) {
        if(rows.isEmpty())return;
        var mc=Minecraft.getInstance();int width=Math.min(250,(g.guiWidth()-48)/2);
        if(width<50)return;
        int step=mc.font.lineHeight+5,available=Math.max(0,g.guiHeight()-116);
        int count=Math.min(rows.size(),Math.max(0,(available-10)/step));
        if(count==0)return;
        int x=right?g.guiWidth()-6-width:6,y=7,height=10+step*count;
        g.fill(x,y,x+width,y+height,0xD0212827);g.fill(x,y,x+2,y+height,0xFF6B8274);
        for(int i=0;i<count;i++) {
            var row=rows.get(i);int top=y+5+i*step;
            String text=clip(mc.font,row.text().getString(),width-12);
            g.drawString(mc.font,text,x+6,top,row.color(),false);
            if(row.meter()>=0 && Float.isFinite(row.meter())) {
                int meterWidth=width-12;g.fill(x+6,top+mc.font.lineHeight+1,x+6+meterWidth,top+mc.font.lineHeight+3,0xFF48534D);
                g.fill(x+6,top+mc.font.lineHeight+1,x+6+Math.round(meterWidth*Math.min(1,row.meter())),top+mc.font.lineHeight+3,row.color());
            }
        }
    }
    private static String clip(net.minecraft.client.gui.Font font,String text,int width) {
        return font.width(text)<=width?text:font.plainSubstrByWidth(text,Math.max(0,width-font.width("…")))+"…";
    }
    /** Scope-specific zero/range/aim-mode footer stays at the lower edge, below the combat cards. */
    static void footer(GuiGraphics g,Component text,int line) {
        var mc=Minecraft.getInstance();int max=Math.max(0,(g.guiWidth()-20)/2);
        g.drawString(mc.font,mc.font.plainSubstrByWidth(text.getString(),max),6,g.guiHeight()-12-line*(mc.font.lineHeight+3),CrewCombatPanel.DIM,false);
    }
}
