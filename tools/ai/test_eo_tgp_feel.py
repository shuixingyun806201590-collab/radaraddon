"""Targeting-pod feel rules: fixed optics steps, wheel stepping, log-space zoom motor, gimbal rate,
track smoothing, gate sizing and display text. Compiles the production client/eo math classes only."""
from pathlib import Path
import os, shutil, subprocess, tempfile

ROOT = Path(__file__).resolve().parents[2]
EO = ROOT / 'src/main/java/com/yourname/radaraddon/client/eo'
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
package com.yourname.radaraddon.client.eo;
public class TgpFeelTest {
 static int n;static void check(boolean v,String m){n++;if(!v)throw new AssertionError(m);}
 static void near(double a,double b,double e,String m){check(Math.abs(a-b)<=e,m+": "+a+" vs "+b);}
 public static void main(String[] a){
  // Fixed optics, inside the server's 0.05..1 zoom clamp, independent of the player's FOV.
  double[] expect={1,2,4,6,10};
  check(EoCameraMath.POD_FOV.length==expect.length,"fov step count");
  for(int i=0;i<expect.length;i++){
   near(EoCameraMath.screenGain(40,EoCameraMath.POD_FOV[i]),expect[i],1e-12,"fov step "+i);
   double mul=EoCameraMath.fovMulOfLevel(i);
   near(mul*EoCameraMath.REF_FOV,EoCameraMath.POD_FOV[i],1e-9,"level fov "+i);
   check(mul>=0.05-1e-9&&mul<=1.0,"server clamp "+i);
   check(EoCameraMath.levelOfFovMul(mul)==i,"round trip "+i);
   if(i>0)check(EoCameraMath.POD_FOV[i]<EoCameraMath.POD_FOV[i-1],"wide to narrow");
  }
  check(EoCameraMath.levelOfFovMul(0.28)==1,"old default 0.28 is the 20 degree step");
  check(EoCameraMath.levelOfFovMul(1.0)==0,"old 1x maps to widest");
  check(EoCameraMath.levelOfFovMul(0.05)==EoCameraMath.POD_FOV.length-1,"old max zoom maps to narrowest");
  check(EoCameraMath.levelOfFovMul(Double.NaN)==1&&EoCameraMath.levelOfFovMul(-1)==1,"bad stored zoom");

  // Wheel: one notch one step; touchpad fractions accumulate; direction kept.
  double[] w=EoCameraMath.wheelSteps(0,1);check(w[0]==1&&w[1]==0,"one notch");
  w=EoCameraMath.wheelSteps(0,0.4);check(w[0]==0&&Math.abs(w[1]-0.4)<1e-12,"fraction kept");
  w=EoCameraMath.wheelSteps(w[1],0.7);check(w[0]==1&&Math.abs(w[1]-0.1)<1e-9,"fractions add up");
  w=EoCameraMath.wheelSteps(0,-1.2);check(w[0]==-1&&Math.abs(w[1]+0.2)<1e-9,"negative");
  w=EoCameraMath.wheelSteps(0,Double.NaN);check(w[0]==0&&w[1]==0,"NaN ignored");

  // Zoom motor: equal time per step in log space, frame-rate independent, converges.
  double f1=EoCameraMath.smoothZoomLog(40,20,0.11),f2=EoCameraMath.smoothZoomLog(7,3.5,0.11);
  near(Math.log(40/f1)/Math.log(2),Math.log(7/f2)/Math.log(2),1e-12,"same fraction of a step at any zoom");
  for(int fps:new int[]{30,60,120,240}){double z=40;for(int i=0;i<fps/5;i++)z=EoCameraMath.smoothZoomLog(z,20,1.0/fps);
   near(z,EoCameraMath.smoothZoomLog(40,20,0.2),1e-9,"frame independent "+fps);}
  double z=40;for(int i=0;i<120;i++)z=EoCameraMath.smoothZoomLog(z,3.5,1.0/60);near(z,3.5,1e-6,"converges");
  near(EoCameraMath.smoothZoomLog(20,20,0.016),20,1e-12,"steady");

  // Gimbal: new rate keeps up with a flick, old overload unchanged for existing callers.
  var flick=EoCameraMath.limitGimbal(0,0,30,0,1.0/60,EoCameraMath.POD_GIMBAL_RATE);
  near(flick.yaw(),9.0,1e-9,"540 deg/s per 60 Hz frame");
  var old=EoCameraMath.limitGimbal(0,0,30,0,1.0/60);near(old.yaw(),2.0,1e-9,"old 120 deg/s overload");
  var small=EoCameraMath.limitGimbal(0,0,3,4,1.0/60,EoCameraMath.POD_GIMBAL_RATE);near(small.yaw(),3,1e-12,"small moves land exactly");

  // Track smoothing between observations: frame independent, no overshoot.
  for(int fps:new int[]{30,120}){double p=0;for(int i=0;i<fps/10;i++)p=EoCameraMath.approach(p,10,1.0/fps,EoCameraMath.TRACK_SMOOTH_SECONDS);
   near(p,EoCameraMath.approach(0,10,0.1,EoCameraMath.TRACK_SMOOTH_SECONDS),1e-9,"approach frame independent "+fps);check(p<10,"no overshoot");}
  check(EoCameraMath.approach(Double.NaN,5,0.016,0.06)==5,"bad current snaps");

  // Gate: bounded, shrinks with range, grows with zoom.
  int g1=EoCameraMath.gateHalfPixels(3,200,20,480),g2=EoCameraMath.gateHalfPixels(3,2000,20,480),g3=EoCameraMath.gateHalfPixels(3,2000,3.5,480);
  check(g1>=g2&&g3>g2,"gate scale "+g1+" "+g2+" "+g3);
  check(EoCameraMath.gateHalfPixels(3,5,3.5,480)<=480*0.22+1&&EoCameraMath.gateHalfPixels(0.1,9000,40,480)>=9,"gate bounds");
  check(EoCameraMath.gateHalfPixels(3,-1,20,480)==12,"unknown range");

  // Display text.
  check(EoTgpText.track("TRACKING",false).equals("PT")&&EoTgpText.track("TRACKING",true).equals("AREA"),"point/area");
  check(EoTgpText.track("ACQUIRING",false).equals("ACQ")&&EoTgpText.track("MEMORY",false).equals("MEM")
   &&EoTgpText.track("LOST",false).equals("LOST")&&EoTgpText.track("SEARCHING",false).equals("SRCH")&&EoTgpText.track(null,false).equals("----"),"states");
  check(EoTgpText.channel(false,true).equals("TV")&&EoTgpText.channel(true,false).equals("IR WHT")&&EoTgpText.channel(true,true).equals("IR BHT"),"channel");
  check(EoTgpText.range(640.4).equals("R 640")&&EoTgpText.range(2431).equals("R 2.43K")&&EoTgpText.range(Double.NaN).equals("R ----"),"range");
  check(EoTgpText.magnification(40).equals("x1.0")&&EoTgpText.magnification(EoCameraMath.POD_FOV[4]).equals("x10.0"),"magnification");
  check(EoTgpText.fov(2,10).startsWith("NAR 10.0"),"fov label");
  for(long t=0;t<2_000_000_000L;t+=7_000_000L){double s=EoTgpText.acquireScale(t);check(s>=1.0-1e-9&&s<=1.6+1e-9,"acquire scale");}
  check(EoTgpText.blink(0,2)&&!EoTgpText.blink(260_000_000L,2),"blink phase");
  check(EoTgpText.showHints(0,7_000_000_000L,false)&&!EoTgpText.showHints(0,9_000_000_000L,false)&&EoTgpText.showHints(0,9_000_000_000L,true),"hints");
  check(EoTgpText.laserLine(1688,false,9).equals("LSR 1688")&&EoTgpText.laserLine(8,true,12).equals("LSR 0008  LASE  12s"),"laser line");
  check(EoTgpText.laserElapsedSeconds(1_000_000_000L,13_000_000_000L)==12&&EoTgpText.laserElapsedSeconds(0,9)==0,"laser seconds");
  int[][] sizes={{1920,1080},{2560,1080},{1920,1200},{1280,720},{854,480},{480,270}};
  for(int[] s:sizes){var L=EoTgpLayout.of(s[0],s[1]);check(L.chromeOk(),"layout "+s[0]+"x"+s[1]);
   var P=EoTgpPanels.of(L);check(P.ok(L),"panels clear "+s[0]+"x"+s[1]);
   System.out.println("panels "+s[0]+"x"+s[1]+" rwr="+P.rwr+" stores="+P.stores+" esm="+P.esm+" infl="+P.infl);}
  // Common GUI-scaled sizes (1080p at scale 2, 1440p at scale 2/3) show every panel.
  for(int[] s:new int[][]{{960,540},{1280,720},{1280,540},{853,480}}){var P=EoTgpPanels.of(EoTgpLayout.of(s[0],s[1]));
   check(P.rwr&&P.stores&&P.esm&&P.infl,"all panels at "+s[0]+"x"+s[1]);}
  // With the weapon video: it shows at common sizes and nothing overlaps it.
  for(int[] s:sizes){var L=EoTgpLayout.of(s[0],s[1]);var P=EoTgpPanels.of(L,true);check(P.ok(L),"panels+video clear "+s[0]+"x"+s[1]);
   System.out.println("video "+s[0]+"x"+s[1]+" preview="+P.preview+" esm="+P.esm);}
  for(int[] s:new int[][]{{960,540},{1280,720},{853,480}}){check(EoTgpPanels.of(EoTgpLayout.of(s[0],s[1]),true).preview,"video at "+s[0]+"x"+s[1]);}
  check(EoSeekerEye.reach(0.5,0.5,0)>=2.6&&EoSeekerEye.reach(0.8,0.8,7)>=4.1-1e-9,"eye clears bread and 7-segment ordnance noses");
  check(EoSeekerEye.onRail(0.0,10)&&!EoSeekerEye.onRail(2.0,10)&&!EoSeekerEye.onRail(0.0,400),"rail hold only while seated and young");
  check(EoWeaponViewText.authority(3).equals("MITL  TV")&&EoWeaponViewText.authority(0).equals("VIEW ONLY")&&EoWeaponViewText.authority(-1).equals("MITL  LEGACY"),"authority");
  check(EoWeaponViewText.clock(20*75).equals("01:15")&&EoWeaponViewText.clock(-5).equals("00:00"),"clock");
  check(EoWeaponViewText.remain(600,2400)==0.25&&EoWeaponViewText.remain(9999,2400)==1.0&&EoWeaponViewText.remain(5,0)==0.0,"remain");
  check(EoWeaponViewText.low(0.1)&&!EoWeaponViewText.low(0.5),"low link");
  // Rack seeker: forward south, up +y, right = west (the server rack adapter's frame).
  double[] F={0,0,1},U={0,1,0},R={-1,0,0};
  double[] d0=RackSeekerMath.direction(F,R,U,0,0);check(Math.abs(d0[2]-1)<1e-9,"caged looks along the rack");
  double[] d1=RackSeekerMath.direction(F,R,U,10,0);check(d1[0]<0&&d1[2]>0,"yaw + turns right (west when facing south)");
  double[] d2=RackSeekerMath.direction(F,R,U,0,10);check(d2[1]<0,"pitch + looks down");
  float[] ang=RackSeekerMath.angles(F,R,U,RackSeekerMath.direction(F,R,U,23,-17));check(Math.abs(ang[0]-23)<1e-3&&Math.abs(ang[1]+17)<1e-3,"angles invert direction");
  float[] lim=RackSeekerMath.angles(F,R,U,new double[]{0,0,-1});check(Math.abs(Math.abs(lim[0])-60)<1e-3,"gimbal limit 60");
  double[] c=RackSeekerMath.project(d0,U,d0,8);check(c!=null&&Math.abs(c[0])<1e-9&&Math.abs(c[1])<1e-9,"boresight at centre");
  double[] rr=RackSeekerMath.project(d0,U,RackSeekerMath.direction(F,R,U,2,0),8);check(rr!=null&&rr[0]>0,"target to the right shows right");
  double[] dn=RackSeekerMath.project(d0,U,RackSeekerMath.direction(F,R,U,0,2),8);check(dn!=null&&dn[1]<0,"target below shows below");
  check(RackSeekerMath.project(d0,U,RackSeekerMath.direction(F,R,U,20,0),8)==null,"outside the 8 degree picture is null");
  check(EoWeaponViewText.speedAlt(820.4,1240.6).equals("V 820   ALT 1241"),"speed alt");
  System.out.println("PASS "+n+" tgp feel");
 }
}'''

def main():
    with tempfile.TemporaryDirectory(prefix='eo-tgp-') as t:
        work = Path(t)
        test = work / 'TgpFeelTest.java'
        test.write_text(HARNESS, encoding='utf-8')
        sources = [str(test)] + [str(EO / (n + '.java')) for n in ('EoAngles', 'EoCameraMath', 'EoTgpText', 'EoTgpLayout', 'EoTgpPanels', 'EoSeekerEye', 'EoWeaponViewText', 'RackSeekerMath')]
        subprocess.run([tool('javac'), '-encoding', 'UTF-8', '-d', str(work / 'out'), *sources], check=True)
        subprocess.run([tool('java'), '-cp', str(work / 'out'), 'com.yourname.radaraddon.client.eo.TgpFeelTest'], check=True)
    math = (EO / 'EoCameraMath.java').read_text(encoding='utf-8')
    broken = math.replace('{1, 2, 4, 6, 10}', '{1, 2, 4, 7, 10}')
    with tempfile.TemporaryDirectory(prefix='eo-feel-demo-') as t:
        work = Path(t)
        test = work / 'TgpFeelTest.java'
        test.write_text(HARNESS, encoding='utf-8')
        broken_path = work / 'com/yourname/radaraddon/client/eo/EoCameraMath.java'
        broken_path.parent.mkdir(parents=True, exist_ok=True)
        broken_path.write_text(broken, encoding='utf-8')
        sources = [str(test), str(broken_path)] + [str(EO / (n + '.java')) for n in ('EoAngles', 'EoTgpText', 'EoTgpLayout', 'EoTgpPanels', 'EoSeekerEye', 'EoWeaponViewText', 'RackSeekerMath')]
        subprocess.run([tool('javac'), '-encoding', 'UTF-8', '-d', str(work / 'out'), *sources], check=True)
        run = subprocess.run([tool('java'), '-cp', str(work / 'out'), 'com.yourname.radaraddon.client.eo.TgpFeelTest'], capture_output=True, text=True)
        if run.returncode == 0:
            raise SystemExit('demo unexpectedly passed: zoom 6 to 7')
        print('demo: zoom 6 becomes 7')
        print((run.stderr or run.stdout)[-800:])

if __name__ == '__main__':
    main()
