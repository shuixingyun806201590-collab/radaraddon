"""Package existing flight samples without traversing game saves or assets."""
import hashlib
import json
import re
import sys
import zipfile
from pathlib import Path

source, repo, output = map(Path, sys.argv[1:4])
output.mkdir(parents=True, exist_ok=True)
manifest = []
archives = []
redact = re.compile(r'(?i)((?:--accessToken|--clientToken|--refreshToken|--password)[\s,=]+)([^\s,\]\"]+)')
secret = re.compile(r'\b(?:gh[pousr]_[A-Za-z0-9_]{20,}|github_pat_[A-Za-z0-9_]{20,})\b')
text_ext = {'.txt', '.log', '.json', '.csv', '.py', '.java', '.md', '.ps1'}

def digest(data):
    return hashlib.sha256(data).hexdigest()

def archive(name, entries):
    path = output / name
    with zipfile.ZipFile(path, 'w', zipfile.ZIP_DEFLATED, compresslevel=3) as z:
        for original, member in entries:
            raw = original.read_bytes()
            data = raw
            replacements = 0
            if original.suffix.lower() in text_ext:
                # Operate on bytes through latin-1 to preserve all unrelated bytes.
                text, n = redact.subn(r'\1[REDACTED]', raw.decode('latin-1'))
                text, m = secret.subn('[REDACTED]', text)
                replacements = n + m
                data = text.encode('latin-1')
            z.writestr(member, data)
            manifest.append(dict(archive=name, path=member, bytes=len(data),
                                 sha256=digest(data), sourceSha256=digest(raw),
                                 redactions=replacements))
    with zipfile.ZipFile(path) as z:
        assert z.testzip() is None, name
    with path.open('rb') as stream:
        sha = hashlib.file_digest(stream, 'sha256').hexdigest()
    archives.append(dict(name=name, bytes=path.stat().st_size, sha256=sha))
    print(name, path.stat().st_size, 'verified', flush=True)

runs = sorted(p for p in (source / 'runs').iterdir() if p.is_dir())
telemetry, recordings, index = [], [], []
for run in runs:
    settings = run / 'settings.json'
    index.append(dict(run=run.name, settings=json.loads(settings.read_text(encoding='utf-8')) if settings.exists() else None))
    for p in sorted(run.iterdir()):
        if p.is_file() and p.suffix.lower() in text_ext | {'.jfr', '.png'}:
            (recordings if p.suffix == '.jfr' else telemetry).append((p, 'runs/' + run.name + '/' + p.name))
    for sub in ['screenshots', 'game/logs']:
        folder = run / sub
        if folder.is_dir():
            for p in sorted(folder.iterdir()):
                if p.is_file() and p.suffix in {'.png', '.log'}:
                    telemetry.append((p, 'runs/' + run.name + '/' + sub + '/' + p.name))

archive('telemetry-logs-screenshots.zip', telemetry)
for start in range(0, len(recordings), 7):
    archive('jfr-part-%02d.zip' % (start // 7 + 1), recordings[start:start + 7])

extras = []
for p in sorted(source.iterdir()):
    if p.is_file() and p.suffix in text_ext and 'bytecode' not in p.name and p.name != 'archive-compression.log':
        extras.append((p, 'original-and-analysis/' + p.name))
for name in ['spark.bin', 'server-tree.json']:
    p = repo / 'build/perf-20261211' / name
    if p.exists(): extras.append((p, 'original-and-analysis/spark/' + name))
for p in sorted((repo / 'build').iterdir()):
    if p.is_file() and (p.name.endswith('-independent.log') or p.name in {'jfr-compiler-methods.txt', 'delivery-final-build.log'}):
        extras.append((p, 'checks/' + p.name))
extras.append((repo / 'docs/ai/tasks/2026-12-11-flight-stalls.md', 'analysis-history.md'))
archive('original-inputs-analysis-checks.zip', extras)

(output / 'manifest.json').write_text(json.dumps(dict(runs=index, files=manifest, archives=archives), ensure_ascii=False, indent=2), encoding='utf-8')
checksums = archives + [dict(name='manifest.json', sha256=digest((output / 'manifest.json').read_bytes()))]
(output / 'SHA256SUMS.txt').write_text(''.join(x['sha256'] + '  ' + x['name'] + '\n' for x in checksums), encoding='utf-8')
print(json.dumps(dict(runs=len(runs), jfr=len(recordings), files=len(manifest), uploadBytes=sum(x['bytes'] for x in archives), redactions=sum(x['redactions'] for x in manifest))))
