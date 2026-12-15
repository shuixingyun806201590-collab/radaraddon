package com.yourname.radaraddon.cannon.lance;

import com.yourname.radaraddon.beam.BeamWeather;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import com.yourname.radaraddon.limb.LimbTentacle;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Collections;
import java.util.UUID;

/** One independent emitter per assembled tip. No chunk leases for autonomous arms. */
public final class LimbLance {
    private UUID partId, driver;
    private LanceRuntime run;
    private Vec3 manual, local, goal;
    private LivingEntity mob;
    private Object craft;
    private long manualEnd, autoEnd;
    private boolean pointing, starved, manualActive;

    public void reset() {
        partId=driver=null;
        manual=local=goal=null;
        mob=null;
        craft=null;
        run=null;
        manualEnd=autoEnd=0;
        pointing=starved=false;
    }

    public int status() {
        if (run==null) return 24;
        if (starved) return 23;
        return switch(run.core.phase()) {
            case CHARGING -> 21;
            case FIRING -> 22;
            case COOLING -> 25;
            default -> 20;
        };
    }

    public void manual(ServerLevel level,ServerPlayer player,Vec3 at) {
        if (manualEnd>level.getGameTime() && !player.getUUID().equals(driver)) return;
        driver=player.getUUID();
        manual=at;
        manualEnd=at==null ? 0 : level.getGameTime()+6;
    }

    public void track(ServerLevel level,LivingEntity entity,Object ship,Vec3 hit) {
        mob=entity;
        craft=ship;
        local=hit;
        autoEnd=level.getGameTime()+12;
    }

    public boolean tracking(ServerLevel level) { return level.getGameTime()<autoEnd; }

    public void point(ServerLevel level,LimbBaseBlockEntity base,LimbTentacle arm) {
        goal=null;
        if (!tracking(level)) { mob=null; craft=null; }
        manualActive=manualEnd>level.getGameTime();
        if (manualActive) goal=manual;
        else if (mob!=null && mob.isAlive() && mob.level()==level) goal=mob.getBoundingBox().getCenter();
        else if (craft!=null) goal=VsPhysics.pointToWorld(craft,local,false);
        Object ship=VsPhysics.shipAt(level,base.getBlockPos());
        Vec3 origin=ship==null ? null : VsPhysics.pointToWorld(ship,base.getBlockPos().getCenter(),false);
        if (origin==null || goal==null || !(origin.distanceToSqr(goal)<160*160) || !Double.isFinite(arm.reach())) {
            if (pointing) arm.rest();
            pointing=false;
            goal=null;
            return;
        }
        Vec3 dir=goal.subtract(origin).normalize();
        arm.aim(origin.add(dir.scale(Math.min(arm.reach()*0.82,origin.distanceTo(goal)*0.7))),dir,LimbTentacle.SPEED);
        pointing=true;
    }

    private static LanceRuntime scan(CranePartEntity part) {
        if (part.getContraption()==null) return null;
        var cells=part.getContraption().getBlocks();
        for (var entry:cells.entrySet()) {
            if (!(entry.getValue().state().getBlock() instanceof LanceModuleBlock m)
                    || m.kind()!=LanceModuleKind.MUZZLE) continue;
            for (Direction axis:Direction.values()) {
                var chain=new ArrayList<LanceModuleKind>();
                var positions=new ArrayList<BlockPos>();
                BlockPos p=entry.getKey();
                while (cells.get(p)!=null && cells.get(p).state().getBlock() instanceof LanceModuleBlock module) {
                    chain.add(module.kind());
                    positions.add(p);
                    if (module.kind()==LanceModuleKind.RECEIVER) break;
                    p=p.relative(axis.getOpposite());
                }
                Collections.reverse(chain);
                Collections.reverse(positions);
                var layout=LanceLayout.of(chain);
                if (layout.valid) return new LanceRuntime(true,layout,chain,positions,axis);
            }
        }
        return null;
    }

    public void tick(ServerLevel level,LimbBaseBlockEntity base,CranePartEntity part) {
        long now=level.getGameTime();
        if (!part.getUUID().equals(partId)) {
            if (part.getContraption()==null) return;
            partId=part.getUUID();
            run=scan(part);
        }
        if (run==null) return;
        if (goal==null && run.core.phase()==LancePhase.IDLE) { starved=false; return; }
        Object ship=VsPhysics.shipAt(level,base.getBlockPos());
        if (ship==null) return;
        Vec3 cell=run.positions.get(run.layout.muzzleIndex).getCenter();
        Vec3 axis=Vec3.atLowerCornerOf(run.orientation.getNormal());
        var pose=new LanceServer.Pose();
        pose.shipId=VsPhysics.shipId(ship);
        pose.muzzle=VsPhysics.pointToWorld(ship,part.renderPoint(cell.add(axis.scale(LanceLayout.MUZZLE_EXIT_FROM_CENTER)),1),false);
        pose.receiver=VsPhysics.pointToWorld(ship,part.renderPoint(run.positions.get(0).getCenter(),1),false);
        if (pose.muzzle==null || pose.receiver==null) return;
        Vec3 forward=pose.muzzle.subtract(pose.receiver).normalize();
        // Optical steering toward the cursor, independent of IK convergence.
        pose.dir=goal==null ? forward : goal.subtract(pose.muzzle).normalize();
        boolean trigger=goal!=null && pose.dir.dot(forward)>0 &&
                (run.core.phase()!=LancePhase.FIRING || run.core.fireTicks()<100);
        starved=false;
        var power=LanceEnergyAttach.energyOf(base);
        var step=run.core.tick(trigger,run.layout.radiators,amount->{
            boolean ok=power.take(amount);
            starved=!ok;
            return ok;
        });
        Vec3 end=pose.muzzle;
        boolean hit=false;
        if (step.beamOn) {
            var h=LanceServer.ray(level,pose);
            end=h.location();
            hit=!h.miss();
            double weather=BeamWeather.factor(level,BlockPos.containing(pose.muzzle));
            long offset=now+part.getId();
            if (hit && offset%LanceTuning.BLOCK_PERIOD==0)
                LanceServer.damageBlocks(level,h,pose.dir,step.stage,weather,run.burn,now);
            if (offset%LanceTuning.ENTITY_PERIOD==0)
                LanceServer.damageEntities(level,part,pose.muzzle,end,step.stage,weather,manualActive ? 0L : pose.shipId);
        }
        LanceServer.broadcast(level,part,run,step,pose,end,hit,now);
    }
}
