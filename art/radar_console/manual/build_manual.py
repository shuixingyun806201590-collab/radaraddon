"""PL-008 operator manual (HTML) for the two shipped console templates.

Reads: data/radaraddon/console_templates/{search_operator,fire_control}.json (parts, wiring), lang/zh_cn.json (part and
port names), shots.json + JPEGs from render_shots.py (real-mesh renders with projected part numbers).
Writes: manual.html next to this file. Everything per-part (number, label, type, panel, wiring) is generated from the
template data; only the type usage notes and the procedures are written by hand below.
Usage: python3 build_manual.py [--game [FRAMES_DIR]]
  --game also writes the in-game manual assets (textures/gui/console_manual + console_manual/data.json); FRAMES_DIR =
  animation frames {solo,ab}_NN.png captured from art/radar_console/a3/fc_search_to_lock.html (window.__renderAt).
"""
import html
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
RES = ROOT / "src/main/resources"
LANG = json.loads((RES / "assets/radaraddon/lang/zh_cn.json").read_text(encoding="utf-8"))
SHOTS = json.loads((HERE / "shots.json").read_text(encoding="utf-8"))

# How each part type is operated (ConsoleClientInteract / ConsolePartType).
USE = {
    "toggle2": "右键扳动；对着它滚轮：上 = 开，下 = 关",
    "toggle3": "右键往上扳一档；滚轮上下各一档",
    "knob": "按住右键左右拖动；有档位的（如 RANGE）滚轮一格一档，无档位的滚轮微调",
    "wheel": "按住右键拖动旋转；滚轮微调",
    "button": "右键按下，按住保持，松开弹起",
    "lit_button": "同按钮；按钮里的灯由接线点亮",
    "guarded_button": "第一次右键掀开保护罩，再右键才按得下；罩合着按不下",
    "key_switch": "右键转钥匙（开 / 关）",
    "selector": "右键转到下一档；滚轮上下",
    "joystick": "右键进入操控：移动鼠标推杆（视角不动），再按右键退出并回中",
    "slider": "按住右键上下拖；滚轮微调",
    "lamp": "只显示；Shift+滚轮改颜色",
    "annunciator": "只显示（字牌亮 / 闪）；Shift+滚轮改颜色",
    "meter": "只显示",
    "digits": "只显示；Shift+滚轮改显示格式",
    "buzzer": "接线为真时响；Shift+滚轮改音色",
    "terminal": "接线端子，把核心信号引出来给别的部件；Shift+滚轮改信号类型",
    "label": "铭牌（物品改名后放上即为文字）",
    "crt_ppi": "画面由接上的视频口决定；滚轮调亮度，Shift+滚轮换显示设置",
    "crt_a": "同 CRT；火控视频接到这种 2×1 框时画距离扫迹",
    "crt_b": "同 CRT；火控视频接到这里画方位–仰角接收机画面",
    "crt_e": "同 CRT（仰角–距离）",
    "lamp_row": "只显示；Shift+滚轮改颜色",
    "iff_panel": "右键点某一位拨轮 +1，滚轮 ±1（改应答机码，0 不写入）；右键黑钮 = 询问",
    "ant_panel": "右键左侧选择钮换下一个碟（滚轮上下）；右键 SHR 共享绑 / EXC 独占绑 / CLR 解绑。旁边 ANT CTL 拨杆：上 = 火控完全控制天线（锁定时碟拧向目标），下 = 不碰天线（照样锁定制导，碟继续搜索）",
}

TEMPLATES = [
    ("search_operator", "搜索席", "核心在右手边（核心左侧 4 列）。一个人操作一台搜索雷达：开机、量程、扇扫、找目标、标记、询问、交火控、数据链。",
     ["search_desk", "search_slant", "search_overview"]),
    ("fire_control", "火控席", "核心在左手边（核心右侧 4 列）。右起第 1 列是指示雷达（自带搜索，用来标目标），第 2 列火控操作，第 3 列告警与发射，第 4 列手动跟踪、火控两屏、IFF、ANT。",
     ["fc_desk", "fc_slant", "fc_overview"]),
]
SHOT_NAMES = {"overview": "整台", "desk": "台面", "slant": "斜台"}
KIND = {"desk": "台面", "slant": "斜台", "wall": "竖板", "frame": "框架"}


def strip(s, prefix):
    return s[len(prefix):] if s.startswith(prefix) else s


def type_name(t):
    return strip(LANG.get(f"item.radaraddon.console_part_{t}", t), "操作台部件：")


def port_name(t, port):
    n = LANG.get(f"console.port.{t}.{port}")
    return n.split(" · ", 1)[1] if n and " · " in n else (n or port)


def core_name(pid):
    return LANG.get(f"console.port.core.{pid}", pid)


def panel_place(tpl, block_id):
    blocks = {b["id"]: b for b in tpl["blocks"]}
    b = blocks[block_id]
    cols = sorted({abs(x["at"][0]) for x in tpl["blocks"]})
    col = cols.index(abs(b["at"][0])) + 1
    return f"第 {col} 列 · {KIND.get(b['kind'], b['kind'])}"


def rows_for(name):
    tpl = json.loads((RES / f"data/radaraddon/console_templates/{name}.json").read_text(encoding="utf-8"))
    wires = {}
    for c in tpl["cables"]:
        a, b = c["from"], c["to"]
        for here, there in ((a, b), (b, a)):
            pid, _, port = here.partition(".")
            if pid == "core":
                continue
            cid = there.split(".", 1)[1] if there.startswith("core.") else there
            arrow = "→" if here == a else "←"
            wires.setdefault(pid, []).append((port, arrow, core_name(cid) if there.startswith("core.") else there, cid))
    rows = []
    for i, p in enumerate(tpl["parts"], 1):
        t = p["type"]
        w = wires.get(p["id"], [])
        rows.append({
            "n": i, "id": p["id"], "label": p.get("label", p["id"]), "type": t, "tname": type_name(t),
            "place": panel_place(tpl, p["on"]),
            "kind": next(b["kind"] for b in tpl["blocks"] if b["id"] == p["on"]),
            "wires": [(port_name(t, port), arrow, cname, cid) for port, arrow, cname, cid in w],
            "use": USE.get(t, ""),
        })
    return rows


def esc(s):
    return html.escape(str(s), quote=True)


def section(name, title, intro, shots):
    rows = rows_for(name)
    num = {r["id"]: r["n"] for r in rows}
    surface = {r["id"]: ("desk" if r["kind"] == "desk" else "slant") for r in rows}
    tabs, figs = [], []
    for k, sh in enumerate(shots):
        d = SHOTS[sh]
        kind = sh.split("_", 1)[1]
        tabs.append(f'<button type="button" class="tab{" on" if k == 0 else ""}" data-shot="{sh}" aria-pressed="{"true" if k == 0 else "false"}">{SHOT_NAMES[kind]}</button>')
        marks = []
        for pid, (x, y, vis) in d["anchors"].items():
            # overview = orientation only; each close-up numbers only its own surface (desk / slant)
            if kind == "overview" or not vis or pid not in num or surface[pid] != kind:
                continue
            marks.append(f'<a class="mk" href="#{name}-{pid}" data-id="{name}-{pid}" style="left:{x}%;top:{y}%">{num[pid]}</a>')
        figs.append(f'<div class="fig{"" if k == 0 else " off"}" data-shot="{sh}"><img src="{d["image"]}" alt="{esc(title)}{SHOT_NAMES[kind]}渲染图，编号对应右侧表格" width="{d["w"]}" height="{d["h"]}" loading="lazy">{"".join(marks)}</div>')
    trs = []
    for r in rows:
        wires = "".join(f'<div class="w"><span class="pp">{esc(a)}</span> {b} <code title="{esc(cid)}">{esc(c)}</code></div>' for a, b, c, cid in r["wires"]) or '<span class="none">无接线</span>'
        trs.append(f'<tr id="{name}-{r["id"]}" data-id="{name}-{r["id"]}"><td class="n">{r["n"]}</td><td class="part"><b>{esc(r["label"])}</b><div class="sub">{esc(r["tname"])} · {esc(r["place"])}</div></td>'
                   f'<td class="wire">{wires}</td><td class="use">{esc(r["use"])}</td></tr>')
    return f'''
<section class="tpl" id="{name}">
  <h2>{esc(title)} <span class="tid">{name}</span></h2>
  <p class="lead">{esc(intro)}</p>
  <div class="split">
    <div class="viewer">
      <div class="tabs" role="group" aria-label="视角">{"".join(tabs)}</div>
      {"".join(figs)}
      <p class="cap">真实部件网格离线渲染（和游戏同一套模型与贴图）。「台面」「斜台」上的编号 = 右表序号，点编号跳到那一行；点表格行会切到能看见它的视角。「整台」是总览。</p>
    </div>
    <div class="tablewrap">
      <table>
        <thead><tr><th>#</th><th>部件</th><th class="wire">接到核心</th><th>怎么操作</th></tr></thead>
        <tbody>{"".join(trs)}</tbody>
      </table>
    </div>
  </div>
</section>'''


PROCS = '''
<section id="procs">
  <h2>操作流程</h2>
  <div class="procs">
    <article>
      <h3>摆台与上座</h3>
      <ol>
        <li>创造模式：手持<b>操作台说明书</b>右键打开，选模板，点「在此核心摆放」，按模板一次摆好台子、部件和线（空间不够会提示被占格数，不覆盖已有方块）。台子已搭好时可以「只接线」。</li>
        <li>生存模式：照本手册的图手搭：核心、框架、台面、斜台，放部件，用线缆连端口（按住线缆物品可看接线示意，剪线钳拆线）。</li>
        <li>站在台前操作即可（坐椅子也行）。发射、提示只认核心 8 格内的人。</li>
      </ol>
    </article>
    <article>
      <h3>搜索席：发现到交火控</h3>
      <ol>
        <li>天线：附近带馈源的搜索天线会就近接上；要指定就右键核心打开核心面板的天线页（ID / SET / SHR / EXC / CLR）。<b>ANT</b> 灯亮 = 有可用天线。</li>
        <li><b>PWR</b>、<b>TX</b> 拨杆开（模板起始就是开）。先亮 <b>WARM</b>，预热完 <b>PWR OK</b>、<b>TX ON</b>。</li>
        <li><b>RANGE</b> 6 档旋钮选量程，<b>SECTOR</b> / <b>WIDTH</b> 手轮设扇扫中心和宽度；<b>GAIN</b>、<b>BRIGHT</b>、<b>MTI</b> 按需。</li>
        <li>在 PPI、B 显、A 显上找回波，<b>CONTACTS</b> 是目标数。</li>
        <li>标记：<b>AZ MARK</b> 手轮把方位线转到目标，<b>RNG MARK</b> 旋钮把距离线放到目标附近，按 <b>MARK</b>：两条线交点最近的回波被选中。</li>
        <li><b>IFF</b> 询问；<b>FCR</b>（TO FC）把选中目标交给火控雷达；<b>DLINK</b> 开数据链（DLINK 灯）。</li>
      </ol>
    </article>
    <article>
      <h3>火控席：单舰锁定与发射</h3>
      <ol>
        <li>火控台自己就是火控雷达：给核心绑一面天线（<b>ANT</b> 部件或核心面板「天线」页）就能用，<b>FCR</b> 旋钮 0 = 本台；1、2… 才是同船 48 格内的<b>跟踪雷达</b>方块。<b>FC PWR</b> 开，<b>FC ON</b> 灯亮。锁定后天线盯住目标，PPI 暂停扫描，解锁恢复。</li>
        <li>右起第 1 列是指示雷达：同搜索席，用 <b>AZ</b> 手轮 + <b>RNG</b> 旋钮 + <b>MARK</b> 标目标。</li>
        <li>直接锁：按 <b>LOCK</b> 锁本台标记的目标，<b>LOCK</b> 字牌、<b>TRACK</b>、<b>QUAL</b> 跟踪质量、<b>RANGE M</b> 斜距。</li>
        <li>或手动跟踪：<b>MAN</b> 开，<b>TRACK</b> 操纵杆带火控碟转方位（碟只有一个转轴，仰角是逻辑波门），<b>GATE</b> 推子推距离门；看 <b>FC</b> 方位–仰角屏和 <b>FC RNG</b> 距离屏，目标进门 <b>IN GATE</b> 亮，按 <b>LOCK</b> 捕获。<b>SLAVE</b> 开着时发射架先沿火控视线预指；锁定后由原视线火控按提前量接管。</li>
        <li><b>IFF</b> 面板：拨轮设本船码，黑钮询问；绿灯友方，琥珀灯无应答。</li>
        <li><b>WPN</b> 选武器（<b>READY</b> 就绪弹数），<b>ARM</b> 钥匙，掀罩按 <b>FIRE</b>：<b>MSL AWAY</b> 亮；打友方会被拦，<b>HOLD FIRE</b> 亮、<b>HORN</b> 响。</li>
        <li><b>TTG</b> 倒数，命中 <b>HIT</b> / 未命中 <b>MISS</b> 字牌亮 3 秒。</li>
      </ol>
    </article>
    <article>
      <h3>A射B导（两船）</h3>
      <ol>
        <li>B 船：搜索（搜索席或原搜索雷达）绑自己的碟，并在天线页按 <b>SHR</b> 共享出来。</li>
        <li>两船设成同一个非零 IFF 码（远程绑碟和数据链都认这个码）。</li>
        <li>B 船选中目标按 TO FC（搜索席 <b>FCR</b> 按钮）。</li>
        <li>A 船火控席 <b>ANT</b>：转选择钮到 B 的碟（候选 = 本船碟 + 10 km 内同码、已分享、没被独占的碟），按 <b>SHR</b>。<b>BOUND</b> 绿灯 + <b>REMOTE</b> 琥珀灯 = 远程绑上。</li>
        <li>A 船 <b>LOCK</b>（经 B 的碟照射），<b>ARM</b> + <b>FIRE</b>：弹从 A 的发射架出，B 持续照射导引。</li>
      </ol>
    </article>
  </div>
</section>
<section id="trouble">
  <h2>常见提示</h2>
  <dl class="trouble">
    <dt>面板未通电：没有连到操作台核心</dt><dd>面板没连到核心（成员断开或核心被拆）。检查框架 / 面板是否相连到核心。</dd>
    <dt>没有绑定天线 / PPI 无回波</dt><dd>附近没有带馈源的天线，或天线页没绑上；<b>ANT</b> 灯不亮就是这个。</dd>
    <dt>ANT 窗显示 NO FCR</dt><dd><b>FCR</b> 旋钮选了 1 以上，但同船 48 格内没有那么多<b>跟踪雷达</b>方块（机载火控雷达不算）；旋回 0 用本台自带的火控雷达。</dd>
    <dt>动作栏没有提示</dt><dd>提示只发给核心 8 格内（或坐在本台椅子上）的人；离台太远既看不到提示，也发不了弹。</dd>
    <dt>ANT 窗显示 BUSY / IFF / RANGE</dt><dd>BUSY：碟被别人独占或对方没共享；IFF：码不同或为 0；RANGE：超过 10 km。</dd>
    <dt>按 FIRE 没反应</dt><dd>按顺序查：火控绑上了、<b>ARM</b> 已开、人在台边 8 格内、火控开机、<b>WPN</b> 选到了有弹的武器、目标不是友方（<b>HOLD FIRE</b>）。</dd>
    <dt>模板放不下 / 只限创造模式</dt><dd>一键摆放只在创造模式可用，空间不够时提示被占格数，不会覆盖已有方块。</dd>
  </dl>
</section>'''


def page():
    secs = "".join(section(*t) for t in TEMPLATES)
    return f'''<title>雷达操作台手册</title>
<meta name="claude:viewport-fit-sides" content="cover">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Chakra+Petch:wght@600;700&family=Noto+Sans+SC:wght@400;600;700&family=Share+Tech+Mono&display=swap">
<style>
/* Layout: technical manual. Per template: 3D render with numbered callouts beside a part table; then procedures and troubleshooting. */
:root {{
  --paper: #eef0ea; --ink: #1d2420; --muted: #5b675e; --rule: #c9cfc4; --plate: #dfe3da;
  --console: #7d8c80; --accent: #b86a00; --mark: #d97706; --mark-ink: #1d1404; --hi: #fff3d6;
  --display: "Chakra Petch", "Noto Sans SC", system-ui, sans-serif; --body: "Noto Sans SC", system-ui, sans-serif;
  --mono: "Share Tech Mono", ui-monospace, monospace;
}}
@media (prefers-color-scheme: dark) {{ :root:not([data-theme="light"]) {{
  --paper: #141917; --ink: #dbe3d8; --muted: #93a195; --rule: #2d3832; --plate: #1c2420;
  --console: #8fa093; --accent: #ffa826; --mark: #ffa826; --mark-ink: #1a1203; --hi: #3a2c10; color-scheme: dark; }} }}
:root[data-theme="dark"] {{
  --paper: #141917; --ink: #dbe3d8; --muted: #93a195; --rule: #2d3832; --plate: #1c2420;
  --console: #8fa093; --accent: #ffa826; --mark: #ffa826; --mark-ink: #1a1203; --hi: #3a2c10; color-scheme: dark; }}
body {{ background: var(--paper); color: var(--ink); font: 15px/1.65 var(--body);
  padding-left: max(16px, env(safe-area-inset-left, 0px)); padding-right: max(16px, env(safe-area-inset-right, 0px)); padding-block: 24px 48px; }}
.wrap {{ max-width: 1360px; margin: 0 auto; display: grid; gap: 40px; }}
header {{ display: grid; gap: 8px; border-bottom: 3px solid var(--console); padding-bottom: 16px; }}
.eyebrow {{ font: 13px var(--mono); color: var(--muted); letter-spacing: 0.1em; text-transform: uppercase; }}
h1 {{ font: 700 clamp(26px, 4vw, 40px)/1.1 var(--display); margin: 0; text-wrap: balance; }}
h2 {{ font: 700 26px/1.2 var(--display); margin: 0 0 6px; text-wrap: balance; }}
h3 {{ font: 700 17px/1.3 var(--display); margin: 0 0 8px; color: var(--accent); }}
.tid {{ font: 14px var(--mono); color: var(--muted); font-weight: 400; }}
.lead {{ margin: 0 0 16px; max-width: 75ch; color: var(--muted); }}
nav {{ display: flex; flex-wrap: wrap; gap: 6px 16px; font-size: 14px; }}
nav a {{ color: var(--accent); }}
.split {{ display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); gap: 20px; align-items: start; }}
@media (max-width: 1000px) {{ .split {{ grid-template-columns: minmax(0, 1fr); }} }}
.viewer {{ position: sticky; top: env(safe-area-inset-top, 0px); display: grid; gap: 8px; min-width: 0; }}
@media (max-width: 1000px) {{ .viewer {{ position: static; }} }}
.tabs {{ display: flex; gap: 6px; }}
.tab {{ font: 600 14px var(--body); background: var(--plate); color: var(--ink); border: 1px solid var(--rule); border-radius: 4px; padding: 5px 14px; cursor: pointer; }}
.tab.on {{ background: var(--console); color: #fff; border-color: var(--console); }}
.tab:focus-visible, .mk:focus-visible, tr:focus-visible {{ outline: 2px solid var(--accent); outline-offset: 2px; }}
.fig {{ container-type: inline-size; position: relative; border: 1px solid var(--rule); border-radius: 6px; overflow: hidden; background: #181a18; }}
.fig.off {{ display: none; }}
.fig img {{ display: block; width: 100%; height: auto; max-width: 100%; }}
.mk {{ position: absolute; transform: translate(-50%, -50%); font: 700 clamp(9px, 1.8cqw, 13px)/1 var(--mono);
  min-width: 1.9em; height: 1.9em; line-height: 1.9em; padding: 0 0.3em; border-radius: 1em;
  background: var(--mark); color: var(--mark-ink); text-align: center; text-decoration: none;
  box-shadow: 0 0 0 2px rgba(0,0,0,.55); }}
.mk.hot {{ background: #fff; color: #000; transform: translate(-50%, -50%) scale(1.25); z-index: 2; }}
.cap {{ margin: 0; font-size: 13px; color: var(--muted); }}
.tablewrap {{ overflow-x: auto; min-width: 0; }}
table {{ width: 100%; border-collapse: collapse; font-size: 14px; }}
th {{ text-align: left; font: 12px var(--mono); color: var(--muted); letter-spacing: .08em; border-bottom: 2px solid var(--rule); padding: 6px 8px; }}
td {{ border-bottom: 1px solid var(--rule); padding: 7px 8px; vertical-align: top; }}
td.n {{ font: 700 14px var(--mono); color: var(--accent); width: 2.5em; font-variant-numeric: tabular-nums; }}
td.use {{ color: var(--muted); }}
td.part {{ min-width: 7.5em; }}
th.wire, td.wire {{ width: 34%; }}
tr.hot td {{ background: var(--hi); }}
.sub {{ font-size: 12px; color: var(--muted); }}
.w {{ overflow-wrap: anywhere; }}
.pp {{ color: var(--muted); }}
code {{ font: 13px var(--mono); }}
.none {{ color: var(--muted); font-size: 13px; }}
.procs {{ display: grid; grid-template-columns: repeat(auto-fit, minmax(300px, 1fr)); gap: 16px; }}
.procs article {{ background: var(--plate); border: 1px solid var(--rule); border-radius: 6px; padding: 16px; min-width: 0; }}
.procs ol {{ margin: 0; padding-left: 1.3em; display: grid; gap: 6px; }}
.trouble {{ display: grid; grid-template-columns: minmax(0, 18em) minmax(0, 1fr); gap: 8px 20px; margin: 0; }}
@media (max-width: 700px) {{ .trouble {{ grid-template-columns: minmax(0, 1fr); }} }}
.trouble dt {{ font-weight: 700; }}
.trouble dd {{ margin: 0; color: var(--muted); }}
footer {{ font-size: 13px; color: var(--muted); border-top: 1px solid var(--rule); padding-top: 12px; }}
@media (prefers-reduced-motion: reduce) {{ .mk {{ transition: none; }} }}
</style>
<div class="wrap">
  <header>
    <div class="eyebrow">PL-008 · DIY 雷达操作台</div>
    <h1>雷达操作台手册</h1>
    <p class="lead" style="margin:0">两个随模组提供的模板：<b>搜索席</b>和<b>火控席</b>。每台给出 3D 渲染图（编号对应部件表）、每个部件接到核心哪个端口、怎么操作，最后是操作流程和常见提示。</p>
    <nav aria-label="目录"><a href="#search_operator">搜索席</a><a href="#fire_control">火控席</a><a href="#procs">操作流程</a><a href="#trouble">常见提示</a></nav>
  </header>
  {secs}
  {PROCS}
  <footer>部件表由模板文件自动生成（<code>console_templates/*.json</code> + 语言文件）；图为真实部件网格的离线渲染，CRT 上是示意画面。生成脚本：<code>art/radar_console/manual/</code>。</footer>
</div>
<script>
(() => {{
  document.querySelectorAll(".tpl").forEach(sec => {{
    const tabs = [...sec.querySelectorAll(".tab")], figs = [...sec.querySelectorAll(".fig")];
    tabs.forEach(t => t.addEventListener("click", () => {{
      tabs.forEach(x => {{ const on = x === t; x.classList.toggle("on", on); x.setAttribute("aria-pressed", on ? "true" : "false"); }});
      figs.forEach(f => f.classList.toggle("off", f.dataset.shot !== t.dataset.shot));
    }}));
  }});
  const hot = (id, on) => document.querySelectorAll('[data-id="' + id + '"]').forEach(e => e.classList.toggle("hot", on));
  document.querySelectorAll("[data-id]").forEach(el => {{
    el.addEventListener("mouseenter", () => hot(el.dataset.id, true));
    el.addEventListener("mouseleave", () => hot(el.dataset.id, false));
    el.addEventListener("focus", () => hot(el.dataset.id, true));
    el.addEventListener("blur", () => hot(el.dataset.id, false));
  }});
  document.querySelectorAll(".mk").forEach(m => m.addEventListener("click", e => {{
    e.preventDefault();
    const row = document.getElementById(m.dataset.id);
    if (row) {{ row.scrollIntoView({{ block: "center", behavior: matchMedia("(prefers-reduced-motion: reduce)").matches ? "auto" : "smooth" }}); hot(m.dataset.id, true); setTimeout(() => hot(m.dataset.id, false), 1600); }}
  }}));
  document.querySelectorAll("tr[data-id]").forEach(r => {{
    r.tabIndex = 0;
    r.addEventListener("click", () => {{
      const id = r.dataset.id, sec = r.closest(".tpl");
      const fig = [...sec.querySelectorAll(".fig")].find(f => f.querySelector('.mk[data-id="' + id + '"]'));
      if (fig && fig.classList.contains("off")) sec.querySelector('.tab[data-shot="' + fig.dataset.shot + '"]').click();
      hot(id, true); setTimeout(() => hot(id, false), 1600);
    }});
  }});
}})();
</script>
'''




# ---------------------------------------------------------------- in-game manual (console_manual item)
GAME_TEX = RES / "assets/radaraddon/textures/gui/console_manual"
GAME_DATA = RES / "assets/radaraddon/console_manual/data.json"
GAME_W = 640
ANIM = {"fps": 2, "frames": 52, "scenarios": {"solo": [0, 6, 8, 12, 14, 17, 18.5, 22.5], "ab": [0, 5, 7.5, 11, 13.5, 17, 18.5, 22.5]}}


def quant_png(im, path, colors=192):
    im.convert("RGB").quantize(colors=colors, method=2, dither=0).save(path, optimize=True)


def game_assets(frames_dir=None):
    """Writes the textures + data.json the in-game manual (ConsoleManualScreen) reads. Texts come from lang keys."""
    from PIL import Image
    GAME_TEX.mkdir(parents=True, exist_ok=True)
    GAME_DATA.parent.mkdir(parents=True, exist_ok=True)
    out = {"templates": [], "anim": {"fps": ANIM["fps"], "frames": ANIM["frames"], "w": 0, "h": 0, "scenarios": []}}
    for name, _title, _intro, shots in TEMPLATES:
        tpl = json.loads((RES / f"data/radaraddon/console_templates/{name}.json").read_text(encoding="utf-8"))
        blocks = {b["id"]: b for b in tpl["blocks"]}
        cols = sorted({abs(b["at"][0]) for b in tpl["blocks"]})
        rows = []
        for i, p in enumerate(tpl["parts"], 1):
            wires = []
            byid = {q["id"]: q for q in tpl["parts"]}
            for c in tpl["cables"]:
                for here, there, outward in ((c["from"], c["to"], 1), (c["to"], c["from"], 0)):
                    pid, _, port = here.partition(".")
                    if pid != p["id"]:
                        continue
                    if there.startswith("core."):
                        wires.append([port, outward, there[5:]])
                    else:  # 部件到部件（FC-6 ANT CTL → ANT）："@铭牌|类型|端口"
                        oid, _, oport = there.partition(".")
                        o = byid[oid]
                        wires.append([port, outward, "@" + o.get("label", oid) + "|" + o["type"] + "|" + oport])
            b = blocks[p["on"]]
            rows.append({"n": i, "id": p["id"], "label": p.get("label", p["id"]), "type": p["type"],
                         "col": cols.index(abs(b["at"][0])) + 1, "kind": b["kind"], "wires": wires})
        num = {r["id"] for r in rows}
        kinds = {r["id"]: ("desk" if r["kind"] == "desk" else "slant") for r in rows}
        sh_out = []
        for sh in shots:
            d = SHOTS[sh]
            key = sh.split("_", 1)[1]
            im = Image.open(HERE / d["image"])
            h = round(im.height * GAME_W / im.width)
            quant_png(im.resize((GAME_W, h), Image.LANCZOS), GAME_TEX / f"{sh}.png")
            marks = {pid: [x, y] for pid, (x, y, vis) in d["anchors"].items()
                     if vis and pid in num and key != "overview" and kinds[pid] == key}
            sh_out.append({"key": key, "tex": f"textures/gui/console_manual/{sh}.png", "w": GAME_W, "h": h, "marks": marks})
        out["templates"].append({"id": name, "shots": sh_out, "rows": rows})
    if frames_dir:
        fd = Path(frames_dir)
        (GAME_TEX / "anim").mkdir(exist_ok=True)
        for sc, phases in ANIM["scenarios"].items():
            for i in range(ANIM["frames"]):
                im = Image.open(fd / f"{sc}_{i:02d}.png")
                im = im.resize((512, round(im.height * 512 / im.width)), Image.LANCZOS)
                out["anim"]["w"], out["anim"]["h"] = im.width, im.height
                quant_png(im, GAME_TEX / "anim" / f"{sc}_{i:02d}.png", 128)
            out["anim"]["scenarios"].append({"id": sc, "phases": phases})
    elif GAME_DATA.exists():
        out["anim"] = json.loads(GAME_DATA.read_text(encoding="utf-8"))["anim"]
    GAME_DATA.write_text(json.dumps(out, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print("game manual assets written")


if __name__ == "__main__":
    import sys
    (HERE / "manual.html").write_text(page(), encoding="utf-8")
    print("manual.html written")
    if "--game" in sys.argv:  # --game [FRAMES_DIR]: textures + data.json for the in-game manual
        i = sys.argv.index("--game")
        game_assets(sys.argv[i + 1] if len(sys.argv) > i + 1 else None)
