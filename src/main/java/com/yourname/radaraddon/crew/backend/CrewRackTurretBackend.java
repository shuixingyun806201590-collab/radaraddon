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
    private final BlockPos fixedRing, fixedRack;
    private final CrewFleetShot fleetShot=new CrewFleetShot();
    public CrewRackTurretBackend() { this(null,null); }
    public CrewRackTurretBackend(BlockPos ring,BlockPos rack) { fixedRing=ring;fixedRack=rack; }
    @Override public List<CrewWeaponMount> weapons(ServerLevel level,Object ship) {
        var out=new ArrayList<CrewWeaponMount>();
        for(var ring:TurretGunPort.all(level,ship)) {
            boolean found=false;
            for(var source:sources(ring)) {
                var slots=new ArrayList<LaserPodRackScan.Slot>(); ContraptionRackAccess.collectOn(source,slots,true);
                slots.sort(Comparator.comparing(LaserPodRackScan.Slot::pos));
                for(var slot:slots) {
                    var info=source.getContraption().getBlocks().get(slot.pos().subtract(source.getContraption().anchor));
                    if(info==null) continue;
                    out.add(new CrewWeaponMount(CrewWeaponMount.id("turret_rack",slot.pos()),info.state().getBlock().getName(),slot.pos(),new CrewRackTurretBackend(ring.getBlockPos(),slot.pos())));
                    found=true;
                }
            }
            if(!found && TurretGunPort.gun(ring)==null) out.add(new CrewWeaponMount(CrewWeaponMount.id("bare_turret",ring.getBlockPos()),
                net.minecraft.network.chat.Component.translatable("crew.radaraddon.weapon_turret"),ring.getBlockPos(),new CrewRackTurretBackend(ring.getBlockPos(),null)));
        }
        return out;
    }
    private final Map<Long,Long> firedAt=new HashMap<>();
    private final Map<Long,Integer> next=new HashMap<>();
    private final Map<Long,Double> errors=new HashMap<>();
    @SubscribeEvent public static void setup(FMLCommonSetupEvent e) { e.enqueueWork(()->CrewGun.register(new CrewRackTurretBackend(),2)); }
    public TurretRingBlockEntity pick(ServerLevel l,Object ship) {
        if(fixedRing!=null) return CrewWeaponMounts.ring(l,ship,fixedRing);
        BlockPos seat=CrewGun.gunnerSeat(VsPhysics.shipId(ship));
        var chosen=TurretGunPort.all(l,ship).stream()
            .min(Comparator.comparingDouble((TurretRingBlockEntity r)->seat==null?0:r.getBlockPos().distSqr(seat)).thenComparing(r->r.getBlockPos())).orElse(null);
        return chosen!=null && (TurretGunPort.gun(chosen)==null || TurretBearings.bearings(chosen).stream().anyMatch(b->b instanceof TurretElevationBlockEntity))?chosen:null;
    }
    public boolean present(ServerLevel l,Object ship) {
        var r=pick(l,ship); if(r==null) return false;
        if(fixedRack==null) return true;
        var slots=new ArrayList<LaserPodRackScan.Slot>(); for(var source:sources(r)) ContraptionRackAccess.collectOn(source,slots,true);
        return slots.stream().anyMatch(slot->slot.pos().equals(fixedRack));
    }
    public boolean directCrewControl() { return true; }
    public boolean simpleAmmo(ServerLevel l,Object ship) { return true; }
    private CrewRackTarget gps(ServerLevel l,Object ship) {
        var r=pick(l,ship);if(r==null || fixedRack==null) return null;
        for(var source:sources(r)) if(source.getContraption()!=null && source.getContraption().getBlocks().containsKey(fixedRack.subtract(source.getContraption().anchor)))
            return new CrewRackTarget(l,ship,source,fixedRack);
        return null;
    }
    public CrewWeaponTools tools(ServerLevel l,Object ship) { var gps=gps(l,ship);return gps==null?CrewWeaponTools.NONE:gps.tools(); }
    public CrewRackTarget optical(ServerLevel l,Object ship) { return gps(l,ship); }
    public CrewWeaponTarget target(ServerLevel l,Object ship) { var gps=gps(l,ship);return gps==null?CrewWeaponTarget.NONE:gps.target(); }
    public void target(ServerLevel l,Object ship,Vec3 point) { var gps=gps(l,ship);if(gps!=null && !firePending(l,ship)) gps.target(point); }
    public BlockPos heldMount(ServerLevel l,Object ship) { var r=pick(l,ship); return r==null?null:fixedRack==null?r.getBlockPos():fixedRack; }
    public int owner(ServerLevel l,Object ship) { var r=pick(l,ship); return CrewCampaignUnits.campaignUnit(l,VsPhysics.shipId(ship))?CrewGunRules.OWNER_CAMPAIGN:r==null?CrewGunRules.OWNER_FREE:TurretCrewRules.owner(r.lease().holder(l.getGameTime())); }
    public Vec3 sightLocal(ServerLevel l,Object ship) { var r=pick(l,ship); return r==null?null:r.pivotCentre().add(0,1,0); }
    public void take(ServerLevel l,Object ship,long tick) { var r=pick(l,ship); if(r!=null) TurretGunPort.hold(r,TurretLease.CREW,tick); }
    private static List<TurretElevationBlockEntity> hubs(com.yourname.radaraddon.turret.TurretRingBlockEntity r) { return TurretBearings.bearings(r).stream().filter(b->b instanceof TurretElevationBlockEntity).map(b->(TurretElevationBlockEntity)b).sorted(Comparator.comparing(b->b.getBlockPos())).toList(); }
    static List<com.simibubi.create.content.contraptions.AbstractContraptionEntity> sources(TurretRingBlockEntity ring) {
        var out=new LinkedHashSet<com.simibubi.create.content.contraptions.AbstractContraptionEntity>();
        for(var hub:hubs(ring)) if(hub.getMovedContraption()!=null) {
            out.add(hub.getMovedContraption());
            out.addAll(com.yourname.radaraddon.ordnance.OrdinanceTelNestOps.tree(hub.getMovedContraption()));
        }
        if(ring.part()!=null) out.add(ring.part());
        return new ArrayList<>(out);
    }
    private List<TurretElevationBlockEntity> aimHubs(TurretRingBlockEntity ring) {
        if(fixedRack==null) return hubs(ring);
        return hubs(ring).stream().filter(h->{
            var nodes=new ArrayList<com.simibubi.create.content.contraptions.AbstractContraptionEntity>();
            if(h.getMovedContraption()!=null) { nodes.add(h.getMovedContraption()); nodes.addAll(com.yourname.radaraddon.ordnance.OrdinanceTelNestOps.tree(h.getMovedContraption())); }
            return nodes.stream().anyMatch(n->n.getContraption()!=null && n.getContraption().getBlocks().containsKey(fixedRack.subtract(n.getContraption().anchor)));
        }).toList();
    }
    private Vec3 forward(com.simibubi.create.content.contraptions.AbstractContraptionEntity child) {
        if(child==null) return new Vec3(0,0,-1);
        var nodes=new ArrayList<com.simibubi.create.content.contraptions.AbstractContraptionEntity>();
        nodes.add(child); nodes.addAll(com.yourname.radaraddon.ordnance.OrdinanceTelNestOps.tree(child));
        for(var node:nodes) if(node.getContraption()!=null) for(var en:node.getContraption().getBlocks().entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
            var info=en.getValue();
            if(fixedRack!=null && !node.getContraption().anchor.offset(en.getKey()).equals(fixedRack)) continue;
            if(com.yourname.radaraddon.ordnance.OrdinanceKind.of(info.state())==com.yourname.radaraddon.ordnance.OrdinanceKind.MOTOR) {
                var layout=com.yourname.radaraddon.ordnance.OrdinanceScan.scanContraptionExact(node.getContraption(),en.getKey());
                if(layout!=null) {
                    Vec3 f=Vec3.atLowerCornerOf(layout.axis.getNormal());
                    return node==child?f:child.reverseRotation(node.applyRotation(f,1),1);
                }
            }
            if(info.state().getBlock() instanceof com.yourname.radaraddon.quad.QuadFrameBlock
                || LaserPodRackScan.classify(info.state(),node.getContraption().anchor.offset(en.getKey()),node.getContraption().presentBlockEntities.get(en.getKey()))!=null) {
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
        var hubs=aimHubs(r); Vec3 f=hubs.isEmpty()?forward(r.part()):forward(hubs.get(0).getMovedContraption());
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
            for(var slot:slots) if((fixedRack==null || fixedRack.equals(slot.pos())) && slot.loaded()) {
                var c=source.getContraption();var local=slot.pos().subtract(c.anchor);var info=c.getBlocks().get(local);
                if(info!=null && info.state().getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock) {
                    if(!(c.presentBlockEntities.get(local) instanceof com.yourname.radaraddon.fleet.FleetLauncherBlockEntity))
                        com.yourname.radaraddon.contraption.ContraptionBlockEntitySwap.sync(c,l,local,info.state(),info.nbt());
                    if(!(c.presentBlockEntities.get(local) instanceof com.yourname.radaraddon.fleet.FleetLauncherBlockEntity fleet)) return false;
                    fleet.setBlockState(info.state());
                    boolean fired=new CrewRackTarget(l,ship,source,slot.pos()).fire(CrewGun.mountOperator(l,slot.pos()),()->fleetShot.start(l,fleet,source,local,slot.pos()));
                    if(fired || fleetShot.pending()) firedAt.put(id,tick);
                    if(fired) next.put(id,(start+n+1)%sources.size());
                    return fired;
                }
                if(new CrewRackTarget(l,ship,source,slot.pos()).fire(CrewGun.mountOperator(l,slot.pos()),()->ContraptionRackAccess.tryFireOn(l,source,slot.pos()))) {
                    firedAt.put(id,tick); next.put(id,(start+n+1)%sources.size()); return true;
                }
            }
        }
        return false;
    }
    private com.yourname.radaraddon.fleet.FleetLauncherBlockEntity fleet(ServerLevel l,Object ship) {
        var r=pick(l,ship);if(r==null || fixedRack==null) return null;
        for(var source:sources(r)) {
            var c=source.getContraption();if(c==null) continue;
            if(c.presentBlockEntities.get(fixedRack.subtract(c.anchor)) instanceof com.yourname.radaraddon.fleet.FleetLauncherBlockEntity f && f.intact()) return f;
        }
        return null;
    }
    public boolean firePending(ServerLevel l,Object ship) { return fleetShot.pending(); }
    public boolean pollFire(ServerLevel l,Object ship,long tick) { return fleetShot.poll(fleet(l,ship)); }
    public int[] rounds(ServerLevel l,Object ship,long tick) {
        var r=pick(l,ship); if(r==null)return new int[3];
        var slots=new ArrayList<LaserPodRackScan.Slot>();
        for(var source:sources(r)) ContraptionRackAccess.collectOn(source,slots,true);
        return new int[]{slots.stream().filter(slot->fixedRack==null || fixedRack.equals(slot.pos())).mapToInt(LaserPodRackScan.Slot::count).sum(),0,0};
    }
    public CrewGunReadout readout(ServerLevel l,Object ship) {
        var gps=gps(l,ship);if(gps!=null && !gps.validProgram()) return new CrewGunReadout(false,rounds(l,ship,l.getGameTime())[0]>0,false,CrewGunRules.R_NO_TARGET);
        if(gps!=null && rounds(l,ship,l.getGameTime())[0]>0 && (!gps.radarReady()||!gps.irReady()||!gps.armReady())) return new CrewGunReadout(false,true,false,CrewGunRules.R_NO_LOCK);
        var fleet=fleet(l,ship);
        if(fleet!=null && fleet.ammo()>0 && !CrewRadarLaunch.ready(l,ship,fleet.kind().round)) return new CrewGunReadout(false,true,false,CrewGunRules.R_NO_LOCK);
        if(fleetShot.pending() || fleet!=null&&fleet.ammo()>0&&!fleet.launchReady()) return new CrewGunReadout(false,true,false,CrewGunRules.R_RELOADING);
        boolean laid=aimErrorDeg(l,ship)<3, loaded=rounds(l,ship,l.getGameTime())[0]>0;
        return new CrewGunReadout(laid,loaded,false,!loaded?CrewGunRules.R_NO_AMMO:!laid?CrewGunRules.R_LAYING:CrewGunRules.R_NONE);
    }
    public double aimErrorDeg(ServerLevel l,Object ship) { return errors.getOrDefault(VsPhysics.shipId(ship),180.0); }
    public void he(ServerLevel l,Object ship,boolean he) {}
    public void release(ServerLevel l,Object ship,long tick,boolean stop) { fleetShot.clear();var r=pick(l,ship); if(r!=null){if(stop && r.lease().holder(tick)==TurretLease.CREW) {
            r.halt(TurretLease.CREW);
            for(var e:aimHubs(r)) e.setTargetAngle(e.currentAngle());
        } r.lease().release(TurretLease.CREW);} }
    public void letGo(ServerLevel l,Object ship,long tick) { fleetShot.clear(); }
    public void forget(long id) { fleetShot.clear();firedAt.remove(id);next.remove(id);errors.remove(id); }
    public void clear() { fleetShot.clear();firedAt.clear();next.clear();errors.clear(); }
}
