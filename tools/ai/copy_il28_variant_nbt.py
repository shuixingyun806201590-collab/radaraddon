# Clone il-28bomb / il-28AGM nbt into mine / ARM variants.
import gzip
import struct
from pathlib import Path

ROOTS = [Path(r"D:/5"), Path(r"D:/5-deploy")]


def read_str(buf, i):
    ln = struct.unpack_from(">H", buf, i)[0]
    i += 2
    return buf[i:i + ln], i + ln


def write_str(s: bytes) -> bytes:
    return struct.pack(">H", len(s)) + s


def rewrite_payload(buf, i, tag, repl: dict):
    if tag == 0:
        return b"", i
    if tag in (1,):
        return buf[i:i + 1], i + 1
    if tag == 2:
        return buf[i:i + 2], i + 2
    if tag == 3:
        return buf[i:i + 4], i + 4
    if tag == 4:
        return buf[i:i + 8], i + 8
    if tag == 5:
        return buf[i:i + 4], i + 4
    if tag == 6:
        return buf[i:i + 8], i + 8
    if tag == 7:
        n = struct.unpack_from(">i", buf, i)[0]
        i += 4
        return struct.pack(">i", n) + buf[i:i + n], i + n
    if tag == 8:
        raw, i = read_str(buf, i)
        try:
            text = raw.decode("utf-8")
        except UnicodeDecodeError:
            return write_str(raw), i
        for a, b in repl.items():
            if a in text:
                text = text.replace(a, b)
        return write_str(text.encode("utf-8")), i
    if tag == 9:
        inner = buf[i]
        n = struct.unpack_from(">i", buf, i + 1)[0]
        i += 5
        out = bytes([inner]) + struct.pack(">i", n)
        for _ in range(n):
            chunk, i = rewrite_payload(buf, i, inner, repl)
            out += chunk
        return out, i
    if tag == 10:
        out = b""
        while True:
            t = buf[i]
            if t == 0:
                return out + b"\x00", i + 1
            name, j = read_str(buf, i + 1)
            try:
                ntext = name.decode("utf-8")
            except UnicodeDecodeError:
                ntext = None
            if ntext:
                for a, b in repl.items():
                    if a in ntext:
                        ntext = ntext.replace(a, b)
                name = ntext.encode("utf-8")
            payload, i = rewrite_payload(buf, j, t, repl)
            out += bytes([t]) + write_str(name) + payload
    if tag == 11:
        n = struct.unpack_from(">i", buf, i)[0]
        i += 4
        return struct.pack(">i", n) + buf[i:i + 4 * n], i + 4 * n
    if tag == 12:
        n = struct.unpack_from(">i", buf, i)[0]
        i += 4
        return struct.pack(">i", n) + buf[i:i + 8 * n], i + 8 * n
    raise ValueError("bad tag %s" % tag)


def rewrite_root(raw: bytes, repl: dict) -> bytes:
    data = gzip.decompress(raw)
    if data[0] != 10:
        raise SystemExit("root is not compound")
    name, i = read_str(data, 1)
    body, i = rewrite_payload(data, i, 10, repl)
    return gzip.compress(bytes([10]) + write_str(name) + body)


JOBS = [
    (
        "default-il-28bomb.nbt",
        "default-il-28mine.nbt",
        {
            "il-28bomb": "il-28mine",
            "il-28AGM": "il-28mine",
            "il-28agm": "il-28mine",
            "dsAgm": "dsMine",
            "dsTorpedo": "dsMine",
        },
    ),
    (
        "default-il-28AGM.nbt",
        "default-il-28ARM.nbt",
        {
            "il-28AGM": "il-28ARM",
            "il-28agm": "il-28ARM",
            "il-28bomb": "il-28ARM",
            "dsAgm": "dsArm",
            "dsTorpedo": "dsArm",
        },
    ),
]


def main():
    for root in ROOTS:
        folder = root / "src/main/resources/data/radaraddon/ai_schematics"
        for src_name, dst_name, repl in JOBS:
            src = folder / src_name
            if not src.exists():
                print("missing", src)
                continue
            dst = folder / dst_name
            dst.write_bytes(rewrite_root(src.read_bytes(), repl))
            print("wrote", dst, dst.stat().st_size)


if __name__ == "__main__":
    main()
