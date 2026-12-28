import java.util.*;
import com.yourname.radaraddon.eo.*;
import com.yourname.radaraddon.eo.net.*;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;

/** Device geometry and ray results are boundaries; the complete station/source/track classes are production. */
public class LaserHoldProbe {
    static int count;static long sequence;
    static ServerLevel level;static ServerPlayer owner;
    static LaserTargetingPodBlockEntity pod;static EoStationRuntime runtime;
    static void ok(boolean value,String message){count++;if(!value)throw new AssertionError(message);}
    static void equal(Vec3 actual,Vec3 expected,String message){ok(actual!=null&&actual.distanceToSqr(expected)<1e-16,message);}
    static void setup(){
        level=new ServerLevel();owner=new ServerPlayer(level);pod=new LaserTargetingPodBlockEntity();
        runtime=new EoStationRuntime(pod);pod.runtime=runtime;pod.followSlew=true;pod.setUser(owner.id);
        sequence=0;OpticalVisibilityService.reset();OpticalWeaponService.mode=WeaponSeekerMode.LASER;
        runtime.begin(owner,UUID.randomUUID());
    }
    static EoIntentPacket packet(EoAction action){return new EoIntentPacket(pod.getBlockPos(),runtime.session().id(),sequence++,action,0,0,1,0,1688,0,null);}
    static void action(EoAction action){runtime.intent(owner,packet(action));}
    static void step(int count){for(int i=0;i<count;i++){level.time++;runtime.tick(level);}}
    static void hold(Vec3 point){
        if(!runtime.laserEnabled())action(EoAction.LASER);
        OpticalVisibilityService.acquisitionPoint=point;action(EoAction.TRACK);
        equal(runtime.laserHoldPoint(),point,"F immediately captures this server measurement");
        step(2);
    }
    static OpticalLaserSpot spot(){return OpticalLaserSources.get(level,runtime.sourceId(),runtime.laserCode());}
    static void withdrawn(String label){
        ok(!runtime.laserEnabled()&&runtime.laserHoldPoint()==null,label+": request and pin cleared");
        ok(spot()==null&&!pod.isLasing(),label+": source withdrawn immediately");
        ok(runtime.launchContext(level.time)==null,label+": launch cache revoked");
    }
    public static void main(String[] args){
        setup();Vec3 first=new Vec3(2,0,90);hold(first);UUID identity=runtime.sourceId();
        ok(spot()!=null&&spot().target().kind()==OpticalTargetKind.WORLD_POINT,"entity hit becomes WORLD_POINT source");
        equal(spot().point(),first,"published point is measured position, not source entity anchor");
        ok(runtime.track().target()==null,"fixed mission is separate from OpticalTrack");
        ok(runtime.launchContext(level.time)!=null,"real fixed source enables laser release");
        OpticalVisibilityService.acquisitionPoint=new Vec3(400,20,80);pod.origin=new Vec3(10,0,0);step(2);
        equal(runtime.laserHoldPoint(),first,"moving entity and carrier never reanchor fixed point");
        equal(spot().point(),first,"carrier motion preserves world point");
        equal(pod.slewed,first.subtract(pod.origin).normalize(),"carrier motion updates physical bearing");
        runtime.intent(owner,new EoIntentPacket(pod.getBlockPos(),runtime.session().id(),sequence++,EoAction.AIM_WORLD,90,0,1,EoIntentPacket.AIM_SLEWING,1688,0,null,new Vec3(-900,0,0)));
        runtime.followLaserDirection(owner,new Vec3(-1,0,0));step(1);
        equal(pod.slewed,first.subtract(pod.origin).normalize(),"AIM and linked aim cannot override fixed bearing");
        step(100);equal(runtime.laserHoldPoint(),first,"hold exceeds 60-tick optical memory");
        ok(spot()!=null&&identity.equals(spot().sourceId()),"long hold retains exact source identity");
        pod.setUser(null);step(140);
        ok(!runtime.hasSession()&&spot()!=null,"closing view leaves autonomous fixed illumination active");
        equal(runtime.laserHoldPoint(),first,"closed view retains exact fixed point");
        var saved=new net.minecraft.nbt.CompoundTag();runtime.save(saved);
        var reloaded=new EoStationRuntime(pod);reloaded.load(saved);
        ok(!reloaded.laserEnabled()&&reloaded.laserHoldPoint()==null,"restart cannot resurrect fixed task as free-look beam");

        setup();hold(new Vec3(0,0,5000));ok(spot()!=null,"exact 5000-metre boundary accepted");
        pod.origin=new Vec3(0,0,-.0001);step(1);withdrawn("range beyond 5000 on non-ray tick");
        ok(runtime.hasSession(),"range loss does not close native viewer");
        pod.origin=Vec3.ZERO;step(4);ok(spot()==null&&!runtime.laserEnabled(),"returning within range cannot auto-restart elsewhere");

        setup();hold(new Vec3(0,0,100));runtime.close();pod.reachable=false;step(1);
        withdrawn("physical gimbal loss on non-ray tick");ok(pod.getUser()==null,"lost external task releases pod claim");
        setup();hold(new Vec3(0,0,100));pod.zoom=.01f;step(4);
        ok(spot()!=null&&runtime.laserEnabled(),"zoom does not change fixed-point mechanical limit");

        setup();first=new Vec3(0,0,120);hold(first);identity=runtime.sourceId();
        OpticalVisibilityService.laserBlocked=true;step(2);
        ok(spot()==null&&!pod.isLasing(),"blocked laser suppresses source");
        equal(runtime.laserHoldPoint(),first,"occlusion retains immutable pin");
        ok(runtime.laserEnabled()&&runtime.launchContext(level.time)==null,"occlusion keeps request but revokes live fire permission");
        OpticalVisibilityService.unknown=true;step(90);
        equal(runtime.laserHoldPoint(),first,"unknown ray does not turn into generic memory timeout");
        ok(spot()==null,"unknown geometry never publishes a fake source");
        OpticalVisibilityService.laserBlocked=false;OpticalVisibilityService.unknown=false;step(2);
        equal(spot().point(),first,"clear ray restores only the same point");ok(identity.equals(spot().sourceId()),"clear ray restores same source UUID");
        runtime.close();level.time++;if((level.time&1)!=0)level.time++;
        OpticalRayBudget.of(level).charge(OpticalRayBudget.RAYS_PER_TICK);runtime.tick(level);
        ok(spot()==null&&runtime.laserHoldPoint()!=null,"budget deferral suppresses source without losing pin");

        setup();action(EoAction.LASER);OpticalVisibilityService.unknown=true;int calls=OpticalVisibilityService.calls;action(EoAction.TRACK);
        ok(OpticalVisibilityService.calls==calls+1,"F takes one current center measurement, not capture gate");
        ok(runtime.laserHoldPoint()==null,"unknown accepted press does not create hold");
        OpticalVisibilityService.unknown=false;step(100);ok(runtime.laserHoldPoint()==null,"later visibility cannot capture a different future point");
        OpticalVisibilityService.stale=true;action(EoAction.TRACK);
        ok(runtime.laserHoldPoint()==null,"old but otherwise usable observation is rejected at F");
        OpticalVisibilityService.stale=false;OpticalVisibilityService.acquisitionPoint=new Vec3(Double.NaN,0,100);action(EoAction.TRACK);
        ok(runtime.laserHoldPoint()==null,"nonfinite measured point rejected");
        OpticalVisibilityService.acquisitionPoint=new Vec3(0,0,5000.001);action(EoAction.TRACK);
        ok(runtime.laserHoldPoint()==null,"out-of-range press is not queued");

        setup();hold(new Vec3(0,0,100));action(EoAction.UNTRACK);
        ok(runtime.laserEnabled()&&runtime.laserHoldPoint()==null,"G removes hold and keeps L armed");
        ok(spot()==null&&runtime.launchContext(level.time)==null&&runtime.track().target()==null,"G immediately clears source, launch and old track");
        OpticalVisibilityService.acquisitionPoint=null;step(2);ok(spot()!=null,"G resumes only fresh free-look illumination");
        hold(new Vec3(0,0,100));action(EoAction.LASER);withdrawn("L off");
        step(10);ok(spot()==null&&runtime.track().target()==null,"L off cannot resume prior optical or laser target");

        setup();hold(new Vec3(0,0,100));ServerPlayer stranger=new ServerPlayer(level);
        ok(!runtime.setLaserEnabled(stranger,false),"another operator cannot toggle source");
        ok(!runtime.holdLaserPoint(stranger,new Vec3(0,0,200)),"another operator cannot repin");
        ok(!runtime.clearLaserPoint(stranger),"another operator cannot clear hold");
        ok(!runtime.followLaserDirection(stranger,new Vec3(1,0,0)),"another operator cannot steer");
        level.players.remove(owner.id);step(1);withdrawn("owner logout");
        setup();hold(new Vec3(0,0,100));owner.level=new ServerLevel();step(1);withdrawn("owner changed world");
        setup();hold(new Vec3(0,0,100));pod.canUse=false;step(1);withdrawn("permission loss");
        setup();hold(new Vec3(0,0,100));runtime.remove(level);withdrawn("station removal");

        setup();hold(new Vec3(0,0,100));EoStationRuntime emitter=runtime;LaserTargetingPodBlockEntity physical=pod;
        var mirror=new LaserTargetingPodBlockEntity();mirror.illuminator=false;mirror.followSlew=true;mirror.reachable=false;
        mirror.origin=new Vec3(0,0,-6000);mirror.setUser(owner.id);mirror.delegate=emitter;
        var mirrorRuntime=new EoStationRuntime(mirror);mirror.runtime=mirrorRuntime;mirrorRuntime.begin(owner,UUID.randomUUID());
        ok(mirrorRuntime.setLaserEnabled(owner,true)&&mirrorRuntime.holdLaserPoint(owner,new Vec3(0,0,100)),"nonemitting rack stores authorized same-point mirror");
        mirrorRuntime.setSelectedLaserSource(emitter.sourceId(),emitter.laserCode(),emitter.laserGroup());
        level.time+=2;mirrorRuntime.tick(level);mirrorRuntime.send(owner);
        ok(mirrorRuntime.laserHoldPoint()!=null&&emitter.laserHoldPoint()!=null,"rack axis/range cannot cancel reachable physical emitter");
        ok(!mirror.isLasing()&&OpticalLaserSources.get(level,mirrorRuntime.sourceId(),mirrorRuntime.laserCode())==null,"rack mirror cannot emit a source");
        var state=EoNetwork.last;equal(state.laserHold,emitter.laserHoldPoint(),"packet reports actual held point");
        ok(state.laserEnabled&&(boolean)state.args[5],"packet separates requested state from real physical laser flag");
        ok(state.args[4].equals("TRACKING")&&((OpticalTargetRef)state.args[9]).kind()==OpticalTargetKind.WORLD_POINT,"ordinary ACK reports WORLD_POINT tracking for held camera");
        ok(state.args[14].equals(emitter.sourceId()),"delegated packet reports exact physical source UUID");
        physical.reachable=false;level.time++;mirrorRuntime.tick(level);
        ok(!emitter.laserEnabled()&&!mirrorRuntime.laserEnabled(),"mirror-first tick checks real emitter bounds before use");
        ok(OpticalLaserSources.get(level,emitter.sourceId(),emitter.laserCode())==null,"delegate bound failure withdraws real source");

        setup();action(EoAction.LASER);calls=OpticalVisibilityService.calls;int hooks=pod.hookCalls;
        var rejected=new EoIntentPacket(pod.getBlockPos(),UUID.randomUUID(),sequence++,EoAction.TRACK,0,0,1,0,1688,0,null);
        runtime.intent(owner,rejected);ok(pod.hookCalls==hooks&&OpticalVisibilityService.calls==calls,"wrong session cannot reach bridge or capture");
        rejected=new EoIntentPacket(pod.getBlockPos(),runtime.session().id(),sequence++,EoAction.TRACK,Float.NaN,0,1,0,1688,0,null);
        runtime.intent(owner,rejected);ok(pod.hookCalls==hooks&&OpticalVisibilityService.calls==calls,"nonfinite packet cannot reach bridge or capture");
        var accepted=packet(EoAction.TRACK);runtime.intent(owner,accepted);calls=OpticalVisibilityService.calls;hooks=pod.hookCalls;
        runtime.intent(owner,accepted);ok(pod.hookCalls==hooks&&OpticalVisibilityService.calls==calls,"replayed press cannot recapture");
        setup();action(EoAction.TRACK);step(6);
        ok(runtime.track().valid(level.time),"ordinary optical target exists before L");
        action(EoAction.LASER);
        ok(runtime.track().target()==null&&runtime.launchContext(level.time)==null,"L clears prior optical target and cached permission");
        step(80);ok(runtime.track().target()==null&&runtime.laserHoldPoint()==null,"old optical target cannot reappear after L");
        action(EoAction.LASER);action(EoAction.TRACK);action(EoAction.LASER);step(100);
        ok(runtime.track().target()==null&&runtime.laserHoldPoint()==null,"L cancels a pending optical acquisition instead of allowing future capture");
        hold(new Vec3(0,0,100));identity=runtime.sourceId();var before=spot();
        ok(runtime.setLaserEnabled(owner,true),"repeated enable accepted for same owner");
        equal(runtime.laserHoldPoint(),new Vec3(0,0,100),"repeated enable preserves established pin");
        ok(spot()==before&&identity.equals(runtime.sourceId()),"repeated enable is idempotent for published source");
        setup();action(EoAction.LASER);
        Vec3 surface=new Vec3(0,80,80),interior=new Vec3(0,79.998,80);
        OpticalVisibilityService.target=OpticalTargetRef.world(level.dimension().location(),interior);
        OpticalVisibilityService.acquisitionPoint=surface;
        action(EoAction.TRACK);
        equal(runtime.laserHoldPoint(),interior,"a surface pin stays inside the measured solid voxel");
        System.out.println("EO production fixed-laser assertions: "+count+" passed");
    }
}
