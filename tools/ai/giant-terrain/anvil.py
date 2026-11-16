"""Minimal Anvil (.mca, MC 1.18+) reader: chunks -> block state names per section. Standard library only."""
import struct, zlib, gzip, io, os, math

def _nbt(buf, pos, t):
    if t == 1: return struct.unpack_from('>b', buf, pos)[0], pos + 1
    if t == 2: return struct.unpack_from('>h', buf, pos)[0], pos + 2
    if t == 3: return struct.unpack_from('>i', buf, pos)[0], pos + 4
    if t == 4: return struct.unpack_from('>q', buf, pos)[0], pos + 8
    if t == 5: return struct.unpack_from('>f', buf, pos)[0], pos + 4
    if t == 6: return struct.unpack_from('>d', buf, pos)[0], pos + 8
    if t == 7:
        n = struct.unpack_from('>i', buf, pos)[0]; pos += 4
        return buf[pos:pos + n], pos + n
    if t == 8:
        n = struct.unpack_from('>H', buf, pos)[0]; pos += 2
        return buf[pos:pos + n].decode('utf-8', 'replace'), pos + n
    if t == 9:
        et = buf[pos]; n = struct.unpack_from('>i', buf, pos + 1)[0]; pos += 5
        out = []
        for _ in range(n):
            v, pos = _nbt(buf, pos, et); out.append(v)
        return out, pos
    if t == 10:
        out = {}
        while True:
            tt = buf[pos]; pos += 1
            if tt == 0: return out, pos
            n = struct.unpack_from('>H', buf, pos)[0]; pos += 2
            name = buf[pos:pos + n].decode('utf-8', 'replace'); pos += n
            out[name], pos = _nbt(buf, pos, tt)
    if t == 11:
        n = struct.unpack_from('>i', buf, pos)[0]; pos += 4
        return list(struct.unpack_from('>%di' % n, buf, pos)), pos + 4 * n
    if t == 12:
        n = struct.unpack_from('>i', buf, pos)[0]; pos += 4
        return list(struct.unpack_from('>%dq' % n, buf, pos)), pos + 8 * n
    raise ValueError(t)

def read_nbt(data):
    t = data[0]; n = struct.unpack_from('>H', data, 1)[0]
    v, _ = _nbt(data, 3 + n, t)
    return v

def chunks(region_path):
    with open(region_path, 'rb') as f:
        d = f.read()
    for i in range(1024):
        off = int.from_bytes(d[4 * i:4 * i + 3], 'big'); cnt = d[4 * i + 3]
        if off == 0 or cnt == 0: continue
        p = off * 4096
        ln = struct.unpack_from('>i', d, p)[0]; ct = d[p + 4]
        raw = d[p + 5:p + 4 + ln]
        data = zlib.decompress(raw) if ct == 2 else gzip.decompress(raw) if ct == 1 else raw
        yield read_nbt(data)

def state_name(e):
    name = e['Name']
    props = e.get('Properties')
    if props:
        name += '[' + ','.join(f'{k}={props[k]}' for k in sorted(props)) + ']'
    return name

def section_states(sec):
    """-> (palette names, list of 4096 indices or None if single)."""
    bs = sec.get('block_states')
    if not bs: return None, None
    pal = [state_name(e) for e in bs['palette']]
    data = bs.get('data')
    if not data or len(pal) == 1: return pal, None
    bits = max(4, (len(pal) - 1).bit_length())
    per = 64 // bits; mask = (1 << bits) - 1
    out = [0] * 4096
    for i in range(4096):
        v = data[i // per] & 0xFFFFFFFFFFFFFFFF
        out[i] = (v >> ((i % per) * bits)) & mask
    return pal, out
