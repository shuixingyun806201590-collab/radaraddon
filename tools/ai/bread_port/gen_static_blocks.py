#!/usr/bin/env python3
"""BREAD-B1 generator: the 225 shape-only mianbao blocks -> bread/init/BreadStaticBlocks.java (generated file).

  python -I tools/ai/bread_port/gen_static_blocks.py <decompiled src dir> <official2srg.tsrg> [--out FILE] [--ids CSV]

<decompiled src dir> is Vineflower 1.10.1 (-dgs=1) output of the mianbao 2.7.0 jar (it holds net/mcreator/myfirstmod).
The jar's code is SRG-named; names are translated with the Forge 47.2.0 official<->srg tsrg.

Strict: only the card §3.1 whitelist is accepted (property methods, overridden methods, constant returns, shapes).
Anything else fails with a list of what was not understood -- nothing is skipped silently. Output is deterministic.
The sources are read as text only; nothing from the jar is executed.
"""
import argparse
import csv
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
DEFAULT_IDS = ROOT / "docs/ai/evidence/bread-full/b1-blocks.csv"
DEFAULT_OUT = ROOT / "src/main/java/com/yourname/radaraddon/bread/init/BreadStaticBlocks.java"
PKG = "net/mcreator/myfirstmod"

PROPS_CLASS = "net/minecraft/world/level/block/state/BlockBehaviour$Properties"
ITEM_PROPS_CLASS = "net/minecraft/world/item/Item$Properties"
SOUND_CLASS = "net/minecraft/world/level/block/SoundType"
# card §3.1: property methods the generator accepts (official names) -> how their arguments are read
PROP_WHITELIST = {
    "of": "none", "sound": "sound", "strength": "floats", "noOcclusion": "none", "isRedstoneConductor": "pred",
    "lightLevel": "light", "noCollission": "none", "friction": "floats", "speedFactor": "floats",
    "jumpFactor": "floats", "instabreak": "none", "dynamicShape": "none", "requiresCorrectToolForDrops": "none",
    "emissiveRendering": "pred", "hasPostProcess": "pred",
}
FIELD_FACING = {
    "HorizontalDirectionalBlock.f_54117_": "HORIZONTAL",
    "DirectionalBlock.f_52588_": "DIRECTIONAL",
}
FIELD_FACE = "FaceAttachedHorizontalDirectionalBlock.f_53179_"
HDIRS = ["north", "east", "south", "west"]
ADIRS = ["north", "east", "south", "west", "up", "down"]
FACES = ["floor", "wall", "ceiling"]


class Fail(Exception):
    pass


def load_tsrg(path):
    """srg name -> official name, per class (and a global map for members)."""
    classes, members = {}, {}
    cur = None
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        if not line.startswith("\t"):
            parts = line.split()
            cur = parts[0]
            classes[cur] = {}
            continue
        if line.startswith("\t\t"):
            continue
        parts = line.strip().split()
        off, srg = parts[0], parts[-1]
        classes[cur][srg] = off
        members.setdefault(srg, off)
    return classes, members


def norm(s):
    return re.sub(r"\s+", " ", s).strip()


def balanced(s, i):
    """s[i] == '(' -> index of the matching ')'."""
    depth = 0
    for j in range(i, len(s)):
        c = s[j]
        if c == "(":
            depth += 1
        elif c == ")":
            depth -= 1
            if depth == 0:
                return j
    raise Fail("unbalanced parentheses")


def split_args(s):
    out, depth, cur = [], 0, ""
    for c in s:
        if c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
        if c == "," and depth == 0:
            out.append(cur.strip())
            cur = ""
        else:
            cur += c
    if cur.strip():
        out.append(cur.strip())
    return out


def method_blocks(src):
    """Top-level members of the (only) class: name -> (signature line, body). Indentation is Vineflower's 3 spaces."""
    out = {}
    for m in re.finditer(r"\n   ((?:public|protected|private)[^\n;=]*?)\b(\w+)\(([^)]*)\) \{\n(.*?)\n   \}", src, re.S):
        name = m.group(2)
        if name in out:
            raise Fail(f"overloaded method {name}")
        out[name] = (norm(m.group(1) + name + "(" + m.group(3) + ")"), m.group(4))
    return out


def parse_props(chain, tsrg_cls, tsrg_members, sounds):
    """'Properties.m_284310_().m_60918_(SoundType.f_56743_).m_60913_(5.0F, 80.0F)...' -> [(official, args)]."""
    calls = []
    i = 0
    if not chain.startswith("Properties."):
        raise Fail(f"properties do not start with Properties.: {chain[:60]}")
    i = len("Properties")
    while i < len(chain):
        m = re.compile(r"\.(\w+)\(").match(chain, i)
        if not m:
            raise Fail(f"cannot read property chain at: {chain[i:i + 60]}")
        srg = m.group(1)
        j = balanced(chain, m.end() - 1)
        args = chain[m.end():j]
        off = tsrg_cls.get(PROPS_CLASS, {}).get(srg)
        if off is None:
            raise Fail(f"unknown property method {srg} ({tsrg_members.get(srg, '?')})")
        kind = PROP_WHITELIST.get(off)
        if kind is None:
            raise Fail(f"property method not in whitelist: {off} ({srg})")
        a = split_args(args)
        if kind == "none":
            if a:
                raise Fail(f"{off} with arguments {args}")
            val = None
        elif kind == "sound":
            m2 = re.fullmatch(r"SoundType\.(f_\w+)", args)
            if not m2 or m2.group(1) not in sounds:
                raise Fail(f"sound not a SoundType constant: {args}")
            val = sounds[m2.group(1)]
        elif kind == "floats":
            if not a or not all(re.fullmatch(r"-?\d+(\.\d+)?F", x) for x in a):
                raise Fail(f"{off} arguments not float constants: {args}")
            val = a
        elif kind == "pred":
            if not re.fullmatch(r"\(bs, br, bp\) -> (true|false)", args):
                raise Fail(f"{off} predicate not constant: {args}")
            val = args.endswith("true")
        elif kind == "light":
            m2 = re.fullmatch(r"\w+ -> (\d+)", args)
            if not m2:
                raise Fail(f"lightLevel not constant: {args}")
            val = int(m2.group(1))
        calls.append((off, val))
        i = j + 1
    if not calls or calls[0][0] != "of":
        raise Fail("properties do not start with of()")
    return calls[1:]


BOX = r"m_49796_\((-?[\d.]+), (-?[\d.]+), (-?[\d.]+), (-?[\d.]+), (-?[\d.]+), (-?[\d.]+)\)"


def parse_shape_expr(e):
    e = e.strip()
    m = re.fullmatch(BOX, e)
    if m:
        return [m.groups()]
    m = re.fullmatch(r"Shapes\.m_83110_\((.*)\)", e)  # Shapes.or(a, b)
    if m:
        parts = split_args(m.group(1))
        if len(parts) != 2:
            raise Fail(f"Shapes.or with {len(parts)} args")
        return parse_shape_expr(parts[0]) + parse_shape_expr(parts[1])
    m = re.fullmatch(r"Shapes\.m_83124_\((.*)\)", e)  # Shapes.or(a, b...)
    if m:
        out = []
        for p in split_args(m.group(1)):
            out += parse_shape_expr(p)
        return out
    raise Fail(f"shape expression not understood: {e[:80]}")


def parse_cases(body, keys, label):
    """'case NORTH -> expr; ... default -> expr;' -> {key: boxes}. default fills every key not named."""
    out, default = {}, None
    for m in re.finditer(r"(case (\w+)|default) -> (.*?);\n", body + "\n"):
        boxes = parse_shape_expr(m.group(3))
        if m.group(2):
            k = m.group(2).lower()
            if k not in keys or k in out:
                raise Fail(f"{label}: case {k}")
            out[k] = boxes
        else:
            default = boxes
    for k in keys:
        if k not in out:
            if default is None:
                raise Fail(f"{label}: no shape for {k}")
            out[k] = default
    return out


def parse_face_cases(body, label):
    out = {}
    for m in re.finditer(r"case (FLOOR|WALL|CEILING):\s*yield (.*?);", body):
        k = m.group(1).lower()
        if k in out:
            raise Fail(f"{label}: face {k} twice")
        out[k] = parse_shape_expr(m.group(2))
    rest = re.sub(r"case (FLOOR|WALL|CEILING):\s*yield .*?;(\s*break;)?", "", body)
    rest = re.sub(r"default:\s*throw new IncompatibleClassChangeError\(\);", "", rest)
    if norm(rest) not in ("switch ((AttachFace)state.m_61143_(FACE)) { }",):
        raise Fail(f"{label}: face switch has more: {norm(rest)[:80]}")
    if sorted(out) != sorted(FACES):
        raise Fail(f"{label}: faces {sorted(out)}")
    return out


def parse_make_shapes(body, facing):
    b = body.strip()
    m = re.fullmatch(r"return this\.m_152458_\(state -> \{\s*return switch \(\(Direction\)state\.m_61143_\(FACING\)\) \{(.*)\};\s*\}\);", b, re.S)
    if not m:
        raise Fail("makeShapes is not getShapeForEachState(switch FACING)")
    inner = m.group(1)
    if facing == "FACE_ATTACHED":
        out = {}
        blocks = re.split(r"\n\s*(case \w+|default) -> \{", "\n" + inner)
        default = None
        named = {}
        for head, part in zip(blocks[1::2], blocks[2::2]):
            part = part.rsplit("}", 1)[0]
            faces = parse_face_cases(part, head)
            if head == "default":
                default = faces
            else:
                named[head.split()[1].lower()] = faces
        for d in HDIRS:
            faces = named.get(d, default)
            if faces is None:
                raise Fail(f"face shapes: no {d}")
            for f in FACES:
                out[f"{d}/{f}"] = faces[f]
        return out
    keys = ADIRS if facing == "DIRECTIONAL" else HDIRS
    return parse_cases(inner, keys, "makeShapes")


def expected_bodies(facing):
    if facing == "NONE":
        return {}
    fac = "FACING"
    out = {
        "rotate": f"return (BlockState)state.m_61124_({fac}, rot.m_55954_((Direction)state.m_61143_({fac})));",
        "mirror": f"return state.m_60717_(mirrorIn.m_54846_((Direction)state.m_61143_({fac})));",
    }
    if facing == "HORIZONTAL":
        out["createBlockStateDefinition"] = "super.m_7926_(builder); builder.m_61104_(new Property[]{FACING});"
        out["getStateForPlacement"] = ("BlockState state = super.m_5573_(context); return state == null ? null : "
                                       "(BlockState)state.m_61124_(FACING, context.m_8125_().m_122424_());")
    elif facing == "DIRECTIONAL":
        out["createBlockStateDefinition"] = "super.m_7926_(builder); builder.m_61104_(new Property[]{FACING});"
        out["getStateForPlacement"] = ("BlockState state = super.m_5573_(context); return state == null ? null : "
                                       "(BlockState)state.m_61124_(FACING, context.m_7820_().m_122424_());")
    elif facing == "FACE_ATTACHED":
        out["createBlockStateDefinition"] = "super.m_7926_(builder); builder.m_61104_(new Property[]{FACING, FACE});"
        out["getStateForPlacement"] = (
            "BlockState state = super.m_5573_(context); if (state == null) { return null; } else { return "
            "context.m_43719_().m_122434_() == Axis.Y ? (BlockState)((BlockState)state.m_61124_(FACE, "
            "context.m_43719_().m_122424_() == Direction.UP ? AttachFace.CEILING : AttachFace.FLOOR)) "
            ".m_61124_(FACING, context.m_8125_()) : (BlockState)((BlockState)state.m_61124_(FACE, AttachFace.WALL))"
            ".m_61124_(FACING, context.m_43719_()); }")
    return {k: norm(v) for k, v in out.items()}


EXPECTED_DEFAULT = {
    "NONE": None,
    "HORIZONTAL": "this.m_49959_((BlockState)((BlockState)this.f_49792_.m_61090_()).m_61124_(FACING, Direction.NORTH));",
    "DIRECTIONAL": "this.m_49959_((BlockState)((BlockState)this.f_49792_.m_61090_()).m_61124_(FACING, Direction.NORTH));",
    "FACE_ATTACHED": ("this.m_49959_((BlockState)((BlockState)((BlockState)this.f_49792_.m_61090_()).m_61124_(FACING, "
                      "Direction.NORTH)).m_61124_(FACE, AttachFace.WALL));"),
}


def parse_block(src, cls, tsrg_cls, tsrg_members, sounds):
    problems = []
    spec = {"cls": cls}
    # fields
    fields = re.findall(r"\n   (?:public|private|protected)(?: static)?(?: final)? [\w<>, ]+ (\w+) = ([^;]+);", src)
    facing, face = "NONE", False
    for name, val in fields:
        if name == "FACING" and val in FIELD_FACING:
            facing = FIELD_FACING[val]
        elif name == "FACE" and val == FIELD_FACE:
            face = True
        elif name == "shapes" and val == "this.makeShapes()":
            pass
        else:
            problems.append(f"field {name} = {val}")
    if face:
        if facing != "HORIZONTAL":
            problems.append("FACE without horizontal FACING")
        facing = "FACE_ATTACHED"
    spec["facing"] = facing
    if not re.search(rf"public class {cls} extends Block \{{", src):
        problems.append("not 'extends Block'")
    methods = method_blocks(src)
    # every class-level member line must be a field read above or a method read here (nothing missed silently)
    members = re.findall(r"\n   (?:public|private|protected)[^\n]*", src)
    if len(members) != len(fields) + len(methods):
        problems.append(f"class members not all understood ({len(members)} lines, {len(fields)} fields, {len(methods)} methods)")
    if re.search(r"\n   (?!(?:public|private|protected) |\}|\s)\S", src):
        problems.append("class-level line without access modifier")
    ctor = methods.pop(cls, None)
    if ctor is None:
        raise Fail("no constructor")
    cbody = norm(ctor[1])
    m = re.match(r"super\((Properties\..*?)\);(.*)$", cbody)
    if not m:
        raise Fail("constructor without super(Properties...)")
    sup = m.group(1)
    # the super(...) argument may itself end in ')' -> rebalance
    start = cbody.index("super(") + len("super")
    end = balanced(cbody, start)
    sup = cbody[start + 1:end]
    rest = cbody[end + 2:].strip()
    spec["props"] = parse_props(sup, tsrg_cls, tsrg_members, sounds)
    exp_def = EXPECTED_DEFAULT[facing]
    if (rest or None) != exp_def:
        problems.append(f"constructor tail: {rest[:100]}")
    exp = expected_bodies(facing)
    seen = {}
    for srg, (sig, body) in methods.items():
        off = tsrg_members.get(srg, srg)
        b = norm(body)
        seen[off] = b
        if off == "makeShapes":
            if "private ImmutableMap<BlockState, VoxelShape>" not in sig:
                problems.append(f"makeShapes signature {sig}")
            continue
        if off in exp:
            if b != exp[off]:
                problems.append(f"{off} body differs: {b[:120]}")
        elif off == "getShape":
            if b != "return (VoxelShape)this.shapes.get(state);":
                problems.append(f"getShape body: {b[:80]}")
        elif off == "getVisualShape":
            if b != "return Shapes.m_83040_();":
                problems.append(f"getVisualShape not Shapes.empty(): {b[:80]}")
            spec["visualEmpty"] = True
        elif off == "getLightBlock":
            m2 = re.fullmatch(r"return (\d+);", b)
            if not m2:
                problems.append(f"getLightBlock not constant: {b[:80]}")
            else:
                spec["lightBlock"] = int(m2.group(1))
        elif off == "propagatesSkylightDown":
            m2 = re.fullmatch(r"return (true|false);", b)
            if not m2:
                problems.append(f"propagatesSkylightDown not constant: {b[:80]}")
            else:
                spec["skylight"] = m2.group(1) == "true"
        elif off == "canConnectRedstone":
            m2 = re.fullmatch(r"return (true|false);", b)
            if not m2:
                problems.append(f"canConnectRedstone not constant: {b[:80]}")
            else:
                spec["redstone"] = m2.group(1) == "true"
        else:
            problems.append(f"method not in whitelist: {off} ({srg})")
    for k in exp:
        if k not in seen:
            problems.append(f"missing {k}")
    if facing == "NONE":
        for k in ("rotate", "mirror", "createBlockStateDefinition", "getStateForPlacement"):
            if k in seen:
                problems.append(f"{k} without FACING")
    if ("makeShapes" in seen) != ("getShape" in seen):
        problems.append("makeShapes and getShape must come together")
    if "makeShapes" in seen:
        if facing == "NONE":
            problems.append("makeShapes without FACING")
        else:
            mk = re.search(r"\n   private ImmutableMap<BlockState, VoxelShape> makeShapes\(\) \{\n(.*?)\n   \}", src, re.S)
            spec["shapes"] = parse_make_shapes(mk.group(1), facing)
    if problems:
        raise Fail("; ".join(problems))
    return spec


def jfloat(x):
    return x


def emit_props(props):
    out = "Properties.of()"
    for off, val in props:
        if val is None:
            out += f".{off}()"
        elif off == "sound":
            out += f".sound(SoundType.{val})"
        elif isinstance(val, list):
            out += f".{off}({', '.join(val)})"
        elif isinstance(val, bool):
            out += f".{off}((bs, br, bp) -> {'true' if val else 'false'})"
        elif off == "lightLevel":
            out += f".lightLevel(s -> {val})"
        else:
            raise Fail(f"cannot emit {off}")
    return out


def emit_spec(spec):
    out = f"BreadStaticSpec.of(BreadStaticFacing.{spec['facing']})"
    if spec.get("visualEmpty"):
        out += ".visualEmpty()"
    if "lightBlock" in spec:
        out += f".lightBlock({spec['lightBlock']})"
    if "skylight" in spec:
        out += f".skylight({'true' if spec['skylight'] else 'false'})"
    if "redstone" in spec:
        out += f".redstone({'true' if spec['redstone'] else 'false'})"
    for key, boxes in (spec.get("shapes") or {}).items():
        nums = ", ".join(", ".join(b) for b in boxes)
        out += f"\n\t\t\t\t.shape(\"{key}\", {nums})"
    return out


def read_registry(base):
    blk = (base / "init/MianbaosModernwarfareModBlocks.java").read_text(encoding="utf-8")
    itm = (base / "init/MianbaosModernwarfareModItems.java").read_text(encoding="utf-8")
    order, consts = [], {}
    for m in re.finditer(r"RegistryObject<Block> (\w+) = REGISTRY\.register\(\s*\"([a-z0-9_]+)\",\s*(?:\(\) -> new )?(\w+)(?:::new|\(\))\s*\)", blk):
        order.append(m.group(2))
        consts[m.group(2)] = (m.group(1), m.group(3))
    return order, consts, itm


def item_props(itm, const, tsrg_cls):
    m = re.search(r"RegistryObject<Item> \w+ = block\(\s*MianbaosModernwarfareModBlocks\.%s\b(.*?)\);" % const, itm, re.S)
    if not m:
        raise Fail(f"no block item for {const}")
    extra = norm(m.group(1))
    if extra == "":
        return []
    m2 = re.fullmatch(r", new Properties\(\)((?:\.\w+\([^()]*\))*)", extra)
    if not m2:
        raise Fail(f"block item properties not understood: {extra}")
    out = []
    for srg, arg in re.findall(r"\.(\w+)\(([^()]*)\)", m2.group(1)):
        off = tsrg_cls.get(ITEM_PROPS_CLASS, {}).get(srg)
        if off != "stacksTo" or not re.fullmatch(r"\d+", arg):
            raise Fail(f"block item property not in whitelist: {off or srg}({arg})")
        out.append((off, arg))
    # jar: block(block) -> new BlockItem(block, new Properties()); check the helper once
    helper = norm(itm[itm.index("private static RegistryObject<Item> block("):])
    if helper != norm("""private static RegistryObject<Item> block(RegistryObject<Block> block) {
      return block(block, new Properties());
   }

   private static RegistryObject<Item> block(RegistryObject<Block> block, Properties properties) {
      return REGISTRY.register(block.getId().m_135815_(), () -> new BlockItem((Block)block.get(), properties));
   }
}"""):
        raise Fail("Items.block(...) helpers are not new BlockItem(block, properties) with new Properties() default")
    return out


HEADER = """// GENERATED by tools/ai/bread_port/gen_static_blocks.py -- do not edit by hand; re-run the generator.
// Source: mianbao's ModernWarfare 2.7.0 jar (origin/vendor/mianbao-2.7.0), decompiled with Vineflower 1.10.1 -dgs=1,
// names via Forge 47.2.0 official<->srg; block list docs/ai/evidence/bread-full/b1-blocks.csv (BREAD-B1).
package com.yourname.radaraddon.bread.init;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.yourname.radaraddon.bread.block.BreadStaticBlock;
import com.yourname.radaraddon.bread.block.BreadStaticFacing;
import com.yourname.radaraddon.bread.block.BreadStaticSpec;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraftforge.registries.RegistryObject;

/** BREAD-B1: the %d shape-only mianbao blocks and their block items (jar registration order). */
public final class BreadStaticBlocks {
	private static final List<RegistryObject<Block>> BLOCKS_MUT = new ArrayList<>();
	private static final List<RegistryObject<Item>> ITEMS_MUT = new ArrayList<>();
	public static final List<RegistryObject<Block>> BLOCKS = Collections.unmodifiableList(BLOCKS_MUT);
	public static final List<RegistryObject<Item>> ITEMS = Collections.unmodifiableList(ITEMS_MUT);
	private static boolean done;

	private BreadStaticBlocks() {}

	/** Adds the entries to the bread DeferredRegisters; call before they are registered on the mod bus. */
	public static void init() {
		if (done) {
			return;
		}
		done = true;
%s	}

	private static void reg(String id, Properties props, BreadStaticSpec spec, int stacksTo) {
		RegistryObject<Block> block = MianbaosModernwarfareModBlocks.REGISTRY.register(id, () -> com.yourname.radaraddon.bread.block.BreadHmgRules.isStandId(id)
                ? new com.yourname.radaraddon.bread.block.BreadHmgStandBlock(spec) : new BreadStaticBlock(props, spec));
		BLOCKS_MUT.add(block);
		ITEMS_MUT.add(MianbaosModernwarfareModItems.REGISTRY.register(id,
				() -> new BlockItem(block.get(), stacksTo > 0 ? new Item.Properties().stacksTo(stacksTo) : new Item.Properties())));
	}
"""


def generate(src_dir, tsrg, ids_csv):
    tsrg_cls, tsrg_members = load_tsrg(tsrg)
    sounds = {srg: off for srg, off in tsrg_cls.get(SOUND_CLASS, {}).items() if srg.startswith("f_")}
    base = Path(src_dir) / PKG
    order, consts, itm = read_registry(base)
    ids = [r["id"] for r in csv.DictReader(open(ids_csv, encoding="utf-8"))]
    wanted = set(ids)
    if len(wanted) != len(ids):
        raise Fail("duplicate ids in list")
    missing = wanted - set(order)
    if missing:
        raise Fail(f"ids not registered in the jar: {sorted(missing)}")
    failures, entries = [], []
    for bid in order:
        if bid not in wanted:
            continue
        const, cls = consts[bid]
        path = base / "block" / f"{cls}.java"
        try:
            src = path.read_text(encoding="utf-8")
            spec = parse_block(src, cls, tsrg_cls, tsrg_members, sounds)
            spec["item"] = item_props(itm, const, tsrg_cls)
            entries.append((bid, spec))
        except Fail as e:
            failures.append(f"{bid} ({cls}): {e}")
    if failures:
        raise Fail("not understood:\n  " + "\n  ".join(failures))
    chunks, calls = [], []
    per = 40
    for n in range(0, len(entries), per):
        name = f"part{n // per}"
        calls.append(f"\t\t{name}();\n")
        body = ""
        for bid, spec in entries[n:n + per]:
            stack = spec["item"][0][1] if spec["item"] else "0"
            body += f"\t\treg(\"{bid}\", {emit_props(spec['props'])},\n\t\t\t\t{emit_spec(spec)}, {stack});\n"
        chunks.append(f"\n\tprivate static void {name}() {{\n{body}\t}}\n")
    text = HEADER % (len(entries), "".join(calls)) + "".join(chunks) + "}\n"
    return text, entries


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("src")
    ap.add_argument("tsrg")
    ap.add_argument("--out", default=str(DEFAULT_OUT))
    ap.add_argument("--ids", default=str(DEFAULT_IDS))
    a = ap.parse_args()
    try:
        text, entries = generate(a.src, a.tsrg, a.ids)
    except Fail as e:
        print("gen_static_blocks: FAIL", e, file=sys.stderr)
        return 1
    Path(a.out).write_text(text, encoding="utf-8", newline="\n")
    kinds = {}
    for _, s in entries:
        kinds[s["facing"]] = kinds.get(s["facing"], 0) + 1
    print(f"gen_static_blocks: {len(entries)} blocks -> {a.out} {sorted(kinds.items())}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
