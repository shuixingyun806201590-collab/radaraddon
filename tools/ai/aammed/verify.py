"""Check the probe's markers and original PNGs. Human review still required."""
from hashlib import sha256
from pathlib import Path
import re
import struct
import sys

if len(sys.argv) != 2:
    raise SystemExit('python -B tools/ai/aammed/verify.py <task directory>')
folder = Path(sys.argv[1]).resolve(strict=True)
task = folder.name
shots = folder / (task + '-screenshots')
log = (folder / (task + '.log')).read_text('utf-8', errors='replace')
views = re.findall(r'"(\d\d-[a-z-]+)"', Path(__file__).with_name('MediumProbe.java').read_text('utf-8'))
errors = []
if len(set(views)) != 10 or re.findall(r'MEDPROBE_SHOT ([\w-]+)\.png', log) != views:
    errors.append('Incomplete or out-of-order screenshot sequence')
if log.count('MEDPROBE_START client=') != 1 or log.count('MEDPROBE_DONE PASS') != 1:
    errors.append('Expected one client and a completed probe')
errors.extend(line for line in log.splitlines() if 'MEDPROBE_FAIL' in line)
hashes = set()
for view in views:
    path = shots / (view + '.png')
    if not path.is_file():
        errors.append('Missing ' + path.name)
        continue
    data = path.read_bytes()
    if not (data.startswith(b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR' + struct.pack('>II', 1280, 720))
            and data.endswith(b'IEND\xaeB\x60\x82')):
        errors.append('Invalid 1280x720 PNG ' + path.name)
    digest = sha256(data).digest()
    if digest in hashes:
        errors.append('Repeated frame ' + path.name)
    hashes.add(digest)
if errors:
    raise SystemExit('\n'.join(errors))
print(f'{task} passed state and file checks. Visually review the {len(views)} frames under {shots}.')
