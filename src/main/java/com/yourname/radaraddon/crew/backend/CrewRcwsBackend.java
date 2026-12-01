package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.rcws.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import java.util.*;

/** Every real RCWS gun / heavy station missile channel, separately selectable while sharing its physical servo. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class CrewRcwsBackend implements CrewGunBackend {
    private final BlockPos position;
    private final boolean missile;
    private RcwsStationBlockEntity held;
    private Vec3 wanted;
    public CrewRcwsBackend() { this(null,false); }
    private CrewRcwsBackend(BlockPos position,boolean missile) { this.position=position;this.missile=missile; }
    @SubscribeEvent public static void setup(FMLCommonSetupEvent e) { e.enqueueWork(()->CrewGun.register(new CrewRcwsBackend(),1)); }
    public List<CrewWeaponMount> weapons(ServerLevel level,Object ship) {
        var out=new ArrayList<CrewWeaponMount>();
        if(!VsPhysics.isLiveLevel(level)) return out;
        CrewShipScan.forEach(level,ship,be->{
            if(be instanceof RcwsStationBlockEntity station && !be.isRemoved()) {
                var pos=be.getBlockPos().immutable();var name=be.getBlockState().getBlock().getName();
                out.add(new CrewWeaponMount(CrewWeaponMount.id("rcws_gun",pos),name,pos,new CrewRcwsBackend(pos,false)));
                if(station.heavy() && !station.pod()) out.add(new CrewWeaponMount(CrewWeaponMount.id("rcws_heat",pos),
                    Component.translatable("crew.radaraddon.weapon_rcws_missile",name),pos,new CrewRcwsBackend(pos,true)));
            }
        });
        out.sort(Comparator.comparing(CrewWeaponMount::position).thenComparing(m->m.id()));return out;
    }
    private RcwsStationBlockEntity station(ServerLevel level,Object ship) {
        return CrewWeaponMounts.block(level,ship,position) instanceof RcwsStationBlockEntity st && (!missile || st.heavy()&&!st.pod())?st:null;
    }
    public boolean present(ServerLevel level,Object ship) { return station(level,ship)!=null; }
    public boolean directCrewControl() { return true; }
    public boolean automaticFire() { return !missile; }
    public boolean simpleAmmo(ServerLevel level,Object ship) { return true; }
    public BlockPos heldMount(ServerLevel level,Object ship) { return position; }
    public int owner(ServerLevel level,Object ship) {
        if(CrewCampaignUnits.campaignUnit(level,VsPhysics.shipId(ship))) return CrewGunRules.OWNER_CAMPAIGN;
        var st=station(level,ship);return st!=null && RcwsCrewControl.manual(st)?CrewGunRules.OWNER_HAND:CrewGunRules.OWNER_FREE;
    }
    public Vec3 sightLocal(ServerLevel level,Object ship) {
        var st=station(level,ship);if(st==null) return null;
        var eye=RcwsMountPose.worldPoint(level,position,RcwsMountPose.optic(position,st.getBlockState(),st.yaw(),st.pitch()));
        return eye==null?null:VsPhysics.pointToLocal(ship,eye,false);
    }
    public void take(ServerLevel level,Object ship,long tick) {
        var st=station(level,ship);if(st==null || RcwsCrewControl.manual(st)) return;
        if(held!=st) { held=st;wanted=null;RcwsCrewControl.begin(st,level); }
        RcwsCrewControl.service(st);
    }
    public void aim(ServerLevel level,Object ship,Vec3 target,long tick) {
        var st=station(level,ship);if(st==null || held!=st || RcwsCrewControl.manual(st)) return;
        wanted=target;RcwsCrewControl.aim(st,level,target,tick);
    }
    public double aimErrorDeg(ServerLevel level,Object ship) {
        var st=station(level,ship);if(st==null || held!=st) return 180;
        Vec3 point=st.crewLockPoint(level);if(point==null) point=wanted;
        Vec3 from=st.worldMuzzle(),look=st.worldLook();
        if(point==null || from==null || look==null || point.distanceToSqr(from)<1e-8) return 180;
        return Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,point.subtract(from).normalize().dot(look.normalize())))));
    }
    public int[] rounds(ServerLevel level,Object ship,long tick) { var st=station(level,ship);return new int[]{st==null?0:missile?st.heatAmmo():st.gunAmmo(),0,0}; }
    public CrewGunReadout readout(ServerLevel level,Object ship) {
        var st=station(level,ship);if(st==null) return CrewGunReadout.NONE;
        boolean loaded=(missile?st.heatAmmo():st.gunAmmo())>0,cooled=(missile?st.heatLeft():st.gunLeft())==0;
        boolean laid=aimErrorDeg(level,ship)<2;
        return new CrewGunReadout(laid&&cooled,loaded,false,!loaded?CrewGunRules.R_NO_AMMO:!cooled?CrewGunRules.R_RELOADING:!laid?CrewGunRules.R_LAYING:CrewGunRules.R_NONE);
    }
    public boolean fire(ServerLevel level,Object ship,long tick) {
        var st=station(level,ship);
        if(st==null || held!=st || RcwsCrewControl.manual(st) || !readout(level,ship).ready()) return false;
        int before=missile?st.heatAmmo():st.gunAmmo();
        var operator=CrewGun.mountOperator(level,position);
        if(missile) st.fireHeat(level,operator);else st.fireGun(level,operator);
        return (missile?st.heatAmmo():st.gunAmmo())<before;
    }
    public CrewWeaponTools tools(ServerLevel level,Object ship) {
        var st=station(level,ship);if(st==null) return CrewWeaponTools.NONE;
        int supported=CrewWeaponTools.STABILIZER | (st.heavy()?CrewWeaponTools.LOCK|CrewWeaponTools.PROXIMITY|CrewWeaponTools.LASER:0);
        return new CrewWeaponTools(supported,(st.crewLockPoint(level)!=null?CrewWeaponTools.LOCK:0) | (st.lasing()?CrewWeaponTools.LASER:0)
            | (st.stab()?CrewWeaponTools.STABILIZER:0) | (st.prox()?CrewWeaponTools.PROXIMITY:0));
    }
    public void tool(ServerLevel level,Object ship,int action) {
        var st=station(level,ship);if(st==null || held!=st || RcwsCrewControl.manual(st) || !tools(level,ship).supports(action)) return;
        switch(action) {
            case CrewWeaponTools.LOCK -> { if(st.lockShip()!=0) st.clearLock();else st.lockAlongSight(level); }
            case CrewWeaponTools.LASER -> st.toggleLaser(level);
            case CrewWeaponTools.STABILIZER -> st.setStab(!st.stab());
            case CrewWeaponTools.PROXIMITY -> st.toggleProx();
            default -> { }
        }
        RcwsCrewControl.service(st);
    }
    public void he(ServerLevel level,Object ship,boolean he) {}
    public void release(ServerLevel level,Object ship,long tick,boolean stop) { wanted=null; }
    public void letGo(ServerLevel level,Object ship,long tick) {
        var st=station(level,ship);
        if(st!=null && held==st && !RcwsCrewControl.manual(st)) RcwsCrewControl.end(st,level);
        held=null;wanted=null;
    }
    public void forget(long id) { held=null;wanted=null; }
}
