"""Offline regression of actual server drive code and the shipped turret housings. JDK 17, no game."""
from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from jar_ai_blueprint import read_nbt

ROOT = HERE.parents[2]
JAVA = ROOT / 'src/main/java/com/yourname/radaraddon'


def shell(model):
    path = ROOT / 'src/main/resources/data/radaraddon/ground_blueprints' / (model + '.nbt')
    root = read_nbt(path.read_bytes())[1]
    palette = root['palette'][1][1]
    boxes = [box[1] for box in root['gv'][1]['glue'][1][1]]

    def inside(p, box):
        return all(box[i] <= p[i] <= box[i + 3] for i in range(3))

    cells = set()
    for b in root['blocks'][1][1]:
        p = tuple(b['pos'][1][1])
        block = palette[b['state'][1]]['Name'][1]
        if not block.startswith('createbigcannons:') and any(inside(p, box) for box in boxes):
            cells.add(p)
    largest = 0
    while cells:
        stack = [cells.pop()]
        size = 0
        while stack:
            p = stack.pop()
            size += 1
            for i in range(3):
                for d in (-1, 1):
                    q = p[:i] + (p[i] + d,) + p[i + 1:]
                    if q in cells and any(inside(p, box) and inside(q, box) for box in boxes):
                        cells.remove(q)
                        stack.append(q)
        largest = max(largest, size)
    return largest


def main():
    profiles = {m: shell(m) for m in ('t72', 'n54', 'n90m', 'n1000')}
    print('connected non-CBC cells', profiles, flush=True)
    assert profiles == dict(t72=19, n54=41, n90m=61, n1000=437)
    ground = JAVA / 'ai/ground'
    files = [ground / 'gun' / (n + '.java') for n in ['GroundMountServo', 'GroundGunFrame', 'GroundGunSpec']]
    files += [ground / 'guards' / (n + '.java') for n in ['GroundGuardRules', 'GroundGuardReview']]
    files += [JAVA / 'rcws' / (n + '.java') for n in ['RcwsAimFrame', 'RcwsAimSolver', 'RcwsCrewServo', 'RcwsBallistics']]
    with tempfile.TemporaryDirectory() as temp:
        subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-proc:none', '-d', temp,
                        *files, *HERE.glob('*.java')], check=True)
        subprocess.run(['java', '-ea', '-cp', temp, 'com.yourname.radaraddon.ai.ground.guards.ArmorChecks'], check=True)


if __name__ == '__main__':
    main()
