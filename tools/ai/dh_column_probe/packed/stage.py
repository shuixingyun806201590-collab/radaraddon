"""Copy only the explicitly selected overworld object cache to a fresh scratch directory."""
from pathlib import Path
import collections
import hashlib
import struct
import sys
import zlib


def stage(src, folder):
    records = collections.defaultdict(list)
    epoch = None
    raw = 0
    hasher = hashlib.sha256()
    for path in sorted(src.glob("o.*.bin")):
        if path.is_symlink() or path.stat().st_size > 1000000:
            raise ValueError(path.name)
        data = path.read_bytes()
        magic, version, stamp, n, crc = struct.unpack(">IIQII", data[:24])
        if epoch is None:
            epoch = stamp
        if (magic != 0x44484f42 or version != 3 or epoch != stamp
                or n != len(data) - 24 or crc != zlib.crc32(data[24:])):
            raise ValueError(f"Invalid or stale object {path.name}")
        x, z = map(int, path.name.split('.')[1:3])
        if path.name != f"o.{x}.{z}.bin" or (x, z) != struct.unpack(">ii", data[29:37]):
            raise ValueError(f"Bad coordinates {path.name}")
        hasher.update(data)
        raw += len(data)
        (folder/path.name).write_bytes(data)
        records[x//4, z//4].append((x % 4)*4 + z % 4)
    if not records:
        raise ValueError("No FarMesh records")
    lines = [f"{x} {z} {sum(1 << i for i in items)}\n" for (x, z), items in sorted(records.items())]
    (folder/"index.txt").write_text("".join(lines), encoding="ascii")
    print("input", len(records), "complete", sum(len(v) == 16 for v in records.values()),
          "chunks", sum(map(len, records.values())), "bytes", raw, hasher.hexdigest(), flush=True)


if __name__ == "__main__":
    out = Path(sys.argv[2])
    out.mkdir(exist_ok=False, parents=True)
    stage(Path(sys.argv[1]), out)
