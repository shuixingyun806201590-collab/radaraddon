"""Low-TPS client smoothing (10-21, client jar): ServerClock (managed rounds) follows the measured server tick rate,
never rewinds; ArrowPacketSmoothing (direct-fire rounds) interpolates between server positions when packets arrive
further apart than 1.35 client ticks. ServerClock behaviour is probed with javac when a JDK is present.
Run: python tools/ai/test_low_tps_smoothing.py
"""
from pathlib import Path
import shutil, subprocess, sys, tempfile

J = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(c, m):
    global PASS, FAIL
    PASS += bool(c); FAIL += (not c)
    if not c: print("FAIL", m)


sm = (J / "munition/ArrowPacketSmoothing.java").read_text(encoding="utf-8")
mx = (J / "mixin/MixinAbstractArrowMunitionLife.java").read_text(encoding="utf-8")
md = (J / "client/MunitionDisplay.java").read_text(encoding="utf-8")
check("SLOW_GAP = 1.35" in sm and "if (t.gap < SLOW_GAP) { t.showing = false; return; }" in sm, "full TPS keeps vanilla prediction")
check("Math.min(1.0, (e.tickCount - t.lastPacketTick) / t.gap)" in sm, "never extrapolates past the newest server position")
check(sm.split("public static void afterTick(")[1].index("isClientSide()") < sm.split("public static void afterTick(")[1].index("TRACKS.get(e)"), "server thread never touches the map")
check("MunitionClientBridge.tracked(e.getUUID())" in sm, "runtime-managed rounds left to MunitionDisplay")
check("ArrowPacketSmoothing.onPacket((Entity) (Object) this, x, y, z, teleport);" in mx and "ArrowPacketSmoothing.afterTick((Entity) (Object) this);" in mx, "hooked into lerpTo / tick")
fc = (J / "client/MunitionFrameClock.java").read_text(encoding="utf-8")
check("MunitionFrameClock.observe(packet.tick());" in md and "CLOCK.advance();" in fc, "managed display shares the presentation clock")

javac, java = shutil.which("javac"), shutil.which("java")
if javac and java:
    with tempfile.TemporaryDirectory() as d:
        d = Path(d); src = d / "com/yourname/radaraddon/client"; src.mkdir(parents=True)
        shutil.copy(J / "client/ServerClock.java", src)
        (src / "P.java").write_text("""package com.yourname.radaraddon.client;
public class P { static boolean run(double rate,int jit,int iv){ServerClock c=new ServerClock();double s=0;long n=-1;double prev=Double.NaN;boolean ok=true;
 java.util.ArrayDeque<long[]> q=new java.util.ArrayDeque<>();
 for(long t=0;t<600;t++){double b=s;s+=rate;for(long k=(long)Math.floor(b)+1;k<=(long)Math.floor(s);k++)if(k%iv==0)q.add(new long[]{k,t+(k*7%(jit+1))});
  for(var it=q.iterator();it.hasNext();){long[] p=it.next();if(p[1]<=t){if(p[0]>n){n=p[0];c.observe(p[0],t);}it.remove();}}
  c.advance();if(c.set&&t>100){double x=c.at(0);if(!Double.isNaN(prev)&&x<prev-1e-9)ok=false;prev=x;if(Math.abs(x-s)>iv+1.5)ok=false;}}
 return ok&&Math.abs(c.rate-rate)<0.08;}
 static boolean delayedFrame(){
  ServerClock c=new ServerClock();c.observe(0,0);
  for(int t=0;t<20;t++)c.advance();
  double before=c.at(.99f);c.observe(1,20);
  if(c.at(.99f)<before)return false;
  c.advance();return c.at(0)>=before && c.at(.5f)>c.at(0);
 }
 public static void main(String[] a){System.out.println(delayedFrame()&&run(1,0,1)&&run(1,3,1)&&run(.5,2,1)&&run(.5,2,10)&&run(.3,4,2)?"OK":"BAD");}}""", encoding="utf-8")
        r = subprocess.run([javac, "-d", str(d / "o"), str(src / "ServerClock.java"), str(src / "P.java")], capture_output=True, text=True)
        check(r.returncode == 0, "ServerClock compiles: " + r.stderr[-300:])
        if r.returncode == 0:
            r = subprocess.run([java, "-cp", str(d / "o"), "com.yourname.radaraddon.client.P"], capture_output=True, text=True)
            check("OK" in r.stdout, "ServerClock: no rewind, tracks 1.0/0.5/0.3 TPS ratio, error within one snapshot interval")
else:
    print("SKIP ServerClock probe: no JDK")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} low_tps_smoothing {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
