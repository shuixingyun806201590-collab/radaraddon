"""Execute production grouping, rail selection, ammo lookup and ARM switching; --baseline proves old failures."""
from pathlib import Path
import subprocess, tempfile, sys

ROOT=Path(__file__).resolve().parents[2]
BASE='src/main/java/com/yourname/radaraddon/'
old='--baseline' in sys.argv
def source(path):
    if old: return subprocess.check_output(['git','show','2dcc8b9cf:'+BASE+path],cwd=ROOT).decode('utf-8')
    return (ROOT/BASE/path).read_text(encoding='utf-8')
def block(text,marker):
    start=text.index(marker); at=text.index('{',start); depth=1; end=at+1
    while depth:
        depth+=(text[end]=='{')-(text[end]=='}'); end+=1
    return text[start:end]
visual=source('client/hmd/StoresVisuals.java')
bar=source('client/hmd/HudStoresBar.java')
load=source('munition/MunitionLoad.java')
arm=source('guidance/ArmPilotLock.java')
java=r'''
import java.util.*;
public class HudCombatCheck {
 static int n,fail;
 static void check(boolean ok,String what){n++;if(!ok){fail++;System.out.println("FAIL "+what);}}
 record BlockPos(long value){long asLong(){return value;} BlockPos immutable(){return this;}}
 record AirbornePylonSnap(byte kind,byte count,boolean loaded,BlockPos pos,String call,int rail){
  byte armingPct(){return 100;} byte readyCount(){return (byte)(loaded?1:0);} byte tubeMax(){return 1;}
  byte fuelPct(){return -1;} byte fuelTgt(){return -1;}
 }
 static String typeName(byte kind){return "type"+kind;}
 /* GROUP */
 /* ACC */
 /* GROUPING */
 static List<AirbornePylonSnap> lastPylons=List.of(); static int selected,selectedRail;static BlockPos selectedRack;
 /* SELECTION */
 interface LevelAccessor{}
 static class Level implements LevelAccessor{}
 record BlockState(int block){int getBlock(){return block;}}
 record BlockEntity(BlockState state,int ammo){BlockState getBlockState(){return state;}}
 static BlockEntity existing; static BlockState state;static int reads;
 static class ExistingBlockEntities {
  static BlockState blockState(Level l,BlockPos p){return state;}
  static BlockEntity get(Level l,BlockPos p){reads++;return existing;}
 }
 static BlockEntity beOf(LevelAccessor l,BlockPos p){return null;} // the real generic lookup omits a fixed shipyard BE
 static class RocketpodOps {static boolean isMedium(int b){return b==32;}}
 static class CountermeasureLauncherOps {static boolean isLauncher(int b){return b==34;}}
 static class LaserPodRackScan {
  record Slot(boolean loaded,int count){}
  static Slot classify(BlockState s,BlockPos p,BlockEntity be){return s==null?null:new Slot(be!=null&&be.ammo>0,be==null?0:be.ammo);}
 }
 static class ContraptionRackAccess {static LaserPodRackScan.Slot classifyAt(Level l,BlockPos p){return null;}}
 /* SLOT */
 record Vec3(double x,double y,double z){Vec3 subtract(Vec3 b){return new Vec3(x-b.x,y-b.y,z-b.z);}Vec3 normalize(){double n=Math.sqrt(x*x+y*y+z*z);return new Vec3(x/n,y/n,z/n);}}
 enum Kind{RADAR}
 record RadiatingEmitterEntry(BlockPos pos,long shipId,Kind kind){}
 static class ServerLevel{}
 static class ArmPilotLockState {BlockPos emitter;long ship,lastSwitch=Long.MIN_VALUE/4;int kind,memory;Vec3 lastDir;}
 static class RadiatingEmitterIndex {static Vec3 worldPos(ServerLevel l,BlockPos p){return new Vec3(p.value,0,100);}}
 static final int LOCKED=1;
 /* AUTO */
 static AirbornePylonSnap p(int kind,int rail,boolean full){return new AirbornePylonSnap((byte)kind,(byte)(full?1:0),full,new BlockPos(1),"",rail);}
 public static void main(String[] args){
  Level level=new Level();BlockPos yard=new BlockPos(28000000);state=new BlockState(34);existing=new BlockEntity(state,36);
  check(slotAt(level,yard).loaded(),"fixed shipyard decoy can fire with 36 rounds");
  check(slotAt(level,yard).count()==36,"read exact server ammo");
  existing=new BlockEntity(state,0);check(!slotAt(level,yard).loaded(),"empty decoy denied");
  existing=null;check(!slotAt(level,yard).loaded(),"unloaded BE not fabricated");
  state=new BlockState(32);existing=new BlockEntity(state,8);check(slotAt(level,yard).loaded(),"medium rocket fallback retained");
  var rails=List.of(p(14,1,true),p(14,2,true),p(14,3,true),p(14,4,true));
  var groups=group(rails);check(groups.size()==1,"four equal rails are one tile");
  check(groups.get(0).ammo()==4,"four equal rails count four");
  var mixed=group(List.of(p(14,1,true),p(14,2,true),p(17,3,true),p(17,4,true)));
  check(mixed.size()==2,"mixed rack stays two missile groups");
  check(mixed.get(0).ammo()==2&&mixed.get(1).ammo()==2,"mixed counts");
  selected=0;selectedRail=1;selectedRack=new BlockPos(1);lastPylons=rails;
  var after=List.of(p(2,1,false),p(14,2,true),p(14,3,true),p(14,4,true));
  check(indexIn(after)==1&&selectedRail==2,"after launch select next live rail, never the empty tube");
  check(indexIn(after)==1,"stable snapshot retains selection");
  var named=new AirbornePylonSnap((byte)14,(byte)1,true,new BlockPos(2),"custom",1);
  check(group(List.of(p(14,1,true),named)).size()==2,"explicit calls remain distinct");
  /* AUTO_TEST */
  System.out.println("HUD combat production checks "+(n-fail)+"/"+n);
  if(fail>0)throw new AssertionError(fail+" failures");
 }
}
'''
parts={
'GROUP':block(visual,'public record Group('), 'ACC':block(visual,'private static final class Acc'),
'GROUPING':block(visual,'public static List<Group> group('),
'SELECTION':block(bar,'static int indexIn('),
'SLOT':block(load,'private static LaserPodRackScan.Slot slotAt(').replace('com.yourname.radaraddon.bread.cannon.CountermeasureLauncherOps','CountermeasureLauncherOps'),
'AUTO':'' if old else block(arm,'private static int autoSelect('),
'AUTO_TEST':'' if old else r'''
  var a=new RadiatingEmitterEntry(new BlockPos(1),11,Kind.RADAR);var b=new RadiatingEmitterEntry(new BlockPos(2),22,Kind.RADAR);
  var st=new ArmPilotLockState();var sl=new ServerLevel();var origin=new Vec3(0,0,0);
  check(autoSelect(sl,st,List.of(a,b),origin,100,0)==1&&st.emitter.equals(a.pos()),"first lock automatic");
  check(autoSelect(sl,st,List.of(b,a),origin,109,1)==1&&st.emitter.equals(a.pos()),"no switch before 0.5s");
  check(autoSelect(sl,st,List.of(b,a),origin,110,1)==1&&st.emitter.equals(b.pos()),"switch at 0.5s");
  autoSelect(sl,st,List.of(a,b),origin,115,1);check(st.emitter.equals(b.pos()),"cooldown applies after switching");
  autoSelect(sl,st,List.of(a,b),origin,120,1);check(st.emitter.equals(a.pos()),"reacquire new nearest");
  check(autoSelect(sl,st,List.of(),origin,130,2)==2,"no emitting source retains memory state");
'''}
for marker,value in parts.items():java=java.replace('/* '+marker+' */',value)
with tempfile.TemporaryDirectory(prefix='hud-combat-') as td:
    p=Path(td)/'HudCombatCheck.java';p.write_text(java,encoding='utf-8')
    subprocess.run(['javac','--release','17','-encoding','UTF-8','-d',td,str(p)],check=True)
    subprocess.run(['java','-ea','-cp',td,'HudCombatCheck'],check=True)
