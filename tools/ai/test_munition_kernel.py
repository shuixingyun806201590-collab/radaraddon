"""Deterministic pure-Java checks for the versioned flight kernel, with temporary-only class output.

Run: python tools/ai/test_munition_kernel.py [--jdk <JDK directory>]
These tests validate formulas and the real facade; they do not claim in-game compatibility or TPS.
"""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile


SOURCE = r'''package com.yourname.radaraddon.flight;
import java.lang.management.ManagementFactory;
public final class MunitionKernelChecks {
    static int checks;
    static void require(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }
    static void near(double actual, double expected, double tolerance, String label) {
        require(Double.isFinite(actual) && Math.abs(actual-expected)<=tolerance,
                label+" actual="+actual+" expected="+expected);
    }
    static MunitionProfile inert(String name, double controlForce) {
        return new MunitionProfile(name,1,200,2,0, 1,1,1, 0,0,0,
                .03,0,0,0,0,0,0,0,controlForce,0,1,
                new double[0],new double[0],new double[0]);
    }
    static MunitionProfile motor(double fuel, double[] times, double[] thrust, double[] flow) {
        return new MunitionProfile("test:motor",1,200,2,fuel, 1,1,1, .2,.2,.2,
                0,0,0,0,0,0,0,0,0,0,1,times,thrust,flow);
    }
    static EnvironmentSnapshot vacuum() {
        EnvironmentSnapshot e=new EnvironmentSnapshot();e.densityKgPerBlock3=0;e.gravityY=0;return e;
    }
    static void advance(MunitionProfile p, MunitionState s, FlightCommand c, EnvironmentSnapshot e,
                        FlightStepResult r, FlightScratch w) {
        FlightKernel.step(p,s,c,e,r,w);
        require(r.valid,"step valid status="+r.statusCode);
        s.copyFrom(r.nextState);
    }
    static double norm(MunitionState s) {
        return Math.sqrt(s.quaternionX*s.quaternionX+s.quaternionY*s.quaternionY
                +s.quaternionZ*s.quaternionZ+s.quaternionW*s.quaternionW);
    }
    static double mechanicalEnergy(MunitionProfile p,MunitionState s) {
        return .5*s.massKg*(s.velocityX*s.velocityX+s.velocityY*s.velocityY+s.velocityZ*s.velocityZ)
             +.5*(p.dryInertiaX*s.angularVelocityX*s.angularVelocityX
                  +p.dryInertiaY*s.angularVelocityY*s.angularVelocityY
                  +p.dryInertiaZ*s.angularVelocityZ*s.angularVelocityZ);
    }
    static void same(MunitionState a,MunitionState b,String label) {
        require(Double.doubleToLongBits(a.positionX)==Double.doubleToLongBits(b.positionX)
          &&Double.doubleToLongBits(a.positionY)==Double.doubleToLongBits(b.positionY)
          &&Double.doubleToLongBits(a.positionZ)==Double.doubleToLongBits(b.positionZ)
          &&Double.doubleToLongBits(a.velocityX)==Double.doubleToLongBits(b.velocityX)
          &&Double.doubleToLongBits(a.velocityY)==Double.doubleToLongBits(b.velocityY)
          &&Double.doubleToLongBits(a.velocityZ)==Double.doubleToLongBits(b.velocityZ)
          &&Double.doubleToLongBits(a.quaternionX)==Double.doubleToLongBits(b.quaternionX)
          &&Double.doubleToLongBits(a.quaternionY)==Double.doubleToLongBits(b.quaternionY)
          &&Double.doubleToLongBits(a.quaternionZ)==Double.doubleToLongBits(b.quaternionZ)
          &&Double.doubleToLongBits(a.quaternionW)==Double.doubleToLongBits(b.quaternionW)
          &&Double.doubleToLongBits(a.angularVelocityX)==Double.doubleToLongBits(b.angularVelocityX)
          &&Double.doubleToLongBits(a.angularVelocityY)==Double.doubleToLongBits(b.angularVelocityY)
          &&Double.doubleToLongBits(a.angularVelocityZ)==Double.doubleToLongBits(b.angularVelocityZ)
          &&Double.doubleToLongBits(a.elapsedSeconds)==Double.doubleToLongBits(b.elapsedSeconds)
          &&Double.doubleToLongBits(a.engineElapsedSeconds)==Double.doubleToLongBits(b.engineElapsedSeconds)
          &&Double.doubleToLongBits(a.fuelMassKg)==Double.doubleToLongBits(b.fuelMassKg)
          &&Double.doubleToLongBits(a.massKg)==Double.doubleToLongBits(b.massKg)
          &&a.enginePhase==b.enginePhase,label);
    }
    static void gravityAndSweep() {
        MunitionProfile p=inert("test:inert",0);MunitionState s=p.initialState();
        FlightCommand c=new FlightCommand();EnvironmentSnapshot e=vacuum();e.gravityY=-10;
        FlightStepResult r=new FlightStepResult();FlightScratch w=new FlightScratch();
        FlightKernel.step(p,s,c,e,r,w);
        require(r.valid,"gravity valid");near(s.positionY,0,0,"input unchanged");
        for(int j=0;j<5;j++)near(r.pathY[j],-5*Math.pow(j*.0125,2),1e-14,"swept point "+j);
        near(r.nextState.velocityY,-.5,1e-14,"gravity applied once");
        near(r.nextState.positionY,-.0125,1e-14,"gravity position");
        for(int j=0;j<20;j++)advance(p,s,c,e,r,w);
        near(s.velocityY,-10,1e-12,"one second gravity");near(s.positionY,-5,1e-12,"one second fall");
        MunitionState alias=p.initialState();r.nextState.copyFrom(alias);
        FlightKernel.step(p,r.nextState,c,e,r,w);require(r.valid,"state output alias allowed");
        near(r.nextState.elapsedSeconds,.05,1e-14,"alias clock");
    }
    static void rotationAndPassiveEnergy() {
        MunitionProfile p=inert("test:spin",0);MunitionState s=p.initialState();s.angularVelocityY=2;
        FlightCommand c=new FlightCommand();EnvironmentSnapshot e=vacuum();
        FlightStepResult r=new FlightStepResult();FlightScratch w=new FlightScratch();
        for(int j=0;j<20;j++)advance(p,s,c,e,r,w);
        near(s.quaternionY,Math.sin(1),1e-8,"body angular velocity quaternion");
        near(s.quaternionW,Math.cos(1),1e-8,"body angular velocity quaternion w");
        near(norm(s),1,1e-14,"unit quaternion");
        p=MunitionProfile.prototypeBomb();s=p.initialState();s.velocityX=18;s.velocityY=3;s.velocityZ=45;
        s.angularVelocityX=.3;s.angularVelocityY=-.4;s.angularVelocityZ=1;
        e=new EnvironmentSnapshot();e.gravityY=0;
        double energy=mechanicalEnergy(p,s);
        for(int j=0;j<1000;j++){
            advance(p,s,c,e,r,w);double next=mechanicalEnergy(p,s);
            require(next<=energy+1e-7,"passive aerodynamic energy at "+j);energy=next;
            near(norm(s),1,2e-14,"long-running quaternion norm");
        }
        // Ideal normal control force does no work in still air; no speed clamp hides integration errors.
        p=inert("test:normal-force",40);s=p.initialState();s.velocityZ=25;c.bodyForceX=40;
        double initial=mechanicalEnergy(p,s);
        for(int j=0;j<200;j++)advance(p,s,c,e,r,w);
        near(mechanicalEnergy(p,s),initial,2e-5,"normal force does not add speed");
    }
    static void engineAndReload() {
        double[] times={1};double[] thrust={30};double[] flow={1};
        MunitionProfile p=motor(1,times,thrust,flow);times[0]=20;thrust[0]=500;flow[0]=9;
        near(p.stageDurationSeconds(0),1,0,"profile copies stage arrays");
        MunitionState s=p.initialState();FlightCommand c=new FlightCommand();EnvironmentSnapshot e=vacuum();
        FlightStepResult r=new FlightStepResult();FlightScratch w=new FlightScratch();
        c.ignitionRequested=false;
        for(int j=0;j<10;j++)advance(p,s,c,e,r,w);
        near(s.fuelMassKg,1,0,"delayed ignition keeps fuel");near(s.engineElapsedSeconds,0,0,"engine clock waits ignition");
        c.ignitionRequested=true;
        for(int j=0;j<20;j++)advance(p,s,c,e,r,w);
        near(s.fuelMassKg,0,2e-14,"fuel exhaustion exact");near(s.massKg,2,2e-14,"dry mass reached");
        near(s.velocityZ,30*Math.log(1.5),2e-8,"variable mass rocket analytic result");
        require(s.enginePhase==MunitionState.ENGINE_COAST,"coast after motor");
        double burnout=s.velocityZ;advance(p,s,c,e,r,w);near(s.velocityZ,burnout,1e-14,"no extra thrust after burnout");
        p=motor(1,new double[]{.307,.193},new double[]{80,30},new double[]{.7,1.3});s=p.initialState();
        for(int j=0;j<7;j++)advance(p,s,c,e,r,w);
        MunitionState restored=new MunitionState();restored.copyFrom(s);
        FlightStepResult rr=new FlightStepResult();FlightScratch ww=new FlightScratch();
        for(int j=0;j<40;j++){
            advance(p,s,c,e,r,w);advance(p,restored,c,e,rr,ww);same(s,restored,"restored flight continues bit-for-bit");
        }
        near(s.fuelMassKg,1-.307*.7-.193*1.3,3e-14,"non-grid stage transition fuel");
        require(s.enginePhase==MunitionState.ENGINE_COAST,"unused fuel remains inert after schedule");
        p=MunitionProfile.prototypeRocket();s=p.initialState();s.enginePhase=MunitionState.ENGINE_COAST;
        double f=s.fuelMassKg;advance(p,s,c,e,r,w);near(s.fuelMassKg,f,0,"coast state never reignites");
        require(s.enginePhase==MunitionState.ENGINE_COAST,"coast phase monotonic");
    }
    static MunitionState seedState(MunitionProfile p,int id){
        MunitionState s=p.initialState();s.positionX=id;s.positionY=200+id*.1;s.velocityZ=20+id*.01;return s;
    }
    static void population(int count) {
        MunitionProfile p=MunitionProfile.prototypeRocket();FlightCommand c=new FlightCommand();
        MunitionState reference=seedState(p,123);FlightStepResult rr=new FlightStepResult();FlightScratch rw=new FlightScratch();
        MunitionState[] states=new MunitionState[count];FlightStepResult[] results=new FlightStepResult[count];
        FlightScratch[] scratch=new FlightScratch[count];EnvironmentSnapshot e=new EnvironmentSnapshot();e.gustAmplitude=2;
        for(int i=0;i<count;i++){states[i]=seedState(p,i);results[i]=new FlightStepResult();scratch[i]=new FlightScratch();}
        for(int tick=0;tick<100;tick++){
            FlightKernel.sampleEnvironment(9182,tick,reference.positionY,e);advance(p,reference,c,e,rr,rw);
            // Reverse iteration on alternate ticks catches population/order-dependent shared scratch or RNG.
            for(int j=0;j<count;j++){
                int i=(tick&1)==0?j:count-1-j;
                FlightKernel.sampleEnvironment(9182,tick,states[i].positionY,e);
                advance(p,states[i],c,e,results[i],scratch[i]);
            }
            same(reference,states[123],"population "+count+" tick "+tick);
        }
    }
    static void atmosphereAndFailures() {
        EnvironmentSnapshot e=new EnvironmentSnapshot();FlightKernel.sampleEnvironment(44,15,63,e);
        near(e.windX,0,0,"wind opt-in default");near(e.densityKgPerBlock3,1.225,1e-14,"sea level atmosphere");
        e.gustAmplitude=3;FlightKernel.sampleEnvironment(44,15,300,e);
        double x=e.windX,y=e.windY,z=e.windZ;FlightKernel.sampleEnvironment(44,15,300,e);
        near(e.windX,x,0,"wind deterministic x");near(e.windY,y,0,"wind deterministic y");near(e.windZ,z,0,"wind deterministic z");
        MunitionProfile p=inert("test:invalid",0);MunitionState s=p.initialState();
        FlightCommand c=new FlightCommand();FlightStepResult r=new FlightStepResult();FlightScratch w=new FlightScratch();
        s.velocityX=Double.NaN;FlightKernel.step(p,s,c,e,r,w);
        require(!r.valid&&r.statusCode==FlightStepResult.INVALID_INPUT,"reject nonfinite input");
        s=p.initialState();s.quaternionW=0;FlightKernel.step(p,s,c,e,r,w);require(!r.valid,"reject zero quaternion");
        s=p.initialState();s.massKg=0;FlightKernel.step(p,s,c,e,r,w);require(!r.valid,"reject zero mass");
        s=p.initialState();e.densityKgPerBlock3=-1;FlightKernel.step(p,s,c,e,r,w);require(!r.valid,"reject negative density");
        e=vacuum();s=p.initialState();c.bodyForceX=Double.POSITIVE_INFINITY;
        FlightKernel.step(p,s,c,e,r,w);require(!r.valid,"reject nonfinite command");
        s=p.initialState();s.quaternionY=1;s.quaternionW=0;c=new FlightCommand();
        FlightKernel.step(p,s,c,e,r,w);require(r.valid,"exact reverse orientation at zero speed is finite");
    }
    static void steadyStateAllocation() {
        if(!(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean)
                ||!bean.isThreadAllocatedMemorySupported())return;
        bean.setThreadAllocatedMemoryEnabled(true);
        MunitionProfile p=MunitionProfile.prototypeRocket();MunitionState s=p.initialState();s.velocityZ=20;
        FlightCommand c=new FlightCommand();EnvironmentSnapshot e=new EnvironmentSnapshot();
        FlightStepResult r=new FlightStepResult();FlightScratch w=new FlightScratch();
        for(int i=0;i<30000;i++)FlightKernel.step(p,s,c,e,r,w);
        long id=Thread.currentThread().getId();long before=bean.getThreadAllocatedBytes(id);
        for(int i=0;i<10000;i++)FlightKernel.step(p,s,c,e,r,w);
        long bytes=bean.getThreadAllocatedBytes(id)-before;
        require(r.valid,"allocation probe valid");require(bytes<=4096,"no hot-loop allocation: "+bytes);
        System.out.println("Steady-state allocated bytes / 10000 steps: "+bytes);
    }
    public static void main(String[] args) {
        gravityAndSweep();rotationAndPassiveEnergy();engineAndReload();atmosphereAndFailures();
        population(200);population(500);steadyStateAllocation();
        System.out.println("PASS: "+checks+" checks; pure kernel/facade only, no in-game TPS claim.");
    }
}
'''


def kernel_boundaries(folder):
    # The kernel's diagnostic sink and AI tuning owner are external boundaries.
    # Keep the production kernel/facade and all numerical assertions unchanged.
    boundaries = {
        "FoxGuideLog.java": "package com.yourname.radaraddon.deadlystrike; public final class FoxGuideLog {public static void emit(String h,String l,String m,String d){}}",
        "SeekerGLimit.java": "package com.yourname.radaraddon.guidance; public final class SeekerGLimit {public static final double AI_G_MUL=.92;}",
    }
    for name, text in boundaries.items():
        path = Path(folder) / name
        path.write_text(text, encoding="utf-8")
        yield path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", help="JDK 17+ directory containing bin/javac and bin/java")
    args = parser.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        parser.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))
    source = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
    names = ("FlightSample", "FlightWrite", "FlightKernelWork", "FlightKernel", "FlightSeal", "MunitionProfile",
             "MunitionState", "FlightCommand", "FlightGuidance", "ControlSurfaceProfile", "FlightMassCenters", "FlightAssemblyInput", "FlightAssemblyModule", "FlightAssemblyEngine", "EnvironmentSnapshot", "FlightStepResult", "FlightScratch")
    files = [source / "flight" / (name + ".java") for name in names]
    files.append(source / "seal/SealLoad.java")
    with tempfile.TemporaryDirectory(prefix="radar-munition-kernel-") as folder:
        harness = Path(folder) / "MunitionKernelChecks.java"
        harness.write_text(SOURCE, encoding="utf-8")
        files.extend(kernel_boundaries(folder))
        subprocess.run([javac, "-encoding", "UTF-8", "-d", folder, *map(str, files), str(harness)], check=True)
        subprocess.run([java, "-cp", folder, "com.yourname.radaraddon.flight.MunitionKernelChecks"], check=True)


if __name__ == "__main__":
    main()
