"""Inclusive time per method in a spark profile, for one thread (VSPEED-1).

  python3 tools/ai/vspeed/spark_tree.py <profile.sparkprofile> "<thread name part>" [top N] [--tsrg official2srg.tsrg] [--under Class.method]
      [--callers Class.method]   (who calls that frame: the frames above it, time counted at its topmost occurrence)

Each method counts once per sampled path (recursion is not double counted), so a line reads "this much of the thread's
time was spent inside this method". SRG names (m_xxxx_) are turned into official names when a tsrg (official -> SRG,
as made by tools/ai/airc/realvs/mkmap.py) is given. --under keeps only paths through that frame (matched on the
printed "Class.method"), to break one heavy frame down. Format: spark's own protobuf (as tools/ai/spark_report.py).
"""
import collections
import struct
import sys


def varint(b, i):
    r = 0
    s = 0
    while True:
        c = b[i]
        i += 1
        r |= (c & 0x7f) << s
        s += 7
        if c < 0x80:
            return r, i


def fields(b):
    i = 0
    n = len(b)
    while i < n:
        k, i = varint(b, i)
        f = k >> 3
        w = k & 7
        if w == 0:
            v, i = varint(b, i)
        elif w == 1:
            v = b[i:i + 8]
            i += 8
        elif w == 2:
            ln, i = varint(b, i)
            v = b[i:i + ln]
            i += ln
        elif w == 5:
            v = b[i:i + 4]
            i += 4
        else:
            raise ValueError(w)
        yield f, w, v


def doubles(v):
    return struct.unpack('<%dd' % (len(v) // 8), v)


def ints(v):
    out = []
    i = 0
    while i < len(v):
        x, i = varint(v, i)
        out.append(x)
    return out


def load(path):
    data = open(path, 'rb').read()
    threads = []
    for f, w, v in fields(data):
        if f != 2:
            continue
        name = ''
        nodes = []
        total = 0.0
        refs = []
        for f2, w2, v2 in fields(v):
            if f2 == 1:
                name = v2.decode()
            elif f2 == 3:
                cn = mn = ''
                t = 0.0
                cr = []
                for f3, w3, v3 in fields(v2):
                    if f3 == 3:
                        cn = v3.decode()
                    elif f3 == 4:
                        mn = v3.decode()
                    elif f3 == 8:
                        t += sum(doubles(v3)) if w3 == 2 else struct.unpack('<d', v3)[0]
                    elif f3 == 9:
                        cr += ints(v3) if w3 == 2 else [v3]
                nodes.append((cn, mn, t, cr))
            elif f2 == 4:
                total += sum(doubles(v2)) if w2 == 2 else struct.unpack('<d', v2)[0]
            elif f2 == 5:
                refs += ints(v2) if w2 == 2 else [v2]
        threads.append((name, total, nodes, refs))
    return threads


def srg_names(path):
    m = {}
    if not path:
        return m
    for line in open(path, encoding='utf-8'):
        if line.startswith('\t') and not line.startswith('\t\t'):
            p = line.split()
            if len(p) >= 2 and (p[-1].startswith('m_') or p[-1].startswith('f_')):
                m[p[-1]] = p[0]
    return m


def main():
    args = sys.argv[1:]
    tsrg = None
    under = None
    if '--tsrg' in args:
        i = args.index('--tsrg')
        tsrg = args[i + 1]
        del args[i:i + 2]
    callers = None
    if '--callers' in args:
        i = args.index('--callers')
        callers = args[i + 1]
        del args[i:i + 2]
    if '--under' in args:
        i = args.index('--under')
        under = args[i + 1]
        del args[i:i + 2]
    path, want = args[0], args[1]
    top = int(args[2]) if len(args) > 2 else 40
    names = srg_names(tsrg)
    for name, total, nodes, refs in load(path):
        if want.lower() not in name.lower():
            continue
        label = []
        for cn, mn, t, cr in nodes:
            label.append(cn.split('.')[-1] + '.' + names.get(mn, mn))
        if callers:
            # time of each ancestor frame on paths that reach `callers` (counted at the topmost `callers` frame)
            anc = collections.Counter()
            hit = 0.0
            stack = [(r, ()) for r in refs]
            while stack:
                i, path = stack.pop()
                cn, mn, t, cr = nodes[i]
                lb = label[i]
                if lb == callers:
                    hit += t
                    for a in set(path[-12:]):
                        anc[a] += t
                    continue
                for c in cr:
                    stack.append((c, path + (lb,)))
            print('== %s: %.0f ms | %s: %.0f ms; its callers (last 12 frames):' % (name, total, callers, hit))
            for k, v in anc.most_common(top):
                print('   %-78s %8.0f ms %6.2f%%' % (k[:78], v, 100 * v / hit if hit else 0))
            continue
        incl = collections.Counter()
        base = 0.0
        # depth-first with the set of labels already on the path (count each once per path)
        stack = [(r, frozenset(), under is None) for r in refs]
        while stack:
            i, seen, inside = stack.pop()
            cn, mn, t, cr = nodes[i]
            lb = label[i]
            now_inside = inside or lb == under
            if now_inside:
                if lb not in seen:
                    incl[lb] += t
                if lb == under and not inside:
                    base += t
            s2 = seen | {lb} if now_inside else seen
            for c in cr:
                stack.append((c, s2, now_inside))
        ref = base if under else total
        print('== %s: %.0f ms%s' % (name, total, (' | under %s: %.0f ms' % (under, base)) if under else ''))
        for k, v in incl.most_common(top):
            print('   %-78s %8.0f ms %6.2f%%' % (k[:78], v, 100 * v / ref if ref else 0))


if __name__ == '__main__':
    main()
