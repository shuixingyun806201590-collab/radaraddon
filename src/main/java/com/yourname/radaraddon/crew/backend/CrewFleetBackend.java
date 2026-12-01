package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import java.util.*;

/** Fixed vehicle launchers. Native lids, cells, launch attitude, ammo and guidance remain with the launcher. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class CrewFleetBackend implements CrewGunBackend {
    private final BlockPos position;
    private final CrewFleetShot shot=new CrewFleetShot();
    public CrewFleetBackend() { this(null); }
    private CrewFleetBackend(BlockPos pos) { position=pos; }
    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) { event.enqueueWork(()->CrewGun.register(new CrewFleetBackend(),1)); }
    public List<CrewWeaponMount> weapons(ServerLevel level,Object ship) {
        var out=new ArrayList<CrewWeaponMount>();
        if(!VsPhysics.isLiveLevel(level)) return out;
        CrewShipScan.forEach(level,ship,be->{
            if(be instanceof FleetLauncherBlockEntity f && !f.isRemoved() && f.intact()) {
                var p=f.getBlockPos().immutable();
                out.add(new CrewWeaponMount(CrewWeaponMount.id("fleet_launcher",p),f.getBlockState().getBlock().getName(),p,new CrewFleetBackend(p)));
            }
        });
        out.sort(Comparator.comparing(CrewWeaponMount::position));return out;
    }
    private FleetLauncherBlockEntity launcher(ServerLevel level,Object ship) {
        return CrewWeaponMounts.block(level,ship,position) instanceof FleetLauncherBlockEntity f && f.intact()?f:null;
    }
    public boolean present(ServerLevel level,Object ship) { return launcher(level,ship)!=null; }
    public boolean directCrewControl() { return true; }
    public boolean simpleAmmo(ServerLevel level,Object ship) { return true; }
    public BlockPos heldMount(ServerLevel level,Object ship) { return position; }
    public int owner(ServerLevel level,Object ship) { return CrewCampaignUnits.campaignUnit(level,VsPhysics.shipId(ship))?CrewGunRules.OWNER_CAMPAIGN:CrewGunRules.OWNER_FREE; }
    public Vec3 sightLocal(ServerLevel level,Object ship) { return launcher(level,ship)==null?null:Vec3.atCenterOf(position).add(0,1,0); }
    // A fixed launcher has no motor; aiming a sight must not rotate its block or replace its seeker contract.
    public void aim(ServerLevel level,Object ship,Vec3 point,long tick) {}
    public double aimErrorDeg(ServerLevel level,Object ship) { return Double.NaN; }
    private CrewRackTarget gps(ServerLevel level,Object ship) { return new CrewRackTarget(level,ship,null,position); }
    public CrewWeaponTools tools(ServerLevel level,Object ship) { return gps(level,ship).tools(); }
    public CrewRackTarget optical(ServerLevel level,Object ship) { return gps(level,ship); }
    public CrewWeaponTarget target(ServerLevel level,Object ship) { return gps(level,ship).target(); }
    public void target(ServerLevel level,Object ship,Vec3 point) { if(!firePending(level,ship)) gps(level,ship).target(point); }
    public int[] rounds(ServerLevel level,Object ship,long tick) { var f=launcher(level,ship);return new int[]{f==null?0:f.ammo(),0,0}; }
    public CrewGunReadout readout(ServerLevel level,Object ship) {
        var f=launcher(level,ship);if(f==null) return CrewGunReadout.NONE;
        if(!gps(level,ship).validProgram()) return new CrewGunReadout(false,f.ammo()>0,false,CrewGunRules.R_NO_TARGET);
        if(f.ammo()>0 && (!CrewRadarLaunch.ready(level,ship,f.kind().round)||!gps(level,ship).armReady())) return new CrewGunReadout(false,true,false,CrewGunRules.R_NO_LOCK);
        boolean loaded=f.ammo()>0,busy=!f.launchReady()&&loaded||shot.pending();
        return new CrewGunReadout(!busy,loaded,false,busy?CrewGunRules.R_RELOADING:loaded?CrewGunRules.R_NONE:CrewGunRules.R_NO_AMMO);
    }
    public boolean fire(ServerLevel level,Object ship,long tick) {
        var f=launcher(level,ship);
        return f!=null && owner(level,ship)<=CrewGunRules.OWNER_AI
            && gps(level,ship).fire(CrewGun.mountOperator(level,position),()->shot.start(level,f,null,position,position));
    }
    public boolean firePending(ServerLevel level,Object ship) { return shot.pending(); }
    public boolean pollFire(ServerLevel level,Object ship,long tick) { return shot.poll(launcher(level,ship)); }
    public void he(ServerLevel level,Object ship,boolean he) {}
    public void release(ServerLevel level,Object ship,long tick,boolean stop) { shot.clear(); }
    public void letGo(ServerLevel level,Object ship,long tick) { shot.clear(); }
    public void forget(long id) { shot.clear(); }
    public void clear() { shot.clear(); }
}
