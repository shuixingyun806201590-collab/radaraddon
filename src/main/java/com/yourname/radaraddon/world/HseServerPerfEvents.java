package com.yourname.radaraddon.world;

import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** All-dimension server event window; observes only, never requests chunks. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class HseServerPerfEvents {
    private static final boolean ENABLED=Boolean.getBoolean("radar.hse.perfAudit");
    private static final HsePerfWindow WINDOW=new HsePerfWindow(1200);
    private static long began;
    private static boolean active;
    private HseServerPerfEvents(){}
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void start(TickEvent.ServerTickEvent event){
        if(ENABLED && event.phase==TickEvent.Phase.START){
            WINDOW.discardPending();began=System.nanoTime();active=true;
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void end(TickEvent.ServerTickEvent event){
        if(ENABLED && event.phase==TickEvent.Phase.END && active){
            WINDOW.sample(System.nanoTime()-began);active=false;
        }
    }
    private static void observe(Object level,int kind){
        if(ENABLED && active && level instanceof ServerLevel sl && sl.getServer().isSameThread())WINDOW.event(kind);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void join(EntityJoinLevelEvent e){observe(e.getLevel(),0);}
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void leave(EntityLeaveLevelEvent e){observe(e.getLevel(),1);}
    @SubscribeEvent public static void load(ChunkEvent.Load e){observe(e.getLevel(),2);}
    @SubscribeEvent public static void unload(ChunkEvent.Unload e){observe(e.getLevel(),3);}
    @SubscribeEvent public static void stop(ServerStoppedEvent e){WINDOW.clear();active=false;}
    public static void reset(){WINDOW.clear();active=false;}
    public static String report(){return ENABLED?WINDOW.report():"off; enable -Dradar.hse.perfAudit=true";}
}
