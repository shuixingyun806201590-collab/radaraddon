package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.ai.tac.FrontHeliWeapons;
import com.yourname.radaraddon.campaign.soldier.FrontPlatoon;
import com.yourname.radaraddon.campaign.soldier.FriendlySoldier;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.combat.TargetIff;
import com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One patrol per occupied section. The director gives it a line, never an enemy track. */
final class FrontHelicopters {
    // Nodes use -1..-16, sites and towns start at -1000. This survives shell/virtual transitions.
    static final int GROUP=-900;
    static final double ALERT=600, REPLY=800, LOW=180, LINE=400;
    private static final int GRACE=160;
    private final long hull,generation;
    private final FrontHeliWeapons stores=new FrontHeliWeapons();
    private UUID aggressor,contact;
    private long angryUntil,scanAt,evadeUntil,flareAt,releaseAt,rocketAt;
    private long admitting=-1;
    private Vec3 escape,runOut,trench;
    private boolean taking;
    private long flown=-1;

    private FrontHelicopters(CampaignUnit u){hull=u.shipId;generation=u.generation;}
    private static FrontHelicopters state(CampaignUnit u){
        var s=u.heliLayer;
        if(s==null || s.hull!=u.shipId || s.generation!=u.generation)u.heliLayer=s=new FrontHelicopters(u);
        return s;
    }
    static boolean managed(CampaignUnit u){
        return u.kind==CampaignKind.HELI && u.group==GROUP && u.reinforcement && u.air==null;
    }
    static boolean available(CampaignUnit u){
        return u.kind==CampaignKind.HELI && u.alive() && !u.shell && u.fuel>60
                && (u.task.equals("REINFORCE")||u.task.equals("ENGAGE")||u.task.equals("INVESTIGATE")
                    ||u.task.equals("PATROL")) && u.supportTown<0 && u.air==null;
    }
    static boolean canEngage(ServerLevel l,CampaignSavedData d,ServerPlayer p){
        if(p==null || !p.isAlive() || p.serverLevel()!=l || CampaignIntel.exempt(d,p))return false;
        long id=CampaignIntel.playerShip(p);
        if(id>0 && CampaignIff.protectedHull(l,d,new TargetIff(0,0),id))return false;
        return !CampaignIntel.airborne(l,p) || id>0 && low(d.encounters.agl(p.getUUID()));
    }
    static boolean hostile(ServerLevel l,CampaignSavedData d,CampaignUnit u,ServerPlayer p){
        return CampaignIff.hostile(l,d,d.nodes.get(u.node),CampaignIff.station(l,u),p);
    }
    static boolean low(double agl){return agl>=0 && agl<=LOW;}

    static void tick(ServerLevel l,CampaignSavedData d){
        if(d.paused || !d.enabled || !VsPhysics.isLiveLevel(l))return;
        for(CampaignUnit u:d.units.values()){
            if(!managed(u)||!u.alive())continue;
            if(u.task.equals("RETURN")){
                // Let the ordinary virtual return settle its reserve once, including when home is still loaded.
                if(u.live()&&!u.shell&&u.pos.distanceToSqr(u.home)<160*160
                        &&d.clock-u.lastHit>=CampaignBodies.QUIET_TICKS&&!CampaignCombat.engagedNear(l,u.pos,256))
                    CampaignBodies.virtualize(l,d,u);
                continue;
            }
            if(!CampaignIff.armed(d.nodes.get(u.node)) || d.clock-u.lastSeen>GRACE || u.fuel<=60){
                u.task="RETURN";u.hostile=null;u.heliLayer=null;d.setDirty();
            }
        }
        for(ServerPlayer p:l.players()){
            UUID id=p.getUUID();
            boolean launch=d.encounters.heli(id);
            if(!launch && !(low(d.encounters.agl(id))&&CampaignIntel.playerShip(p)>0))continue;
            if(!canEngage(l,d,p))continue;
            Vec3 line=d.encounters.front(id);
            if(line==null||CampaignFront.flat(CampaignIntel.playerPos(p),line)>LINE)continue;
            CampaignUnit unit=null;
            boolean cooldown=false;
            for(var u:d.units.values()){
                if(!managed(u)||CampaignFront.flat(u.lastKnown,line)>LINE)continue;
                if(u.alive()&&!u.task.equals("RETURN")){unit=u;break;}
                if(!u.alive() && d.clock-u.lastHit<20*45)cooldown=true;
            }
            Vec3 trench=d.encounters.trench(id);
            if(unit==null){
                if(!launch||cooldown||CampaignRuntime.room(d,CampaignKind.HELI)<=0)continue;
                CampaignNode base=base(l,d,p,line,d.encounters.zone(id));
                if(base==null)continue;
                Vec3 axis=axis(line,trench,base.pos);
                Vec3 at=entry(line,axis);
                if(!l.getWorldBorder().isWithinBounds(net.minecraft.core.BlockPos.containing(at)))continue;
                if(CampaignRuntime.near(l,at)<CampaignRuntime.SPAWN_MIN_AIR)continue;
                int x=(int)Math.floor(at.x),z=(int)Math.floor(at.z);
                int ground=CampaignVillages.surface(l,x,z);
                if(ground<=l.getMinBuildHeight()){
                    var cached=AmmoBaseHeightService.lookup(l,x>>4,z>>4);
                    if(cached!=null)ground=cached.maxHeight();
                    else CampaignTerrain.offerAir(l,at.x,at.z);
                }
                // On a cold column start virtually from the line datum. The ordinary mover and
                // materialization volume check still own clearance; do not sample a noise column here.
                at=new Vec3(at.x,Math.max(at.y,ground+70d),at.z);
                unit=CampaignRuntime.newUnit(d,base,CampaignKind.HELI,at);
                unit.blueprint=AirCorps.HELIS.get(2);
                unit.home=base.pos.add(0,CampaignRuntime.HELI_ALT,0);
                unit.reinforcement=true;unit.group=GROUP;unit.task="REINFORCE";
                unit.vel=axis.scale(-CampaignHeliSteer.CRUISE_MAX);
                // Both physical racks remain subject to this campaign ceiling.
                unit.ammo=FrontHeliWeapons.POD+FrontHeliWeapons.SHORT;unit.loadoutKnown=true;
                base.reserve--;
            }
            if(unit.lastSeen==d.clock && unit.born!=d.clock)continue;
            unit.lastSeen=d.clock;
            unit.lastKnown=line.add(0,70,0);
            if(launch)state(unit).trench=trench;
            d.setDirty();
        }
    }

    static Vec3 axis(Vec3 line,Vec3 trench,Vec3 base){
        Vec3 away=line.subtract(trench==null?line:trench).multiply(1,0,1);
        if(away.lengthSqr()<1)away=base.subtract(line).multiply(1,0,1);
        return away.lengthSqr()<1?new Vec3(1,0,0):away.normalize();
    }
    static Vec3 entry(Vec3 line,Vec3 axis){
        // Outside the no-spawn ring even for a player on the enemy side of the line.
        return line.add(axis.scale(960)).add(0,85,0);
    }
    private static CampaignNode base(ServerLevel l,CampaignSavedData d,ServerPlayer p,Vec3 line,int zone){
        CampaignNode best=null;double distance=Double.POSITIVE_INFINITY;
        for(CampaignNode n:d.nodes.values()){
            if(!CampaignIff.armed(n)||n.depot()||n.temporary||n.reserve<=0||n.nuked||zone>=0&&n.zone!=zone)continue;
            double here=CampaignFront.flat(n.pos,line);
            if(here>=distance || !CampaignRuntime.componentAlive(d,n,CampaignKind.COMMAND)
                    || !CampaignRuntime.componentAlive(d,n,CampaignKind.SUPPLY)
                    || !CampaignIff.hostile(l,d,n,TargetIff.at(l,n.pos),p))continue;
            best=n;distance=here;
        }
        return best;
    }

    // Only the pilot that actually saw a directed round or received damage remembers its shooter.
    static void attacked(CampaignUnit u,long now,UUID owner){
        if(owner==null||!available(u)||!u.live())return;
        var s=state(u);s.aggressor=owner;s.angryUntil=now+100;s.scanAt=0;
    }
    static boolean controls(ServerLevel l,CampaignUnit u){
        if(u.kind!=CampaignKind.HELI)return false;
        if(managed(u))return true;
        if(!available(u))return false;
        if(u.heliLayer!=null && u.heliLayer.taking)return true;
        return airFocus(l,u);
    }
    private static boolean airFocus(ServerLevel l,CampaignUnit u){
        if(u.hostile==null)return false;
        var p=l.getServer().getPlayerList().getPlayer(u.hostile);
        return p!=null && p.serverLevel()==l && CampaignIntel.airborne(l,p);
    }
    static boolean permits(CampaignUnit u,long target){
        var s=u.heliLayer;
        return s!=null && s.generation==u.generation && s.hull==u.shipId && s.taking
                && s.admitting>=0 && s.admitting==target && u.ammo>0 && available(u);
    }

    static boolean fly(ServerLevel l,CampaignSavedData d,CampaignUnit u,Object ship){
        if(!available(u)||!u.live())return false;
        if(d.paused)return true;
        var s=state(u);
        if(s.flown==d.clock)return s.taking;
        s.flown=d.clock;
        if(d.clock>=s.scanAt)s.scan(l,d,u);
        s.taking=managed(u)||s.contact!=null||d.clock<s.evadeUntil||airFocus(l,u);
        if(!s.taking)return false;
        Vec3 nose=CampaignHeliSteer.nose(l,ship,u.shipId);
        s.stores.check(l,ship,u.shipId,u.blueprint,d.clock,managed(u),u.ammo,u.bvr);
        if(d.clock<s.evadeUntil){
            CampaignHeliSteer.fly(l,ship,u,s.escape,false);
            if(u.decoys>0 && d.clock>=s.flareAt){
                FrontHeliWeapons.flares(l,ship,u.shipId,u.pos,nose);
                u.decoys--;s.flareAt=d.clock+30;d.setDirty();
            }
            return true;
        }
        if(s.contact!=null && s.intercept(l,d,u,ship,nose))return true;
        if(managed(u))s.patrol(l,d,u,ship,nose);
        else {
            // A stale high track cannot be handed back to a fixed-wing pursuit program.
            Vec3 goal=u.lastKnown;
            CampaignHeliSteer.fly(l,ship,u,new Vec3(goal.x,floor(l,u)+65,goal.z),false);
        }
        return true;
    }
    static boolean dive(double agl,Vec3 relative,Vec3 velocity){
        return Double.isFinite(agl) && agl>LOW && velocity.y< -8 && velocity.lengthSqr()>=48*48
                && relative.normalize().dot(velocity)< -18;
    }
    static boolean responds(double agl,double distance,boolean provoked){
        return Double.isFinite(agl) && agl>=0 && distance>=0 && (provoked?distance<=REPLY:low(agl)&&distance<=ALERT);
    }
    private void scan(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        // Query only the local missile index. Unrelated players firing elsewhere cannot aggro this patrol.
        for(var snap:ActiveMissileIndex.query(l,u.pos,ALERT)){
            var e=ActiveMissileIndex.resolve(l,snap.id());
            if(e==null||!e.isAlive())continue;
            long target=e.getPersistentData().getLong("target_ship");
            if(target!=u.shipId&&target!=u.contact)continue;
            if(!CampaignIff.interceptable(l,u,e)||!visible(l,u,snap.pos(),0))continue;
            attacked(u,d.clock,CampaignCombat.owner(e));break;
        }
        // A near miss from a player cannon need not carry a guidance target. Check only nearby
        // rounds travelling through this helicopter's immediate volume, never a global firing flag.
        if(d.clock>=angryUntil){
            var vicinity=new AABB(u.pos,u.pos).inflate(44);
            for(var e:l.getEntities((net.minecraft.world.entity.Entity)null,vicinity,e->e.isAlive()&&CampaignCbcHits.cannonRound(e))){
                Vec3 rel=e.position().subtract(u.pos);
                Vec3 closing=e.getDeltaMovement().subtract(u.vel.scale(.05));
                if(!incoming(rel,closing)||!CampaignIff.interceptable(l,u,e)||!visible(l,u,e.position(),0))continue;
                var owner=CampaignCombat.owner(e);
                if(owner!=null){attacked(u,d.clock,owner);break;}
            }
        }
        scanAt=d.clock+5;
        UUID prior=contact;contact=null;
        double best=Double.POSITIVE_INFINITY;
        for(ServerPlayer p:l.players()){
            long id=CampaignIntel.airTargetShip(l,p);
            boolean deck=id==0&&managed(u)&&CampaignIntel.playerShip(p)>0;
            boolean fired=p.getUUID().equals(aggressor)&&d.clock<angryUntil;
            if(id==u.shipId || id<=0 && !(managed(u)&&(fired||deck)&&CampaignIntel.person(l,d,p)))continue;
            Vec3 at=CampaignIntel.playerPos(p).add(0,id>0?0:p.getEyeHeight(),0);
            double dist=u.pos.distanceTo(at);
            if(dist>REPLY || !hostile(l,d,u,p))continue;
            Object ship=id>0?VsPhysics.shipById(l,id):null;
            if(id>0&&ship==null)continue;
            double agl=deck?0:d.encounters.agl(p.getUUID());
            Vec3 v=ship!=null?VsPhysics.pointVelocity(ship,at):p.getDeltaMovement().scale(20);
            boolean dive=dive(agl,at.subtract(u.pos),v);
            if(!dive && !(responds(agl,dist,fired) && (deck||fired||agl>=10||CampaignIntel.airborne(l,p))))continue;
            if(!visible(l,u,at,id))continue;
            if(dive){
                Vec3 lateral=new Vec3(-v.z,0,v.x).normalize();
                if(lateral.lengthSqr()<.5)lateral=new Vec3(1,0,0);
                if(lateral.dot(u.pos.subtract(at))<0)lateral=lateral.scale(-1);
                escape=new Vec3(u.pos.x,floor(l,u)+52,u.pos.z).add(lateral.scale(180));
                evadeUntil=d.clock+45;contact=null;runOut=null;return;
            }
            double score=dist-(fired?REPLY:0)-(p.getUUID().equals(prior)?100:0);
            if(score<best){contact=p.getUUID();best=score;}
        }
    }

    static boolean incoming(Vec3 relative,Vec3 perTick){
        double speed=perTick.lengthSqr(),approach=-relative.dot(perTick);
        return speed>1 && approach>0 && relative.add(perTick.scale(Math.min(8,approach/speed))).lengthSqr()<12*12;
    }

    static double floor(ServerLevel l,CampaignUnit u){
        int y=CampaignVillages.surface(l,(int)Math.floor(u.pos.x),(int)Math.floor(u.pos.z));
        return y>l.getMinBuildHeight()?y:u.pos.y-70;
    }
    static boolean visible(ServerLevel l,CampaignUnit u,Vec3 target,long ship){
        if(!CampaignSight.pathLoaded(l,u.pos,target) || !SensorScanOps.irClear(l,u.pos,target))return false;
        var hit=WorldShipRayClip.clip(l,u.pos,target,u.shipId);
        return hit!=null && (hit.miss()||ship>0 && hit.shipId()==ship);
    }
    static Vec3 tail(Vec3 at,Vec3 velocity,double ground){
        Vec3 back=velocity.multiply(1,0,1).normalize().scale(-55);
        return new Vec3(at.x+back.x,ground+Math.min(115,Math.max(55,at.y-ground)),at.z+back.z);
    }
    private boolean intercept(ServerLevel l,CampaignSavedData d,CampaignUnit u,Object ship,Vec3 nose){
        var p=l.getServer().getPlayerList().getPlayer(contact);
        if(p==null || !hostile(l,d,u,p)){contact=null;return false;}
        long id=CampaignIntel.airTargetShip(l,p);
        boolean deck=id==0&&managed(u)&&CampaignIntel.playerShip(p)>0;
        Object foe=id>0?VsPhysics.shipById(l,id):null;
        boolean provoked=contact.equals(aggressor)&&d.clock<angryUntil;
        if(foe==null && !((deck||provoked) && managed(u) && CampaignIntel.person(l,d,p))){contact=null;return false;}
        Vec3 at=CampaignIntel.playerPos(p).add(0,foe==null?p.getEyeHeight():0,0);
        double dist=at.distanceTo(u.pos);
        if(!responds(deck?0:d.encounters.agl(contact),dist,provoked)||!visible(l,u,at,id)){contact=null;return false;}
        Vec3 velocity=foe!=null?VsPhysics.pointVelocity(foe,at):p.getDeltaMovement().scale(20);
        runOut=null;
        CampaignHeliSteer.fly(l,ship,u,tail(at,velocity,floor(l,u)),false);
        if(d.clock%10==0)CampaignThreats.detected(p,l.getGameTime());
        if(dist<55 || nose.dot(at.subtract(u.pos).normalize())<CampaignHeliSteer.FIRE_CONE)return true;
        if(dist<=CampaignHeliSteer.FIRE_RANGE)CampaignHeliSteer.gun(l,ship,u,at,velocity.scale(.05),false);
        if(id>0 && dist>=85 && d.clock>=releaseAt && nose.dot(at.subtract(u.pos).normalize())>=.95
                && (d.encounters.agl(contact)>=10||CampaignIntel.airborne(l,p))
                && launch(l,d,u,ship,nose,id,at))releaseAt=d.clock+80;
        return true;
    }

    private void patrol(ServerLevel l,CampaignSavedData d,CampaignUnit u,Object ship,Vec3 nose){
        if(runOut!=null && CampaignFront.flat(runOut,u.pos)>50){
            CampaignHeliSteer.fly(l,ship,u,runOut,false);return;
        }
        runOut=null;
        Vec3 mark=trench==null?u.lastKnown:trench;
        double dist=CampaignFront.flat(mark,u.pos);
        if(dist<105){
            Vec3 side=new Vec3(-nose.z,0,nose.x);
            runOut=new Vec3(u.pos.x,floor(l,u)+105,u.pos.z).add(nose.scale(365)).add(side.scale(160));
            CampaignHeliSteer.fly(l,ship,u,runOut,false);return;
        }
        CampaignHeliSteer.fly(l,ship,u,new Vec3(mark.x,Math.min(floor(l,u)+100,u.lastKnown.y),mark.z),false);
        if(trench==null||dist>460||d.clock%2!=0)return;
        Vec3 point=trench.add(0,1,0);
        var soldier=FrontPlatoon.nearestOpponent(l,trench,false,90*90);
        if(soldier instanceof FriendlySoldier && soldier.onFront() && visible(l,u,soldier.getEyePosition(),0))
            point=soldier.getEyePosition();
        if(nose.dot(point.subtract(u.pos).normalize())<CampaignHeliSteer.FIRE_CONE || !visible(l,u,point,0))return;
        if(!l.getEntitiesOfClass(SoldierMob.class,new AABB(point,point).inflate(12),
                mob->mob.isAlive()&&!(mob instanceof FriendlySoldier)).isEmpty())return;
        CampaignHeliSteer.gun(l,ship,u,point,Vec3.ZERO,false);
        if(dist>=150 && d.clock>=rocketAt && launch(l,d,u,ship,nose,0,point))rocketAt=d.clock+16;
    }

    private boolean launch(ServerLevel l,CampaignSavedData d,CampaignUnit u,Object ship,Vec3 nose,long target,Vec3 point){
        if(managed(u) && (target>0?FrontHeliWeapons.shortLeft(u.ammo,u.bvr):FrontHeliWeapons.rocketsLeft(u.ammo,u.bvr))==0)return false;
        if(u.ammo<=0 || CampaignGepardGun.friendlyInLine(l,u.pos,point,target)
                || com.yourname.radaraddon.bench.BenchAcmGate.holdWeapons(u.shipId))return false;
        int before=u.ammo;
        admitting=target;
        try {
            if(!stores.launch(l,ship,u.shipId,u.pos,nose,target,point))return false;
            // CampaignEvents.joined charges admitted projectiles. Logical flight may take ownership before join.
            if(u.ammo==before)u.ammo--;
            if(target>0&&managed(u))u.bvr++;
            d.setDirty();
            return true;
        } finally {
            admitting=-1;
        }
    }
}
