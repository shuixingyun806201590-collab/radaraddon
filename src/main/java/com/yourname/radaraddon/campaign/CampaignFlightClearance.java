package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.blueprint.BlueprintIO;
import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.worldgen.continent.WonderLayout;
import com.yourname.radaraddon.worldgen.continent.TrunkFlightEnvelope;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.valkyrienskies.core.api.ships.ServerShip;

/** Airport flights only. No extra tickets, block changes or new hulls. */
final class CampaignFlightClearance {
    private static final int[] STEPS={-12,0,12,24,40,64,96,144,208,288,400,544};
    private final long generation;
    private long sampled=-1, anchored, retry, lastCheck=-1;
    private Vec3 anchor;
    private double floor, near, contact;

    CampaignFlightClearance(long generation){this.generation=generation;}

    static boolean active(CampaignUnit u){
        return u.air!=null && (u.kind==CampaignKind.FIGHTER||u.kind==CampaignKind.BOMBER)
                && u.alive()&&!u.pausedHeld&&!AirRoute.runwayMotion(u);
    }

    private static CampaignFlightClearance sample(ServerLevel l,CampaignSavedData d,CampaignUnit u,double dx,double dz){
        CampaignFlightClearance c=u.flightClearance;
        if(c==null||c.generation!=u.generation)u.flightClearance=c=new CampaignFlightClearance(u.generation);
        if(c.sampled>=0&&d.clock>=c.sampled&&d.clock-c.sampled<4)return c;
        c.sampled=d.clock;
        c.floor=c.near=c.contact=Double.NEGATIVE_INFINITY;
        double n=Math.hypot(dx,dz),speed=u.vel.horizontalDistance();
        if(n<.01){dx=u.air.runway.x;dz=u.air.runway.z;n=Math.hypot(dx,dz);}
        if(n<.01){dx=1;dz=0;n=1;}
        dx/=n;dz/=n;
        // The nose can already point away from the slope while the hull is still sliding toward it.
        c.scan(l,u.pos,dx,dz);
        if(speed>8&&(dx*u.vel.x+dz*u.vel.z)<.94*speed)c.scan(l,u.pos,u.vel.x/speed,u.vel.z/speed);
        return c;
    }

    private void scan(ServerLevel l,Vec3 p,double dx,double dz){
        // Terrain is bounded by build height. Airspace above it remains valid for an existing VS hull.
        double high=WonderLayout.corridor(l,p.x,p.z,dx,dz);
        if(high>0)floor=Math.max(floor,Math.min(l.getMaxBuildHeight()+48,high));
        // Keep the near and immediate recovery checks alive when the bridge is still unstreamed.
        var net=TrunkFlightEnvelope.net(l);
        int tower=TrunkFlightEnvelope.ahead(net,p.x,p.z,dx,dz,208);
        if(tower!=Integer.MIN_VALUE)near=Math.max(near,tower+37);
        int here=net.clearance((int)Math.floor(p.x),(int)Math.floor(p.z),16);
        if(here!=Integer.MIN_VALUE)contact=Math.max(contact,here+17);
        var chunks=l.getChunkSource();
        for(int step:STEPS)for(int side=-10;side<=10;side+=10){
            int x=(int)Math.floor(p.x+dx*step-dz*side),z=(int)Math.floor(p.z+dz*step+dx*side);
            var chunk=chunks.getChunkNow(x>>4,z>>4);
            if(chunk==null)continue;
            int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15)+1;
            if(y<=l.getMinBuildHeight())continue;
            floor=Math.max(floor,y+48);
            if(step<=208)near=Math.max(near,y+36);
            if(step<=12)contact=Math.max(contact,y+16);
        }
    }

    static void steer(ServerLevel l,CampaignSavedData d,CampaignUnit u,double[] st){
        if(!active(u))return;
        raise(st,sample(l,d,u,st[0],st[2]).floor-u.pos.y);
    }

    // Do not add speed to the pilot command. Only limit descent or request a climb.
    static void raise(double[] st,double gap){
        double flat=Math.hypot(st[0],st[2]),slope=Math.min(.60,gap/140);
        if(flat<.001||st[1]>=slope*flat)return;
        double scale=1/Math.sqrt(1+slope*slope);
        st[0]*=scale/flat;st[1]=slope*scale;st[2]*=scale/flat;
    }

    static Vec3 route(ServerLevel l,CampaignSavedData d,CampaignUnit u,Vec3 goal){
        if(!active(u))return goal;
        double dx=goal.x-u.pos.x,dz=goal.z-u.pos.z;
        double floor=sample(l,d,u,dx,dz).floor;
        return protectedGoal(u.pos,goal,floor);
    }

    static Vec3 protectedGoal(Vec3 pos,Vec3 goal,double floor){
        // A waypoint several kilometres away must not dilute a climb needed in the next 200 blocks.
        double y=floor;
        if(floor>pos.y)y=Math.max(y,pos.y+Math.min(.6,(floor-pos.y)/140)*Math.hypot(goal.x-pos.x,goal.z-pos.z));
        return goal.y<y?new Vec3(goal.x,y,goal.z):goal;
    }

    static boolean prepareSpawn(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        if(u.air==null)return true;
        if(active(u)){
            Vec3 v=u.vel;
            double floor=sample(l,d,u,v.x,v.z).floor;
            if(u.pos.y<floor)u.pos=new Vec3(u.pos.x,floor,u.pos.z);
        }
        // clearSpawn checks blocks. VS hulls, including a delayed previous launch, are not blocks.
        double half=Math.max(u.kind.dx,u.kind.dz)*.5+5;
        if(occupied(l,u,new AABB(u.pos,u.pos).inflate(half,u.kind.dy*.5+4,half))){
            u.diagnostic="aircraft_spawn_occupied";return false;
        }
        return true;
    }

    private static boolean occupied(ServerLevel l,CampaignUnit u,AABB box){
        for(Object other:WeaponDestructionService.shipCandidates(l,box)){
            if(VsPhysics.shipId(other)==u.shipId||VsPhysics.knownElsewhere(l,other))continue;
            AABB bounds=VsPhysics.worldBounds(other);
            if(bounds!=null&&bounds.intersects(box))return true;
        }
        return false;
    }

    static void live(ServerLevel l,CampaignSavedData d,CampaignUnit u,Object ship){
        if(!active(u)||u.shell||!u.live()||d.paused||Math.floorMod(d.clock+u.contact,4)!=0
                ||CampaignWreck.falling(u)||VsPhysics.isStaticHeld(u.shipId))return;
        CampaignFlightClearance c=sample(l,d,u,u.vel.x,u.vel.z);
        boolean stalled=c.stalled(d.clock,u.pos,u.pos.y<=c.contact);
        double lift=lift(u.pos.y,u.vel.y,c.near);
        if(!stalled&&lift==0)return;
        if(!(ship instanceof ServerShip vs)||!CampaignBodies.matches(vs,u)||VsPhysics.isStaticNow(ship)
                ||VsPhysics.loadedShipById(l,u.shipId)==null||BlueprintIO.hasPlayerOnShip(l,ship))return;
        if(stalled&&c.recover(l,d,u,ship))return;
        if(lift>0)VsPhysics.applyDeltaV(ship,new Vec3(0,lift,0));
    }

    static double lift(double y,double vy,double near){
        if(!Double.isFinite(vy)||y+Math.min(0,vy)*1.5>=near)return 0;
        return Math.max(0,Math.min(6,Math.min(42,(near-y)*.75+12)-vy));
    }

    // A stationary sample alone is insufficient. Require continuous contact and lack of progress.
    boolean stalled(long now,Vec3 p,boolean touching){
        if(!touching||anchor==null||now<lastCheck||now-lastCheck>8||p.distanceToSqr(anchor)>12*12){
            anchor=touching?p:null;anchored=now;
        }
        lastCheck=now;
        if(anchor==null||now-anchored<80||now<retry)return false;
        retry=now+40;
        return true;
    }

    static double recoveryHeight(double y,int buildTop,double radius){
        return Math.max(y+64,buildTop+radius+32);
    }

    private boolean recover(ServerLevel l,CampaignSavedData d,CampaignUnit u,Object ship){
        AABB box=VsPhysics.worldBounds(ship);
        if(box==null||!box.inflate(8).contains(u.pos))return false;
        // Bound a re-levelled hull in every orientation. Above the build ceiling no column or block lookup is needed.
        double radius=new Vec3(Math.max(u.pos.x-box.minX,box.maxX-u.pos.x),
                Math.max(u.pos.y-box.minY,box.maxY-u.pos.y),Math.max(u.pos.z-box.minZ,box.maxZ-u.pos.z)).length()+6;
        if(!Double.isFinite(radius)||radius>64)return false;
        Vec3 pos=new Vec3(u.pos.x,recoveryHeight(u.pos.y,l.getMaxBuildHeight(),radius),u.pos.z);
        AABB dest=new AABB(pos,pos).inflate(radius);
        if(occupied(l,u,dest))return false;
        for(var player:l.players())if(player.getBoundingBox().intersects(dest)||player.getBoundingBox().intersects(box.inflate(3)))return false;
        Vec3 direction=AirRoute.goal(u).subtract(u.pos).multiply(1,0,1);
        if(direction.horizontalDistanceSqr()<1)direction=u.air.runway;
        Vec3 velocity=direction.normalize().scale(Math.min(80,AirRoute.speed(u,1)));
        if(velocity.horizontalDistanceSqr()<1)return false;
        var previous=u.rotation;
        u.rotation=CampaignShell.heading(velocity);
        var orientation=CampaignShell.hull(u);
        u.rotation=previous;
        if(!VS2ShipOps.teleportKinematic(l,ship,pos,orientation,velocity))return false;
        u.rotation=CampaignShell.heading(velocity);
        RadarAddonMod.LOGGER.info("[airport] terrain recovery flight={} ship={} task={} from={} to={}",
                u.air.flight,u.shipId,u.task,u.pos,pos);
        VsPhysics.wake(ship);
        u.pos=pos;u.vel=velocity;u.diagnostic="aircraft_terrain_recovered";
        anchor=null;sampled=-1;retry=d.clock+400;
        d.setDirty();
        return true;
    }
}
