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
    }
}
