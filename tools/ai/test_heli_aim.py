"""HA-2 生产入口替身 + 生产弹道/飞行内核。
先 gradlew.bat -I tools/ai/heli_aim_checks.gradle compileJava heliAimClasspath --offline。
python tools/ai/test_heli_aim.py [--before]
--before：用 bf51ea7c 的战区判定和旧固定点制导分支；同一误差断言必须失败。
边界：未模拟 VS/CBC 碰撞、MGS 与拖尾同 tick 的调度竞争；旧 AGM 数据是固定点分支隔离复现。
"""
from pathlib import Path
import os, re, subprocess, tempfile, sys
ROOT=Path(__file__).resolve().parents[2]
SRC=ROOT/'src/main/java/com/yourname/radaraddon'
BASE='bf51ea7c'
BEFORE='--before' in sys.argv

def read(p,old=False):
    if old:return subprocess.check_output(['git','show',f'{BASE}:src/main/java/com/yourname/radaraddon/{p}'],cwd=ROOT).decode('utf-8')
    return (SRC/p).read_text(encoding='utf-8')
def method(s,head):
    a=s.index(head);b=s.index('{',a);depth=0
    for k in range(b,len(s)):
        depth+=(s[k]=='{')-(s[k]=='}')
        if depth==0:return s[a:k+1]
    raise ValueError(head)
def simple(s):
    for name in ['ServerPlayer','FakePlayer','CampaignIntel','CampaignAiPilots','ForgeRegistries','ResourceLocation','SoundSource']:
        s=re.sub(r'(?:[a-zA-Z_][\w]*\.)+'+name+r'\b',name,s)
    return s

def main():
    jdk=Path(os.environ.get('JAVA_HOME','C:/Program Files/BellSoft/LibericaJDK-17'))/'bin'
    cpfile=ROOT/'build/tasklogs/heli-classpath.txt'
    if not cpfile.exists():raise SystemExit('先用 Gradle sourceSets.main.compileClasspath.asPath 写 build/tasklogs/heli-classpath.txt；不得用空桩替代生产数学类。')
    cp=str(ROOT/'build/classes/java/main')+os.pathsep+cpfile.read_text().strip()
    policy=read('campaign/CampaignAiPilots.java',BEFORE)
    if BEFORE:
        policy=method(policy,'public static boolean legalShip(')+'\n'+method(policy,'public static boolean legalPlayer(')+'''\npublic static boolean legalHeliPlayer(ServerLevel l,long sid,ServerPlayer p){return p.ship>0?legalShip(l,sid,p.ship):legalPlayer(l,sid,p);}'''
    else:policy=method(policy,'public static boolean legalHeliPlayer(')
    sense=read('ai/tac/HeliSense.java')
    sense='\n'.join(method(sense,h) for h in ['static java.util.List<GaTarget> campaign(', 'static GaTarget crew(', 'static GaTarget now('])
    # HA-2 tests AGM entry; HA-3's RK methods are exercised by test_air_strike_accuracy.
    weapons='final class HeliWeapons {'+method(read('ai/tac/HeliWeapons.java'),'static boolean agm(')+'}'
    template=(ROOT/'tools/ai/heli-aim-tests/HeliEntryChecks.java.txt').read_text(encoding='utf-8-sig')
    template=simple(template.replace('/* POLICY */',policy).replace('/* SENSE */',sense).replace('/* WEAPONS */',weapons).replace('/* GUNLAY */',method(read('ai/tac/GaWeapons.java'),'static Vec3 gunLay(')).replace('/* AIMGUN */',method(read('ai/tac/HeliPilot.java'),'private void aimGun(')))
    with tempfile.TemporaryDirectory(prefix='heli-aim-') as folder:
        dest=Path(folder);entry=dest/'HeliEntryChecks.java';entry.write_text(template,encoding='utf-8')
        math=ROOT/'tools/ai/heli-aim-tests/HeliAimChecks.java'
        numerical=['ai/tac/HeliAgmAim.java','ai/tac/HeliAgmGuidance.java','ai/tac/GaBallistics.java',
                   'ai/tac/TacV.java','ai/tac/TacPlanner.java','fleet/FleetAimCommand.java',
                   'flight/FlightKernelWork.java','flight/MissileFlightScale.java','MissileFlightProfiles.java',
                   'guidance/ProportionalNav.java','guidance/SeekerGLimit.java']
        compiled=subprocess.run([str(jdk/'javac.exe'),'-proc:none','-encoding','UTF-8','-cp',cp,'-d',folder,
                                 *[str(SRC/p) for p in numerical],str(entry),str(math)])
        if compiled.returncode:raise SystemExit(compiled.returncode)
        # Stub classes are confined to the default package; production packaged math classes load from build/classes.
        results=[]
        for cls in ['HeliEntryChecks','HeliAimChecks']:
            results.append(subprocess.run([str(jdk/'java.exe'),'-cp',folder+os.pathsep+cp,cls]+(['before'] if BEFORE else []),cwd=ROOT).returncode)
    # Shared weapon behaviours: exact baseline source hashes, not reimplemented assertions.
    unchanged=['ai/AiNoseGun.java','ai/AiHeliAgmLegacy.java','ai/AiHeliGunLegacy.java','ai/tac/GaSense.java','ai/tac/HeliPlanner.java','MissileFlightProfiles.java','flight/FlightKernelWork.java','flight/MissileTuning.java']
    for path in unchanged:
        # 0.1.5 upstream aero profiles changed; this feature must preserve them exactly.
        baseline = '698a09f9' if path == 'MissileFlightProfiles.java' else BASE
        expected=subprocess.check_output(['git','show',f'{baseline}:src/main/java/com/yourname/radaraddon/{path}'],cwd=ROOT).decode('utf-8')
        if read(path)!=expected:raise AssertionError('shared path changed: '+path)
    print('PASS shared weapon/core baseline unchanged',len(unchanged))
    pilot=read('ai/tac/HeliPilot.java',BEFORE)
    wiring='HeliWeapons.agm(' in pilot and 'gun.lay(lay)' in pilot and 'aimGun(ship, c)' in pilot and 'HeliSense.campaign(' in pilot
    print(('PASS' if wiring else 'FAIL')+' helicopter production wiring')
    raise SystemExit(0 if not any(results) and wiring else 1)
if __name__=='__main__':main()
