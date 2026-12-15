"""Export only the requested small rectangle of already generated, offline DH 2.4.5-b pages."""
from pathlib import Path
import hashlib
import sqlite3
import struct
import sys
from compression import zstd


def export(db, dest, west, east, north, south):
    if not db.is_file() or any(Path(str(db)+ext).exists() for ext in ("-wal","-shm","-journal")):
        raise ValueError("Use a closed, clean database")
    stamp = db.stat().st_mtime_ns
    size = (east-west+1)*(south-north+1)
    if west>east or north>south or size>1024:
        raise ValueError("Out of range")
    dest.mkdir(parents=True, exist_ok=False)
    con = sqlite3.connect(db.resolve().as_uri()+"?mode=ro&immutable=1", uri=True)
    con.execute("PRAGMA query_only=ON")
    digest = hashlib.sha256()
    idx = []
    sql = """SELECT PosX,PosZ,DataFormatVersion,CompressionMode,Mapping,Data,NorthAdjData,
            SouthAdjData,EastAdjData,WestAdjData FROM FullData WHERE DetailLevel=0
            AND PosX BETWEEN ? AND ? AND PosZ BETWEEN ? AND ? ORDER BY PosX,PosZ"""
    try:
        for x,z,version,compression,palette,*payloads in con.execute(sql,(west,east,north,south)):
            if (version,compression)!=(2,4) or not all(payloads):
                raise ValueError("Only the observed DH format + complete edge blobs are supported")
            # The name table is expanded during staging. Timings exclude SQLite and its decompression.
            blobs = [zstd.decompress(palette), *payloads]
            body = b"".join(struct.pack(">I", len(b))+b for b in blobs)
            digest.update(struct.pack(">ii",x,z)+body)
            (dest/f"{x}.{z}.dh").write_bytes(body)
            idx.append(f"{x} {z}\n")
    finally:
        con.close()
    if db.stat().st_mtime_ns != stamp:
        raise RuntimeError("Source changed, discard the test")
    (dest/"index.txt").write_text("".join(idx),encoding="ascii")
    print("existing",len(idx),"requested",size,"sha256",digest.hexdigest())


if __name__=="__main__":
    export(Path(sys.argv[1]),Path(sys.argv[2]),*map(int,sys.argv[3:]))
