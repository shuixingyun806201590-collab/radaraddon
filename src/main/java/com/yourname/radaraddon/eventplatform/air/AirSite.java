package com.yourname.radaraddon.eventplatform.air;

import com.yourname.radaraddon.eventplatform.EventPlatform;
import com.yourname.radaraddon.campaign.CampaignProtection;
import com.yourname.radaraddon.fleet.FleetLauncherKind;
import com.yourname.radaraddon.guidance.RadiatingEmitterIndex;
import com.yourname.radaraddon.guidance.RadiatingEmitterKind;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.array.ArrayContent;
import com.yourname.radaraddon.array.ArrayCoreEntity;
import com.yourname.radaraddon.array.ArrayPose;
import com.yourname.radaraddon.block.AiCiwsBlock;
import com.yourname.radaraddon.block.entity.AiCiwsBlockEntity;
import com.yourname.radaraddon.campaign.CampaignChunks;
import com.yourname.radaraddon.fleet.FleetLauncherBlock;
import com.yourname.radaraddon.fleet.FleetLauncherBlockEntity;
import com.yourname.radaraddon.fleet.FleetRegistry;
import com.yourname.radaraddon.fleet.FleetStructure;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Only the stamped blocks belong to this site. Never force a chunk or overwrite a later build. */
final class AirSite {
    private AirSite() {}

    private static FleetLauncherKind kind(AirNode n) {
        return "blue".equals(n.side) ? FleetLauncherKind.PATRIOT_PAC2 : FleetLauncherKind.S400_QUAD_48N6;
    }

    private static BlockState root(AirNode n) {
        if(n.close)return RadarAddonMod.AI_CIWS_BLOCK.get().defaultBlockState().setValue(AiCiwsBlock.FACING,n.facing);
        return FleetRegistry.LAUNCHERS.get(kind(n)).get().defaultBlockState()
                .setValue(FleetLauncherBlock.FACING,n.facing).setValue(FleetLauncherBlock.AMMO,AirRules.CAPACITY);
    }

    private static boolean free(ServerLevel l,BlockPos p,ServerPlayer actor) {
        return !l.isOutsideBuildHeight(p) && l.getWorldBorder().isWithinBounds(p) && CampaignChunks.loaded(l,p)
                && !CampaignProtection.locked(l,p) && (actor==null || l.mayInteract(actor,p)) && l.getBlockState(p).isAir() && VsPhysics.shipAt(l,p)==null;
    }

    private static boolean floor(ServerLevel l,BlockPos p) {
        BlockPos below=p.below();
        return !l.isOutsideBuildHeight(below) && CampaignChunks.loaded(l,below)
                && l.getBlockState(below).isFaceSturdy(l,below,Direction.UP);
    }

    static boolean available(ServerLevel l,AirNode n,ServerPlayer actor) {
        if(!free(l,n.pos,actor) || !EventPlatform.base(l.getServer(),n.side).contains(l,n.pos.getCenter()))return false;
        if(actor!=null && !floor(l,n.pos))return false;
        if(n.close)return true;
        if(!free(l,n.radar,actor) || !EventPlatform.base(l.getServer(),n.side).contains(l,n.radar.getCenter())
                || actor!=null && !floor(l,n.radar))return false;
        for(BlockPos offset:FleetStructure.cells(root(n))) {
            var p=n.pos.offset(offset);
            if(!free(l,p,actor) || !EventPlatform.base(l.getServer(),n.side).contains(l,p.getCenter()))return false;
        }
        return true;
    }

    private static boolean stamp(ServerLevel l,BlockPos p,BlockState state,AirNode n,Class<?> expected) {
        if(!l.setBlock(p,state,18))return false;
        var core=l.getBlockEntity(p);
        if(!expected.isInstance(core)) {
            if(l.getBlockState(p).is(state.getBlock()))l.removeBlock(p,false);
            return false;
        }
        core.getPersistentData().putString("eventFixture",n.id);
        core.getPersistentData().putString("eventTeam",n.side);
        core.getPersistentData().putInt("EventCode",EventPlatform.active(l.getServer())?AirRules.code(n.side):0);
        core.setChanged();
        return true;
    }

    static boolean build(ServerLevel l,AirNode n,ServerPlayer actor) {
        if(!available(l,n,actor))return false;
        BlockState state=root(n);
        if(n.close)return stamp(l,n.pos,state,n,AiCiwsBlockEntity.class);
        if(!stamp(l,n.pos,state,n,FleetLauncherBlockEntity.class))return false;
        if(!FleetStructure.fill(l,n.pos,state,actor) ||
                !stamp(l,n.radar,ArrayContent.PATRIOT.defaultBlockState(),n,ArrayCoreEntity.class)) {
            erase(l,n);
            return false;
        }
        var array=(ArrayCoreEntity)l.getBlockEntity(n.radar);
        array.setCallsign(("blue".equals(n.side)?"蓝方":"红方")+"阵地-"+n.id.substring(0,Math.min(8,n.id.length())));
        array.configure(new ArrayPose(net.minecraft.util.Mth.wrapDegrees(n.facing.toYRot()),0,0,0,0,0,1,1),EventPlatform.active(l.getServer()));
        return true;
    }

    static boolean tagged(BlockEntity be,String id) {
        return be!=null && !be.isRemoved() && id.equals(be.getPersistentData().getString("eventFixture"));
    }

    static void identify(ServerLevel l,AirNode n,BlockPos pos,boolean active) {
        var core=ExistingBlockEntities.get(l,pos);
        int code=active?AirRules.code(n.side):0;
        if(tagged(core,n.id) && core.getPersistentData().getInt("EventCode")!=code) {
            core.getPersistentData().putInt("EventCode",code);
            core.setChanged();
        }
    }

    static boolean loaded(ServerLevel l,AirNode n) {
        return CampaignChunks.loaded(l,n.pos) && (n.close || CampaignChunks.loaded(l,n.radar));
    }

    static boolean broken(ServerLevel l,AirNode n) {
        if(CampaignChunks.loaded(l,n.pos)) {
            var be=ExistingBlockEntities.get(l,n.pos);
            if(!l.getBlockState(n.pos).is(root(n).getBlock()) || be!=null && !tagged(be,n.id))return true;
        }
        if(n.close || !CampaignChunks.loaded(l,n.radar))return false;
        var be=ExistingBlockEntities.get(l,n.radar);
        return !l.getBlockState(n.radar).is(ArrayContent.PATRIOT) || be!=null && !tagged(be,n.id);
    }

    static boolean erase(ServerLevel l,AirNode n) {
        boolean clear=remove(l,n.pos,n.id);
        if(!n.close) {
            radiate(l,n,false);
            clear&=remove(l,n.radar,n.id);
            if(!CampaignChunks.loaded(l,n.pos) || ExistingBlockEntities.get(l,n.pos) instanceof FleetLauncherBlockEntity)return clear;
            for(var offset:FleetStructure.cells(root(n))) {
                var part=n.pos.offset(offset);
                if(!CampaignChunks.loaded(l,part))clear=false;
                else if(!part.equals(n.pos) && FleetStructure.owns(l,part,n.pos))clear&=l.removeBlock(part,false);
            }
        }
        return clear;
    }

    private static boolean remove(ServerLevel l,BlockPos p,String id) {
        if(!CampaignChunks.loaded(l,p))return false;
        return !tagged(ExistingBlockEntities.get(l,p),id) || l.removeBlock(p,false);
    }

    static void radiate(ServerLevel l,AirNode n,boolean powered) {
        if(n.close || !n.managed)return;
        boolean available=false;
        var be=ExistingBlockEntities.get(l,n.radar);
        if(be instanceof ArrayCoreEntity array) {
            if(!tagged(array,n.id))return;
            if(array.deployed()!=powered)array.configure(array.pose(),powered);
            available=powered && array.isAntennaAvailable();
            array.commandElectronic(0,0,available);
        }
        if(!available) {RadiatingEmitterIndex.remove(l,n.radar);return;}
        RadiatingEmitterIndex.upsert(l,n.radar,0,RadiatingEmitterKind.SEARCH,true);
        var aim=n.track(l);
        if(aim==null)return;
        var to=aim.pos().subtract(n.radar.getCenter());
        com.yourname.radaraddon.radar.SensorIlluminateIndex.publish(l,aim.shipId(),0,
                com.yourname.radaraddon.sensor.IlluminateKind.TRACK,Math.toDegrees(Math.atan2(to.z,to.x)),1f);
    }
}
