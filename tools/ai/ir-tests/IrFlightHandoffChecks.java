import com.yourname.radaraddon.airborne.PendingPgBind;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.flight.FlightPublisher;
import com.yourname.radaraddon.flight.MissileTuning;
import com.yourname.radaraddon.guidance.aam.*;
import com.yourname.radaraddon.guidance.ir.*;
import com.yourname.radaraddon.radar.AirTargetCheck;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.List;

public final class IrFlightHandoffChecks {
    private static final ServerLevel LEVEL=new ServerLevel();
    private static final Vec3 ORIGIN=new Vec3(0,280,0),FORWARD=new Vec3(0,0,1);
    private static VsPhysics.Hull target,carrier,part;
    private static int checks,failures;

    private static void check(boolean ok,String label){
        checks++;
        if(!ok){failures++;System.out.println("FAIL "+label);}
    }
    private static Vec3 at(double range,double angle){
        double rad=Math.toRadians(angle);
        return ORIGIN.add(Math.sin(rad)*range,0,Math.cos(rad)*range);
    }
    private static void scene(double range,double angle){
        IrSceneShips.clear();IrRackSeeker.clear();IrScanBudget.clear();
        LEVEL.tick+=100;SensorScanOps.clear=true;IrHeatIndex.heat=0;
        target=new VsPhysics.Hull(42,LEVEL.dimension());target.position=at(range,angle);
        carrier=new VsPhysics.Hull(7,LEVEL.dimension());carrier.position=ORIGIN;
        part=new VsPhysics.Hull(8,LEVEL.dimension());part.position=ORIGIN.add(0,0,20);
        VsPhysics.members=List.of(target,carrier,part);
        RackVsLaunch.origin=ORIGIN;RackVsLaunch.bore=FORWARD;
        VsShipCache.update(LEVEL);
    }
    private static IrLaunchDecision capture(byte rack){
        BlockPos p=BlockPos.ZERO;
        var warm=IrLaunchCueService.observeView(LEVEL,null,p,p,42,true,rack);
        check(warm.code==IrCaptureRules.WARMUP,"first rack observation warms");
        LEVEL.tick+=2;
        var v=IrLaunchCueService.observeView(LEVEL,null,p,p,42,true,rack);
        check(v.captured()&&v.cue.shipId==42,"second rack observation captures stationary cold VS");
        var d=IrLaunchCueService.evaluate(LEVEL,null,p,p,42,1,true,true,rack);
        check(d.captured()&&d.irCue!=null&&d.targetId==42,"real rack capture consumed for launch");
        return d;
    }
    private static Entity launch(byte rack,IrLaunchDecision d){
        Entity m=rack==13?new Closemissile1tansheEntity():rack==16?new Closemissile2tansheEntity():new Closemissile3tansheEntity();m.world=LEVEL;m.pos=ORIGIN;m.velocity=FORWARD.scale(12);
        m.getPersistentData().putLong("test_launch_ship",7);
        PendingPgBind.begin(null,d.targetId,d.shotId,d.irCue);
        PendingPgBind.onSpawned(m);PendingPgBind.acceptAdded(m);
        check(PendingPgBind.committed(),"real PendingPgBind receipt is committed");
        check(IrSeekerFlight.hasCue(m,d.irCue),"spawned projectile retains captured source key");
        check(m.getPersistentData().getLong(IrLaunchCueService.NBT_SHOT)==d.shotId,"shot identifier survives handoff");
        check(!m.getPersistentData().contains("target_ship"),"pure IR cue does not become a radar ship lock");
        PendingPgBind.end();return m;
    }
    private static IrSeekerState tick(Entity m){
        LEVEL.tick++;m.tickCount++;
        check(IrSeekerFlight.tick(LEVEL,m),"actual flight tick owns projectile");
        return IrSeekerStore.load(m.getPersistentData());
    }
    private static void staticHandoff(byte rack,double range,double angle,double scale){
        scene(range,angle);MissileTuning.scale=scale;
        check(AirTargetCheck.isAir(LEVEL,42),"fixed player hull is airborne by actual classifier");
        var m=launch(rack,capture(rack));int steering=FlightPublisher.steerCalls;
        var s=tick(m);
        String name="rack="+rack+" distance="+range+" angle="+angle+" speedScale="+scale;
        check(s.outcome==IrSeekerStep.TRACK&&s.key.equals("ship:42"),"first flight observation TRACK "+name);
        check(s.trackPoint!=null&&s.trackPoint.distanceTo(target.position)<1e-8,"first observation retains current target point "+name);
        check(FlightPublisher.steerCalls>steering,"first observation reaches steering "+name);
        for(int i=0;i<8;i++)s=tick(m);
        check(s.outcome==IrSeekerStep.TRACK&&s.key.equals("ship:42"),"stationary hull remains TRACK "+name);
        check(!IrSeekerFlight.blindTooLong(m),"confirmed hull does not accumulate blind self-destruct "+name);
    }
    private static void currentPoseAndSpeed(double speed){
        scene(950,0);MissileTuning.scale=2.5;
        // A general radar snapshot is intentionally stale, while the rack and flight scene are current.
        target.position=at(950,28);VsShipCache.update(LEVEL);
        target.position=at(950,0);target.velocity=new Vec3(speed,0,0);
        LEVEL.tick++;
        var m=launch((byte)13,capture((byte)13));
        // Motion during release is not another HUD observation. The first seeker tick must resample the live hull.
        target.position=target.position.add(speed*3/20.0,0,0);
        // Keep this particular comparison inside the 1000 m sphere and outside the old cache's tracking gate.
        var s=tick(m);
        check(s.outcome==IrSeekerStep.TRACK,"current loaded pose beats stale launch/radar pose, speed="+speed);
        check(s.trackPoint!=null&&s.trackPoint.distanceTo(target.position)<1e-8,"flight follows actual target point, speed="+speed);
        for(int i=0;i<8;i++){
            target.position=target.position.add(speed/20.0,0,0);
            m.pos=m.pos.add(0,0,12);
            s=tick(m);
            check(s.outcome==IrSeekerStep.TRACK&&s.key.equals("ship:42"),"moving loaded target remains observed, speed="+speed+" tick="+i);
        }
    }
    private static void lossAndReturn(String reason){
        scene(900,0);MissileTuning.scale=2.5;
        var m=launch((byte)16,capture((byte)16));var s=tick(m);
        check(s.outcome==IrSeekerStep.TRACK,"loss scenario starts with real TRACK "+reason);
        if(reason.equals("unloaded"))target.loaded=false;
        if(reason.equals("occluded"))SensorScanOps.clear=false;
        if(reason.equals("surface"))target.position=new Vec3(0,66,900);
        if(reason.equals("outside-range"))target.position=at(1400.01,0);
        boolean memory=false,lost=false,phantom=false;
        long first=s.lastStep;
        for(int i=0;i<20;i++){
            s=tick(m);
            if(s.lastStep==first)continue;
            memory|=s.outcome==IrSeekerStep.MEMORY;lost|=s.outcome==IrSeekerStep.LOST||s.outcome==IrSeekerStep.SEARCH;
            phantom|=s.outcome==IrSeekerStep.TRACK;
        }
        check(memory,"temporary absence enters MEMORY "+reason);
        check(lost&&!s.locked,"extended absence returns to search "+reason);
        check(!phantom,"old cue/radar cache never supplies a phantom thermal lock "+reason);
        target.loaded=true;target.position=at(900,0);SensorScanOps.clear=true;
        for(int i=0;i<4;i++)s=tick(m);
        check(s.outcome==IrSeekerStep.TRACK&&s.key.equals("ship:42"),"same hull reacquired after "+reason);
    }
    private static void shortMemoryReturn(){
        scene(900,0);MissileTuning.scale=2.5;var m=launch((byte)13,capture((byte)13));var s=tick(m);
        SensorScanOps.clear=false;
        for(int i=0;i<3;i++)s=tick(m);
        check(s.outcome==IrSeekerStep.MEMORY,"short gap keeps MEMORY");
        SensorScanOps.clear=true;
        for(int i=0;i<3;i++)s=tick(m);
        check(s.outcome==IrSeekerStep.TRACK&&s.key.equals("ship:42"),"reacquire during memory window");
    }
    private static void rejectedFirstObservation(String reason){
        scene(1000,0);MissileTuning.scale=2.5;var m=launch((byte)13,capture((byte)13));
        if(reason.equals("unloaded"))target.loaded=false;
        else target.position=at(1000.01,0);
        var s=tick(m);
        check(s.outcome!=IrSeekerStep.TRACK&&s.trackPoint==null,"captured cue alone cannot grant first TRACK "+reason);
    }
    private static void isolatedOtherProfiles(){
        scene(600,0);MissileTuning.scale=2.5;
        for(Entity m:List.of(new AntiairmissiletansheEntity(),new PortableantiairmissileEntity(),new Closemissile2tansheEntity(),new Closemissile2tansheEntity())){
            m.world=LEVEL;m.pos=ORIGIN;m.velocity=FORWARD;
            m.getPersistentData().putLong("test_launch_ship",7);
            // Last two are a tagged dual mode round and a MANPADS override on the airframe.
            if(m instanceof Closemissile2tansheEntity){
                if(!dualSeen){AamKind.AA_IR_RADAR.tag(m);dualSeen=true;}
                else m.getPersistentData().putBoolean("radaraddon_manpads",true);
            }
            IrSeekerFlight.cue(m,IrCue.ship(42,target.position));
            var s=tick(m);
            check(s.outcome!=IrSeekerStep.TRACK,"non-aircraft-FOX2 profile does not gain artificial hull heat "+m.getClass().getName());
        }
        check(IrSeekerSpec.forMissile(AamKind.AA_IR_RADAR,"closemissile",false)==IrSeekerSpec.DUAL,"legacy dual-mode specification unchanged");
        check(IrSeekerSpec.forAirframe("AntiairmissiletansheEntity",false)==IrSeekerSpec.SHIP_AA,"ship AA specification unchanged");
        check(IrSeekerSpec.forAirframe("PortableantiairmissileEntity",false)==IrSeekerSpec.MANPADS,"portable specification unchanged");
    }
    private static boolean dualSeen;
    public static void main(String[] args){
        for(byte rack:new byte[]{13,16,87})for(double range:new double[]{475,rack==13?1000:rack==16?1400:1600})for(double angle:new double[]{0,rack==13?15:35,rack==13?23:rack==16?41:54})for(double scale:new double[]{1,2.5})
            staticHandoff(rack,range,angle,scale);
        currentPoseAndSpeed(0);currentPoseAndSpeed(200);currentPoseAndSpeed(500);
        for(String reason:List.of("unloaded","occluded","surface","outside-range"))lossAndReturn(reason);
        shortMemoryReturn();rejectedFirstObservation("unloaded");rejectedFirstObservation("outside-range");
        isolatedOtherProfiles();
        System.out.println("IR flight handoff checks: "+(checks-failures)+"/"+checks);
        if(failures!=0)System.exit(1);
    }
}

// Test airframes deliberately use the production class-name classifier, without an AamKind override.
final class Closemissile1tansheEntity extends Entity {}
final class Closemissile2tansheEntity extends Entity {}
final class Closemissile3tansheEntity extends Entity {}
final class AntiairmissiletansheEntity extends Entity {}
final class PortableantiairmissileEntity extends Entity {}
