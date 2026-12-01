package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Server-confirmed power; visible both in the scope and from the crew orbit camera. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CrewRadarHud {
    private CrewRadarHud() {}
    @SubscribeEvent public static void render(RenderGuiEvent.Post event) {
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.screen!=null || mc.options.hideGui || !CrewGunView.statusFresh()
            || !(mc.player.getVehicle() instanceof CrewSeatEntity seat)
            || (seat.seatRole()!=CrewSeatAssign.ROLE_GUNNER && seat.seatRole()!=CrewSeatAssign.ROLE_COMMANDER)) return;
        var status=CrewGunView.status();
        if((status.controls & CrewGunStatusPacket.C_RADAR)==0) return;
        boolean on=(status.controls & CrewGunStatusPacket.C_RADAR_ON)!=0;
        var g=event.getGuiGraphics();
        var text=Component.translatable("crew.radaraddon.radar_key",CrewGunKeys.RADAR.getTranslatedKeyMessage(),
            Component.translatable(on?"crew.radaraddon.on":"crew.radaraddon.off"));
        int x=g.guiWidth()-mc.font.width(text)-10;
        g.fill(x-4,8,g.guiWidth()-6,23,0xD0212827);
        g.drawString(mc.font,text,x,11,on?0xFF91C6A1:0xFFADB3B0,false);
        var f=CrewRadarClient.frame();
        Component detail=f==null?Component.translatable("crew.radaraddon.weapon_wait"):
            Component.translatable("crew.radaraddon.radar_hud",Component.translatable("crew.radaraddon.radar_state."+f.state()),
                f.total(),Component.translatable("crew.radaraddon.radar_phase."+f.phase()));
        String line=mc.font.plainSubstrByWidth(detail.getString(),Math.max(80,g.guiWidth()/2-20));
        g.drawString(mc.font,line,g.guiWidth()-mc.font.width(line)-10,27,0xC3D6C6,false);
        var hint=Component.translatable("crew.radaraddon.radar_panel_hint",CrewGunKeys.RADAR.getTranslatedKeyMessage());
        g.drawString(mc.font,hint,g.guiWidth()-mc.font.width(hint)-10,39,0x9DA9A4,false);
    }
}
