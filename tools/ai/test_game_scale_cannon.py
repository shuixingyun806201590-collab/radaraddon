"""Compile the verbatim powered-velocity block from CannonMissileProjectile.

Entity/world lookup and Vec3 are boundary substitutes; the actual production constants,
motor/clamp statements and MissileFlightScale are compiled unchanged. This checks the
motor update only, not CBC muzzle ballistics, collision, guidance or Minecraft runtime.
"""
import argparse
import os
import shutil
from pathlib import Path
import re
import subprocess
import tempfile

SOURCE = r'''
package com.yourname.radaraddon.munitions.big_cannon;
import com.yourname.radaraddon.flight.MissileFlightScale;
import com.yourname.radaraddon.flight.MissileTuning;
public final class CannonMotorCheck {
    __CONSTANTS__
    static int checks;
    Vec3 result;
    record Vec3(double x,double y,double z) {
        double length(){return Math.sqrt(x*x+y*y+z*z);}
        Vec3 scale(double k){return new Vec3(x*k,y*k,z*k);}
        Vec3 normalize(){return scale(1/length());}
    }
    void setDeltaMovement(Vec3 v){result=v;}
    double advance(double speed,MissileFlightScale config) {return advance(speed,config,0);}
    double advance(double speed,MissileFlightScale config,double turn) {
        MissileTuning.current=config;
        Vec3 newDir=new Vec3(.6,0,.8);
        __BLOCK__
        return result.length();
    }
    static void check(boolean v,String s){if(!v)throw new AssertionError(s);checks++;}
    static void near(double a,double b,double tol,String s){check(Double.isFinite(a)&&Math.abs(a-b)<=tol,s+": "+a+" != "+b);}
    public static void main(String[] args){
        CannonMotorCheck m=new CannonMotorCheck();
        MissileFlightScale world=MissileFlightScale.WORLD_DEFAULT;
        double v=2;
        for(int t=0;t<400;t++){
            double next=m.advance(v,world);
            check(next>=v-1e-12&&next<=3.6+1e-12,"default motor stays at or below 3.6 bpt");
            check(next-v<=.045+1e-12,"default per-tick acceleration is finite and bounded");v=next;
        }
        near(v,3.6,1e-8,"default ceiling exactly 3.6 bpt");
        near(m.advance(20,world),3.6,1e-12,"muzzle inertia cannot bypass the ceiling");
        double full=m.advance(v,world,Math.toRadians(1.5));
        double half=m.advance(v,world,Math.toRadians(.75));
        check(full<half&&half<v&&full>0,"more turning bleeds more speed");
        near(v-full,4*(v-half),1e-10,"quadratic induced drag");
        for(double speedScale:new double[]{.1,.5,1,2.5,4,16})for(double acceleration:new double[]{.1,1,2,16}){
            MissileFlightScale saved=new MissileFlightScale(speedScale,acceleration);
            double cap=3.6*Math.min(1,speedScale);
            near(m.advance(cap+3,saved),cap,1e-10,"enforce the more restrictive speed cap");
            near(m.advance(cap-.001,saved),cap,1e-10,"motor does not overshoot saved cap");
            double start=cap*.1;
            double next=m.advance(start,saved);
            check(next>start&&next<=cap+1e-10,"explicit operator speed setting respected");
            near(next-start,Math.min(.045*Math.min(1,acceleration),cap-start),1e-10,"bounded acceleration");
        }
        near(m.advance(2,new MissileFlightScale(1,1)),2.045,1e-12,"neutral world tuning remains explicit 1/1");
        near(m.result.x/m.result.z,.75,1e-12,"motor block does not change chosen direction");
        System.out.println("PASS "+checks+" extracted production motor assertions; CBC runtime NOT_RUN");
    }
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
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--jdk',type=Path,help='JDK home; default JAVA_HOME, then javac on PATH')
    p.add_argument('--source-root',type=Path,default=Path(__file__).resolve().parents[2])
    args=p.parse_args()
    args.jdk=resolve_jdk(args.jdk,p)
    src=args.source_root/'src/main/java/com/yourname/radaraddon'
    text=(src/'munitions/big_cannon/CannonMissileProjectile.java').read_text(encoding='utf-8')
    constants=[]
    for key in ['THRUST_PER_TICK','MAX_SPEED','MAX_TURN_RATE_PER_TICK','MAX_TURN_RATE_RAD']:
        matches=re.findall(r'(?:private )?static final double '+key+r'\s*=\s*[^;]+;',text)
        if len(matches)!=1:raise RuntimeError('ambiguous motor constant: '+key)
        constants.append(matches[0])
    start=text.index('        var tuning = com.yourname.radaraddon.flight.MissileTuning.get(this);')
    end=text.index('        this.setDeltaMovement(newVel);',start)+len('        this.setDeltaMovement(newVel);')
    block=text[start:end]
    source=SOURCE.replace('__CONSTANTS__','\n'.join(constants)).replace('__BLOCK__',block)
    suffix='.exe' if (args.jdk/'bin/javac.exe').exists() else ''
    with tempfile.TemporaryDirectory(prefix='game-scale-cannon-') as d:
        folder=Path(d)
        harness=folder/'CannonMotorCheck.java';harness.write_text(source,encoding='utf-8')
        tuning=folder/'MissileTuning.java'
        tuning.write_text('package com.yourname.radaraddon.flight; public final class MissileTuning { public static MissileFlightScale current; public static MissileFlightScale get(Object entity){return current;} }',encoding='utf-8')
        subprocess.run([str(args.jdk/('bin/javac'+suffix)),'-encoding','UTF-8','-d',d,str(harness),str(tuning),str(src/'flight/MissileFlightScale.java'),str(src/'flight/FlightSample.java')],check=True)
        subprocess.run([str(args.jdk/('bin/java'+suffix)),'-cp',d,'com.yourname.radaraddon.munitions.big_cannon.CannonMotorCheck'],check=True)


if __name__=='__main__':main()
