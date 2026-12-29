import com.yourname.radaraddon.guidance.aam.IrCaptureRules;
import com.yourname.radaraddon.guidance.ir.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** IR-R2: runs the real pre-launch rack seeker judge (IrRackJudge + IrSeekerLogic) against stubs. */
public class IrRackChecks {
    static int fails=0,passes=0;
    static void check(boolean ok,String what){if(ok){passes++;System.out.println("PASS "+what);}else{fails++;System.out.println("FAIL "+what);}}
    static Vec3 at(double deg,double dist){double r=Math.toRadians(deg);return new Vec3(Math.sin(r)*dist,0,Math.cos(r)*dist);}
    static IrHeatSource src(int kind,String key,Vec3 p,double app){return new IrHeatSource(kind,key,p,Vec3.ZERO,app);}
    static IrRackView obs(IrRackSeekerState st,IrSeekerSpec spec,Vec3 cue,List<IrHeatSource> seen,long tick){
        return IrRackJudge.observe(st,spec,Vec3.ZERO,new Vec3(0,0,1),cue,seen,2,false,tick);
    }
    public static void main(String[] a){
        IrSeekerSpec aam=IrSeekerSpec.forRack(13),man=IrSeekerSpec.MANPADS;
        // 1 burning mob: the old ship-only capture could never lock it
        double burnApp=IrSignature.apparent(IrSignature.living(false,false,true,1.0),150);
        IrRackSeekerState st=new IrRackSeekerState();
        IrHeatSource mob=src(IrHeatSource.LIVING,"ent:mob",at(3,150),burnApp);mob.entity=new UUID(1,2);
        IrRackView v1=obs(st,aam,null,List.of(mob),10),v2=obs(st,aam,null,List.of(mob),12);
        check(v1.code==IrCaptureRules.WARMUP&&!v1.captured(),"first observation of a hot source is warmup");
        check(v2.captured()&&v2.cue.kind==IrHeatSource.LIVING&&new UUID(1,2).equals(v2.cue.entity),"second observation captures a burning mob (any heat, not just ships)");
        // 2 elytra player for MANPADS
        st=new IrRackSeekerState();
        IrHeatSource elytra=src(IrHeatSource.LIVING,"ent:p",at(2,100),IrSignature.apparent(IrSignature.living(true,true,false,.6),100));elytra.entity=new UUID(3,4);
        obs(st,man,null,List.of(elytra),0);IrRackView ve=obs(st,man,null,List.of(elytra),2);
        check(ve.captured()&&ve.cue.kind==IrHeatSource.LIVING,"MANPADS seeker captures an elytra player at 100 blocks");
        // 3 a flare outshining the jet pulls the pre-launch seeker: the capture follows the flare, warmup restarts
        st=new IrRackSeekerState();
        IrHeatSource jet=src(IrHeatSource.SHIP,"ship:7",at(0,600),1.2);jet.shipId=7;
        obs(st,aam,null,List.of(jet),0);IrRackView cj=obs(st,aam,null,List.of(jet),2);
        check(cj.captured()&&cj.cue.shipOrZero()==7,"jet captured first");
        IrHeatSource flare=src(IrHeatSource.FLARE,"flare:1",at(.6,560),9.0);
        IrRackView f1=obs(st,aam,null,List.of(jet,flare),4);
        check(!f1.captured()&&f1.code==IrCaptureRules.WARMUP,"flare in the gate breaks the capture (warmup restarts on the new hot spot)");
        IrRackView f2=null;for(int t=6;t<20;t+=2)f2=obs(st,aam,null,List.of(jet,flare),t);
        check(f2.captured()&&f2.cue.kind==IrCue.POS,"seeker ends up captured on the flare (launch would go to the flare)");
        // 4 cold vs nothing
        st=new IrRackSeekerState();
        IrRackView cold=obs(st,aam,null,List.of(src(IrHeatSource.SHIP,"ship:9",at(2,600),aam.lockApparent*.3)),0);
        check(cold.code==IrCaptureRules.COLD,"heat below the lock threshold reads COLD");
        IrRackView none=obs(new IrRackSeekerState(),aam,null,List.of(),0);
        check(none.code==IrCaptureRules.NONE&&none.signal==0,"empty view reads NONE with no growl");
        // 5 radar cue only points the seeker: a source inside the displayed rack circle is available with and without a cue
        IrHeatSource side=src(IrHeatSource.SHIP,"ship:5",at(23,500),1.5);side.shipId=5;
        st=new IrRackSeekerState();IrRackView uncued=null;for(int t=0;t<12;t+=2)uncued=obs(st,aam,null,List.of(side),t);
        check(uncued.captured()&&uncued.cue.shipOrZero()==5,"aircraft rack captures an uncued source 23 deg off boresight");
        st=new IrRackSeekerState();IrRackView cued=null;for(int t=0;t<40&&(cued==null||!cued.captured());t+=2)cued=obs(st,aam,at(23,1),List.of(side),t);
        check(cued.captured()&&cued.cue.shipOrZero()==5,"radar cue slews the seeker there; the IR seeker still makes the lock");
        IrRackSeekerState cueCold=new IrRackSeekerState();IrRackView cc=null;
        for(int t=0;t<40;t+=2)cc=obs(cueCold,aam,at(23,1),List.of(src(IrHeatSource.SHIP,"ship:6",at(23,500),aam.lockApparent*.2)),t);
        check(!cc.captured(),"a radar cue onto a cold target never becomes a lock");
        // 6 growl follows heat
        double weak=obs(new IrRackSeekerState(),aam,null,List.of(src(IrHeatSource.SHIP,"s",at(1,600),.2)),0).signal;
        double strong=obs(new IrRackSeekerState(),aam,null,List.of(src(IrHeatSource.SHIP,"s",at(1,600),.9)),0).signal;
        check(strong>weak&&weak>0,"signal (growl) rises with heat in view");
        // 7 stale session resets the seeker
        st=new IrRackSeekerState();obs(st,aam,null,List.of(mob),0);st.lastObsTick=0;IrRackJudge.resetIfStale(st,50,10);
        check(st.seeker.axis==null&&!st.seeker.locked&&st.goodObs==0,"gap in observations restarts the search");
        // 8 cue persistence
        CompoundTag t=new CompoundTag();v2.cue.save(t,"c_");IrCue back=IrCue.load(t,"c_");
        check(back!=null&&back.key().equals(v2.cue.key())&&back.kind==IrHeatSource.LIVING,"captured heat source survives NBT round trip");
        check(IrCue.load(new CompoundTag(),"c_")==null,"no cue stored -> null");
        // 9 dual-mode spec is longer-ranged and harder to decoy than the close AAM
        IrSeekerSpec dual=IrSeekerSpec.forMissile(com.yourname.radaraddon.guidance.aam.AamKind.AA_IR_RADAR,"antiairmissiletanshe",false);
        check(dual.range>aam.range&&dual.ccm>aam.ccm,"dual-mode seeker: longer range, better flare rejection");
        IrSeekerSpec second=IrSeekerSpec.forRack(16);
        check(aam!=second && aam.aircraftHullHeat && second.aircraftHullHeat,"two airborne tiers retain hull heat");
        check(aam.isAircraftRack() && second.isAircraftRack() && second.trackScaled(2.5).isAircraftRack(),"scaled rack retains nose search");
        check(IrSeekerLogic.weight(flare,aam)>1.5*IrSeekerLogic.weight(flare,second),"same flare affects first tier more");
        check(IrSeekerLogic.weight(jet,aam)==IrSeekerLogic.weight(jet,second),"real targets keep their weight");
        IrSeekerSpec third=IrSeekerSpec.forRack(88);
        check(third!=second && third!=aam && third.aircraftHullHeat && third.isAircraftRack(),"third tier is a separate aircraft rack");
        check(third.trackScaled(2.5).isAircraftRack() && third.trackScaled(2.5).aircraftHullHeat,"scaled T4 rack keeps nose search and hull heat");
        check(third.searchHalfDeg==55 && third.gateHalfDeg==2.2 && third.gimbalDeg==80 && third.trackRateDegPerTick==7.5
                && third.range==1600 && third.frontAspect==.42 && third.ccm==.82 && third.fuseRadius==5.5
                && third.lockApparent==.08 && third.memoryTicks==15,"all T4 parameters");
        for (var spec : List.of(aam, second, third)) {
            double fraction = spec==aam ? .80 : spec==second ? .52 : .18;
            check(Math.abs(IrSeekerLogic.weight(flare,spec)/flare.apparent-fraction)<1e-12,"decoy fraction "+fraction);
            check(IrSeekerLogic.weight(jet,spec)==jet.apparent,"real signal unchanged with ccm="+spec.ccm);
        }
        var tracked = new IrRackSeekerState();
        obs(tracked, third, null, List.of(jet), 0);
        check(IrSeekerLogic.step(tracked.seeker,third,Vec3.ZERO,at(0,1),List.of(),15,null).outcome==IrSeekerStep.MEMORY,"T4 memory lasts 15 ticks");
        check(IrSeekerLogic.step(tracked.seeker,third,Vec3.ZERO,at(0,1),List.of(),1,null).outcome==IrSeekerStep.LOST,"T4 memory expires on tick 16");
        System.out.println(fails==0?"ALL PASS "+passes:"FAILED "+fails);
        if(fails>0)System.exit(1);
    }
}
