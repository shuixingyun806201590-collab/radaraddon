#!/usr/bin/env python3
"""CITY-31 (user 11-05 "开始做自动刷出了"): up to six towns a zone, in CampaignCityData's 24 places (place i in zone i % 4). Against
the NBT / SavedData doubles of test_campaign_city_fixtures.py (not a Forge runtime test):
 1. an older file (zone0..zone3 only, no own key) reads into places 0..3 as it was, places 4..23 empty;
 2. all 24 places, the own key among them, survive save and load;
 3. zoneOf, freeSlot (a zone's quota; an undone place is never taken again), reject (the site remembered in its zone's list);
 4. (user log 11-06: towns 4..23 sited, the player at their centre, never prepared) the build tick serves every place: turn(now, k)
    over k = 0..23 is each place once, and CampaignCities.build loops over SLOTS through turn (a check of its source).
Mutants must fail. Needs VILLAGE_TEST_CLASSPATH (fastutil)."""
import importlib.util, os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = 'com.yourname.radaraddon.campaign'
spec = importlib.util.spec_from_file_location('city_fixtures', ROOT / 'tools/ai/test_campaign_city_fixtures.py')
fx = importlib.util.module_from_spec(spec)
spec.loader.exec_module(fx)
STUB = dict(fx.STUB)

HARNESS = r'''package com.yourname.radaraddon.campaign;
import net.minecraft.nbt.CompoundTag;
public class CitySlotsCheck {
  static int checks;
  static void check(boolean ok,String what){checks++;if(!ok)throw new AssertionError(what);}
  public static void main(String[] a){
    check(CampaignCityData.SLOTS==24&&CampaignCityData.PER_ZONE==6,"24 places, six a zone");
    // 1. a file from before CITY-31: one city a zone, keys zone0..3, no own key
    CompoundTag old=new CompoundTag();
    for(int z=0;z<4;z++){CompoundTag c=new CompoundTag();c.putInt("x",1000*z+7);c.putInt("z",-500*z-3);c.putInt("radius",120+z);c.putLong("seed",99L*z);c.putInt("state",z==0?CampaignCityData.BUILT:CampaignCityData.SITED);c.putInt("ex",1000*z);c.putInt("ey",70);c.putInt("ez",-500*z);old.put("zone"+z,c);}
    old.putIntArray("rejected2",new int[]{11,22});
    CampaignCityData d=CampaignCityData.load(old);
    boolean same=true;
    for(int z=0;z<4;z++)same&=d.x[z]==1000*z+7&&d.z[z]==-500*z-3&&d.radius[z]==120+z&&d.seed[z]==99L*z&&d.state[z]==(z==0?CampaignCityData.BUILT:CampaignCityData.SITED)&&d.ex[z]==1000*z&&!d.own[z];
    boolean empty=true;for(int s=4;s<CampaignCityData.SLOTS;s++)empty&=d.state[s]==CampaignCityData.NONE;
    check(same&&empty&&d.rejected[2].length==2,"an older file reads into places 0..3 as it was, the others empty ("+same+", "+empty+")");
    // 2. all 24 places, own among them, through save and load
    CampaignCityData all=new CampaignCityData();
    for(int s=0;s<CampaignCityData.SLOTS;s++){all.x[s]=s*37;all.z[s]=-s*41;all.radius[s]=120+s;all.seed[s]=s*7L;all.state[s]=s%3==0?CampaignCityData.BUILT:CampaignCityData.SITED;all.ex[s]=s;all.ey[s]=60+s;all.ez[s]=-s;all.own[s]=s%2==1;}
    CampaignCityData back=CampaignCityData.load(all.save(new CompoundTag()));
    boolean kept=true;
    for(int s=0;s<CampaignCityData.SLOTS;s++)kept&=back.x[s]==s*37&&back.z[s]==-s*41&&back.radius[s]==120+s&&back.state[s]==all.state[s]&&back.ey[s]==60+s&&back.own[s]==(s%2==1);
    check(kept,"all 24 places and their own way in survive save and load");
    // 3. the places of a zone; its quota; an undone place stays undone; a rejected site is remembered in its zone
    check(CampaignCityData.zoneOf(13)==1&&CampaignCityData.zoneOf(4)==0&&CampaignCityData.zoneOf(23)==3,"place i lies in zone i % 4");
    CampaignCityData q=new CampaignCityData();
    q.state[1]=CampaignCityData.BUILT;q.state[5]=CampaignCityData.SITED;q.state[9]=CampaignCityData.UNDONE;
    check(q.freeSlot(1,6)==13,"the first free place of zone 1 is 13 (9 was undone: not taken again) ("+q.freeSlot(1,6)+")");
    check(q.freeSlot(1,2)==-1&&q.freeSlot(1,3)==13,"a zone at its quota has no free place ("+q.freeSlot(1,2)+", "+q.freeSlot(1,3)+")");
    q.x[5]=321;q.z[5]=-654;q.own[5]=true;boolean rej;
    try{q.reject(5);rej=q.state[5]==CampaignCityData.NONE&&!q.own[5]&&q.rejected[1].length==2&&q.rejected[1][0]==321&&q.rejected[1][1]==-654;}catch(RuntimeException e){rej=false;}
    check(rej,"a rejected place is freed, its site remembered in its zone's list");
    // 4. the build tick's order: every place once a tick, whatever the time
    boolean every=true;
    for(long now:new long[]{0,1,5,23,24,1234567,-7}){boolean[] seen=new boolean[CampaignCityData.SLOTS];int n=0;
      for(int k=0;k<CampaignCityData.SLOTS;k++){int s=CampaignCityData.turn(now,k);if(s>=0&&s<seen.length&&!seen[s]){seen[s]=true;n++;}}
      every&=n==CampaignCityData.SLOTS;}
    check(every&&CampaignCityData.turn(5,0)!=CampaignCityData.turn(6,0),"the build tick serves every place once, the first turning with the time");
    System.out.println("CampaignCityData places checks="+checks+" PASS");
  }
}
'''

MUTANTS = {
    'load-four': ('for (int i = 0; i < SLOTS; i++) {\n            if (!t.contains("zone" + i)) continue;', 'for (int i = 0; i < ZONES; i++) {\n            if (!t.contains("zone" + i)) continue;', 'survive save and load'),
    'own-save': ('if (own[i]) c.putInt("own", 1);', '', 'survive save and load'),
    'undone-reuse': ('if (state[s] == NONE) { if (free < 0) free = s; } else if (state[s] != UNDONE) used++;', 'if (state[s] == NONE || state[s] == UNDONE) { if (free < 0) free = s; } else used++;', 'not taken again'),
    'turn-zones': ('return (int) Math.floorMod(now + k, (long) SLOTS);', 'return (int) Math.floorMod(now + k, (long) ZONES);', 'serves every place'),
    'reject-place': ('        int zone = zoneOf(slot);\n        int[] r = java.util.Arrays.copyOf(rejected[zone]', '        int zone = slot;\n        int[] r = java.util.Arrays.copyOf(rejected[zone]', 'remembered in its zone'),
}

# CampaignCities.build needs Forge: its loop is checked in its source (the real file, and these mutants of it)
SOURCE_MUTANTS = {
    'build-four': ('k < CampaignCityData.SLOTS && budget > 0', 'k < ZONES && budget > 0'),
    'build-modulo': ('int slot = CampaignCityData.turn(l.getGameTime(), k);', 'int slot = (int) ((l.getGameTime() + k) % ZONES);'),
}


def build_loop_ok(src):
    """The body of CampaignCities.build loops k over CampaignCityData.SLOTS and ticks CampaignCityData.turn(time, k)."""
    at = src.find('public static void build(TickEvent.LevelTickEvent e)')
    if at < 0: return 'build() not found'
    body = src[at:src.find('\n    }\n', at)]
    if 'for (int k = 0; k < CampaignCityData.SLOTS && budget > 0; k++)' not in body: return 'the build loop does not run over every place'
    if 'CampaignCityData.turn(l.getGameTime(), k)' not in body or '% ZONES' in body: return 'the build loop does not tick the place turn() gives'
    if 'CampaignCityBuild.tick(l, d, cd, slot, budget)' not in body: return 'the build loop does not tick that place'
    return None


def run(mutant=None):
    cp = os.environ.get('VILLAGE_TEST_CLASSPATH', '')
    if not cp:
        print('SKIP: set VILLAGE_TEST_CLASSPATH (fastutil)')
        return None
    with tempfile.TemporaryDirectory(prefix='campaign-city-slots-') as tmp:
        tmp = Path(tmp)
        files = []
        for name, body in STUB.items():
            p = tmp / Path(name.replace('.', '/') + '.java'); p.parent.mkdir(parents=True, exist_ok=True); p.write_text('package ' + name.rsplit('.', 1)[0] + ';' + body); files.append(p)
        base = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
        for n in ('CampaignRoadGround', 'CampaignNatural', 'CampaignRoadJournal', 'CampaignFileWriter', 'CampaignCityWork', 'CampaignCityFelling', 'CampaignCityFellLevel', 'CampaignCityFellWorld', 'CampaignCityData', 'CampaignCityLock'):
            src = (base / (n + '.java')).read_text()
            if mutant and n == 'CampaignCityData':
                assert MUTANTS[mutant][0] in src, 'mutant ' + mutant + ': its pattern is stale'
                src = src.replace(MUTANTS[mutant][0], MUTANTS[mutant][1])
            p = tmp / (n + '.java'); p.write_text(src); files.append(p)
        p = tmp / 'CitySlotsCheck.java'; p.write_text(HARNESS); files.append(p)
        files += sorted((base / 'road').glob('*.java')) + sorted((base / 'city').glob('*.java')) + sorted((base / 'rail').glob('*.java'))
        subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-cp', cp, '-d', str(tmp / 'classes'), *map(str, files)], check=True)
        return subprocess.run(['java', '-cp', str(tmp / 'classes') + os.pathsep + cp, PACKAGE + '.CitySlotsCheck'], capture_output=True, text=True)


def main():
    r = run()
    if r is None: return 0
    sys.stdout.write(r.stdout); sys.stderr.write(r.stderr)
    if r.returncode != 0: return 1
    cities = (ROOT / 'src/main/java/com/yourname/radaraddon/campaign/CampaignCities.java').read_text(encoding='utf-8')
    why = build_loop_ok(cities)
    if why:
        print('FAIL CampaignCities.build: ' + why)
        return 1
    print('PASS CampaignCities.build ticks every place')
    caught = 0
    for m, (a, b) in SOURCE_MUTANTS.items():
        assert a in cities, 'source mutant ' + m + ': its pattern is stale'
        ok = build_loop_ok(cities.replace(a, b)) is not None
        print(('PASS' if ok else 'FAIL') + ' mutant caught: ' + m)
        caught += ok
    for m, spec_ in MUTANTS.items():
        x = run(m)
        ok = x.returncode != 0 and spec_[2] in x.stderr
        print(('PASS' if ok else 'FAIL') + ' mutant caught: ' + m)
        caught += ok
    total = len(MUTANTS) + len(SOURCE_MUTANTS)
    print('mutants caught %d/%d' % (caught, total))
    return 0 if caught == total else 1


if __name__ == '__main__':
    sys.exit(main())
