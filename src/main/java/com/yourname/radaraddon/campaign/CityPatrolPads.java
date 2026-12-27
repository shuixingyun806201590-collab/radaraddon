package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.body.GroundBlueprint;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Placement only, using already ticking columns. No terrain edits or chunk tickets. */
final class CityPatrolPads {
    private CityPatrolPads() {}

    static BlockPos surface(ServerLevel l, Vec3 at) {
        BlockPos ground=column(l,at);
        if (ground==null) return null;
        int deck=CampaignRoadQuery.deckY(l,ground.getX(),ground.getZ(),CampaignRoadQuery.hardRadius());
        if (deck!=com.yourname.radaraddon.campaign.road.RoadDeck.NONE && Math.abs(deck-1-ground.getY())>1) return null;
        return ground;
    }

    private static BlockPos column(ServerLevel l, Vec3 at) {
        int x = (int)Math.floor(at.x), z = (int)Math.floor(at.z);
        var c = l.getChunkSource().getChunkNow(x >> 4,z >> 4);
        if (c == null) return null;
        int y = c.getHeight(Heightmap.Types.MOTION_BLOCKING,x & 15,z & 15);
        var p = new BlockPos(x,y,z);
        if (y <= l.getMinBuildHeight() || !l.isPositionEntityTicking(p) || !l.getWorldBorder().isWithinBounds(p)) return null;
        var b = c.getBlockState(p);
        if (b.is(BlockTags.LEAVES) || b.is(BlockTags.LOGS) || b.hasBlockEntity() || !b.getFluidState().isEmpty()
                || !b.isFaceSturdy(l,p,net.minecraft.core.Direction.UP)) return null;
        return p;
    }

    static BlockPos armor(ServerLevel l, Vec3 at, GroundBlueprint bp) {
        BlockPos p = surface(l,at);
        if (p == null || bp == null || bp.size.getY() > 16) return null;
        int radius = Math.max(Math.max(bp.tel.getX(),bp.size.getX()-1-bp.tel.getX()),
                Math.max(bp.tel.getZ(),bp.size.getZ()-1-bp.tel.getZ()))+1;
        if (radius>16) return null;
        int low = p.getY(), high = low;
        for (int x=-radius; x<=radius; x++) for (int z=-radius; z<=radius; z++) {
            var q = column(l,at.add(x,0,z));
            if (q == null) return null;
            low = Math.min(low,q.getY());
            high = Math.max(high,q.getY());
            if (high-low>1) return null;
        }
        var box = new AABB(p).inflate(radius+1,0,radius+1).expandTowards(0,bp.size.getY()+5,0);
        if (!l.getEntitiesOfClass(LivingEntity.class,box,e -> e.isAlive() && !e.isSpectator()).isEmpty()
                || VsPhysics.loadedShipsIn(l,box,new long[1],0)!=0) return null;
        return new BlockPos(p.getX(),high,p.getZ());
    }

    static boolean build(ServerLevel l,CityRoadPatrol p,int i,net.minecraft.server.level.ServerPlayer viewer,String team) {
        var bp = GroundTankSpawner.blueprint(l,"n54");
        var axis = p.axis();
        var at = p.pos().add(axis.scale((i == 0 ? 15 : -15) + ((p.turn % 5)-2)*4));
        var pad = armor(l,at,bp);
        if (pad==null) return false;
        var point = new Vec3(pad.getX()+.5,pad.getY(),pad.getZ()+.5);
        var v = new FrontTank(p.parked[i].token,p.home,viewer.getUUID(),team);
        v.patrol = true;
        v.build = GroundTankSpawner.front(l,point,Math.toDegrees(Math.atan2(-axis.x,axis.z)),
                p.home ? team : null,v.token);
        if (v.build == null) return false;
        v.assembly = pad;
        p.tanks[i] = v;
        v.build.streetCheck(() -> !p.retiring && p.tanks[i] == v && pad.equals(armor(l,point,bp)));
        return true;
    }

    static boolean squad(ServerLevel l,CityRoadPatrol p,int squad) {
        var axis = p.axis();
        var right = new Vec3(-axis.z,0,axis.x);
        boolean spawned = false;
        for (int j=0; j<5; j++) {
            int i = squad*5+j;
            if (p.roster.replacement(i) || p.troops.at(i)!=null) continue;
            var point = p.pos().add(right.scale((squad==0?1:-1)*(5+(p.turn%3)))).add(axis.scale(2*j-4));
            var ground = surface(l,point);
            if (ground==null) continue;
            var start = ground.above();
            var box = new AABB(start).expandTowards(0,1,0);
            if (!l.noCollision(box) || VsPhysics.loadedShipsIn(l,box,new long[1],0)!=0
                    || !l.getEntitiesOfClass(LivingEntity.class,box).isEmpty()) continue;
            spawned |= p.troops.spawn(l,i,start,start,(float)Math.toDegrees(Math.atan2(-axis.x,axis.z)),java.util.List.of());
        }
        return spawned;
    }
}
