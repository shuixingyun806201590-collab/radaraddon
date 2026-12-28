package field92probe;

import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.campaign.soldier.SiegeInfantry;
import com.yourname.radaraddon.campaign.soldier.SiegeSoldier;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.limb.StalkerCore;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.LivingEntity;

/** Live pickups. The stage issues only deployment and genuine beacon orders. */
public final class Pickup {
    private static final String kind=System.getProperty("pickup.kind","");
    private static final int distance=Integer.getInteger("pickup.distance",24);
    public static final boolean front="duel".equals(kind)||"claw".equals(kind);
    static final boolean wide="duel".equals(kind);
    private static final boolean claw="claw".equals(kind);
    private static final boolean jump="jump".equals(kind),far="range".equals(kind)||"duel".equals(kind);
    private static final String model=far?"n1000":System.getProperty("pickup.tank","n90m");
    private static GroundTankBuild walker,tank;
    private static int ready=-1,landed=-1,impact=-1,last=-1,advance=-200;
    private static boolean locked,air,ordered;
    private static LivingEntity enemy;
    private static String phase="";
    private static Vec3 place;
    private static double top(ServerLevel level,int x,int z){
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
    }
    static boolean tick(ServerLevel l,ServerPlayer p,BlockPos c,int t,int rec){
        if(t==0){
            ArmorEvidence.start(l);
            if(!jump&&!far&&!claw)p.teleportTo(l,c.getX()+22.5,c.getY()+11,c.getZ()-.5,90,-65);
        }
        if(walker==null && t%10==0){
            place=Armor.walkerSite(l,c.offset(0,0,front?(claw?3:-180):far?-54:jump?-12:2));
            if(front && far && place!=null && Math.abs(place.z-c.getZ()+206)>10)
                throw new IllegalStateException("No far pad in the verified corridor");
            if(place!=null)walker=GroundTankSpawner.ally(l,place,TaovFactionBridge.teamKey(p),"s50",0);
        }
        if(walker==null)return false;
        if(GroundTankSpawner.done(walker)){
            if(!GroundTankSpawner.ok(walker))throw new IllegalStateException(GroundTankSpawner.result(walker));
            long id=GroundTankSpawner.shipId(walker);
            var core=StalkerCore.bound(id);
            if(core!=null && core.ready() && walker.ownsStalker() && ready<0){
                Armor.s50=id;ready=t;
                String info="S50 "+id+" "+kind+" at "+Armor.pos(place);
                V3.report(info);V3.note("PICKUP "+info);
                if(jump)Armor.spotters(l,p,c.offset(0,0,-12));
            }
        }
        if(ready<0)return false;
        if(claw && rec>=0) {
            ClawWitness.watch(l,place,rec);
        }
        if(jump && rec>15 && !locked && rec%10==0){
            if(enemy==null || !enemy.isAlive()){
                int x=c.getX(), z=c.getZ()+37;
                double y=top(l,x,z);
                var error=SiegeInfantry.spawnBionic(l,new Vec3(x+.5,y,z+.5),180);
                if(error!=null)throw new IllegalStateException(error);
                for(LivingEntity victim:l.getEntitiesOfClass(SiegeSoldier.class,new AABB(x-18,y-5,z-18,x+18,y+5,z+18))){
                    if(victim.isAlive()&&!victim.isPassenger()){enemy=victim;break;}
                }
                if(enemy==null)throw new IllegalStateException("siege infantry unavailable");
            }
            for(var unit:l.getEntitiesOfClass(SoldierMob.class,new AABB(c).inflate(106))){
                if(!unit.spiderHerder()||!unit.beaconOperator())continue;
                var operator=((LivingEntity)unit).getUUID();
                locked=StalkerCore.offer(l,enemy.position(),operator,enemy.getUUID(),l.getGameTime()+240,true);
                V3.note("BEACON operator="+operator+" enemy="+enemy.getUUID()+" at="+Armor.pos(enemy.position())+" accepted="+locked);
                if(locked)break;
            }
        }
        if(!jump && !claw && tank==null && t-ready>=25 && (t-ready)%5==0){
            int x=(int)Math.floor(place.x), z=far?(front?c.getZ()+207:c.getZ()+83):(int)Math.floor(place.z)+distance;
            if(!far)x-=Integer.getInteger("pickup.side",7);
            int y=0;
            for(int dx=-8;dx<=8;dx+=2)for(int dz=-12;dz<=12;dz+=2)y=Math.max(y,(int)top(l,x+dx,z+dz));
            if("s50".equals(model)){
                for(int dx:new int[]{0,-4,4,-8,8,-12,12}){
                    var pad=Armor.walkerSite(l,new BlockPos(x+dx,y,z+26));
                    if(pad!=null && pad.z-place.z>24){
                        tank=GroundTankSpawner.request(l,model,pad,180);
                        if(tank!=null)break;
                    }
                }
            }else tank=GroundTankSpawner.request(l,model,new Vec3(x+.5,y,z+.5),far?180:90);
        }
        if(tank!=null && Armor.n1000==0 && GroundTankSpawner.done(tank)){
            if(!GroundTankSpawner.ok(tank))throw new IllegalStateException(GroundTankSpawner.result(tank));
            FriendlyArmor.registerTestVehicle(tank);
            Armor.n1000=GroundTankSpawner.shipId(tank);
            var host=VsPhysics.loadedShipById(l,Armor.n1000);
            var base=VsPhysics.loadedShipById(l,Armor.s50);
            int side=FriendlyArmor.armorSide(l,Armor.n1000);
            if(model.equals("s50") && tank.ownsStalker()){
                try {
                    var check=java.lang.invoke.MethodHandles.publicLookup().findVirtual(StalkerCore.class,"targetSide",
                        java.lang.invoke.MethodType.methodType(int.class,ServerLevel.class,Object.class));
                    side=(int)check.invokeExact(StalkerCore.bound(Armor.n1000),l,host);
                } catch(Throwable bad){throw new IllegalStateException(bad);}
            }
            String identity="TARGET "+Armor.n1000+" "+model+" armorSide="+side
                +" mass="+VsPhysics.inertiaMassOrNaN(host)+" s50="+VsPhysics.inertiaMassOrNaN(base);
            V3.note(identity);V3.report(identity);
        }
        // Use the normal terrain driver, as in the original tank column. Stop at the
        // firing line instead of pursuing at full throttle while the gun is traversing.
        if(wide && Armor.n1000>0 && !ordered)
            ordered=Armor.drive(l,Armor.n1000,Double.NaN,c.getZ()+187,2.4);
        if(rec>=0){
            last=rec;
            var body=VsPhysics.loadedShipById(l,Armor.s50);
            var opponent=Armor.n1000==0?null:VsPhysics.loadedShipById(l,Armor.n1000);
            String stage=StalkerCore.phase(Armor.s50);
            if(!phase.equals(stage)){
                phase=stage;V3.report("PHASE "+phase);V3.note("PHASE "+phase);
                if("HIGH_LEAP".equals(phase))air=true;
                if(air && "LAND_IMPACT".equals(phase))landed=rec;
            }
            Vec3 pos=body==null?null:VsPhysics.worldPos(body);
            Vec3 target=opponent==null?null:VsPhysics.worldPos(opponent);
            if(pos!=null) {
                // When the walker patrol turns away, let the driver advance to the
                // new firing line. Do not steer the turret or touch the AI's range.
                if(wide && target!=null && rec>=400 && rec-advance>=100 && rec%10==0
                        && target.z-pos.z>384 && Armor.drive(l,Armor.n1000,Double.NaN,
                            (int)Math.floor(pos.z+377),2.4))advance=rec;
                V3.note("LIVE "+l.getGameTime()+" "+phase+" "+Armor.pos(pos)+" "+Armor.pos(target)+" "+(target==null?0:pos.subtract(target).horizontalDistance()));
                if(rec%100==0)V3.report("stage "+phase+" s50="+Armor.pos(pos)+" enemy="+Armor.pos(target));
                if(opponent!=null && !far && rec%10==0 && StalkerCore.bound(Armor.s50)!=null)
                    V3.note("S50_ORDER "+StalkerCore.bound(Armor.s50).status());
            }
        }
        ArmorEvidence.sample(l);
        return true;
    }
    public static void approach(long ship,long victim,Vec3 at,Vec3 tip,int charge,int thrust){
        V3.note("TIP "+ship+" "+victim+" "+Armor.pos(at)+" "+Armor.pos(tip)+" "+charge+" "+thrust);
    }
    public static void pierced(long ship,long victim,Vec3 at,int depth){
        if(!V3.pickup||ship!=Armor.s50||victim!=Armor.n1000)return;
        String log="STING_CONTACT "+ship+" "+victim+" "+Armor.pos(at)+" depth="+depth;
        V3.report(log);V3.note(log);
        if(impact<0)impact=last;
    }
    static boolean complete(int rec){return (landed>=0&&rec>landed+85)||(impact>=0&&rec>impact+95)
            || (claw && ClawWitness.complete(rec));}
}
