"""HA-3/GA-B production maths + pool callback substitute. --before uses cbe769d2 and must FAIL.
Requires heli-classpath.txt (Forge classpath). No real VS/Forge event loop or collision claim.
"""
from pathlib import Path
import os, re, subprocess, tempfile, sys
ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT/'src/main/java/com/yourname/radaraddon'
BEFORE = '--before' in sys.argv
def read(p):
    if BEFORE:
        return subprocess.check_output(['git','show','cbe769d2:src/main/java/com/yourname/radaraddon/'+p],cwd=ROOT).decode('utf-8')
    return (SRC/p).read_text(encoding='utf-8')
def method(s, head):
    a=s.index(head); b=s.index('{',a); depth=0
    for k in range(b,len(s)):
        depth+=(s[k]=='{')-(s[k]=='}')
        if depth==0:return s[a:k+1]
def main():
    jdk=Path(os.environ.get('JAVA_HOME','C:/Program Files/BellSoft/LibericaJDK-17'))/'bin'
    cp=str(ROOT/'build/classes/java/main')+os.pathsep+(ROOT/'build/tasklogs/heli-classpath.txt').read_text().strip()
    with tempfile.TemporaryDirectory(prefix='air-strike-') as d:
        d=Path(d); files=[]
        for p in ['ai/tac/GaPlanner.java','ai/tac/GaPicture.java','ai/tac/GaBallistics.java']:
            f=d/Path(p).name; f.write_text(read(p),encoding='utf-8');files.append(str(f))
        files.extend(str(SRC/p) for p in ['ai/tac/GaBombGuide.java','ai/tac/GaFlightBook.java','munition/BombBallistics.java','munition/BombDrag.java','compat/taov/TaovFlightEnvelope.java'])
        guide=read('guidance/JdamGpsSteer.java')
        guide=guide.replace('package com.yourname.radaraddon.guidance;', 'package com.yourname.radaraddon.ai.tac;')
        guide=guide.replace('import net.minecraft.world.entity.Entity;', '')
        guide=guide.replace('com.yourname.radaraddon.bread.entity.Jdam2TansheEntity','ProbeBomb')
        guide=re.sub(r'\bEntity\b','ProbeBomb',guide).replace('public final class JdamGpsSteer','final class JdamGpsSteer')
        f=d/'JdamGpsSteer.java';f.write_text(guide,encoding='utf-8');files.append(str(f))
        old=subprocess.check_output(['git','show','cbe769d2:src/main/java/com/yourname/radaraddon/guidance/JdamGpsSteer.java'],cwd=ROOT).decode('utf-8')
        old=old.replace('package com.yourname.radaraddon.guidance;', 'package com.yourname.radaraddon.ai.tac;').replace('import net.minecraft.world.entity.Entity;', '')
        old=re.sub(r'\bEntity\b','ProbeBomb',old).replace('JdamGpsSteer','BaselineGpsSteer').replace('public final class','final class')
        f=d/'BaselineGpsSteer.java';f.write_text(old,encoding='utf-8');files.append(str(f))
        harness=(ROOT/'tools/ai/air-strike-tests/StrikeChecks.java.txt').read_text(encoding='utf-8')
        for path,marker in [('ai/tac/HeliDriver.java','/* POOL */'),('ai/tac/GaDriver.java','/* GA_POOL */')]:
            hd=read(path)
            pool=method(hd,'public static void returnedToPool(') if 'public static void returnedToPool(' in hd else 'public static void returnedToPool(long sid) {}'
            for a,b in [('com.yourname.radaraddon.arena.TaovAiBridge','Pool'),('net.minecraftforge.server.ServerLifecycleHooks','Lifecycle'),('com.yourname.radaraddon.compat.taov.TaovPilotOwner','Owner'),('com.yourname.radaraddon.compat.taov.TaovPilotAuthority','Authority'),('com.yourname.radaraddon.vs2.KinematicShipVelocity','Velocity')]:pool=pool.replace(a,b)
            harness=harness.replace(marker,pool)
        f=d/'StrikeChecks.java';f.write_text(harness,encoding='utf-8');files.append(str(f))
        compiled=subprocess.run([str(jdk/'javac.exe'),'-J-Duser.language=en','-encoding','UTF-8','-proc:none','-cp',cp,'-d',str(d),*files])
        if compiled.returncode:return compiled.returncode
        rc=subprocess.run([str(jdk/'java.exe'),'-cp',str(d)+os.pathsep+cp,'com.yourname.radaraddon.ai.tac.StrikeChecks',str(BEFORE).lower()]).returncode
        mixin=read('mixin/taov/MixinAIPoolArenaKeep.java')
        wiring=all(x in mixin for x in ['at = @At("RETURN")','ai.tac.HeliDriver','ai.tac.GaDriver','"returnedToPool"'])
        wiring=wiring and 'HeliWeapons.rocket(' in read('ai/tac/HeliPilot.java') and 'GaBallistics.solve(GaBallistics.POD' in read('ai/tac/HeliWeapons.java')
        print(('PASS' if wiring else 'FAIL')+' real pool/rocket entry wiring')
        return rc or (0 if wiring else 1)
if __name__=='__main__':sys.exit(main())
