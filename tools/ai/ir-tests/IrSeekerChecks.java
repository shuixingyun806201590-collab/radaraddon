import com.yourname.radaraddon.guidance.ir.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Runs the real IrSeekerLogic / IrSignature against a Vec3 stub (no Minecraft needed). */
public class IrSeekerChecks {
    static int fails=0,passes=0;
    static void check(boolean ok,String what){if(ok){passes++;System.out.println("PASS "+what);}else{fails++;System.out.println("FAIL "+what);}}
    static Vec3 at(double deg,double dist){double r=Math.toRadians(deg);return new Vec3(Math.sin(r)*dist,0,Math.cos(r)*dist);}
    static IrHeatSource src(int kind,String key,Vec3 p,double app){return new IrHeatSource(kind,key,p,Vec3.ZERO,app);}
    static IrSeekerState lockedOn(Vec3 dir){IrSeekerState s=new IrSeekerState();s.axis=dir.normalize();s.locked=true;return s;}
    public static void main(String[] a){
        Vec3 o=Vec3.ZERO,nose=new Vec3(0,0,1);IrSeekerSpec aam=IrSeekerSpec.AAM;
        // 1 aspect
        check(Math.abs(IrSignature.aspect(new Vec3(0,0,1),new Vec3(0,0,1),.25)-1)<1e-9,"tail view of the nozzle = full heat");
        check(Math.abs(IrSignature.aspect(new Vec3(0,0,1),new Vec3(0,0,-1),.25)-.25)<1e-9&&Math.abs(IrSignature.aspect(new Vec3(0,0,1),new Vec3(0,0,-1),.06)-.06)<1e-9,"head-on: all-aspect 0.25, rear-aspect 0.06");
        double tail=IrSignature.ship(IrSignature.JET,new Vec3(0,0,60),new Vec3(0,0,1),.25),head=IrSignature.ship(IrSignature.JET,new Vec3(0,0,-60),new Vec3(0,0,1),.25);
        check(tail>2.5*head,"same jet reads much hotter from behind than head-on");
        // 2 gimbal limit
        IrSeekerState s=lockedOn(at(30,500));int out=-1;
        for(int i=0;i<8&&out!=IrSeekerStep.LOST;i++)out=IrSeekerLogic.step(s,aam,o,nose,List.of(src(IrHeatSource.SHIP,"t",at(50,500),1.0)),2).outcome;
        check(out==IrSeekerStep.LOST&&!s.locked,"target beyond the 40 deg gimbal is lost after memory");
        // 3 track rate
        s=lockedOn(nose);out=-1;int tracked=0;
        for(int i=1;i<=10&&out!=IrSeekerStep.LOST;i++){out=IrSeekerLogic.step(s,aam,o,nose,List.of(src(IrHeatSource.SHIP,"t",at(5*i,500),1.0)),2).outcome;if(out==IrSeekerStep.TRACK)tracked++;}
        check(out==IrSeekerStep.LOST,"line of sight swinging 2.5 deg/tick outruns a 1.5 deg/tick seeker");
        s=lockedOn(nose);boolean held=true;
        for(int i=1;i<=10;i++){IrSeekerStep st=IrSeekerLogic.step(s,aam,o,nose,List.of(src(IrHeatSource.SHIP,"t",at(2*i,500),1.0)),2);held&=st.outcome==IrSeekerStep.TRACK;}
        check(held,"1 deg/tick swing stays tracked");
        // 4 flare seduction vs IRCCM
        IrSeekerStep last=null;s=lockedOn(nose);
        for(int i=0;i<12;i++){List<IrHeatSource> c=new ArrayList<>();c.add(src(IrHeatSource.SHIP,"t",at(0,500),1.0));Vec3 fp=at(.8,480).add(new Vec3(0,-i*14,0));c.add(src(IrHeatSource.FLARE,"f",fp,6.0));last=IrSeekerLogic.step(s,aam,o,nose,c,2);}
        check(last.primary!=null&&last.primary.kind==IrHeatSource.FLARE,"a hotter flare inside the gate drags the seeker off the jet");
        IrSeekerSpec ccm=new IrSeekerSpec(aam.searchHalfDeg,aam.gateHalfDeg,aam.gimbalDeg,aam.trackRateDegPerTick,aam.range,aam.frontAspect,.95,aam.fuseRadius,aam.lockApparent,aam.memoryTicks);
        s=lockedOn(nose);
        for(int i=0;i<12;i++){List<IrHeatSource> c=new ArrayList<>();c.add(src(IrHeatSource.SHIP,"t",at(0,500),1.0));Vec3 fp=at(.8,480).add(new Vec3(0,-i*14,0));c.add(src(IrHeatSource.FLARE,"f",fp,6.0));last=IrSeekerLogic.step(s,ccm,o,nose,c,2);}
        check(last.primary!=null&&last.primary.kind==IrHeatSource.SHIP,"strong flare rejection keeps the jet");
        // 5 sun
        s=new IrSeekerState();IrSeekerStep sun=IrSeekerLogic.step(s,aam,o,nose,List.of(src(IrHeatSource.SHIP,"t",at(3,500),1.0),src(IrHeatSource.SUN,"sun",at(2,1000),IrSignature.SUN_APPARENT)),2);
        check(s.locked&&"t".equals(s.key)&&sun.primary.kind==IrHeatSource.SHIP,"sun does not bypass the sustained interference gate during search");
        // 6 cold target / living heat
        s=new IrSeekerState();IrSeekerStep cold=IrSeekerLogic.step(s,aam,o,nose,List.of(src(IrHeatSource.SHIP,"t",at(1,500),aam.lockApparent*.5)),2);
        check(cold.outcome==IrSeekerStep.SEARCH&&!s.locked,"too-cold target is not locked");
        double walk=IrSignature.living(true,false,false,.6),fly=IrSignature.living(true,true,false,.6),burn=IrSignature.living(false,false,true,1.0);
        check(walk>0&&fly>walk&&burn>fly*5,"players, flying players and burning mobs all have heat (ordered)");
        check(IrSignature.apparent(IrSignature.living(true,true,false,.6),100)>=IrSeekerSpec.MANPADS.lockApparent,"MANPADS can lock an elytra player at 100 blocks");
        check(IrSignature.flare(0)>0&&IrSignature.flare(2)==IrSignature.FLARE_PEAK&&IrSignature.flare(IrSignature.FLARE_BURN)==0,"flare ramps up then burns out");
        // 7 memory then reacquire whatever is hot
        s=lockedOn(nose);IrSeekerStep m1=IrSeekerLogic.step(s,aam,o,nose,List.of(),2);
        check(m1.outcome==IrSeekerStep.MEMORY&&s.locked,"brief loss coasts on memory");
        for(int i=0;i<6;i++)IrSeekerLogic.step(s,aam,o,nose,List.of(),2);
        IrSeekerStep re=IrSeekerLogic.step(s,aam,o,nose,List.of(src(IrHeatSource.LIVING,"friend",at(4,120),1.0)),2);
        check(re.outcome==IrSeekerStep.TRACK&&"friend".equals(s.key),"after losing lock the seeker grabs any hot source in view (even a friend)");
        System.out.println(fails==0?"ALL PASS "+passes:"FAILED "+fails);
        if(fails>0)System.exit(1);
    }
}
