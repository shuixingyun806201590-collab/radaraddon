#!/usr/bin/env python3
"""PL-016 S4a (user 11-06 "城镇防空圈"): a town's air-defence guns in CampaignCityData (keys guns, gunState, gunSites, added).
Against the NBT / SavedData doubles of test_campaign_city_fixtures.py (not a Forge runtime test):
 1. a file from before S4a reads no guns (not known yet);
 2. guns (7 ints a gun: muzzle x, y, z, kind, id, site, on), how they are known and the sites put round a town survive save and load;
 3. the same guns again (a restart re-planning the same plan) leave the data clean; others mark it dirty;
 4. a malformed key is not read; a site given up forgets its guns.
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
public class CityGunsDataCheck {
  static int checks;
  static void check(boolean ok,String what){checks++;if(!ok)throw new AssertionError(what);}
  public static void main(String[] a){
    // 1. a file from before S4a
    CampaignCityData d0=new CampaignCityData();d0.state[5]=CampaignCityData.BUILT;d0.x[5]=100;d0.z[5]=200;d0.radius[5]=120;
    CompoundTag old=d0.save(new CompoundTag());
    CampaignCityData r0=CampaignCityData.load(old);
    check(r0.gunState[5]==CampaignCityData.GUNS_UNKNOWN&&r0.guns[5].length==0&&r0.gunSites[5].length==0,"a file from before S4a reads no guns");
    // 2. guns and sites through save and load
    CampaignCityData d=new CampaignCityData();d.state[7]=CampaignCityData.BUILT;d.x[7]=-500;d.z[7]=900;d.radius[7]=130;
    java.util.List<int[]> g=new java.util.ArrayList<>();
    g.add(new int[]{10,80,20,0,0});g.add(new int[]{40,78,-5,1,1});g.add(new int[]{41,78,-5,1,1});
    d.guns(7,CampaignCityData.GUNS_FOUND,g,new boolean[]{true,false,true});
    d.gunSites[7]=new int[]{0,10,20,72,707,707, 1,40,-5,72,-1000,0};
    CampaignCityData r=CampaignCityData.load(d.save(new CompoundTag()));
    int[] want={10,80,20,0,0,0,1, 40,78,-5,1,1,1,0, 41,78,-5,1,2,1,1};
    check(java.util.Arrays.equals(r.guns[7],want),"guns survive save and load, 7 ints a gun with its id and on ("+java.util.Arrays.toString(r.guns[7])+")");
    check(r.gunState[7]==CampaignCityData.GUNS_FOUND&&java.util.Arrays.equals(r.gunSites[7],d.gunSites[7]),"how they are known and the sites round the town survive");
    // 3. the same again leaves it clean
    r.dirty=false;r.guns(7,CampaignCityData.GUNS_FOUND,g,new boolean[]{true,false,true});
    check(!r.dirty,"the same guns again leave the data clean");
    r.guns(7,CampaignCityData.GUNS_FOUND,g,null);
    check(r.dirty&&r.guns[7][13]==1,"other guns mark it dirty");
    // 4. a malformed key; unsite forgets
    CompoundTag bad=d.save(new CompoundTag());bad.getCompound("zone7").putIntArray("guns",new int[]{1,2,3});
    check(CampaignCityData.load(bad).guns[7].length==0,"a malformed guns key is not read");
    r.unsite(7);
    check(r.gunState[7]==CampaignCityData.GUNS_UNKNOWN&&r.guns[7].length==0&&r.gunSites[7].length==0,"a site given up forgets its guns");
    System.out.println("CampaignCityData guns checks="+checks+" PASS");
  }
}
'''

MUTANTS = {
    'save-guns': ('if (gunState[i] != GUNS_UNKNOWN) { c.putInt("gunState", gunState[i]); c.putIntArray("guns", guns[i]); }', 'if (gunState[i] != GUNS_UNKNOWN) { c.putInt("gunState", gunState[i]); }', 'survive save and load'),
    'dirty-again': ('if (gunState[slot] == how && java.util.Arrays.equals(guns[slot], flat)) return;', '', 'leave the data clean'),
    'load-shape': ('if (g.length % GUN_INTS == 0 && gs.length % 6 == 0) {', 'if (true) {', 'malformed'),
    'unsite-keeps': ('        clearGuns(slot);\n', '', 'forgets its guns'),
}


def run(mutant=None):
    cp = os.environ.get('VILLAGE_TEST_CLASSPATH', '')
    if not cp:
        print('SKIP: set VILLAGE_TEST_CLASSPATH (fastutil)')
        return None
    with tempfile.TemporaryDirectory(prefix='campaign-city-guns-') as tmp:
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
        p = tmp / 'CityGunsDataCheck.java'; p.write_text(HARNESS); files.append(p)
        files += sorted((base / 'road').glob('*.java')) + sorted((base / 'city').glob('*.java')) + sorted((base / 'rail').glob('*.java'))
        subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-cp', cp, '-d', str(tmp / 'classes'), *map(str, files)], check=True)
        return subprocess.run(['java', '-cp', str(tmp / 'classes') + os.pathsep + cp, PACKAGE + '.CityGunsDataCheck'], capture_output=True, text=True)


def main():
    r = run()
    if r is None: return 0
    sys.stdout.write(r.stdout); sys.stderr.write(r.stderr)
    if r.returncode != 0: return 1
    caught = 0
    for m, spec_ in MUTANTS.items():
        x = run(m)
        ok = x.returncode != 0 and spec_[2] in x.stderr
        print(('PASS' if ok else 'FAIL') + ' mutant caught: ' + m)
        caught += ok
    print('mutants caught %d/%d' % (caught, len(MUTANTS)))
    return 0 if caught == len(MUTANTS) else 1


if __name__ == '__main__':
    sys.exit(main())
