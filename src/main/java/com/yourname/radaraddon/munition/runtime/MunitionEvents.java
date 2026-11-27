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
            MunitionRuntime runtime=MunitionRuntime.get(sl);
            MunitionSpawnAdmission.drain(sl,runtime);
            runtime.tick();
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
            MunitionSpawnAdmission.clear(sl);
            MunitionRuntime.clear(sl);
            com.yourname.radaraddon.ActiveMissileIndex.clearDimension(sl.dimension());
        }
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { MunitionSpawnAdmission.clearAll(); MunitionRuntime.clearAll(); }
    @SubscribeEvent public static void chunkUnload(net.minecraftforge.event.level.ChunkEvent.Unload event) {
        if(event.getLevel() instanceof ServerLevel sl && com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
            if(event.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk chunk) {
                com.yourname.radaraddon.world.ChunkDemand.noteFlightChunkUnload(sl, chunk.getPos().toLong());
                com.yourname.radaraddon.munition.terrain.AmmoTerrainProvider.rememberUnloading(sl,chunk);
            }
        }
    }
    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radar_munition").requires(s->s.hasPermission(2))
            .then(Commands.literal("prototype_on").executes(c->{MunitionRuntime.get(c.getSource().getLevel()).enabled(true);c.getSource().sendSuccess(()->Component.literal("本维度普通炸弹/无制导火箭原型已开启。未知地形回退会明确等待；全弹种与远距验收尚未完成。"),true);return 1;}))
            .then(Commands.literal("bread_aps").executes(c->{c.getSource().sendSuccess(()->Component.literal(com.yourname.radaraddon.bread.hardkill.BreadApsThreats.stats()),false);return 1;})) // BREAD-B2A 3.4
            .then(Commands.literal("prototype_off").executes(c->{MunitionRuntime.get(c.getSource().getLevel()).enabled(false);c.getSource().sendSuccess(()->Component.literal("新弹恢复旧路径；已存逻辑弹继续运行到终止。"),true);return 1;})));
    }
}
