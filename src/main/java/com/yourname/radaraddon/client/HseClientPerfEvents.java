package com.yourname.radaraddon.client;

import com.yourname.radaraddon.world.HsePerfWindow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client-only frame interval/event observations, not packet latency or GPU timing. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class HseClientPerfEvents {
    private static final boolean ENABLED=Boolean.getBoolean("radar.hse.perfAudit");
    private static final HsePerfWindow WINDOW=new HsePerfWindow(4096);
    private static ClientLevel world;
    private static long previous;
    private static boolean anchored;
    private HseClientPerfEvents(){}
    private static void bind(ClientLevel level){
        if(world!=level){world=level;WINDOW.clear();anchored=false;}
    }
    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent event){
        if(!ENABLED || event.phase!=TickEvent.Phase.START)return;
        Minecraft mc=Minecraft.getInstance();
        if(!mc.isSameThread())return;
        bind(mc.level);
        if(mc.level==null || mc.isPaused()){anchored=false;WINDOW.discardPending();return;}
        long now=System.nanoTime();
        if(anchored)WINDOW.sample(now-previous);else WINDOW.discardPending();
        previous=now;anchored=true;
    }
    private static void observe(Object level,int kind){
        if(!ENABLED || !(level instanceof ClientLevel cl))return;
        Minecraft mc=Minecraft.getInstance();
        if(!mc.isSameThread() || mc.level!=cl || mc.isPaused())return;
        bind(cl);
        if(anchored)WINDOW.event(kind);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void join(EntityJoinLevelEvent e){observe(e.getLevel(),0);}
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void leave(EntityLeaveLevelEvent e){observe(e.getLevel(),1);}
    @SubscribeEvent public static void load(ChunkEvent.Load e){observe(e.getLevel(),2);}
    @SubscribeEvent public static void unload(ChunkEvent.Unload e){observe(e.getLevel(),3);}
    @SubscribeEvent public static void unloadLevel(LevelEvent.Unload e){
        if(ENABLED && e.getLevel()==world && Minecraft.getInstance().isSameThread())bind(null);
    }
    @SubscribeEvent public static void commands(RegisterClientCommandsEvent e){
        e.getDispatcher().register(Commands.literal("radar_hse_client").executes(c->{
            c.getSource().sendSuccess(()->Component.literal("[HSE] client frame intervals: "+(ENABLED?WINDOW.report():"off; enable -Dradar.hse.perfAudit=true")),false);
            return 1;
        }).then(Commands.literal("reset").executes(ctx->{
            WINDOW.clear();anchored=false;
            ctx.getSource().sendSuccess(()->Component.literal("[HSE] client observation window cleared"),false);
            return 1;
        })));
    }
}
