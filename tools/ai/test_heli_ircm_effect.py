"""HELI-IRCM effect regression: real Java classes at controlled world boundaries.

Run with --jdk JDK_HOME or JAVA_HOME/PATH. All behavior mutations must compile
and then fail a Java assertion. --against-base demonstrates a behavior failure
in the fixed pre-effect IrSeekerFlight/CloseMissileCommand, not a missing API.
These are offline tests, not Forge compilation or in-game VS acceptance.
"""
import argparse
from pathlib import Path
import sys

from test_heli_ircm import java_tools
from fixtures import heli_ircm_effect_math as math_checks
from fixtures import heli_ircm_effect_guidance as guidance_checks
from fixtures import heli_ircm_effect_runtime as runtime_checks
from fixtures import heli_ircm_effect_world as world_checks

ROOT = Path(__file__).resolve().parents[2]
J = 'src/main/java/com/yourname/radaraddon/'


def changed(path, old, new):
    text = (ROOT / path).read_text(encoding='utf-8')
    if text.count(old) != 1:
        raise RuntimeError('mutation anchor must occur once: ' + path + ': ' + old)
    return {path: text.replace(old, new, 1)}


def mutations():
    math = J + 'heliircm/HeliIrcmMath.java'
    flight = J + 'guidance/ir/IrSeekerFlight.java'
    command = J + 'munition/runtime/CloseMissileCommand.java'
    runtime = J + 'munition/runtime/MunitionRuntime.java'
    # The expectation is a failed production behavior, never a compiler error.
    cases = [
        ('range changes from the authorized 300', math_checks, math, 'RANGE = 300.0', 'RANGE = 301.0'),
        ('offset doubles', math_checks, math, 'OFFSET = 48.0', 'OFFSET = 96.0'),
        ('head hemisphere reversed', math_checks, math, 'return delta.y <= 0.0;', 'return delta.y >= 0.0;'),
        ('wing points inward', math_checks, math, 'return side >= 0.0 &&', 'return side <= 0.0 &&'),
        ('wing lower blind zone removed', math_checks, math, 'Math.abs(delta.y) <=', 'delta.y <='),
        ('wing elevation narrowed by wrong trigonometry', math_checks, math, 'Math.tan(Math.toRadians(WINGTIP_ELEVATION_DEG))', 'Math.sin(Math.toRadians(WINGTIP_ELEVATION_DEG))'),
        ('UUID direction unstable across identities', math_checks, math, '(identity & 1L) == 0 ? OFFSET : -OFFSET', 'true ? OFFSET : -OFFSET'),
        ('ordinary effect hook removed', guidance_checks, flight,
         'aim=com.yourname.radaraddon.heliircm.HeliIrcmService.offsetAim(l,target,m.getUUID(),pos,aim,vel);', 'aim=aim;'),
        ('MEMORY accepted as TRACK', guidance_checks, flight, 's.outcome!=IrSeekerStep.TRACK', 's.outcome==IrSeekerStep.SEARCH'),
        ('remembered fuze identity replaces current target', guidance_checks, flight, 'Long.parseLong(s.key.substring(5))', 's.fuzeShip'),
        ('managed observe is biased before consume', guidance_checks, flight,
         'target!=0&&!com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(m)', 'target!=0'),
        ('consumer does not restore original command', guidance_checks, command,
         'record.command.guidance.set(original.x,original.y,original.z,true,Math.PI,expiry);', ';'),
        ('consumer renews observation timestamp', guidance_checks, command,
         'long now=level.getGameTime(),age=now-record.seekerTick;', 'long now=level.getGameTime(),age=now-record.seekerTick; record.seekerTick=now;'),
        ('consumer retains an expired observation', guidance_checks, command,
         'record.seekerTick==Long.MIN_VALUE||age<0||age>=5', 'record.seekerTick==Long.MIN_VALUE||age<0||age>=50'),
        ('consumer pollutes original observation', guidance_checks, command,
         'record.command.guidance.set(direction.x,direction.y,direction.z,true,Math.PI,expiry);',
         'record.command.guidance.set(direction.x,direction.y,direction.z,true,Math.PI,expiry); record.seekerObservation.copyFrom(record.command.guidance);'),
        ('consumer saves shifted target into seeker state', guidance_checks, command,
         'if(shifted==null||shifted.equals(aim))return;',
         'if(shifted==null||shifted.equals(aim))return; seeker.trackPoint=shifted; com.yourname.radaraddon.guidance.ir.IrSeekerStore.save(entity.getPersistentData(),seeker);'),
        ('physical runtime consumer hook removed', runtime_checks, runtime,
         'CloseMissileCommand.consumeIrcm(level,r);', ';'),
        ('physical runtime skips virtual representations', runtime_checks, runtime,
         'CloseMissileCommand.consumeIrcm(level,r);', 'if(!r.virtual)CloseMissileCommand.consumeIrcm(level,r);'),
    ]
    return [(name, module, changed(path, old, new)) for name, module, path, old, new in cases]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--jdk')
    parser.add_argument('--against-base', action='store_true')
    args = parser.parse_args()
    java, javac = java_tools(args.jdk)
    if args.against_base:
        guidance_checks.run_baseline(ROOT, java, javac)
        raise RuntimeError('old baseline unexpectedly passes the effect contract')
    for name, module in (('math', math_checks), ('guidance', guidance_checks), ('runtime', runtime_checks)):
        result = module.run(ROOT, java, javac)
        print(name + ': ' + result['output'], flush=True)
    result = world_checks.run(ROOT, java, javac)
    print('world: ' + result['summary'], flush=True)
    for mutant in result['mutants']:
        print('CAUGHT world:', mutant['name'], '->', mutant['assertion'], flush=True)
    caught = len(result['mutants'])
    try:
        guidance_checks.run_baseline(ROOT, java, javac)
    except AssertionError as error:
        if 'pre-effect TRACK retains original aim' not in str(error):
            raise
        print('PASS fixed 5a19ba0a baseline fails the new behavior contract', flush=True)
    else:
        raise RuntimeError('old baseline unexpectedly passes')
    own = mutations()
    for name, module, overrides in own:
        try:
            module.run(ROOT, java, javac, overrides)
        except AssertionError as error:
            caught += 1
            detail = next((line for line in str(error).splitlines() if 'AssertionError' in line), str(error).splitlines()[0])
            print('CAUGHT', name, '->', detail, flush=True)
        else:
            raise AssertionError('MUTANT SURVIVED: ' + name)
    print('PASS heli ircm effect; %d/%d behavior mutants caught' % (caught, len(own) + len(result['mutants'])))


if __name__ == '__main__':
    try:
        main()
    except (AssertionError, RuntimeError) as error:
        print('FAIL heli ircm effect:', error, file=sys.stderr)
        sys.exit(1)
