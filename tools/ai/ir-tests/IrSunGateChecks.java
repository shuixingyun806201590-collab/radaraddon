import com.yourname.radaraddon.guidance.ir.*;
import com.yourname.radaraddon.guidance.aam.IrCaptureRules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.lang.reflect.Method;
import java.util.List;

/** Production decisions and storage. No target truth, Forge flight, or collision is simulated here. */
public final class IrSunGateChecks {
    static final Vec3 ORIGIN=Vec3.ZERO,NOSE=new Vec3(0,0,1);
    static final IrSeekerSpec SPEC=IrSeekerSpec.AIRCRAFT_FLIGHT_2;
    static final String P="radaraddon_irs_";
    static int checks,failures;
    static Method clocked;
    static {
        try {clocked=IrSeekerLogic.class.getMethod("stepFlight",IrSeekerState.class,IrSeekerSpec.class,
                Vec3.class,Vec3.class,List.class,int.class,Vec3.class,long.class);}
        catch(NoSuchMethodException baseline) {clocked=null;}
    }
    static void check(boolean ok,String why){checks++;if(!ok){if(failures<24)System.out.println("FAIL "+why);failures++;}}
    static Vec3 at(double angle,double range){double a=Math.toRadians(angle);return new Vec3(Math.sin(a)*range,0,Math.cos(a)*range);}
    static IrHeatSource heat(int kind,String key,double angle,double apparent){return new IrHeatSource(kind,key,at(angle,kind==IrHeatSource.SUN?1000:600),Vec3.ZERO,apparent);}
    static IrHeatSource target(String key){return heat(IrHeatSource.SHIP,key,0,1.2);}
    static IrHeatSource sun(double angle){return heat(IrHeatSource.SUN,"sun",angle,50);}
    static IrSeekerStep fly(IrSeekerState s,long tick,int dt,List<IrHeatSource> sources){
        try {
            IrSeekerStep result=clocked==null?IrSeekerLogic.step(s,SPEC,ORIGIN,NOSE,sources,dt,null)
                    :(IrSeekerStep)clocked.invoke(null,s,SPEC,ORIGIN,NOSE,sources,dt,null,tick);
            s.outcome=result.outcome;s.aimDir=result.aimDir;s.aimRange=result.range;s.aimVel=result.aimVel;s.lastStep=tick;
            s.samplePoint=result.outcome==IrSeekerStep.TRACK?ORIGIN.add(result.aimDir.scale(result.range)):null;
            return result;
        } catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    static boolean primary(IrSeekerStep r,String key){return r.outcome==IrSeekerStep.TRACK&&r.primary!=null&&key.equals(r.primary.key);}
    static CompoundTag stored(IrSeekerState s){CompoundTag t=new CompoundTag();IrSeekerStore.save(t,s);return t;}
    static IrSeekerState overlap(long until){
        IrSeekerState s=new IrSeekerState();
        for(long tick=0;tick<=until;tick+=2)fly(s,tick,2,List.of(target("ship:7"),sun(1)));
        return s;
    }
    static void rack(){
        for(IrSeekerSpec spec:new IrSeekerSpec[]{IrSeekerSpec.AIRCRAFT_RACK_1,IrSeekerSpec.AIRCRAFT_RACK_2,IrSeekerSpec.AIRCRAFT_RACK_3,IrSeekerSpec.AAM,IrSeekerSpec.MANPADS,IrSeekerSpec.DUAL}){
            IrRackSeekerState empty=new IrRackSeekerState(),plain=new IrRackSeekerState(),lit=new IrRackSeekerState();
            for(int tick=0;tick<=100;tick+=2){
                IrRackView none=IrRackJudge.observe(empty,spec,ORIGIN,NOSE,null,List.of(sun(0)),2,false,tick);
                check(none.code==IrCaptureRules.NONE&&!none.captured()&&!none.locked&&none.signal==0,
                        "pre-launch sun alone cannot lock or add a signal "+tick);
                IrHeatSource t=target("ship:7");t.shipId=7;
                IrRackView a=IrRackJudge.observe(plain,spec,ORIGIN,NOSE,null,List.of(t),2,false,tick);
                IrRackView b=IrRackJudge.observe(lit,spec,ORIGIN,NOSE,null,List.of(t,sun(1)),2,false,tick);
                check(a.code==b.code&&a.signal==b.signal&&a.axis.distanceTo(b.axis)<1e-10
                        &&(!b.captured()||b.cue.shipOrZero()==7),"sun never biases the rack's real capture "+tick);
            }
        }
        IrRackSeekerState flare=new IrRackSeekerState();
        IrHeatSource f=heat(IrHeatSource.FLARE,"flare:1",.5,100);
        IrRackJudge.observe(flare,SPEC,ORIGIN,NOSE,null,List.of(f,sun(0)),2,false,0);
        IrRackView captured=IrRackJudge.observe(flare,SPEC,ORIGIN,NOSE,null,List.of(f,sun(0)),2,false,2);
        check(captured.captured()&&"flare:1".equals(flare.seeker.key),"pre-launch flare capture remains intact");
    }
    static void flight(){
        IrSeekerState empty=new IrSeekerState();
        for(int tick=0;tick<=120;tick+=2)check(fly(empty,tick,2,List.of(sun(0))).outcome!=IrSeekerStep.TRACK,
                "no real target means no solar capture "+tick);
        for(double angle:new double[]{0,1,2}){
            IrSeekerState s=new IrSeekerState();
            for(int tick=0;tick<60;tick+=2)check(primary(fly(s,tick,2,List.of(target("ship:7"),sun(angle))),"ship:7"),
                    "overlap must last a full 60 game ticks angle="+angle+" tick="+tick);
            check(primary(fly(s,59,1,List.of(target("ship:7"),sun(angle))),"ship:7"),"59 ticks remains on real target");
            check(primary(fly(s,60,1,List.of(target("ship:7"),sun(angle))),"sun"),"exact 60 ticks permits solar competition angle="+angle);
            check(primary(fly(s,62,2,List.of(sun(angle))),"sun"),"earned solar capture may continue without original target");
            check(primary(fly(s,62,200,List.of(sun(angle))),"sun"),"repeat same tick preserves earned lock without fresh dwell");
            check(fly(s,66,4,List.of(sun(angle))).outcome!=IrSeekerStep.TRACK,"long gap breaks an earned solar track");
        }
        IrSeekerState outside=new IrSeekerState();
        for(int tick=0;tick<=120;tick+=2)check(primary(fly(outside,tick,2,List.of(target("ship:7"),sun(2.001))),"ship:7"),
                "sun merely in FOV beyond two degrees cannot compete "+tick);
        IrSeekerState cue=new IrSeekerState();IrSeekerLogic.cue(cue,SPEC,ORIGIN,NOSE,at(0,600));
        check(fly(cue,100,200,List.of(sun(0))).outcome!=IrSeekerStep.TRACK,"cue bearing without measured heat never authorizes sun");
        cue=new IrSeekerState();IrSeekerLogic.cue(cue,SPEC,ORIGIN,NOSE,at(0,600));
        check(primary(fly(cue,100,200,List.of(target("ship:7"),sun(0))),"ship:7"),"first real capture has zero elapsed credit despite a huge dt");
        check(stored(cue).getLong(P+"sun_since")==100,"first true observation starts the overlap clock");
        IrSeekerState flared=overlap(40);
        check(primary(fly(flared,42,2,List.of(target("ship:7"),sun(1),heat(IrHeatSource.FLARE,"flare:1",.5,100))),"flare:1"),
                "ordinary flare still wins immediately when brighter");
        check(!stored(flared).contains(P+"sun_since"),"flare does not become a real target earning sun credit");
    }
    static void timing(){
        IrSeekerState repeated=new IrSeekerState();
        for(int repeat=0;repeat<100;repeat++)check(primary(fly(repeated,0,200,List.of(target("ship:7"),sun(0))),"ship:7"),
                "duplicate game tick never advances overlap "+repeat);
        for(String reset:new String[]{"separated","sun_missing","target_missing","cold","target_changed","gap","rollback"}){
            IrSeekerState s=overlap(40);long start=44;
            if(reset.equals("separated"))fly(s,42,2,List.of(target("ship:7"),sun(2.1)));
            if(reset.equals("sun_missing"))fly(s,42,2,List.of(target("ship:7")));
            if(reset.equals("target_missing"))fly(s,42,2,List.of(sun(0)));
            if(reset.equals("cold"))fly(s,42,2,List.of(heat(IrHeatSource.SHIP,"ship:7",0,.001),sun(0)));
            String key="ship:7";
            if(reset.equals("target_changed")){key="ship:8";start=42;}
            if(reset.equals("gap"))start=100;
            if(reset.equals("rollback"))start=39;
            for(long tick=start;tick<start+60;tick+=2)check(primary(fly(s,tick,tick==start?Integer.MAX_VALUE:2,List.of(target(key),sun(0))),key),
                    reset+" resets continuous same-target exposure at tick "+tick);
            check(primary(fly(s,start+60,2,List.of(target(key),sun(0))),"sun"),reset+" can qualify after a fresh full interval");
        }
        IrSeekerState invalid=overlap(40);
        IrHeatSource broken=new IrHeatSource(IrHeatSource.SUN,"sun",new Vec3(Double.NaN,0,1000),Vec3.ZERO,50);
        fly(invalid,42,2,List.of(target("ship:7"),broken));
        check(!stored(invalid).contains(P+"sun_since"),"nonfinite angular observation earns no continuity");
    }
    static void store(){
        IrSeekerState s=overlap(40);CompoundTag tag=stored(s);
        check(tag.contains(P+"sun_since")&&tag.getLong(P+"sun_since")==0&&tag.getLong(P+"sun_at")==40,
                "ongoing timer saves its real game ticks");
        s=IrSeekerStore.load(tag);
        check(primary(fly(s,40,20,List.of(target("ship:7"),sun(1))),"ship:7"),"reload at same tick cannot add dwell");
        for(int tick=42;tick<60;tick+=2)check(primary(fly(s,tick,2,List.of(target("ship:7"),sun(1))),"ship:7"),"reload preserves only elapsed dwell "+tick);
        check(primary(fly(s,60,2,List.of(target("ship:7"),sun(1))),"sun"),"valid stored timer completes at 60");
        tag=stored(s);check(tag.getBoolean(P+"sun_lock"),"earned solar capture persists its explicit eligibility");
        s=IrSeekerStore.load(tag);check(primary(fly(s,62,2,List.of(sun(1))),"sun"),"qualified sun capture survives an immediate reload");
        for(int outcome:new int[]{IrSeekerStep.TRACK,IrSeekerStep.MEMORY}){
            CompoundTag old=new CompoundTag();old.putString(P+"key","sun");old.putBoolean(P+"lock",true);old.putInt(P+"out",outcome);
            old.putLong(P+"at",100);old.putDouble(P+"range",1000);old.putDouble(P+"ax",0);old.putDouble(P+"ay",0);old.putDouble(P+"az",1);
            for(String prefix:new String[]{"sp","tp"}){old.putDouble(P+prefix+"x",0);old.putDouble(P+prefix+"y",0);old.putDouble(P+prefix+"z",1000);}
            IrSeekerState legacy=IrSeekerStore.load(old);
            check(!legacy.locked&&legacy.lastStep==Long.MIN_VALUE&&legacy.samplePoint==null&&legacy.trackPoint==null
                    &&legacy.outcome==IrSeekerStep.SEARCH,"legacy solar state cannot steer from cached TRACK/MEMORY "+outcome);
            check(fly(legacy,100,200,List.of(sun(0))).outcome!=IrSeekerStep.TRACK,"legacy sun alone cannot relock "+outcome);
        }
        for(String missing:new String[]{"sun_since","sun_at","sun_key","sun_lock"}){
            IrSeekerState earned=overlap(60);CompoundTag partial=stored(earned);partial.remove(P+missing);
            IrSeekerState restored=IrSeekerStore.load(partial);
            check(!restored.locked&&restored.samplePoint==null,"partial solar history rejects inherited sun lock: "+missing);
        }
        tag=stored(overlap(40));tag.remove(P+"sun_since");
        s=IrSeekerStore.load(tag);check(s.locked&&"ship:7".equals(s.key),"older real-target lock remains valid without solar fields");
        check(primary(fly(s,42,200,List.of(target("ship:7"),sun(0))),"ship:7")&&stored(s).getLong(P+"sun_since")==42,
                "missing history starts now instead of borrowing lastStep");
        tag=stored(overlap(40));tag.putLong(P+"sun_at",1000);
        s=IrSeekerStore.load(tag);fly(s,42,2,List.of(target("ship:7"),sun(0)));
        check(stored(s).getLong(P+"sun_since")==42,"future stored tick resets instead of producing negative elapsed credit");
    }
    public static void main(String[] args){
        String group=args.length==0?"all":args[0];
        if(group.equals("all")||group.equals("rack"))rack();
        if(group.equals("all")||group.equals("flight"))flight();
        if(group.equals("all")||group.equals("timing"))timing();
        if(group.equals("all")||group.equals("store"))store();
        System.out.println("IR sun gate: "+(checks-failures)+"/"+checks+" passed; failures="+failures+"; clocked="+(clocked!=null));
        if(failures>0)System.exit(1);
    }
}
