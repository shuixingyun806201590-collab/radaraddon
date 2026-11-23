#!/usr/bin/env python3
"""CITY-4 economy review M1 (fix/city4-fixtures): a coastal city's Create / CBC blocks are the city's fixtures. Against the same
loaded-world double as test_campaign_city_build.py plus small NBT / SavedData doubles (not a Forge runtime test):
 1. CampaignCityWork.unpack lists exactly the plan's blocks whose id is outside minecraft: (a real coastal plan has some);
 2. CampaignCityData.fixture: locked while the city is building or built, not while sited, undone or being undone, and only there;
 3. the fixtures key survives save and load; a file from before the key reads empty; the same plan again leaves the data clean;
 5. (follow-up) a fixture cell still holding earth is written by its own city's builder (its own lock does not stop it);
 4. the planner version (key planner): a building city begun by another version is not re-planned; saved; old files read current.
 6. RAIL-2: the town's railway (track, station, buffer stop) stays a fixture in the data but is not locked (trains are assembled on it).
CITY-5's naval cranes must be among the fixtures.
The lock itself (CampaignProtection.locked / explosion → CampaignCityBuild.fixture) needs Forge events: runtime to verify.
Mutants must fail. Needs VILLAGE_TEST_CLASSPATH (fastutil)."""
import importlib.util, os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = 'com.yourname.radaraddon.campaign'
spec = importlib.util.spec_from_file_location('city_build', ROOT / 'tools/ai/test_campaign_city_build.py')
cb = importlib.util.module_from_spec(spec)
spec.loader.exec_module(cb)
STUB = dict(cb.STUB)
STUB['net.minecraft.nbt.CompoundTag'] = '''public class CompoundTag{final java.util.Map<String,Object> m=new java.util.HashMap<>();
public void putInt(String k,int v){m.put(k,v);}public int getInt(String k){Object o=m.get(k);return o instanceof Integer i?i:0;}
public void putLong(String k,long v){m.put(k,v);}public long getLong(String k){Object o=m.get(k);return o instanceof Long i?i:0;}
public void putIntArray(String k,int[] v){m.put(k,v.clone());}public int[] getIntArray(String k){Object o=m.get(k);return o instanceof int[] a?a.clone():new int[0];}
public void putLongArray(String k,long[] v){m.put(k,v.clone());}public long[] getLongArray(String k){Object o=m.get(k);return o instanceof long[] a?a.clone():new long[0];}
public void put(String k,CompoundTag v){m.put(k,v);}public CompoundTag getCompound(String k){Object o=m.get(k);return o instanceof CompoundTag c?c:new CompoundTag();}
public boolean contains(String k){return m.containsKey(k);}public void remove(String k){m.remove(k);}}'''
STUB['net.minecraft.world.level.saveddata.SavedData'] = '''public abstract class SavedData{public boolean dirty;public abstract net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag t);public void setDirty(){dirty=true;}}'''
STUB['net.minecraft.world.level.storage.DimensionDataStorage'] = '''public class DimensionDataStorage{final java.util.Map<String,Object> m=new java.util.HashMap<>();
@SuppressWarnings("unchecked") public <T> T computeIfAbsent(java.util.function.Function<net.minecraft.nbt.CompoundTag,T> load,java.util.function.Supplier<T> make,String name){return (T)m.computeIfAbsent(name,k->make.get());}}'''
STUB['net.minecraft.server.level.ServerLevel'] = STUB['net.minecraft.server.level.ServerLevel'].replace(
    'public int reads,', 'public net.minecraft.world.level.storage.DimensionDataStorage storage=new net.minecraft.world.level.storage.DimensionDataStorage();public net.minecraft.world.level.storage.DimensionDataStorage getDataStorage(){return storage;}public int reads,')
STUB[PACKAGE + '.CampaignRoadData'] = '''public class CampaignRoadData{public static final int ZONES=4;}'''
# the real CampaignProtection.locked asks CampaignCityLock first (live overworld); the double does just that
STUB[PACKAGE + '.CampaignProtection'] = '''public class CampaignProtection{public static boolean locked(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return CampaignCityLock.fixture(l,p);}}'''

HARNESS = r'''package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.campaign.city.*;
import net.minecraft.core.BlockPos;import net.minecraft.nbt.CompoundTag;
import java.util.*;
public class CityFixtureCheck {
 static int count;static void check(boolean ok,String why){count++;if(!ok)throw new AssertionError(why);}
 static String base(String id){return id==null?"":id.indexOf('[')<0?id:id.substring(0,id.indexOf('['));}
 static double noise(int x,int z,double scale,long seed){double fx=x/scale,fz=z/scale;int x0=(int)Math.floor(fx),z0=(int)Math.floor(fz);double tx=fx-x0,tz=fz-z0;tx=tx*tx*(3-2*tx);tz=tz*tz*(3-2*tz);
  double a=lat(x0,z0,seed),b=lat(x0+1,z0,seed),c=lat(x0,z0+1,seed),d=lat(x0+1,z0+1,seed);return (a+(b-a)*tx)*(1-tz)+(c+(d-c)*tx)*tz;}
 static double lat(int x,int z,long seed){long h=x*0x9E3779B97F4A7C15L^z*0xC2B2AE3D27D4EB4FL^seed;h^=h>>>29;h*=0xBF58476D1CE4E5B9L;h^=h>>>32;return (h&0xffff)/65535.0;}
 public static void main(String[] a) throws Exception {
  // the coast scene of city_checks (CityChecks.scenes, same noise): land about 70, lower near the shore, the sea bed at 50
  CityTerrain coast=new CityTerrain(){public int ground(int x,int z){double shore=575+10*Math.sin(z/20.0);return x>shore?50:70+(int)Math.round(2*noise(x,z,20,3))+(x>shore-8?-4:0);}
   public int water(int x,int z){return ground(x,z)<63?62:Integer.MIN_VALUE;}public int seaLevel(){return 63;}};
  CityPlan plan=CityPlanner.plan(coast,new CityParams(),512,512,Math.PI,1234);
  Set<Long> mod=new HashSet<>();
  plan.forEach((x,y,z,id)->{if(!id.startsWith("minecraft:"))mod.add(BlockPos.asLong(x,y,z));});
  CampaignCityWork w=new CampaignCityWork();w.unpack(plan);
  Set<Long> got=new HashSet<>();for(long f:w.fixtures)got.add(f);
  check(!mod.isEmpty()&&got.equals(mod)&&w.fixtures.length==mod.size(),"unpack lists exactly the plan's Create / CBC blocks ("+w.fixtures.length+" listed, "+mod.size()+" in the plan; "+String.join("; ",plan.log)+")");
  // CITY-5: the naval base's Create cranes are fixtures too (the gantry beam spans the dry dock)
  boolean naval=false;for(long f:w.fixtures){int fx=(int)(f>>38),fz=(int)(f<<26>>38);if(plan.dock.contains(CityPlan.cell(fx,fz)))naval=true;}
  check(!plan.dock.isEmpty()&&naval,"the naval base's crane over the dry dock is among the fixtures (dock "+plan.dock.size()+" cells)");
  // 2. the lock follows the city's state
  CampaignCityData cd=new CampaignCityData();boolean[] undoing=new boolean[CampaignCityData.SLOTS];
  cd.fixtures(2,w.fixtures);long one=w.fixtures[0];
  long plain=BlockPos.asLong(512,71,512);check(!mod.contains(plain),"a vanilla position to compare");
  cd.state[2]=CampaignCityData.SITED;boolean sited=cd.fixture(one,undoing,-1);
  cd.state[2]=CampaignCityData.BUILDING;boolean building=cd.fixture(one,undoing,-1),other=cd.fixture(plain,undoing,-1);
  cd.state[2]=CampaignCityData.BUILT;boolean built=cd.fixture(one,undoing,-1);
  undoing[2]=true;boolean during=cd.fixture(one,undoing,-1);undoing[2]=false;
  cd.state[2]=CampaignCityData.UNDONE;boolean undone=cd.fixture(one,undoing,-1);
  check(building&&built&&!other,"a fixture is locked while its city is building or built, and only the fixture ("+building+","+built+","+other+")");
  check(!sited&&!during&&!undone,"no lock before building, during undo or after it ("+sited+","+during+","+undone+")");
  // 3. save and load
  cd.state[2]=CampaignCityData.BUILT;cd.dirty=false;
  cd.fixtures(2,w.fixtures);check(!cd.dirty,"the same plan's fixtures again leave the data clean");
  CompoundTag t=cd.save(new CompoundTag());CampaignCityData back=CampaignCityData.load(t);
  check(back.fixtures[2].size()==w.fixtures.length&&back.fixture(one,undoing,-1),"the fixtures survive save and load ("+back.fixtures[2].size()+" of "+w.fixtures.length+")");
  t.getCompound("zone2").remove("fixtures");CampaignCityData old=CampaignCityData.load(t);
  check(old.fixtures[2].isEmpty()&&old.state[2]==CampaignCityData.BUILT,"a file from before the key reads no fixtures");
  // 5. follow-up 1: a fixture cell still holding earth when its city writes it gets its block (the city's own lock does not stop
  // its builder: the ground probe asks CampaignProtection.locked, which asks CampaignCityLock), and is locked once written
  net.minecraft.server.level.ServerLevel lv=new net.minecraft.server.level.ServerLevel();
  CampaignCityData live=CampaignCityData.get(lv);live.state[3]=CampaignCityData.BUILDING;live.fixtures(3,w.fixtures);
  long fx=w.fixtures[w.fixtures.length/2];   // a fixture that is not railway (RAIL-2: the railway is not locked)
  for(int q=0;q<w.fixtures.length;q++){long f=w.fixtures[(w.fixtures.length/2+q)%w.fixtures.length];if(!CityStation.railway(base(plan.get((int)(f>>38),(int)(f<<52>>52),(int)(f<<26>>38))))){fx=f;break;}}
  BlockPos at=new BlockPos((int)(fx>>38),(int)(fx<<52>>52),(int)(fx<<26>>38));
  lv.world.put(at,net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState());
  java.util.Map<String,net.minecraft.world.level.block.state.BlockState> st=new java.util.HashMap<>();
  java.util.function.IntFunction<net.minecraft.world.level.block.state.BlockState> stateOf=i->{String id=plan.palette.get(i);return st.computeIfAbsent(id,k->k.equals(CityPlan.AIR)?net.minecraft.world.level.block.Blocks.AIR.defaultBlockState():new net.minecraft.world.level.block.Block(k).defaultBlockState());};
  CampaignRoadGround ground=new CampaignRoadGround(lv);CampaignRoadJournal jr=new CampaignRoadJournal(103);boolean[] done={false};
  CampaignCityLock.writing=3;
  try{long chunk=net.minecraft.world.level.ChunkPos.asLong(at.getX()>>4,at.getZ()>>4);int guard=0;do{w.write(lv,jr,ground,chunk,4096,stateOf,done,new java.util.HashSet<>());}while(!done[0]&&guard++<1000);}
  finally{CampaignCityLock.writing=-1;}
  String wantId=plan.get(at.getX(),at.getY(),at.getZ());
  check(lv.getBlockState(at).getBlock().id.equals(wantId),"a fixture cell that still held earth is written by its own city ("+lv.getBlockState(at).getBlock().id+", want "+wantId+")");
  check(CampaignCityLock.fixture(lv,at),"once written (builder done) the fixture is locked");
  // RAIL-2: the station's track, station block and buffer stop are fixtures in the data (a town saved before RAIL-2 has them) but
  // not locked: a Create train is put together by right-clicking them
  long railAt=0;String railId=null;
  for(long f:w.fixtures){int qx=(int)(f>>38),qy=(int)(f<<52>>52),qz=(int)(f<<26>>38);String id=plan.get(qx,qy,qz);if(CityStation.railway(base(id))){railAt=f;railId=id;break;}}
  check(railId!=null,"the coastal town's station track is among its fixtures");
  BlockPos rp=new BlockPos((int)(railAt>>38),(int)(railAt<<52>>52),(int)(railAt<<26>>38));
  String railBase=base(railId);
  lv.world.put(rp,new net.minecraft.world.level.block.Block(railBase).defaultBlockState());
  check(live.fixture(railAt,new boolean[CampaignCityData.SLOTS],-1)&&!CampaignCityLock.fixture(lv,rp),"the railway is not locked: trains are put together on it ("+railBase+")");
  check(CityStation.railway("create:track_station")&&CityStation.railway("railways:track_spruce")&&CityStation.railway("create:track")&&CityStation.railway("railways:buffer")
   &&!CityStation.railway("create:metal_girder")&&!CityStation.railway("createbigcannons:cannon_mount")&&!CityStation.railway("minecraft:rail"),"railway ids: Create's and Steam 'n' Rails' track, the station, buffer stops; not girders or cannons");
  // 4. planner version: kept with the city; a building city is re-planned only by the version it began with
  CampaignCityData pv=new CampaignCityData();pv.state[1]=CampaignCityData.BUILDING;
  check(pv.planner[1]==CityPlanner.VERSION&&pv.replanAllowed(1),"a new city takes the current planner version");
  pv.planner[1]=38;boolean v38=pv.replanAllowed(1);   // CITY-32: a v38 town is planned again as it was (CityPlanner.forVersion)
  boolean older=true;for(int ver=39;ver<CityPlanner.VERSION;ver++){pv.planner[1]=ver;older&=pv.replanAllowed(1);}   // CITY-34..36: every version from v38 up is made again as it was (forVersion)
  check(CityPlanner.VERSION>=42&&v38&&older,"CITY-32..36: a town begun by planner v38..v"+(CityPlanner.VERSION-1)+" goes on building ("+v38+","+older+")");
  pv.planner[1]=37;boolean building2=pv.replanAllowed(1);
  pv.state[1]=CampaignCityData.BUILT;boolean built2=pv.replanAllowed(1);pv.state[1]=CampaignCityData.BUILDING;
  check(!building2&&built2,"a city begun by another planner version is not re-planned while building ("+building2+"); a built one needs no plan ("+built2+")");
  CompoundTag t2=pv.save(new CompoundTag());
  check(CampaignCityData.load(t2).planner[1]==37,"the planner version survives save and load");
  t2.getCompound("zone1").remove("planner");
  check(CampaignCityData.load(t2).planner[1]==CityPlanner.VERSION,"a file from before the key reads the current version");
  System.out.println("CityWork fixtures + CityData lock / NBT checks="+count+" PASS");
 }
}'''

MUTANTS = {
    'collect': ('CampaignCityWork', 'mod[i] = !p.palette.get(i).startsWith("minecraft:");', 'mod[i] = false;', 'exactly'),
    'state': ('CampaignCityData', '(state[z] == BUILDING || state[z] == BUILT) && ', '', 'no lock before'),
    'undoing': ('CampaignCityData', '!undoing[z] && ', '', 'no lock before'),
    'save': ('CampaignCityData', 'if (!fixtures[i].isEmpty()) c.putLongArray("fixtures", fixtures[i].toLongArray());', '', 'survive'),
    'self-lock': ('CampaignCityData', 'if (z != skip && (state', 'if ((state', 'written by its own city'),
    'replan': ('CampaignCityData', 'return state[zone] != BUILDING || CityPlanner.compatible(planner[zone]);', 'return true;', 'not re-planned'),
    'planner-save': ('CampaignCityData', 'c.putInt("planner", planner[i]);', '', 'planner version survives'),
    'rail-lock': ('CampaignCityLock', ' && !railway(l, pos);', ';', 'the railway is not locked'),
}


def run(mutant=None):
    cp = os.environ.get('VILLAGE_TEST_CLASSPATH', '')
    if not cp:
        print('SKIP: set VILLAGE_TEST_CLASSPATH (fastutil)')
        return None
    with tempfile.TemporaryDirectory(prefix='campaign-city-fixtures-') as tmp:
        tmp = Path(tmp)
        files = []
        for name, body in STUB.items():
            p = tmp / Path(name.replace('.', '/') + '.java'); p.parent.mkdir(parents=True, exist_ok=True); p.write_text('package ' + name.rsplit('.', 1)[0] + ';' + body); files.append(p)
        base = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
        for n in ('CampaignRoadGround', 'CampaignNatural', 'CampaignRoadJournal', 'CampaignFileWriter', 'CampaignCityWork', 'CampaignCityFelling', 'CampaignCityFellLevel', 'CampaignCityFellWorld', 'CampaignCityData', 'CampaignCityLock'):
            src = (base / (n + '.java')).read_text()
            if mutant and MUTANTS[mutant][0] == n:
                assert MUTANTS[mutant][1] in src, mutant
                src = src.replace(MUTANTS[mutant][1], MUTANTS[mutant][2])
            p = tmp / (n + '.java'); p.write_text(src); files.append(p)
        p = tmp / 'CityFixtureCheck.java'; p.write_text(HARNESS); files.append(p)
        files += sorted((base / 'road').glob('*.java')) + sorted((base / 'city').glob('*.java')) + sorted((base / 'rail').glob('*.java'))
        subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-cp', cp, '-d', str(tmp / 'classes'), *map(str, files)], check=True)
        res = str(ROOT / 'src/main/resources')                   # CITY-6 on: the house templates the planner reads
        return subprocess.run(['java', '-cp', str(tmp / 'classes') + os.pathsep + res + os.pathsep + cp, PACKAGE + '.CityFixtureCheck'], capture_output=True, text=True)


def main():
    r = run()
    if r is None: return 0
    sys.stdout.write(r.stdout); sys.stderr.write(r.stderr)
    if r.returncode != 0: return 1
    caught = 0
    for m, spec_ in MUTANTS.items():
        x = run(m)
        ok = x.returncode != 0 and spec_[3] in x.stderr
        print(('PASS' if ok else 'FAIL') + ' mutant caught: ' + m)
        caught += ok
    print('mutants caught %d/%d' % (caught, len(MUTANTS)))
    return 0 if caught == len(MUTANTS) else 1


if __name__ == '__main__':
    sys.exit(main())
