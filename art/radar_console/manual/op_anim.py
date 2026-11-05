"""PL-008 operating animations: the two console templates operated step by step (switches thrown, knobs turned, lamps
and screens coming on), rendered from the REAL part meshes.

Pipeline: steps below -> per-part state variants -> tools/ai/test_console_a3.py harness dumps one mesh per variant
(A3_ANIM_SCRIPT) -> frames = blocks + each part's state at that moment, re-rendered only when a state or screen changes;
a pulsing ring marks the part being operated. Outputs:
  art/radar_console/manual/op_<scene>.mp4            captioned (Chinese), 8 fps
  assets/.../textures/gui/console_manual/anim/<scene>_NN.png   in-game frames (no caption, 4 fps, 512 wide)
  console_manual/data.json "anim" + lang keys console.manual.anim.<scene>.<i>(.d) (zh_cn + en_us)
Usage: python3 op_anim.py [scene ...]      (scenes: search, fc, ant; default all)
"""
import json
import math
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
sys.path.insert(0, str(HERE.parent / "a3"))
sys.path.insert(0, str(ROOT / "tools/ai"))
import render_a3 as ra  # noqa: E402

ASSETS = ROOT / "src/main/resources/assets/radaraddon"
FONT = "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc"
W, H = 960, 560
FPS, GAME_FPS, GAME_W = 8, 4, 512

OFF = {"pwr": {"Pos": ("b", 0)}, "tx": {"Pos": ("b", 0)}}


def S(caption_zh, caption_en, focus, secs, changes=None, tween=None, screens=None):
    """One step: final overrides {part: {key: (type, value)}}, optional tween {part: {key: (from, to)}} (floats),
    screens {crt part: mode} (off / on / sweep / mark / select / scope / range)."""
    return {"zh": caption_zh, "en": caption_en, "focus": focus, "secs": secs, "changes": changes or {},
            "tween": tween or {}, "screens": screens or {}}


def f(v):
    return ("f", v)


def b(v):
    return ("b", v)


def z(v):
    return ("z", 1 if v else 0)


def s(v):
    return ("s", v)


SCENES = {
    "search": {
        "tpl": "search_operator", "tag": "-", "cam": ((-2.0, 2.75, -3.5), (-2.0, 0.8, -0.5)),
        "init": {"pwr": {"Pos": b(0)}, "tx": {"Pos": b(0)}, "range": {"Val": f(0.2)}, "gain": {"Val": f(0.5)},
                 "sector_ctr": {"Ang": f(0)}, "sector_w": {"Ang": f(45)}, "az": {"Ang": f(270)}, "rng_mark": {"Val": f(0.5)},
                 "az_meter": {"Val": f(0)}, "rng_meter": {"Val": f(0)}, "az_dig": {"Val": f(0)}, "cnt_dig": {"Val": f(0)}, "rng_dig": {"Val": f(0)}},
        "screens": {"ppi": "off", "bscope": "off", "ascope": "off"},
        "steps": [
            S("站到台前（坐椅子也行）。台子刚摆好，整台还没通电。", "Stand at the console (or sit). It is built but not powered.", None, 2.0),
            S("PWR 拨杆扳上：雷达开机，WARM 灯亮，开始预热。", "Flip PWR up: the radar powers on and WARM lights while it warms up.", "pwr", 2.2,
              {"pwr": {"Pos": b(1)}, "warm": {"On": z(1)}}),
            S("预热完成：WARM 灭，PWR OK 亮。", "Warm-up done: WARM goes out, PWR OK lights.", "pwr_ok", 1.8,
              {"warm": {"On": z(0)}, "pwr_ok": {"On": z(1)}}),
            S("TX 拨杆扳上：开始发射。TX ON、ANT 灯亮，PPI 开始扫描。", "Flip TX up: transmitting. TX ON and ANT light, the PPI starts sweeping.", "tx", 2.4,
              {"tx": {"Pos": b(1)}, "tx_on": {"On": z(1)}, "ant_ok": {"On": z(1)}}, screens={"ppi": "sweep", "bscope": "on", "ascope": "on"}),
            S("RANGE 旋钮（6 档）转到第 4 档，量程 4 km；量程表和 RANGE M 跟着变。", "Turn RANGE (6 steps) to step 4 = 4 km; the range meter and RANGE M follow.", "range", 2.4,
              {"range": {"Val": f(0.6)}, "rng_meter": {"Val": f(4000)}, "rng_dig": {"Val": f(4000)}}, {"range": {"Val": (0.2, 0.6)}}),
            S("SECTOR 手轮：按住右键拖动，把扇扫中心转到 60°。", "SECTOR wheel: hold right-click and drag the sector centre to 60°.", "sector_ctr", 2.2,
              {"sector_ctr": {"Ang": f(60)}, "az_meter": {"Val": f(60)}, "az_dig": {"Val": f(60)}}, {"sector_ctr": {"Ang": (0, 60)}}),
            S("WIDTH 手轮：扇扫宽度放到 75°。", "WIDTH wheel: widen the sector to 75°.", "sector_w", 2.0,
              {"sector_w": {"Ang": f(75)}}, {"sector_w": {"Ang": (45, 75)}}),
            S("GAIN 调高一点，MTI 拨上压地杂波。", "Raise GAIN a little and flip MTI on to suppress clutter.", "gain", 2.0,
              {"gain": {"Val": f(0.8)}, "mti": {"Pos": b(1)}}, {"gain": {"Val": (0.5, 0.8)}}),
            S("看屏幕：PPI 上出现回波，CONTACTS 显示 3 个目标。", "Watch the scopes: echoes on the PPI, CONTACTS shows 3.", "ppi", 2.4,
              {"cnt_dig": {"Val": f(3)}}),
            S("AZ MARK 手轮：方位标线转到目标（135°）。", "AZ MARK wheel: swing the azimuth line onto the target (135°).", "az", 2.4,
              {"az": {"Ang": f(135)}}, {"az": {"Ang": (270, 135)}}, {"ppi": "mark"}),
            S("RNG MARK 旋钮：距离标线放到目标附近。", "RNG MARK knob: put the range line near the target.", "rng_mark", 2.0,
              {"rng_mark": {"Val": f(0.62)}}, {"rng_mark": {"Val": (0.5, 0.62)}}),
            S("按 MARK：两条标线交点最近的回波被选中（PPI 上出现方框）。", "Press MARK: the echo nearest the crossing is selected (box on the PPI).", "mark", 2.2,
              {"mark": {"Down": z(1)}}, screens={"ppi": "select"}),
            S("按 IFF 询问选中的目标，回答从 IFF REPLY 端子出来。", "Press IFF to interrogate the target; the answer comes out of the IFF REPLY terminal.", "iff", 2.0,
              {"mark": {"Down": z(0)}, "iff": {"Down": z(1)}}),
            S("按 FCR（TO FC）：把选中的目标交给火控雷达。", "Press FCR (TO FC): hand the selected target to the fire-control radar.", "fcr", 2.0,
              {"iff": {"Down": z(0)}, "fcr": {"Down": z(1)}}),
            S("DLINK 拨杆扳上：数据链开，DLINK 灯亮。搜索席操作完成。", "Flip DLINK up: data link on, DLINK lights. Search seat done.", "dlink", 2.4,
              {"fcr": {"Down": z(0)}, "dlink": {"Pos": b(1)}, "dl_ok": {"On": z(1)}}),
        ],
    },
    "fc": {
        "tpl": "fire_control", "tag": "fc_", "cam": ((3.0, 2.75, -3.5), (3.0, 0.8, -0.5)),
        "init": {"pwr": {"Pos": b(0)}, "tx": {"Pos": b(0)}, "range": {"Val": f(0.2)}, "az": {"Ang": f(0)}, "rng": {"Val": f(0.5)},
                 "rng_dig": {"Val": f(0)}, "rdy_dig": {"Val": f(0)}, "ttg": {"Val": f(0)}, "qual": {"Val": f(0)}, "gate": {"Val": f(0.5)}},
        "screens": {"ppi": "off", "escope": "off", "fcscope": "off", "fcrng": "off"},
        "steps": [
            S("火控席：右起第 1 列是指示雷达，先把它打开。", "Fire-control seat: the rightmost column is the designation radar; start there.", None, 2.0),
            S("PWR、TX 扳上：指示雷达开机发射，PPI 开始扫描。", "PWR and TX up: the designation radar powers on and transmits; the PPI sweeps.", "pwr", 2.4,
              {"pwr": {"Pos": b(1)}, "tx": {"Pos": b(1)}}, screens={"ppi": "sweep"}),
            S("RANGE 旋钮选量程。", "RANGE knob picks the range.", "range", 2.0, {"range": {"Val": f(0.6)}}, {"range": {"Val": (0.2, 0.6)}}),
            S("AZ 手轮把方位线转到目标，RNG 旋钮放距离线。", "AZ wheel onto the target bearing, RNG knob onto its range.", "az", 2.4,
              {"az": {"Ang": f(135)}, "rng": {"Val": f(0.62)}}, {"az": {"Ang": (0, 135)}, "rng": {"Val": (0.5, 0.62)}}, {"ppi": "mark"}),
            S("按 MARK：标记目标。", "Press MARK to mark the target.", "mark", 2.0, {"mark": {"Down": z(1)}}, screens={"ppi": "select"}),
            S("FC PWR 扳上：本台自带的火控雷达（用核心绑的天线）开机，FC ON 亮。", "FC PWR up: the console's own fire-control radar (on the core's antenna) powers up, FC ON lights.", "fcpwr", 2.4,
              {"mark": {"Down": z(0)}, "fcpwr": {"Pos": b(1)}, "fcon": {"On": z(1)}}, screens={"escope": "on"}),
            S("MAN 拨杆扳上：转手动跟踪。火控两屏亮起。", "MAN up: manual tracking. Both FC scopes light up.", "man", 2.2,
              {"man": {"Pos": b(1)}}, screens={"fcscope": "scope", "fcrng": "range"}),
            S("SLAVE 扳上：发射架跟着火控视线预指。", "SLAVE up: the launchers follow the radar's line of sight.", "slave", 2.0, {"slave": {"Pos": b(1)}}),
            S("TRACK 操纵杆：右键进入操控，移动鼠标把波门框推到回波上，再右键退出。", "TRACK stick: right-click to take it, move the mouse to push the gate onto the echo, right-click to let go.", "stick", 2.6,
              {"stick": {"X": f(0.0), "Y": f(0.0)}}, {"stick": {"X": (0.0, 0.7), "Y": (0.0, 0.4)}}),
            S("GATE 推子：距离门推到回波距离，目标进门 IN GATE 亮。", "GATE slider: move the range gate onto the echo; IN GATE lights.", "gate", 2.4,
              {"gate": {"Val": f(0.72)}, "ingate": {"On": z(1)}}, {"gate": {"Val": (0.5, 0.72)}}),
            S("IFF 面板：拨轮是本船应答码，按黑钮询问；无应答，琥珀灯亮。", "IFF panel: the wheels hold our code; press the black button; amber = no reply.", "iff", 2.6,
              {"iff": {"Down": z(1), "Unknown": z(1)}}),
            S("按 LOCK：捕获波门里的目标。LOCK、TRACK 字牌亮，QUAL 上升，RANGE M 显示斜距。", "Press LOCK: the gate target is captured. LOCK and TRACK light, QUAL rises, RANGE M shows slant range.", "lock", 2.8,
              {"iff": {"Down": z(0)}, "lock": {"Down": z(1), "On": z(1)}, "lockann": {"On": z(1)}, "trk": {"On": z(1)}, "ingate": {"On": z(0)},
               "qual": {"Val": f(0.8)}, "rng_dig": {"Val": f(2350)}}, {"qual": {"Val": (0.0, 0.8)}}),
            S("WPN 选择开关选武器，READY 显示就绪弹数。", "WPN selector picks the weapon; READY shows rounds ready.", "wpn", 2.2,
              {"lock": {"Down": z(0), "On": z(1)}, "wpn": {"Pos": b(1)}, "rdy_dig": {"Val": f(4)}}),
            S("ARM 钥匙：转到开，发射许可。", "ARM key: turn on to permit launch.", "arm", 2.0, {"arm": {"Pos": b(1)}}),
            S("掀开 FIRE 的保护罩……", "Lift the FIRE guard…", "fire", 1.8, {"fire": {"Cover": z(1)}}),
            S("……按下 FIRE：弹离架，MSL AWAY 亮，TTG 开始倒数。", "…press FIRE: the round leaves, MSL AWAY lights, TTG counts down.", "fire", 2.6,
              {"fire": {"Cover": z(1), "Down": z(1)}, "away": {"On": z(1)}, "ttg": {"Val": f(6.0)}}, {"ttg": {"Val": (6.0, 3.5)}}),
            S("TTG 归零：命中，HIT 字牌亮 3 秒。", "TTG reaches zero: hit, HIT lights for 3 s.", "hit", 2.6,
              {"fire": {"Down": z(0)}, "ttg": {"Val": f(0.0)}, "hit": {"On": z(1)}}, {"ttg": {"Val": (3.5, 0.0)}}),
        ],
    },
    "ant": {
        "tpl": "fire_control", "tag": "fc_", "cam": ((4.45, 2.05, -2.1), (4.4, 0.95, -0.45)),
        "init": {"ant": {"Name": s("OWN1"), "Bound": s("OWN1"), "Count": b(3), "Pos": b(0)}, "fcpwr": {"Pos": b(1)}, "fcon": {"On": z(1)}},
        "screens": {"ppi": "sweep", "escope": "on", "fcscope": "scope", "fcrng": "range"},
        "steps": [
            S("A射B导，A 船这边：火控现在绑的是本船的碟 OWN1（BOUND 绿灯亮）。", "A fires, B guides, on ship A: the FCR is bound to our own dish OWN1 (BOUND green).", "ant", 2.4),
            S("前提：B 船已把它的碟 SHR 共享，两船 IFF 码相同。", "Prerequisite: ship B has shared its dish (SHR) and both ships use the same IFF code.", "iff", 2.4),
            S("ANT 选择钮右键一下：换到下一个候选碟 BRAVO2。", "Right-click the ANT selector: next candidate, BRAVO2.", "ant", 2.0,
              {"ant": {"Pos": b(1), "Name": s("BRAVO2")}}),
            S("再右键一下：BRAVO，就是 B 船分享出来的碟。", "Again: BRAVO, the dish ship B shared.", "ant", 2.0, {"ant": {"Pos": b(2), "Name": s("BRAVO")}}),
            S("按 SHR（白钮）：火控远程绑上 B 的碟，名牌显示 OK。", "Press SHR (white): the FCR binds B's dish remotely; the window reads OK.", "ant", 2.4,
              {"ant": {"Btn": b(1), "Msg": b(1), "Bound": s("BRAVO"), "Remote": z(1)}}),
            S("BOUND 绿灯 + REMOTE 琥珀灯：远程绑定完成。接下来照常 LOCK、FIRE：弹从 A 出，B 照射。", "BOUND green + REMOTE amber: remote bind done. Then LOCK and FIRE as usual: the round leaves A, B illuminates.", "ant", 2.8,
              {"ant": {"Btn": b(0), "Msg": b(0)}}),
        ],
    },
}


# ---------------------------------------------------------------- frames

def timeline(sc):
    """-> list of (step index, t in step 0..1) per frame at FPS, and per-step start seconds."""
    frames, starts, t0 = [], [], 0.0
    for i, st in enumerate(sc["steps"]):
        starts.append(round(t0, 3))
        n = max(1, round(st["secs"] * FPS))
        frames += [(i, k / max(1, n - 1)) for k in range(n)]
        t0 += st["secs"]
    return frames, starts


def states_at(sc, step, u):
    """part -> {key: (type, value)} overrides at (step, progress u)."""
    cur = {p: dict(v) for p, v in sc["init"].items()}
    for i in range(step + 1):
        st = sc["steps"][i]
        for p, kv in st["changes"].items():
            cur.setdefault(p, {}).update(kv)
        if i == step:
            e = min(1.0, u * 1.6)  # move during the first ~60 % of the step, then hold
            e = e * e * (3 - 2 * e)
            for p, kv in st["tween"].items():
                for k, (a, b_) in kv.items():
                    cur.setdefault(p, {})[k] = ("f", a + (b_ - a) * e)
    return cur


def screens_at(sc, step):
    cur = dict(sc["screens"])
    for i in range(step + 1):
        cur.update(sc["steps"][i]["screens"])
    return cur


def vkey(state):
    return " ".join(f"{k}={t}:{(round(v, 3) if t == 'f' else v)}" for k, (t, v) in sorted(state.items()))


def ppi_picture(sweep, mode, n=128):
    bg, fg = np.array([14, 11, 7]) / 255.0, np.array([255, 168, 38]) / 255.0
    img = np.zeros((n, n, 4), np.float32)
    img[..., 3] = 1
    if mode == "off":
        img[..., :3] = bg * 0.6
        return img
    yy, xx = np.mgrid[0:n, 0:n] / (n - 1) * 2 - 1
    r = np.hypot(xx, yy)
    ang = (np.degrees(np.arctan2(yy, xx)) + 360) % 360
    a = 0.3 * (np.abs((r * 4) % 1 - 0.5) > 0.47) * (r < 1)
    a += 0.6 * np.clip(1 - ((sweep - ang) % 360) / 70, 0, 1) * (r < 0.98)
    blips = ((0.3, -0.4), (-0.5, 0.2), (math.cos(math.radians(135)) * 0.62, math.sin(math.radians(135)) * 0.62))
    for bx, by in blips:
        age = ((sweep - (math.degrees(math.atan2(by, bx)) % 360)) % 360) / 360
        a += (1 - 0.6 * age) * np.exp(-((xx - bx) ** 2 + (yy - by) ** 2) / 0.002)
    if mode in ("mark", "select"):
        th = math.radians(135)
        d = np.abs(xx * math.sin(th) - yy * math.cos(th))
        a += 0.6 * ((d < 0.012) & ((xx * math.cos(th) + yy * math.sin(th)) > 0) & (r < 0.98))
        a += 0.5 * (np.abs(r - 0.62) < 0.01)
    a = np.clip(a, 0, 1)[..., None]
    img[..., :3] = bg * (1 - a) + fg * a
    if mode == "select":
        cx, cy = blips[2]
        box = (np.abs(xx - cx) < 0.09) & (np.abs(yy - cy) < 0.09) & ~((np.abs(xx - cx) < 0.07) & (np.abs(yy - cy) < 0.07))
        img[box, :3] = np.array([255, 238, 102]) / 255.0
    return img


def png_picture(path, mode):
    im = np.asarray(Image.open(path).convert("RGB").resize((128, 128), Image.NEAREST), np.float32) / 255.0
    out = np.ones((128, 128, 4), np.float32)
    out[..., :3] = im if mode != "off" else np.array([14, 11, 7]) / 255.0 * 0.6
    return out


def set_screens(scr, sweep):
    """render_a3 CRT sprite names -> pictures for this frame."""
    a3 = HERE.parent / "a3"
    m = {}
    for part, mode in scr.items():
        if part == "ppi":
            m["__ppi"] = ppi_picture(sweep, mode if mode != "on" else "sweep")
        elif part == "fcscope":
            m["__fcscope"] = png_picture(a3 / "fc3_scope_clean.png", mode)
        elif part == "fcrng":
            m["__fcrange"] = png_picture(a3 / "fc3_range_clean.png", mode)
        else:
            kind = {"ascope": "__ascope", "bscope": "__bscope", "escope": "__escope"}[part]
            m[kind] = ra.crt_picture(kind) if mode != "off" else ppi_picture(0, "off")
    ra._tex.update(m)
    return tuple(sorted((k, mode) for k, mode in scr.items()))


def project(cam, P):
    eye, r, u, fwd = cam
    d = P - eye
    zc = float(d @ fwd)
    focal = (H / 2) / math.tan(math.radians(50) / 2)
    return W / 2 + float(d @ r) / zc * focal, H / 2 - float(d @ u) / zc * focal


def overlay(im, pos, phase, caption=None, counter=None):
    g = ImageDraw.Draw(im, "RGBA")
    if pos:
        x, y = pos
        rr = 18 + 5 * math.sin(phase * 2 * math.pi)
        g.ellipse((x - rr, y - rr, x + rr, y + rr), outline=(255, 238, 102, 230), width=4)
        g.ellipse((x - rr - 6, y - rr - 6, x + rr + 6, y + rr + 6), outline=(255, 168, 38, 110), width=2)
    if caption:
        fnt = ImageFont.truetype(FONT, 24)
        g.rectangle((0, H - 58, W, H), fill=(10, 8, 5, 215))
        g.text((18, H - 44), caption, font=fnt, fill=(255, 217, 160, 255))
        if counter:
            g.text((W - 18 - g.textlength(counter, font=fnt), H - 44), counter, font=fnt, fill=(176, 128, 64, 255))
    return im


def build(name, work):
    sc = SCENES[name]
    frames, starts = timeline(sc)
    # 1. variants
    variants, frame_vars = {}, []
    for step, u in frames:
        st = states_at(sc, step, u)
        fv = {}
        for p, kv in st.items():
            key = (p, vkey(kv))
            if key not in variants:
                variants[key] = f"{name}{len(variants)}"
            fv[p] = variants[key]
        frame_vars.append(fv)
    script = work / f"{name}.anim"
    tag = sc["tag"]
    script.write_text("".join(f"variant {tag} {vid} {p} {k}\n" for (p, k), vid in variants.items()), encoding="utf-8")
    # base variant (template state) for every part not overridden
    tpl = json.loads((ROOT / f"src/main/resources/data/radaraddon/console_templates/{sc['tpl']}.json").read_text(encoding="utf-8"))
    with open(script, "a", encoding="utf-8") as fh:
        for p in tpl["parts"]:
            fh.write(f"variant {tag} base_{name}_{p['id']} {p['id']}\n")
    # 2. dump meshes via the A3 harness
    import console_fixtures as fx
    import test_console_a3 as a3t
    dump = work / f"{name}_mesh.txt"
    os.environ["A3_ANIM_SCRIPT"] = str(script)
    kw = {"dump": dump}
    if tag != "-":
        kw.update(path=a3t.FC_TEMPLATE, tag=tag)
    ok, log = fx.compile_run(a3t.tree(**kw), "A3Checks", timeout=600)
    if not ok:
        raise SystemExit(log[-3000:])
    ra.ANCHORS.clear()
    scenes, blocks, _ = ra.load(dump)
    pre = "" if tag == "-" else tag
    base = ra.block_quads(blocks[pre + "front"]) + ra.ground(-0.0005, -7, 8, -4, 4)
    anchors = ra.ANCHORS.get(pre + "front", {})
    cam = ra.look_at(np.array(sc["cam"][0]), np.array(sc["cam"][1]))
    part_ids = [p["id"] for p in tpl["parts"]]
    # 3. render
    raw_dir, cap_dir = work / f"{name}_raw", work / f"{name}_cap"
    for d in (raw_dir, cap_dir):
        shutil.rmtree(d, ignore_errors=True)
        d.mkdir()
    last_key, last_img = None, None
    for i, ((step, u), fv) in enumerate(zip(frames, frame_vars)):
        tsec = i / FPS
        scr_key = set_screens(screens_at(sc, step), (tsec * 60 + 200) % 360)
        sweep_bucket = int(tsec * 2) if any(m in ("sweep", "mark", "select", "on") for _, m in scr_key if _ == "ppi") else 0
        key = (tuple(sorted(fv.items())), scr_key, sweep_bucket)
        if key != last_key:
            quads = list(base)
            for p in part_ids:
                quads += scenes[pre + "pv_" + fv.get(p, f"base_{name}_{p}")]
            last_img = ra.render(quads, cam, W, H, ss=1)
            last_key = key
        focus = sc["steps"][step]["focus"]
        pos = project(cam, anchors[focus]) if focus in anchors else None
        raw = overlay(last_img.copy(), pos, tsec)
        raw.save(raw_dir / f"{i:04d}.png")
        cap = overlay(last_img.copy(), pos, tsec, sc["steps"][step]["zh"], f"{step + 1}/{len(sc['steps'])}")
        cap.save(cap_dir / f"{i:04d}.png")
        if i % 40 == 0:
            print(f"  {name}: frame {i}/{len(frames)}", flush=True)
    return frames, starts, raw_dir, cap_dir


def main():
    names = sys.argv[1:] or list(SCENES)
    work = Path(tempfile.gettempdir()) / "op_anim"
    work.mkdir(exist_ok=True)
    data_path = ASSETS / "console_manual/data.json"
    data = json.loads(data_path.read_text(encoding="utf-8"))
    anim_dir = ASSETS / "textures/gui/console_manual/anim"
    keep = {sc["id"]: sc for sc in data["anim"].get("scenarios", []) if sc["id"] in SCENES and sc["id"] not in names}
    if set(names) == set(SCENES):
        shutil.rmtree(anim_dir, ignore_errors=True)
    anim_dir.mkdir(parents=True, exist_ok=True)
    out_sc = []
    for name in SCENES:
        if name not in names:
            if name in keep:
                out_sc.append(keep[name])
            continue
        frames, starts, raw_dir, cap_dir = build(name, work)
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-framerate", str(FPS), "-i", str(cap_dir / "%04d.png"),
                        "-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "22", "-movflags", "+faststart",
                        str(HERE / f"op_{name}.mp4")], check=True)
        for old in anim_dir.glob(f"{name}_*.png"):
            old.unlink()
        step = FPS // GAME_FPS
        n = 0
        for i in range(0, len(frames), step):
            im = Image.open(raw_dir / f"{i:04d}.png")
            im = im.resize((GAME_W, round(im.height * GAME_W / im.width)), Image.LANCZOS)
            im.convert("RGB").quantize(colors=128, method=2, dither=0).save(anim_dir / f"{name}_{n:02d}.png", optimize=True)
            gw, gh = im.size
            n += 1
        out_sc.append({"id": name, "frames": n, "phases": starts})
        data["anim"]["w"], data["anim"]["h"] = gw, gh
        print(f"{name}: {len(frames)} frames, {n} in-game, steps {len(starts)}")
    data["anim"]["fps"] = GAME_FPS
    data["anim"].pop("frames", None)
    data["anim"]["scenarios"] = out_sc
    data_path.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    # lang keys: scene names + one title / caption per step
    names_zh = {"search": "搜索席操作", "fc": "火控席操作", "ant": "ANT 远程绑碟"}
    names_en = {"search": "Search seat", "fc": "Fire control", "ant": "ANT remote bind"}
    for lang, col in (("zh_cn", "zh"), ("en_us", "en")):
        p = ASSETS / f"lang/{lang}.json"
        text = p.read_text(encoding="utf-8")
        d = json.loads(text)
        lines = text.split("\n")
        lines = [ln for ln in lines if not ln.strip().startswith('"console.manual.anim.solo') and not ln.strip().startswith('"console.manual.anim.ab')]
        want = {}
        for name, sc in SCENES.items():
            want[f"console.manual.anim.{name}"] = (names_zh if col == "zh" else names_en)[name]
            for i, st in enumerate(sc["steps"]):
                want[f"console.manual.anim.{name}.{i}"] = f"{i + 1}/{len(sc['steps'])}"
                want[f"console.manual.anim.{name}.{i}.d"] = st[col]
        lines = [ln for ln in lines if not any(ln.strip().startswith(json.dumps(k) + ":") for k in want)]
        at = next(i for i, ln in enumerate(lines) if '"console.manual.anim.play"' in ln)
        lines[at:at] = [f"  {json.dumps(k)}: {json.dumps(v, ensure_ascii=False)}," for k, v in want.items()]
        p.write_text("\n".join(lines), encoding="utf-8")
        json.loads(p.read_text(encoding="utf-8"))
    print("done")


if __name__ == "__main__":
    main()
