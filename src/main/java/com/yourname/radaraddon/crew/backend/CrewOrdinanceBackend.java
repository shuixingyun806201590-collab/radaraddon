package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.ordnance.*;
import com.yourname.radaraddon.turret.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.cannon.ScopeTaovBridge;
import com.yourname.radaraddon.ai.ground.gun.GroundGunHold;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import java.util.*;

/** Full-size physical assemblies. Engine addresses never fall through to another missile or a CBC ammo port. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class CrewOrdinanceBackend implements CrewGunBackend {
    private final BlockPos ring,controller,engine;
    private final CrewRackTurretBackend steering;
    private Vec3 aimPoint;
    private long aimedAt=Long.MIN_VALUE/2;
    private long heldShip;
    public CrewOrdinanceBackend() { this(null,null,null); }
    private CrewOrdinanceBackend(BlockPos ring,BlockPos controller,BlockPos engine) {
        this.ring=ring;this.controller=controller;this.engine=engine;
        steering=ring==null?null:new CrewRackTurretBackend(ring,engine);
    }
    @SubscribeEvent public static void setup(FMLCommonSetupEvent e) { e.enqueueWork(()->CrewGun.register(new CrewOrdinanceBackend(),2)); }
    public List<CrewWeaponMount> weapons(ServerLevel level,Object ship) {
        var out=new LinkedHashMap<BlockPos,CrewWeaponMount>();if(!VsPhysics.isLiveLevel(level)) return List.of();
        for(var ring:TurretGunPort.all(level,ship)) for(var source:CrewRackTurretBackend.sources(ring)) addSource(out,level,source,ring.getBlockPos(),null);
        CrewShipScan.forEach(level,ship,be->{
            if(be instanceof OrdinanceEngineBlockEntity) add(out,null,null,be.getBlockPos());
            else if(TurretFrames.ringAt(level,be.getBlockPos())==null)
                for(var source:OrdinancePlatform.sources(be)) addSource(out,level,source,null,be.getBlockPos());
        });
        return out.values().stream().sorted(Comparator.comparing(CrewWeaponMount::position)).toList();
    }
    private static void addSource(Map<BlockPos,CrewWeaponMount> out,ServerLevel level,
            com.simibubi.create.content.contraptions.AbstractContraptionEntity source,BlockPos ring,BlockPos controller) {
        if(source==null || source.isRemoved() || source.level()!=level || source.getContraption()==null) return;
        var c=source.getContraption();
        for(var entry:c.getBlocks().entrySet()) if(OrdinanceKind.of(entry.getValue().state())==OrdinanceKind.MOTOR)
            add(out,ring,controller,c.anchor.offset(entry.getKey()));
    }
    private static void add(Map<BlockPos,CrewWeaponMount> out,BlockPos ring,BlockPos controller,BlockPos pos) {
        out.putIfAbsent(pos,new CrewWeaponMount(CrewWeaponMount.id("modular_missile",pos),Component.translatable("crew.radaraddon.modular_missile"),pos,
            new CrewOrdinanceBackend(ring,controller,pos.immutable())));
    }
    private OrdinanceMount mount(ServerLevel level,Object ship) {
        if(engine==null) return null;
        if(ring==null && controller==null) return CrewWeaponMounts.block(level,ship,engine) instanceof OrdinanceEngineBlockEntity
            ?new OrdinanceMount(level,null,engine):null;
        var r=ring==null?null:CrewWeaponMounts.ring(level,ship,ring);
        if(ring!=null && r==null) return null;
        var sources=r!=null?CrewRackTurretBackend.sources(r):OrdinancePlatform.sources(CrewWeaponMounts.block(level,ship,controller));
        for(var source:sources) {
            if(source==null || source.getContraption()==null) continue;
            var mount=new OrdinanceMount(level,source,engine.subtract(source.getContraption().anchor));
            if(mount.present()) return mount;
        }
        return null;
    }
    public boolean present(ServerLevel level,Object ship) { var m=mount(level,ship);return m!=null && m.present(); }
    public boolean directCrewControl() { return true; }
    public boolean simpleAmmo(ServerLevel level,Object ship) { return true; }
    public BlockPos heldMount(ServerLevel level,Object ship) { return engine; }
    public boolean ownsMount(ServerLevel level,Object ship,BlockPos pos) {
        if(pos==null) return false;
        if(pos.equals(engine) || pos.equals(controller)) return true;
        var m=mount(level,ship);var layout=m==null?null:m.layout();
        return layout!=null && layout.fromTail.stream().anyMatch(p->pos.equals(m.entity()==null?p:m.entity().getContraption().anchor.offset(p)));
    }
    public int owner(ServerLevel level,Object ship) {
        if(CrewCampaignUnits.campaignUnit(level,VsPhysics.shipId(ship))) return CrewGunRules.OWNER_CAMPAIGN;
        if(steering!=null) return steering.owner(level,ship);
        if(controller!=null) {
            var be=CrewWeaponMounts.block(level,ship,controller);
            if(OrdinancePlatform.handHeld(be) || CrewScopeRead.handHeld(level,ship,controller)) return CrewGunRules.OWNER_HAND;
            int hold=ScopeTaovBridge.taovHold(level,controller);
            if(hold!=ScopeTaovBridge.TAOV_FREE) return hold==ScopeTaovBridge.TAOV_AI?CrewGunRules.OWNER_TAOV:CrewGunRules.OWNER_HAND;
        }
        return CrewGunRules.OWNER_FREE;
    }
    public Vec3 sightLocal(ServerLevel level,Object ship) {
        if(steering!=null) return steering.sightLocal(level,ship);
        return engine==null?null:Vec3.atCenterOf(controller==null?engine:controller).add(0,1,0);
    }
    public void aim(ServerLevel level,Object ship,Vec3 point,long tick) {
        aimPoint=point;aimedAt=tick;
        if(steering!=null) { steering.aim(level,ship,point,tick);return; }
        var m=mount(level,ship);var layout=m==null?null:m.layout();
        var center=layout==null?null:m.worldPoint(layout.yardCenter);
        if(controller!=null && center!=null) OrdinancePlatform.aim(CrewWeaponMounts.block(level,ship,controller),ship,point.subtract(center),m.axis(layout));
    }
    public double aimErrorDeg(ServerLevel level,Object ship) {
        if(steering!=null) return steering.aimErrorDeg(level,ship);
        if(controller==null) return Double.NaN;
        var m=mount(level,ship);var layout=m==null?null:m.layout();var axis=layout==null?null:m.axis(layout);
        var center=layout==null?null:m.worldPoint(layout.yardCenter);
        if(axis==null || center==null || aimPoint==null || level.getGameTime()-aimedAt>1) return 180;
        return Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,axis.dot(aimPoint.subtract(center).normalize())))));
    }
    private static boolean radar(OrdinanceLayout layout) {
        return layout!=null && (layout.guideKind()==OrdinanceKind.GUIDE_ARH || layout.guideKind()==OrdinanceKind.GUIDE_SARH);
    }
    private boolean needsLock(ServerLevel level,Object ship,OrdinanceMount m,OrdinanceLayout layout) {
        return m.profile()==OrdinanceFirePlan.PROF_SAM
            || m.profile()==OrdinanceFirePlan.PROF_AUTO && radar(layout) && m.target()==null && CrewRadar.equipped(level,ship);
    }
    public int[] rounds(ServerLevel level,Object ship,long tick) { var m=mount(level,ship);return new int[]{m!=null && m.layout()!=null?1:0,0,0}; }
    public double maxRange(ServerLevel level,Object ship) { var m=mount(level,ship);var layout=m==null?null:m.layout();return layout==null?0:m.build(layout).rangeM; }
    public CrewGunReadout readout(ServerLevel level,Object ship) {
        var m=mount(level,ship);if(m==null) return CrewGunReadout.NONE;
        var layout=m.layout();if(layout==null || !m.completeData(layout)) return new CrewGunReadout(false,false,false,CrewGunRules.R_INCOMPLETE);
        if(!m.build(layout).fuelReady) return new CrewGunReadout(false,true,false,CrewGunRules.R_FUEL);
        if(OrdinanceFirePlan.needsGps(m.profile()) && m.target()==null) return new CrewGunReadout(false,true,false,CrewGunRules.R_NO_TARGET);
        if(needsLock(level,ship,m,layout) && CrewRadar.locked(level,VsPhysics.shipId(ship))==null) return new CrewGunReadout(false,true,false,CrewGunRules.R_NO_LOCK);
        boolean laid=ring==null && controller==null || aimErrorDeg(level,ship)<3;
        return new CrewGunReadout(laid,true,false,laid?CrewGunRules.R_NONE:CrewGunRules.R_LAYING);
    }
    public boolean fire(ServerLevel level,Object ship,long tick) {
        if(owner(level,ship)>CrewGunRules.OWNER_AI || !CrewGun.crewHolds(level,engine)) return false;
        var m=mount(level,ship);var layout=m==null?null:m.layout();if(layout==null || !readout(level,ship).ready()) return false;
        if(steering!=null) { var r=steering.pick(level,ship);if(r==null || r.stowing() || r.lease().holder(tick)!=TurretLease.CREW) return false; }
        OrdinanceFirePlan plan=new OrdinanceFirePlan();
        plan.profile=m.profile();
        plan.gps=m.target();
        if(needsLock(level,ship,m,layout)) {
            var radar=CrewRadar.locked(level,VsPhysics.shipId(ship));if(radar==null) return false;
            var contact=radar.memory.fireContact(tick);if(contact==null) return false;
            plan=OrdinanceFirePlan.sam(com.yourname.radaraddon.GuidanceMode.PROPORTIONAL,contact.id(),contact.position());
        }
        return OrdinanceLaunch.tryFireExact(m,plan,CrewGun.mountOperator(level,engine));
    }
    public CrewWeaponTarget target(ServerLevel level,Object ship) { var m=mount(level,ship);return m==null?CrewWeaponTarget.NONE:new CrewWeaponTarget(m.programmable(),m.target()); }
    public void target(ServerLevel level,Object ship,Vec3 point) { var m=mount(level,ship);if(m!=null) m.target(point); }
    public CrewWeaponProfile profile(ServerLevel level,Object ship) { var m=mount(level,ship);return m==null?CrewWeaponProfile.NONE:new CrewWeaponProfile(m.profiles(),m.profile()); }
    public void profile(ServerLevel level,Object ship,int choice) { var m=mount(level,ship);if(m!=null) m.profile(choice); }
    public CrewWeaponTools tools(ServerLevel level,Object ship) { var t=target(level,ship);return t.supported()?new CrewWeaponTools(CrewWeaponTools.GPS|CrewWeaponTools.PROFILE,t.point()!=null?CrewWeaponTools.GPS:0):CrewWeaponTools.NONE; }
    public void he(ServerLevel level,Object ship,boolean he) {}
    public void take(ServerLevel level,Object ship,long tick) {
        if(steering!=null) steering.take(level,ship,tick);
        if(controller!=null) {
            if(heldShip==0) OrdinancePlatform.stop(CrewWeaponMounts.block(level,ship,controller));
            heldShip=VsPhysics.shipId(ship);GroundGunHold.hold(heldShip,tick);
        }
    }
    public void release(ServerLevel level,Object ship,long tick,boolean stop) {
        if(steering!=null) steering.release(level,ship,tick,stop);
        if(controller!=null && stop && owner(level,ship)<=CrewGunRules.OWNER_AI) OrdinancePlatform.stop(CrewWeaponMounts.block(level,ship,controller));
        aimPoint=null;aimedAt=Long.MIN_VALUE/2;
    }
    public void letGo(ServerLevel level,Object ship,long tick) { if(steering!=null) steering.letGo(level,ship,tick);if(controller!=null) GroundGunHold.release(VsPhysics.shipId(ship));heldShip=0; }
    public void forget(long id) { if(steering!=null) steering.forget(id);if(controller!=null) GroundGunHold.release(id);heldShip=0;aimPoint=null; }
    public void clear() { if(steering!=null) steering.clear();if(heldShip!=0) GroundGunHold.release(heldShip);heldShip=0;aimPoint=null; }
}
