package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.parachute.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

/** Virtual cargo until the tail passes a loaded landing site. The released hull is the player's actual support vehicle. */
final class ArmorDelivery {
    static Vec3 ramp(Vec3 center,double dx,double dz,double bottom){
        return new Vec3(center.x-43*dx,bottom-12,center.z-43*dz);
    }
    static Vec3 release(ServerLevel l, Object plane, Vec3 zone, double heading, java.util.function.Consumer<String> reason) {
        Vec3 at = VsPhysics.worldPos(plane);
        AABB body = VsPhysics.worldBounds(plane);
        if (at == null || body == null) return null;
        double rad = Math.toRadians(heading);
        Vec3 tail=ramp(at,Math.sin(rad),Math.cos(rad),body.minY);
        if (!ArmorDropRules.inZone(tail.x,tail.z,zone.x,zone.z)) return null;
        return releaseOver(l,"n90m",tail.x,tail.z,tail.y,VsPhysics.shipId(plane),reason);
    }

    static Vec3 releaseOver(ServerLevel l,String model,double x,double z,double height,long transportId,
                            java.util.function.Consumer<String> reason){
        var bp = GroundTankSpawner.blueprint(l,model);
        if (bp == null) { reason.accept("缺少载具蓝图"); return null; }
        Vec3 ground = CampaignGroundTanks.spot(l,bp,x,z);
        if (ground == null) { reason.accept("落区未加载或没有平地"); return null; }
        // The transport may cruise above build height over unknown terrain. Keep the TAOV
        // assembly footprint inside build limits and still validate the entire descent column.
        double y = Math.min(height,l.getMaxBuildHeight()-12);
        if (!ArmorDropRules.clear(x-ground.x,z-ground.z,y,ground.y,l.getMaxBuildHeight())) { reason.accept("落区偏移或净空不足"); return null; }
        AABB corridor = new AABB(ground, new Vec3(ground.x,height+10,ground.z)).inflate(8,0,8);
        if (!l.getWorldBorder().isWithinBounds(corridor)) { reason.accept("落区超出边界"); return null; }
        if (!l.getEntitiesOfClass(ServerPlayer.class,corridor,
                p -> ArmorDropRules.blocksDrop(p.isSpectator(),p instanceof FakePlayer)).isEmpty()) {
            reason.accept("落区有玩家"); return null;
        }
        for (Object hull : VsPhysics.loadedShips(l)) {
            if (ArmorDropRules.isTransport(transportId,VsPhysics.shipId(hull))) continue;
            AABB bounds = VsPhysics.worldBounds(hull);
            if (bounds != null && bounds.intersects(corridor)) { reason.accept("落区有载具"); return null; }
        }
        return new Vec3(ground.x,y,ground.z);
    }

    // Only add a pack in air over an existing roof block. Do not mutate the shared schematic.
    static BlockPos roof(ServerLevel l, Object hull) {
        AABB bounds = VsPhysics.localBounds(hull);
        if (bounds == null || bounds.getYsize()>48) return null;
        BlockPos center = BlockPos.containing(bounds.getCenter());
        for (int ring=0;ring<=4;ring++) for (int dx=-ring;dx<=ring;dx++) for (int dz=-ring;dz<=ring;dz++) {
            if (Math.max(Math.abs(dx),Math.abs(dz))!=ring) continue;
            BlockPos col = center.offset(dx,0,dz);
            if (!CampaignChunks.loaded(l,col) || VsPhysics.shipId(VsPhysics.shipAt(l,col))!=VsPhysics.shipId(hull)) continue;
            for (int y=(int)Math.ceil(bounds.maxY); y>=Math.floor(bounds.minY); y--) {
                BlockPos base = new BlockPos(col.getX(),y,col.getZ());
                if (l.isEmptyBlock(base)) continue;
                if (l.isEmptyBlock(base.above()) && !l.isOutsideBuildHeight(base.above())
                        && l.getBlockState(base).isFaceSturdy(l,base,net.minecraft.core.Direction.UP)) return base.above();
                break;
            }
        }
        return null;
    }

    static BlockPos deliver(FriendlyTank t, ServerPlayer p) {
        ServerLevel l=t.level;
        Object hull=VsPhysics.loadedShipById(l,t.ship);
        if (p==null || !p.isAlive() || p.isSpectator()) return null;
        BlockPos pack=open(l,hull);
        if(pack==null)return null;
        if(t.airlift != null && t.airlift.consume())return pack;
        if(VsPhysics.shipLevel(l,hull) instanceof ServerLevel yard)remove(yard,pack);
        return null;
    }

    // Shared by inventory-backed orders and automatic reinforcements. The latter have no player account.
    static BlockPos open(ServerLevel l,Object hull){
        if(hull==null || RetroCanopyEntity.airBelow(l,hull)<20
                || !(VsPhysics.shipLevel(l,hull) instanceof ServerLevel yard))return null;
        BlockPos pack=roof(yard,hull);
        if(pack==null || !yard.setBlock(pack,ParachuteRegistry.RETRO_CHUTE.get().defaultBlockState(),3))return null;
        if(yard.getBlockEntity(pack) instanceof RetroChuteBlockEntity be && be.openCargo(l,hull))return pack;
        remove(yard,pack);
        return null;
    }

    static boolean landed(ServerLevel l,Object hull,BlockPos pack){
        if(hull==null || !(VsPhysics.shipLevel(l,hull) instanceof ServerLevel yard) || !CampaignChunks.loaded(yard,pack))return false;
        if(yard.getBlockEntity(pack) instanceof RetroChuteBlockEntity be && be.deployed())return false;
        if(RetroCanopyEntity.airBelow(l,hull)>3 || Math.abs(VsPhysics.linearVelocity(hull).y)>1)return false;
        if(VsPhysics.shipId(VsPhysics.shipAt(yard,pack))==VsPhysics.shipId(hull))remove(yard,pack);
        return true;
    }

    static void remove(ServerLevel l, BlockPos pack) {
        if (l.getBlockState(pack).is(ParachuteRegistry.RETRO_CHUTE.get())) l.removeBlock(pack,false);
    }
}
