package com.yourname.radaraddon.world;

import java.util.IdentityHashMap;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Optional generic entity diagnostic. Never admits, cancels, moves or removes an entity. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class EntityLifecycleEvents {
    private static final boolean ENABLED=Boolean.getBoolean("radar.hse.lifecycleAudit");
    private static final int LIMIT=8192;
    private static final IdentityHashMap<ServerLevel,EntityLifecycleAudit<Entity>> LEVELS=new IdentityHashMap<>();
    private EntityLifecycleEvents(){}
    private static boolean inspect(ServerLevel level) {
        return ENABLED && level.getServer().isSameThread();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void join(EntityJoinLevelEvent event) {
        if(!(event.getLevel() instanceof ServerLevel level) || !inspect(level)) return;
        Entity e=event.getEntity();
        LEVELS.computeIfAbsent(level,ignored->new EntityLifecycleAudit<>(LIMIT))
            .join(e.getUUID(),e,Double.isFinite(e.getX()) && Double.isFinite(e.getY()) && Double.isFinite(e.getZ()));
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void leave(EntityLeaveLevelEvent event) {
        if(!(event.getLevel() instanceof ServerLevel level) || !inspect(level)) return;
        Entity e=event.getEntity();
        LEVELS.computeIfAbsent(level,ignored->new EntityLifecycleAudit<>(LIMIT)).leave(e.getUUID(),e);
    }
    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if(event.phase!=TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !inspect(level) || level.getGameTime()%200!=0) return;
        EntityLifecycleAudit<Entity> audit=LEVELS.get(level);
        if(audit!=null) audit.pruneCollected();
    }
    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if(event.getLevel() instanceof ServerLevel level) LEVELS.remove(level);
    }
    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {LEVELS.clear();}
    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radar_hse").requires(s->s.hasPermission(2))
            .then(Commands.literal("status").executes(c->{
                var src=c.getSource();
                src.sendSuccess(()->Component.literal("[HSE] "+RiderChunkGate.strictReadStatus()),false);
                src.sendSuccess(()->Component.literal("[HSE] server tick event envelope: "+HseServerPerfEvents.report()),false);
                Runtime vm=Runtime.getRuntime();
                src.sendSuccess(()->Component.literal("[HSE] JVM heap used MiB="+((vm.totalMemory()-vm.freeMemory())>>20)+", committed MiB="+(vm.totalMemory()>>20)),false);
                EntityLifecycleAudit<Entity> audit=LEVELS.get(src.getLevel());
                src.sendSuccess(()->Component.literal("[HSE] lifecycle "+(!ENABLED?"off; enable -Dradar.hse.lifecycleAudit=true":audit==null?"no observed events":audit.report())),false);
                return 1;
            })).then(Commands.literal("reset_perf").executes(c->{
                HseServerPerfEvents.reset();
                c.getSource().sendSuccess(()->Component.literal("[HSE] server observation window cleared"),false);
                return 1;
            })));
    }
}
