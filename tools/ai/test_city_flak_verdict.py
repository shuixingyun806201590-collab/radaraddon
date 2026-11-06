#!/usr/bin/env python3
"""PL-016 S4b diagnostics (integration 11-06 "城市防空不开火", no log line said why). Against the real CityFlakVerdict (pure):
 1. why: each reason in CampaignCityFlak's order (guns unknown, none, none built, taken, scenery town, main town not besieged or
    provoked, nobody near) and null when the town fires (the capital always; a main town besieged or provoked);
 2. due: the first line at once, then at most one a town every five minutes;
 3. line: "town N flak: guns X built Y, firing=是/否（原因）", the window's counts only when the town was active, the players near.
And a check of CampaignCityFlak's source (it needs Forge): targets through CampaignCiws.pickAir (a players' aircraft by TAOV's class
or flying), not the nearest hull of any kind then required to be of TAOV's class; a line only with a player near, through due().
Mutants must fail. Needs only a JDK."""
import os, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/city/CityFlakVerdict.java'
FLAK = ROOT / 'src/main/java/com/yourname/radaraddon/campaign/CampaignCityFlak.java'

HARNESS = r'''import com.yourname.radaraddon.campaign.city.CityFlakVerdict;
public class FlakVerdictCheck {
  static int checks;
  static void check(boolean ok,String what){checks++;if(!ok)throw new AssertionError(what);}
  static boolean has(String s,String part){return s!=null&&s.contains(part);}
  static String w(boolean known,int guns,int built,boolean taken,boolean capital,boolean main,boolean besieged,boolean provoked,boolean near){
    return CityFlakVerdict.why(known,guns,built,taken,capital,main,besieged,provoked,near);}
  public static void main(String[] a){
    // 1. the reasons in order, and when it fires
    check(w(true,20,20,false,true,false,false,false,true)==null,"the capital with a player near fires, besieged or not");
    check(w(true,8,8,false,false,true,true,false,true)==null&&w(true,8,8,false,false,true,false,true,true)==null,"a main town fires besieged or provoked");
    check(has(w(false,0,0,false,true,false,false,false,true),"查明"),"guns not known yet");
    check(has(w(true,0,0,false,true,false,false,false,true),"没有炮"),"a town with no gun");
    check(has(w(true,8,0,false,true,false,false,false,true),"没建成"),"guns not built yet");
    check(has(w(true,8,8,true,true,true,true,true,true),"占领"),"a town the players took never fires");
    check(has(w(true,8,8,false,false,false,true,true,true),"布景"),"a scenery town never fires, besieged or not");
    check(has(w(true,8,8,false,false,true,false,false,true),"没被围攻"),"a main town neither besieged nor provoked holds fire");
    check(has(w(true,20,20,false,true,false,false,false,false),"没有玩家"),"nobody near: no fire");
    // 2. at most one line a town every five minutes, the first at once
    check(CityFlakVerdict.due(123,Long.MIN_VALUE),"the first line is due at once");
    check(!CityFlakVerdict.due(1000+CityFlakVerdict.EVERY-1,1000)&&CityFlakVerdict.due(1000+CityFlakVerdict.EVERY,1000)&&CityFlakVerdict.EVERY==6000,"then one every five minutes (6000 ticks)");
    // 3. the line
    String off=CityFlakVerdict.line(1,20,20,"近处没有玩家",null,0,0,0);
    check(off.startsWith("town 1 flak: guns 20 built 20, firing=否（近处没有玩家）")&&!off.contains("开火 "),"a quiet town's line: no counts ("+off+")");
    String idle=CityFlakVerdict.line(4,8,8,"布景城镇",new int[CityFlakVerdict.N],1,1,0);
    check(!idle.contains("开火 ")&&idle.contains("近处玩家 1"),"a town that was not active has no counts ("+idle+")");
    int[] c=new int[CityFlakVerdict.N];c[CityFlakVerdict.STEPS]=1200;c[CityFlakVerdict.SHOT]=37;c[CityFlakVerdict.FAILED]=2;c[CityFlakVerdict.AIMED]=90;c[CityFlakVerdict.NO_AIR]=5000;c[CityFlakVerdict.LOW]=4;c[CityFlakVerdict.BLOCKED]=11;c[CityFlakVerdict.FRIENDLY]=3;
    String on=CityFlakVerdict.line(13,8,8,null,c,2,1,1);
    check(on.startsWith("town 13 flak: guns 8 built 8, firing=是")&&on.contains("开火 37 发")&&on.contains("没造出来 2")&&on.contains("有目标 90")&&on.contains("没有玩家飞机 5000")
        &&on.contains("太低 4")&&on.contains("被挡 11")&&on.contains("友方挡线 3")&&on.contains("近处玩家 2（不在载具里 1，创造/旁观不打 1）"),"an active town's line has its counts and players ("+on+")");
    System.out.println("CityFlakVerdict checks="+checks+" PASS");
  }
}
'''

MUTANTS = {
    'taken-fires': ('if (taken) return "已被玩家占领";\n', '', 'took never fires'),
    'scenery-fires': ('if (!capital && !main) return', 'if (false) return', 'scenery town never fires'),
    'provoked-ignored': ('if (!capital && !besieged && !provoked) return', 'if (!capital && !besieged) return', 'besieged or provoked'),
    'capital-waits': ('if (!capital && !besieged && !provoked) return', 'if (!besieged && !provoked) return', 'the capital with a player near fires'),
    'first-late': ('return last == Long.MIN_VALUE || now - last >= EVERY;', 'return now - last >= EVERY;', 'the first line is due'),
    'every-tick': ('return last == Long.MIN_VALUE || now - last >= EVERY;', 'return true;', 'one every five minutes'),
    'counts-always': ('if (c != null && c[STEPS] > 0)', 'if (c != null)', 'was not active has no counts'),
    'no-exempt': ('.append("，创造/旁观不打 ").append(exempt)', '', 'players ('),
}
# CampaignCityFlak needs Forge: checked in its source (the real file, and these mutants of it)
SOURCE_MUTANTS = {
    'pick-any-hull': ('CiwsVsTargeting.Aim a = CampaignCiws.pickAir(l, m, keep, range, x -> {', 'CiwsVsTargeting.Aim a = CampaignCiws.pickShip(l, m, keep, range); if (a == null) a = CampaignCiws.pickAir(l, m, keep, range, x -> {'),
    'log-every-town': ('if (near > 0 && CityFlakVerdict.due(now, LOGGED.getOrDefault(slot, Long.MIN_VALUE)))', 'if (CityFlakVerdict.due(now, LOGGED.getOrDefault(slot, Long.MIN_VALUE)))'),
    'never-logged': ('LOGGED.put(slot, now);', ''),
}


def flak_ok(src):
    """CampaignCityFlak targets through pickAir and logs a town's line only with a player near, at most every five minutes."""
    if 'CiwsVsTargeting.Aim a = CampaignCiws.pickAir(l, m, keep, range, x -> {' not in src or 'pickShip(' in src or 'a.aircraft()' in src:
        return 'the target is not the nearest players\' aircraft (pickAir)'
    if 'if (near > 0 && CityFlakVerdict.due(now, LOGGED.getOrDefault(slot, Long.MIN_VALUE)))' not in src or 'LOGGED.put(slot, now);' not in src:
        return 'a town\'s line is not limited to one every five minutes with a player near'
    if 'CityFlakVerdict.line(' not in src or 'c[CityFlakVerdict.SHOT]++' not in src or 'c[CityFlakVerdict.FAILED]++' not in src:
        return 'the line or its counts are missing'
    return None


def run(mutant=None):
    with tempfile.TemporaryDirectory(prefix='city-flak-verdict-') as tmp:
        tmp = Path(tmp)
        src = SRC.read_text(encoding='utf-8')
        if mutant:
            assert MUTANTS[mutant][0] in src, 'mutant ' + mutant + ': its pattern is stale'
            src = src.replace(MUTANTS[mutant][0], MUTANTS[mutant][1])
        p = tmp / 'com/yourname/radaraddon/campaign/city/CityFlakVerdict.java'; p.parent.mkdir(parents=True); p.write_text(src, encoding='utf-8')
        h = tmp / 'FlakVerdictCheck.java'; h.write_text(HARNESS, encoding='utf-8')
        subprocess.run(['javac', '-nowarn', '-encoding', 'UTF-8', '-d', str(tmp / 'classes'), str(p), str(h)], check=True)
        return subprocess.run(['java', '-Dfile.encoding=UTF-8', '-cp', str(tmp / 'classes'), 'FlakVerdictCheck'], capture_output=True, text=True, encoding='utf-8')


def main():
    r = run()
    sys.stdout.write(r.stdout); sys.stderr.write(r.stderr)
    if r.returncode != 0:
        print('FAIL production')
        return 1
    flak = FLAK.read_text(encoding='utf-8')
    why = flak_ok(flak)
    if why:
        print('FAIL CampaignCityFlak: ' + why)
        return 1
    print('PASS CampaignCityFlak targets players\' aircraft and logs a line a town every five minutes')
    caught = 0
    for m, (_, _, what) in MUTANTS.items():
        rm = run(m)
        ok = rm.returncode != 0 and (what is None or what in rm.stdout + rm.stderr)
        print(('PASS' if ok else 'FAIL') + ' mutant caught: ' + m + ('' if ok else '\n' + rm.stdout[-300:] + rm.stderr[-300:]))
        caught += ok
    for m, (a, b) in SOURCE_MUTANTS.items():
        assert a in flak, 'source mutant ' + m + ': its pattern is stale'
        ok = flak_ok(flak.replace(a, b)) is not None
        print(('PASS' if ok else 'FAIL') + ' mutant caught: ' + m)
        caught += ok
    total = len(MUTANTS) + len(SOURCE_MUTANTS)
    print('mutants caught %d/%d' % (caught, total))
    return 0 if caught == total else 1


if __name__ == '__main__':
    sys.exit(main())
