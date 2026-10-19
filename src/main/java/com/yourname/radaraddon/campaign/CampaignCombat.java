package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.*;
import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.flight.*;
import com.yourname.radaraddon.munition.terrain.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.*;
import java.util.*;

public final class CampaignCombat {
    private static final Map<ServerLevel,Map<UUID,CampaignShot>> SHOTS=new IdentityHashMap<>();
    private CampaignCombat(){}
    public static boolean canDetectMissile(ServerLevel l,CampaignUnit radar,Entity e){return missileSeen(l,radar.pos.add(0,6,0),(l.getGameTime()*1.8)%360,65,3000,60,e);}
    private static boolean missileSeen(ServerLevel l,Vec3 origin,double heading,double cone,double range,int aperture,Entity e){
        Vec3 p=MunitionKinematics.worldPos(e),v=MunitionKinematics.worldDelta(e).scale(20);if(p.distanceToSqr(origin)>range*range)return false;
        var q=new com.yourname.radaraddon.sensor.RadarQuery();q.dimKey=com.yourname.radaraddon.radar.SensorPlatform.dimKey(l);q.ox=origin.x;q.oy=origin.y;q.oz=origin.z;q.headingDeg=heading;q.halfAzDeg=cone;q.halfElDeg=80;q.elBelowDeg=80;q.maxRange=range;q.peakPower=com.yourname.radaraddon.radar.RadarAperture.peakPower(aperture);q.gain=com.yourname.radaraddon.radar.RadarAperture.gainDb(aperture);q.worldTick=l.getGameTime();q.worldSeed=l.getSeed();q.minRange=0;q.lambda=.1;q.rayBudget=24;
        q.overlay=new com.yourname.radaraddon.sensor.SensorBody[]{new com.yourname.radaraddon.sensor.SensorBody(-31,p.x,p.y,p.z,v.x,v.y,v.z,1,1,4,l.getGameTime(),null,false,false,true,"MISSILE")};
        com.yourname.radaraddon.radar.SensorPlatform.ingest(l,origin,range);for(var span:com.yourname.radaraddon.sensor.SensorCore.query(q).spans)if(span.shipId==-31&&(span.pdPass||span.pd>=.28))return true;return false;
    }
    public static void clear(ServerLevel l){SHOTS.remove(l);}
    public static Collection<CampaignShot> shots(ServerLevel l){return SHOTS.getOrDefault(l,Map.of()).values();}
    public static Entity resolve(ServerLevel l,UUID id){CampaignShot s=SHOTS.getOrDefault(l,Map.of()).get(id);return s==null||s.ended?null:s.shell;}
    /** Logical campaign shots plus any indexed real missile (player or native) near the point. */
    public static boolean engagedNear(ServerLevel l,Vec3 p,double radius){return shots(l).stream().anyMatch(s->!s.ended&&s.pos.distanceToSqr(p)<radius*radius)||ActiveMissileIndex.anyWithin(l,p,radius);}
    public static boolean adopt(ServerLevel l,Entity e){
        var map=loadShots(l);if(map.containsKey(e.getUUID())||CampaignSavedData.get(l).impacts.containsKey(e.getUUID())){if(e.isAddedToWorld())e.discard();WeaponFlightChunkSupport.forget(l,e.getUUID());return true;}if(map.size()>=256)return false;
        CampaignShot s=new CampaignShot(e);CampaignUnit victim=CampaignRuntime.unit(l,s.target);if(victim!=null){s.target=victim.contact;s.entityData.getCompound("ForgeData").putLong("target_ship",s.target);}s.shell=EntityType.loadEntityRecursive(s.entityData.copy(),l,x->x);if(s.shell==null)return false;s.shell.setUUID(s.id);
        s.shell.getPersistentData().putBoolean("CampaignLogical",true);map.put(s.id,s);CampaignSavedData d=CampaignSavedData.get(l);d.shots.put(s.id,s.save());d.setDirty();
        if(e.isAddedToWorld()){e.getPersistentData().putBoolean("CampaignTransfer",true);e.discard();}WeaponFlightChunkSupport.forget(l,e.getUUID());return true;
    }
    private static Map<UUID,CampaignShot> loadShots(ServerLevel l){
        Map<UUID,CampaignShot> map=SHOTS.get(l);if(map!=null)return map;
        CampaignSavedData d=CampaignSavedData.get(l);map=new LinkedHashMap<>();
        for(var row:new ArrayList<>(d.shots.entrySet()))try{map.put(row.getKey(),CampaignShot.load(l,row.getValue()));}catch(RuntimeException bad){d.unread.add(row.getValue().copy());d.shots.remove(row.getKey());d.setDirty();com.yourname.radaraddon.RadarAddonMod.LOGGER.error("Campaign shot {} quarantined",row.getKey(),bad);}
        SHOTS.put(l,map);return map;
    }
    public static void tick(ServerLevel l,CampaignSavedData d){
        Map<UUID,CampaignShot> map=loadShots(l);
        // Adopt only missiles actually launched at a campaign identity. Ordinary combat keeps its existing owner.
        List<Entity> transfers=new ArrayList<>();WeaponFlightChunkSupport.forEachAlive(l,e->{long id=e.getPersistentData().getLong("target_ship");if(CampaignRuntime.unit(l,id)!=null&&!com.yourname.radaraddon.guidance.ir.IrSeekerFlight.owns(e)&&!com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(e)&&e instanceof Projectile&&MissileFlightProfiles.forEntity(e)!=null)transfers.add(e);});transfers.forEach(e->adopt(l,e));
        if(map.isEmpty())return;
        AmmoBaseHeightService.setEnabled(true);AmmoBaseHeightService.prepare(l);AmmoBaseHeightService.drain(l);
        for(CampaignShot s:new ArrayList<>(map.values()))if(!s.ended)step(l,d,s);
        for(CampaignShot s:new ArrayList<>(map.values()))if(s.ended){map.remove(s.id);d.shots.remove(s.id);d.setDirty();ActiveMissileIndex.remove(l,s.id);AmmoChunkLeases.release(l,s.id);}
        else if(d.clock%20==0){d.shots.put(s.id,s.save());d.setDirty();}
    }
    private static void step(ServerLevel l,CampaignSavedData d,CampaignShot s){
        Entity e=s.shell;if(s.impactPending){worldImpact(l,d,s);return;}e.setPos(s.pos);e.setDeltaMovement(s.vel);e.tickCount=(int)s.age;
        var profile=MissileFlightProfiles.forEntity(e);if(profile==null||s.age>profile.burnTicks()+600){s.ended=true;return;}
        Vec3 aim=null,targetVelocity=Vec3.ZERO;CampaignUnit target=CampaignRuntime.unit(l,s.target);
        CampaignUnit launcher=CampaignRuntime.unit(l,s.source);CampaignNode node=launcher==null?null:d.nodes.get(launcher.node);CampaignUnit radar=CampaignRuntime.component(d,node,CampaignKind.RADAR);
        if(s.intercept!=null){Entity incoming=ActiveMissileIndex.resolve(l,s.intercept);
            if(incoming!=null&&incoming.isAlive()&&d.clock%10==0&&((radar!=null&&radar.alive()&&radar.radiating&&canDetectMissile(l,radar,incoming))||(FleetRound.of(e)==FleetRound.PAC3_MSE&&missileSeen(l,s.pos,Math.toDegrees(Math.atan2(s.body.z,s.body.x)),40,1200,4,incoming)))){
                s.track=MunitionKinematics.worldPos(incoming);s.trackVelocity=MunitionKinematics.worldDelta(incoming).scale(20);s.trackAt=d.clock;
            }
            if(d.clock-s.trackAt<80){aim=s.track.add(s.trackVelocity.scale((d.clock-s.trackAt)/20d));targetVelocity=s.trackVelocity;}
        }
        else if(target!=null&&target.alive()){
            if(AntiRadiationHelper.isArm(e)){if(com.yourname.radaraddon.guidance.EmitterWatch.ensureArm(l,e,com.yourname.radaraddon.guidance.GuidanceContract.fromEntity(e)).guiding())aim=target.pos;}
            else{aim=CampaignIntel.observedAim(l,s.owner,target.contact);if(s.pos.distanceToSqr(target.pos)<1200*1200&&com.yourname.radaraddon.radar.SensorScanOps.pitbullSees(l,s.pos,s.body,60,1400,target.contact,e))aim=target.pos;}
            targetVelocity=CampaignIntel.observedVelocity(l,s.owner,target.contact);
            // Evasion and decoys need the target's own sensor to have detected this missile.
            if(s.pos.distanceToSqr(target.pos)<1800*1800&&d.clock%20==0&&target.radiating&&canDetectMissile(l,target,e)){target.lastThreat=d.clock;if(target.decoys>0&&target.skill>.45&&d.clock%80==0){target.decoys--;s.decoyUntil=d.clock+Math.round(20+target.skill*30);aim=null;}}
            ServerPlayer owner=s.owner==null?null:l.getServer().getPlayerList().getPlayer(s.owner);if(owner!=null&&target.hostile==null)CampaignRuntime.engage(l,d,target,owner,false);
        }else if(s.target!=0&&s.source!=0){
            Object ship=VsPhysics.shipById(l,s.target);Vec3 actual=ship==null?null:VsPhysics.worldPos(ship);
            if(radar!=null&&radar.alive()&&radar.radiating&&d.clock-radar.lastSeen<=80&&radar.hostile!=null&&l.getServer().getPlayerList().getPlayer(radar.hostile)!=null&&CampaignIntel.playerShip(l.getServer().getPlayerList().getPlayer(radar.hostile))==s.target){aim=radar.lastKnown;}
            if(actual!=null&&FleetRound.of(e)==FleetRound.PAC3_MSE&&s.pos.distanceToSqr(actual)<1200*1200&&com.yourname.radaraddon.radar.SensorScanOps.pitbullSees(l,s.pos,s.body,60,1200,s.target,e)){aim=actual;targetVelocity=VsPhysics.pointVelocity(ship,actual);}
            // Anti-ship midcourse: the battery's fire-control track, fed by any campaign sensor in its zone (datalink), refreshed every 10 ticks.
            if(FleetRound.of(e)==FleetRound.ONIKS)aim=antiShipAim(l,d,s,e,d.clock%10==0?CampaignBases.track(l,d,node,s.target):null,ship,actual);
        }else if(s.targetPlayer!=null&&s.source!=0){ // a person in the air (elytra / flying), not aboard a VS vehicle
            ServerPlayer p=l.getServer().getPlayerList().getPlayer(s.targetPlayer);
            if(p!=null&&p.serverLevel()==l&&p.isAlive()){Vec3 actual=CampaignIntel.playerPos(p).add(0,1,0);
                if(radar!=null&&radar.alive()&&radar.radiating&&d.clock-radar.lastSeen<=80&&s.targetPlayer.equals(radar.hostile))aim=radar.lastKnown.add(0,1,0);
                if(s.pos.distanceToSqr(actual)<1200*1200&&com.yourname.radaraddon.radar.SensorScanOps.irClear(l,s.pos,actual)){aim=actual;targetVelocity=p.getDeltaMovement().scale(20);}
            }
        }
        if(d.clock<s.decoyUntil)aim=null;
        // Semi-active node shots lose support when their radar goes dark; PAC3 can continue terminal seeking.
        if(s.source!=0&&s.intercept==null&&FleetRound.of(e)!=FleetRound.ONIKS){ // anti-ship rounds are fire-and-forget (INS + own seeker)
            if(radar==null||!radar.alive()||!radar.radiating)if(FleetRound.of(e)!=FleetRound.PAC3_MSE||aim==null||s.pos.distanceToSqr(aim)>1200*1200)aim=null;
        }
        double distance=aim==null?1e9:s.pos.distanceTo(aim);Vec3 desired=aim==null?s.body:MissileGuidanceSystem.computeInterceptPoint(s.pos,Math.max(15,s.vel.length()*20),aim,targetVelocity).subtract(s.pos).normalize();
        FlightSample f=new FlightSample();f.uuidMost=s.id.getMostSignificantBits();f.uuidLeast=s.id.getLeastSignificantBits();f.gameTime=l.getGameTime();f.px=s.pos.x;f.py=s.pos.y;f.pz=s.pos.z;f.vx=s.vel.x;f.vy=s.vel.y;f.vz=s.vel.z;f.bodyX=s.body.x;f.bodyY=s.body.y;f.bodyZ=s.body.z;f.desiredX=desired.x;f.desiredY=desired.y;f.desiredZ=desired.z;
        f.engineTicks=(int)s.age;f.powered=s.age<profile.burnTicks();f.thrustPerTick=profile.thrustPerTick();f.boostTicks=profile.boostTicks();f.burnTicks=profile.burnTicks();f.boostThrustMultiplier=profile.boostThrustMultiplier();f.maxSpeed=profile.maxSpeed();f.minSpeed=profile.minSpeed();f.poweredDrag=profile.poweredDrag();f.coastDrag=profile.coastDrag();f.turnEnergyLoss=profile.turnEnergyLoss();f.structG=profile.structG(distance<120);f.minControlSpeed=profile.minControlSpeed();f.maxTurnDegPerTick=profile.maxTurnDegPerTick();f.turnScale=1;f.maxDiveAngleDeg=profile.maxDiveAngleDeg();f.overshootRad=Math.PI;f.terminal=distance<120;f.aam=true;f.ai=s.source!=0;f.gravity=profile.useGravity()||!f.powered;f.distAim=distance;f.aero=true;f.maxAoADeg=20;f.dragCoeff=profile.dragCoeff();f.inducedCoeff=profile.inducedCoeff();
        FlightWrite w=FlightCore.integrateNow(MissileTuning.sample(e,f));Vec3 v=new Vec3(w.vx,w.vy,w.vz),next=s.pos.add(v);
        AmmoBaseHeightService.prefetch(l,s.pos,v.scale(20));TerrainResult terrain=AmmoTerrainProvider.queryFlight(l,s.pos,next,BreadMissileVsSafety.launchShipId(e),true,null);
        if(terrain.confidence()==TerrainConfidence.UNKNOWN||terrain.waitReason()!=TerrainWaitReason.NONE){
            for(var cp:terrain.requiredChunks())AmmoChunkLeases.request(l,s.id,cp,LeasePurpose.COLLISION);if(++s.waitTicks>200)s.ended=true;return;
        }

        CampaignContact contact=CampaignCollision.trace(l,s.pos,next,s.source);
        if(contact!=null&&(!terrain.hasHit()||s.pos.distanceToSqr(contact.point())<s.pos.distanceToSqr(terrain.hit().location()))){
            TerrainResult exact=AmmoTerrainProvider.queryFlight(l,s.pos,contact.point(),BreadMissileVsSafety.launchShipId(e),false,null);
            if(!exact.exact()){for(var cp:exact.requiredChunks())AmmoChunkLeases.request(l,s.id,cp,LeasePurpose.COLLISION);if(++s.waitTicks>200)s.ended=true;return;}
            if(!exact.hasHit()){s.pos=contact.point();impact(l,d,s,contact.unit());return;}
        }
        if(terrain.hasHit()&&terrain.exact()){s.pos=terrain.hit().location();impact(l,d,s,null);return;}
        // Swept segment, not an endpoint test: high speed tuning must not tunnel through aircraft or missiles.
        Vec3 physicalTarget=target!=null&&target.alive()?target.pos:null;
        if(s.intercept!=null){Entity incoming=ActiveMissileIndex.resolve(l,s.intercept);if(incoming!=null&&!incoming.isRemoved())physicalTarget=MunitionKinematics.worldPos(incoming);}
        else if(s.targetPlayer!=null){ServerPlayer p=l.getServer().getPlayerList().getPlayer(s.targetPlayer);if(p!=null&&p.serverLevel()==l&&p.isAlive())physicalTarget=CampaignIntel.playerPos(p).add(0,1,0);}
        else if(target==null&&s.target!=0){Object ship=VsPhysics.shipById(l,s.target);if(ship!=null)physicalTarget=VsPhysics.worldPos(ship);}
        if(physicalTarget!=null){Vec3 actual=physicalTarget;double radius=s.intercept!=null?4:s.targetPlayer!=null?PERSON_FUSE:target==null?5:Math.max(3,target.kind.dy*.55);
            // Proximity fuse against a player vehicle measures to its hull box, not its centre (a wing-tip pass used to be a clean miss).
            net.minecraft.world.phys.AABB hull=null;if(s.intercept==null&&s.targetPlayer==null&&target==null&&s.target!=0){Object ts=VsPhysics.shipById(l,s.target);hull=ts==null?null:VsPhysics.worldBounds(ts);}
            double tHit=hull!=null?segmentToBox(s.pos,next,hull,SHIP_FUSE):segmentT(s.pos.subtract(actual),next.subtract(actual.add(targetVelocity.scale(.05))),radius);
            if(tHit>=0){Vec3 burst=s.pos.add(next.subtract(s.pos).scale(tHit)); // burst at the point of closest approach
                TerrainResult confirmation=AmmoTerrainProvider.queryFlight(l,s.pos,next,BreadMissileVsSafety.launchShipId(e),false,null);
                if(!confirmation.exact()){for(var cp:confirmation.requiredChunks())AmmoChunkLeases.request(l,s.id,cp,LeasePurpose.COLLISION);if(++s.waitTicks>200)s.ended=true;return;}
                if(confirmation.hasHit()){s.pos=confirmation.hit().location();impact(l,d,s,null);return;}
                s.pos=burst;if(s.intercept!=null){killIncoming(l,s.intercept);proximityKill(l,s,actual);s.ended=true;
                }else impact(l,d,s,target);return;
            }
        }
        s.waitTicks=0;s.age++;s.vel=v;s.body=new Vec3(w.bodyX,w.bodyY,w.bodyZ).normalize();s.pos=next;e.setPos(next);e.setDeltaMovement(v);e.setYRot((float)Math.toDegrees(Math.atan2(v.x,v.z)));e.setXRot((float)Math.toDegrees(Math.atan2(v.y,Math.hypot(v.x,v.z))));ActiveMissileIndex.put(l,s.id,next);
    }
    /** Proximity fuze: a second incoming missile flying close to the intercepted one can die in the same blast (at most one extra). */
    public static final double PROXIMITY_KILL=12;
    public static double proximityKillChance(double distance){return distance>=PROXIMITY_KILL||!Double.isFinite(distance)?0:1-Math.max(0,distance)/PROXIMITY_KILL;}
    private static void proximityKill(ServerLevel l,CampaignShot s,Vec3 at){
        for(var snap:ActiveMissileIndex.query(l,at,PROXIMITY_KILL)){
            if(snap.id().equals(s.intercept)||snap.id().equals(s.id))continue;
            Entity e=ActiveMissileIndex.resolve(l,snap.id());if(e==null||e.isRemoved()||e.getPersistentData().getLong("CampaignSource")!=0)continue;
            double chance=proximityKillChance(MunitionKinematics.worldPos(e).distanceTo(at));
            if(new Random(s.id.getLeastSignificantBits()^snap.id().getMostSignificantBits()).nextDouble()<chance){killIncoming(l,snap.id());return;}
        }
    }
    private static void killIncoming(ServerLevel l,UUID id){
        CampaignShot other=SHOTS.getOrDefault(l,Map.of()).get(id);if(other!=null){other.ended=true;return;}
        Entity incoming=ActiveMissileIndex.resolve(l,id);if(incoming==null)return;
        var rt=com.yourname.radaraddon.munition.runtime.MunitionRuntime.find(l);if(rt!=null&&com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(incoming))rt.campaignIntercept(id);else incoming.discard();
    }
    /** 岸舰导弹：雷达有更新就记下目标位置（中段惯导飞向最后已知点），末段 2500 格内弹上雷达自己找船；巡航段贴海飞行。 */
    public static final double ASM_SEEKER_RANGE=2500,ASM_SEEKER_CONE=45,ASM_SKIM_ABOVE_SEA=6,ASM_TERMINAL=1200;
    private static Vec3 antiShipAim(ServerLevel l,CampaignSavedData d,CampaignShot s,Entity e,Vec3 radarAim,Object ship,Vec3 actual){
        Vec3 aim=radarAim;
        if(aim!=null){s.track=aim;s.trackAt=d.clock;}
        else if(s.trackAt>-1000)aim=s.track;
        if(actual!=null&&s.pos.distanceToSqr(actual)<ASM_SEEKER_RANGE*ASM_SEEKER_RANGE&&com.yourname.radaraddon.radar.SensorScanOps.pitbullSees(l,s.pos,s.body,ASM_SEEKER_CONE,ASM_SEEKER_RANGE,s.target,e)){
            aim=actual;s.track=actual;s.trackAt=d.clock;
        }
        if(aim==null)return null;
        if(Double.isNaN(s.cruiseFloor)||d.clock-s.cruiseAt>=10){s.cruiseFloor=CampaignTerrain.floorAhead(l,s.pos,aim.subtract(s.pos));s.cruiseAt=d.clock;}
        return skim(aim,s.pos,l.getSeaLevel(),s.age,s.cruiseFloor);
    }
    /** 陆地上空巡航留的离地高度；前视点距离（中段瞄前方这么远的巡航高度点，而不是几千格外的目标）。 */
    public static final double ASM_TERRAIN_CLEAR=25,ASM_LOOKAHEAD=500;
    /**
     * 中段（离目标水平距离超过 ASM_TERMINAL）：瞄前方 ASM_LOOKAHEAD 处的巡航高度点 —— 海上贴海 6 格，前方有陆地就按最高地表 +25 越过；
     * 爬升段（前 40 tick）不往下压。末段直接瞄目标。原来全程瞄"海面 +6"，从内陆阵地发射时一头撞上海岸山体（10-19）。
     */
    public static Vec3 skim(Vec3 aim,Vec3 pos,double seaLevel,long age,double floor){
        double dx=aim.x-pos.x,dz=aim.z-pos.z,h=Math.hypot(dx,dz);
        if(h<=ASM_TERMINAL)return aim;
        double cruise=Double.isFinite(floor)&&floor>seaLevel+1?floor+ASM_TERRAIN_CLEAR:seaLevel+ASM_SKIM_ABOVE_SEA;
        if(age<40)cruise=Math.max(cruise,pos.y);
        double ahead=Math.min(ASM_LOOKAHEAD,h-ASM_TERMINAL*.5);
        return new Vec3(pos.x+dx/h*ahead,cruise,pos.z+dz/h*ahead);
    }
    /** 近炸半径：对人 8 格；对玩家载具按船体包围盒外 6 格。 */
    public static final double PERSON_FUSE=8,SHIP_FUSE=6;
    /** Parameter t in [0,1] of closest approach when the relative segment comes within radius of the origin, else -1. */
    static double segmentT(Vec3 a,Vec3 b,double radius){Vec3 delta=b.subtract(a);double t=delta.lengthSqr()<1e-12?0:Math.max(0,Math.min(1,-a.dot(delta)/delta.lengthSqr()));return a.add(delta.scale(t)).length()<=radius?t:-1;}
    /** First sampled point of the segment within fuse of the box, as t in [0,1], else -1. */
    static double segmentToBox(Vec3 from,Vec3 to,net.minecraft.world.phys.AABB box,double fuse){
        int n=Math.max(2,(int)Math.ceil(from.distanceTo(to)/2));
        for(int i=0;i<=n;i++){double t=i/(double)n;Vec3 q=from.add(to.subtract(from).scale(t));
            double dx=Math.max(Math.max(box.minX-q.x,0),q.x-box.maxX),dy=Math.max(Math.max(box.minY-q.y,0),q.y-box.maxY),dz=Math.max(Math.max(box.minZ-q.z,0),q.z-box.maxZ);
            if(dx*dx+dy*dy+dz*dz<=fuse*fuse)return t;}
        return -1;
    }
    static double segmentDistance(Vec3 a,Vec3 b){Vec3 delta=b.subtract(a);double t=delta.lengthSqr()<1e-12?0:Math.max(0,Math.min(1,-a.dot(delta)/delta.lengthSqr()));return a.add(delta.scale(t)).length();}
    private static void impact(ServerLevel l,CampaignSavedData d,CampaignShot s,CampaignUnit target){
        if(s.ended)return;Entity e=s.shell;e.setPos(s.pos);FleetRound r=FleetRound.of(e);float power=r==null?6:r.power;
        if(target!=null){s.ended=true;if(AntiRadiationHelper.isArm(e))CampaignEmcon.armHit(d,target);CampaignCollision.commit(l,s.id,target,power*12,s.owner);
            return;}
        s.impactPending=true;s.waitTicks=0;d.shots.put(s.id,s.save());d.setDirty();worldImpact(l,d,s);
    }
    private static void worldImpact(ServerLevel l,CampaignSavedData d,CampaignShot s){
        int radius=32;var cp=new net.minecraft.world.level.ChunkPos(net.minecraft.core.BlockPos.containing(s.pos));AmmoChunkLeases.request(l,s.id,cp,LeasePurpose.EVENT,3);
        boolean ready=true;for(int x=(int)Math.floor(s.pos.x-radius)>>4;x<=((int)Math.floor(s.pos.x+radius)>>4);x++)for(int z=(int)Math.floor(s.pos.z-radius)>>4;z<=((int)Math.floor(s.pos.z+radius)>>4);z++)if(l.getChunkSource().getChunkNow(x,z)==null)ready=false;
        if(!ready){if(++s.waitTicks>200)s.ended=true;return;}
        s.ended=true;if(d.impacts.putIfAbsent(s.id,d.clock)!=null)return;
        s.shell.setPos(s.pos);s.shell.tickCount=(int)s.age;s.shell.getPersistentData().putInt("radar_eng_on",(int)s.age);FleetRound r=FleetRound.of(s.shell);NavalWarhead.explode(s.shell,s.pos,r==null?6:r.power);d.setDirty();
    }
    public static void damage(ServerLevel l,CampaignUnit u,double amount,UUID owner){
        if(u==null||!u.alive()||!Double.isFinite(amount)||amount<=0)return;CampaignSavedData d=CampaignSavedData.get(l);double dealt=Math.min(u.hp,amount);u.hp-=dealt;u.lastHit=d.clock;
        if(owner!=null){u.damage.merge(owner,dealt,Double::sum);ServerPlayer p=l.getServer().getPlayerList().getPlayer(owner);if(p!=null)CampaignRuntime.engage(l,d,u,p,false);}
        if(u.hp<=0){CampaignRewards.destroyed(d,u);if(u.shipId>0){com.yourname.radaraddon.munitions.AiCombatMass.discardAi(l,u.shipId);com.yourname.radaraddon.vs2.VS2ShipOps.deleteShipById(l,u.shipId);if(VsPhysics.shipById(l,u.shipId)==null){u.shipId=0;d.shipsChanged();}}CampaignBases.destroy(l,d,u);}d.setDirty();
    }
    /** Credit goes to the launch-time owner (projectile owner, then loader tag); "a player aboard the launching ship" is only a fallback. Non-player owners earn nothing. */
    public static UUID owner(Entity e){if(e==null)return null;if(e instanceof ServerPlayer player)return player.getUUID();
        if(e instanceof Projectile p&&p.getOwner() instanceof net.minecraft.world.entity.player.Player player)return player.getUUID();
        if(e.getPersistentData().hasUUID("NavalLoader"))return e.getPersistentData().getUUID("NavalLoader");
        if(e.level() instanceof ServerLevel l){long ship=BreadMissileVsSafety.launchShipId(e);if(ship!=0)for(ServerPlayer p:l.players())if(CampaignIntel.playerShip(p)==ship)return p.getUUID();}
        return null;}
}
