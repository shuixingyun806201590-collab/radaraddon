package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;

/** Read-only server picture, discarded off the actual crew seat or after a missing heartbeat. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CrewRadarClient {
    private CrewRadarClient() {}
    private static CrewRadarFramePacket frame;
    private static net.minecraft.world.level.Level world;
    private static long at=Long.MIN_VALUE/2;
    public static CrewRadarFramePacket frame() {
        var mc=Minecraft.getInstance();
        return frame!=null && frame.ship()==CrewWeaponsClient.ship() && mc.level!=null && mc.level==world
            && mc.level.getGameTime()>=at && mc.level.getGameTime()-at<=20?frame:null;
    }
    public static void receive(CrewRadarFramePacket p) {
        if(p.ship()!=CrewWeaponsClient.ship()) return;
        frame=p;world=Minecraft.getInstance().level;at=Minecraft.getInstance().level.getGameTime();
        if(Minecraft.getInstance().screen instanceof CrewRadarScreen screen) screen.update(p);
    }
    public static void request(int action,long target,int page) {
        long ship=CrewWeaponsClient.ship();var f=frame();if(ship<0 || action!=CrewRadarActionPacket.QUERY&&f==null) return;
        CrewNetwork.sendToServer(new CrewRadarActionPacket(ship,f==null?0:f.epoch(),f==null?0:f.revision(),action,target,page));
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END) return;
        boolean next=false,lock=false;
        while(CrewGunKeys.RADAR_NEXT.consumeClick()) next=true;
        while(CrewGunKeys.RADAR_LOCK.consumeClick()) lock=true;
        var mc=Minecraft.getInstance();var f=frame();
        if(CrewWeaponsClient.ship()<0) { frame=null;return; }
        if(mc.screen!=null || CrewOpticalClient.inputOwned() || f==null) return;
        if(lock) request(f.locked()!=0?CrewRadarActionPacket.UNLOCK:CrewRadarActionPacket.LOCK,0,f.page());
        else if(next) request(CrewRadarActionPacket.NEXT,0,f.page());
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { frame=null;world=null;at=Long.MIN_VALUE/2; }
}
