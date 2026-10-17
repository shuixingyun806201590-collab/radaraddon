package com.yourname.radaraddon.munition.runtime;

import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class MunitionEvents {
    private MunitionEvents() {}
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event) {
        if(event.phase==TickEvent.Phase.END && event.level instanceof ServerLevel sl
            && com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
            long t0 = System.nanoTime();
            MunitionRuntime.get(sl).tick();
            // #region agent log
            com.yourname.radaraddon.debug.TickOccupancyProbe.addMun(System.nanoTime() - t0);
            // #endregion
        }
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) {
        if(event.getLevel() instanceof ServerLevel sl) { MunitionRuntime r=MunitionRuntime.find(sl); if(r!=null)r.onLeave(event.getEntity()); }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if(event.getLevel() instanceof ServerLevel sl) {
            MunitionRuntime.clear(sl);
            com.yourname.radaraddon.ActiveMissileIndex.clearDimension(sl.dimension());
        }
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { MunitionRuntime.clearAll(); }
    @SubscribeEvent public static void chunkUnload(net.minecraftforge.event.level.ChunkEvent.Unload event) {
        if(event.getLevel() instanceof ServerLevel sl && com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
            if(event.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk chunk)
                com.yourname.radaraddon.munition.terrain.AmmoTerrainProvider.rememberUnloading(sl,chunk);
        }
    }
    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radar_munition").requires(s->s.hasPermission(2))
            .then(Commands.literal("status").executes(c->{
                ServerLevel sl = c.getSource().getLevel();
                String legacy = MunitionRuntime.get(sl).report() + "; " + MunitionServerTiming.report()
                                + "; " + com.yourname.radaraddon.WeaponFlightChunkSupport.report(sl);
                String munstat = com.yourname.radaraddon.munition.stress.MunitionStatusLine.line(sl);
                org.apache.logging.log4j.LogManager.getLogger("radaraddon/munition-stress").info(munstat);
                c.getSource().sendSuccess(() -> Component.literal(legacy + "\n" + munstat), false);
                return 1;
            }))
            .then(Commands.literal("reset_metrics").executes(c->{
                MunitionServerTiming.reset();
                MunitionRuntime.get(c.getSource().getLevel()).resetMetrics();
                com.yourname.radaraddon.munition.stress.MunitionSalvoQueue.resetFailed(c.getSource().getLevel());
                c.getSource().sendSuccess(()->Component.literal("诊断窗口已清空；弹药状态保持连续。"),false);
                return 1;
            }))
            .then(Commands.literal("prototype_on").executes(c->{MunitionRuntime.get(c.getSource().getLevel()).enabled(true);c.getSource().sendSuccess(()->Component.literal("本维度普通炸弹/无制导火箭原型已开启。未知地形回退会明确等待；全弹种与远距验收尚未完成。"),true);return 1;}))
            .then(Commands.literal("prototype_off").executes(c->{MunitionRuntime.get(c.getSource().getLevel()).enabled(false);c.getSource().sendSuccess(()->Component.literal("新弹恢复旧路径；已存逻辑弹继续运行到终止。"),true);return 1;}))
            .then(com.yourname.radaraddon.munition.stress.MunitionSalvoQueue.command())
            .then(com.yourname.radaraddon.munition.stress.MunitionSaveCheckEvents.command()));
    }
}
