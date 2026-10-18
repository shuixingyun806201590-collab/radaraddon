"""Run the unchanged physical decoy dispatch methods; world and dispenser are boundary doubles."""
from pathlib import Path
import subprocess,tempfile
ROOT=Path(__file__).resolve().parents[2]
JAVA=Path('C:/Program Files/Eclipse Adoptium/jdk-17.0.17.10-hotspot/bin')
if not JAVA.exists():
 import os
 JAVA=Path(os.environ.get('JAVA_HOME','C:/Program Files/Java/jdk-17'))/'bin'
 if not JAVA.exists():
  JAVA=next(Path('C:/Program Files').glob('**/javac.exe')).parent
REL='src/main/java/com/yourname/radaraddon/ai/FighterAirPilot.java'
def method(s,key):
 a=s.index(key); b=s.index('{',a);depth=1;i=b+1
 while depth:
  if s[i]=='{':depth+=1
  elif s[i]=='}':depth-=1
  i+=1
 return s[a:i]
def run(old=False):
 src=(ROOT/REL).read_text(encoding='utf-8')
 dispatch=method(src,'private void dumpChaff(')
 if old:dispatch=method(subprocess.check_output(['git','show','e7dd2a0e:'+REL],cwd=ROOT).decode('utf-8'),'private void dumpChaff(')
 body="""import java.util.*;
 class BlockPos{} class ServerLevel {long now=100;long getGameTime(){return now;}}
 class VS2ReflectionHelper {static boolean isLiveMinecraftLevel(ServerLevel l){return true;}}
 class CountermeasureLauncherOps {static int stock,shots;static boolean tryFireCommanded(ServerLevel l,BlockPos p){if(stock==0)return false;stock--;shots++;return true;}}
 public class DecoyProbe {int chaffLeft=64,chaffScanLeft;long lastChaffFireTick;int fallback;List<BlockPos> chaffPos=new ArrayList<>();
 void refreshChaff(ServerLevel l,BlockPos p){} boolean spawnFallbackChaff(ServerLevel l,Object s,BlockPos p,int n){fallback++;return true;}
 """+dispatch+method(src,'private void dumpRackDecoys(')+"""
 public static void main(String[]a){var p=new DecoyProbe();var l=new ServerLevel();p.dumpChaff(l,null,new BlockPos());if(p.fallback!=0||p.lastChaffFireTick!=0)throw new AssertionError("unmounted aircraft must not invent decoy ammunition");
 p.chaffPos.add(new BlockPos());CountermeasureLauncherOps.stock=70;
 for(int i=0;i<70;i++){l.now+=8;p.dumpChaff(l,null,new BlockPos());}
 if(CountermeasureLauncherOps.stock!=0||CountermeasureLauncherOps.shots!=70)throw new AssertionError("physical magazine controls stock, no virtual 64-round cap");
 l.now+=8;p.dumpChaff(l,null,new BlockPos());if(CountermeasureLauncherOps.shots!=70)throw new AssertionError("empty dispenser never refills");System.out.println("PASS 3 physical decoy dispatch assertions");}}
 """
 with tempfile.TemporaryDirectory() as d:
  p=Path(d)/'DecoyProbe.java';p.write_text(body,encoding='utf-8')
  c=subprocess.run([str(JAVA/'javac.exe'),'-encoding','UTF-8',str(p)],capture_output=True,text=True)
  if c.returncode:raise RuntimeError(c.stderr)
  r=subprocess.run([str(JAVA/'java.exe'),'-cp',d,'DecoyProbe'],capture_output=True,text=True)
  return r.returncode,r.stdout+r.stderr
if __name__=='__main__':
 code,out=run();print(out,end='');assert code==0,out
 code,out=run(True);assert code!=0 and 'unmounted aircraft must not invent' in out,out
 print('EXPECTED OLD-CODE FAILURE: '+out.splitlines()[0])
