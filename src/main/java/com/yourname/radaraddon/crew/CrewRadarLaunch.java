package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.fleet.FleetRound;
import com.yourname.radaraddon.radar.AirTargetCheck;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** Exact crew launch cue for the catalog's radar air-defence rounds. IR/EO/ARM/laser/GPS contracts are untouched. */
public final class CrewRadarLaunch {
    private static final String KEY="CrewRadarLaunch";
    private CrewRadarLaunch() {}
    public static boolean usesRadar(FleetRound round) { return round!=null && round.airDefense(); }
    public static boolean ready(ServerLevel level,Object ship,FleetRound round) {
        if(!usesRadar(round) || !CrewRadar.equipped(level,ship)) return true;
        var s=CrewRadar.locked(level,VsPhysics.shipId(ship));
        return s!=null && (!round.airToAir() || AirTargetCheck.isAir(level,s.memory.locked()));
    }
    /** Called only from the already-authorized native crew request, before the projectile is serialized for its lid. */
    public static boolean stamp(ServerLevel level,Entity arrow,ServerPlayer operator,BlockPos mount,FleetRound round) {
        if(operator==null || !usesRadar(round)) return true;
        Object ship=VsPhysics.shipAt(level,mount);
        if(ship==null || !CrewRadar.equipped(level,ship)) return true;
        long id=VsPhysics.shipId(ship);var s=CrewRadar.locked(level,id);
        if(s==null || !ready(level,ship,round)) return false;
        applyCue(arrow,cue(id,s));return true;
    }
    static CompoundTag cue(long id,CrewRadarSession s) {
        var tag=new CompoundTag();tag.putLong("Vehicle",id);tag.putLong("Epoch",s.epoch);
        tag.putUUID("Session",s.identity);
        tag.putLong("Generation",s.memory.lockGeneration());tag.putLong("Target",s.memory.locked());
        return tag;
    }
    static void applyCue(Entity arrow,CompoundTag cue) {
        var data=arrow.getPersistentData();data.put(KEY,cue.copy());data.putLong("target_ship",cue.getLong("Target"));
        data.remove("radaraddon_gps_only");data.remove("坐标模式");
    }
    /** A lid may take seconds. Power loss, disassembly, antenna/lock replacement and empty crew invalidate its cue. */
    public static boolean valid(ServerLevel level,CompoundTag projectile) {
        var data=projectile.getCompound("ForgeData");if(!data.contains(KEY)) return true;
        var cue=data.getCompound(KEY);var s=CrewRadar.locked(level,cue.getLong("Vehicle"));
        return matches(s,cue,data.getLong("target_ship"),level.getGameTime());
    }
    public static boolean matches(CrewRadarSession s,CompoundTag cue,long target,long now) {
        return s!=null && target!=0 && cue.hasUUID("Session") && s.identity.equals(cue.getUUID("Session"))
            && s.epoch==cue.getLong("Epoch") && s.memory.lockGeneration()==cue.getLong("Generation")
            && target==cue.getLong("Target") && target==s.memory.locked() && s.memory.fireContact(now)!=null;
    }
}
