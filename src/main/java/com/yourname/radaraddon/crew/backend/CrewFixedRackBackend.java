package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.bread.cannon.RackNativeFire;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import java.util.*;

/** World racks retain their native firing/arming/ammunition path; a fixed block has no invented aiming motor. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class CrewFixedRackBackend implements CrewGunBackend {
    private final BlockPos position;
    public CrewFixedRackBackend() { this(null); }
    private CrewFixedRackBackend(BlockPos position) { this.position=position; }
    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) { event.enqueueWork(()->CrewGun.register(new CrewFixedRackBackend(),1)); }
    public List<CrewWeaponMount> weapons(ServerLevel level,Object ship) {
        if(!VsPhysics.isLiveLevel(level)) return List.of();
        var out=new TreeMap<BlockPos,CrewWeaponMount>();
        CrewShipScan.forEach(level,ship,be->{if(!be.isRemoved()) add(out,level,ship,be.getBlockPos(),be.getBlockState());});
        CrewShipBlocks.forEach(level,ship,RackNativeFire::supports,(pos,state)->add(out,level,ship,pos,state));
        return List.copyOf(out.values());
    }
    private static void add(Map<BlockPos,CrewWeaponMount> out,ServerLevel level,Object ship,BlockPos pos,BlockState state) {
        if(!RackNativeFire.supports(state)) return;
        var at=VsPhysics.shipAt(level,pos);if(at==null || VsPhysics.shipId(at)!=VsPhysics.shipId(ship)) return;
        out.putIfAbsent(pos,new CrewWeaponMount(CrewWeaponMount.id("fixed_rack",pos),state.getBlock().getName(),pos,new CrewFixedRackBackend(pos.immutable())));
    }
    private BlockState state(ServerLevel level,Object ship) {
        if(position==null || ship==null || !VsPhysics.isLiveLevel(level)) return null;
        var at=VsPhysics.shipAt(level,position);if(at==null || VsPhysics.shipId(at)!=VsPhysics.shipId(ship)) return null;
        var state=ExistingBlockEntities.blockState(level,position);return RackNativeFire.supports(state)?state:null;
    }
    public boolean present(ServerLevel level,Object ship) { return state(level,ship)!=null; }
    public boolean directCrewControl() { return true; }
    public boolean simpleAmmo(ServerLevel level,Object ship) { return true; }
    public BlockPos heldMount(ServerLevel level,Object ship) { return position; }
    public int owner(ServerLevel level,Object ship) { return CrewCampaignUnits.campaignUnit(level,VsPhysics.shipId(ship))?CrewGunRules.OWNER_CAMPAIGN:CrewGunRules.OWNER_FREE; }
    public Vec3 sightLocal(ServerLevel level,Object ship) { return present(level,ship)?Vec3.atCenterOf(position).add(0,1,0):null; }
    public void aim(ServerLevel level,Object ship,Vec3 point,long tick) {}
    public double aimErrorDeg(ServerLevel level,Object ship) { return Double.NaN; }
    private CrewRackTarget gps(ServerLevel level,Object ship) { return new CrewRackTarget(level,ship,null,position); }
    public CrewRackTarget optical(ServerLevel level,Object ship) { return gps(level,ship); }
    public CrewWeaponTools tools(ServerLevel level,Object ship) { return gps(level,ship).tools(); }
    public CrewWeaponTarget target(ServerLevel level,Object ship) { return gps(level,ship).target(); }
    public void target(ServerLevel level,Object ship,Vec3 point) { gps(level,ship).target(point); }
    public int[] rounds(ServerLevel level,Object ship,long tick) { return new int[]{present(level,ship)?RackNativeFire.rounds(level,position):0,0,0}; }
    public CrewGunReadout readout(ServerLevel level,Object ship) {
        if(!present(level,ship)) return CrewGunReadout.NONE;
        if(!gps(level,ship).validProgram()) return new CrewGunReadout(false,RackNativeFire.rounds(level,position)>0,false,CrewGunRules.R_NO_TARGET);
        boolean loaded=RackNativeFire.rounds(level,position)>0,ready=loaded&&RackNativeFire.ready(level,position);
        if(loaded && (!gps(level,ship).radarReady()||!gps(level,ship).irReady()||!gps(level,ship).armReady())) return new CrewGunReadout(false,true,false,CrewGunRules.R_NO_LOCK);
        return new CrewGunReadout(ready,loaded,false,!loaded?CrewGunRules.R_NO_AMMO:ready?CrewGunRules.R_NONE:CrewGunRules.R_RELOADING);
    }
    public boolean fire(ServerLevel level,Object ship,long tick) {
        var operator=CrewGun.mountOperator(level,position);
        return present(level,ship) && owner(level,ship)<=CrewGunRules.OWNER_AI
            && gps(level,ship).fire(operator,()->RackNativeFire.fire(level,position,operator));
    }
    public void he(ServerLevel level,Object ship,boolean he) {}
    public void release(ServerLevel level,Object ship,long tick,boolean stop) {}
}
