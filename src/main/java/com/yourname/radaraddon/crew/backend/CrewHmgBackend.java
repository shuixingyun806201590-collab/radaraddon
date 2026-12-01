package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.bread.block.*;
import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import java.util.*;

/** The real HMG and all stand variants: original belt, limits, barrel transform, CBC projectile and effects. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class CrewHmgBackend implements CrewGunBackend {
    private final BlockPos position;
    private long takenAt=Long.MIN_VALUE/2;
    private double error=180;
    public CrewHmgBackend() { this(null); }
    private CrewHmgBackend(BlockPos position) { this.position=position; }
    @SubscribeEvent public static void setup(FMLCommonSetupEvent e) { e.enqueueWork(()->CrewGun.register(new CrewHmgBackend(),0)); }
    @Override public List<CrewWeaponMount> weapons(ServerLevel level,Object ship) {
        var out=new ArrayList<CrewWeaponMount>();
        CrewShipScan.forEach(level,ship,be->{
            if(be instanceof BreadHmgGun && !be.isRemoved()) out.add(new CrewWeaponMount(CrewWeaponMount.id("hmg",be.getBlockPos()),
                be.getBlockState().getBlock().getName(),be.getBlockPos(),new CrewHmgBackend(be.getBlockPos().immutable())));
        });
        out.sort(Comparator.comparing(CrewWeaponMount::position));return out;
    }
    private BreadHmgGun gun(ServerLevel l,Object ship) {
        return CrewWeaponMounts.block(l,ship,position) instanceof BreadHmgGun g?g:null;
    }
    public boolean present(ServerLevel l,Object ship) { return gun(l,ship)!=null; }
    public boolean directCrewControl() { return true; }
    public boolean automaticFire() { return true; }
    public boolean simpleAmmo(ServerLevel l,Object ship) { return true; }
    public BlockPos heldMount(ServerLevel l,Object ship) { return position; }
    public int owner(ServerLevel l,Object ship) {
        if(CrewCampaignUnits.campaignUnit(l,VsPhysics.shipId(ship))) return CrewGunRules.OWNER_CAMPAIGN;
        var g=gun(l,ship);return g!=null && g.operator()!=null?CrewGunRules.OWNER_HAND:CrewGunRules.OWNER_FREE;
    }
    private Vec3[] pose(ServerLevel l,BreadHmgGun g) {
        return BreadHmgAim.pose(l,position,l.getBlockState(position).getValue(BreadHmgBlock.FACING),g.aimYaw(),g.aimPitch());
    }
    public Vec3 sightLocal(ServerLevel l,Object ship) {
        var g=gun(l,ship);return g==null?null:VsPhysics.pointToLocal(ship,pose(l,g)[0],false);
    }
    public void take(ServerLevel l,Object ship,long tick) {
        if(takenAt==Long.MIN_VALUE/2) takenAt=tick;
        var g=gun(l,ship);
        if(g!=null && g.operator()==null && g.belt()==0 && g.reloadUntil()==Long.MIN_VALUE && BreadHmgAmmo.boxes(g.items())>0) {
            g.setReloadUntil(tick+BreadHmgRules.RELOAD_TICKS);
            ((net.minecraft.world.level.block.entity.BlockEntity)g).setChanged();
        }
    }
    public void aim(ServerLevel l,Object ship,Vec3 target,long tick) {
        var g=gun(l,ship);if(g==null || g.operator()!=null || tick<=takenAt) return;
        var facing=l.getBlockState(position).getValue(BreadHmgBlock.FACING);
        Vec3 d=target.subtract(pose(l,g)[0]).normalize(),built=BreadHmgAim.toBuilt(l,position,d);
        var rel=BreadHmgRules.relAim(built.x,built.y,built.z,facing.toYRot());
        var clamp=BreadHmgRules.clampAim(rel[0],rel[1]);
        if(Math.abs(g.aimYaw()-clamp[0])>.05 || Math.abs(g.aimPitch()-clamp[1])>.05) {
            g.setAim(clamp[0],clamp[1]);
            ((net.minecraft.world.level.block.entity.BlockEntity)g).setChanged();
            l.sendBlockUpdated(position,l.getBlockState(position),l.getBlockState(position),3);
        }
        error=Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,pose(l,g)[1].normalize().dot(d)))));
    }
    public int[] rounds(ServerLevel l,Object ship,long tick) { var g=gun(l,ship);return new int[]{g==null?0:g.belt(),0,0}; }
    public CrewGunReadout readout(ServerLevel l,Object ship) {
        var g=gun(l,ship);if(g==null) return new CrewGunReadout(false,false,false,CrewGunRules.R_NO_GUN);
        long now=l.getGameTime();boolean loading=g.reloadUntil()>now,cooled=now-g.lastShotTick()>=g.fireIntervalTicks();
        boolean loaded=g.belt()>0 && !loading,laid=error<2 && cooled;
        int reason=loading || !cooled?CrewGunRules.R_RELOADING:!loaded?CrewGunRules.R_NO_AMMO:!laid?CrewGunRules.R_LAYING:CrewGunRules.R_NONE;
        return new CrewGunReadout(laid,loaded,false,reason);
    }
    public double aimErrorDeg(ServerLevel l,Object ship) { return error; }
    public boolean fire(ServerLevel l,Object ship,long tick) {
        var g=gun(l,ship);
        if(g==null || g.operator()!=null || tick<=takenAt || !readout(l,ship).ready()) return false;
        boolean fired=BreadHmgFire.fire(l,position,l.getBlockState(position),(net.minecraft.world.level.block.entity.BlockEntity)g);
        if(fired) l.sendBlockUpdated(position,l.getBlockState(position),l.getBlockState(position),3);
        return fired;
    }
    public void he(ServerLevel l,Object ship,boolean he) {}
    public void release(ServerLevel l,Object ship,long tick,boolean stop) { error=180; }
    public void letGo(ServerLevel l,Object ship,long tick) { takenAt=Long.MIN_VALUE/2; }
    public void forget(long id) { takenAt=Long.MIN_VALUE/2;error=180; }
}
