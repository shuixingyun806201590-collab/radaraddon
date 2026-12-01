package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.turret.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.LaserPodRackScan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import java.util.*;

/** Crew-controlled empty/launcher turret. All launchers use the existing real-slot firing adapter. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class CrewRackTurretBackend implements CrewGunBackend {
    private final Map<Long,Long> firedAt=new HashMap<>();
    private final Map<Long,Integer> next=new HashMap<>();
    private final Map<Long,Double> errors=new HashMap<>();
    @SubscribeEvent public static void setup(FMLCommonSetupEvent e) { e.enqueueWork(()->CrewGun.register(new CrewRackTurretBackend(),2)); }
    public static TurretRingBlockEntity pick(ServerLevel l,Object ship) {
        BlockPos seat=CrewGun.gunnerSeat(VsPhysics.shipId(ship));
        var chosen=TurretGunPort.all(l,ship).stream()
            .min(Comparator.comparingDouble((TurretRingBlockEntity r)->seat==null?0:r.getBlockPos().distSqr(seat)).thenComparing(r->r.getBlockPos())).orElse(null);
        return chosen!=null && (TurretGunPort.gun(chosen)==null || TurretBearings.bearings(chosen).stream().anyMatch(b->b instanceof TurretElevationBlockEntity))?chosen:null;
    }
    public boolean present(ServerLevel l,Object ship) { return pick(l,ship)!=null; }
    public boolean directCrewControl() { return true; }
    public int owner(ServerLevel l,Object ship) { var r=pick(l,ship); return CrewCampaignUnits.campaignUnit(l,VsPhysics.shipId(ship))?CrewGunRules.OWNER_CAMPAIGN:r==null?CrewGunRules.OWNER_FREE:TurretCrewRules.owner(r.lease().holder(l.getGameTime())); }
    public Vec3 sightLocal(ServerLevel l,Object ship) { var r=pick(l,ship); return r==null?null:r.pivotCentre().add(0,1,0); }
    public void take(ServerLevel l,Object ship,long tick) { var r=pick(l,ship); if(r!=null) TurretGunPort.hold(r,TurretLease.CREW,tick); }
    private static List<TurretElevationBlockEntity> hubs(com.yourname.radaraddon.turret.TurretRingBlockEntity r) { return TurretBearings.bearings(r).stream().filter(b->b instanceof TurretElevationBlockEntity).map(b->(TurretElevationBlockEntity)b).sorted(Comparator.comparing(b->b.getBlockPos())).toList(); }
    private static List<com.simibubi.create.content.contraptions.AbstractContraptionEntity> sources(TurretRingBlockEntity ring) {
        var out=new LinkedHashSet<com.simibubi.create.content.contraptions.AbstractContraptionEntity>();
        for(var hub:hubs(ring)) if(hub.getMovedContraption()!=null) {
            out.add(hub.getMovedContraption());
            out.addAll(com.yourname.radaraddon.ordnance.OrdinanceTelNestOps.tree(hub.getMovedContraption()));
        }
        if(ring.part()!=null) out.add(ring.part());
        return new ArrayList<>(out);
    }
    private static Vec3 forward(com.simibubi.create.content.contraptions.AbstractContraptionEntity child) {
        if(child==null) return new Vec3(0,0,-1);
        var nodes=new ArrayList<com.simibubi.create.content.contraptions.AbstractContraptionEntity>();
        nodes.add(child); nodes.addAll(com.yourname.radaraddon.ordnance.OrdinanceTelNestOps.tree(child));
        for(var node:nodes) if(node.getContraption()!=null) for(var en:node.getContraption().getBlocks().entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
            var info=en.getValue();
            if(LaserPodRackScan.classify(info.state(),node.getContraption().anchor.offset(en.getKey()),node.getContraption().presentBlockEntities.get(en.getKey()))!=null) {
                Vec3 f=Vec3.atLowerCornerOf(RackVsLaunch.facing(info.state()).getNormal());
                return node==child?f:child.reverseRotation(node.applyRotation(f,1),1);
            }
        }
        return new Vec3(0,0,-1);
    }
    public void aim(ServerLevel l,Object ship,Vec3 world,long tick) {
        var r=pick(l,ship); if(r==null || !r.lease().claim(TurretLease.CREW,tick)) return;
        Vec3 localPoint=VsPhysics.pointToLocal(ship,world,false);
        if(localPoint==null) { errors.put(VsPhysics.shipId(ship),180.0); return; }
        Vec3 d=localPoint.subtract(r.pivotCentre()).normalize();
        var hubs=hubs(r); Vec3 f=hubs.isEmpty()?forward(r.part()):forward(hubs.get(0).getMovedContraption());
        double yaw=TurretBearing.wrap(TurretBearing.yawDeg(d.x,d.z)-TurretBearing.yawDeg(f.x,f.z));
        r.command(TurretLease.CREW,yaw,60);
        Vec3 target=com.simibubi.create.foundation.utility.VecHelper.rotate(d,yaw,net.minecraft.core.Direction.Axis.Y);
        double err=0;
        for(var e:hubs) {
            Vec3 ef=forward(e.getMovedContraption());
            double angle=TurretElevationAim.angle(ef.x,ef.y,ef.z,target.x,target.y,target.z,e.facing().getAxis()==net.minecraft.core.Direction.Axis.X);
            if(Math.abs(e.targetAngle()-angle)>0.1) e.setServo((float)angle,45,-85,85);
            Vec3 spun=com.simibubi.create.foundation.utility.VecHelper.rotate(ef,e.currentAngle(),e.facing().getAxis());
            Vec3 actual=TurretFrames.direction(l,e.getBlockPos(),spun,1);
            err=Math.max(err,Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,actual.normalize().dot(d))))));
        }
        if(hubs.isEmpty()) {
            Vec3 actual=com.simibubi.create.foundation.utility.VecHelper.rotate(f,-r.yaw(1),net.minecraft.core.Direction.Axis.Y);
            err=Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,actual.normalize().dot(d)))));
        }
        errors.put(VsPhysics.shipId(ship),err);
    }
    public boolean fire(ServerLevel l,Object ship,long tick) {
        var r=pick(l,ship); long id=VsPhysics.shipId(ship);
        if(r==null || r.stowing() || !(aimErrorDeg(l,ship)<3) || r.lease().holder(tick)!=TurretLease.CREW || tick-firedAt.getOrDefault(id,Long.MIN_VALUE/2)<4) return false;
        var sources=sources(r);
        if(sources.isEmpty()) return false;
        int start=Math.floorMod(next.getOrDefault(id,0),sources.size());
        for(int n=0;n<sources.size();n++) {
            var source=sources.get((start+n)%sources.size()); var slots=new ArrayList<LaserPodRackScan.Slot>();
            ContraptionRackAccess.collectOn(source,slots,true); slots.sort(Comparator.comparing(LaserPodRackScan.Slot::pos));
            for(var slot:slots) if(slot.loaded() && ContraptionRackAccess.tryFireOn(l,source,slot.pos())) {
                firedAt.put(id,tick); next.put(id,(start+n+1)%sources.size()); return true;
            }
        }
        return false;
    }
    public int[] rounds(ServerLevel l,Object ship,long tick) {
        var r=pick(l,ship); if(r==null)return new int[3];
        var slots=new ArrayList<LaserPodRackScan.Slot>();
        for(var source:sources(r)) ContraptionRackAccess.collectOn(source,slots,true);
        return new int[]{slots.stream().mapToInt(LaserPodRackScan.Slot::count).sum(),0,0};
    }
    public CrewGunReadout readout(ServerLevel l,Object ship) {
        boolean laid=aimErrorDeg(l,ship)<3, loaded=rounds(l,ship,l.getGameTime())[0]>0;
        return new CrewGunReadout(laid,loaded,false,!loaded?CrewGunRules.R_NO_AMMO:!laid?CrewGunRules.R_LAYING:CrewGunRules.R_NONE);
    }
    public double aimErrorDeg(ServerLevel l,Object ship) { return errors.getOrDefault(VsPhysics.shipId(ship),180.0); }
    public void he(ServerLevel l,Object ship,boolean he) {}
    public void release(ServerLevel l,Object ship,long tick,boolean stop) { var r=pick(l,ship); if(r!=null){if(stop && r.lease().holder(tick)==TurretLease.CREW) {
            r.halt(TurretLease.CREW);
            for(var e:hubs(r)) e.setTargetAngle(e.currentAngle());
        } r.lease().release(TurretLease.CREW);} }
    public void forget(long id) { firedAt.remove(id);next.remove(id);errors.remove(id); }
    public void clear() { firedAt.clear();next.clear();errors.clear(); }
}
