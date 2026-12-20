package com.yourname.radaraddon.vs2;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

/** TAOV registers the companion at 50 chunks. A small vanilla view distance still cuts
 * both moving halves off before the hull. Extend only for a watcher of the actual VS chunk. */
public final class TurretAudience {
    private TurretAudience(){}
    static final int RANGE=50*16;
    private static final Map<EntityType<?>,Boolean> TYPES=new IdentityHashMap<>();
    private static final Map<Long,Set<UUID>> WATCHERS=new HashMap<>();
    private static java.lang.ref.WeakReference<ServerLevel> level=new java.lang.ref.WeakReference<>(null);
    private static long tick;
    static boolean turret(String domain,String path){
        return "taov_core".equals(domain) && "cannon_comp_contraption".equals(path)
                || "createbigcannons".equals(domain) && "pitch_contraption".equals(path);
    }
    static int watched(int normal,Set<UUID> players,UUID viewer){
        return normal<RANGE && players.contains(viewer)?RANGE:normal;
    }
    public static int range(Entity entity,ServerPlayer viewer,int normal){
        if(normal>=RANGE || !(entity instanceof com.simibubi.create.content.contraptions.AbstractContraptionEntity) || entity.isRemoved())
            return normal;
        ServerLevel world=viewer.serverLevel();
        if(world!=entity.level() || !world.getServer().isSameThread())return normal;
        if(!TYPES.computeIfAbsent(entity.getType(),t->{
            var key=ForgeRegistries.ENTITY_TYPES.getKey(t);
            return key!=null && turret(key.getNamespace(),key.getPath());
        }))return normal;
        var at=entity.blockPosition();
        if(!VsPhysics.isShipyardBlock(world,at))return normal;
        if(level.get()!=world || tick!=world.getGameTime()){
            WATCHERS.clear();
            if(level.get()!=world)level=new java.lang.ref.WeakReference<>(world);
            tick=world.getGameTime();
        }
        int x=at.getX()>>4,z=at.getZ()>>4;
        var seen=WATCHERS.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(x,z),key->{
            Set<UUID> players=new HashSet<>();
            for(var p:VsPhysics.playersWatchingShipChunk(world,x,z))players.add(p.getUUID());
            return players;
        });
        return watched(normal,seen,viewer.getUUID());
    }
}
