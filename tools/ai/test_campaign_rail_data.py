#!/usr/bin/env python3
"""RAIL-2 part B (user 11-05 "还要包括对路和铁路的升级"): the inter-town lines' own file radaraddon_campaign_rails (CampaignRailData).
Against the NBT / SavedData doubles of test_campaign_city_fixtures.py (with ListTag and string keys; not a Forge runtime test):
 1. stations and lines (ends, state, frozen route, kept columns, built chunks, why) survive save and load; the next id too;
 2. on load a plan in hand (PLANNING) and a building line without its route are planned again (NONE); a building line keeps its route;
 3. a station belongs to the site it was recorded for (a town sited anew elsewhere has none until it is worked out again);
 4. linked: a line between two stations either way round, in any state (one undone or given up is not planned again);
 5. the frozen route (RailBuild's nodes, {x, z, h, y, move}) saved as buildLevelled takes it: after save and load the real
    RailPlanner.buildLevelled builds the very same track and earthworks (what a restart builds the line from).
Mutants must fail. Needs VILLAGE_TEST_CLASSPATH (fastutil)."""
import importlib.util, os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = 'com.yourname.radaraddon.campaign'
spec = importlib.util.spec_from_file_location('city_fixtures', ROOT / 'tools/ai/test_campaign_city_fixtures.py')
fx = importlib.util.module_from_spec(spec)
spec.loader.exec_module(fx)
STUB = {'net.minecraft.world.level.saveddata.SavedData': fx.STUB['net.minecraft.world.level.saveddata.SavedData'],
        'net.minecraft.server.level.ServerLevel': """public class ServerLevel {
          public ServerLevel getDataStorage(){return this;}
          public <T>T computeIfAbsent(java.util.function.Function<net.minecraft.nbt.CompoundTag,T> read,java.util.function.Supplier<T> make,String key){return make.get();}
        }"""}
# a superset of the fixtures' CompoundTag: string keys, key listing, lists of compounds
STUB['net.minecraft.nbt.Tag'] = '''public abstract class Tag{public static final int TAG_COMPOUND=10;}'''
STUB['net.minecraft.nbt.ListTag'] = '''public class ListTag extends Tag{final java.util.List<Tag> l=new java.util.ArrayList<>();
public boolean add(Tag t){return l.add(t);}public int size(){return l.size();}public CompoundTag getCompound(int i){Tag t=l.get(i);return t instanceof CompoundTag c?c:new CompoundTag();}}'''
STUB['net.minecraft.nbt.CompoundTag'] = '''public class CompoundTag extends Tag{final java.util.Map<String,Object> m=new java.util.LinkedHashMap<>();
public void putInt(String k,int v){m.put(k,v);}public int getInt(String k){Object o=m.get(k);return o instanceof Integer i?i:0;}
public void putLong(String k,long v){m.put(k,v);}public long getLong(String k){Object o=m.get(k);return o instanceof Long i?i:0;}
public void putIntArray(String k,int[] v){m.put(k,v.clone());}public int[] getIntArray(String k){Object o=m.get(k);return o instanceof int[] a?a.clone():new int[0];}
public void putLongArray(String k,long[] v){m.put(k,v.clone());}public long[] getLongArray(String k){Object o=m.get(k);return o instanceof long[] a?a.clone():new long[0];}
public void putString(String k,String v){m.put(k,v);}public String getString(String k){Object o=m.get(k);return o instanceof String s?s:"";}
public void put(String k,Tag v){m.put(k,v);}public CompoundTag getCompound(String k){Object o=m.get(k);return o instanceof CompoundTag c?c:new CompoundTag();}
public ListTag getList(String k,int type){Object o=m.get(k);return o instanceof ListTag l?l:new ListTag();}
public java.util.Set<String> getAllKeys(){return m.keySet();}
public boolean contains(String k){return m.containsKey(k);}public void remove(String k){m.remove(k);}}'''

HARNESS = r'''package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.campaign.rail.*;
import net.minecraft.nbt.CompoundTag;
import java.util.*;
public class RailDataCheck {
  static int checks;
  static void check(boolean ok,String what){checks++;if(!ok)throw new AssertionError(what);}
  static CampaignRailData.Station st(int sx,int sz,int x,int y,int z,int h){CampaignRailData.Station s=new CampaignRailData.Station();s.siteX=sx;s.siteZ=sz;s.x=x;s.y=y;s.z=z;s.h=h;return s;}
  static CampaignRailData.Line line(int id,int a,int b,int state,CampaignRailData.Station sa,CampaignRailData.Station sb){CampaignRailData.Line l=new CampaignRailData.Line();l.id=id;l.a=a;l.b=b;l.state=state;
    l.ends=new int[]{sa.x,sa.y,sa.z,sa.h,sb.x,sb.y,sb.z,sb.h};return l;}
  static boolean same(List<int[]> p,List<int[]> q){if(p.size()!=q.size())return false;for(int i=0;i<p.size();i++)if(!Arrays.equals(p.get(i),q.get(i)))return false;return true;}
  public static void main(String[] a){
    // a hilly strip: the line's earthworks cut and fill along it
    RailTerrain hills=new RailTerrain(){public int ground(int x,int z){return 64+(int)Math.round(6*Math.sin(x/37.0)+2*Math.cos(z/11.0));}public int water(int x,int z){return Integer.MIN_VALUE;}};
    RailParams p=new RailParams();p.track="railways:track_spruce";
    // a straight east at level 70, nodes 8 apart (move -1 first, then straights), as buildLevelled takes them {x, z, h, move, y}
    List<int[]> in=new ArrayList<>();for(int k=0;k<=24;k++)in.add(new int[]{100+8*k,40,0,k==0?-1:0,70});
    RailBuild b1=new RailPlanner(hills,p,null).buildLevelled(in);
    check(!b1.track.isEmpty()&&!b1.ops.isEmpty()&&b1.nodes.get(3)[3]==70,"the real planner builds the strip ("+b1.track.size()+" track, "+b1.ops.size()+" ops; RailBuild nodes {x, z, h, y, move})");
    // 1. stations and lines through save and load
    CampaignRailData d=new CampaignRailData();
    CampaignRailData.Station s1=st(500,600,620,71,600,0),s7=st(2500,-300,2380,66,-300,4),s9=st(-900,900,-900,80,1020,2);
    d.stations.put(1,s1);d.stations.put(7,s7);d.stations.put(9,s9);
    CampaignRailData.Line built=line(3,1,7,CampaignRailData.BUILDING,s1,s7);built.freeze(b1.nodes);built.blocked=new long[]{12345L,-678L};built.done.add(77L);built.done.add(-88L);built.why="沿线 2 列";
    CampaignRailData.Line planning=line(4,7,9,CampaignRailData.PLANNING,s7,s9);
    CampaignRailData.Line bare=line(5,1,9,CampaignRailData.BUILDING,s1,s9);
    CampaignRailData.Line undone=line(6,9,1,CampaignRailData.UNDONE,s9,s1);undone.why="已拆除";
    d.lines.add(built);d.lines.add(planning);d.lines.add(bare);d.lines.add(undone);d.nextId=7;
    CampaignRailData back=CampaignRailData.load(d.save(new CompoundTag()));
    CampaignRailData.Station r7=back.stations.get(7);
    check(back.stations.size()==3&&r7!=null&&r7.siteX==2500&&r7.siteZ==-300&&r7.x==2380&&r7.y==66&&r7.z==-300&&r7.h==4,"the stations survive save and load");
    CampaignRailData.Line rb=back.line(3);
    check(rb!=null&&rb.a==1&&rb.b==7&&rb.state==CampaignRailData.BUILDING&&Arrays.equals(rb.ends,built.ends)&&Arrays.equals(rb.nodes,built.nodes)
      &&Arrays.equals(rb.blocked,built.blocked)&&rb.done.equals(built.done)&&rb.why.equals("沿线 2 列"),"a building line survives save and load (ends, route, kept columns, built chunks, why)");
    check(back.nextId==7&&back.lines.size()==4,"the next id and every line survive ("+back.nextId+", "+back.lines.size()+")");
    // 2. what a restart plans again
    check(back.line(4).state==CampaignRailData.NONE,"a plan in hand is not saved: planned again ("+back.line(4).state+")");
    check(back.line(5).state==CampaignRailData.NONE,"a building line without its route plans again ("+back.line(5).state+")");
    check(back.line(6).state==CampaignRailData.UNDONE&&back.line(6).why.equals("已拆除"),"an undone line stays undone");
    CompoundTag noNext=d.save(new CompoundTag());noNext.remove("next");
    check(CampaignRailData.load(noNext).nextId==7,"the next id comes after every line's id even without its key");
    check(CampaignRailData.load(new CompoundTag()).lines.isEmpty(),"an empty file reads no lines");
    // 3. a station belongs to its site
    check(back.station(7,2500,-300)!=null&&back.station(7,2600,-300)==null&&back.station(8,0,0)==null,"a station belongs to the site it was recorded for, not another site of that place");
    // 4. linked, either way round, in any state; other stations not
    CampaignRailData.Station s1b=st(500,600,620,71,600,0);
    check(back.linked(back.stations.get(1),back.stations.get(7))&&back.linked(back.stations.get(7),s1b),"linked either way round");
    check(back.linked(back.stations.get(1),back.stations.get(9)),"a line undone by an OP (or given up) still links its two stations: not planned again");
    CampaignRailData.Station moved=st(510,600,630,71,600,0);
    check(!back.linked(moved,back.stations.get(7)),"a town sited anew (another station) is not linked by the old line");
    // 5. the frozen route builds the same line after save and load
    RailBuild b2;String err="";
    try{b2=new RailPlanner(hills,p,null).buildLevelled(rb.route());}catch(Throwable e){b2=null;err=e.toString();}   // a route read back wrong may not build at all
    check(b2!=null&&same(b1.track,b2.track)&&same(b1.ops,b2.ops)&&b1.curves.size()==b2.curves.size()&&b1.length==b2.length,"after save and load the frozen route builds the very same track and earthworks ("+(b2==null?err:b2.track.size()+" track, "+b2.ops.size()+" ops")+")");
    check(same(CampaignRailData.levelled(b1.nodes),rb.route()),"the route is kept as buildLevelled takes it {x, z, h, move, y}");
    System.out.println("CampaignRailData checks="+checks+" PASS");
  }
}
'''

MUTANTS = {
    'planning-kept': ('if (ln.state == PLANNING) ln.state = NONE;', '', 'a plan in hand'),
    'bare-kept': ('if (ln.state == BUILDING && ln.nodes.length == 0) ln.state = NONE;', '', 'without its route'),
    'done-save': ('c.putLongArray("done", done);', '', 'survives save and load'),
    'next-id': ('d.nextId = Math.max(d.nextId, ln.id + 1);', '', 'next id'),
    'station-site': ('return s != null && s.siteX == siteX && s.siteZ == siteZ ? s : null;', 'return s;', 'belongs to the site'),
    'linked-one-way': ('if (ends(sa, sb, ln) || ends(sb, sa, ln)) return true;', 'if (ends(sa, sb, ln)) return true;', 'either way round'),
    'route-order': ('out.add(new int[]{nodes[i], nodes[i + 1], nodes[i + 2], nodes[i + 3], nodes[i + 4]});', 'out.add(new int[]{nodes[i], nodes[i + 1], nodes[i + 2], nodes[i + 4], nodes[i + 3]});', 'very same track'),
}


def run(mutant=None):
    cp = os.environ.get('VILLAGE_TEST_CLASSPATH', '')
    if not cp:
        print('SKIP: set VILLAGE_TEST_CLASSPATH (fastutil)')
        return None
    with tempfile.TemporaryDirectory(prefix='campaign-rail-data-') as tmp:
        tmp = Path(tmp)
        files = []
        for name, body in STUB.items():
            p = tmp / Path(name.replace('.', '/') + '.java'); p.parent.mkdir(parents=True, exist_ok=True); p.write_text('package ' + name.rsplit('.', 1)[0] + ';' + body); files.append(p)
        base = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
        for n in ('CampaignRailData',):
            src = (base / (n + '.java')).read_text()
            if mutant and n == 'CampaignRailData':
                assert MUTANTS[mutant][0] in src, 'mutant ' + mutant + ': its pattern is stale'
                src = src.replace(MUTANTS[mutant][0], MUTANTS[mutant][1])
            p = tmp / (n + '.java'); p.write_text(src); files.append(p)
        p = tmp / 'RailDataCheck.java'; lines=(base / 'CampaignRailLines.java').read_text(encoding='utf8')
        def method(name):
            start=lines.index("    private static "+name+"(")
            return lines[start:lines.index("\n    }",start)+6]
        network = """
  static final int MAX_LINES=48,LINE_MAX=24000;
  static class CampaignCityData {
    static final int BUILT=4,SLOTS=4;
    int[] x={0,1000,6500,7500}, z=new int[4], state={4,4,4,4};
  }
  static class RadarAddonMod { static final RadarAddonMod LOGGER=new RadarAddonMod();void info(String msg,Object... values){} }
  static void networkCheck(){
    var city=new CampaignCityData();
    var rd=new CampaignRailData();
    for(int i=0;i<4;i++)rd.stations.put(i,st(city.x[i],0,city.x[i],71,0,0));
    for(int i=0;i<5;i++)newLines(null,city,rd);
    check(rd.lines.size()==3,"four towns in two groups connected by three lines");
    var bridge=rd.lines.get(2);
    check(bridge.a==1 && bridge.b==2,"nearest bridge across 5500 blocks");
    bridge.state=CampaignRailData.FAILED;
    newLines(null,city,rd);
    check(rd.lines.size()==4 && rd.lines.get(3).a!=1,"failed pair bypassed");
  }
""" + method("boolean current") + method("void newLines")
        harness=HARNESS
        if not mutant:
            harness=harness.replace("  static int checks;", "  static int checks;"+network).replace("main(String[] a){","main(String[] a){networkCheck();").replace("import java.util.*;", "import java.util.*; import net.minecraft.server.level.ServerLevel;")
        p.write_text(harness); files.append(p)
        files += sorted((base / 'rail').glob('*.java'))
        subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-cp', cp, '-d', str(tmp / 'classes'), *map(str, files)], check=True)
        res = str(ROOT / 'src/main/resources')
        return subprocess.run(['java', '-Xmx512m', '-cp', str(tmp / 'classes') + os.pathsep + res + os.pathsep + cp, PACKAGE + '.RailDataCheck'], capture_output=True, text=True)


def main():
    r = run()
    if r is None:
        return 0
    sys.stdout.write(r.stdout); sys.stderr.write(r.stderr)
    if r.returncode != 0:
        print('FAIL production')
        return 1
    caught = 0
    for m, (_, _, why) in MUTANTS.items():
        rm = run(m)
        if rm.returncode != 0 and why in (rm.stdout + rm.stderr):
            caught += 1
            print('PASS mutant caught: ' + m)
        else:
            print('FAIL mutant survived: ' + m + '\n' + rm.stdout[-400:] + rm.stderr[-400:])
    print('mutants caught %d/%d' % (caught, len(MUTANTS)))
    return 0 if caught == len(MUTANTS) else 1


if __name__ == '__main__':
    sys.exit(main())
