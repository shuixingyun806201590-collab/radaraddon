package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.combat.LaunchIdentity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.server.ServerLifecycleHooks;
import java.util.*;

/** Persistent retirement generations, not vehicle configuration. VS ship IDs are server-wide and may be pooled. */
public final class CrewFlightOrigins extends SavedData {
    private static final String NAME="radaraddon_crew_flight_origins",SHIP="CrewFlightShip",GEN="CrewFlightGeneration";
    public static final UUID INITIAL=new UUID(0,0);
    private final Map<Long,UUID> generations=new HashMap<>();
    private static CrewFlightOrigins get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(CrewFlightOrigins::load,CrewFlightOrigins::new,NAME);
    }
    public static UUID generation(ServerLevel level,long ship) { return get(level).generations.getOrDefault(ship,INITIAL); }
    static long source(Entity e) {
        long id=BreadMissileVsSafety.launchShipId(e);
        if(id<=0)id=LaunchIdentity.hostShip(e);
        if(id<=0)id=LaunchIdentity.fromShip(e);
        return id;
    }
    /** Called only at a new real join, after native launch stamps. Never infer a launch from a later nearby vehicle. */
    public static void stamp(Entity e) {
        if(e==null || !(e.level() instanceof ServerLevel level) || !VsPhysics.isLiveLevel(level))return;
        var n=e.getPersistentData();if(n.hasUUID(GEN))return;
        long ship=source(e);if(ship<=0)return;
        n.putLong(SHIP,ship);n.putUUID(GEN,generation(level,ship));
    }
    public static boolean belongs(ServerLevel level,Entity e,long ship) {
        if(e==null || e.level()!=level || ship<=0)return false;
        var n=e.getPersistentData();UUID current=generation(level,ship);
        return n.hasUUID(GEN)?n.getLong(SHIP)==ship && current.equals(n.getUUID(GEN))
            :current.equals(INITIAL) && source(e)==ship;
    }
    public static void retire(long ship) {
        var server=ServerLifecycleHooks.getCurrentServer();
        if(ship<=0 || server==null || !server.isSameThread())return;
        var data=get(server.overworld());data.generations.put(ship,UUID.randomUUID());data.setDirty();
    }
    public static CrewFlightOrigins load(CompoundTag n) {
        var result=new CrewFlightOrigins();var entries=n.getList("Retired",10);
        for(int i=0;i<entries.size();i++){var row=entries.getCompound(i);long ship=row.getLong("Ship");
            if(ship>0&&row.hasUUID("Generation"))result.generations.put(ship,row.getUUID("Generation"));}
        return result;
    }
    @Override public CompoundTag save(CompoundTag n) {
        var entries=new ListTag();generations.forEach((ship,gen)->{var row=new CompoundTag();row.putLong("Ship",ship);row.putUUID("Generation",gen);entries.add(row);});
        n.put("Retired",entries);return n;
    }
}
