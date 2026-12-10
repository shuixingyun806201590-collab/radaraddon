"""Independent real-MC asymmetric rain surface regression; no production edits."""
from pathlib import Path
import argparse
import hashlib
import json
import subprocess

ROOT = Path(__file__).resolve().parents[5]
HERE = Path(__file__).resolve().parent
parser = argparse.ArgumentParser()
parser.add_argument('--output', type=Path, required=True)
parser.add_argument('--fixture-classes', type=Path, default=HERE / 'java/classes')
parser.add_argument('--classpath', type=Path, default=Path('/workspace/scratch/9486b68cb995/far-objects-client-runtime/classpath.txt'))
parser.add_argument('--jdk', type=Path, default=Path('/workspace/scratch/723b5641ed0e/weather-build-runtime/jdk-17.0.21.1+2'))
args = parser.parse_args()
args.output.mkdir(parents=True, exist_ok=True)
classes = args.output / 'classes'
classes.mkdir(exist_ok=True)
empty_sourcepath = args.output / 'empty-sourcepath'
empty_sourcepath.mkdir(exist_ok=True)
cp = str(args.fixture_classes) + ':' + args.classpath.read_text().strip()
sources = [ROOT / 'src/main/java/com/yourname/radaraddon/weather/client' / f'{name}.java' for name in ('RainSurface', 'RainSurfaceView')]
command = [str(args.jdk / 'bin/javac'), '--release', '17', '-encoding', 'UTF-8', '-sourcepath', str(empty_sourcepath), '-cp', cp, '-d', str(classes), *map(str, sources), str(HERE / 'RainSurfaceReviewProbe.java')]
compiled = subprocess.run(command, text=True, capture_output=True)
(args.output / 'compile.txt').write_text(compiled.stdout + compiled.stderr)
if compiled.returncode:
    print(compiled.stdout + compiled.stderr)
    raise SystemExit(compiled.returncode)
result = subprocess.run([str(args.jdk / 'bin/java'), '-cp', str(classes) + ':' + cp, 'com.yourname.radaraddon.weather.client.RainSurfaceReviewProbe'], text=True, capture_output=True)
(args.output / 'result.txt').write_text(result.stdout + result.stderr)
(args.output / 'identity.json').write_text(json.dumps({'sources': {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in sources}, 'compile_exit': compiled.returncode, 'probe_exit': result.returncode, 'scope': 'Real production RainSurface/RainSurfaceView and official MC block/shape APIs. Controlled ClientLevel/LevelChunk from existing fixture, independent AABB oracle. Not live Forge.'}, indent=2) + '\n')
print(result.stdout + result.stderr)
print(f'compile_exit={compiled.returncode} probe_exit={result.returncode}')
raise SystemExit(result.returncode)
