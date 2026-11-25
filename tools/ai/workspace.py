"""Read-only, standard-library context and log summaries for both coding agents."""
from __future__ import annotations

import argparse
import gzip
import hashlib
import re
import subprocess
import sys
import zipfile
from collections import Counter
from pathlib import Path
from urllib.parse import unquote

ROOT = Path(__file__).resolve().parents[2]
VERSIONS = Path('C:/Users/3k9s/Desktop/mcmc/.minecraft/versions')
PACKS = ['大冒险海权论V2.3 海猴V1.0', 'TAOV2 Sea Power', '2.3c']
JAVA = ROOT / 'src/main/java/com/yourname/radaraddon'
EVENT = re.compile(r'^\[.*?\]\s+\[[^\n]*?/(?:ERROR|FATAL)\]')
HEADER = re.compile(r'^\[.*?\]\s+\[[^\n]*?/(?:TRACE|DEBUG|INFO|WARN|ERROR|FATAL)\]')
EXCEPTION = re.compile(r'^(?:Caused by:\s*|Exception in thread "[^"]*"\s+)?[\w.$/]+(?:Exception|Error)(?::|$)')
LINK = re.compile(r'\[[^\]\n]+\]\(([^)\n]+)\)')
OWNER_RE = re.compile(r'owner[：:]\s*([^｜\n]+)', re.I)
DATE_RE = re.compile(r'(20\d{2}-\d{2}-\d{2})')


def read(path: Path) -> str:
    return path.read_text(encoding='utf-8-sig', errors='replace')


def digest(path: Path) -> str:
    h = hashlib.sha256()
    with path.open('rb') as f:
        for block in iter(lambda: f.read(1024 * 1024), b''):
            h.update(block)
    return h.hexdigest()


def redact(text: str) -> str:
    # Do not expose launch credentials if an exception contains launch arguments.
    text = re.sub(r'(?i)(--(?:accessToken|clientToken|password)[, =]+)\S+', r'\1[redacted]', text)
    text = re.sub(r'(?i)((?:access_token|api_key|password|authorization)\s*[:=]\s*)[^,\s]+', r'\1[redacted]', text)
    return text


def normalized(text: str) -> str:
    text = re.sub(r'0x[0-9a-fA-F]+|@[0-9a-fA-F]{4,}', '<hex>', text)
    return re.sub(r'\b\d+\b', '#', text)


def summarize(path: Path, groups: int = 8, frames: int = 4, match: str = ''):
    """Stream complete file; retain representatives, not all repeated stacks."""
    buckets = {}
    pending = None
    line_count = 0

    def finish():
        nonlocal pending
        if not pending:
            return
        cause = pending['causes'][-1] if pending['causes'] else ''
        key = (normalized(pending['message']), normalized(cause))
        b = buckets.get(key)
        if b is None:
            pending['count'] = 1
            pending['last'] = pending['line']
            buckets[key] = pending
        else:
            b['count'] += 1
            b['last'] = pending['line']
        pending = None

    opener = gzip.open if path.suffix.lower() == '.gz' else open
    with opener(path, 'rt', encoding='utf-8-sig', errors='replace') as f:
        for number, raw in enumerate(f, 1):
            line_count = number
            line = raw.rstrip()
            stripped = line.strip()
            boundary = bool(HEADER.match(line))
            slow = boundary and "Can't keep up!" in line
            start = bool(EVENT.match(line)) or slow
            exception = bool(EXCEPTION.match(stripped))
            if boundary:
                finish()
            if start or (exception and pending is None):
                message = re.sub(r'^\[.*?\]\s+\[[^]]+\]\s*', '', line)
                pending = {'line': number, 'message': redact(message)[:360], 'causes': [], 'frames': [], 'project_frames': []}
            if pending and exception:
                pending['causes'].append(redact(stripped)[:360])
                pending['causes'] = pending['causes'][-4:]
            if pending and stripped.startswith('at '):
                clipped = redact(stripped.split(' ~[')[0])[:260]
                if len(pending['frames']) < frames:
                    pending['frames'].append(clipped)
                if 'radaraddon' in stripped and len(pending['project_frames']) < 2:
                    pending['project_frames'].append(clipped)
    finish()
    ranked = sorted(buckets.values(), key=lambda x: (-x['count'], x['line']))
    selected = [x for x in ranked if not match or match.casefold() in '\n'.join(
        [x['message']] + x['causes'] + x['frames'] + x['project_frames']).casefold()]
    return {'lines': line_count, 'events': sum(x['count'] for x in ranked), 'unique': len(ranked), 'matched': len(selected), 'groups': selected[:groups]}


def show_log(args):
    result = summarize(args.path, args.groups, args.frames, args.match)
    print(f"file={args.path}\nlines={result['lines']} events={result['events']} unique_groups={result['unique']}")
    print('Counts are log events, NOT distinct bugs. High-frequency groups first; omitted rare errors may still be critical.')
    for g in result['groups']:
        print(f"\n{g['count']}x lines {g['line']}..{g['last']} | {g['message']}")
        for c in g['causes']:
            print('  ' + c)
        stack = list(dict.fromkeys(g['frames'] + g['project_frames']))
        for frame in stack:
            print('  ' + frame)
    print(f"\nshown={len(result['groups'])} matched={result['matched']} total={result['unique']} groups; inspect original near line numbers for root-cause context.")


def sequential_packets(source: str):
    # Mask strings and comments so examples and URL slashes cannot change the count.
    tokens = re.compile(r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|/\*.*?\*/|//[^\n]*', re.S)
    clean = tokens.sub('', source)
    return re.findall(r'INSTANCE\.registerMessage\(\s*id\+\+,\s*([\w.]+)\.class', clean)


def context(args):
    print(f'root={ROOT}')
    build = read(ROOT / 'build.gradle')
    version = re.search(r"(?m)^version\s*=\s*['\"]([^'\"]+)", build)
    version = version.group(1) if version else 'unknown'
    print(f'artifact_version={version}; build dependencies: build.gradle')
    network = read(JAVA / 'network/RadarAddonNetwork.java')
    protocol = re.search(r'PROTOCOL_VERSION\s*=\s*"([^"]+)"', network)
    # This is intentionally a hint, not a parser for arbitrary Java registration.
    packets = sequential_packets(network)
    duplicates = [k for k, v in Counter(packets).items() if v > 1]
    print(f"main_protocol={protocol.group(1) if protocol else 'unknown'} sequential_packets_hint={len(packets)} duplicate_types={duplicates}")
    if len(packets) > 256:
        print('ATTENTION: sequential registration count EXCEEDS 256; check ID wrap/collision immediately. This command does not fix it.')
    elif len(packets) == 256:
        print('ATTENTION: main channel has no sequential 8-bit ID capacity remaining; verify before adding packets.')
    name = artifact_jar_name()
    files = [('build', ROOT / 'build/libs' / name)] + [(p, VERSIONS / p / 'mods' / name) for p in PACKS]
    for label, path in files:
        if not path.exists():
            print(f'{label}: missing {path}')
            continue
        suffix = f' sha256={digest(path)}' if args.hash else ''
        print(f'{label}: bytes={path.stat().st_size}{suffix}')
    mods = VERSIONS / PACKS[0] / 'mods'
    for pattern in ('*Valkyrien-Skies*', '*Control Craft*', 'cbcmoreshells*', 'valkyrienskies*', 'create-*.jar'):
        for path in sorted(mods.glob(pattern)):
            print('runtime_file=' + path.name)
    print('next: AGENTS_HANDOFF.md + assigned task; search 工作经验/INDEX.md by symptom. No source/working-tree cleanliness inferred.')


def card_owner(path: Path) -> str:
    head = '\n'.join(read(path).splitlines()[:16])
    owner = OWNER_RE.search(head)
    dated = DATE_RE.search(path.name) or DATE_RE.search(head)
    return 'owner={} date={}'.format(
        owner.group(1).strip() if owner else 'unknown',
        dated.group(1) if dated else 'unknown')


def protocol_version() -> str:
    text = read(JAVA / 'network' / 'RadarAddonNetwork.java')
    found = re.search(r'PROTOCOL_VERSION\s*=\s*"(\d+)"', text)
    return found.group(1) if found else '?'


HEX_COMMIT = re.compile(r'^[0-9a-fA-F]{7,}$')


def artifact_jar_name(gradle: str | None = None) -> str:
    text = gradle if gradle is not None else read(ROOT / 'build.gradle')
    version = re.search(r"(?m)^version\s*=\s*['\"]([^'\"]+)", text)
    archives = re.search(r"archivesName\s*=\s*['\"]([^'\"]+)", text)
    ver = version.group(1) if version else 'unknown'
    name = archives.group(1) if archives else 'early-warning'
    return f'{name}-{ver}.jar'


def protocol_tokens() -> str:
    specs = (
        ('main', JAVA / 'network/RadarAddonNetwork.java', r'PROTOCOL_VERSION\s*=\s*"([^"]+)"'),
        ('eo', JAVA / 'eo/net/EoNetwork.java', r'VERSION\s*=\s*"([^"]+)"'),
        ('munition', JAVA / 'munition/runtime/net/MunitionNetwork.java', r'VERSION\s*=\s*"([^"]+)"'),
        ('ext', JAVA / 'network/ExtNetwork.java', r'PROTOCOL\s*=\s*"([^"]+)"'),
        ('rcws', JAVA / 'network/RcwsNetwork.java', r'PROTOCOL\s*=\s*"([^"]+)"'),
        ('radionet', JAVA / 'network/RadioNetChannel.java', r'PROTOCOL\s*=\s*"([^"]+)"'),
        ('track', JAVA / 'network/TrackNetwork.java', r'PROTOCOL\s*=\s*"([^"]+)"'),
        ('dsAsset', JAVA / 'deadlystrike/DsAssetChannel.java', r'PROTOCOL\s*=\s*"([^"]+)"'),
        ('dsFigurine', JAVA / 'deadlystrike/DsFigurineChannel.java', r'PROTOCOL\s*=\s*"([^"]+)"'),
        ('dsPolicy', JAVA / 'deadlystrike/DsPolicyChannel.java', r'PROTOCOL\s*=\s*"([^"]+)"'),
        ('bread', JAVA / 'bread/MianbaosModernwarfareMod.java', r'PROTOCOL_VERSION\s*=\s*"([^"]+)"'),
    )
    parts = []
    for key, path, pattern in specs:
        found = re.search(pattern, read(path))
        parts.append(f'{key}={found.group(1) if found else "?"}')
    return ' '.join(parts)


def read_jar_build_properties(jar: Path) -> dict | None:
    try:
        with zipfile.ZipFile(jar) as zipped:
            raw = zipped.read('radaraddon/build.properties')
    except (OSError, zipfile.BadZipFile, KeyError):
        return None
    props: dict[str, str] = {}
    for line in raw.decode('utf-8', errors='replace').splitlines():
        if not line or line.startswith('#') or '=' not in line:
            continue
        key, _, value = line.partition('=')
        props[key.strip()] = value.strip()
    return props


def commit_matches(arg: str, jar12: str) -> bool:
    if not arg or not jar12 or jar12 == 'unknown':
        return False
    a, jar = arg.lower(), jar12.lower()
    return a.startswith(jar) or jar.startswith(a)


def dual_identity_jars(mods: Path) -> bool:
    if not mods.is_dir():
        return False
    old = list(mods.glob('radar-standalone-*.jar'))
    new = list(mods.glob('early-warning-*.jar'))
    return bool(old) and bool(new)


SEAL_DATS = (
    'assets/radaraddon/seal/f.dat',
    'assets/radaraddon/seal/r.dat',
    'assets/radaraddon/seal/p.dat',
)
# Jar entries are under com/yourname/radaraddon/. Match the class file, not a same-named inner class.
WORK_CLASS_SUFFIXES = (
    'flight/FlightKernelWork.class',
    'sensor/RadarKernelWork.class',
    'sensor/PropagationChannelWork.class',
)


def jar_unsealed(jar: Path) -> bool:
    try:
        with zipfile.ZipFile(jar) as zipped:
            names = {name.replace('\\', '/') for name in zipped.namelist()}
    except (OSError, zipfile.BadZipFile):
        return True
    if any(dat not in names for dat in SEAL_DATS):
        return True
    for name in names:
        for suffix in WORK_CLASS_SUFFIXES:
            if name == suffix or name.endswith('/' + suffix):
                return True
    return False


def deploy_reject(commit: str, props: dict | None, jar: Path | None = None) -> str | None:
    if not commit or not HEX_COMMIT.match(commit):
        return 'need --commit of at least 7 hex digits'
    if props is None:
        return 'jar has no radaraddon/build.properties'
    jar12 = props.get('commit', '')
    if not jar12 or jar12 == 'unknown':
        return 'jar commit is unknown'
    if props.get('dirty', '').lower() == 'true':
        return 'jar is dirty'
    if not commit_matches(commit, jar12):
        return 'commit does not match jar'
    if props.get('seal', '').lower() == 'none':
        return 'seal=none'
    if not props.get('sealKey'):
        return 'missing sealKey'
    if jar is not None and jar_unsealed(jar):
        return 'unsealed jar'
    return None


def deploy_log(args, versions: Path | None = None, packs: list[str] | None = None, log_path: Path | None = None):
    from datetime import datetime
    log = log_path if log_path is not None else ROOT / 'docs/ai/deploy-log.md'
    roots = versions if versions is not None else VERSIONS
    pack_names = packs if packs is not None else PACKS
    note = getattr(args, 'note', '') or ''
    commit = getattr(args, 'commit', '') or ''
    if not HEX_COMMIT.match(commit):
        print('ERROR: --commit required (at least 7 hex digits)', file=sys.stderr)
        return True
    name = artifact_jar_name()
    proto = protocol_tokens()
    now = datetime.now().strftime('%Y-%m-%d %H:%M:%S')
    rows = []
    for pack in pack_names:
        mods = roots / pack / 'mods'
        if dual_identity_jars(mods):
            print('ERROR: both radar-standalone-*.jar and early-warning-*.jar in', mods, file=sys.stderr)
            print('delete only the old radar-standalone jar', file=sys.stderr)
            return True
        path = mods / name
        props = read_jar_build_properties(path) if path.exists() else None
        reason = deploy_reject(commit, props, path if path.exists() else None)
        if reason:
            print('ERROR:', reason, path, file=sys.stderr)
            return True
        rows.append(
            f'| {now} | `{pack}/mods/{path.name}` | {path.stat().st_size} | `{digest(path).upper()}` | {proto} | {commit} | {note} |'
        )
    if not log.exists():
        log.write_text('# 部署记录\n\n| 时间 | 目标 | 字节 | SHA256 | 协议 | 提交 | 注 |\n|---|---|---|---|---|---|---|\n', encoding='utf-8')
    with log.open('a', encoding='utf-8') as handle:
        for row in rows:
            handle.write(row + '\n')
    print('appended', len(rows), 'rows to', log)
    for row in rows:
        print(row)
    return False


def check(_args):
    limits = {'AGENTS.md': (4096, 45), 'AGENTS_HANDOFF.md': (10240, 100), '工作经验/INDEX.md': (10240, 100)}  # user 11-09: raised from 6 KiB / 70
    failures = []
    for name, (byte_limit, line_limit) in limits.items():
        p = ROOT / name
        if not p.exists():
            failures.append('missing ' + name)
            continue
        lines = len(read(p).splitlines())
        size = p.stat().st_size
        print(f'{name}: {size}/{byte_limit} bytes, {lines}/{line_limit} lines')
        if size > byte_limit or lines > line_limit:
            failures.append('budget exceeded ' + name)
    files = [ROOT / 'AGENTS.md', ROOT / 'AGENTS_HANDOFF.md', ROOT / 'AGENTS_DEV_ENV.md', ROOT / 'GROK.md']
    files += list((ROOT / 'docs/ai').rglob('*.md')) + list((ROOT / '工作经验').rglob('*.md'))
    for p in files:
        if 'archive' in p.relative_to(ROOT).parts:
            continue
        if not p.exists():
            failures.append('missing ' + str(p))
            continue
        rel = p.relative_to(ROOT)
        if 'lessons' in rel.parts and p.stat().st_size > 5120:
            failures.append('lesson >5 KiB ' + str(rel) + ' ' + card_owner(p))
        for raw in LINK.findall(read(p)):
            target = unquote(raw.strip('<>').split('#')[0])
            if not target or re.match(r'^[a-zA-Z]+://', target) or target.startswith('mailto:'):
                continue
            if not (p.parent / target).exists():
                failures.append(f'broken link {rel}: {raw}')
    guard = subprocess.run(
        [sys.executable, str(ROOT / 'tools/ai/check_ai_sense_guard.py')],
        capture_output=True, text=True)
    sys.stdout.write(guard.stdout)
    if guard.stderr:
        sys.stderr.write(guard.stderr)
    if guard.returncode != 0:
        failures.append('ai sense guard')
    # (FM2-1a, 11-25: every name the source reaches in Distant Horizons by reflection resolved against DH's jar; a rename once
    # broke one and nothing else could see it)
    dh = subprocess.run(
        [sys.executable, str(ROOT / 'tools/ai/farmesh/dhcheck/reflect_check.py'), '--auto'],
        capture_output=True, text=True)
    if dh.returncode == 2:
        print('DH reflection: NOT RUN (no DH jar: set DH_JAR or run tools/ai/farmesh/dhcheck/reflect_check.py --fetch)')
    else:
        sys.stdout.write(''.join(l + '\n' for l in dh.stdout.splitlines() if 'MISSING' in l or l.startswith('DH reflection')))
        if dh.returncode != 0:
            failures.append('DH reflection names')
    for failure in failures:
        print('FAIL ' + failure)
    print(f'check={"FAIL" if failures else "PASS"}; historical archives excluded from budgets and link checks')
    return bool(failures)


def bounded(low, high):
    def convert(value):
        n = int(value)
        if not low <= n <= high:
            raise argparse.ArgumentTypeError(f'must be {low}..{high}')
        return n
    return convert


def main():
    if hasattr(sys.stdout, 'reconfigure'):
        sys.stdout.reconfigure(encoding='utf-8', errors='replace')
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='command', required=True)
    c = sub.add_parser('context', help='source protocol and artifact summary; no writes')
    c.add_argument('--hash', action='store_true', help='hash built/deployed jars (more disk reads)')
    c.set_defaults(run=context)
    l = sub.add_parser('log', help='group ERROR/FATAL, exception stacks and tick stalls')
    l.add_argument('path', type=Path)
    l.add_argument('--groups', type=bounded(1, 30), default=8)
    l.add_argument('--frames', type=bounded(0, 8), default=4)
    l.add_argument('--match', default='', help='show groups containing this text, including rare failures')
    l.set_defaults(run=show_log)
    sub.add_parser('check', help='validate context budgets and local Markdown links').set_defaults(run=check)
    d = sub.add_parser('deploy-log', help='append three-pack jar SHA rows to docs/ai/deploy-log.md')
    d.add_argument('--note', default='', help='row note')
    d.add_argument('--commit', required=True, help='source commit; required, matched against jar build.properties')
    d.set_defaults(run=deploy_log)
    args = parser.parse_args()
    try:
        return int(bool(args.run(args)))
    except (OSError, EOFError) as ex:
        print('ERROR: ' + str(ex), file=sys.stderr)
        return 1


if __name__ == '__main__':
    raise SystemExit(main())
