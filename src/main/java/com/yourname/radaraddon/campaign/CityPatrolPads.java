package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.GroundModel;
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

    static BlockPos column(ServerLevel l, Vec3 at) {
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

    /** A single straight start on a level road. Use the navigator for turns, slopes and obstacles. */
    static boolean straight(ServerLevel l,long id,Vec3 from,Vec3 end,GroundModel model) {
        var axis=end.subtract(from).normalize();
        var right=new Vec3(-axis.z,0,axis.x);
        var ground=surface(l,from);
        if (ground==null || Math.abs(ground.getY()+1-from.y)>model.height+1) return false;
        int width=(int)Math.ceil(model.width/2);
        int length=(int)Math.ceil(end.distanceTo(from)+model.length/2);
        if (length>16 || width>4) return false;
        for (int k=1;k<=length;k++) {
            var center=from.add(axis.scale(k));
            for(int x=-width;x<=width;x++) {
                var pos=column(l,center.add(right.scale(x)));
                if(pos==null || pos.getY()!=ground.getY()) return false;
            }
        }
        var box=new AABB(from,from.add(axis.scale(length))).inflate(width,model.height,width);
        long[] hull=new long[1];
        int count=VsPhysics.loadedShipsIn(l,box,hull,0);
        return count==1 && hull[0]==id
                && l.getEntitiesOfClass(LivingEntity.class,box,e->e.isAlive() && !e.isSpectator()).isEmpty();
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

    // The folded body, feet and temporary WEST-facing tail occupy different envelopes.
    private static BlockPos pad(ServerLevel l,Vec3 at,GroundBlueprint bp,double yaw) {
        if (bp==null || !bp.stalker()) return armor(l,at,bp);
        var p=surface(l,at);
        if (p==null) return null;
        var top=Vec3.atBottomCenterOf(p.above());
        return com.yourname.radaraddon.ai.ground.body.GroundS50Site.clear(l,top,yaw,true) ? p : null;
    }

    // Avoid a four-chunk junction under a cold suspension. Stay on the road axis and
    // prefer the closest offset with a wheelbase clear of at least one boundary.
    private static Vec3 support(Vec3 at,Vec3 axis) {
        Vec3 best=at;
        double clearance=0;
        for (int k=0;k<=12;k++) {
            var q=at.add(axis.scale((k%2==0?-1:1)*((k+1)/2)));
            double x=Math.floorMod((int)Math.floor(q.x),16)+.5;
            double z=Math.floorMod((int)Math.floor(q.z),16)+.5;
            double room=Math.max(Math.min(x,16-x),Math.min(z,16-z));
            if (room>clearance) { best=q; clearance=room; }
            if (clearance>=6) break;
        }
        return best;
    }

    static boolean build(ServerLevel l,CampaignSavedData d,CityRoadPatrol p,int i,net.minecraft.server.level.ServerPlayer viewer,String team) {
        String model=p.model(i);
        var bp = GroundTankSpawner.blueprint(l,model);
        var axis = p.axis();
        double yaw=Math.toDegrees(Math.atan2(-axis.x,axis.z));
        double offset=p.wide() ? 24 : 15;
        var at = p.pos().add(axis.scale((i==0?offset:-offset)+((p.turn%5)-2)*4));
        if(!p.bionic && p.attempts==0) at=support(at,axis);
        if(bp==null || ("s50".equals(model) && !bp.stalker())){
            if("s50".equals(model))com.yourname.radaraddon.ai.ground.body.GroundS50Site.reject(l,at,
                    com.yourname.radaraddon.ai.ground.body.GroundS50Site.SCHEMATIC_MISSING);
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[CityPatrol] town={} missing blueprint {}",p.town,model);
            return false;
        }
        boolean heavy=CityHeavy.heavy(model);
        var pad = heavy ? HeavySite.near(l,at,bp,yaw) : pad(l,at,bp,yaw);
        if (pad==null) return false;
        var point = new Vec3(pad.getX()+.5,pad.getY(),pad.getZ()+.5);
        int height=bp.stalker()?com.yourname.radaraddon.ai.ground.body.GroundS50Site.lift(l,point.add(0,1,0),yaw,0):0;
        if(height<0){com.yourname.radaraddon.ai.ground.body.GroundS50Site.reject(l,point,height);return false;}
        var v = new FrontTank(p.parked[i].token,p.home,viewer.getUUID(),team);
        v.patrol = true;
        v.model=model;
        v.build = GroundTankSpawner.front(l,point,yaw,p.home ? team : null,v.token,model);
        if (v.build == null) return false;
        v.assembly = pad;
        p.tanks[i] = v;
        if(bp.stalker()){
            v.build.dropHeight(height);
            v.build.streetCheck(()->!p.retiring && p.tanks[i]==v && !CityRoadPatrols.suspended(l,d,p.town)
                    && HeavySite.recheck(l,pad,yaw,height));
        }else v.build.streetCheck(() -> !p.retiring && p.tanks[i] == v && !CityRoadPatrols.suspended(l,d,p.town)
                && pad.equals(heavy?HeavySite.check(l,point,bp,yaw,false):pad(l,point,bp,yaw)));
        return true;
    }

    static boolean squad(ServerLevel l,CityRoadPatrol p,int squad) {
        var axis = p.axis();
        var right = new Vec3(-axis.z,0,axis.x);
        boolean spawned = false;
        for (int j=0; p.start(squad)+j<p.end(squad); j++) {
            int i = p.start(squad)+j;
            if (p.roster.replacement(i) || p.troops.at(i)!=null) continue;
            // If a moving hull or a tree covers the shoulder, keep the same flank and try aft.
            for (int pad=0;pad<3;pad++) {
                int side=(p.wide()?13:6)+p.turn%3+(pad==1?3:0);
                var point = p.pos().add(right.scale(squad==0?side:-side)).add(axis.scale(2*j-4-pad*5));
                var ground = surface(l,point);
                if (ground==null) continue;
                var start = ground.above();
                var box = new AABB(start).expandTowards(0,1,0);
                if (!l.noCollision(box) || VsPhysics.loadedShipsIn(l,box,new long[1],0)!=0
                        || !l.getEntitiesOfClass(LivingEntity.class,box).isEmpty()) continue;
                spawned |= p.troops.spawn(l,i,start,start,(float)Math.toDegrees(Math.atan2(-axis.x,axis.z)),java.util.List.of());
                break;
            }
        }
        return spawned;
    }
}
