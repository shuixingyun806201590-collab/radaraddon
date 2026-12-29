#!/usr/bin/env python3
"""AG-1 阻拦索：资源 / 注册 / 渲染 / 通道 / 语言 / 源码的静态契约（不进游戏）。

- art/arrest/build.py --check：模型、贴图、方块状态、掉落表与仓库逐字节一致，几何校验无错（钢索出口 = ArrestWireGeom.endA、
  铰销中心 = 物理铰点、钩头最低点 = 物理钩尖、透镜灯位在灯面上）；
- 数值同源：钢索高 / 钩头尺寸 / 铰点 / 最大下垂角 / 拉出档 / 下滑角档 / 透镜格（ArrestTuning ↔ build.py / texture.py），
  钢索半粗（ArrestSheaveRenderer ↔ build.py），贴图格号（ArrestQuads ↔ texture.py）；
- 透镜多方块（用户 10-27"单方块太小看不见"）：部件格 / 各格选择框 / 灯位 LensLayout ↔ build.py，渲染器灯位全取 LensLayout，
  方块状态 4 朝向 × 11 部件，只有根格有方块实体和掉落，放不下不放，拆一格整组下一 tick 拆，旧版单格只往空气格补齐；
- 注册：三个新 ID（arrest_sheave / tailhook / landing_lens）方块 + 物品 + 方块实体，渲染器与 partial 登记；
- VS 补丁：尾钩在飞机车轮 inducer 的物理线程里跑（没有车轮也跑），反力两点给甲板船，钩着算接触（QoS）；
- R1：尾钩方块只剩铰座（无碰撞、不遮挡、选择框只罩铰座），钩臂根部 / 臂段 / 钩头是 partial；自动脱钩按检测、脱钩后自动收钩；
- 弹射器通道协议 3（保留 HUD_HOOK = 4）、HUD 尾钩键 / 钮；Java 里用到的 radaraddon.arrest.* 语言键 en_us / zh_cn 都有；
- 新类都是单一顶层类型、无匿名类、无 switch。
用法：python tools/ai/test_arrest_assets.py [--verbose]
"""
import importlib.util
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"

results = []


def check(ok, label):
    results.append((bool(ok), label))


def src(rel):
    return (J / rel).read_text(encoding="utf-8")


def strip(t):
    return re.sub(r"/\*.*?\*/|//[^\n]*", "", t, flags=re.S)


def const(text, name):
    """`NAME = 表达式` 里的数值（只认数字和 + − × ÷ 括号）。"""
    m = re.search(r"\b" + name + r"\s*=\s*([-0-9.+*/() ]+?)\s*[,;]", text)
    if not m:
        return float("nan")
    return float(eval(m.group(1), {"__builtins__": {}}))  # noqa: S307  只含数字和运算符


def arr(text, name):
    m = re.search(r"\b" + name + r"\s*=\s*\{([^}]*)\}", text)
    return tuple(float(v) for v in m.group(1).split(",")) if m else ()


def load(path, name):
    spec = importlib.util.spec_from_file_location(name, path)
    mod = importlib.util.module_from_spec(spec)
    sys.path.insert(0, str(Path(path).parent))
    spec.loader.exec_module(mod)
    return mod


def close(a, b):
    return abs(a - b) < 1e-9


def main():
    verbose = "--verbose" in sys.argv
    r = subprocess.run([sys.executable, str(ROOT / "art/arrest/build.py"), "--check"], capture_output=True, text=True, cwd=ROOT)
    check(r.returncode == 0 and r.stdout.strip().endswith("OK"), "art/arrest/build.py --check：资源与仓库一致、几何校验无错")
    B = load(ROOT / "art/arrest/build.py", "arrest_build")
    T = load(ROOT / "art/arrest/texture.py", "arrest_texture")

    tun = src("vehicle/arrest/ArrestTuning.java")
    pairs = (("WIRE_HEIGHT", B.WIRE_HEIGHT), ("HEAD_EXT", B.HEAD_EXT), ("HEAD_DROP", B.HEAD_DROP), ("PIVOT_Y", B.PIVOT_Y),
             ("PIVOT_FWD", B.PIVOT_FWD), ("HOOK_MAX_DEG", B.HOOK_MAX_DEG), ("LENS_CELL_DEG", B.LENS_CELL_DEG),
             ("LENS_CELLS", B.LENS_N_CELLS), ("LENS_RED_CELLS", B.LENS_RED_CELLS))
    bad = [n for n, v in pairs if not close(const(tun, n), v)]
    check(not bad, f"钢索高 / 钩头伸出与下垂 / 铰点 / 最大下垂角 / 透镜格：ArrestTuning == build.py {bad}")
    check(arr(tun, "RUNOUTS") == tuple(float(v) for v in B.RUNOUTS) and arr(tun, "GLIDE_DEGS") == tuple(B.GLIDE_DEGS),
          "拉出档 / 下滑角档：ArrestTuning == build.py")
    sr = src("client/ArrestSheaveRenderer.java")
    check(close(const(sr, "CABLE_HALF"), B.CABLE_HALF), "钢索半粗：ArrestSheaveRenderer == build.py（模型里的钢索出口段同粗）")
    aq = src("client/ArrestQuads.java")
    check(const(aq, "TEX_W") == T.W and const(aq, "TEX_H") == T.H and const(aq, "COLS") == T.COLS
          and const(aq, "TILE_CABLE") == T.TILES["cable"] and const(aq, "TILE_SUPPORT") == T.TILES["support"]
          and const(aq, "TILE_LIGHT") == T.TILES["light"] and 'new ResourceLocation("radaraddon", "block/arrest")' in aq
          and B.TEX == "radaraddon:block/arrest", "贴图尺寸 / 格号（钢索、支架、灯片）：ArrestQuads == texture.py")
    # 透镜多方块：LensLayout（方块 / 渲染器）↔ build.py（模型切块）
    lay = strip(src("vehicle/arrest/LensLayout.java"))
    m = re.search(r"\bCELLS\s*=\s*\{(.*?)\};", lay, re.S)
    cells = tuple(tuple(int(v) for v in c.split(",")) for c in re.findall(r"\{\s*(-?\d+\s*,\s*-?\d+)\s*\}", m.group(1))) if m else ()
    check(cells == tuple(B.LENS_CELLS_RU) and len(cells) == 11, f"透镜部件格：LensLayout.CELLS == build.py LENS_CELLS_RU（{len(cells)} 格，宽 7 高 3）")
    m = re.search(r"\bSHAPES\s*=\s*\{(.*?)\};", lay, re.S)
    shapes = [tuple(float(v) for v in c.split(",")) for c in re.findall(r"\{([-0-9., ]+)\}", m.group(1))] if m else []
    bounds = [tuple(lo) + tuple(hi) for lo, hi in B.lens_part_bounds()]
    check(len(shapes) == len(bounds) and all(close(a, b) for sh, bb in zip(shapes, bounds) for a, b in zip(sh, bb)),
          "透镜各格选择框：LensLayout.SHAPES == build.py 各格模型包围盒")
    # 镜像（结构方块 / 蓝图翻转）只换成对称部件：要求布局左右对称（右 r ↔ −r 那格的模型包围盒正好左右翻转；模型朝北时右手 = −x）
    mir = {c: cells.index((-c[0], c[1])) for c in cells if (-c[0], c[1]) in cells}
    check(len(mir) == len(cells) and all(close(shapes[mir[c]][0], 16 - shapes[i][3]) and close(shapes[mir[c]][3], 16 - shapes[i][0])
                                         and shapes[mir[c]][1:3] == shapes[i][1:3] and shapes[mir[c]][4:] == shapes[i][4:]
                                         for i, c in enumerate(cells)), "透镜布局左右对称（镜像换对称部件即正确）")
    lamps = (("CELL_HALF_W", B.LENS_CELL_HALF_W), ("CELL_Y0", B.LENS_CELL_Y0), ("CELL_H", B.LENS_CELL_H), ("LENS_FACE_Z", B.LENS_FACE_Z),
             ("DATUM_Y", B.LENS_DATUM_Y), ("DATUM_HALF", B.LENS_DATUM_HALF), ("ARM_FACE_Z", B.LENS_ARM_FACE_Z),
             ("WAVE_X", B.LENS_WAVE_X), ("WAVE_HALF", B.LENS_WAVE_HALF), ("WAVE_FACE_Z", B.LENS_WAVE_FACE_Z))
    bad = [n for n, v in lamps if not close(const(lay, n), v)]
    check(not bad and arr(lay, "DATUM_X") == tuple(float(v) for v in B.LENS_DATUM_X) and arr(lay, "WAVE_Y") == tuple(float(v) for v in B.LENS_WAVE_Y),
          f"透镜灯位：LensLayout == build.py（亮灯盖在模型的灯座上）{bad}")
    lr = strip(src("client/LandingLensRenderer.java"))
    check(all(f"LensLayout.{n}" in lr for n in ("CELL_HALF_W", "CELL_Y0", "CELL_H", "LENS_FACE_Z", "DATUM_X", "DATUM_Y", "DATUM_HALF",
                                                 "ARM_FACE_Z", "WAVE_X", "WAVE_Y", "WAVE_HALF", "WAVE_FACE_Z")), "透镜渲染器灯位全部取自 LensLayout")
    check("(8.0 - zFace) / 16.0 + LAMP_OUT" in lr and "LAMP_OUT = 0.01" in lr, "灯片贴在灯座正面前 1 cm（灯面深 z → 中心前 (8 − z)/16）")
    check("RenderType.lightning()" in lr and "argb, HALO_ALPHA)" in lr and "argb, 0)" in lr, "光晕：叠加混合，灯边 → 外沿渐隐、只画正面")
    check("return 384;" in lr and "shouldRenderOffScreen" in lr, "透镜远距离可见（视距 384，根格出画也画）")
    lb = strip(src("vehicle/arrest/LandingLensBlock.java"))
    lbe = strip(src("vehicle/arrest/LandingLensBlockEntity.java"))
    check('IntegerProperty.create("part", 0, LensLayout.PARTS - 1)' in lb
          and "state.getValue(PART) == 0 ? new LandingLensBlockEntity(pos, state) : null" in lb, "透镜多方块：part 属性，只有根格有方块实体")
    check("canBeReplaced(ctx)" in lb and '"radaraddon.arrest.lens.no_room"' in lb and "isWithinBounds(p)" in lb,
          "放置前检查所有部件格可替换，放不下不放并提示（不清别人的方块）")
    check("level.scheduleTick(p, this, 2)" in lb and "level.destroyBlock(pos, state.getValue(PART) == 0)" in lb
          and "level.scheduleTick(pos, this, 20)" in lb, "拆任一格：其余格下一 tick 自检拆除（装配同 tick 搬完不拆散；未加载格稍后再查），只有根格掉落")
    loot = json.loads((RES / "data/radaraddon/loot_tables/blocks/landing_lens.json").read_text(encoding="utf-8"))
    check(any(c.get("condition") == "minecraft:block_state_property" and c.get("properties") == {"part": "0"}
              for c in loot["pools"][0]["conditions"]), "透镜掉落表只认根格（爆炸 / 连带拆除不多掉）")
    check("player.isCreative()" in lb and "PushReaction.BLOCK" in lb, "创造模式拆不掉落；活塞推不动（不留孤立部件）")
    check("getBlockState(p).isAir()" in lb and "block.completeLegacy(" in lbe and 'putBoolean("LensBuilt", built)' in lbe
          and "be.markBuilt()" in lb, "旧版单格透镜自动补齐：只放进空气格；新放的直接记为已建好")
    check("LensLayout.mirrored(" in lb and "get2DDataValue()" in lb and "rootOf(pos, state)" in lb, "镜像换对称部件；形状按朝向转；右键任一格找根格")
    geom = src("vehicle/arrest/ArrestWireGeom.java")
    check("ArrestTuning.WIRE_HEIGHT" in geom, "钢索端点高度用 ArrestTuning.WIRE_HEIGHT（模型出口按同一值核对）")

    states = B.blockstates()
    n_parts = len(B.LENS_CELLS_RU)
    lens_vars = states.get("landing_lens", {}).get("variants", {})
    check(set(states) == {"arrest_sheave", "tailhook", "landing_lens"}
          and all(len(states[b]["variants"]) == 4 and all(f"facing={f}" in states[b]["variants"] for f in B.FACING_Y) for b in ("arrest_sheave", "tailhook"))
          and len(lens_vars) == 4 * n_parts
          and all(lens_vars.get(f"facing={f},part={i}", {}).get("model") == f"radaraddon:block/landing_lens_{i}" for f in B.FACING_Y for i in range(n_parts)),
          "方块状态：阻拦机 / 尾钩各 4 朝向；透镜 4 朝向 × 11 部件（各用自己那块模型）")
    for blk in ("arrest_sheave", "tailhook", "landing_lens"):
        models = [blk] if blk != "landing_lens" else [f"landing_lens_{i}" for i in range(n_parts)]
        check((RES / f"assets/radaraddon/blockstates/{blk}.json").is_file()
              and all((RES / f"assets/radaraddon/models/block/{mdl}.json").is_file() for mdl in models)
              and (RES / f"assets/radaraddon/models/item/{blk}.json").is_file()
              and (RES / f"data/radaraddon/loot_tables/blocks/{blk}.json").is_file(), f"{blk}：方块状态 + 模型 + 物品模型 + 掉落表")
    check(not (RES / "assets/radaraddon/models/block/landing_lens.json").exists(), "旧的单格透镜模型已删（不留没人引用的资源）")
    check(all((RES / f"assets/radaraddon/models/block/{p}.json").is_file() for p in ("tailhook_root", "tailhook_arm", "tailhook_head"))
          and (RES / "assets/radaraddon/textures/block/arrest.png").is_file(), "partial 模型 tailhook_root / arm / head + 贴图 arrest.png")
    # R1（用户 10-27"尾钩不要一个方块加钩子，只剩钩子和铰链"）：方块只有铰座，钩臂 / 钩头全是 partial；物品图标带放下的钩臂
    parts = {e["part"] for e in B.tailhook().els}
    check(parts == {"plate", "gusset", "lug", "pin"}, f"尾钩方块模型只有铰座（安装板 / 耳片 / 铰销），没有整块机身 {sorted(parts)}")
    item = json.loads((RES / "assets/radaraddon/models/item/tailhook.json").read_text(encoding="utf-8"))
    check(any(e.get("rotation", {}).get("angle") == 45.0 for e in item["elements"]), "尾钩物品图标：铰座 + 放下 45° 的钩臂")
    tb = src("vehicle/arrest/TailhookBlock.java")
    m = re.search(r"SHAPE_N\s*=\s*Block\.box\(([^)]*)\)", tb)
    box = [float(v) for v in m.group(1).split(",")] if m else []
    lo, hi = B.tailhook_bounds()
    check(len(box) == 6 and all(box[i] <= lo[i] + 1e-9 and box[i + 3] >= hi[i] - 1e-9 for i in range(3))
          and (box[4] - box[1]) <= 6, f"尾钩选择框只罩铰座（{box}）且罩住模型 {lo}..{hi}")
    check("public VoxelShape getCollisionShape" in tb and "return Shapes.empty();" in tb and "getOcclusionShape" in tb,
          "尾钩没有碰撞箱（不顶甲板、不挡车轮探地）、不遮挡邻块")
    mod_t = src("RadarAddonMod.java")
    seg = mod_t[mod_t.index('"tailhook", () -> new'):mod_t.index('"tailhook", () -> new') + 260]
    check(".noOcclusion()" in seg, "尾钩方块注册 noOcclusion（上方机身的底面不被剔掉）")
    check("by + ArrestTuning.PIVOT_Y" in src("vehicle/arrest/TailhookGeom.java"), "物理铰点 = 方块底面上 PIVOT_Y（铰座吊在机腹）")

    mod = src("RadarAddonMod.java")
    for blk in ("arrest_sheave", "tailhook", "landing_lens"):
        check(len(re.findall(r'"%s"' % blk, mod)) >= 3, f"注册：{blk} 方块 + 物品 + 方块实体")
    check("ArrestSheaveBlockEntity::new" in mod and "TailhookBlockEntity::new" in mod and "LandingLensBlockEntity::new" in mod,
          "注册：三个方块实体")
    gate = (ROOT / "tools/ai/test_naval_gun_reset.py").read_text(encoding="utf-8")
    check(all(f"'{b}'" in gate for b in ("arrest_sheave", "tailhook", "landing_lens")), "新 ID 已登记到 test_naval_gun_reset 白名单")
    cs = src("client/screen/ClientSetup.java")
    check("RadarPartialModels.TAILHOOK_ROOT_RL" in cs and "RadarPartialModels.TAILHOOK_ARM_RL" in cs and "RadarPartialModels.TAILHOOK_HEAD_RL" in cs,
          "钩臂根部 / 臂段 / 钩头 partial 在 RegisterAdditional 登记")
    check(all(f"{n}::new" in cs for n in ("ArrestSheaveRenderer", "TailhookRenderer", "LandingLensRenderer")), "三个渲染器登记")
    pm = src("client/RadarPartialModels.java")
    check('"block/tailhook_root"' in pm and '"block/tailhook_arm"' in pm and '"block/tailhook_head"' in pm,
          "partial 资源名 block/tailhook_root / arm / head")
    th = src("client/TailhookRenderer.java")
    check("be.pivotShip()" in th and "Axis.XP.rotation((float) be.renderTheta(pt))" in th and "ms.translate(-0.5, -0.5, i)" in th
          and "RadarPartialModels.TAILHOOK_ROOT" in th
          and "ms.translate(-0.5, -0.5, be.armLen())" in th, "钩臂渲染：平移到物理铰点 → 绕 X 转臂角，臂段 / 钩头位置与 build.py 一致")
    check("TailhookGeom.tip(pivotShip(), aftShip(), downShip(), armLen, renderTheta(partial))" in src("vehicle/arrest/TailhookBlockEntity.java"),
          "画面钩尖 = TailhookGeom.tip（物理同式）")
    check("lockedVertex(be, level, pt)" in sr and "hook.renderTip(pt)" in sr and "VsPhysics.pointToWorld(air" in sr
          and "VsPhysics.pointToLocal(deck, w, true)" in sr, "钢索 V 字顶点锁到被钩飞机尾钩画面上的钩尖（VS 渲染变换）")
    check("LensBall.cell(" in lr and "VsPhysics.directionToWorld(ship, n, true)" in lr and "new Vec3(nw.x, 0, nw.z)" in lr,
          "透镜光球：按本机尾钩仰角选格，下滑道按世界水平算（惯性稳定）")

    ind = strip(src("vs2/VsWheelInducer.java"))
    check("wheels.isEmpty() && hooks.isEmpty()" in ind and "arrest(state, now, dt)" in ind, "VS 补丁：只有尾钩没有车轮的飞机也跑物理")
    check("DeckRegistry.addReaction(deckId, o.reactA(), o.pointA())" in ind and "DeckRegistry.addReaction(deckId, o.reactB(), o.pointB())" in ind,
          "VS 补丁：拦阻反力分两点（两个滑轮座）给甲板船")
    check("DeckRegistry.link(shipId, eng.deckId(), now)" in ind, "VS 补丁：钩着就算接触（QoS 不单独冻住任一边）")
    check("DeckRegistry.snapshot(l.deckId(), now)" in ind and "ArrestLink.WORLD_DECK" in ind, "VS 补丁：船上索用该船本步快照；陆上索用世界甲板")
    sheave = src("vehicle/arrest/ArrestSheaveBlockEntity.java")
    check("VsPhysics.deckController(" in sheave and "ArrestRegistry.register(" in sheave and "ArrestRegistry.unregister(" in sheave,
          "阻拦机：所在船发布甲板快照；索登记 / 撤销")
    check("ArrestRegistry.clear()" in src("vehicle/catapult/CatapultServerEvents.java"), "服务器停止清阻拦索登记")
    for f in ("ArrestSheaveBlock", "TailhookBlock", "LandingLensBlock"):
        check("HorizontalDirectionalBlock.FACING" in src(f"vehicle/arrest/{f}.java"), f"{f}：FACING 水平朝向（与方块状态一致）")

    net = src("network/CatapultNetwork.java")
    check('PROTOCOL = "3"' in net and "registerMessage(0, CatapultActionPacket.class" in net,
          "弹射器通道协议 3 保留 0 号 HUD 尾钩动作包")
    hud = src("vehicle/catapult/CatapultHud.java")
    check("HUD_HOOK = 4" in hud and "toggleHudHookDown()" in hud, "HUD 动作 4 = 放下 / 收起本机尾钩")
    kb = src("client/KeyBindings.java")
    check("HUD_TAILHOOK" in kb and "event.register(HUD_TAILHOOK);" in kb and "GLFW_KEY_MINUS" in kb, "按键 HUD_TAILHOOK（-）注册")
    scope = src("client/hmd/HudRadarScope.java")
    check('"HOOK"' in scope and "HudGearClient.tailhookLabel(" in scope, "HUD 尾钩钮（HOOK / TRAP / BOLT）")
    tbe = src("vehicle/arrest/TailhookBlockEntity.java")
    check("ind.hudHookDown()" in tbe and "hasNeighborSignal" in tbe, "尾钩：红石或 HUD 手柄放下")
    # R1（用户 10-27"回收动画和自动脱钩检测"）：阻拦机判定脱钩 → CLEAR → 自动收钩；收钩动画在物理停了时由主线程接着走
    shot = strip(src("vehicle/arrest/ArrestShot.java"))
    check("ArrestTuning.REST_SECONDS" in shot and "ArrestTuning.RELEASE_PUSH_G" in shot and "ArrestTuning.HOLD_MAX_SECONDS" in shot
          and "HOLD_SECONDS)" not in shot, "自动脱钩按检测：回拉走完 + 不再往前走 + 钢索拉力小（收了油门），保持有上限（不是固定计时）")
    rtm = strip(src("vehicle/arrest/TailhookRuntime.java"))
    check('"RELEASE".equals(o.event()) ? "CLEAR"' in rtm, "钢索掉出钩 → 尾钩运行态发 CLEAR")
    check('if ("CLEAR".equals(ev)) hudHookDown = false;' in ind, "inducer 收到 CLEAR 清 HUD 放下手柄（自动收钩）")
    check("redstoneHeldUp = true" in tbe and "(signal && !redstoneHeldUp)" in tbe and "if (!signal) redstoneHeldUp = false;" in tbe,
          "红石放下的尾钩：CLEAR 后锁住收起，红石断开一次再接通才放下")
    check("PHYS_STALE_NANOS" in tbe and "ArrestTuning.HOOK_RETRACT_RATE / 20.0" in tbe and "th > 1e-3f" in tbe,
          "收钩动画：收回途中保持唤醒；物理线程停了由主线程按液压速度接着收")
    check("ArrestTuning.PIVOT_Y" in tbe, "护目镜钩尖深度按新铰点（机腹下）算")

    java = "\n".join(p.read_text(encoding="utf-8") for p in sorted((J / "vehicle/arrest").glob("*.java")))
    java += src("vehicle/catapult/CatapultHud.java")
    keys = set(re.findall(r'"(radaraddon\.arrest\.[a-z_.]+[a-z_])"', java))
    keys |= {f"radaraddon.arrest.phase.{p}" for p in ("ready", "runout", "hold", "slack", "retract", "parted")}
    keys |= {f"radaraddon.arrest.reason.{r}" for r in ("foul", "wide", "high", "slow")}
    ev = set(re.findall(r'"(ABORT_[A-Z_]+)"', strip(src("vehicle/arrest/ArrestLink.java"))))
    keys |= {f"radaraddon.arrest.event.{e.lower()}" for e in ev}
    keys |= {f"block.radaraddon.{b}" for b in ("arrest_sheave", "tailhook", "landing_lens")} | {"key.radaraddon.hud_tailhook"}
    keys = {k for k in keys if not k.endswith(".")}
    for lang in ("en_us", "zh_cn"):
        d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
        miss = sorted(k for k in keys if k not in d)
        check(not miss, f"{lang}：AG-1 语言键齐全（{len(keys)}）" + (f" 缺 {miss[:4]}" if miss else ""))
    reasons = set(re.findall(r'"(FOUL|WIDE|HIGH|SLOW)"', strip(src("vehicle/arrest/ArrestShot.java"))))
    check(reasons == {"FOUL", "WIDE", "HIGH", "SLOW"}, f"没钩住的原因都有提示文本（{sorted(reasons)}）")

    files = sorted((J / "vehicle/arrest").glob("*.java")) + [J / "vs2/ArrestRegistry.java"] \
        + [J / f"client/{n}.java" for n in ("ArrestQuads", "ArrestSheaveRenderer", "TailhookRenderer", "LandingLensRenderer")]
    for f in files:
        t = strip(f.read_text(encoding="utf-8"))
        ok = (len(re.findall(r"\b(class|interface|enum|record)\s+[A-Z]\w*", t)) == 1 and not re.search(r"new\s+[\w.<>]+\([^)]*\)\s*\{", t)
              and "switch" not in t)
        check(ok, f"[src] {f.relative_to(J)}：单一顶层类型、无匿名类 / switch")

    fails = [l for ok, l in results if not ok]
    for ok, label in results:
        if verbose or not ok:
            print(("OK   " if ok else "FAIL ") + label)
    print("ALL PASSED (%d)" % len(results) if not fails else "FAILED %d / %d" % (len(fails), len(results)))
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
