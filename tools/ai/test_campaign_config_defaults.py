#!/usr/bin/env python3
"""Campaign config, user 11-06 "加入到控制区里面自然刷新 默认开启": towns (cities) and the lines between them (rails) are on by
default and come by themselves in the control zones. Against the real CampaignConfig with a small NBT double (not a Forge runtime):
 1. a new config has cities 1, rails 1 and (user 11-06 again) roads 1; ground_ai stays off, as the user set it 10-31;
 2. a save from before cfg 3 (cities 0 was then the default: 0 could not be set) loads with both on; a save from before cfg 4
    (roads 0 since cfg 2 turned them off for every save) with roads on; ground_ai as saved;
 3. a cfg 4 save keeps an admin's cities 0 / rails 0 / roads 0; the save carries cfg_ver 10;
 4. the switches cities, rails, ground_ai take 0 and 1 and nothing else; rail_blocks_tick a whole number up to 4000.
Mutants must fail. Needs only a JDK."""
import os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = 'com.yourname.radaraddon.campaign'
NBT = '''package net.minecraft.nbt;
public class CompoundTag{final java.util.Map<String,Object> m=new java.util.LinkedHashMap<>();
public void putDouble(String k,double v){m.put(k,v);}public double getDouble(String k){Object o=m.get(k);return o instanceof Double d?d:0;}
public void putInt(String k,int v){m.put(k,v);}public int getInt(String k){Object o=m.get(k);return o instanceof Integer i?i:0;}
public boolean contains(String k){return m.containsKey(k);}public void remove(String k){m.remove(k);}}'''

HARNESS = r'''package com.yourname.radaraddon.campaign;
import net.minecraft.nbt.CompoundTag;
public class ConfigDefaultsCheck {
  static int checks;
  static void check(boolean ok,String what){checks++;if(!ok)throw new AssertionError(what);}
  public static void main(String[] a){
    CampaignConfig c=new CampaignConfig();
    check(c.get("cities")==1&&c.get("rails")==1,"a new config has towns and rails on ("+c.get("cities")+", "+c.get("rails")+")");
    check(c.get("roads")==1&&c.get("ground_ai")==0,"roads on by default (11-06), ground AI off (" + c.get("roads") + ")");
    // 2. a save from before cfg 3: every key written, cities at its old default 0, no rails key, roads turned on by the admin
    CompoundTag old=new CompoundTag();
    for(var e:CampaignConfig.DEFAULTS.entrySet())if(!e.getKey().equals("rails"))old.putDouble(e.getKey(),e.getValue());
    old.putDouble("cities",0);old.putDouble("roads",0);old.putDouble("ground_ai",0);old.putInt("cfg_ver",2);
    CampaignConfig o=new CampaignConfig();o.load(old);
    check(o.get("cities")==1&&o.get("rails")==1,"an old save loads with towns and rails on ("+o.get("cities")+", "+o.get("rails")+")");
    check(o.get("roads")==1&&o.get("ground_ai")==0,"an old save loads with its roads on, ground AI as saved (" + o.get("roads") + ")");
    // 3. a cfg 3 save keeps the admin's choice
    CampaignConfig off=new CampaignConfig();
    check(off.set("cities",0)&&off.set("rails",0)&&off.set("roads",0),"cities, rails and roads can be set back to 0");
    CompoundTag t=off.save();
    check(t.getInt("cfg_ver")==10,"the save carries cfg_ver 10 ("+t.getInt("cfg_ver")+")");
    CampaignConfig back=new CampaignConfig();back.load(t);
    check(back.get("cities")==0&&back.get("rails")==0&&back.get("roads")==0,"an admin's cities 0 / rails 0 / roads 0 survive save and load ("+back.get("cities")+", "+back.get("rails")+", "+back.get("roads")+")");
    // 4. the switches and the budget
    CampaignConfig s=new CampaignConfig();
    check(s.set("ground_ai",1)&&s.set("ground_ai",0)&&s.set("rails",1)&&s.set("cities",1),"the switches take 0 and 1");
    check(!s.set("rails",2)&&!s.set("cities",0.5)&&!s.set("ground_ai",3),"the switches take nothing else");
    check(s.set("rail_blocks_tick",400)&&!s.set("rail_blocks_tick",96.5)&&!s.set("rail_blocks_tick",4001),"rail_blocks_tick: a whole number up to 4000");
    t.putInt("cfg_ver",5);t.putDouble("vehicle_recovery",600);
    CampaignConfig migrated=new CampaignConfig();migrated.load(t);
    check(migrated.get("vehicle_recovery")==180,"old vehicle defaults migrate");
    t.putDouble("vehicle_recovery",90);migrated.load(t);
    check(migrated.get("vehicle_recovery")==90,"custom timer retained");
    System.out.println("CampaignConfig defaults checks="+checks+" PASS");
  }
}
'''

MUTANTS = {
    'default-off': ('Map.entry("cities",1d)', 'Map.entry("cities",0d)', 'a new config has towns'),
    'no-migrate': ('if(t.getInt("cfg_ver")<3){values.put("cities",1d);values.put("rails",1d);}', '', 'an old save loads'),
    'migrate-always': ('if(t.getInt("cfg_ver")<3){', 'if(t.getInt("cfg_ver")<99){', "admin's cities 0"),
    'roads-default-off': ('Map.entry("roads",1d)', 'Map.entry("roads",0d)', 'roads on by default'),
    'roads-no-migrate': ('if(t.getInt("cfg_ver")<4)values.put("roads",1d);', '', 'with its roads on'),
    'roads-migrate-always': ('if(t.getInt("cfg_ver")<4)values.put("roads",1d);', 'values.put("roads",1d);', "roads 0 survive"),
    'switch-zero': ('!SWITCHES.contains(key)&&', '', 'set back to 0'),
    'rails-range': ('(key.equals("roads")||SWITCHES.contains(key))&&(value>1||value!=Math.floor(value))', 'key.equals("roads")&&value>1', 'nothing else'),
}


def run(mutant=None):
    with tempfile.TemporaryDirectory(prefix='campaign-config-') as tmp:
        tmp = Path(tmp)
        (tmp / 'net/minecraft/nbt').mkdir(parents=True)
        (tmp / 'net/minecraft/nbt/CompoundTag.java').write_text(NBT)
        base = ROOT / 'src/main/java/com/yourname/radaraddon/campaign'
        files = [tmp / 'net/minecraft/nbt/CompoundTag.java']
        for n in ('CampaignConfig', 'PlayerAirFeel', 'CampaignKind'):
            src = (base / (n + '.java')).read_text(encoding='utf-8')
            if mutant and n == 'CampaignConfig':
                assert MUTANTS[mutant][0] in src, 'mutant ' + mutant + ': its pattern is stale'
                src = src.replace(MUTANTS[mutant][0], MUTANTS[mutant][1])
            p = tmp / (n + '.java'); p.write_text(src, encoding='utf-8'); files.append(p)
        p = tmp / 'ConfigDefaultsCheck.java'; p.write_text(HARNESS, encoding='utf-8'); files.append(p)
        subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', str(tmp / 'classes'), *map(str, files)], check=True)
        return subprocess.run(['java', '-cp', str(tmp / 'classes'), PACKAGE + '.ConfigDefaultsCheck'], capture_output=True, text=True)


def main():
    r = run()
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
            print('FAIL mutant survived: ' + m + '\n' + rm.stdout[-300:] + rm.stderr[-300:])
    print('mutants caught %d/%d' % (caught, len(MUTANTS)))
    return 0 if caught == len(MUTANTS) else 1


if __name__ == '__main__':
    sys.exit(main())
