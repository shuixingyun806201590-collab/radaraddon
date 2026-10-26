"""GP-1 机炮吊舱 / 重机炮：CBC 机炮弹实体 + 卡顿根因（源码契约 + javac 纯逻辑桩）。

    python tools/ai/test_gun_pod_cbc.py          # 当前树，应全过
    python tools/ai/test_gun_pod_cbc.py --old    # 对 ddd81f49（修前），应失败

javac 部分编译真实的 GunPodBallistics / RcwsBallistics / RcwsPerf / RcwsRound* （无 Minecraft 类型）：
弹带交替、prox→近炸、继承船速、闭式弹道=CBC 逐 tick、准星解出的方向按生成速度飞真能命中、
寿命覆盖射程；另给出“每发纯逻辑耗时”替身计时（旧逻辑弹 vs 新 CBC 弹）。
NOT_RUN：Forge/CBC/VS 运行时、客户端界面；游戏内看 [RcwsPerf] 日志。
"""
from pathlib import Path
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
JAVA = 'src/main/java/'
P = 'com/yourname/radaraddon/'
OLD_REV = 'ddd81f49'
OLD = '--old' in sys.argv

passed = 0
failed = []


def check(cond, msg):
    global passed
    if cond:
        passed += 1
    else:
        failed.append(msg)
        print('FAIL:', msg)


def src(rel):
    """Source text at the tree under test (working tree, or OLD_REV with --old); '' when absent."""
    if OLD:
        r = subprocess.run(['git', '-C', str(ROOT), 'show', f'{OLD_REV}:{JAVA}{P}{rel}'],
                           capture_output=True, text=True, encoding='utf-8')
        return r.stdout if r.returncode == 0 else ''
    path = ROOT / JAVA / P / rel
    return path.read_text(encoding='utf-8') if path.exists() else ''


def method(text, head):
    i = text.find(head)
    if i < 0:
        return ''
    j = text.find('{', i)
    depth = 0
    for k in range(j, len(text)):
        if text[k] == '{':
            depth += 1
        elif text[k] == '}':
            depth -= 1
            if depth == 0:
                return text[i:k + 1]
    return text[i:]


def javac_bin(name='javac'):
    env = os.environ.get('RADAR_JAVAC' if name == 'javac' else 'RADAR_JAVA')
    if env:
        return env
    found = shutil.which(name)
    if found:
        return found
    return rf'C:\Program Files\BellSoft\LibericaJDK-17\bin\{name}.exe'


# ---------------------------------------------------------------------------------------------- source

def source_contracts():
    be = src('rcws/RcwsStationBlockEntity.java')
    fire = method(be, 'public void fireGun(')
    cannon = fire[fire.find('if (cannon) {'):fire.find('} else {')] if 'if (cannon) {' in fire else ''
    mg = fire[fire.find('} else {'):] if '} else {' in fire else ''
    check('GunPodCbc.fire(' in cannon, 'cannon branch fires a CBC round through GunPodCbc.fire')
    check('RcwsRoundService.launch' not in cannon, 'cannon branch no longer launches a logical RcwsRoundService round')
    check('RcwsRoundService.launch(level, from, dir, true, false' in mg, 'MG branch keeps the logical round')
    check('RcwsRoundService.canAccept' in mg and 'RcwsRoundService.canAccept' not in cannon,
          'round-book saturation only gates the MG')
    check(re.search(r'gunAmmo--;\s*belt\+\+;', cannon) is not None
          and cannon.find('gunAmmo--') > cannon.find('GunPodCbc.fire('),
          'ammo is spent only after the round was admitted; belt advances per round')
    check('CANNON_INTERVAL' in fire and 'NEW_AUTOCANNON_FIRE' in fire, 'rate and far notify sound kept')
    check('RcwsPerf.sample(' in fire, 'per-shot server time goes to [RcwsPerf]')
    check('"Ovx"' in method(be, 'public CompoundTag getUpdateTag()') and 'tag.contains("Ovx")' in method(be, 'public void load('),
          'own-ship muzzle velocity rides the update tag (optional key, not saved)')
    check('"Ovx"' not in method(be, 'private void write('), 'Ovx is not written to saved NBT')

    gun = src('rcws/GunPodCbc.java')
    fire_c = method(gun, 'public static Result fire(')
    check('ap_autocannon' in src('rcws/GunPodBallistics.java') and 'flak_autocannon' in src('rcws/GunPodBallistics.java'),
          'CBC ap_autocannon / flak_autocannon rounds')
    check('"createbigcannons"' in gun and 'ForgeRegistries.ENTITY_TYPES' in gun, 'rounds come from the CBC registry')
    check('setFuze' in fire_c and 'heFuze(prox)' in fire_c, 'HE gets a fuze chosen by the prox switch')
    check('DetonationDistance' in gun and 'PROX_DISTANCE' in gun, 'proximity fuze distance set')
    check('setTracer(true)' in fire_c and 'setLifetime(GunPodBallistics.LIFE)' in fire_c, 'tracer + lifetime from GunPodBallistics')
    sv = fire_c.find('shipVelPerTick(')
    check(sv > 0 and sv < fire_c.find('addFreshEntity'), 'ship velocity added before addFreshEntity')
    check('shoot(u.x, u.y, u.z, (float) GunPodBallistics.SPEED, GunPodBallistics.SPREAD)' in fire_c,
          'spawn speed / spread are the ballistics constants the HUD solves with')
    check('hullInLine(' in fire_c and 'clipShip(level, ownShip' in gun, 'own hull checked once per shot (one DDA on own ship)')
    check('HOST_SHIP' in fire_c, 'round stamped with radaraddon_host_ship')
    adm = fire_c.find('DsShotReceipts.admitted')
    check(adm > 0 and 'DsLaunchContext.aiHost() == ownShip' in fire_c[:adm], 'learning receipt only on the AI path')
    for bad in ('RcwsShotPacket', 'RcwsImpactPacket', 'RcwsRoundService', 'sweptShip', 'VsShipCache', 'getEntitiesOfClass'):
        check(bad not in gun, f'CBC path has no per-tick logical-round work ({bad})')
    check('VS2ReflectionHelper.isLiveMinecraftLevel' in fire_c, 'FakeLevel guard first')

    screen = src('client/screen/RcwsStationScreen.java')
    lead = method(screen, 'private void drawLead(')
    check('GunPodBallistics.lead(' in lead and 'station.ownVel()' in lead, 'HUD lead uses the CBC model + own-ship velocity')
    check('GunPodBallistics.SPEC' in method(screen, 'private void drawCross('), 'range marks use the CBC round spec')
    check('client.frameAfterShot' in screen, 'client frame time after a shot goes to [RcwsPerf]')

    guns = src('deadlystrike/DsMountedGuns.java')
    check('GunPodBallistics.aim(' in guns and 'GunPodBallistics.RANGE' in guns, 'AI mounted cannons aim with the CBC model')

    net = src('network/RcwsNetwork.java')
    check('RcwsShotPacket.class' in net and 'RcwsImpactPacket.class' in net, 'shot / impact packet ids kept (MG still uses them)')
    check('PROTOCOL = "3"' in net, 'rcws channel protocol unchanged (no field / id / client-semantics change)')
    svc = src('rcws/RcwsRoundService.java')
    check('DsShotReceipts.admitted' in svc, 'MG logical round keeps its receipt (unchanged)')


# ---------------------------------------------------------------------------------------------- javac

HARNESS = r'''
package com.yourname.radaraddon.rcws;
import java.util.ArrayList;
import java.util.List;
public class GunPodChecks {
  static int n;
  static void check(boolean c,String m){ if(!c) throw new AssertionError(m); n++; }
  static RcwsBallistics.Vec3d v(double x,double y,double z){return new RcwsBallistics.Vec3d(x,y,z);}

  public static void main(String[] a){
    belt(); flight(); lead(); range(); perf();
    timing();
    System.out.println("gun pod checks: "+n+" passed");
  }

  static void belt(){
    String[] want={"ap_autocannon","flak_autocannon","ap_autocannon","flak_autocannon"};
    for(int i=0;i<4;i++) check(GunPodBallistics.round(i).equals(want[i]),"belt "+i+" = "+want[i]);
    check(GunPodBallistics.fuze(0,true)==null&&GunPodBallistics.fuze(2,false)==null,"AP carries no fuze");
    check("proximity_fuze".equals(GunPodBallistics.fuze(1,true)),"prox on: HE gets the proximity fuze");
    check("impact_fuze".equals(GunPodBallistics.fuze(3,false)),"prox off: HE gets the impact fuze");
    check(GunPodBallistics.PROX_DISTANCE==3,"proximity distance 3 blocks (old logical prox band)");
  }

  static void flight(){
    RcwsBallistics.Vec3d ship=v(3.0,0.4,-1.0);
    RcwsBallistics.Vec3d dir=v(1,0.2,0.5);
    RcwsBallistics.Vec3d v0=GunPodBallistics.launchVelocity(dir,ship);
    RcwsBallistics.Vec3d still=GunPodBallistics.launchVelocity(dir,RcwsBallistics.Vec3d.ZERO);
    check(Math.abs(still.length()-GunPodBallistics.SPEED)<1e-9,"muzzle speed "+GunPodBallistics.SPEED+" blocks/tick");
    check(v0.subtract(still).distanceTo(ship)<1e-9,"round inherits the ship velocity at the muzzle");
    // CBC: F=-drag*v+g, pos+=v+F/2, v+=F; closed form must equal the tick loop.
    RcwsBallistics.Vec3d p=v(5,80,-3), vel=v0;
    double worst=0;
    for(int t=1;t<=60;t++){
      RcwsBallistics.Vec3d[] s=GunPodBallistics.step(p,vel); p=s[0]; vel=s[1];
      worst=Math.max(worst,p.distanceTo(GunPodBallistics.position(v(5,80,-3),v0,t)));
    }
    check(worst<1e-6,"closed form matches the CBC tick loop, worst "+worst);
    check(GunPodBallistics.GRAVITY==-0.025&&GunPodBallistics.DRAG==0.01,"CBC munition_properties gravity/drag");
  }

  /** Spawn exactly as GunPodCbc (dir*SPEED + ship), fly CBC ticks, measure the closest pass to the moving target. */
  static double fly(RcwsBallistics.Vec3d muzzle,RcwsBallistics.Vec3d dir,RcwsBallistics.Vec3d ship,
                    RcwsBallistics.Vec3d target,RcwsBallistics.Vec3d tv){
    RcwsBallistics.Vec3d p=muzzle, vel=GunPodBallistics.launchVelocity(dir,ship);
    double best=Double.MAX_VALUE;
    for(int t=0;t<GunPodBallistics.LIFE;t++){
      RcwsBallistics.Vec3d[] s=GunPodBallistics.step(p,vel);
      // sub-steps along the tick segment, target moving linearly within the tick
      for(int k=0;k<=20;k++){
        double f=k/20.0;
        RcwsBallistics.Vec3d rp=p.add(s[0].subtract(p).scale(f));
        RcwsBallistics.Vec3d tp=target.add(tv.scale(t+f));
        best=Math.min(best,rp.distanceTo(tp));
      }
      p=s[0]; vel=s[1];
    }
    return best;
  }

  static void lead(){
    RcwsBallistics.Vec3d m=v(0,90,0);
    Object[][] cases={
      {v(150,60,20),v(0,0,3.0),v(0,0,0),"ground station, crossing target 60 m/s"},
      {v(-120,40,90),v(1.5,0.2,-2.0),v(2.0,0,1.0),"pod on a flying hull 45 m/s, manoeuvring target"},
      {v(60,-70,10),v(0,0,0),v(4.0,-0.5,0),"diving gunship, static ground point"},
      {v(200,90,0),v(-2.5,0,0),v(1.0,0,0),"head-on target near max range"},
    };
    for(Object[] c:cases){
      RcwsBallistics.Vec3d tgt=(RcwsBallistics.Vec3d)c[0], tv=(RcwsBallistics.Vec3d)c[1], ship=(RcwsBallistics.Vec3d)c[2];
      GunPodBallistics.Solution s=GunPodBallistics.lead(m,tgt,tv,ship);
      check(s!=null,"lead solved: "+c[3]);
      check(Math.abs(s.dir().length()-1)<1e-9,"unit bore");
      double miss=fly(m,s.dir(),ship,tgt,tv);
      check(miss<0.35,"spawned round meets the target ("+c[3]+"), miss="+miss);
      // aiming straight at the target (no model) misses: the HUD circle matters
      double naive=fly(m,tgt.subtract(m).normalize(),ship,tgt,tv);
      check(naive>1.0,"control: bore-sighting the target misses ("+c[3]+") by "+naive);
    }
    check(GunPodBallistics.lead(m,v(900,90,0),RcwsBallistics.Vec3d.ZERO,RcwsBallistics.Vec3d.ZERO)==null,"beyond range: no solution");
    RcwsBallistics.Vec3d bore=GunPodBallistics.aim(m,v(150,60,20),v(2,0,0));
    check(bore!=null&&fly(m,bore,v(2,0,0),v(150,60,20),RcwsBallistics.Vec3d.ZERO)<0.35,"AI static aim hits");
  }

  static void range(){
    double reach=GunPodBallistics.reach(GunPodBallistics.LIFE);
    check(reach>=GunPodBallistics.RANGE,"lifetime covers the range, reach "+reach);
    check(GunPodBallistics.RANGE>=RcwsBallistics.CANNON.rangeBlocks(),"range comparable to the old logical cannon ("+RcwsBallistics.CANNON.rangeBlocks()+")");
    check(Math.abs(GunPodBallistics.SPEC.speedMps()-200)<1e-9&&Math.abs(GunPodBallistics.SPEC.gravity()-10)<1e-9,"HUD spec 200 m/s, 10 m/s^2");
    // max flat-fire drop at the range is a few blocks, not tens
    GunPodBallistics.Solution s=GunPodBallistics.lead(v(0,100,0),v(GunPodBallistics.RANGE,100,0),RcwsBallistics.Vec3d.ZERO,RcwsBallistics.Vec3d.ZERO);
    check(s!=null&&s.dir().y()>0&&s.dir().y()<0.1,"superelevation at max range small, dy="+(s==null?0:s.dir().y()));
  }

  static void perf(){
    RcwsPerf.clear();
    List<String> out=new ArrayList<>();
    long t0=1_000_000L;
    for(int i=0;i<50;i++) RcwsPerf.sample("k",1_000_000L,t0+i*100_000_000L,out::add);
    check(out.isEmpty(),"no line inside the 10 s window");
    RcwsPerf.sample("k",3_000_000L,t0+RcwsPerf.WINDOW_NANOS,out::add);
    check(out.size()==1&&out.get(0).startsWith("[RcwsPerf] k n=51")&&out.get(0).contains("max=3.000ms"),"one summary line per window: "+out);
  }

  /** Stand-in timing of the pure per-shot work (no MC/VS: those calls are counted by the source check). */
  static void timing(){
    int shots=20000;
    // old: logical round admitted + simulated tick by tick over its life (+ station box union every tick)
    long t0=System.nanoTime();
    for(int i=0;i<shots;i++){
      RcwsRound r=new RcwsRound(i,RcwsRound.CANNON,"d",v(0,80,0),v(400,0,0),false,1L,null,7L);
      RcwsRoundBook.occupy("d",r);
      double traveled=0;
      for(int t=0;t<RcwsBallistics.CANNON.lifeTicks();t++){
        List<RcwsRound> b=RcwsRoundBook.take("d",RcwsRoundBook.TICK);
        List<RcwsRoundSim.Seg> segs=new ArrayList<>();
        RcwsBallistics.Step st=RcwsBallistics.advance(r.pos,r.velMps,RcwsBallistics.CANNON,traveled);
        segs.add(new RcwsRoundSim.Seg(r,r.pos,st.pos(),st));
        RcwsRoundSim.stationBoxes(segs,1.0);
        r.pos=st.pos(); traveled=st.traveled();
      }
      RcwsRoundBook.remove("d",r);
    }
    long oldNs=(System.nanoTime()-t0)/shots;
    t0=System.nanoTime();
    double sink=0;
    for(int i=0;i<shots;i++){
      String id=GunPodBallistics.round(i); String f=GunPodBallistics.fuze(i,true);
      RcwsBallistics.Vec3d v0=GunPodBallistics.launchVelocity(v(1,0.1,0.2),v(2,0,1));
      sink+=v0.x()+id.length()+(f==null?0:1);
    }
    long newNs=(System.nanoTime()-t0)/shots;
    t0=System.nanoTime();
    for(int i=0;i<2000;i++){
      GunPodBallistics.Solution s=GunPodBallistics.lead(v(0,90,0),v(150,60,20+i*0.01),v(0,0,3),v(2,0,1));
      sink+=s.ticks();
    }
    long leadNs=(System.nanoTime()-t0)/2000;
    System.out.println("TIMING (stand-in, pure Java, no MC/VS): old logical round "+oldNs+" ns/shot over "
        +RcwsBallistics.CANNON.lifeTicks()+" ticks; new CBC spawn maths "+newNs+" ns/shot; HUD lead solve "+leadNs+" ns/frame"+(sink==0?"":""));
    check(leadNs<2_000_000,"HUD lead solve well under a frame");
  }
}
'''

PURE = ['rcws/GunPodBallistics.java', 'rcws/RcwsBallistics.java', 'rcws/RcwsPerf.java',
        'rcws/RcwsRound.java', 'rcws/RcwsRoundBook.java', 'rcws/RcwsRoundSim.java']


def javac_checks():
    with tempfile.TemporaryDirectory(prefix='gun-pod-cbc-') as d:
        work = Path(d)
        out = work / 'src'
        files = []
        for rel in PURE:
            text = src(rel)
            if not text:
                check(False, f'{rel} exists')
                return
            path = out / P / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding='utf-8')
            files.append(str(path))
        h = out / P / 'rcws/GunPodChecks.java'
        h.write_text(HARNESS, encoding='utf-8')
        files.append(str(h))
        classes = work / 'classes'
        r = subprocess.run([javac_bin(), '--release', '17', '-encoding', 'UTF-8', '-nowarn', '-d', str(classes)] + files,
                           capture_output=True, text=True)
        if r.returncode != 0:
            check(False, 'javac: ' + r.stderr.strip().splitlines()[0] if r.stderr.strip() else 'javac failed')
            print(r.stderr[-2000:])
            return
        r = subprocess.run([javac_bin('java'), '-ea', '-cp', str(classes), 'com.yourname.radaraddon.rcws.GunPodChecks'],
                           capture_output=True, text=True)
        sys.stdout.write(r.stdout)
        if r.returncode != 0:
            check(False, 'javac checks: ' + (r.stderr.strip().splitlines() or ['?'])[0])
            print(r.stderr[-2000:])
        else:
            check(True, 'javac checks')


def main():
    print(f'tree: {OLD_REV if OLD else "working tree"}')
    source_contracts()
    javac_checks()
    print(f'source+javac: {passed} passed, {len(failed)} failed')
    print('NOT_RUN: Forge/CBC/VS runtime, client screen; run reobfJar and check [RcwsPerf] in game')
    if failed:
        raise SystemExit(1)


if __name__ == '__main__':
    main()
