"""official (Mojang) names -> SRG names for members, classes unchanged: from Mojang's client mappings and the installer's merged mapping (obf -> official class, srg member)."""
import re, sys
CLIENT = sys.argv[1]; MERGED = sys.argv[2]; OUT = sys.argv[3]
PRIM = {'void': 'V', 'boolean': 'Z', 'byte': 'B', 'char': 'C', 'short': 'S', 'int': 'I', 'long': 'J', 'float': 'F', 'double': 'D'}
cls = {}           # official dotted -> obf
members = {}       # official dotted class -> list of (kind, officialName, [arg types], ret, obfName)
cur = None
for line in open(CLIENT, encoding='utf-8'):
    if line.startswith('#'): continue
    if not line.startswith(' '):
        m = re.match(r'(\S+) -> (\S+):', line)
        cur = m.group(1); cls[cur] = m.group(2); members[cur] = []
    else:
        l = line.strip()
        m = re.match(r'(?:\d+:\d+:)?(\S+) ([^\s(]+)(\(([^)]*)\))?(?::\d+:\d+)? -> (\S+)', l)
        if not m: continue
        ret, name, isM, args, obf = m.group(1), m.group(2), m.group(3), m.group(4), m.group(5)
        members[cur].append(('m' if isM else 'f', name, [a for a in (args or '').split(',') if a], ret, obf))
def desc(t, mapped):
    dims = 0
    while t.endswith('[]'): t = t[:-2]; dims += 1
    if t in PRIM: d = PRIM[t]
    else: d = 'L' + (cls.get(t, t) if mapped else t).replace('.', '/') + ';'
    return '[' * dims + d
srg = {}           # obf class -> {(name, desc or None): srg}
cur = None
for line in open(MERGED, encoding='utf-8'):
    if line.startswith('tsrg2'): continue
    if line.startswith('\t\t'): continue
    if not line.startswith('\t'):
        cur = line.split()[0]; srg[cur] = {}
    else:
        p = line.strip().split(' ')
        if len(p) == 2: srg[cur][(p[0], None)] = p[1]
        elif len(p) == 3: srg[cur][(p[0], p[1])] = p[2]
n = 0
with open(OUT, 'w', encoding='utf-8') as out:
    for c, obf in cls.items():
        table = srg.get(obf.replace('.', '/'))
        if table is None: continue
        o = c.replace('.', '/')
        out.write('%s %s\n' % (o, o))
        for kind, name, args, ret, obfName in members[c]:
            if kind == 'f':
                s = table.get((obfName, None))
                if s and s != name: out.write('\t%s %s\n' % (name, s)); n += 1
            else:
                od = '(' + ''.join(desc(a, True) for a in args) + ')' + desc(ret, True)
                s = table.get((obfName, od))
                if s and s != name:
                    out.write('\t%s (%s)%s %s\n' % (name, ''.join(desc(a, False) for a in args), desc(ret, False), s)); n += 1
print('members mapped', n)
