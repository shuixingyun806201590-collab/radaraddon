package com.yourname.radaraddon.munition.runtime;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
            && com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(sl))MunitionRuntime.get(sl).tick();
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
                c.getSource().sendSuccess(() -> Component.literal(
                        MunitionRuntime.get(sl).report() + "; " + MunitionServerTiming.report()
                                + "; " + com.yourname.radaraddon.WeaponFlightChunkSupport.report(sl)
                                + "; " + com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.report(sl)), false);
                return 1;
            }))
            .then(Commands.literal("reset_metrics").executes(c->{MunitionServerTiming.reset();MunitionRuntime.get(c.getSource().getLevel()).resetMetrics();c.getSource().sendSuccess(()->Component.literal("诊断窗口已清空；弹药状态保持连续。"),false);return 1;}))
            .then(Commands.literal("prototype_on").executes(c->{MunitionRuntime.get(c.getSource().getLevel()).enabled(true);c.getSource().sendSuccess(()->Component.literal("本维度普通炸弹/无制导火箭原型已开启。未知地形回退会明确等待；全弹种与远距验收尚未完成。"),true);return 1;}))
            .then(Commands.literal("prototype_off").executes(c->{MunitionRuntime.get(c.getSource().getLevel()).enabled(false);c.getSource().sendSuccess(()->Component.literal("新弹恢复旧路径；已存逻辑弹继续运行到终止。"),true);return 1;}))
            .then(Commands.literal("salvo")
                .then(Commands.argument("kind", IntegerArgumentType.integer(0, 5))
                    .then(Commands.argument("count", IntegerArgumentType.integer(1, 80))
                        .executes(c -> {
                            ServerPlayer p;
                            try { p = c.getSource().getPlayerOrException(); }
                            catch (Throwable t) { c.getSource().sendFailure(Component.literal("需要玩家")); return 0; }
                            String msg = MunitionSalvoOps.fire(c.getSource().getLevel(), p,
                                    IntegerArgumentType.getInteger(c, "kind"),
                                    IntegerArgumentType.getInteger(c, "count"), 2.5);
                            c.getSource().sendSuccess(() -> Component.literal(msg), true);
                            return 1;
                        })))));
    }
}
