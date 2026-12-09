import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.guidance.aam.*;
import com.yourname.radaraddon.guidance.ir.*;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/** Real observation/scheduling/store entry, with no live Forge or VS collision claim. */
public final class IrSunFlightChecks {
    static final ServerLevel LEVEL=new ServerLevel();
    static final Vec3 POS=new Vec3(0,280,0),NOSE=new Vec3(0,0,1);
    static VsPhysics.Hull target;
    static int checks,failures;
    static void check(boolean ok,String why){checks++;if(!ok){failures++;System.out.println("FAIL "+why);}}
    static Entity scene(boolean loaded){
        IrSceneShips.clear();IrRackSeeker.clear();IrScanBudget.clear();LEVEL.tick+=1000;
        SensorScanOps.clear=true;IrHeatIndex.heat=0;
        AamSeekerLogic.sun=new Vec3(Math.sin(Math.toRadians(1)),0,Math.cos(Math.toRadians(1)));
        target=new VsPhysics.Hull(42,LEVEL.dimension());target.position=POS.add(0,0,600);target.loaded=loaded;
        var carrier=new VsPhysics.Hull(7,LEVEL.dimension());carrier.position=POS;
        VsPhysics.members=List.of(target,carrier);VsShipCache.update(LEVEL);
        RackVsLaunch.origin=POS;RackVsLaunch.bore=NOSE;
        var m=new Closemissile2SunEntity();m.world=LEVEL;m.pos=POS;m.velocity=NOSE.scale(12);
        m.getPersistentData().putLong("test_launch_ship",7);
        IrSeekerFlight.cue(m,IrCue.ship(42,target.position));
        return m;
    }
    static IrSeekerState tick(Entity m){LEVEL.tick++;m.tickCount++;check(IrSeekerFlight.tick(LEVEL,m),"flight owns IR round");return IrSeekerStore.load(m.getPersistentData());}
    static void realEntry(){
        Entity m=scene(true);var s=tick(m);long start=LEVEL.tick,firstSun=-1;
        check("ship:42".equals(s.key)&&s.outcome==IrSeekerStep.TRACK,"sun in actual scene does not steal first target capture");
        for(int i=1;i<=64;i++){
            s=tick(m);
            if(LEVEL.tick-start<60)check("ship:42".equals(s.key),"actual 2-tick schedule stays on target before 3 seconds "+i);
            if("sun".equals(s.key)&&firstSun<0)firstSun=LEVEL.tick;
        }
        check(firstSun-start>=60&&firstSun-start<=62,"actual flight entry opens solar competition after 60 ticks on a sample");
        target.loaded=false;
        for(int i=0;i<4;i++)s=tick(m);
        check("sun".equals(s.key)&&s.outcome==IrSeekerStep.TRACK,"actual state reload each tick retains qualified solar tracking");
        check(s.trackPoint==null&&s.fuzeShip==0,"solar takeover does not inherit a real-target MEMORY point or ship fuze");
        LEVEL.tick+=5;
        // Fill this tick's shared budget before re-entering flight: cached solar steering must not outlive its observation.
        while(IrScanBudget.tryAcquire(LEVEL)){}
        m.tickCount++;IrSeekerFlight.tick(LEVEL,m);s=IrSeekerStore.load(m.getPersistentData());
        check(!"sun".equals(s.key)&&s.samplePoint==null&&s.trackPoint==null,
                "budget gap discards stale solar steering before the ordinary sample gate");
    }
    static void emptyAndLegacy(){
        Entity m=scene(false);
        for(int i=0;i<75;i++)check(!"sun".equals(tick(m).key),"actual empty scene never locks the sun "+i);
        for(int oldOutcome:new int[]{IrSeekerStep.TRACK,IrSeekerStep.MEMORY}){
            m=scene(false);var tag=m.getPersistentData();
            tag.putBoolean("radaraddon_irs_lock",true);tag.putString("radaraddon_irs_key","sun");
            tag.putInt("radaraddon_irs_out",oldOutcome);tag.putLong("radaraddon_irs_at",LEVEL.tick);
            tag.putDouble("radaraddon_irs_range",1000);
            for(String k:new String[]{"sp","tp"}){tag.putDouble("radaraddon_irs_"+k+"x",0);tag.putDouble("radaraddon_irs_"+k+"y",280);tag.putDouble("radaraddon_irs_"+k+"z",1000);}
            var s=tick(m);
            check(s.outcome!=IrSeekerStep.TRACK&&s.samplePoint==null&&s.trackPoint==null,"old solar cached state cannot steer after upgrade "+oldOutcome);
        }
    }
    static void budgetGap(){
        Entity m=scene(true);IrSeekerState s=null;
        for(int i=0;i<41;i++)s=tick(m);
        LEVEL.tick+=100;s=tick(m);long restarted=LEVEL.tick;
        check("ship:42".equals(s.key)&&m.getPersistentData().getLong("radaraddon_irs_sun_since")==restarted,
                "flight's capped dt cannot turn a skipped sampling gap into solar dwell");
        for(int i=0;i<59;i++)check(!"sun".equals(tick(m).key),"gap requires a new full overlap interval "+i);
        m=scene(true);for(int i=0;i<41;i++)s=tick(m);
        LEVEL.tick-=30;s=tick(m);
        check(s.lastStep==LEVEL.tick&&"ship:42".equals(s.key)
                &&m.getPersistentData().getLong("radaraddon_irs_sun_since")==LEVEL.tick,
                "clock rollback forces a current real observation and restarts the solar timer");
    }
    static void rackEntry(){
        scene(true);var first=IrLaunchCueService.observeView(LEVEL,null,BlockPos.ZERO,BlockPos.ZERO,42,true,(byte)13);
        LEVEL.tick+=2;var captured=IrLaunchCueService.observeView(LEVEL,null,BlockPos.ZERO,BlockPos.ZERO,42,true,(byte)13);
        check(first.code==IrCaptureRules.WARMUP&&captured.captured()&&captured.cue.shipId==42,"actual rack scene with the sun still captures the plane");
        scene(false);var empty=IrLaunchCueService.observeView(LEVEL,null,BlockPos.ZERO,BlockPos.ZERO,42,true,(byte)13);
        check(empty.code==IrCaptureRules.NONE&&!empty.captured(),"actual rack scene with only the sun remains empty");
    }
    public static void main(String[] args){realEntry();emptyAndLegacy();budgetGap();rackEntry();
        System.out.println("IR sun production entry: "+(checks-failures)+"/"+checks+" passed; failures="+failures);
        if(failures>0)System.exit(1);
    }
    public static final class Closemissile2SunEntity extends Entity {}
}
