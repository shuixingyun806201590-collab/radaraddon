import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.bread.entity.Closemissile2ProbeEntity;
import com.yourname.radaraddon.flight.*;
import com.yourname.radaraddon.guidance.aam.*;
import com.yourname.radaraddon.guidance.ir.*;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.List;

public final class IrTerminalObservationChecks {
    private static final ServerLevel LEVEL=new ServerLevel();
    private static final Vec3 ORIGIN=new Vec3(0,400,0),FORWARD=new Vec3(0,0,1);
    private static VsPhysics.Hull target;
    private static int checks,failures;
    private static void check(boolean ok,String label){checks++;if(!ok){failures++;System.out.println("FAIL "+label);}}
    private static boolean near(Vec3 a,Vec3 b){return a!=null&&b!=null&&a.distanceTo(b)<1e-7;}
    private static Closemissile2ProbeEntity scene(double range,double angle,double speed,Vec3 targetVelocity){
        // Each scenario starts at the same budget phase, including in the old-code negative control.
        IrSceneShips.clear();IrScanBudget.clear();LEVEL.tick=1000;
        SensorScanOps.clear=true;IrHeatIndex.heat=0;DecoyCloudIndex.flares=List.of();
        MissileTuningData.value=MissileFlightScale.WORLD_DEFAULT;
        target=new VsPhysics.Hull(42,LEVEL.dimension());
        double rad=Math.toRadians(angle);
        target.position=ORIGIN.add(Math.sin(rad)*range,0,Math.cos(rad)*range);target.velocity=targetVelocity;
        var carrier=new VsPhysics.Hull(7,LEVEL.dimension());carrier.position=ORIGIN;
        VsPhysics.members=List.of(target,carrier);VsShipCache.update(LEVEL);
        var m=new Closemissile2ProbeEntity();m.world=LEVEL;m.pos=ORIGIN;m.velocity=FORWARD.scale(speed);
        m.getPersistentData().putLong("test_launch_ship",7);
        IrSeekerFlight.cue(m,IrCue.ship(42,target.position));
        return m;
    }
    private static IrSeekerState tick(Closemissile2ProbeEntity m){
        LEVEL.tick++;m.tickCount++;MissileGuidanceSystem.lastTarget=null;
        IrSeekerFlight.tick(LEVEL,m);return IrSeekerStore.load(m.getPersistentData());
    }
    private static void nonSampleWorldPoint(Vec3 targetVelocity,boolean managed){
        var m=scene(180,0,12,targetVelocity);m.getPersistentData().putBoolean("test_managed",managed);
        var s=tick(m);long sampled=s.lastStep;Vec3 point=target.position;
        check(s.outcome==IrSeekerStep.TRACK,"first observation actually TRACK");
        check(near(MissileGuidanceSystem.lastTarget,point),"first steer uses observed world point");
        m.pos=m.pos.add(8,2,14);target.position=target.position.add(targetVelocity.scale(.05));
        s=tick(m);
        check(s.lastStep==sampled,"second tick reuses observation without scanning");
        Vec3 expected=point.add(targetVelocity.scale(.05));
        check(near(MissileGuidanceSystem.lastTarget,expected),"non-sample point excludes missile motion; targetVelocity="+targetVelocity.length()+" managed="+managed);
        check(m.getPersistentData().contains("radaraddon_irs_spx")&&m.getPersistentData().contains("radaraddon_irs_spy")
                &&m.getPersistentData().contains("radaraddon_irs_spz"),"complete world point is persisted");
        check(near(s.trackPoint,point),"separate non-decoy MEMORY point stays at last real observation");
    }
    private static void upgrade(String form){
        var m=scene(350,0,10,Vec3.ZERO);var s=tick(m);var tag=m.getPersistentData();
        tag.remove("radaraddon_irs_spx");tag.remove("radaraddon_irs_spy");tag.remove("radaraddon_irs_spz");
        if(form.equals("partial"))tag.putDouble("radaraddon_irs_spx",123);
        if(form.equals("nan")){
            tag.putDouble("radaraddon_irs_spx",Double.NaN);tag.putDouble("radaraddon_irs_spy",400);tag.putDouble("radaraddon_irs_spz",350);
        }
        m.pos=m.pos.add(12,0,15);
        if(form.equals("old-unloaded"))target.loaded=false;
        s=tick(m);
        check(s.lastStep==LEVEL.tick,"old/incomplete observation is freshly scanned "+form);
        if(form.equals("old-unloaded"))check(s.outcome!=IrSeekerStep.TRACK,"old save cannot manufacture TRACK from unloaded cue");
        else check(s.outcome==IrSeekerStep.TRACK&&near(MissileGuidanceSystem.lastTarget,target.position),"restored TRACK uses newly observed world point "+form);
    }
    private static void decoyAndMemory(){
        var m=scene(180,0,12,Vec3.ZERO);target.loaded=false;
        var flare=new DecoySim();flare.point=ORIGIN.add(0,0,180);flare.velocity=new Vec3(.5,0,0);
        DecoyCloudIndex.flares=List.of(flare);
        var s=tick(m);long at=s.lastStep;Vec3 point=flare.point;
        check(s.outcome==IrSeekerStep.TRACK&&s.key.equals("flare:91"),"real scene and seeker still follow stronger decoy");
        check(s.trackPoint==null&&s.fuzeShip==0,"decoy never grants a MEMORY point or ship fuze");
        m.pos=m.pos.add(6,0,14);flare.point=flare.point.add(flare.velocity);s=tick(m);
        check(s.lastStep==at&&near(MissileGuidanceSystem.lastTarget,point.add(flare.velocity)),"decoy world point only follows its own velocity");
        check(s.trackPoint==null&&s.fuzeShip==0,"non-sample decoy retains existing MEMORY/fuze semantics");
        DecoyCloudIndex.flares=List.of();
        for(int i=0;i<3;i++)s=tick(m);
        check(s.outcome==IrSeekerStep.MEMORY&&s.trackPoint==null&&s.fuzeShip==0,"lost decoy remains MEMORY without a real target point");
        check(MissileGuidanceSystem.lastTarget==null,"lost decoy does not gain steering from samplePoint");

        m=scene(350,0,10,new Vec3(20,0,0));s=tick(m);point=s.trackPoint;at=s.trackAt;
        target.loaded=false;
        for(int i=0;i<3;i++){m.pos=m.pos.add(4,0,8);s=tick(m);}
        check(s.outcome==IrSeekerStep.MEMORY&&near(s.trackPoint,point),"real target retains original MEMORY observation");
        check(near(MissileGuidanceSystem.lastTarget,point.add(new Vec3(20,0,0).scale((LEVEL.tick-at)/20.0))),"MEMORY still extrapolates only the original target velocity");
    }
    private static double segmentDistance(Vec3 p,Vec3 q,Vec3 point){
        Vec3 delta=q.subtract(p);double n=delta.lengthSqr();
        double u=n<1e-12?0:Math.max(0,Math.min(1,point.subtract(p).dot(delta)/n));
        return point.distanceTo(p.add(delta.scale(u)));
    }
    private static void closedLoop(double range,double angle,double speed){
        var m=scene(range,angle,speed,Vec3.ZERO);Vec3 point=target.position;
        double min=Double.POSITIVE_INFINITY,maxOffSampleError=0,turn=0;
        int samples=0,memory=0,elapsed=0;long oldStep=Long.MIN_VALUE;
        for(int i=0;i<160;i++){
            Vec3 before=m.pos,oldVelocity=m.velocity;
            var s=tick(m);elapsed=i+1;
            if(s.lastStep!=oldStep){samples++;oldStep=s.lastStep;}
            if(s.outcome==IrSeekerStep.MEMORY)memory++;
            if(s.outcome==IrSeekerStep.TRACK&&s.lastStep!=LEVEL.tick&&MissileGuidanceSystem.lastTarget!=null)
                maxOffSampleError=Math.max(maxOffSampleError,MissileGuidanceSystem.lastTarget.distanceTo(point));
            check(Double.isFinite(m.velocity.lengthSqr()),"closed loop keeps finite velocity");
            turn+=IrSeekerLogic.angleDeg(oldVelocity,m.velocity);
            m.pos=m.pos.add(m.velocity);
            min=Math.min(min,segmentDistance(before,m.pos,point));
            if(IrSeekerFlight.blindTooLong(m)||!m.isAlive())break;
        }
        System.out.printf(java.util.Locale.ROOT,"CLOSED range=%.0f angle=%.0f speed=%.1f closest=%.6f offSampleError=%.6f turn=%.3f ticks=%d observations=%d memoryTicks=%d%n",
                range,angle,speed,min,maxOffSampleError,turn,elapsed,samples,memory);
        check(maxOffSampleError<1e-6,"closed loop PN input remains world anchored");
    }
    public static void main(String[] args){
        FlightCore.setEnabled(false);
        for(boolean managed:new boolean[]{false,true})for(Vec3 velocity:List.of(Vec3.ZERO,new Vec3(20,0,0)))
            nonSampleWorldPoint(velocity,managed);
        for(String form:List.of("old","partial","nan","old-unloaded"))upgrade(form);
        decoyAndMemory();
        for(double range:new double[]{150,450})for(double angle:new double[]{0,10,30})for(double speed:new double[]{4.7,16.5})
            closedLoop(range,angle,speed);
        System.out.println("IR terminal observation checks: "+(checks-failures)+"/"+checks);
        if(failures!=0)System.exit(1);
    }
}
