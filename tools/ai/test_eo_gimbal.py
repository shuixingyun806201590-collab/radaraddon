"""Pod gimbal and picture rules: over-the-top gimbal solve (no 180-degree yaw flip through the nadir) and the
picture roll that keeps "up" continuous through the zenith/nadir. The roll is checked against Minecraft's view
order Rz(roll)*Rx(pitch)*Ry(yaw+180) with right-handed rotations. Compiles the production pure classes only."""
from pathlib import Path
import os, shutil, subprocess, tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
JDK = Path('C:/Program Files/BellSoft/LibericaJDK-17/bin')

def tool(name):
    env = os.environ.get('RADAR_JAVAC')
    if env and name == 'javac':
        return env
    if env and name == 'java':
        p = Path(env)
        return str(p.with_name('java.exe' if p.suffix.lower() == '.exe' else 'java'))
    for exe in (JDK / (name + '.exe'), Path(os.environ.get('JAVA_HOME', '')) / 'bin' / name):
        if exe.is_file():
            return str(exe)
    return shutil.which(name) or name

HARNESS = r'''
import com.yourname.radaraddon.eo.EoGimbalMath;
import com.yourname.radaraddon.client.eo.EoViewRoll;
public class GimbalTest {
 static int n;static void check(boolean v,String m){n++;if(!v)throw new AssertionError(m);}
 static void near(double a,double b,double e,String m){check(Math.abs(a-b)<=e,m+": "+a+" vs "+b);}
 static double[] mc(double yaw,double pitch){double y=Math.toRadians(yaw),p=Math.toRadians(pitch);
  return new double[]{-Math.sin(y)*Math.cos(p),-Math.sin(p),Math.cos(y)*Math.cos(p)};}
 static double[] ang(double[] d){return new double[]{Math.toDegrees(Math.atan2(-d[0],d[2])),Math.toDegrees(Math.asin(Math.max(-1,Math.min(1,-d[1]))))};}
 static double dot(double[] a,double[] b){return a[0]*b[0]+a[1]*b[1]+a[2]*b[2];}
 static double[] rx(double a,double[] v){double c=Math.cos(a),s=Math.sin(a);return new double[]{v[0],c*v[1]-s*v[2],s*v[1]+c*v[2]};}
 static double[] ry(double a,double[] v){double c=Math.cos(a),s=Math.sin(a);return new double[]{c*v[0]+s*v[2],v[1],-s*v[0]+c*v[2]};}
 static double[] rz(double a,double[] v){double c=Math.cos(a),s=Math.sin(a);return new double[]{c*v[0]-s*v[1],s*v[0]+c*v[1],v[2]};}
 /** Minecraft 1.20.1 GameRenderer + Forge roll: ZP(roll), XP(pitch), YP(yaw+180). */
 static double[] view(double yaw,double pitch,double roll,double[] w){
  return rz(Math.toRadians(roll),rx(Math.toRadians(pitch),ry(Math.toRadians(yaw+180),w)));}
 public static void main(String[] a){
  // ---- gimbal ----
  java.util.Random r=new java.util.Random(7);
  for(int i=0;i<300;i++){double y=-150+r.nextDouble()*300,p=-10+r.nextDouble()*98;double[] d=EoGimbalMath.direction(y,p);
   double[] s=EoGimbalMath.solve(d[0],d[1],d[2],y+r.nextGaussian()*3,p+r.nextGaussian()*3,155,-12,150);
   check(s[2]==0,"reachable pose not limited");check(dot(EoGimbalMath.direction(s[0],s[1]),d)>1-1e-9,"solve points along the direction "+i);}
  double[] fwd=EoGimbalMath.solve(0,-Math.sin(Math.toRadians(35)),Math.cos(Math.toRadians(35)),0,35,155,-12,150);
  near(fwd[0],0,1e-9,"ahead stays yaw 0");near(fwd[1],35,1e-9,"ahead stays pitch 35");
  // Fly over a held point: the sight sweeps from 30 degrees ahead of the nadir to 30 behind it, 0.2 degree per frame.
  double cy=0,cp=60,maxStep=0;
  for(int k=0;k<=300;k++){double t=60+k*.2;double q=Math.toRadians(t);double[] d={0,-Math.sin(q),Math.cos(q)};
   double[] s=EoGimbalMath.solve(d[0],d[1],d[2],cy,cp,155,-12,150);check(s[2]==0,"overflight reachable at "+t);
   maxStep=Math.max(maxStep,Math.hypot(EoGimbalMath.wrap(s[0]-cy),s[1]-cp));cy=s[0];cp=s[1];}
  near(cy,0,1e-6,"yaw never flips through the nadir");near(cp,120,1e-6,"over the top to 120");check(maxStep<.25,"smooth sweep "+maxStep);
  // The same with a 89.5 limit (old pod): the yaw has to swing about 180 degrees at the pole.
  cy=0;cp=60;double oldMax=0;
  for(int k=0;k<=300;k++){double t=60+k*.2;double q=Math.toRadians(t);double[] d={0,-Math.sin(q),Math.cos(q)};
   double[] s=EoGimbalMath.solve(d[0],d[1],d[2],cy,cp,180,-12,89.5);oldMax=Math.max(oldMax,Math.abs(EoGimbalMath.wrap(s[0]-cy)));cy=s[0];cp=s[1];}
  check(oldMax>170,"without over-the-top the yaw flips ("+oldMax+")");
  double[] pole=EoGimbalMath.solve(0,-1,0,42,80,155,-12,150);near(pole[0],42,1e-9,"straight down keeps the current yaw");near(pole[1],90,1e-9,"straight down is pitch 90");
  double[] up=EoGimbalMath.direction(180,-60);double[] lim=EoGimbalMath.solve(up[0],up[1],up[2],0,0,155,-12,150);
  check(lim[2]==1&&Math.abs(lim[0])<=155&&lim[1]>=-12&&lim[1]<=150,"unreachable sky behind is limited inside the box");
  double[] rack=EoGimbalMath.direction(30,20);double[] rs=EoGimbalMath.solve(rack[0],rack[1],rack[2],0,0,60,-60,60);
  near(rs[0],30,1e-9,"rack yaw");near(rs[1],20,1e-9,"rack pitch");
  // ---- picture roll ----
  EoViewRoll v=new EoViewRoll();
  for(int i=0;i<200;i++){double y=-180+r.nextDouble()*360,p=-89+r.nextDouble()*178;double[] f=mc(y,p);
   double roll=v.update(f[0],f[1],f[2],y,p,1/60.0);double[] u=v.up();
   double[] vf=view(y,p,roll,f),vu=view(y,p,roll,u);
   near(vf[2],-1,1e-9,"forward is into the screen "+i);near(vu[1],1,1e-9,"picture up is screen up "+i);}
  for(int i=0;i<40;i++){double y=-180+r.nextDouble()*360,p=-90+r.nextDouble();double[] f=mc(y,p);
   double roll=v.update(f[0],f[1],f[2],y,p,1/60.0);double[] u=v.up();
   double[] vf=view(y,p,roll,f),vu=view(y,p,roll,u);
   near(vf[2],-1,1e-9,"zenith-side forward "+i);near(vu[1],1,1e-9,"zenith-side picture up "+i);}
  v.reset();double[] f0=mc(10,40);near(v.update(f0[0],f0[1],f0[2],10,40,1/60.0),0,1e-12,"level picture away from the pole");
  // Fly over: from 60 down ahead (yaw 0) through the nadir to 60 down behind (yaw 180), 0.1 degree per frame.
  v.reset();double[] prevUp=null;double maxTurn=0,anyTurn=0,naiveTurn=0,pastRoll=0;double[] prevNaive=null;
  for(int k=0;k<=600;k++){double t=60+k*.1;double q=Math.toRadians(t);double[] f={0,-Math.sin(q),Math.cos(q)};double[] an=ang(f);
   v.update(f[0],f[1],f[2],an[0],an[1],1/60.0);double[] u=v.up();double[] lu=EoViewRoll.levelUp(an[0],an[1]);
   if(prevUp!=null){double turn=Math.toDegrees(Math.acos(Math.min(1,dot(u,prevUp))));
    if(Math.abs(an[1])>=EoViewRoll.HOLD_PITCH)maxTurn=Math.max(maxTurn,turn);anyTurn=Math.max(anyTurn,turn);
    naiveTurn=Math.max(naiveTurn,Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,dot(lu,prevNaive))))));}
   prevUp=u;prevNaive=lu;if(k==350)pastRoll=v.roll();}
  check(naiveTurn>170,"a yaw/pitch camera spins the picture at the nadir ("+naiveTurn+")");
  check(maxTurn<.2,"near the nadir the picture up only follows the sight ("+maxTurn+")");
  v.reset();double zenithTurn=0;double[] prevZenith=null;
  for(int k=0;k<=600;k++){double t=-60-k*.1;double q=Math.toRadians(t);double[] f={0,-Math.sin(q),Math.cos(q)};double[] an=ang(f);
   v.update(f[0],f[1],f[2],an[0],an[1],1/60.0);double[] u=v.up();
   if(prevZenith!=null&&Math.abs(an[1])>=EoViewRoll.HOLD_PITCH)zenithTurn=Math.max(zenithTurn,Math.toDegrees(Math.acos(Math.min(1,dot(u,prevZenith)))));
   prevZenith=u;}
  check(zenithTurn<.2,"over the zenith the picture up only follows the sight ("+zenithTurn+")");
  check(anyTurn<=EoViewRoll.EASE_DEG_PER_SECOND/60+.2,"elsewhere it turns no faster than the ease ("+anyTurn+")");
  near(Math.abs(pastRoll),180,1,"5 degrees past the nadir the picture is still the same way up");
  near(v.roll(),0,1e-9,"by 60 degrees behind it has eased level again");
  // Away from the pole the picture rights itself, no faster than the ease rate.
  double[] g=mc(180,50);double prevRoll=v.roll(),fastest=0;
  for(int i=0;i<180;i++){double roll=v.update(g[0],g[1],g[2],180,50,1/60.0);fastest=Math.max(fastest,Math.abs(roll-prevRoll)*60);prevRoll=roll;}
  near(v.roll(),0,1e-9,"level again at 50 degrees");check(fastest<=EoViewRoll.EASE_DEG_PER_SECOND+1e-6,"eases, does not snap ("+fastest+")");
  // Mouse along the picture's axes at the nadir.
  v.reset();double[] down=mc(0,90);v.update(down[0],down[1],down[2],0,90,1/60.0);
  double[] r0=v.right(down[0],down[1],down[2]),u0=v.up();
  double[] s1=v.slew(down[0],down[1],down[2],1,0);check(dot(new double[]{s1[0]-down[0],s1[1]-down[1],s1[2]-down[2]},r0)>0,"mouse right moves toward picture right");
  double[] s2=v.slew(down[0],down[1],down[2],0,1);check(dot(new double[]{s2[0]-down[0],s2[1]-down[1],s2[2]-down[2]},u0)<0,"mouse down moves toward picture bottom");
  near(Math.toDegrees(Math.acos(dot(s1,down))),1,1e-6,"one degree of mouse is one degree of sight");
  System.out.println("PASS "+n+" gimbal/picture");
 }
}'''

def main():
    with tempfile.TemporaryDirectory(prefix='eo-gimbal-') as t:
        work = Path(t)
        test = work / 'GimbalTest.java'
        test.write_text(HARNESS, encoding='utf-8')
        sources = [str(test), str(SRC / 'eo/EoGimbalMath.java'), str(SRC / 'client/eo/EoViewRoll.java')]
        subprocess.run([tool('javac'), '-encoding', 'UTF-8', '-d', str(work / 'out'), *sources], check=True)
        subprocess.run([tool('java'), '-cp', str(work / 'out'), 'GimbalTest'], check=True)
    roll = (SRC / 'client/eo/EoViewRoll.java').read_text(encoding='utf-8')
    broken = roll.replace('Math.abs(pitchDeg)', 'pitchDeg')
    with tempfile.TemporaryDirectory(prefix='eo-gimbal-demo-') as t:
        work = Path(t)
        test = work / 'GimbalTest.java'
        test.write_text(HARNESS, encoding='utf-8')
        broken_path = work / 'com/yourname/radaraddon/client/eo/EoViewRoll.java'
        broken_path.parent.mkdir(parents=True, exist_ok=True)
        broken_path.write_text(broken, encoding='utf-8')
        sources = [str(test), str(SRC / 'eo/EoGimbalMath.java'), str(broken_path)]
        subprocess.run([tool('javac'), '-encoding', 'UTF-8', '-d', str(work / 'out'), *sources], check=True)
        run = subprocess.run([tool('java'), '-cp', str(work / 'out'), 'GimbalTest'], capture_output=True, text=True)
        if run.returncode == 0:
            raise SystemExit('demo unexpectedly passed: zenith abs(pitch)')
        print('demo: zenith without abs(pitch)')
        print((run.stderr or run.stdout)[-800:])

if __name__ == '__main__':
    main()
