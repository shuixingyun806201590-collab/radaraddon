package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.quad.*;
import com.yourname.radaraddon.turret.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import java.util.*;

/** Four physical lanes, including empty lanes on a previously loaded engine frame. No shadow magazine. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class CrewQuadBackend implements CrewGunBackend {
    private final BlockPos ring,engine;
    private final int slot;
    private final CrewRackTurretBackend steering;
    public CrewQuadBackend() { this(null,null,0); }
    private CrewQuadBackend(BlockPos ring,BlockPos engine,int slot) {
        this.ring=ring;this.engine=engine;this.slot=slot;steering=ring==null?null:new CrewRackTurretBackend(ring,engine);
    }
    @SubscribeEvent public static void setup(FMLCommonSetupEvent e) { e.enqueueWork(()->CrewGun.register(new CrewQuadBackend(),2)); }
    public List<CrewWeaponMount> weapons(ServerLevel level,Object ship) {
        var out=new ArrayList<CrewWeaponMount>();if(!VsPhysics.isLiveLevel(level)) return out;
        CrewShipScan.forEach(level,ship,be->{if(be instanceof QuadFrameEntity frame && !frame.isRemoved() && frame.launcher()) add(out,null,frame.getBlockPos());});
        for(var ring:TurretGunPort.all(level,ship)) for(var source:CrewRackTurretBackend.sources(ring)) {
            if(source.isRemoved() || source.level()!=level) continue;
            var c=source.getContraption();if(c==null) continue;
            for(var en:c.presentBlockEntities.entrySet()) if(en.getValue() instanceof QuadFrameEntity frame && frame.launcher()
                && c.getBlocks().get(en.getKey())!=null && c.getBlocks().get(en.getKey()).state().getBlock() instanceof QuadFrameBlock)
                add(out,ring.getBlockPos(),c.anchor.offset(en.getKey()));
        }
        out.sort(Comparator.comparing(CrewWeaponMount::position).thenComparing(m->m.id()));return out;
    }
    private static void add(List<CrewWeaponMount> out,BlockPos ring,BlockPos position) {
        for(int slot=0;slot<4;slot++) out.add(new CrewWeaponMount(CrewWeaponMount.id("quad_lane_"+slot,position),
            Component.translatable("crew.radaraddon.quad_lane",slot+1),position,new CrewQuadBackend(ring,position.immutable(),slot)));
    }
    private QuadMount mount(ServerLevel level,Object ship) {
        if(engine==null) return null;
        if(ring==null) return CrewWeaponMounts.block(level,ship,engine) instanceof QuadFrameEntity f && f.launcher()?new QuadMount(level,null,engine):null;
        var r=CrewWeaponMounts.ring(level,ship,ring);if(r==null) return null;
        for(var source:CrewRackTurretBackend.sources(r)) {
            var c=source.getContraption();if(c==null) continue;
            var mount=new QuadMount(level,source,engine.subtract(c.anchor));var f=mount.frame();
            if(f!=null && f.launcher()) return mount;
        }
        return null;
    }
    public boolean present(ServerLevel level,Object ship) { return mount(level,ship)!=null; }
    public boolean directCrewControl() { return true; }
    public boolean simpleAmmo(ServerLevel level,Object ship) { return true; }
    public BlockPos heldMount(ServerLevel level,Object ship) { return engine; }
    public int owner(ServerLevel level,Object ship) { return steering==null?(CrewCampaignUnits.campaignUnit(level,VsPhysics.shipId(ship))?CrewGunRules.OWNER_CAMPAIGN:CrewGunRules.OWNER_FREE):steering.owner(level,ship); }
    public Vec3 sightLocal(ServerLevel level,Object ship) { return steering==null?engine==null?null:Vec3.atCenterOf(engine).add(0,1,0):steering.sightLocal(level,ship); }
    public void aim(ServerLevel level,Object ship,Vec3 point,long tick) { if(steering!=null) steering.aim(level,ship,point,tick); }
    public double aimErrorDeg(ServerLevel level,Object ship) { return steering==null?Double.NaN:steering.aimErrorDeg(level,ship); }
    public int[] rounds(ServerLevel level,Object ship,long tick) { var m=mount(level,ship);return new int[]{m!=null && QuadAssembly.scan(m,slot).complete()?1:0,0,0}; }
    public CrewGunReadout readout(ServerLevel level,Object ship) {
        var m=mount(level,ship);if(m==null) return CrewGunReadout.NONE;
        var lane=QuadAssembly.scan(m,slot);
        if(!lane.complete()) return new CrewGunReadout(false,false,false,lane.parts().isEmpty()?CrewGunRules.R_NO_AMMO:CrewGunRules.R_INCOMPLETE);
        if(lane.target()==null) return new CrewGunReadout(false,true,false,CrewGunRules.R_NO_TARGET);
        boolean laid=steering==null || aimErrorDeg(level,ship)<3;
        return new CrewGunReadout(laid,true,false,laid?CrewGunRules.R_NONE:CrewGunRules.R_LAYING);
    }
    public boolean fire(ServerLevel level,Object ship,long tick) {
        var m=mount(level,ship);if(m==null || owner(level,ship)>CrewGunRules.OWNER_AI) return false;
        if(steering!=null) {
            var r=steering.pick(level,ship);
            if(r==null || r.stowing() || r.lease().holder(tick)!=TurretLease.CREW || !(aimErrorDeg(level,ship)<3)) return false;
        }
        return "fired".equals(QuadAssembly.fire(m,slot,CrewGun.mountOperator(level,engine)));
    }
    public CrewWeaponTarget target(ServerLevel level,Object ship) {
        var m=mount(level,ship);if(m==null) return CrewWeaponTarget.NONE;
        var lane=QuadAssembly.scan(m,slot);return new CrewWeaponTarget(lane.complete(),lane.target());
    }
    public void target(ServerLevel level,Object ship,Vec3 point) {
        var m=mount(level,ship);if(m==null) return;
        var guidance=QuadAssembly.scan(m,slot).guidance();if(guidance!=null) guidance.target(slot,point);
    }
    public CrewWeaponTools tools(ServerLevel level,Object ship) { var t=target(level,ship);return t.supported()?new CrewWeaponTools(CrewWeaponTools.GPS,t.point()!=null?CrewWeaponTools.GPS:0):CrewWeaponTools.NONE; }
    public void he(ServerLevel level,Object ship,boolean he) {}
    public void take(ServerLevel level,Object ship,long tick) { if(steering!=null) steering.take(level,ship,tick); }
    public void release(ServerLevel level,Object ship,long tick,boolean stop) { if(steering!=null) steering.release(level,ship,tick,stop); }
    public void letGo(ServerLevel level,Object ship,long tick) { if(steering!=null) steering.letGo(level,ship,tick); }
    public void forget(long id) { if(steering!=null) steering.forget(id); }
    public void clear() { if(steering!=null) steering.clear(); }
}
