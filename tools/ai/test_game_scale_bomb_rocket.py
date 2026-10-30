"""Run actual bomb/rocket math and rigid-body kernel at the 100 m/s game sound scale.

Only the unused legacy-AAM logging boundary and its AI multiplier are stubbed.
BombBallistics, S25OPhysics, MunitionProfile and FlightKernelWork are production sources.
This is an offline numerical check, not Minecraft/CBC/VS acceptance.
"""
import argparse
import os
import shutil
from pathlib import Path
import subprocess
import tempfile

HARNESS = r'''
package com.yourname.radaraddon.flight;
import com.yourname.radaraddon.munition.BombDrag;
import com.yourname.radaraddon.munition.BombBallistics;
import com.yourname.radaraddon.fleet.S25OPhysics;
public final class GameScaleBombRocketChecks {
    static int checks;
    static void check(boolean ok,String label) { if(!ok)throw new AssertionError(label);checks++; }
    static void near(double a,double b,double tol,String label) { check(Double.isFinite(a)&&Math.abs(a-b)<=tol,label+": "+a+" != "+b); }
    static double speed(double[] v) { return Math.sqrt(v[0]*v[0]+v[1]*v[1]+v[2]*v[2]); }
    static void bombs() {
        double[] targets={160,115,35};
        for(BombDrag drag:BombDrag.values()) {
            double[] v={0,0,0};
            for(int i=0;i<6000;i++)BombBallistics.step(v,63,drag.k0);
            near(-v[1]*20,targets[drag.ordinal()],.02,"point-mass terminal "+drag);
            double[] cur={105.0/20,0,0},want={0,0,5},out=new double[3];
            BombBallistics.steer(cur,want,63,drag.k0,out);
            near(speed(out),speed(cur),1e-10,"fin steering preserves energy "+drag);
            BombBallistics.step(out,63,drag.k0);
            check(out[1]<0,"unpowered bomb falls "+drag);
            double[] hit=BombBallistics.impact(0,563,0,105.0/20,0,0,63,drag.k0,4000);
            check(hit!=null&&hit[0]>0&&hit[2]>0&&hit[2]<4000,"105 m/s carrier bomb lands "+drag);
        }
        check(BombDrag.LOW.k0<BombDrag.NORMAL.k0&&BombDrag.NORMAL.k0<BombDrag.HIGH.k0,"drag classes ordered");
        MunitionProfile[] ps={MunitionProfile.prototypeBomb(),MunitionProfile.prototypeMediumBomb()};
        for(int j=0;j<ps.length;j++) {
            MunitionProfile p=ps[j];
            check(p.version==1&&p.id.equals(j==0?"radaraddon:prototype_bomb":"radaraddon:prototype_medium_bomb"),"profile identity retained");
            check(p.stageCount()==0&&p.initialFuelMassKg==0,"managed bomb remains unpowered");
            check(p.withFlightScale(2.5,2)==p,"missile world tuning does not amplify a bomb");
            MunitionState s=p.initialState();s.positionY=63;
            // Body +Z points down, so this probes zero-AoA terminal descent without cross-flow.
            s.quaternionX=Math.sqrt(.5);s.quaternionW=Math.sqrt(.5);
            EnvironmentSnapshot e=new EnvironmentSnapshot();
            FlightCommand c=new FlightCommand();FlightStepResult r=new FlightStepResult();FlightScratch w=new FlightScratch();
            for(int i=0;i<5000;i++) {
                FlightKernelWork.step(p,s,c,e,r,w);check(r.valid,"rigid integration remains finite");s.copyFrom(r.nextState);
            }
            near(-s.velocityY,115,.02,"rigid bomb terminal "+j);
            near(s.velocityX,0,1e-8,"no spontaneous sideways motion");
            near(s.velocityZ,0,1e-8,"no spontaneous horizontal motion");
        }
    }
    static void rocket() {
        near(S25OPhysics.MAX_SPEED*20,180,1e-9,"S25 game motor ceiling");
        double[] v={0,0,S25OPhysics.MUZZLE_SPEED};
        for(int age=0;age<S25OPhysics.BURN_TICKS;age++)v=S25OPhysics.step(v[0],v[1],v[2],age,false);
        double end=speed(v)*20;
        check(end>=160&&end<=181,"short burn reaches useful game speed: "+end);
        System.out.printf("S25 stationary-launch burnout: %.3f m/s%n",end);
        double[] after=S25OPhysics.step(v[0],v[1],v[2],S25OPhysics.BURN_TICKS,false);
        near(after[2],v[2]*S25OPhysics.DRAG,1e-12,"motor stops after configured burn");
        near(after[1],v[1]*S25OPhysics.DRAG-S25OPhysics.GRAVITY,1e-12,"ballistic coast retains gravity");
        double carrier=105.0/20+S25OPhysics.MUZZLE_SPEED;
        double[] launched=S25OPhysics.step(0,0,carrier,0,false);
        check(launched[2]>=carrier*S25OPhysics.DRAG,"105 m/s inherited platform is not clipped");
        double faster=12;
        double[] inherited=S25OPhysics.step(0,0,faster,0,false);
        near(inherited[2],faster*S25OPhysics.DRAG,1e-12,"above-ceiling inherited speed only loses passive drag");
        double[] wet=S25OPhysics.step(0,0,5,0,true);
        near(wet[2],5*.78,1e-12,"water shuts motor off");
        double[] diagonal=S25OPhysics.step(3,0,4,1,false);
        near(diagonal[0]/diagonal[2],.75,1e-12,"unguided thrust follows its own velocity");
        double[] invalid=S25OPhysics.step(Double.NaN,0,0,0,false);
        check(Double.isFinite(speed(invalid)),"invalid input bounded");
    }
    public static void main(String[] args) { bombs();rocket();System.out.println("PASS "+checks+" numerical assertions; offline production math only"); }
}
'''


def resolve_jdk(explicit, parser):
    """Prefer --jdk, then JAVA_HOME, then the JDK providing javac on PATH."""
    if explicit is not None:
        candidates = [explicit]
    else:
        candidates = [Path(os.environ["JAVA_HOME"])] if os.environ.get("JAVA_HOME") else []
        compiler = shutil.which("javac")
        if compiler:
            candidates.append(Path(compiler).resolve().parent.parent)
    for home in candidates:
        suffix = ".exe" if os.name == "nt" else ""
        if (home / ("bin/javac" + suffix)).is_file() and (home / ("bin/java" + suffix)).is_file():
            return home
    source = "--jdk" if explicit is not None else "JAVA_HOME/PATH"
    parser.error(f"No usable JDK found via {source}; supply --jdk <JDK home>, set JAVA_HOME, or put javac on PATH")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", type=Path, help="JDK home; default JAVA_HOME, then javac on PATH")
    parser.add_argument("--source-root", type=Path, default=Path(__file__).resolve().parents[2])
    args = parser.parse_args()
    args.jdk = resolve_jdk(args.jdk, parser)
    src = args.source_root / "src/main/java/com/yourname/radaraddon"
    names = ("FlightSample", "FlightWrite", "FlightKernelWork", "MunitionProfile", "MunitionState",
             "FlightCommand", "FlightGuidance", "ControlSurfaceProfile", "FlightMassCenters",
             "FlightAssemblyInput", "FlightAssemblyModule", "FlightAssemblyEngine", "EnvironmentSnapshot",
             "FlightStepResult", "FlightScratch")
    files = [src / "flight" / (n + ".java") for n in names]
    files += [src / "munition/BombDrag.java", src / "munition/BombBallistics.java", src / "fleet/S25OPhysics.java"]
    suffix = ".exe" if (args.jdk / "bin/javac.exe").exists() else ""
    with tempfile.TemporaryDirectory(prefix="game-scale-bombs-") as folder:
        temp = Path(folder)
        harness = temp / "GameScaleBombRocketChecks.java"
        harness.write_text(HARNESS, encoding="utf-8")
        logger = temp / "FoxGuideLog.java"
        logger.write_text('package com.yourname.radaraddon.deadlystrike; public final class FoxGuideLog { public static void emit(String a,String b,String c,String d) {} }', encoding="utf-8")
        legacy = temp / "SeekerGLimit.java"
        legacy.write_text('package com.yourname.radaraddon.guidance; public final class SeekerGLimit { public static final double AI_G_MUL=1; }', encoding="utf-8")
        subprocess.run([str(args.jdk / ("bin/javac"+suffix)), "-encoding", "UTF-8", "-d", folder,
                        *map(str, files), str(harness), str(logger), str(legacy)], check=True)
        subprocess.run([str(args.jdk / ("bin/java"+suffix)), "-cp", folder,
                        "com.yourname.radaraddon.flight.GameScaleBombRocketChecks"], check=True)


if __name__ == "__main__":
    main()
