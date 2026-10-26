"""AR-1 airborne radar: raster scan (~2 s a frame over the whole volume, bars in elevation), targets found only
when the beam passes their cell (real radar kernel), track memory extrapolation / ageing, lock-follow and the
long-loss fall-back, EO head-aim rules (400 m / cone / LOS / friend / no pod), EO lock never radiated, old-save
defaults. Compiles the production radar/AirborneScan* + EoHeadAimRules + sensor + seal packages (no Minecraft
types) and runs them. A few BE wiring points that need Minecraft types are pinned as source contracts at the
end (labelled; they are not behaviour proof). Run: python tools/ai/test_airborne_radar_scan.py
"""
from pathlib import Path
import os, re, shutil, subprocess, sys, tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
JDK = Path('C:/Program Files/BellSoft/LibericaJDK-17/bin')


def tool(name):
    for exe in (JDK / (name + '.exe'), Path(os.environ.get('JAVA_HOME', '')) / 'bin' / name):
        if exe.is_file():
            return str(exe)
    return shutil.which(name) or name


HARNESS = r'''
package com.yourname.radaraddon.sensor;
import com.yourname.radaraddon.radar.*;
import com.yourname.radaraddon.guidance.EoGuidanceSupport;
import java.util.*;
public class AirborneRasterTest {
 static int n;static void check(boolean v,String m){n++;if(!v)throw new AssertionError(m);}
 static RadarQuery dwellQuery(long tick,float[] d,double cAz,double cEl){
  // Same mapping as ScanContext.withBeam -> SensorScanOps.queryFrom (heading/pitch/halfAz/halfEl, pencil).
  RadarQuery q=new RadarQuery();q.ox=0;q.oy=1000;q.oz=0;
  q.headingDeg=cAz+d[0];q.pitchDeg=cEl+d[2];q.halfAzDeg=d[1];q.halfElDeg=d[3];q.elBelowDeg=d[3];
  q.elPattern=RadarQuery.EL_PENCIL;q.maxRange=8000;q.mode=RadarQueryMode.TWS;q.ownId=1;q.seaLevel=63;
  q.worldTick=tick;q.worldSeed=7;q.prfHz=8000;q.lambda=0.03;q.peakPower=0.35;q.gain=18;q.rayBudget=8;q.minRange=16;
  q.procGain=AirborneRf.AESA_PROC_GAIN;q.multiPrf=true;return q;}
 static SensorSnapshot snap(long tick,SensorBody... b){
  return new SensorSnapshot(0,1,1,1,tick,7,63,b,SensorHeightGrid.empty(63),new SensorJamSource[0]);}
 static SensorBody fighter(long id,double az,double el,double r,long tick){
  double a=Math.toRadians(az),e=Math.toRadians(el);
  double x=r*Math.cos(e)*Math.cos(a),y=1000+r*Math.sin(e),z=r*Math.cos(e)*Math.sin(a);
  return new SensorBody(id,x,y,z,-150,0,0,12,4,12,tick,SensorAabbFaces.box(12,4,12),false,false,false,null);}
 public static void main(String[] a){
  // 1. Raster timing: full volume +-60 x +-20 = 4 bars, one frame 40 ticks (2 s); smaller is faster.
  check(AirborneScanRaster.bars(20f)==4,"4 bars at +-20");
  int full=AirborneScanRaster.frameTicks(60f,20f);
  check(full==40,"full frame 2 s: "+full);
  int small=AirborneScanRaster.frameTicks(20f,10f);
  check(small<full&&small>=AirborneScanRaster.MIN_FRAME_TICKS,"smaller volume faster, floored: "+small);
  check(AirborneScanRaster.frameTicks(10f,5f)==AirborneScanRaster.MIN_FRAME_TICKS,"floor 0.5 s");
  // AR-1b query cadence: one kernel query every 10 ticks; a full frame is 4 queries (one per bar).
  check(AirborneScanRaster.DWELL_TICKS==10,"query every 10 ticks");
  int q=0;for(long t=0;t<full;t++)if(AirborneScanRaster.dwellStart(t))q++;
  check(q==4,"full frame = 4 queries: "+q);
  int qs=0;for(long t=0;t<small;t++)if(AirborneScanRaster.dwellStart(t))qs++;
  check(qs==2,"+-20 x +-10 frame = 2 queries: "+qs);
  for(long t=1;t<10;t++)check(!AirborneScanRaster.dwellStart(t),"no query between the 10-tick marks");
  check(AirborneScanRaster.frameTicks(60f,30f)>full,"taller volume slower");
  check(AirborneScanRaster.frameTicks(60f,20f)%AirborneScanRaster.DWELL_TICKS==0,"frame is whole dwells");
  // Every point of the volume is inside at least one dwell cell of one frame; no dwell sees the whole volume.
  float[][] vols={{60,20},{30,10},{45,30},{10,5}};
  for(float[] v:vols){
   int fr=AirborneScanRaster.frameTicks(v[0],v[1]);
   List<float[]> cells=new ArrayList<>();
   for(long t=0;t<fr;t++)if(AirborneScanRaster.dwellStart(t))cells.add(AirborneScanRaster.dwell(t,v[0],v[1]));
   int miss=0;
   for(float az=-v[0];az<=v[0]+1e-3f;az+=0.5f)for(float el=-v[1];el<=v[1]+1e-3f;el+=0.5f){
    boolean hit=false;for(float[] c:cells)if(AirborneScanRaster.covers(c,az,el)){hit=true;break;}
    if(!hit)miss++;}
   check(miss==0,"frame covers the whole volume "+v[0]+"x"+v[1]+" miss="+miss);
   if(v[0]>=30)for(float[] c:cells)check(!(AirborneScanRaster.covers(c,-v[0],v[1])&&AirborneScanRaster.covers(c,v[0],-v[1])),"one dwell is not the whole volume");
  }
  float[] d0=AirborneScanRaster.dwell(0,60,20),d10=AirborneScanRaster.dwell(10,60,20);
  check(d0[2]>0&&d10[2]<d0[2],"bars step down: "+d0[2]+" -> "+d10[2]);
  check(d0[1]>=60f,"a 10-tick query covers the whole bar the beam swept");
  // The sweep line (client) still moves continuously inside a bar, zig-zag.
  check(AirborneScanRaster.beamAt(0.5,60,20)[0]<-50&&AirborneScanRaster.beamAt(9.5,60,20)[0]>50,"bar 0 sweeps left to right");
  check(AirborneScanRaster.beamAt(10.5,60,20)[0]>50&&AirborneScanRaster.beamAt(19.5,60,20)[0]<-50,"bar 1 sweeps back");
  float prev=-999;boolean mono=true;for(double t=0;t<9.9;t+=0.25){float a2=AirborneScanRaster.beamAt(t,60,20)[0];if(a2<prev)mono=false;prev=a2;}
  check(mono,"sweep line moves continuously (sub-tick)");

  // 2. Real kernel: a fighter at az +40 el +16 (top bar), 4 km. The dwell cell queries find it only when the beam is there.
  SensorBody tgt=fighter(5,40,16,4000,0);
  SensorBody other=fighter(6,-45,-15,3500,0);
  List<Long> seen=new ArrayList<>();int dwells=0;List<Long> lit=new ArrayList<>();
  for(long t=0;t<full;t++){
   if(!AirborneScanRaster.dwellStart(t))continue;dwells++;
   float[] d=AirborneScanRaster.dwell(t,60,20);
   RadarFrame f=RadarKernelWork.query(snap(t,tgt,other),dwellQuery(t,d,0,0));
   RadarSpan s=f.spanOf(5);
   // The kernel's pencil beam has a soft edge (beam shape), so "near the cell" is cell + 3 deg.
   float[] near=d.clone();near[1]+=3f;near[3]+=3f;
   boolean in=AirborneScanRaster.covers(near,40,16);
   if(s!=null&&s.pd>=0.28f){seen.add(t);check(in,"found only inside the beam cell (t="+t+")");}
   for(IlluminatePulse p:f.illuminates){if(p.targetId==5){lit.add(t);check(in,"RWR paint only when the beam passes (t="+t+")");}}
  }
  check(!seen.isEmpty(),"target found once per frame");
  check(dwells==4,"4 queries per frame: "+dwells);
  check(seen.size()==1,"found by exactly the one bar query that swept it: "+seen+" of "+dwells);
  check(!lit.isEmpty(),"target RWR painted once per frame (not dead)");
  check(lit.size()<dwells,"target RWR not lit on every dwell (not omni)");
  // Old behaviour for contrast: one full-volume query sees it at once.
  RadarQuery old=dwellQuery(0,new float[]{0,60,0,20,0,1,40,0},0,0);old.elBelowDeg=15;
  RadarSpan os=RadarKernelWork.query(snap(0,tgt),old).spanOf(5);
  check(os!=null,"reproduced: the old one-shot sector query saw the whole volume instantly");

  // 3. Track memory: paint, extrapolate by velocity between passes, age, drop after MEMORY_TICKS.
  AirborneTrackFile tf=new AirborneTrackFile();
  tf.paint(5,1000,1000,0,-200,0,0,100,false,false);
  double[] p=tf.extrapolate(5,120);
  check(Math.abs(p[0]-800)<1e-6,"extrapolated 1 s at 200 m/s: "+p[0]);
  check(tf.age(5,120)==20,"age 20 ticks");
  check(tf.age(9,120)==-1,"unknown track");
  double[] far=tf.extrapolate(5,100+500);
  check(Math.abs(far[0]-(1000-200*AirborneTrackFile.MAX_EXTRAP_TICKS/20.0))<1e-6,"extrapolation capped");
  tf.prune(100+AirborneTrackFile.MEMORY_TICKS);check(tf.get(5)!=null,"kept at MEMORY_TICKS");
  tf.prune(101+AirborneTrackFile.MEMORY_TICKS);check(tf.get(5)==null,"aged out after MEMORY_TICKS");
  tf.paint(7,0,0,0,0,0,0,50,false,false);tf.paint(7,5,0,0,0,0,0,90,false,false);
  check(tf.age(7,95)==5&&tf.get(7).x==5,"a new paint refreshes the track");
  check(AirborneTrackFile.MEMORY_TICKS>AirborneScanRaster.frameTicks(60,30),"memory outlives the slowest frame");

  // 4./5. Lock-follow: centre follows the target; short gaps coast; long loss drops the lock.
  AirborneScanCue cue=new AirborneScanCue();
  check(!cue.tick(0,5,false,true,10f,2f)&&cue.following()&&cue.az()==10f,"fresh lock follows at once");
  check(!cue.tick(1,5,true,true,12f,3f)&&cue.az()==12f&&cue.el()==3f,"centre follows the target");
  long t0=1;
  for(long t=2;t<=t0+AirborneScanCue.LOST_LOCK_TICKS;t++)check(!cue.tick(t,5,false,true,13f,3f),"coasting at "+t);
  check(cue.following()&&cue.az()==13f,"coasts on the extrapolated position");
  check(cue.tick(t0+AirborneScanCue.LOST_LOCK_TICKS+1,5,false,true,13f,3f),"long loss (>4.5 s) drops the lock");
  check(!cue.following(),"back to the player's scan volume");
  AirborneScanCue c2=new AirborneScanCue();c2.tick(0,5,true,true,1f,1f);
  for(long t=1;t<200;t++){check(!c2.tick(t,5,t%60==0,true,1f,1f),"repainted every 3 s keeps the lock");}
  AirborneScanCue c3=new AirborneScanCue();c3.tick(0,5,true,true,1f,1f);c3.hold();
  check(!c3.following(),"MAN: volume returns to the player");
  boolean dropped=false;for(long t=1;t<=AirborneScanCue.LOST_LOCK_TICKS+1;t++)dropped|=c3.tick(t,5,false,false,Float.NaN,Float.NaN);
  check(dropped,"MAN still drops a long-lost lock");
  check(!c3.tick(500,0,false,false,0,0)&&!c3.following(),"no lock no follow");
  check(AirborneScanCue.LOST_LOCK_TICKS>=80&&AirborneScanCue.LOST_LOCK_TICKS<=100,"4-5 s");

  // 6. EO head-aim rules.
  int OK=EoHeadAimRules.OK;
  check(EoHeadAimRules.acquire(true,true,true,false,false,350,2,true)==OK,"350 m in cone visible: lock");
  check(EoHeadAimRules.acquire(true,true,true,false,false,420,2,true)==EoHeadAimRules.OUT_OF_RANGE,"beyond 400 m");
  check(EoHeadAimRules.acquire(true,true,true,false,false,200,12,true)==EoHeadAimRules.OFF_CONE,"off the cross-hair");
  check(EoHeadAimRules.acquire(true,true,true,false,false,200,2,false)==EoHeadAimRules.NO_LOS,"behind terrain");
  check(EoHeadAimRules.acquire(true,true,true,false,true,200,2,true)==EoHeadAimRules.FRIEND,"friend");
  check(EoHeadAimRules.acquire(true,false,true,false,false,200,2,true)==EoHeadAimRules.NO_POD,"no pod");
  check(EoHeadAimRules.acquire(false,true,true,false,false,200,2,true)==EoHeadAimRules.AIM_OFF,"head-aim off");
  check(EoHeadAimRules.acquire(true,true,true,true,false,50,0,true)==EoHeadAimRules.OWN,"own airframe");
  check(EoHeadAimRules.acquire(true,true,false,false,false,0,180,false)==EoHeadAimRules.NO_TARGET,"nothing aimed");
  check(EoHeadAimRules.acquire(true,true,true,false,false,Double.NaN,2,true)==EoHeadAimRules.OUT_OF_RANGE,"NaN range rejected");
  check(EoHeadAimRules.CLIENT_CONE_DEG>=3&&EoHeadAimRules.CLIENT_CONE_DEG<=5,"client cone 3-5 deg");
  check(EoHeadAimRules.RANGE==400.0,"400 m");
  check(Math.abs(EoHeadAimRules.coneDeg(0,0,0,1,0,0,100,0,0))<1e-9,"dead ahead 0 deg");
  check(Math.abs(EoHeadAimRules.coneDeg(0,0,0,1,0,0,100,0,100)-45)<1e-6,"45 deg");
  check(EoHeadAimRules.hold(true,true,true,false,430,0)==OK,"held lock tolerates 430 m");
  check(EoHeadAimRules.hold(true,true,true,false,450,0)==EoHeadAimRules.OUT_OF_RANGE,"held lock drops past 440 m");
  check(EoHeadAimRules.hold(true,true,true,false,200,EoHeadAimRules.LOS_MISS_TICKS)==OK,"brief LOS loss kept");
  check(EoHeadAimRules.hold(true,true,true,false,200,EoHeadAimRules.LOS_MISS_TICKS+5)==EoHeadAimRules.NO_LOS,"long LOS loss drops");
  check(EoHeadAimRules.hold(true,false,true,false,200,0)==EoHeadAimRules.NO_POD,"pod gone drops");
  check(EoHeadAimRules.hold(false,true,true,false,200,0)==EoHeadAimRules.AIM_OFF,"head-aim off drops");

  // 7. EO lock is fire-control only: never in the radiated set (registry / RWR / datalink / STT focus).
  check(EoHeadAimRules.radiated(new ArrayList<>(),7L).isEmpty(),"EO lock never radiated");
  check(EoHeadAimRules.fireControl(new ArrayList<>(),7L).equals(List.of(7L)),"EO lock is the fire-control target");
  check(EoHeadAimRules.radiated(List.of(3L),7L).equals(List.of(3L))&&EoHeadAimRules.fireControl(List.of(3L),7L).equals(List.of(3L)),"radar lock wins");
  check(EoHeadAimRules.fireControl(new ArrayList<>(),0L).isEmpty(),"no lock");

  // 7b. AR-1b: a semi-active radar missile fired off the EO lock is guided by the EO track (pod + datalink).
  EoGuidanceSupport.clear();
  check(!EoGuidanceSupport.supports("ow",9L,100L,0),"no EO track: no support");
  EoGuidanceSupport.publish("ow",9L,100L,50);
  check(EoGuidanceSupport.supports("ow",9L,100L,60),"own SARH guided by the EO track");
  check(EoGuidanceSupport.supports("ow",9L,0L,60),"launcher unknown: still supported");
  check(!EoGuidanceSupport.supports("ow",9L,200L,60),"another aircraft's SARH cannot borrow it");
  check(!EoGuidanceSupport.supports("nether",9L,100L,60),"other dimension");
  check(!EoGuidanceSupport.supports("ow",8L,100L,60),"other target");
  check(EoGuidanceSupport.supports("ow",9L,100L,50+EoGuidanceSupport.TTL_TICKS),"kept within TTL");
  check(!EoGuidanceSupport.supports("ow",9L,100L,51+EoGuidanceSupport.TTL_TICKS),"EO lock gone: support expires (1 s)");
  EoGuidanceSupport.publish("ow",9L,100L,200);EoGuidanceSupport.withdraw("ow",9L,100L);
  check(!EoGuidanceSupport.supports("ow",9L,100L,201),"withdrawn on unlock");
  // The EO track is not a radar emission: the radiated set (registry / RWR / datalink / STT) stays empty.
  check(EoHeadAimRules.radiated(new ArrayList<>(),9L).isEmpty(),"target RWR: no lock / illumination from the EO track");

  // 8. Old saves: no AR-1 keys -> full volume, follow on.
  check(AirborneScanRaster.loadAzHalf(false,0f)==60f&&AirborneScanRaster.loadElHalf(false,0f)==20f,"old save: full volume");
  check(AirborneScanRaster.loadFollow(false,false),"old save scan_auto=false: lock-follow on");
  check(!AirborneScanRaster.loadFollow(true,false),"new save MAN kept");
  check(AirborneScanRaster.loadAzHalf(true,500f)==60f&&AirborneScanRaster.loadElHalf(true,-3f)==5f,"stored values clamped");
  check(AirborneScanRaster.stepAzHalf(60f,0)==10f&&AirborneScanRaster.stepElHalf(20f,0)==30f,"volume cycles");
  System.out.println("airborne radar scan checks "+n+"; full frame "+full+" ticks, small "+small
   +"; found at dwells "+seen+" of "+dwells+", RWR lit "+lit);
 }
}
'''

PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print('FAIL', msg)


def body(text, sig):
    i = text.index(sig)
    j = text.index('\n    }\n', i)
    return text[i:j]


def source_contracts():
    """Minecraft-typed wiring. Source contracts only (labelled), behaviour is covered above."""
    be = (SRC / 'block/entity/AirborneRadarBlockEntity.java').read_text(encoding='utf-8')
    ops = (SRC / 'radar/SensorScanOps.java').read_text(encoding='utf-8')
    keys = (SRC / 'client/KeyBindings.java').read_text(encoding='utf-8')
    htr = (SRC / 'client/screen/HeadTrackRenderer.java').read_text(encoding='utf-8')
    check('EO_FORCE_RANGE' not in be and 'addEoContacts' not in be, '[src] 500 m forced EO contacts removed')
    check('EoHeadAimRules.radiated(lockedShipIds, eoLockId)' in body(be, 'private void publishLocks('),
          '[src] radar registry gets radiated locks only')
    check('EoHeadAimRules.radiated(lockedShipIds, eoLockId)' in body(be, 'private void applyRWR('),
          '[src] RWR lock warning from radiated locks only')
    check('getRadarLockedShipIds()' in body(ops, 'public static RadarFrame[] fillAirborneDwell('),
          '[src] STT focus from radar locks only')
    scan = body(be, 'private void performScan(')
    check('rasterContext(level, base, now)' in scan and 'trackFile.paint(' in scan
          and 'rebuildSearchResults(' in scan, '[src] TWS/SCR scan = raster dwell + track file')
    check('AirborneScanRaster.dwellStart(sl.getGameTime() + e.rasterStagger())' in be, '[src] dwell cadence')
    check('scanCue.tick(now, id, painted' in body(be, 'private void tickLockFollow(') and 'unlock(id, sl)' in be,
          '[src] long loss unlocks')
    check('EoHeadAimRules.acquire(' in body(be, 'public int lockEo('), '[src] server re-checks the EO lock')
    for k, code in (('HUD_HEAD_AIM', 'GLFW_KEY_SEMICOLON'), ('HUD_SCAN_UP', 'GLFW_KEY_PAGE_UP'),
                    ('HUD_SCAN_DOWN', 'GLFW_KEY_PAGE_DOWN'), ('HUD_SCAN_WIDTH', 'GLFW_KEY_HOME'),
                    ('HUD_SCAN_HEIGHT', 'GLFW_KEY_END')):
        m = re.search(k + r' = new KeyMapping\([^;]*?GLFW\.(\w+)', keys, re.S)
        check(m is not None and m.group(1) == code and ('event.register(' + k + ')') in keys, '[src] key ' + k)
    # Defaults must not collide with another radaraddon default key.
    used = re.findall(r'GLFW\.(GLFW_KEY_\w+)', '\n'.join(
        p.read_text(encoding='utf-8') for p in (SRC / 'client').rglob('*Key*.java')))
    for code in ('GLFW_KEY_SEMICOLON', 'GLFW_KEY_PAGE_UP', 'GLFW_KEY_PAGE_DOWN', 'GLFW_KEY_HOME', 'GLFW_KEY_END'):
        check(used.count(code) == 1, '[src] default ' + code + ' unique')
    keys_body = body(htr, 'private static void tickRadarKeys(Minecraft mc) {')
    check('if (eoAim) com.yourname.radaraddon.client.hmd.EoHeadAimClient.press(mc, activeRadarPos);' in keys_body
          and keys_body.count('HudRadarScope.cueOrLock(mc, activeRadarPos);') == 1, '[src] F goes to EO only in head-aim')
    # AR-1b: antenna-block commands are the pre-AR-1 ones (the shared antenna block is not changed by AR-1).
    drive = body(be, 'public void driveAntenna(Level sl) {')
    check('ant.commandSpin(RadarAntennaBlockEntity.PRI_AIRBORNE_TWS, worldPosition);' in drive
          and 'ant.commandSector(RadarAntennaBlockEntity.PRI_AIRBORNE_SCR, scrScanAngle, (float) SCR_HALF_ANGLE, worldPosition);' in drive
          and 'float hdg = scrScanAngle;' in drive, '[src] antenna commands unchanged from before AR-1')
    seek = (SRC / 'guidance/aam/AamSeekerLogic.java').read_text(encoding='utf-8')
    check('isStillIlluminated(level, shipId, missile)' in seek and 'EoGuidanceSupport.supports(' in seek,
          '[src] SARH seeker accepts the EO track as its guidance source')
    check('publishEoSupport(sl, own);' in body(be, 'private void tickEoLock(') and 'withdrawEoSupport(sl);' in be,
          '[src] EO lock publishes / withdraws the SARH support')
    check('EoGuidanceSupport' not in body(be, 'private void publishLocks('), '[src] EO support is not a radar lock')
    for lang in ('zh_cn', 'en_us'):
        text = (ROOT / f'src/main/resources/assets/radaraddon/lang/{lang}.json').read_text(encoding='utf-8')
        check('"key.radaraddon.hud_head_aim"' in text and '"key.radaraddon.hud_scan_up"' in text, f'[src] {lang} keys')


def main():
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        src = tmp / 'src/com/yourname/radaraddon'
        (src / 'sensor').mkdir(parents=True)
        (src / 'radar').mkdir(parents=True)
        shutil.copytree(SRC / 'seal', src / 'seal')
        (src / 'debug').mkdir(parents=True)
        for name in ('TickOccupancyProbe', 'DebugProbe'):
            shutil.copy(SRC / 'debug' / (name + '.java'), src / 'debug' / (name + '.java'))
        for f in (SRC / 'sensor').glob('*.java'):
            shutil.copy(f, src / 'sensor' / f.name)
        for name in ('AirborneScanRaster', 'AirborneScanCue', 'AirborneTrackFile', 'AirborneTrackSlot',
                     'EoHeadAimRules'):
            shutil.copy(SRC / 'radar' / (name + '.java'), src / 'radar' / (name + '.java'))
        (src / 'guidance').mkdir(parents=True)
        shutil.copy(SRC / 'guidance/EoGuidanceSupport.java', src / 'guidance/EoGuidanceSupport.java')
        (src / 'sensor/AirborneRasterTest.java').write_text(HARNESS, encoding='utf-8')
        out = tmp / 'out'
        files = [str(p) for p in (tmp / 'src').rglob('*.java')]
        subprocess.run([tool('javac'), '-nowarn', '-encoding', 'UTF-8', '-d', str(out)] + files, check=True,
                       stderr=subprocess.DEVNULL)
        r = subprocess.run([tool('java'), '-cp', str(out), 'com.yourname.radaraddon.sensor.AirborneRasterTest'],
                           capture_output=True, text=True)
        print(r.stdout.strip())
        check(r.returncode == 0, 'java harness: ' + r.stderr.strip()[-600:])
    source_contracts()
    print(f"{'PASS' if FAIL == 0 else 'FAIL'} airborne_radar_scan {PASS} source/harness checks passed, {FAIL} failed")
    sys.exit(1 if FAIL else 0)


if __name__ == '__main__':
    main()
