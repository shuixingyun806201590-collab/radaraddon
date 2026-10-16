"""EW-14: no 32-byte key literals in seal sources; split/join matches generated parts.

Does not print key bytes. Fingerprint only if needed.
Usage: python tools/ai/test_seal_key.py
       python tools/ai/test_seal_key.py --no-demo
"""
import argparse
import os
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SEAL_SRC = ROOT / 'src/main/java/com/yourname/radaraddon/seal'
TOOL_SRC = ROOT / 'tools/seal'
ALL_SRC = ROOT / 'src'

NUM = re.compile(r'\(byte\)\s*(\d+)|(-?\d+)')
ARRAY = re.compile(
    r'(?:new\s+byte\s*\[\s*\]\s*|byte\s*\[\s*\]\s+\w+\s*=\s*)\{([^{}]*)\}',
    re.S,
)


def count_elems(body: str) -> int:
    n = 0
    for a, b in NUM.findall(body):
        if a or b:
            n += 1
    return n


def scan_java(folder: Path) -> list[tuple[str, int]]:
    hits = []
    if not folder.is_dir():
        return hits
    for p in folder.rglob('*.java'):
        t = p.read_text(encoding='utf-8', errors='replace')
        for m in ARRAY.finditer(t):
            n = count_elems(m.group(1))
            if n == 32:
                hits.append((str(p.relative_to(ROOT)), n))
    return hits


def scan_src_32() -> list[tuple[str, int]]:
    hits = []
    for p in ALL_SRC.rglob('*.java'):
        t = p.read_text(encoding='utf-8', errors='replace')
        for m in ARRAY.finditer(t):
            n = count_elems(m.group(1))
            if n == 32:
                hits.append((str(p.relative_to(ROOT)).replace('\\', '/'), n))
    return hits


def parse_parts(text: str) -> bytes:
    def arr(name: str) -> bytes:
        m = re.search(r'public static final byte\[] %s = \{([^}]+)\}' % name, text)
        if not m:
            raise SystemExit('missing ' + name)
        vals = []
        for a, b in NUM.findall(m.group(1)):
            vals.append(int(a or b) & 0xFF)
        return bytes(vals)

    out = bytearray()
    for i in range(4):
        a, msk = arr('A%d' % i), arr('M%d' % i)
        if len(a) != 8 or len(msk) != 8:
            raise SystemExit('bad part length ' + str(i))
        out.extend(x ^ y for x, y in zip(a, msk))
    return bytes(out)


def key_file() -> Path:
    env = os.environ.get('GRADLE_USER_HOME', str(Path.home() / '.gradle'))
    gp = Path(env) / 'gradle.properties'
    if gp.is_file():
        for line in gp.read_text(encoding='utf-8', errors='replace').splitlines():
            if line.strip().startswith('ewSealKeyFile='):
                return Path(line.split('=', 1)[1].strip())
    p = Path(env) / 'ew-seal-key.bin'
    if p.is_file():
        return p
    raise SystemExit('no ewSealKeyFile')


def demo_old_literal_fails():
    poisoned = 'class C { static final byte[] KEY = {0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20,21,22,23,24,25,26,27,28,29,30,31}; }'
    hits = [m for m in ARRAY.finditer(poisoned) if count_elems(m.group(1)) == 32]
    if not hits:
        raise SystemExit('demo expected 32-elem hit')
    live = scan_java(SEAL_SRC) + scan_java(TOOL_SRC)
    if live:
        raise SystemExit('live seal sources still have 32-elem array')
    print('DEMO old KEY literal: FAIL as expected')


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--no-demo', action='store_true')
    args = ap.parse_args()
    seal_hits = scan_java(SEAL_SRC) + scan_java(TOOL_SRC)
    if seal_hits:
        print('32-byte literals in seal sources:')
        for h in seal_hits:
            print(' ', h[0])
        raise SystemExit('seal sources must not contain 32-element byte arrays')
    print('seal/ and tools/seal: no 32-element byte array literals')
    src32 = scan_src_32()
    # generated SealKeyParts lives in build/, not src/
    print('src/ 32-element byte arrays:', len(src32))
    for h in src32:
        print(' ', h[0])
    parts = ROOT / 'build/generated/sealkey/com/yourname/radaraddon/seal/SealKeyParts.java'
    if not parts.is_file():
        print('SealKeyParts.java not generated yet; skip join check (run writeSealKey / compileJava)')
    else:
        kf = key_file()
        key = kf.read_bytes()
        if len(key) != 32:
            raise SystemExit('key file not 32 bytes')
        got = parse_parts(parts.read_text(encoding='utf-8'))
        if got != key:
            raise SystemExit('generated SealKeyParts does not rejoin key file')
        print('SealKeyParts rejoins key file')
    if not args.no_demo:
        demo_old_literal_fails()
    print('ALL PASS')


if __name__ == '__main__':
    main()
