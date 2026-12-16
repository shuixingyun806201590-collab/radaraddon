"""Check the baked templates independently of the generator and of Minecraft."""
import gzip
from pathlib import Path
import struct

TEMPLATES = Path(__file__).resolve().parents[4] / "src/main/resources/data/radaraddon/wonders58"
# A point names the solid floor block below a standing player.
VISITS = {
    1: [(0,7,5), (-9,7,-6), (10,7,-3), (10,31,-6)],
    2: [(10,1,0), (10,1,-11), (-14,1,-10), (-25,1,0)],
    3: [(-8,1,-22), (-35,1,-21), (15,1,-21), (35,1,-21),
        (-37,1,1), (-11,1,2), (13,1,1), (34,1,0), (-32,1,20),
        (-3,1,24), (-35,9,-21), (13,9,1), (-3,5,24)],
    4: [(0,7,5), (-9,7,-6)],
}


def load(kind):
    with gzip.open(TEMPLATES / f"{kind}.bin.gz", "rb") as stream:
        rx, rz, high, count = struct.unpack(">4H", stream.read(8))
        palette = ["air"]
        for _ in range(count):
            length = int.from_bytes(stream.read(2), "big")
            palette.append(stream.read(length).decode("ascii"))
        data = stream.read()
    assert len(data) == (2*rx + 1) * (2*rz + 1) * (high + 4)
    assert 0 < high <= 100 and 0 < count < 256 and len(set(palette)) == count + 1
    blocks = {}
    for index, block in enumerate(data):
        if block:
            row, y = divmod(index, high+4)
            z, x = divmod(row, 2*rx+1)
            blocks[x-rx, y-3, z-rz] = palette[block]
    return rx, rz, blocks


def supported(blocks):
    stack = [p for p in blocks if p[1] <= 0]
    seen = set(stack)
    while stack:
        x, y, z = stack.pop()
        for p in ((x+1,y,z), (x-1,y,z), (x,y+1,z), (x,y-1,z), (x,y,z+1), (x,y,z-1)):
            if p in blocks and p not in seen:
                seen.add(p)
                stack.append(p)
    assert len(seen) == len(blocks), ("floating blocks", sorted(blocks.keys()-seen)[:12])


def walking(kind, rx, rz, blocks):
    """Model dry pads, two-block clearance and one-block rises or drops."""
    def can_stand(p):
        x, y, z = p
        if abs(x)>rx or abs(z)>rz+1 or y<0 or (y and p not in blocks):
            return False
        if kind==3 and z>=30 and -16<=x<40:  # Exclude the wheel pit.
            return False
        return (x,y+1,z) not in blocks and (x,y+2,z) not in blocks

    start = (42,0,32) if kind==3 else (10 if kind==2 else 0, 0, rz+1)
    assert can_stand(start)
    stack = [start]
    visited = {start}
    while stack:
        x, y, z = stack.pop()
        for a,b in ((x+1,z), (x-1,z), (x,z+1), (x,z-1)):
            for j in (y, y+1, y-1):
                p = (a,j,b)
                if p in visited or not can_stand(p):
                    continue
                if j>y and (x,y+3,z) in blocks or j<y and (a,j+3,b) in blocks:
                    continue
                stack.append(p)
                visited.add(p)
    missing = set(VISITS[kind]) - visited
    assert not missing, ("no access", kind, missing)


if __name__ == "__main__":
    for kind in VISITS:
        rx, rz, blocks = load(kind)
        if kind == 3:
            assert blocks[0,3,32] == "iron_block"
            assert not any(x>=41 and z>=19 for x,y,z in blocks)
        supported(blocks)
        walking(kind, rx, rz, blocks)
        print(f"{kind}: {len(blocks)} supported blocks, {len(VISITS[kind])} reachable targets")
