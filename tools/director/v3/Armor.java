package field92probe;

import com.yourname.radaraddon.ai.ground.GroundNavGoto;
import com.yourname.radaraddon.ai.ground.GroundDriveIntent;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.ai.ground.body.GroundS50Site;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import com.yourname.radaraddon.campaign.soldier.FriendGroup;
import com.yourname.radaraddon.campaign.soldier.FriendReply;
import com.yourname.radaraddon.campaign.soldier.SquadTemplate;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.limb.StalkerCore;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Isolated V3 set. The stock spawners own the vehicles, guns, allegiance, damage and ammunition. */
final class Armor {
    private Armor() {}
    private static GroundTankBuild walker, heavy;
    static long s50, n1000, n54;
    private static boolean started, supportRequested, heavyOrder, lightOrder;
    private static int heavyReady=-1, lightReady=-1, summonAttempt;
    private static long lastTarget=-1;
    private static String team;
    private static final Vec3[] first=new Vec3[3];
    private static final double[] furthest=new double[3];
    private static final String[] roles={"N1000","S50","N54"};
    private static final double WALKER_YAW=0;

    static boolean tick(ServerLevel l,ServerPlayer p,int age,BlockPos center,int rec) {
        if(!started) {
            if(!p.isCreative() || p.serverLevel()!=l || l.getServer().isDedicatedServer())
                throw new IllegalStateException("V3 requires a creative integrated drill owner");
            team=TaovFactionBridge.teamKey(p);
            if(team==null || team.isBlank())throw new IllegalStateException("No TAOV team for campaign armor");
            ArmorEvidence.start(l);
            started=true;
        }
        if(!supportRequested && rec<0 && age%10==0) {
            supportRequested=summon(l,p,center,summonAttempt++);
            if(supportRequested)V3.note("ARMOR_REQUEST role=N54 side=1 command=campaign_tank_spawn");
        }
        if(V3.replay&&!supportRequested)return false;
        if(walker==null && age%10==0) {
            Vec3 site=walkerSite(l,center);
            if(site!=null) {
                walker=GroundTankSpawner.ally(l,site,team,"s50",WALKER_YAW);
                if(walker!=null)V3.note("ARMOR_REQUEST role=S50 side=1 heading="+WALKER_YAW+" ground="+pos(site));
            }
        }
        if(heavy==null && age%10==0 && (!V3.replay||walker!=null)) {
            Vec3 site=heavySite(l,center);
            if(site!=null) {
                heavy=GroundTankSpawner.request(l,"n1000",site,180);
                if(heavy!=null)V3.note("ARMOR_REQUEST role=N1000 side=-1 heading=180 ground="+pos(site));
            }
        }
        if(s50==0 && built(walker)) {
            long id=GroundTankSpawner.shipId(walker);
            StalkerCore core=StalkerCore.bound(id);
            if(core!=null && core.ready() && walker.ownsStalker()) {
                Object hull=VsPhysics.loadedShipById(l,id);
                // Query the shipping S50 contact API once at assembly, including on older mapped compile caches.
                try {
                    var side=java.lang.invoke.MethodHandles.publicLookup().findVirtual(StalkerCore.class,"targetSide",
                        java.lang.invoke.MethodType.methodType(int.class,ServerLevel.class,Object.class));
                    if(hull==null || (int)side.invokeExact(core,l,hull)!=1)throw new IllegalStateException("Wrong S50 identity");
                } catch(Throwable bad){throw new IllegalStateException("Cannot confirm S50 side",bad);}
                s50=id;
                ready(l,1,id,1);
            }
        }
        if(n1000==0 && built(heavy)) {
            long id=GroundTankSpawner.shipId(heavy);
            // Same hostile contact registration used after /radar_ai ground test spawns.
            FriendlyArmor.registerTestVehicle(heavy);
            if(FriendlyArmor.armorSide(l,id)!=-1)throw new IllegalStateException("N1000 enemy registration");
            n1000=id;
            heavyReady=age;
            ready(l,0,id,-1);
        }
        if(n54==0 && age%5==0) {
            for(Object hull:VsPhysics.loadedShips(l)) {
                long id=VsPhysics.shipId(hull);
                if(id<=0 || !"n54".equals(GroundGuardCombat.model(l,id)) || FriendlyArmor.armorSide(l,id)!=1
                        || FriendlyArmor.frontAlly(l,id))continue;
                n54=id;
                lightReady=age;
                ready(l,2,id,1);
                break;
            }
        }
        if(age==20 && rec<0)spotters(l,p,center);
        // Give the slower walker an approach before the tank closes to its tail's striking distance.
        if(rec>=0 && n1000!=0 && age-heavyReady>=12 && !heavyOrder
                && "n1000".equals(GroundGuardCombat.model(l,n1000))) {
            heavyOrder=drive(l,n1000,Double.NaN,center.getZ()+15,6);
        }
        if(rec>=0 && n54!=0 && !lightOrder && age-lightReady>=8 && age%5==0 && "n54".equals(GroundGuardCombat.model(l,n54))) {
            // Release the support navigator before placing a driver order. Hold leaves the gun AI active.
            // Cross the giant's sight line, exposing the side instead of the frontal plate.
            lightOrder=command(p,"hold") && drive(l,n54,center.getX()-18+.5,center.getZ()-34,5);
        }
        if(rec>=0 && rec%10==0) {
            sample(l,0,n1000);
            sample(l,1,s50);
            sample(l,2,n54);
            for(Object hull:VsPhysics.loadedShips(l)) {
                long id=VsPhysics.shipId(hull);
                int side=FriendlyArmor.frontEnemy(l,id)?-1:FriendlyArmor.frontAlly(l,id)?1:0;
                if(side!=0)V3.note("ARMOR_FRONT tick="+l.getGameTime()+" ship="+id+" side="+side
                        +" model="+GroundGuardCombat.model(l,id)+" pos="+pos(VsPhysics.worldPos(hull)));
            }
            if(rec%40==0)for(long id:new long[]{n1000,n54}) {
                var pilot=GroundPilots.pilot(id);
                if(pilot!=null)V3.note("ARMOR_DRIVER ship="+id+" order="+pilot.hasDebugOrder()+" "+pilot.describe(l.getGameTime()));
            }
        }
        if(n1000!=0) {
            long target=GroundGuardCombat.approachTarget(l,n1000);
            if(target!=lastTarget || age%80==0) {
                V3.note("ARMOR_LOCK ship="+n1000+" target="+target+" "+GroundGuardCombat.status(l,n1000)
                        +" drive="+GroundNavGoto.describe(n1000));
                lastTarget=target;
            }
        }
        if(s50!=0 && age%40==0 && StalkerCore.bound(s50)!=null)
            V3.note("ARMOR_AI ship="+s50+" "+StalkerCore.bound(s50).status());
        if(age%80==0 && (s50==0 || n1000==0 || n54==0))
            V3.note("ARMOR_WAIT heavy="+(heavy!=null)+" walker="+(walker!=null)+" support="+supportRequested
                    +" N1000="+n1000+" S50="+s50+" N54="+n54);
        ArmorEvidence.sample(l);
        return n1000!=0 && s50!=0 && n54!=0;
    }

    private static boolean built(GroundTankBuild build) {
        if(build==null || !GroundTankSpawner.done(build))return false;
        if(!GroundTankSpawner.ok(build))throw new IllegalStateException(GroundTankSpawner.result(build));
        return true;
    }
    private static boolean command(ServerPlayer p,String order) {
        return p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(2),"campaign tank "+order)>0;
    }

    /** Straight approach offered by GroundCommands.go when no route fits. The stock driver owns all track outputs. */
    private static boolean drive(ServerLevel l,long id,double x,int z,double speed) {
        Object hull=VsPhysics.loadedShipById(l,id);
        Vec3 at=hull==null?null:VsPhysics.worldPos(hull);
        if(at==null || GroundPilots.pilot(id)==null)return false;
        GroundNavGoto.stop(id);
        double goalX=Double.isNaN(x)?at.x:x;
        GroundPilots.debugOrder(id,GroundDriveIntent.toPoint(goalX,z+.5,speed),l.getGameTime());
        V3.note("ARMOR_ORDER ship="+id+" via=GroundCommands.straight speed="+speed+" goto="+goalX+","+(z+.5));
        return true;
    }

    /** The stock squad spawner equips the beacon and officer. Only the AI can spot, mark and request a leap. */
    private static void spotters(ServerLevel l,ServerPlayer p,BlockPos c) {
        int x=c.getX()+18,z=c.getZ()-10;
        int y=top(l,x,z);
        if(y==Integer.MIN_VALUE){V3.note("ARMOR_SPOTTERS count=0 reason=unloaded");return;}
        Vec3 back=p.position();
        float yaw=p.getYRot(),pitch=p.getXRot();
        try {
            var lookup=java.lang.invoke.MethodHandles.privateLookupIn(FriendGroup.class,java.lang.invoke.MethodHandles.lookup());
            var spawn=lookup.findStatic(FriendGroup.class,"spawn",java.lang.invoke.MethodType.methodType(
                    FriendReply.class,ServerPlayer.class,int.class,int[].class,SquadTemplate.class));
            p.teleportTo(l,x+.5,y+2,z+.5,0,0);
            int[] made={0};
            var squad=SquadTemplate.SPIDER_HERDER;
            FriendReply reply=(FriendReply)spawn.invokeExact(p,squad.size(),made,squad);
            int held=made[0]>0?p.server.getCommands().performPrefixedCommand(
                    p.createCommandSourceStack().withPermission(2),"campaign squad hold"):0;
            V3.note("ARMOR_SPOTTERS count="+made[0]+" template="+squad+" order=hold held="+held+" reply="+reply.key());
        } catch(Throwable bad){throw new IllegalStateException("Friendly herder deployment",bad);}
        finally {p.teleportTo(l,back.x,back.y,back.z,yaw,pitch);}
    }

    /** Only the director moves to place the call. The nearby pad and its clearance are chosen by FriendlyArmorPad. */
    private static boolean summon(ServerLevel l,ServerPlayer p,BlockPos c,int attempt) {
        // Each official call already tries 17 nearby footprints. Move the director to a different strip on refusal.
        int x=c.getX()+new int[]{-73,-69,-67,-61}[attempt%4],z=c.getZ()+new int[]{-93,-101,-97,-96}[attempt%4];
        int y=top(l,x,z);
        if(y==Integer.MIN_VALUE)return false;
        Vec3 back=p.position();
        float yaw=p.getYRot(),pitch=p.getXRot();
        try {
            p.teleportTo(l,x+.5,y+2,z+.5,0,0);
            return command(p,"spawn n54");
        } finally {
            p.teleportTo(l,back.x,back.y,back.z,yaw,pitch);
        }
    }

    private static int top(ServerLevel l,int x,int z) {
        var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
        return chunk==null ? Integer.MIN_VALUE : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15);
    }
    private static Vec3 walkerSite(ServerLevel l,BlockPos c) {
        for(int dz:new int[]{-26,-22,-30,-18,-15,-63,-69,-75})for(int dx:new int[]{0,5,10,15,20,-5,-10,-15,25,30}) {
            int x=c.getX()+dx,z=c.getZ()+dz;
            int top=top(l,x,z);
            if(top==Integer.MIN_VALUE)continue;
            for(int dy:new int[]{1,0,2}) {
                Vec3 surface=new Vec3(x+.5,top+dy,z+.5);
                if(GroundS50Site.clear(l,surface,WALKER_YAW,true))return surface.add(0,-1,0);
            }
        }
        return null;
    }
    private static Vec3 heavySite(ServerLevel l,BlockPos c) {
        for(int dz:new int[]{90,84,96,78,101})for(int dx:new int[]{-15,-8,-23,0,-31,8,-39}) {
            int x=c.getX()+dx,z=c.getZ()+dz;
            int lo=Integer.MAX_VALUE,hi=Integer.MIN_VALUE;
            for(int i=x-11;i<=x+11;i+=2)for(int j=z-19;j<=z+19;j+=2) {
                int y=top(l,i,j);
                lo=Math.min(lo,y);hi=Math.max(hi,y);
            }
            if(lo!=Integer.MIN_VALUE && hi-lo<=4)return new Vec3(x+.5,hi,z+.5);
        }
        return null;
    }

    static String pos(Vec3 p) {
        return p==null?"unknown":String.format(Locale.ROOT,"%.3f,%.3f,%.3f",p.x,p.y,p.z);
    }
    private static void ready(ServerLevel l,int i,long id,int side) {
        V3.note("ARMOR_READY role="+roles[i]+" ship="+id+" side="+side+" pos="+pos(VsPhysics.worldPos(VsPhysics.loadedShipById(l,id))));
    }
    private static void sample(ServerLevel l,int i,long id) {
        if(id==0)return;
        if(i==1 ? !walker.ownsStalker() : !roles[i].equalsIgnoreCase(GroundGuardCombat.model(l,id)))return;
        Object ship=VsPhysics.loadedShipById(l,id);
        Vec3 at=ship==null?null:VsPhysics.worldPos(ship);
        if(at==null || !Double.isFinite(at.lengthSqr()))return;
        if(first[i]==null)first[i]=at;
        double gap=at.subtract(first[i]).horizontalDistance();
        furthest[i]=Math.max(furthest[i],gap);
        V3.note("ARMOR_MOVE role="+roles[i]+" ship="+id+" pos="+pos(at)
                +String.format(Locale.ROOT," displacement=%.3f max=%.3f",gap,furthest[i]));
    }
    static void close(ServerLevel l) {
        if(started)ArmorEvidence.close(l);
        started=false;
    }

    // Off-camera staging in the projection world only. Never move any combat participant while recording.
    // This also keeps the rebuilt donor hull out of the wreck after its last recorded transform.
    static void park(ServerLevel l,BlockPos center,long id) {
        var ship=VsPhysics.loadedShipById(l,id);
        Vec3 berth=Vec3.atCenterOf(center).add(18*(id-9),320,-40);
        if(ship==null || !VsPhysics.setStatic(ship,true) ||
           !com.yourname.radaraddon.vs2.VS2ShipOps.teleportKinematic(l,ship,berth,VsPhysics.rotation(ship),Vec3.ZERO))
            throw new IllegalStateException("unavailable render hull "+id);
        V3.report("staged original model "+id);
    }
}
