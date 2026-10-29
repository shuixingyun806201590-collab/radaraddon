"""GAL-2 tutorials (user 10-29): offline checks of the radio-station (公司电台) tutorial scripts and their lesson scenes.

1. Scripts: every built-in gal JSON parses, id = file name = a GalOps.BUILTIN_IDS entry matching GalOps.ID; node ids unique;
   every next / choice target is a node, "" or @<builtin>; every node reachable from the first; portraits are GalPortraits.IDS;
   cmd lines are only `flag set|clear <id>`; text <= 800, media <= 40, nodes <= MAX_NODES, choices <= MAX_CHOICES, size <= MAX_JSON.
2. Media: every `lesson:<id>` (scripts and GalTutorialToc.MEDIA) resolves through LessonLibrary.get -> its own keys,
   LessonGal2Ground.get, LessonGal2Fleet.get or LessonGear.get.
3. Index: welcome -> @tutorial_hub; GalTutorialToc arrays have one length; every non-empty SCRIPTS entry is a builtin with a
   JSON file; locked rows have no script; each GAL-2 chapter ends with the hub, "next chapter" goes to the next TOC row.
4. Scenes: every withGui gui is a painter id the console dispatches (gal2Kind) and warms up; every cue cmd token is `k=v` or an
   LessonPlayer.applyCmd case; every painter .at("x") id exists in that painter; every key=<name> is in LessonUiKit.mapping;
   cue times rise inside each scene; every LessonUiKit.tr / bar= language key exists in zh_cn and en_us.
5. Facts: numbers and default keys the scripts teach match the source constants (KeyBindings / EoKeys defaults, track gearbox,
   repair times, catapult / arresting limits, ship core radius, airborne scan and lock, EO range, shiptp cooldown, TEL levels).
6. Mutations: each injected fault (bad next, bad portrait, unregistered lesson, missing builtin, TOC typo, wrong taught key,
   missing painter id, missing lang key, bad cmd, unknown gui) must make at least one check fail.
Run: python tools/ai/test_gal_tutorials.py
"""
import copy
import json
import re
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
J = REPO / "src/main/java/com/yourname/radaraddon"
GAL = REPO / "src/main/resources/data/radaraddon/gal"
LANG = REPO / "src/main/resources/assets/radaraddon/lang"
GAL2 = ["tutorial_tracks", "tutorial_gear", "tutorial_air_radar", "tutorial_eo_pod", "tutorial_carrier",
        "tutorial_ecs", "tutorial_ship_ai", "tutorial_tel", "tutorial_misc", "tutorial_console",
        "tutorial_sonar", "tutorial_array", "tutorial_heavy"]
PAINTERS = ["LessonTrackHudPainter", "LessonHudScopePainter", "LessonAirRadarPainter", "LessonEoPainter",
            "LessonEmalsPainter", "LessonEcsPainter", "LessonShipCorePainter", "LessonTelPainter",
            "LessonConsoleManualPainter", "LessonConsoleSeatPainter", "LessonSonarPainter", "LessonArrayPainter"]
SCENES = ["LessonGal2Ground", "LessonGal2Fleet", "LessonGal2Extra"]


def read(path):
    """A missing file reads as empty, so the checks report it instead of crashing (the baseline has no GAL-2 classes)."""
    return path.read_text(encoding="utf-8") if path.is_file() else ""


def load_world():
    w = {"json": {}, "java": {}, "lang": {}}
    for p in sorted(GAL.glob("*.json")):
        w["json"][p.stem] = p.read_text(encoding="utf-8")
    for rel in ["gal/GalOps.java", "gal/GalPortraits.java", "gal/GalScript.java", "gal/GalTutorialToc.java",
                "client/lesson/LessonLibrary.java", "client/lesson/LessonGear.java", "client/lesson/LessonPlayer.java",
                "client/lesson/LessonConsolePainter.java", "client/lesson/LessonUiKit.java",
                "client/KeyBindings.java", "client/eo/EoKeys.java", "client/ecs2/Ecs2Keys.java",
                "vehicle/wheel/TrackGearbox.java", "vehicle/wheel/TrackBlockEntity.java", "vehicle/wheel/WheelKind.java",
                "vehicle/wheel/TrackHydro.java", "vehicle/catapult/CatapultTuning.java",
                "vehicle/catapult/EmalsControllerBlockEntity.java", "vehicle/catapult/EmalsBindMode.java",
                "vehicle/arrest/ArrestTuning.java", "ai/ship/core/ShipCoreBlockEntity.java",
                "radar/AirborneScanCue.java", "radar/AirborneScanRaster.java", "radar/AntennaIndex.java",
                "eo/OpticalTuning.java", "vote/VoteOps.java", "ordnance/OrdinanceTelNestOps.java",
                "ordnance/OrdinanceTelGunner.java", "block/entity/LaserTargetingPodBlockEntity.java",
                "ecs2/EcsArmory.java", "ecs2/EcsDoctrine.java", "radar/RadarSetState.java",
                "client/console/ConsoleSeatClient.java", "block/entity/SonarBlockEntity.java", "torpedo/TorpedoOps.java",
                "sonar/SonarHoming.java", "rcws/RcwsStationBlockEntity.java", "block/entity/AesaArrayBlockEntity.java",
                "array/ArrayCoreEntity.java", "client/screen/SonarScreen.java"]:
        w["java"][rel] = read(J / rel)
    for name in PAINTERS + SCENES:
        rel = "client/lesson/%s.java" % name
        w["java"][rel] = read(J / rel)
    for f in ["zh_cn", "en_us"]:
        w["lang"][f] = json.loads((LANG / (f + ".json")).read_text(encoding="utf-8"))
    tpl = REPO / "src/main/resources/data/radaraddon/console_templates/search_operator.json"
    w["template"] = json.loads(read(tpl) or "{}")
    return w


def java_strings(src, start_pat, end_pat="};"):
    m = re.search(start_pat, src)
    if not m:
        return None
    body = src[m.end():src.index(end_pat, m.end())]
    return re.findall(r'"([^"]*)"', body)


def const(src, name):
    """Numeric constant; simple products such as `2L * 60L * 1000L` are multiplied out."""
    m = re.search(r"\b%s\s*=\s*([-0-9.LDdFf\s*]+?)\s*[,;]" % re.escape(name), src)
    if not m:
        return None
    v = 1.0
    for part in m.group(1).split("*"):
        part = part.strip().rstrip("LDdFf")
        try:
            v *= float(part)
        except ValueError:
            return None
    return v


def switch_keys(src, method):
    """Case labels of the first `return switch (key)` inside method."""
    i = src.find(method)
    if i < 0:
        return set()
    j = src.find("default ->", i)
    return set(re.findall(r'"([a-z0-9_]+)"', src[i:j]))


def lesson_ids(w):
    lib = w["java"]["client/lesson/LessonLibrary.java"]
    get = lib[lib.index("public static LessonSpec get("):lib.index("public static LessonSpec radarStation")]
    ids = set(re.findall(r'"([a-z0-9_]+)"\.equals\(key\)', get))
    if "LessonGal2Ground.get(key)" in get:
        ids |= switch_keys(w["java"]["client/lesson/LessonGal2Ground.java"], "public static LessonSpec get(")
    if "LessonGal2Fleet.get(key)" in get:
        ids |= switch_keys(w["java"]["client/lesson/LessonGal2Fleet.java"], "public static LessonSpec get(")
    if "LessonGal2Extra.get(key)" in get:
        ids |= switch_keys(w["java"]["client/lesson/LessonGal2Extra.java"], "public static LessonSpec get(")
    if "LessonGear.get(key)" in get:
        ids |= switch_keys(w["java"]["client/lesson/LessonGear.java"], "public static LessonSpec get(")
    return ids


def toc(w):
    src = w["java"]["gal/GalTutorialToc.java"]
    return {k: java_strings(src, r"String\[\] %s = \{" % k) for k in ["TITLES", "SUBS", "SCRIPTS", "MEDIA"]}


def check_scripts(w, fail):
    ops = w["java"]["gal/GalOps.java"]
    builtin = java_strings(ops, r"BUILTIN_IDS = \{") or []
    idpat = re.compile(re.search(r'Pattern\.compile\("([^"]+)"\)', ops).group(1).replace("\\\\", "\\"))
    max_json = int(const(ops, "MAX_JSON"))
    gs = w["java"]["gal/GalScript.java"]
    max_nodes, max_choices = int(const(gs, "MAX_NODES")), int(const(gs, "MAX_CHOICES"))
    portraits = set(java_strings(w["java"]["gal/GalPortraits.java"], r"IDS = \{") or [])
    lessons = lesson_ids(w)
    for b in builtin:
        if b not in w["json"]:
            fail("builtin %s has no JSON file" % b)
    scripts = {}
    for sid, raw in w["json"].items():
        try:
            d = json.loads(raw)
        except ValueError as e:
            fail("%s: bad JSON %s" % (sid, e))
            continue
        scripts[sid] = d
        if d.get("id") != sid or sid not in builtin or not idpat.match(sid):
            fail("%s: id/file/builtin/ID pattern mismatch" % sid)
        if len(raw.encode("utf-8")) > max_json:
            fail("%s: %d bytes > MAX_JSON %d" % (sid, len(raw.encode("utf-8")), max_json))
        nodes = d.get("nodes", [])
        if not nodes or len(nodes) > max_nodes:
            fail("%s: node count %d" % (sid, len(nodes)))
            continue
        ids = [n["id"] for n in nodes]
        if len(set(ids)) != len(ids):
            fail("%s: duplicate node ids" % sid)
        def target_ok(t):
            if t == "":
                return True
            if t.startswith("@"):
                return t[1:] in builtin and t[1:] in w["json"]
            return t in ids
        edges = {}
        for n in nodes:
            out = [n.get("next", "")] + [c["next"] for c in n.get("choices", [])]
            edges[n["id"]] = [t for t in out if t and not t.startswith("@")]
            for t in out:
                if not target_ok(t):
                    fail("%s/%s: target %r missing" % (sid, n["id"], t))
            if n.get("portrait") not in portraits:
                fail("%s/%s: portrait %r not in GalPortraits.IDS" % (sid, n["id"], n.get("portrait")))
            if len(n.get("text", "")) > 800 or len(n.get("media", "")) > 40:
                fail("%s/%s: text/media too long" % (sid, n["id"]))
            if len(n.get("choices", [])) > max_choices:
                fail("%s/%s: too many choices" % (sid, n["id"]))
            for c in n.get("choices", []):
                if not c.get("label"):
                    fail("%s/%s: empty choice label" % (sid, n["id"]))
            for line in [x for x in re.split(r"[;\n]", n.get("cmd", "")) if x.strip()]:
                if not re.fullmatch(r"\s*flag (set|clear) [a-z0-9_]+\s*", line):
                    fail("%s/%s: cmd %r is not a flag command" % (sid, n["id"], line))
            media = n.get("media", "")
            if media.startswith("lesson:") and media[7:] not in lessons:
                fail("%s/%s: lesson %r not registered" % (sid, n["id"], media))
        seen, todo = set(), [ids[0]]
        while todo:
            x = todo.pop()
            if x in seen:
                continue
            seen.add(x)
            todo.extend(edges.get(x, []))
        for x in ids:
            if x not in seen:
                fail("%s: node %s unreachable from %s" % (sid, x, ids[0]))
    return scripts, builtin, lessons


def check_index(w, scripts, builtin, lessons, fail):
    t = toc(w)
    if any(v is None for v in t.values()) or len({len(v) for v in t.values()}) != 1:
        fail("GalTutorialToc arrays missing or of unequal length")
        return
    jumps = lambda sid: {c["next"] for n in scripts.get(sid, {}).get("nodes", []) for c in n.get("choices", [])} | \
        {n.get("next", "") for n in scripts.get(sid, {}).get("nodes", [])}
    if "@tutorial_hub" not in jumps("welcome"):
        fail("welcome cannot reach @tutorial_hub")
    rows = t["SCRIPTS"]
    for i, (sid, media) in enumerate(zip(rows, t["MEDIA"])):
        if not sid:
            if media:
                fail("locked TOC row %d has media" % i)
            continue
        if sid not in builtin or sid not in w["json"]:
            fail("TOC row %d script %s is not a builtin with JSON" % (i, sid))
        if not sid.startswith("tutorial"):
            fail("TOC row %d script %s will not show the rail" % (i, sid))
        if not media.startswith("lesson:") or media[7:] not in lessons:
            fail("TOC row %d media %s not registered" % (i, media))
    for sid in GAL2:
        if sid not in rows:
            fail("GAL-2 chapter %s missing from the TOC" % sid)
            continue
        j = jumps(sid)
        if "@tutorial_hub" not in j:
            fail("%s has no way back to the hub" % sid)
        nxt = rows[rows.index(sid) + 1] if rows.index(sid) + 1 < len(rows) else ""
        if nxt and "@" + nxt not in j:
            fail("%s does not offer the next chapter %s" % (sid, nxt))
        if not any(n.get("media", "").startswith("lesson:") for n in scripts.get(sid, {}).get("nodes", [])):
            fail("%s has no lesson media node" % sid)


def check_scenes(w, fail):
    cp = w["java"]["client/lesson/LessonConsolePainter.java"]
    player = w["java"]["client/lesson/LessonPlayer.java"]
    apply_cases = set()
    body = player[player.index("private void applyCmd("):player.index("private void setRoleShown(")]
    for m in re.finditer(r'case ((?:"[a-z0-9_]+"(?:,\s*)?)+) ->', body):
        apply_cases |= set(re.findall(r'"([a-z0-9_]+)"', m.group(1)))
    guis = {}
    for name in PAINTERS:
        src = w["java"]["client/lesson/%s.java" % name]
        m = re.search(r'"([a-z_]+)"\.equals\(p\.gui\)', src)
        if not m:
            fail("%s has no uses() gui id" % name)
            continue
        guis[m.group(1)] = name
        if "%s.uses(p)" % name not in cp or "%s.class.getName()" % name not in cp:
            fail("%s not dispatched or not warmed up in LessonConsolePainter" % name)
    kit = w["java"]["client/lesson/LessonUiKit.java"]
    mapping = set(re.findall(r'case "([a-z0-9_]+)" -> com\.yourname', kit))
    lang_keys = set()
    for name in PAINTERS:
        # every full language key literal (ternary branches too); a literal that is a prefix (`"…flown" + n`) is skipped
        lang_keys |= set(re.findall(r'"((?:gui|block|item|radaraddon)\.[a-z0-9_.]*[a-z0-9_])"(?!\s*\+)',
                                    w["java"]["client/lesson/%s.java" % name]))
    # families the painters build by concatenation
    lang_keys |= {"gui.radaraddon.ship_ai_core.flown%d" % i for i in range(7)}
    lang_keys |= {"radaraddon.emals.phase." + p for p in ["ready", "hooked", "tension", "stroke", "retract"]}
    for scene in SCENES:
        src = w["java"]["client/lesson/%s.java" % scene]
        for meth in re.split(r"\n    public static LessonSpec |\n    static int ", src)[1:]:
            times = [int(x) for x in re.findall(r"beat\((\d+),", meth)]
            if times != sorted(times) or len(times) != len(set(times)):
                fail("%s: cue times not strictly rising in %s" % (scene, meth[:30].split("(")[0]))
        for gui, cmd in re.findall(r'withGui\("([a-z_]+)", "([^"]*)"', src):
            if gui not in guis:
                fail("%s: gui %r has no painter" % (scene, gui))
            for tok in [x.strip() for x in cmd.split(";") if x.strip()]:
                if "=" in tok:
                    k, v = tok.split("=", 1)
                    if k == "key" and v and not v.startswith("txt:") and v not in mapping:
                        fail("%s: key=%s not in LessonUiKit.mapping" % (scene, v))
                    if k == "bar" and v:
                        lang_keys.add(v.split("|")[0])
                elif tok not in apply_cases:
                    fail("%s: cmd %r is not a LessonPlayer.applyCmd case" % (scene, tok))
        for painter, pid in re.findall(r"(Lesson[A-Za-z]+Painter)\.at\(\"([a-z0-9_]+)\"\)", src):
            psrc = w["java"].get("client/lesson/%s.java" % painter, "")
            at = psrc[psrc.find("public static float[] at("):]
            if '"%s"' % pid not in at[:at.find("default ->")]:
                fail("%s: %s.at(%r) has no case" % (scene, painter, pid))
    lang_keys -= {"gui.done", "gui.cancel"}  # vanilla keys (the real ArrayScreen uses them too)
    for key in sorted(lang_keys):
        for f in ["zh_cn", "en_us"]:
            if key not in w["lang"][f]:
                fail("lang key %s missing in %s" % (key, f))


GLFW = {"APOSTROPHE": "'", "GRAVE_ACCENT": "`", "EQUAL": "=", "BACKSLASH": "\\", "MINUS": "-", "SEMICOLON": ";",
        "F": "F", "G": "G", "Y": "Y", "T": "T", "O": "O", "L": "L", "N": "N", "M": "M", "P": "P", "V": "V", "X": "X",
        "LEFT_BRACKET": "[", "RIGHT_BRACKET": "]", "PAGE_UP": "PgUp", "PAGE_DOWN": "PgDn", "HOME": "Home", "END": "End"}


def default_key(src, field):
    m = re.search(r"\b%s\s*=\s*(?:new KeyMapping|key)\((.*?)\);" % field, src, re.S)
    if not m:
        return None
    g = re.search(r"GLFW_KEY_([A-Z_]+)", m.group(1))
    return GLFW.get(g.group(1)) if g else None


def check_facts(w, fail):
    kb = w["java"]["client/KeyBindings.java"]
    eo = w["java"]["client/eo/EoKeys.java"]
    ecs = w["java"]["client/ecs2/Ecs2Keys.java"]
    text = {sid: " ".join(n["text"] for n in json.loads(w["json"][sid])["nodes"]) for sid in GAL2 if sid in w["json"]}
    # (script, phrase that must appear, source of the default key)
    keys = [("tutorial_gear", "%s 收放起落架", default_key(kb, "HUD_GEAR")),
            ("tutorial_gear", "%s 按住是轮刹", default_key(kb, "HUD_BRAKE")),
            ("tutorial_gear", "%s 是停机刹车", default_key(kb, "HUD_PARK_BRAKE")),
            ("tutorial_carrier", "也可以按 %s", default_key(kb, "HUD_CATAPULT")),
            ("tutorial_carrier", "%s 键或红石放下", default_key(kb, "HUD_TAILHOOK")),
            ("tutorial_air_radar", "%s 锁", default_key(kb, "HUD_CUE_LOCK")),
            ("tutorial_air_radar", "%s 换模式", default_key(kb, "HUD_RADAR_MODE")),
            ("tutorial_air_radar", "%s 换距离", default_key(kb, "HUD_RADAR_RANGE")),
            ("tutorial_air_radar", "%s 开光电头瞄", default_key(kb, "HUD_HEAD_AIM")),
            ("tutorial_eo_pod", "按 %s，或者头显的 EO 钮", default_key(kb, "HUD_EO")),
            ("tutorial_eo_pod", "十字对准按 %s", default_key(eo, "TRACK")),
            ("tutorial_eo_pod", "%s 解除", default_key(eo, "UNTRACK")),
            ("tutorial_eo_pod", "%s 开激光", default_key(eo, "LASER")),
            ("tutorial_eo_pod", "%s 切 TV", default_key(eo, "CHANNEL")),
            ("tutorial_eo_pod", "%s 把跟踪点存成 GPS 点", default_key(eo, "GPS")),
            ("tutorial_eo_pod", "%s 控制面板", default_key(eo, "PANEL")),
            ("tutorial_ecs", "在舱里按 %s", default_key(ecs, "CONFIRM_ALL")),
            ("tutorial_tel", "%s 键接管", default_key(kb, "TEL_GUNNER"))]
    for sid, phrase, k in keys:
        if k is None or (phrase % k) not in text.get(sid, ""):
            fail("%s: taught key %r does not match the default binding %r" % (sid, phrase, k))
    def num(rel, name):
        return const(w["java"][rel], name)
    facts = [
        ("tutorial_tracks", "前进 %d 档、倒车 %d 档", (num("vehicle/wheel/TrackGearbox.java", "FORWARD"), num("vehicle/wheel/TrackGearbox.java", "REVERSE"))),
        ("tutorial_tracks", "换档那 %s 秒", (num("vehicle/wheel/TrackGearbox.java", "SHIFT_SECONDS"),)),
        ("tutorial_tracks", "修一格 %d 秒", (num("vehicle/wheel/TrackBlockEntity.java", "REPAIR_SECONDS"),)),
        ("tutorial_tracks", "现场拼接，%d 秒", (num("vehicle/wheel/TrackBlockEntity.java", "SPLICE_SECONDS"),)),
        ("tutorial_tracks", "%d 格内有甩掉的履带", (num("vehicle/wheel/TrackBlockEntity.java", "RELAY_RANGE"),)),
        ("tutorial_carrier", "%d～%d 格，最后 %d 格", (num("vehicle/catapult/CatapultTuning.java", "MIN_TRACK"), num("vehicle/catapult/CatapultTuning.java", "MAX_TRACK"), num("vehicle/catapult/CatapultTuning.java", "BRAKE_ZONE"))),
        ("tutorial_carrier", "前轮离起点 %s 米内、偏中线 %d 米内、速度 ≤%d m/s", (num("vehicle/catapult/CatapultTuning.java", "HOOK_RANGE"), num("vehicle/catapult/CatapultTuning.java", "HOOK_LATERAL"), num("vehicle/catapult/CatapultTuning.java", "HOOK_SPEED"))),
        ("tutorial_carrier", "%d 米以内", (num("vehicle/catapult/EmalsControllerBlockEntity.java", "MAX_BIND_DISTANCE"),)),
        ("tutorial_carrier", "相距 %d～%d 格", (num("vehicle/arrest/ArrestTuning.java", "MIN_SPAN"), num("vehicle/arrest/ArrestTuning.java", "MAX_SPAN"))),
        ("tutorial_carrier", "≥%d m/s 才挂得住", (num("vehicle/arrest/ArrestTuning.java", "CATCH_MIN_SPEED"),)),
        ("tutorial_carrier", "换索 %d 秒", (num("vehicle/arrest/ArrestTuning.java", "PART_RESET_SECONDS"),)),
        ("tutorial_ship_ai", "绕放置点 %d 米巡逻", (num("ai/ship/core/ShipCoreBlockEntity.java", "RADIUS_DEFAULT"),)),
        ("tutorial_ship_ai", "%d～%d。", (num("ai/ship/core/ShipCoreBlockEntity.java", "RADIUS_MIN"), num("ai/ship/core/ShipCoreBlockEntity.java", "RADIUS_MAX"))),
        ("tutorial_air_radar", "波束丢 %s 秒才断锁", (num("radar/AirborneScanCue.java", "LOST_LOCK_TICKS") / 20.0,)),
        ("tutorial_air_radar", "10 km 内", ()),
        ("tutorial_eo_pod", "斜距 %d km 内", (num("eo/OpticalTuning.java", "ACQUIRE_RANGE") / 1000.0,)),
        ("tutorial_misc", "成功后冷却 %d 分钟", (num("vote/VoteOps.java", "SHIPTP_COOLDOWN_MS") / 60000.0 if num("vote/VoteOps.java", "SHIPTP_COOLDOWN_MS") else None,)),
        ("tutorial_tel", "最多 %d 级", (num("ordnance/OrdinanceTelNestOps.java", "MAX_LEVELS"),)),
        ("tutorial_ecs", "控制台 %d 区块内", (num("ecs2/EcsArmory.java", "SCAN_CHUNK_R"),)),
    ]
    for sid, fmt, vals in facts:
        if any(v is None for v in vals):
            fail("%s: source constant for %r not found" % (sid, fmt))
            continue
        vv = tuple(int(v) if isinstance(v, float) and v.is_integer() and "%d" in fmt else (("%g" % v) if "%s" in fmt else v)
                   for v in vals)
        phrase = fmt % vv if vals else fmt
        if phrase not in text.get(sid, ""):
            fail("%s: fact %r not taught as in source" % (sid, phrase))
    # 14 雷达操作台（PL-008 第一期）：模板件数、预热、量程档、贴近键、自动绑距离
    tpl = w.get("template", {})
    rs = w["java"]["radar/RadarSetState.java"]
    steps = re.search(r"RANGE_STEPS = \{([^}]*)\}", rs)
    steps = [int(x) for x in steps.group(1).split(",")] if steps else []
    warm = const(rs, "WARM_UP_TOTAL")
    seat = w["java"]["client/console/ConsoleSeatClient.java"]
    zoom = re.search(r"ZOOM = new KeyMapping\(.*?GLFW_KEY_([A-Z])", seat, re.S)
    ant = w["java"]["radar/AntennaIndex.java"]
    for phrase in ["%d 个部件、%d 条线" % (len(tpl.get("parts", [])), len(tpl.get("cables", []))),
                   "预热 %d 秒" % (int(warm // 20) if warm else -1),
                   "RANGE %d 档 %d～%d 米" % (len(steps), steps[0] if steps else -1, steps[-1] if steps else -1),
                   "%s 贴近" % (zoom.group(1) if zoom else "?"),
                   "同船 %d 格、陆上 %d 格" % (96 if "shipId != 0L ? 96.0" in ant else -1, int(const(ant, "MAX_BIND_BLOCKS") or -1)),
                   "%d 把椅子" % len(tpl.get("seats", []))]:
        if phrase not in text.get("tutorial_console", ""):
            fail("tutorial_console: fact %r not taught as in source" % phrase)
    # 15-17：声纳 / 鱼雷、固定相控阵、重磅炸弹 / 机炮吊舱
    sb = w["java"]["block/entity/SonarBlockEntity.java"]
    to = w["java"]["torpedo/TorpedoOps.java"]
    sh = w["java"]["sonar/SonarHoming.java"]
    gi = lambda src, name: int(const(src, name) or -1)
    for sid, phrase in [
            ("tutorial_sonar", "扇区半角 %d°，量程 %d 米" % (gi(sb, "HYDROPHONE_HALF_ANGLE"), gi(sb, "PASSIVE_RANGE"))),
            ("tutorial_sonar", "量程 %d 米，还能扫出 %d 米内的海底" % (gi(sb, "ACTIVE_RANGE"), gi(sb, "TERRAIN_RANGE"))),
            ("tutorial_sonar", "%d 格内听得见" % gi(sb, "AMBIENT_HEAR_RANGE")),
            ("tutorial_sonar", "连续 %d 次扫不到" % gi(sb, "LOCK_MISS_MAX")),
            ("tutorial_sonar", "每 %s 秒发一条" % ("%g" % ((const(to, "FIRE_INTERVAL") or -20) / 20.0))),
            ("tutorial_sonar", "%d 格内开着并锁着的声纳" % gi(sh, "SEARCH_RANGE")),
            ("tutorial_sonar", "途中 %d 格内" % (256 if "256.0 * 256.0" in sh else -1)),
            ("tutorial_array", "前向 ±%d°" % gi(w["java"]["block/entity/AesaArrayBlockEntity.java"], "FOV_HALF")),
            ("tutorial_array", "同船 %d 格内自动挑" % gi(w["java"]["radar/AntennaIndex.java"], "MAX_BIND_BLOCKS")),
            ("tutorial_heavy", "一次 %d 发" % gi(w["java"]["rcws/RcwsStationBlockEntity.java"], "CANNON_BOX"))]:
        if phrase not in text.get(sid, ""):
            fail("%s: fact %r not taught as in source" % (sid, phrase))
    if "GLFW_KEY_M" not in w["java"]["client/screen/SonarScreen.java"] or "M 键" not in text.get("tutorial_sonar", ""):
        fail("tutorial_sonar: mode key M not taught")
    # numbers that come from expressions rather than one constant
    remote = const(w["java"]["radar/AntennaIndex.java"], "REMOTE_RANGE")
    if remote != 10000.0:
        fail("AntennaIndex.REMOTE_RANGE %s != the taught 10 km" % remote)
    if "FIRE_GAP = 4L" not in w["java"]["ordnance/OrdinanceTelGunner.java"] or "4 tick 一发" not in text.get("tutorial_tel", ""):
        fail("TEL gunner fire gap not taught as 4 ticks")


def run(w):
    fails = []
    scripts, builtin, lessons = check_scripts(w, fails.append)
    check_index(w, scripts, builtin, lessons, fails.append)
    check_scenes(w, fails.append)
    check_facts(w, fails.append)
    return fails


def mutate_json(w, sid, fn):
    d = json.loads(w["json"][sid])
    fn(d)
    w["json"][sid] = json.dumps(d, ensure_ascii=False)


def mutations(base):
    out = []
    def m(name, fn):
        w = copy.deepcopy(base)
        fn(w)
        out.append((name, w))
    m("next -> missing node", lambda w: mutate_json(w, "tutorial_tracks", lambda d: d["nodes"][1].update(next="n99")))
    m("bad portrait", lambda w: mutate_json(w, "tutorial_gear", lambda d: d["nodes"][0].update(portrait="angry")))
    m("unregistered lesson", lambda w: mutate_json(w, "tutorial_ecs", lambda d: d["nodes"][2].update(media="lesson:ecs3")))
    m("orphan node", lambda w: mutate_json(w, "tutorial_tel", lambda d: d["nodes"].append(
        {"id": "n_orphan", "speaker": "米露", "portrait": "idle", "text": "x", "next": "", "media": "", "choices": []})))
    m("bad cmd", lambda w: mutate_json(w, "tutorial_misc", lambda d: d["nodes"][1].update(cmd="give @s diamond")))
    m("chapter not builtin", lambda w: w["java"].update({"gal/GalOps.java": w["java"]["gal/GalOps.java"].replace('"tutorial_carrier",', "")}))
    m("TOC script typo", lambda w: w["java"].update({"gal/GalTutorialToc.java": w["java"]["gal/GalTutorialToc.java"].replace('"tutorial_ship_ai", "tutorial_tel"', '"tutorial_shipai", "tutorial_tel"')}))
    m("TOC media typo", lambda w: w["java"].update({"gal/GalTutorialToc.java": w["java"]["gal/GalTutorialToc.java"].replace('"lesson:tel"', '"lesson:tell"')}))
    m("no next chapter", lambda w: mutate_json(w, "tutorial_eo_pod", lambda d: d["nodes"][-1]["choices"].pop(0)))
    m("taught gear key wrong", lambda w: mutate_json(w, "tutorial_gear", lambda d: [n.update(text=n["text"].replace("' 收放", "G 收放")) for n in d["nodes"]]))
    m("gear key rebound in source", lambda w: w["java"].update({"client/KeyBindings.java": w["java"]["client/KeyBindings.java"].replace("GLFW_KEY_APOSTROPHE", "GLFW_KEY_H")}))
    m("repair time drift", lambda w: w["java"].update({"vehicle/wheel/TrackBlockEntity.java": w["java"]["vehicle/wheel/TrackBlockEntity.java"].replace("REPAIR_SECONDS = 8.0", "REPAIR_SECONDS = 10.0")}))
    m("painter at() id missing", lambda w: w["java"].update({"client/lesson/LessonEcsPainter.java": w["java"]["client/lesson/LessonEcsPainter.java"].replace('case "tab_antenna" ->', 'case "tab_antena" ->')}))
    m("lang key missing", lambda w: w["lang"]["en_us"].pop("radaraddon.track.hud.broken"))
    m("unknown gui", lambda w: w["java"].update({"client/lesson/LessonGal2Fleet.java": w["java"]["client/lesson/LessonGal2Fleet.java"].replace('withGui("ship_core"', 'withGui("shipcore"', 1)}))
    m("unknown cmd", lambda w: w["java"].update({"client/lesson/LessonGal2Ground.java": w["java"]["client/lesson/LessonGal2Ground.java"].replace('"power;mode=TWS', '"powr;mode=TWS', 1)}))
    m("painter not dispatched", lambda w: w["java"].update({"client/lesson/LessonConsolePainter.java": w["java"]["client/lesson/LessonConsolePainter.java"].replace("LessonTelPainter.uses(p)", "false")}))
    m("cue times out of order", lambda w: w["java"].update({"client/lesson/LessonGal2Ground.java": w["java"]["client/lesson/LessonGal2Ground.java"].replace("beat(1230,", "beat(1100,", 1)}))
    m("ECS scan range drift", lambda w: w["java"].update({"ecs2/EcsArmory.java": w["java"]["ecs2/EcsArmory.java"].replace("SCAN_CHUNK_R = 3", "SCAN_CHUNK_R = 4")}))
    m("console template drift", lambda w: w["template"]["parts"].pop())
    m("console warm-up drift", lambda w: w["java"].update({"radar/RadarSetState.java": w["java"]["radar/RadarSetState.java"].replace("WARM_UP_TOTAL = 60", "WARM_UP_TOTAL = 100")}))
    m("sonar passive range drift", lambda w: w["java"].update({"block/entity/SonarBlockEntity.java": w["java"]["block/entity/SonarBlockEntity.java"].replace("PASSIVE_RANGE = 750.0", "PASSIVE_RANGE = 800.0")}))
    m("torpedo interval drift", lambda w: w["java"].update({"torpedo/TorpedoOps.java": w["java"]["torpedo/TorpedoOps.java"].replace("FIRE_INTERVAL = 30", "FIRE_INTERVAL = 40")}))
    m("unknown keycap", lambda w: w["java"].update({"client/lesson/LessonGal2Fleet.java": w["java"]["client/lesson/LessonGal2Fleet.java"].replace("key=eo_laser", "key=eo_lazer", 1)}))
    return out


def main():
    base = load_world()
    fails = run(base)
    for f in fails:
        print("FAIL " + f)
    print("checks: %d failures on the tree" % len(fails))
    survived = []
    muts = mutations(base)
    for name, w in muts:
        got = [f for f in run(w) if f not in fails]
        if not got:
            survived.append(name)
        print("%s mutation %-28s -> %d failures" % ("KILL" if got else "LIVE", name, len(got)))
    print("mutations: %d/%d killed" % (len(muts) - len(survived), len(muts)))
    if fails or survived:
        sys.exit(1)
    print("PASS")


if __name__ == "__main__":
    main()
