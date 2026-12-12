"""Execute the two complete production HeadTrackRenderer key-routing methods.

The whole HeadTrackRenderer has unrelated rendering dependencies. These methods are
copied verbatim at runtime into an isolation shell; their bodies are never rewritten.
The EO/flight/session classes remain complete production files. Unrelated HUD controls
are recording fixtures. This is a focused routing test, not full-class compilation.
"""
from pathlib import Path
import argparse, os, re, shutil, subprocess, tempfile
import behavior_check as base


def extract(source, name):
    start=source.index('    private static void '+name+'(')
    opening=source.index('{',start)
    # Preserve bytes, counting braces only in Java code (comments/strings are skipped).
    tokens=re.compile(r'//[^\n]*|/\*[\s\S]*?\*/|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|[{}]')
    depth=0
    for token in tokens.finditer(source,opening):
        if token.group()=='{':depth+=1
        elif token.group()=='}':
            depth-=1
            if depth==0:return source[start:token.end()]
    raise ValueError('Unclosed '+name)


DRIVER=r'''public class KeyRouteBehavior {
 static void run(boolean fcr){if(fcr)HeadTrackRenderer.runFcr();else HeadTrackRenderer.runRadar();}
 static int locks(boolean fcr){return fcr?com.yourname.radaraddon.client.hmd.AirborneFcrHud.locks:HudRadarScope.locks;}
 static int modes(boolean fcr){return fcr?com.yourname.radaraddon.client.hmd.AirborneFcrHud.modes:HudRadarScope.modes;}
 public static void main(String[] a)throws Exception{
  for(boolean fcr:new boolean[]{false,true}){
   Env.init();HeadTrackRenderer.resetRoute();if(fcr){HeadTrackRenderer.activeFcrPos=HeadTrackRenderer.activeRadarPos;HeadTrackRenderer.activeRadarPos=null;}
   Env.tapT();Env.ack(-1,"SEARCHING",new Vec3(100,500,900));int l=locks(fcr),m=modes(fcr);
   Env.press(KeyBindings.HUD_CUE_LOCK);Env.release(KeyBindings.HUD_CUE_LOCK);run(fcr);
   Env.ok(locks(fcr)==l,"F does not also radar-lock (fcr="+fcr+")");Env.rackTick();Env.ok(Env.count(EoAction.TRACK)==1,"same F press still reaches seeker track (fcr="+fcr+")");
   Env.press(KeyBindings.HUD_RADAR_MODE);Env.release(KeyBindings.HUD_RADAR_MODE);run(fcr);
   Env.ok(modes(fcr)==m,"G does not also change radar mode (fcr="+fcr+")");Env.rackTick();Env.ok(Env.count(EoAction.UNTRACK)==1,"same short G press still reaches seeker release (fcr="+fcr+")");
   l=locks(fcr);m=modes(fcr); // Isolate later checks from an earlier failure in the old-code control.
   Env.press(KeyBindings.HEADTRACK_LOCK);run(fcr);Env.ok(locks(fcr)==l+1,"separate B lock remains active (fcr="+fcr+")");Env.release(KeyBindings.HEADTRACK_LOCK);run(fcr);l=locks(fcr);
   RackSeekerTile.stopFlightFollow();run(fcr);Env.ok(locks(fcr)==l&&modes(fcr)==m,"exit leaves no queued F/G radar actions (fcr="+fcr+")");
   Env.press(KeyBindings.HUD_CUE_LOCK);Env.release(KeyBindings.HUD_CUE_LOCK);run(fcr);Env.ok(locks(fcr)==l+1,"fresh F works for radar after exit (fcr="+fcr+")");
   Env.press(KeyBindings.HUD_RADAR_MODE);Env.release(KeyBindings.HUD_RADAR_MODE);run(fcr);Env.ok(modes(fcr)==m+1,"fresh G changes radar mode after exit (fcr="+fcr+")");
   Env.init();HeadTrackRenderer.resetRoute();if(fcr){HeadTrackRenderer.activeFcrPos=HeadTrackRenderer.activeRadarPos;HeadTrackRenderer.activeRadarPos=null;}Env.tapT();
   EoKeys.TRACK.setKey(new com.mojang.blaze3d.platform.InputConstants.Key(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,66));l=locks(fcr);
   Env.press(KeyBindings.HEADTRACK_LOCK);Env.release(KeyBindings.HEADTRACK_LOCK);run(fcr);Env.ok(locks(fcr)==l,"remapped seeker B is not also sent to radar (fcr="+fcr+")");
   l=locks(fcr);
   Env.press(KeyBindings.HUD_CUE_LOCK);Env.release(KeyBindings.HUD_CUE_LOCK);run(fcr);Env.ok(locks(fcr)==l+1,"F freed by seeker remap works for radar (fcr="+fcr+")");
   EoKeys.TRACK.setKey(new com.mojang.blaze3d.platform.InputConstants.Key(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,70));
  }
  Env.finish();
 }
}'''


def main():
    parser=argparse.ArgumentParser();parser.add_argument('--baseline-ref');parser.add_argument('--keep',type=Path);args=parser.parse_args()
    path='src/main/java/'+base.P+'client/screen/HeadTrackRenderer.java'
    source=subprocess.check_output(['git','show',args.baseline_ref+':'+path],cwd=base.ROOT,text=True) if args.baseline_ref else (base.ROOT/path).read_text()
    methods='\n\n'.join(extract(source,n) for n in ('tickFcrKeys','tickRadarKeys'))
    shell='''import net.minecraft.client.Minecraft;import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.client.hmd.HudRadarScope;import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.network.RadarAddonNetwork;import com.yourname.radaraddon.network.EwActionPacket;
public class HeadTrackRenderer {
 public static BlockPos activeRadarPos,activeFcrPos;public static boolean alt,cursor;private static boolean lockKeyHeld;private static int fireCoolTicks,flashTicks;
 public static boolean altInteractionWanted(){return alt;}public static boolean captureCraftHudMouse(double y,double p){return cursor;}
 private static void tickHudFire(BlockPos p){}private static void tickStoreCycle(BlockPos p){}
 public static void runRadar(){tickRadarKeys(Minecraft.MC);}public static void runFcr(){tickFcrKeys(Minecraft.MC);}public static void resetRoute(){lockKeyHeld=false;fireCoolTicks=flashTicks=0;}
'''+methods+'\n}'
    base.stub(base.P+'client/HeadTrackRenderer',shell)
    keys=set(re.findall(r'KeyBindings\.([A-Z_]+)',methods))|{'WORLD_MAP','HUD_FIRE'}
    codes={'HEADTRACK_LOCK':66,'HUD_CUE_LOCK':70,'HUD_RADAR_MODE':71,'HUD_EO':84,'WORLD_MAP':74,'HUD_FIRE':88}
    fields=','.join(k+'=key('+str(codes.get(k,300+i))+')' for i,k in enumerate(sorted(keys)))
    base.stub(base.P+'client/KeyBindings','public class KeyBindings {public static final net.minecraft.client.KeyMapping '+fields+';public static net.minecraft.client.KeyMapping key(int n){return new net.minecraft.client.KeyMapping("key",com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,n,"test");}}')
    base.stub(base.P+'client/LaserPointerClient','public class LaserPointerClient {public static boolean isLasingHeld(){return false;}}')
    base.stub(base.P+'client/display/SensorFeedCache','public class SensorFeedCache {public static Object getAirborne(Object p){return null;}}')
    base.stub(base.P+'network/RadarAddonNetwork','public class RadarAddonNetwork {public static final RadarAddonNetwork INSTANCE=new RadarAddonNetwork();public void sendToServer(Object p){}}')
    base.stub(base.P+'network/EwActionPacket','public class EwActionPacket {public static Object cycle(Object p){return null;}}')
    base.stub(base.P+'client/hmd/EoHeadAimClient','public class EoHeadAimClient {public static void tick(Object...p){}public static boolean active(Object p){return false;}public static void press(Object...p){}public static void toggle(Object...p){}}')
    base.stub(base.P+'client/hmd/ArmSeekerClient','public class ArmSeekerClient {public static boolean lockKey(Object p){return false;}}')
    gear=''.join('public static void '+n+'(Object...o){}' for n in ('toggle','catapult','tailhook','chute','tickBrake','togglePark'))
    base.stub(base.P+'client/hmd/HudGearClient','public class HudGearClient {'+gear+'}')
    radar=''.join('public static void '+n+'(Object...o){}' for n in ('dumpDecoys','slewScanEl','cycleVolume','cycleRange','slewScan','markArm'))
    base.stub(base.P+'client/hmd/HudRadarScope','public class HudRadarScope {public static int locks,modes;public static com.yourname.radaraddon.network.AirbornePylonSnap selected;public static com.yourname.radaraddon.network.AirbornePylonSnap selectedPylon(net.minecraft.core.BlockPos p){return selected;}public static void cueOrLock(Object...o){locks++;}public static void cycleMode(Object...o){modes++;}'+radar+'}')
    base.stub(base.P+'client/hmd/AirborneFcrHud','public class AirborneFcrHud {public static int locks,modes;public static void designate(Object...o){locks++;}public static void handoff(Object...o){modes++;}public static void cycleArm(Object...o){}public static void markArm(Object...o){}public static void cycleOrdnance(Object...o){}}')
    javac=os.environ.get('RADAR_JAVAC') or shutil.which('javac');java=str(Path(javac).with_name('java.exe' if os.name=='nt' else 'java'))
    with tempfile.TemporaryDirectory(prefix='eo-key-route-') as temp:
        work=Path(temp);files=[]
        for path,body in base.S.items():
            p=work/path;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');files.append(str(p))
        files.extend(str(base.JAVA/p) for p in base.ACTUAL+[base.P+'client/eo/RackFlightFollowState.java'])
        (work/'Env.java').write_text(base.SUPPORT,encoding='utf-8');files.append(str(work/'Env.java'))
        (work/'KeyRouteBehavior.java').write_text(base.SUPPORT.split('class Env {')[0]+DRIVER,encoding='utf-8');files.append(str(work/'KeyRouteBehavior.java'))
        compile=subprocess.run([javac,'--release','17','-encoding','UTF-8','-d',str(work/'out'),*files],capture_output=True,text=True)
        if compile.returncode:print(compile.stdout+compile.stderr);raise SystemExit(compile.returncode)
        run=subprocess.run([java,'-cp',str(work/'out'),'KeyRouteBehavior'],capture_output=True,text=True,timeout=30)
        print(run.stdout+run.stderr,end='')
        if args.keep:
            args.keep.mkdir(parents=True,exist_ok=True);(args.keep/'output.log').write_text(run.stdout+run.stderr)
            (args.keep/'method-hashes.json').write_text(__import__('json').dumps({n:__import__('hashlib').sha256(extract(source,n).encode()).hexdigest() for n in ('tickFcrKeys','tickRadarKeys')},indent=2)+'\n')
        if args.baseline_ref:
            if run.returncode==0:raise SystemExit('Old routing unexpectedly passed')
            print('EXPECTED OLD ROUTING FAILURE: original old methods compiled, executed, and leaked shared keys.')
        elif run.returncode:raise SystemExit(run.returncode)

if __name__=='__main__':main()
