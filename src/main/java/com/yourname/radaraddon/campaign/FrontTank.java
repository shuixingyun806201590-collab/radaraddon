package com.yourname.radaraddon.campaign;

import net.minecraft.world.phys.Vec3;

import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.radionet.AirSupportIdentity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import com.yourname.radaraddon.ai.ground.GroundNavGoto;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import net.minecraft.world.level.ChunkPos;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import org.valkyrienskies.core.api.ships.ServerShip;

/** One physical life. A pool id alone never authorizes a release or a combat order. */
final class FrontTank {
    final UUID token;
    final boolean home;
    UUID owner;
    final String team;
    long id, lease;
    GroundTankBuild build;
    GroundCoreBlockEntity core;
    boolean fielded, lost, drill, patrol, roadStart;
    private long settleUntil;
    private boolean rejectedPad;
    FrontHull parked;
    final FrontService service=new FrontService();
    BlockPos goal,crossing,assembly,flankEnd;
    private BlockPos leg;
    boolean escorting;
    void supportGoal(Vec3 next,Vec3 here){
        escorting=true;
        var point=BlockPos.containing(next);
        boolean arrived=next.subtract(here).horizontalDistanceSqr()<16;
        if(!arrived && goal!=null && Math.hypot(point.getX()-goal.getX(),point.getZ()-goal.getZ())<8)return;
        if(navigating && !approach.engaged() && GroundNavGoto.frontOrder(id))GroundNavGoto.stop(id);
        goal=point;
        leg=null;
        navigating=false;
        nextOrder=0;
        watch.reset();
    }
    private int flank;
    boolean crossed;
    int attempt;
    long searchAt;
    private long nextOrder, nextBackout;
    private boolean navigating;
    final FrontDriveWatch watch = new FrontDriveWatch();
    final ArmorApproach approach = new ArmorApproach();
    private int missing, failedRoutes;
    private long bindUntil=-1;
    boolean restoring;
    String model="n54";
    long death=-1;
    private net.minecraft.core.BlockPos lastCore;

    FrontTank(UUID token,boolean home,UUID owner,String team){
        this.token=token;this.home=home;this.owner=owner;this.team=team;
    }
    CompoundTag save(int slot){
        var t=new CompoundTag();
        t.putString("armorModel",model);t.putInt("slot",slot);t.putUUID("spawn",token);t.putUUID("owner",owner);
        t.putBoolean("home",home);t.putString("team",team);t.putBoolean("fielded",fielded);
        if (patrol && fielded && core != null && core.getLevel() instanceof ServerLevel level
                && FriendlyArmor.patrol(level,id)) service.hit(GroundGuardCasualties.wear(level,id));
        t.putDouble("carried80",service.loss()*FrontHull.MAX);
        service.save(t);
        if (patrol && fielded) {
            t.putDouble("patrolDebit",service.debit(id));
            if (parked!=null) t.put("patrolParking",parked.save(slot));
        }
        t.putLong("ship",build==null?id:GroundTankSpawner.shipId(build));
        if(goal!=null)t.putLong("approach",goal.asLong());
        if(flankEnd!=null)t.putLong("flank83",flankEnd.asLong());
        if(crossing!=null)t.putLong("crossing75",crossing.asLong());
        t.putBoolean("advanced75",crossed);
        if(lastCore!=null)t.putLong("core",lastCore.asLong());
        return t;
    }
    static FrontTank load(CompoundTag t){
        if(t.getLong("ship")<=0 || !t.hasUUID("owner") || !t.hasUUID("spawn"))return null;
        var v=new FrontTank(t.getUUID("spawn"),t.getBoolean("home"),t.getUUID("owner"),t.getString("team"));
        if("ifv8".equals(t.getString("armorModel")))v.model="ifv8";
        if("n1000".equals(t.getString("armorModel")))v.model="n1000";
        if("s50".equals(t.getString("armorModel")))v.model="s50";
        v.service.load(t);
        if (t.contains("patrolDebit")) v.service.rebind(t.getDouble("patrolDebit"));
        if (t.contains("patrolParking")) v.parked=FrontHull.load(t.getCompound("patrolParking"));
        v.id=t.getLong("ship");v.fielded=t.getBoolean("fielded");v.restoring=v.fielded;
        if(t.contains("approach"))v.goal=BlockPos.of(t.getLong("approach"));
        if(v.goal!=null && t.contains("flank83"))v.flankEnd=BlockPos.of(t.getLong("flank83"));
        if(t.contains("crossing75"))v.crossing=BlockPos.of(t.getLong("crossing75"));
        v.crossed=t.getBoolean("advanced75");
        if(t.contains("core"))v.lastCore=net.minecraft.core.BlockPos.of(t.getLong("core"));
        return v;
    }
    boolean present(ServerLevel l){
        return core!=null && !core.isRemoved() && core.getLevel()==l && l.getGameTime()<=lease
            && !core.getPersistentData().getBoolean(GroundGuardCasualties.DEAD);
    }
    private boolean end(boolean casualty){
        lost=casualty;
        FriendlyArmor.frontExit(this);
        return true;
    }
    // When a build is interrupted by save/load, retire only that positively identified hull.
    // A missing loaded ship can be an unloaded section. Keep its slot until the global id is gone.
    private boolean detached(ServerLevel level){
        if(restoring && level.getGameTime()<bindUntil)return false;
        return end(fielded && !restoring && parked==null);
    }
    boolean finished(ServerLevel l,boolean wanted,UUID observer,String observerTeam,FrontHull pending){
        if(death>=0)return end(true);
        // A parachuted vehicle arrives with the tagged core bound before its first update.
        if(fielded && lastCore==null && core!=null)lastCore=core.getBlockPos().immutable();
        boolean built=fielded;
        if(build!=null){
            if(!GroundTankSpawner.done(build)){
                if(!patrol && wanted && assembly!=null)AmmoChunkLeases.request(l,token,new ChunkPos(assembly),LeasePurpose.OBSERVATION,3);
                return false;
            }
            id=GroundTankSpawner.shipId(build);
            built=GroundTankSpawner.ok(build);
            if(id<=0)return end(false);
            if(!patrol) assembly=null;
        }
        if(core!=null && core.getPersistentData().getBoolean(GroundGuardCasualties.DEAD))return end(true);
        // Pool membership and VS names can precede the core data on world load.
        // Do not mutate a mismatched ship or book a combat death solely from
        // a stale saved id. A bound hull still follows the usual loss rules.
        if(restoring && bindUntil<0)bindUntil=l.getGameTime()+80;
        if(TaovAiBridge.availableNow().contains(id) || CampaignGroundTanks.byShip(id)!=null)
            return detached(l);
        if(!(VsPhysics.loadedShipById(l,id) instanceof ServerShip ship)){
            FriendlyArmor.frontExit(this);
            var dormant=VsPhysics.shipById(l,id);
            if(dormant!=null){
                // A distant /clear must be able to finish even after a restart.
                // Wake the hull for the normal token checks before releasing it.
                if(!patrol && (wanted || drill || fielded)){
                    var pos=VsPhysics.worldPos(dormant);
                    if(CampaignIntel.inWorld(pos))
                        AmmoChunkLeases.request(l,token,new ChunkPos(BlockPos.containing(pos)),LeasePurpose.OBSERVATION,2);
                }
                missing=0;return false;
            }
            return ++missing>=20 && detached(l);
        }
        if(!("ai_front_"+token).equals(ship.getSlug()) || VsPhysics.knownElsewhere(l,ship))return detached(l);
        var info=AIBlockNetwork.getOrCreate(ship).getAttachedData().get(TaovAISpawningUtils.AI_INFO);
        if(info==null)return false;
        if(!"radaraddon".equals(info.namespace) || !model.equalsIgnoreCase(info.name)
                || (home?!AirSupportIdentity.ok(team,info.team,info.allies,info.hired,info.isFriendly)
                    :info.hired || info.isFriendly || !"gv_ground".equals(info.team)))return end(fielded);
        var c=core;
        if(c==null || c.isRemoved() || ExistingBlockEntities.get(l,c.getBlockPos())!=c
                || VsPhysics.shipId(VsPhysics.shipAt(l,c.getBlockPos()))!=id)c=FriendlyArmor.findCore(l,id);
        if(c==null && fielded){
            FriendlyArmor.frontExit(this);
            if(lastCore==null || !CampaignChunks.loaded(l,lastCore) || ++missing<10)return false;
            // A vanished core in a loaded hull is a loss. Native wreck handling owns cleanup.
            return end(true);
        }
        missing=0;
        var tag=c==null?null:c.getPersistentData();
        if(tag!=null){
            if(tag.getBoolean(GroundGuardCasualties.DEAD))return end(true);
            if((fielded || tag.hasUUID("FrontSpawn")) && (!tag.hasUUID("FrontSpawn")
                    || !token.equals(tag.getUUID("FrontSpawn"))))return end(fielded);
            if(tag.hasUUID("SupportOwner") && (!home || !tag.hasUUID("SupportOrder")
                    || !token.equals(tag.getUUID("SupportOrder"))))return end(fielded);
        }
        // Only newly assembled tracked patrols are still provisional. A saved or
        // already fielded vehicle must never be judged by its old launch point.
        if (wanted && patrol && built && !fielded && assembly!=null && !restoring && c!=null
                && !"s50".equals(model) && !rejectedPad) {
            long now=l.getGameTime();
            if (settleUntil==0) settleUntil=now+60;
            if (now<settleUntil) return false;
            var center=VsPhysics.worldPos(ship);
            var pilot=GroundPilots.pilot(id);
            var pose=pilot==null?null:pilot.lastState();
            boolean displaced=!CampaignIntel.inWorld(center) || !Double.isFinite(center.y)
                    || Math.hypot(center.x-assembly.getX()-.5,center.z-assembly.getZ()-.5)>2.5
                    || center.y<assembly.getY()+2.35
                    || pose!=null && (Math.abs(pose.roll())>.32 || Math.abs(pose.pitch())>.32);
            if(displaced && !GroundGuardCombat.engaged(l,id) && (pilot==null || !pilot.hasDebugOrder())
                    && !CityRoadPatrols.aboard(l,id)) {
                rejectedPad=true;
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[CityRoadPatrol] unstable landing ship={} pad={} center={}, retrying slot",id,assembly,center);
            }
            assembly=null;
        }
        if(rejectedPad) {
            if (CityRoadPatrols.aboard(l,id)) return false;
            wanted=false;
        }
        restoring=false;
        if(!built || c==null || !wanted || patrol && parked!=null || home && !team.equals(observerTeam)){
            // Only park the exact healthy, identified hull relinquished by
            // its observer. Interrupted assembly and wrecks never mint a unit.
            // A different team's observer may replace the drop observer before touchdown.
            // Preserve this slot's hull and damage rather than ordering a second airlift.
            if(fielded && built && c!=null && parked==null){
                if (patrol) service.hit(GroundGuardCasualties.wear(l,id));
                service.live(l,id,ship,true);
                if(service.loss()>=1)lost=true;
                else parked=FrontHull.park(this,ship);
            }
            FriendlyArmor.frontExit(this);
            if((navigating || patrol) && GroundNavGoto.frontOrder(id))GroundNavGoto.stop(id);
            GroundGuardCombat.buildFinished(l,id,null,false);
            if (patrol) {
                // Leave the exact spawn token intact until TAOV acknowledges retirement.
                com.yourname.radaraddon.munitions.AiCombatMass.discardExact(l,id);
                return com.verr1.taov.unstable.AIServer.MANAGER.isInPool(id) || VsPhysics.shipById(l,id)==null;
            }
            ship.setSlug("ai_"+id);
            TaovAiBridge.release(id);
            return true;
        }
        FriendlyArmor.frontIndex(l); // Optional provider. The ground IFF index is independent.
        if(!fielded || home && !owner.equals(observer)){
            FriendlyArmor.frontExit(this);
            tag.putUUID("FrontSpawn",token);
            if(home){
                owner=observer;
                tag.putUUID("SupportOwner",owner);tag.putUUID("SupportOrder",token);
                tag.putLong("SupportHull",id);tag.putString("SupportTeam",team);tag.putString("SupportModel",model);
            }
            c.setChanged();
        }
        lastCore=c.getBlockPos().immutable();
        if(!fielded && pending!=null)service.copy(pending.service);
        fielded=true;build=null;lease=l.getGameTime()+22;
        FriendlyArmor.frontEnter(l,this,c);
        if (patrol) service.hit(GroundGuardCasualties.wear(l,id));
        service.live(l,id,ship,false);
        var pos=VsPhysics.worldPos(ship);
        if(!CampaignIntel.inWorld(pos))return false;
        if (patrol) return false; // no front chunk leases or cross-trench destination
        BlockPos current=BlockPos.containing(pos);
        AmmoChunkLeases.request(l,token,new ChunkPos(current),LeasePurpose.OBSERVATION,3);
        // Keep the real objective for persistence. Only its next short leg is
        // offered to the driver. At short simulation distances the actual firing
        // step and vehicle can be separated by many unloaded chunks.
        if(service.busy()){
            if(approach.engaged())approach.cancel(id);
            navigating=false;leg=null;nextOrder=0;failedRoutes=0;watch.reset();
            return false;
        }
        if (approach.engaged()) {
            if (approach.waypoint() != null)
                AmmoChunkLeases.request(l,token,new ChunkPos(BlockPos.containing(approach.waypoint())),LeasePurpose.OBSERVATION,3);
            watch.reset();
            navigating=false;
            leg=null;
            failedRoutes=0;
            nextOrder=0;
            return false;
        }
        if(goal!=null && leg==null){
            double dx=goal.getX()+.5-pos.x,dz=goal.getZ()+.5-pos.z;
            double distance=Math.hypot(dx,dz);
            double ratio=FrontTankMarch.fraction(distance);
            if(ratio<1){
                double offset=flank==0?0:(flank%2==0?-1:1)*Math.min(20,((flank+1)/2)*6);
                leg=BlockPos.containing(pos.x+dx*ratio-dz/distance*offset,0,pos.z+dz*ratio+dx/distance*offset);
            }
        }
        if(goal!=null)AmmoChunkLeases.request(l,token,new ChunkPos(leg==null?goal:leg),LeasePurpose.OBSERVATION,3);
        if(goal!=null && l.getGameTime()>=nextOrder){
            nextOrder=l.getGameTime()+40;
            var waypoint=leg==null?goal:leg;
            double x=waypoint.getX()+.5,z=waypoint.getZ()+.5;
            double distance=Math.hypot(pos.x-x,pos.z-z);
            if(distance<(crossing==null?6:4)){
                if(navigating && GroundNavGoto.frontOrder(id))GroundNavGoto.stop(id);
                failedRoutes=0;
                watch.reset();
                navigating=false;
                if(leg!=null){
                    leg=null;flank=0;nextOrder=l.getGameTime();
                    return false;
                }
                if(flankEnd!=null){
                    goal=flankEnd;flankEnd=null;flank=0;nextOrder=l.getGameTime();
                    return false;
                }
                goal=crossing;crossing=null;
                if(goal!=null){crossed=true;nextOrder=l.getGameTime();}
                else if(crossed)searchAt=l.getGameTime()+120;
            }else if(l.isPositionEntityTicking(waypoint) && l.isPositionEntityTicking(current)){
                boolean active=GroundNavGoto.active(id);
                if(active && (!navigating || !GroundNavGoto.frontOrder(id)))return false;
                var pilot=GroundPilots.pilot(id);
                if(active && pilot!=null && pilot.waitingForTraffic(l.getGameTime())){
                    watch.reset();
                    return false;
                }
                boolean stuck=watch.stalled(l.getGameTime(),distance);
                if(active && !stuck && !GroundNavGoto.needsRetry(id))return false;
                // Do not discard the driver every six seconds while it is pressed
                // into a trench lip. One bounded reverse before changing flanks.
                if(active && navigating && l.getGameTime()>=nextBackout && GroundNavGoto.recoverFront(id,x,z)){
                    nextBackout=l.getGameTime()+400;
                    watch.reset();
                    return false;
                }
                if(navigating){
                    GroundNavGoto.stop(id);navigating=false;
                    failedRoutes++;
                }
                if(stuck || failedRoutes>=2){
                    if(leg!=null){
                        // Try another flank without discarding the distant trench objective.
                        leg=null;flank=(flank+1)%9;watch.reset();failedRoutes=0;
                        return false;
                    }
                    // Preserve which side we reached. A new route should not drive us back into our own trench.
                    goal=crossing=flankEnd=null;failedRoutes=0;watch.reset();
                    searchAt=l.getGameTime()+10;
                    if(attempt==0)attempt=1;
                    return false;
                }
                navigating=VsPhysics.wake(ship) && !VsPhysics.isStaticNow(ship)
                        && pilot!=null && pilot.lastState()!=null && GroundNavGoto.startFront(l,id,x,z,14.5)==null;
            }else watch.reset();
        }
        return false;
    }
}
