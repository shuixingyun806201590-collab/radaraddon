"""A fast F8 camera leaves known terrain and recovers at the next loaded position, without ray-loading a corridor."""
from pathlib import Path
import tempfile
import subprocess
from test_munition_terrain import java_tools
from test_observer_terrain import STUBS

ROOT=Path(__file__).resolve().parents[2]
PKG=ROOT/"src/main/java/com/yourname/radaraddon/client/observer"
HARNESS=r'''
package com.yourname.radaraddon.client.observer;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.multiplayer.ClientLevel;
public class TestStreamRecovery {
 static int n;
 static void ok(boolean b,String why){if(!b)throw new AssertionError(why);n++;}
 static Vec3 solve(ObserverFrameRecovery s,ClientLevel level,Vec3 center,Vec3 old,Vec3 oldCenter){
   boolean cut=s.reacquire();
   return ObserverCollision.resolve(center,center.add(0,2,-9),10,cut?null:old.subtract(oldCenter),cut?null:old,.05,
       (a,b)->ObserverTerrain.clip(level,a,b,s::missingTerrain),p->false,(a,b)->false);
 }
 public static void main(String[] args){
   ClientLevel level=new ClientLevel();var stream=new ObserverFrameRecovery();
   Vec3 lastCenter=new Vec3(8,180,24),last=lastCenter.add(0,2,-9),current=new Vec3(152,180,24);
   level.source.loaded=(x,z)->x>=9; // destination is loaded, but an intermediate streamed column was evicted.
   ok(stream.begin(0),"attempt first frame");
   Vec3 oldResult=solve(stream,level,current,last,lastCenter);
   ok(oldResult==null&&stream.missing(),"old continuous solve fails across unknown corridor");
   stream.hold(0);ok(!stream.begin(16_000_000),"no frame-by-frame retries in streaming gap");
   ok(stream.begin(100_000_000)&&stream.reacquire(),"retry at destination with verified local hull/terrain");
   Vec3 result=solve(stream,level,current,last,lastCenter);
   ok(result!=null&&Math.abs(result.x-152)<1e-6&&Math.abs(result.z-15)<1e-6,"same chase offset restored without sweeping old chunk corridor");
   stream.accepted();ok(!stream.reacquire(),"next frame resumes continuous sweeps");
   stream.begin(200_000_000);level.source.loaded=(x,z)->false;
   Vec3 none=solve(stream,level,new Vec3(160,180,24),result,current);
   ok(none==null&&stream.missing(),"unknown destination never treated as open air");
   stream.hold(200_000_000);
   ok(stream.begin(300_000_000)&&solve(stream,level,new Vec3(168,180,24),result,current)==null,"remains held while destination is also missing");
   stream.accepted();stream.begin(400_000_000);stream.hold(400_000_000);
   ok(!stream.reacquire(),"actual wall alone cannot skip the continuous terrain sweep");
   stream.missingShip();ok(stream.reacquire(),"reappearing VS transform requires a fresh checked pose");
   System.out.println("PASS "+n+" high-speed camera/stream recovery checks; real resolver, terrain probe and recovery; network NOT_RUN");
 }
}
'''
def main():
    javac,java=java_tools()
    with tempfile.TemporaryDirectory(prefix='obs-stream-') as temp:
        work=Path(temp);files=[]
        for name,source in STUBS.items():
            if name.endswith('/Vec3.java'):
                source=source.replace('public Vec3 add','public Vec3 subtract(Vec3 o){return new Vec3(x-o.x,y-o.y,z-o.z);}public Vec3 add')
            p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source,encoding='utf8');files.append(p)
        p=work/'TestStreamRecovery.java';p.write_text(HARNESS,encoding='utf8');files.append(p)
        files.extend(PKG/f'{name}.java' for name in ['ObserverFrameRecovery','ObserverCollision','ObserverTerrain'])
        subprocess.run([str(javac),'-encoding','UTF-8','-d',str(work),*map(str,files)],check=True)
        subprocess.run([str(java),'-cp',str(work),'com.yourname.radaraddon.client.observer.TestStreamRecovery'],check=True)
if __name__=='__main__':main()
