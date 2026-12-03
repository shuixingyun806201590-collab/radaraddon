package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.weather.WeatherTimeline;
import com.yourname.radaraddon.weather.net.WeatherSnapshotPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Main-thread snapshot; simulation uses vanilla's server-synchronised game time, never wall-clock age. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class WeatherClientState {
    private static final WeatherTimeline TIMELINE=new WeatherTimeline();
    private static ClientLevel world;
    private static WeatherSnapshotPacket pending;
    private static boolean synchronised;
    private WeatherClientState(){}
    public static void receive(WeatherSnapshotPacket packet){pending=packet;refresh();}
    private static void refresh(){
        var level=Minecraft.getInstance().level;
        if(world!=level){TIMELINE.clear();synchronised=false;world=level;}
        if(level!=null && pending!=null && pending.dimension().equals(level.dimension().location())){
            TIMELINE.replace(pending.impulses());pending=null;synchronised=true;
        }
    }
    public static WeatherTimeline timeline(){refresh();return TIMELINE;}
    public static boolean ready(){refresh();return synchronised;}
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){if(event.phase==TickEvent.Phase.END)refresh();}
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){world=null;pending=null;synchronised=false;TIMELINE.clear();}
}
