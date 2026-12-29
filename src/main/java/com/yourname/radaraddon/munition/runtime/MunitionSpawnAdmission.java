package com.yourname.radaraddon.munition.runtime;

import com.yourname.radaraddon.bread.entity.Closemissile1tansheEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.lang.ref.WeakReference;
import java.util.*;

@Mod.EventBusSubscriber(modid="radaraddon")
public final class MunitionSpawnAdmission {
    private static final int MAX=256;
    private static final Map<ServerLevel,LinkedHashMap<UUID,WeakReference<Entity>>> PENDING=new IdentityHashMap<>();
    private MunitionSpawnAdmission() {}
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void join(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        Entity e=event.getEntity();
        // Kind 3 stays registered for old records and packets, never adopt a new IR round off-tick.
        if (e instanceof Closemissile1tansheEntity) return;
        if (event.loadedFromDisk() || e.tickCount!=0 || MunitionRuntime.managed(e) || MunitionTypes.CATALOG.byEntity(e)==null) return;
        MunitionRuntime runtime=MunitionRuntime.get(level);
        if (!runtime.enabled()) return;
        var queue=PENDING.computeIfAbsent(level,k->new LinkedHashMap<>());
        if (queue.containsKey(e.getUUID())) return;
        if (queue.size()>=MAX) { runtime.metrics.spawnAdmissionOverflow++; return; }
        queue.put(e.getUUID(),new WeakReference<>(e));
    }
    static void drain(ServerLevel level,MunitionRuntime runtime) {
        var queue=PENDING.remove(level);
        if (queue==null) return;
        for (var ref:queue.values()) runtime.admitDetached(ref.get());
    }
    static void clear(ServerLevel level) { PENDING.remove(level); }
    static void clearAll() { PENDING.clear(); }
}
