package com.yourname.radaraddon.cannon.lance;

import com.yourname.radaraddon.beam.BeamWeather;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.limb.LimbBaseBlockEntity;
import com.yourname.radaraddon.limb.LimbToolPose;
import com.yourname.radaraddon.limb.LimbToolInput;
import com.yourname.radaraddon.limb.LimbTentacleClearance;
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
    private final LimbToolInput input=new LimbToolInput();
    private long previewEnd, autoEnd;
    private Vec3 preview;
    private boolean previewOnly;
    private boolean starved, manualActive, paused, obstructed, rotating, routeBlocked;
    private long checkAt;
    private boolean unreachable;
    public void unreachable(boolean value){unreachable=value;}
    private int traceStatus=-1;
    private final LimbBeamCycle cycle=new LimbBeamCycle();
    private long nextNote;

    public boolean paused() { return paused; }
    public Vec3 goal() { return goal; }
    public void routeBlocked(boolean blocked) { routeBlocked=blocked; }

    public void reset() {
        partId=driver=null;
        manual=local=goal=null;
        mob=null;
        craft=null;
        run=null;
        input.reset();
        cycle.reset();
        unreachable=false;
        preview=null;
        previewOnly=false;
        previewEnd=autoEnd=checkAt=0;
        starved=manualActive=paused=obstructed=rotating=routeBlocked=false;
    }

    public int status() {
        if (run==null) return 24;
        if (paused) return 28;
        if (obstructed || routeBlocked) return 27;
        if (rotating) return unreachable?29:26;
        if (starved) return 23;
        return switch(run.core.phase()) {
            case CHARGING -> 21;
            case FIRING -> 22;
            case COOLING -> 25;
            default -> 20;
        };
    }

    public void manual(ServerLevel level,ServerPlayer player,Vec3 at) {
        if (input.down(level.getGameTime()) && !player.getUUID().equals(driver)) return;
        if (at==null && (!player.getUUID().equals(driver) || manual==null)) return;
        driver=player.getUUID();
        manual=at;
        long now=level.getGameTime();
        if (at==null) input.release(now); else input.press(now);
    }

    public void preview(ServerLevel level,Vec3 at) {
        preview=at;
        previewEnd=level.getGameTime()+6;
    }

    public void track(ServerLevel level,LivingEntity entity,Object ship,Vec3 hit) {
        mob=entity;
        craft=ship;
        local=hit;
        autoEnd=level.getGameTime()+12;
    }

    public boolean tracking(ServerLevel level) { return level.getGameTime()<autoEnd; }

    public void point(ServerLevel level,LimbBaseBlockEntity base) {
        long now=level.getGameTime();
        if (manual!=null && input.down(now)) {
            var player=level.getServer().getPlayerList().getPlayer(driver);
            if (player==null || !player.isAlive() || player.level()!=level || player.isSpectator()) {
                input.release(now);
            }
        }
        manualActive=manual!=null && input.down(now);
        paused=input.hold(now);
        previewOnly=false;
        goal=null;
        if (!tracking(level)) { mob=null; craft=null; }
        else {
            var settings=com.yourname.radaraddon.limb.LimbStation.settings(
                    VsPhysics.shipId(VsPhysics.shipAt(level,base.getBlockPos())),now);
            if (settings!=com.yourname.radaraddon.limb.LimbStationSettings.DEFAULT && settings.auto==0) {
                mob=null; craft=null; autoEnd=0;
            }
        }
        if (manualActive) goal=manual;
        else if (!paused) {
            if (mob!=null && mob.isAlive() && mob.level()==level) goal=mob.getBoundingBox().getCenter();
            else if (craft!=null) goal=VsPhysics.pointToWorld(craft,local,false);
            if (goal==null && now<previewEnd) {
                goal=preview;
                previewOnly=true;
            }
        }
        if (goal!=null) {
            Object ship=VsPhysics.shipAt(level,base.getBlockPos());
            Vec3 origin=ship==null ? null : VsPhysics.pointToWorld(ship,base.getBlockPos().getCenter(),false);
            if (origin==null || !(origin.distanceToSqr(goal)<160*160)) goal=null;
        }
    }

    public static LanceRuntime scan(CranePartEntity part) {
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
            cycle.reset();
            run=scan(part);
        }
        if (run==null) return;
        rotating=obstructed=false;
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
        pose.dir=forward;
        double range=goal==null?0:goal.distanceTo(pose.muzzle);
        double dot=goal==null?0:goal.subtract(pose.muzzle).normalize().dot(forward);
        LancePhase before=run.core.phase();
        boolean firing=before==LancePhase.FIRING;
        boolean requested=!previewOnly && goal!=null;
        int held=LimbTentacleClearance.heldLast(base.getBlockPos());
        boolean capped=firing && run.core.fireTicks()>=LimbBeamCycle.LIMIT;
        rotating=goal!=null && !LimbToolPose.aligned(dot,range,firing || before==LancePhase.CHARGING);
        obstructed=now<checkAt || routeBlocked || held>0;
        com.yourname.radaraddon.vs2.WorldShipRayHit hitTest=null;
        double free=-1;
        if (requested && !rotating && !obstructed && !capped && before!=LancePhase.COOLING &&
                (firing || run.core.chargeTicks()>=LanceTuning.CHARGE_TICKS-1 || (now+part.getId())%5==0 || before==LancePhase.IDLE)) {
            hitTest=LanceServer.ray(level,pose);
            free=hitTest.location().distanceTo(pose.muzzle);
            // At a grazing angle the terrain can meet the real axis several blocks
            // before the cursor. Check cursor visibility separately, never redirect the beam.
            if (free+.4<range) {
                boolean blocked=true;
                if (manualActive && free>.5) {
                    var sight=new LanceServer.Pose();
                    sight.shipId=pose.shipId;
                    sight.muzzle=pose.muzzle;
                    sight.receiver=pose.receiver;
                    sight.dir=goal.subtract(pose.muzzle).normalize();
                    blocked=LanceServer.ray(level,sight).location().distanceTo(pose.muzzle)+.4<range;
                }
                if (blocked) { checkAt=now+2; obstructed=true; }
            }
        }
        boolean clear=!rotating && !obstructed;
        boolean wasHolding=cycle.holding();
        starved=false;
        var power=LanceEnergyAttach.energyOf(base);
        var step=cycle.tick(run.core,requested,clear,run.layout.radiators,amount->{
            boolean ok=power.take(amount);
            starved=!ok;
            return ok;
        });
        boolean lost=wasHolding!=cycle.holding() || step.stopped || step.aborted || step.noPower;
        boolean diagnostic=com.yourname.radaraddon.limb.LimbToolTrace.ON;
        if ((diagnostic && (status()!=traceStatus || now%10==0)) || (lost && now>=nextNote)
                || (manualActive && (!clear || starved) && now>=nextNote+70)) {
            traceStatus=status();
            nextNote=now+10;
            String reason=starved || step.noPower?"power":!requested?paused?"released":"no-request":capped?"duration":
                    held>0?"collision":routeBlocked?"pose":obstructed?"occlusion":rotating?"angle":"tracking";
            com.mojang.logging.LogUtils.getLogger().info("[limb-tip] t={} base={} source={} status={} reason={} phase={}->{} charge={} fire={} errorDeg={} range={} free={} paused={}",
                    now,base.getBlockPos(),manualActive?"manual":paused?"hold":previewOnly?"view":goal==null?"idle":"auto",
                    traceStatus,reason,before,run.core.phase(),run.core.chargeTicks(),run.core.fireTicks(),
                    Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,dot)))),range,free,cycle.holding());
        }
        Vec3 end=pose.muzzle;
        boolean hit=false;
        if (step.beamOn) {
            var h=hitTest!=null ? hitTest : LanceServer.ray(level,pose);
            end=h.location();
            hit=!h.miss();
            double weather=BeamWeather.factor(level,BlockPos.containing(pose.muzzle));
            long offset=now+part.getId();
            if (hit && offset%LanceTuning.BLOCK_PERIOD==0)
                LanceServer.damageBlocks(level,h,pose.dir,step.stage,weather,run.burn,now,pose.shipId);
            if (offset%LanceTuning.ENTITY_PERIOD==0)
                LanceServer.damageEntities(level,part,pose.muzzle,end,step.stage,weather,manualActive ? 0L : pose.shipId);
        }
        LanceServer.broadcast(level,part,run,step,pose,end,hit,now);
    }
}
