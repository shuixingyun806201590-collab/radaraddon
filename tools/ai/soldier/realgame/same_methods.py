#!/usr/bin/env python3
"""SOLDIER-ANIM2 (card 4.7): methods that must stay verbatim against a base revision - every method and constructor the base has
in SamModels and SamNode (the fleet's raw / rawGlow / draw, the 4A-S soldier methods rawSoldier, rawSoldierBlend, ...); the
rig's methods are new ones beside them. Also: the diff of the two files deletes no line.

python3 same_methods.py <base-rev> [<head-rev>]   (git revisions of this repository; head defaults to the working tree)
Every overload of a name is compared (declaration through its closing brace, by brace depth)."""
import re
import subprocess
import sys

FILES = ['src/main/java/com/yourname/radaraddon/fleet/client/SamModels.java', 'src/main/java/com/yourname/radaraddon/fleet/client/SamNode.java']
DECL = re.compile(r'^[ \t]*(?:(?:public|private|protected|static|final|synchronized)\s+)+(?:[\w<>\[\], ?]+\s+)?(\w+)\s*\([^;{]*\)\s*(?:throws [\w, ]+)?\{', re.M)


def text(rev, path):
    if rev is None:
        return open(path, encoding='utf-8').read()
    return subprocess.run(['git', 'show', f'{rev}:{path}'], capture_output=True, text=True, check=True).stdout


def names(src):
    return sorted({m.group(1) for m in DECL.finditer(src)})


def methods(src, name):
    out = []
    for m in DECL.finditer(src):
        if m.group(1) != name:
            continue
        i = m.end() - 1
        depth, j = 0, i
        while True:
            c = src[j]
            depth += c == '{'
            depth -= c == '}'
            j += 1
            if depth == 0:
                break
        out.append(src[m.start():j])
    return out


def main():
    base, head = sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else None
    good = True
    for path in FILES:
        a, b = text(base, path), text(head, path)
        diff = subprocess.run(['git', 'diff', '--numstat', base] + ([head] if head else []) + ['--', path], capture_output=True, text=True, check=True).stdout.split()
        deleted = int(diff[1]) if diff else 0
        good &= deleted == 0
        print(f"{path.rsplit('/', 1)[1]}: {diff[0] if diff else 0} lines added, {deleted} deleted")
        for n in names(a):
            ma, mb = methods(a, n), methods(b, n)
            same = ma == mb and len(ma) > 0
            good &= same
            print(f"{path.rsplit('/', 1)[1]} {n}: {len(ma)} / {len(mb)} overloads {'same' if same else 'DIFFER'}")
    print('ALL SAME' if good else 'DIFFERENT')
    sys.exit(0 if good else 1)


if __name__ == '__main__':
    main()
