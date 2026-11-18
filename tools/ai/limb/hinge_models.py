"""LIMB-2 hinge assets: block models (one per cell), blockstates, item models, loot tables for the 1x1 / 2x2 / 3x3 / 5x5
hinges. The shape is LimbHingeShape.material (same formula, same numbers - test_limb.py compares them): a "D" (half
cylinder toward the parent, a block toward the child) with a hub at each barrel end.

Each cell is voxelised at 1 px; only faces between a solid voxel and an empty one are kept (also across cells, so no
inner faces and nothing coplanar between neighbouring cells), merged into rectangles and written as zero-thickness
elements. Models are authored facing south (+z = toward the tip, the limb's right = -x); the blockstates turn them.

LIMB-4 (user 11-17 「趁早把刚做完的铰链推上去吧」「开始做2x2 3x3 5x5」): every standard hinge's block model is the approved look
instead (art/limb/preview/hinge.html, scaled to the size; the radaraddon:limb_hinge loader bakes it per cell,
tools/ai/test_limb_art.py checks it); the collision / outline shape stays this D (LimbHingeShape, the material() below). The
wide joint keeps the voxel look until its own is approved.

    python tools/ai/limb/hinge_models.py          # writes into src/main/resources
    python tools/ai/limb/hinge_models.py --check  # exits 1 if a written file differs
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
RES = ROOT / "src/main/resources"
SIZES = (1, 2, 3, 5)
TEX = {"body": "create:block/industrial_iron_block", "hub": "create:block/brass_block", "axle": "create:block/railway_casing",
       "plate": "create:block/andesite_casing"}
FACING_Y = {"south": 0, "west": 90, "north": 180, "east": 270}
# LIMB-4: the 1x1 hinge's model - the approved look, baked by the radaraddon:limb_hinge loader (limb/art/LimbHingeGeometry)
HINGE_ART = {"parent": "minecraft:block/block", "loader": "radaraddon:limb_hinge", "kind": "std",
             "textures": {"particle": "radaraddon:block/limb/plate"}}
# R3e (LIMB-3): the wide-angle joint - the 1x1 hinge's shape, copper hubs (placeholder; its own look: LIMB-4)
WIDE_ID = "limb_joint_wide"
WIDE_TEX = dict(TEX, hub="create:block/copper_casing")


def block_id(n):
    return "limb_joint" if n == 1 else f"limb_joint_{n}"


# ---- LimbHingeShape (keep in step with the Java) ----
def margin(n):
    return 1.0 / 16.0


def hub_length(n):
    return (2 if n <= 1 else 3 if n == 2 else 4 if n == 3 else 5) / 16.0


def hub_radius(n):
    return 0.42 * n / 2.0


def axle_radius(n):
    return 0.5 * hub_radius(n)


def groove_width(n):
    return n / 16.0


def groove_depth(n):
    return (1 if n <= 2 else 2) / 16.0


def material(n, x, y, z):
    if x < 0.0 or y < 0.0 or z < 0.0 or x > n or y > n or z > n:
        return 0
    c = n / 2.0
    r, e, h = c - margin(n), hub_length(n), hub_radius(n)
    dy, dz = y - c, z - c
    if x >= e and x <= n - e:
        g = groove_width(n) / 2.0
        if abs(x - n / 3.0) <= g or abs(x - 2.0 * n / 3.0) <= g:
            r -= groove_depth(n)
        if z >= c:
            return 1 if abs(dy) <= r else 0
        return 1 if dz * dz + dy * dy <= r * r else 0
    d2, a = dz * dz + dy * dy, axle_radius(n)
    if d2 <= a * a:
        return 3
    return 2 if min(x, n - x) >= 0.45 * e and d2 <= h * h else 0


def cell_coords(n, cell):
    return cell // (n * n), (cell // n) % n, cell % n


# ---- meshing ----
DIRS = {  # name: (axis, step)
    "east": (0, 1), "west": (0, -1), "up": (1, 1), "down": (1, -1), "south": (2, 1), "north": (2, -1)}


def end_uv(name, y0, y1, z0, z1, shift):
    """UV of a barrel-end face (east / west) as Minecraft would give it, with the texture moved by {shift} px in y and z
    (the piece never crosses a moved tile edge, so the UV stays inside 0..16)."""
    def mv(a, b):
        if not shift:
            return a, b
        return (a - shift, b - shift) if a >= shift else (a + shift, b + shift)
    y0, y1 = mv(y0, y1)
    z0, z1 = mv(z0, z1)
    if name == "east":
        return [16 - z1, 16 - y1, 16 - z0, 16 - y0]
    return [z0, 16 - y1, z1, 16 - y0]


def mesh(local, n, res=16, shift=0):
    """Elements for one block: local(vx, vy, vz) -> hinge-local point of that voxel centre (vx.. may run past 0..res-1).
    {shift}: px the barrel-end textures move by (8 for an even hinge: one tile centred on the hub, not four meeting there)."""
    def mat(v):
        return material(n, *local(*v))
    solid = {}
    for x in range(res):
        for y in range(res):
            for z in range(res):
                m = mat((x, y, z))
                if m:
                    solid[(x, y, z)] = m
    elements = []
    for name, (axis, step) in DIRS.items():
        # faces by plane: plane index -> {(u, v): texture}
        planes = {}
        for (x, y, z), m in solid.items():
            v = [x, y, z]
            v[axis] += step
            if mat(tuple(v)):
                continue
            tex = "hub" if m == 2 else "axle" if m == 3 else "body"
            if m == 1 and name == "south" and local(x, y, z)[2] >= n - 1.0 / 16.0:
                tex = "plate"
            plane = (x, y, z)[axis] + (1 if step > 0 else 0)
            uv_axes = [a for a in range(3) if a != axis]
            u, v = (x, y, z)[uv_axes[0]], (x, y, z)[uv_axes[1]]
            if shift and axis == 0:
                # keep pieces on one side of the moved tile edges
                tex = (tex, u * 16 // res >= shift, v * 16 // res >= shift)
            planes.setdefault(plane, {})[(u, v)] = tex
        for plane, faces in sorted(planes.items()):
            uv_axes = [a for a in range(3) if a != axis]
            left = dict(faces)
            for (u0, v0) in sorted(faces):
                tex = left.get((u0, v0))
                if tex is None:
                    continue
                u1 = u0
                while left.get((u1 + 1, v0)) == tex:
                    u1 += 1
                v1 = v0
                while all(left.get((u, v1 + 1)) == tex for u in range(u0, u1 + 1)):
                    v1 += 1
                for u in range(u0, u1 + 1):
                    for v in range(v0, v1 + 1):
                        del left[(u, v)]
                lo, hi = [0, 0, 0], [0, 0, 0]
                lo[axis] = hi[axis] = plane * 16 // res
                lo[uv_axes[0]], hi[uv_axes[0]] = u0 * 16 // res, (u1 + 1) * 16 // res
                lo[uv_axes[1]], hi[uv_axes[1]] = v0 * 16 // res, (v1 + 1) * 16 // res
                face = {"texture": "#" + (tex[0] if isinstance(tex, tuple) else tex)}
                if shift and axis == 0:
                    face["uv"] = end_uv(name, lo[1], hi[1], lo[2], hi[2], shift)
                if plane in (0, res):
                    face["cullface"] = name
                elements.append({"from": lo, "to": hi, "faces": {name: face}})
    return elements


def cell_local(n, cell):
    ik, ia, ib = cell_coords(n, cell)

    def local(vx, vy, vz):
        px, py, pz = (vx + 0.5) / 16.0, (vy + 0.5) / 16.0, (vz + 0.5) / 16.0
        return ia + 1.0 - px, ib + py, ik + pz   # facing south: limb right = -x
    return local


def item_local(n):
    def local(vx, vy, vz):
        return n * (1.0 - (vx + 0.5) / 16.0), n * (vy + 0.5) / 16.0, n * (vz + 0.5) / 16.0
    return local


def model(elements, parent="block/block", tex=TEX):
    return {"parent": parent, "textures": dict(tex, particle=tex["body"]), "elements": elements}


def files():
    out = {}
    tag = []
    for n in SIZES:
        bid = block_id(n)
        tag.append(f"radaraddon:{bid}")
        variants = {}
        for cell in range(n ** 3):
            name = bid if n == 1 else f"{bid}/c{cell}"
            # LIMB-4: the approved look (loader; each cell draws its share, user 11-17 「开始做2x2 3x3 5x5」), the collision stays the D
            out[f"assets/radaraddon/models/block/{name}.json"] = HINGE_ART if n == 1 else dict(HINGE_ART, size=n, cell=cell)
            for facing, y in FACING_Y.items():
                key = f"facing={facing}" if n == 1 else f"cell={cell},facing={facing}"
                v = {"model": f"radaraddon:block/{name}"}
                if y:
                    v["y"] = y
                variants[key] = v
        out[f"assets/radaraddon/blockstates/{bid}.json"] = {"variants": variants}
        # LIMB-4: every size's item shows the approved look at one block (the 1x1 model)
        item = {"parent": f"radaraddon:block/{block_id(1)}"} if n > 1 else {"parent": f"radaraddon:block/{bid}"}
        out[f"assets/radaraddon/models/item/{bid}.json"] = item
        entry = {"type": "minecraft:item", "name": f"radaraddon:{bid}"}
        pool = {"rolls": 1.0, "bonus_rolls": 0.0, "entries": [entry], "conditions": [{"condition": "minecraft:survives_explosion"}]}
        if n > 1:
            # one item per hinge: only cell 0 drops (LimbHingeBlock breaks cell 0 for a player breaking another)
            pool["conditions"].append({"condition": "minecraft:block_state_property", "block": f"radaraddon:{bid}",
                                       "properties": {"cell": "0"}})
        out[f"data/radaraddon/loot_tables/blocks/{bid}.json"] = {"type": "minecraft:block", "pools": [pool],
                                                                  "random_sequence": f"radaraddon:blocks/{bid}"}
    # R3e: the wide-angle joint (one cell, as the 1x1 hinge)
    tag.append(f"radaraddon:{WIDE_ID}")
    # LIMB-4: the approved style's 1x1 wide-angle look (loader kind wide); bend=up: the same turned over about the leg
    out[f"assets/radaraddon/models/block/{WIDE_ID}.json"] = dict(HINGE_ART, kind="wide")
    out[f"assets/radaraddon/models/block/{WIDE_ID}_up.json"] = dict(HINGE_ART, kind="wide", bend="up")
    variants = {}
    # R3h (user 11-18): bend=down / up - which way it bends (LimbWideJointBlock#BEND)
    for bend in ("down", "up"):
        for facing, y in FACING_Y.items():
            v = {"model": f"radaraddon:block/{WIDE_ID}" + ("_up" if bend == "up" else "")}   # LIMB-4: its own model per bend
            if y:
                v["y"] = y
            variants[f"bend={bend},facing={facing}"] = v
    out[f"assets/radaraddon/blockstates/{WIDE_ID}.json"] = {"variants": variants}
    out[f"assets/radaraddon/models/item/{WIDE_ID}.json"] = {"parent": f"radaraddon:block/{WIDE_ID}"}
    out[f"data/radaraddon/loot_tables/blocks/{WIDE_ID}.json"] = {"type": "minecraft:block", "pools": [
        {"rolls": 1.0, "bonus_rolls": 0.0, "entries": [{"type": "minecraft:item", "name": f"radaraddon:{WIDE_ID}"}],
         "conditions": [{"condition": "minecraft:survives_explosion"}]}], "random_sequence": f"radaraddon:blocks/{WIDE_ID}"}
    # LIMB-4 (user 11-18 「这个像机械动力的方块的方块还没美化吧」): the leg's base in the same style (loader kind base, a fixed block;
    # south-authored: the leg out of its south face, turned as the hinges)
    out["assets/radaraddon/models/block/limb_base.json"] = dict(HINGE_ART, kind="base")
    base_variants = {}
    for facing in ("north", "east", "south", "west"):
        v = {"model": "radaraddon:block/limb_base"}
        if FACING_Y[facing]:
            v["y"] = FACING_Y[facing]
        base_variants[f"facing={facing}"] = v
    out["assets/radaraddon/blockstates/limb_base.json"] = {"variants": base_variants}
    out["assets/radaraddon/models/item/limb_base.json"] = {"parent": "radaraddon:block/limb_base"}
    return out, tag


def dump(obj):
    return json.dumps(obj, indent=1, ensure_ascii=False) + "\n"


def main():
    check = "--check" in sys.argv
    out, _ = files()
    bad = []
    for rel, obj in sorted(out.items()):
        p = RES / rel
        text = dump(obj)
        if check:
            if not p.exists() or p.read_text(encoding="utf-8") != text:
                bad.append(rel)
        else:
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
    if check:
        for rel in bad[:10]:
            print("differs:", rel)
        return 1 if bad else 0
    counts = {n: sum(len(o.get("elements", [])) for r, o in out.items() if r.startswith(f"assets/radaraddon/models/block/{block_id(n)}")) for n in SIZES}
    print("wrote", len(out), "files; elements per size", counts)
    return 0


if __name__ == "__main__":
    sys.exit(main())
