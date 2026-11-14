"""RP-1 helicopter rappel demo (user 11-10 "用art做个动画我看看"): an animated page built from the mod's own block models
and textures - a block-built helicopter (a stand-in for a player's VS ship) flies in and hovers, the rappel anchor under
the door beam drops its rope, a player steps out, falls into the rope, slides down at the game's speed, brakes, slides on
and lands; then the rope is taken up and the helicopter leaves. The motion follows RappelMath / the crane rope climb:
rope to the ground, at most 48 blocks; keys off 0.35 a tick (vanilla ladder 0.15 + 0.2), sneak holds, the player kept
within 0.3 of the rope, carried from the rope's TOP when the helicopter drifts / turns (followTop), a rope short of the
ground leaves the player hanging 1.6 under its end (the helicopter then comes down until the feet touch). Hover height,
drift and speed are controls. Not game code, not a game screenshot.
Run: python tools/ai/build_rappel_demo.py --out <file.html>            (artifact page: three.js from the CDN)
     python tools/ai/build_rappel_demo.py --out <file.html> --three <dir>  (stand-alone page, libraries inlined, for
                                                                           headless screenshots)
"""
from pathlib import Path
import argparse
import json
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_gantry_demo import CDN, RES, tex_uri  # noqa: E402

MODELS = ("rappel_anchor", "rappel_anchor_stowed", "telescopic_boom")

PAGE = r'''<title>直升机绳降</title>
<meta name="claude:viewport-fit-sides" content="cover">
<link rel="preconnect" href="https://fonts.googleapis.com">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Barlow+Condensed:wght@500;600;700&family=IBM+Plex+Mono:wght@400;500&family=Noto+Sans+SC:wght@400;500;700&display=swap">
<style>
/* Layout: the landing zone fills the view edge to edge; a control rail on the right (under the view on phones). */
:root {
  --bg: #e7eae4; --panel: #f4f5f1; --fg: #1d201a; --muted: #5a6152; --line: #d0d5c8; --chip: #e1e5da;
  --accent: #8a6a0b; --accent-fill: #d8a72a; --olive: #4e5539; --olive-ink: #f1f3ec; --now: #4e5539;
  --sky-top: #8fb2d2; --sky-bottom: #dfe8ee; --label-bg: rgba(29, 32, 26, .84); --label-fg: #f4f5f1;
  --font-display: "Barlow Condensed", "Noto Sans SC", system-ui, sans-serif;
  --font-body: "Noto Sans SC", system-ui, sans-serif;
  --font-mono: "IBM Plex Mono", ui-monospace, monospace;
}
@media (prefers-color-scheme: dark) { :root:not([data-theme="light"]) {
  --bg: #111410; --panel: #181b16; --fg: #e3e6de; --muted: #9aa290; --line: #2a2f26; --chip: #22271f;
  --accent: #e6b84a; --accent-fill: #d8a72a; --olive: #7d8a58; --olive-ink: #111410; --now: #b9c58f;
  --sky-top: #22303c; --sky-bottom: #55636e; --label-bg: rgba(241, 243, 236, .9); --label-fg: #111410; color-scheme: dark } }
:root[data-theme="dark"] {
  --bg: #111410; --panel: #181b16; --fg: #e3e6de; --muted: #9aa290; --line: #2a2f26; --chip: #22271f;
  --accent: #e6b84a; --accent-fill: #d8a72a; --olive: #7d8a58; --olive-ink: #111410; --now: #b9c58f;
  --sky-top: #22303c; --sky-bottom: #55636e; --label-bg: rgba(241, 243, 236, .9); --label-fg: #111410; color-scheme: dark }
html, body { height: 100%; }
body { background: var(--bg); color: var(--fg); font-family: var(--font-body); font-size: 14px; line-height: 1.55; }
.app { display: grid; grid-template-columns: minmax(0, 1fr) 352px; height: 100%; }
.view { position: relative; min-width: 0; min-height: 0; overflow: hidden;
  background: linear-gradient(var(--sky-top), var(--sky-bottom)); }
.view canvas { display: block; width: 100%; height: 100%; touch-action: none; }
.hud { position: absolute; left: max(12px, env(safe-area-inset-left, 0px)); top: max(12px, env(safe-area-inset-top, 0px));
  display: flex; gap: 6px; flex-wrap: wrap; pointer-events: none; max-width: calc(100% - 24px); }
.hud span { font: 600 14px/1 var(--font-display); letter-spacing: .04em; padding: 6px 9px; border-radius: 3px;
  background: var(--label-bg); color: var(--label-fg); font-variant-numeric: tabular-nums; }
.hud .key { background: var(--accent-fill); color: #1d201a; }
.toast { position: absolute; left: 50%; bottom: max(16px, env(safe-area-inset-bottom, 0px)); transform: translateX(-50%);
  background: var(--label-bg); color: var(--label-fg); padding: 8px 14px; border-radius: 4px; font-size: 13.5px;
  max-width: calc(100% - 32px); text-align: center; }
.panel { background: var(--panel); border-left: 1px solid var(--line); overflow-y: auto; padding-block: 22px 28px;
  padding-left: max(16px, env(safe-area-inset-left, 0px)); padding-right: max(16px, env(safe-area-inset-right, 0px));
  display: flex; flex-direction: column; gap: 18px; }
.eyebrow { margin: 0; font: 600 12px/1 var(--font-display); letter-spacing: .14em; text-transform: uppercase; color: var(--muted); }
h1 { margin: 6px 0 0; font: 700 34px/1 var(--font-display); letter-spacing: .02em; text-wrap: balance; }
.hazard { height: 6px; margin-top: 12px; background: repeating-linear-gradient(135deg, var(--accent-fill) 0 8px, #1d201a 8px 16px); }
.lede { margin: 12px 0 0; color: var(--muted); }
.row { display: flex; gap: 8px; flex-wrap: wrap; align-items: center; }
button { font: 500 13.5px/1 var(--font-body); padding: 9px 12px; border-radius: 4px; border: 1px solid var(--line);
  background: var(--chip); color: var(--fg); cursor: pointer; }
button:hover { border-color: var(--muted); }
button[aria-pressed="true"] { background: var(--olive); border-color: var(--olive); color: var(--olive-ink); }
button:focus-visible, input:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }
button.primary { background: var(--accent-fill); border-color: var(--accent-fill); color: #1d201a; font-weight: 700; }
.views button { flex: 1 1 auto; }
.lab { display: flex; justify-content: space-between; align-items: baseline; gap: 8px; }
.lab b { font: 600 18px/1 var(--font-display); letter-spacing: .03em; }
.num { font: 500 18px/1 var(--font-mono); font-variant-numeric: tabular-nums; }
.unit { color: var(--muted); font-family: var(--font-mono); font-size: 12.5px; }
.rule { margin: 4px 0 0; color: var(--muted); font-size: 12.5px; }
input[type=range] { width: 100%; accent-color: var(--accent-fill); margin: 6px 0 0; }
.check { display: flex; align-items: center; gap: 8px; color: var(--muted); font-size: 13px; }
.steps { margin: 0; padding: 14px 0 0; border-top: 1px solid var(--line); list-style: none; counter-reset: s; display: grid; gap: 4px; }
.steps li { counter-increment: s; display: grid; grid-template-columns: 22px 1fr; gap: 6px; padding: 5px 6px; border-radius: 3px; color: var(--muted); }
.steps li::before { content: counter(s); font: 600 14px/1.4 var(--font-display); color: var(--muted); }
.steps li[data-on="1"] { background: var(--chip); color: var(--fg); }
.steps li[data-on="1"]::before { color: var(--now); }
.steps small { display: block; font-size: 12px; color: var(--muted); }
.stats { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px 14px; border-top: 1px solid var(--line); padding-top: 14px; }
.stats div { display: grid; gap: 4px; min-width: 0; }
.stats span:first-child { color: var(--muted); font-size: 12.5px; }
.keys { margin: 0; padding: 14px 0 0; border-top: 1px solid var(--line); list-style: none; display: grid; gap: 6px; }
.keys li { display: grid; grid-template-columns: 74px 1fr; gap: 8px; align-items: baseline; }
.keys kbd { font: 500 12px/1 var(--font-mono); padding: 4px 6px; border-radius: 3px; background: var(--chip); border: 1px solid var(--line); text-align: center; }
.note { margin: 0; color: var(--muted); font-size: 12.5px; }
@media (max-width: 820px) {
  html, body { height: auto; }
  .app { grid-template-columns: 1fr; height: auto; }
  .view { height: 62vh; min-height: 340px; }
  .panel { border-left: 0; border-top: 1px solid var(--line); overflow: visible; }
}
</style>
<div class="app">
  <div class="view" id="view">
    <div class="hud" aria-live="polite"><span id="hud-phase">飞抵悬停</span><span class="key" id="hud-key">—</span><span id="hud-speed">0.0 格/秒</span></div>
    <div class="toast" id="toast" hidden></div>
  </div>
  <aside class="panel">
    <header>
      <p class="eyebrow">RP-1 · 绳降挂架</p>
      <h1>直升机绳降</h1>
      <div class="hazard" aria-hidden="true"></div>
      <p class="lede">用模组自己的挂架模型和贴图：直升机悬停，舱门横梁下的挂架放绳，人出舱掉进绳里抓住，快速滑下、中途刹停、落地松手。速度、绳长和跟随都按游戏里的规则算。</p>
    </header>
    <div class="row">
      <button class="primary" id="play" type="button">暂停</button>
      <button id="restart" type="button">从头放</button>
      <span class="row" role="group" aria-label="播放速度">
        <button type="button" data-speed="0.5">0.5×</button><button type="button" data-speed="1" aria-pressed="true">1×</button><button type="button" data-speed="2">2×</button>
      </span>
    </div>
    <div>
      <div class="lab"><b>悬停高度</b><span><span class="num" id="v-height">22</span> <span class="unit">格（舱底离地）</span></span></div>
      <input type="range" id="height" min="12" max="60" step="1" value="22" aria-label="悬停高度">
      <p class="rule">绳最长 48 格。挂架比舱底高一格，悬停超过 47 格时绳够不到地：人挂在绳尾，直升机往下降到人落地。下一轮生效。</p>
    </div>
    <label class="check"><input type="checkbox" id="drift" checked> 人在绳上时直升机晃动、转向（人跟着绳走、视角跟着转）</label>
    <div class="row views" role="group" aria-label="视角">
      <button type="button" data-view="auto" aria-pressed="true">自动机位</button>
      <button type="button" data-view="wide">全景</button>
      <button type="button" data-view="door">舱门</button>
      <button type="button" data-view="man">跟着人</button>
      <button type="button" data-view="below">地面仰视</button>
    </div>
    <ol class="steps" id="steps">
      <li data-p="arrive"><span>飞抵悬停<small>直升机是你用方块搭的 VS 船，这里用方块示意</small></span></li>
      <li data-p="deploy"><span>放绳<small>右键挂架或给红石信号；绳从底面竖直垂到地面或甲板</small></span></li>
      <li data-p="exit"><span>出舱抓绳<small>走出舱门掉进绳里就抓住（离绳 0.45 格内）</small></span></li>
      <li data-p="slide"><span>快速下滑<small>松开按键：每秒 7 格</small></span></li>
      <li data-p="brake"><span>潜行刹停<small>按住潜行，停在绳上</small></span></li>
      <li data-p="slide2"><span>继续下滑<small>松开潜行接着滑</small></span></li>
      <li data-p="hang"><span>挂在绳尾<small>只在绳够不到地时：直升机下降到人落地</small></span></li>
      <li data-p="land"><span>落地松手<small>脚着地自动松手，不掉血</small></span></li>
      <li data-p="leave"><span>收绳离场<small>再右键挂架收绳</small></span></li>
    </ol>
    <div class="stats">
      <div><span>绳长</span><span><span class="num" id="s-rope">0.0</span> <span class="unit">格</span></span></div>
      <div><span>人离地</span><span><span class="num" id="s-alt">0.0</span> <span class="unit">格</span></span></div>
      <div><span>下降速度</span><span><span class="num" id="s-speed">0.0</span> <span class="unit">格/秒</span></span></div>
      <div><span>离绳</span><span><span class="num" id="s-off">—</span> <span class="unit">格</span></span></div>
    </div>
    <ul class="keys">
      <li><kbd>松开按键</kbd><span>快速下滑，每秒 7 格</span></li>
      <li><kbd>潜行</kbd><span>刹停</span></li>
      <li><kbd>前进 / 跳</kbd><span>往上爬</span></li>
      <li><kbd>后退</kbd><span>松手</span></li>
    </ul>
    <p class="note">这是网页里的示意动画，不是游戏截图。直升机、人和地面是示意方块；挂架、横梁和钢索用的是模组里的模型和贴图。游戏里放绳是瞬间垂下，绞盘不会转。</p>
  </aside>
</div>
__LIB__
<script>
(function () {
const MODELS = __MODELJSON__, TEX = __TEXJSON__;
const view = document.getElementById('view');
const reduce = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
const renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true, preserveDrawingBuffer: true });
renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
renderer.shadowMap.enabled = true; renderer.shadowMap.type = THREE.PCFSoftShadowMap;
view.prepend(renderer.domElement);
const scene = new THREE.Scene();
const cam = new THREE.PerspectiveCamera(40, 1, 0.1, 500);
const orbit = new THREE.OrbitControls(cam, renderer.domElement);
orbit.enableDamping = true; orbit.dampingFactor = 0.12; orbit.maxPolarAngle = Math.PI * 0.495; orbit.minDistance = 2; orbit.maxDistance = 120;
scene.add(new THREE.HemisphereLight(0xeef3f8, 0x4f5640, 0.72));
const sun = new THREE.DirectionalLight(0xfff2dc, 0.85); sun.position.set(-18, 60, 14); sun.castShadow = true;
sun.shadow.mapSize.set(2048, 2048); sun.shadow.bias = -0.0005;
Object.assign(sun.shadow.camera, { left: -40, right: 40, top: 40, bottom: -40, near: 1, far: 160 });
scene.add(sun); scene.add(sun.target);

// ---- the mod's block models (Minecraft model JSON -> meshes, cutout, nearest filtering; face rotation honoured) ----
const loader = new THREE.TextureLoader(); const T = {};
for (const k in TEX) { const t = loader.load(TEX[k]); t.magFilter = THREE.NearestFilter; t.minFilter = THREE.NearestFilter; T[k] = t; }
const MAT = {};
function mat(k) { return MAT[k] || (MAT[k] = new THREE.MeshLambertMaterial({ map: T[k], alphaTest: 0.5 })); }
const FACES = { up: { axis: 1, at: 'to', uv: p => [p[0], p[2]] }, down: { axis: 1, at: 'from', uv: p => [p[0], 16 - p[2]] },
  north: { axis: 2, at: 'from', uv: p => [16 - p[0], 16 - p[1]] }, south: { axis: 2, at: 'to', uv: p => [p[0], 16 - p[1]] },
  west: { axis: 0, at: 'from', uv: p => [p[2], 16 - p[1]] }, east: { axis: 0, at: 'to', uv: p => [16 - p[2], 16 - p[1]] } };
const NORMAL = { up: [0, 1, 0], down: [0, -1, 0], north: [0, 0, -1], south: [0, 0, 1], west: [-1, 0, 0], east: [1, 0, 0] };
const BUILT = {};
function buildModel(name) {
  if (BUILT[name]) return BUILT[name].clone();
  const json = MODELS[name], g = new THREE.Group();
  for (const el of json.elements) for (const dir in el.faces) {
    const f = el.faces[dir], F = FACES[dir], tn = json.textures[f.texture.slice(1)];
    const ax = F.axis, o = [0, 1, 2].filter(a => a !== ax), fixed = el[F.at][ax], pts = [];
    for (const a of [el.from[o[0]], el.to[o[0]]]) for (const b of [el.from[o[1]], el.to[o[1]]]) {
      const p = [0, 0, 0]; p[ax] = fixed; p[o[0]] = a; p[o[1]] = b; pts.push(p); }
    const au = pts.map(F.uv), us = au.map(x => x[0]), vs = au.map(x => x[1]);
    const u0 = Math.min(...us), u1 = Math.max(...us), v0 = Math.min(...vs), v1 = Math.max(...vs);
    const fuv = f.uv || [u0, v0, u1, v1], rot = (f.rotation || 0) / 90;
    const n = NORMAL[dir]; let order = [0, 1, 3, 0, 3, 2];
    const sub = (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
    const cr = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
    const nn = cr(sub(pts[1], pts[0]), sub(pts[3], pts[0]));
    if (nn[0] * n[0] + nn[1] * n[1] + nn[2] * n[2] < 0) order = [0, 3, 1, 0, 2, 3];
    const pos = [], uv = [];
    for (const i of order) { const p = pts[i]; pos.push(p[0] / 16 - .5, p[1] / 16 - .5, p[2] / 16 - .5);
      let fu = (au[i][0] - u0) / ((u1 - u0) || 1), fv = (au[i][1] - v0) / ((v1 - v0) || 1);
      for (let r = 0; r < rot; r++) { const t = fu; fu = fv; fv = 1 - t; }
      uv.push((fuv[0] + fu * (fuv[2] - fuv[0])) / 16, 1 - (fuv[1] + fv * (fuv[3] - fuv[1])) / 16); }
    const geo = new THREE.BufferGeometry();
    geo.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3));
    geo.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2)); geo.computeVertexNormals();
    const m = new THREE.Mesh(geo, mat(tn)); m.castShadow = m.receiveShadow = true; g.add(m); }
  BUILT[name] = g; return g.clone();
}
function put(parent, name, x, y, z, rx) {
  const m = buildModel(name), p = new THREE.Group(); p.add(m);
  if (rx) m.rotation.x = -rx * Math.PI / 180;
  p.position.set(x + .5, y + .5, z + .5); parent.add(p); return p;
}
function canvasTex(w, h, draw, rx, ry) {
  const c = document.createElement('canvas'); c.width = w; c.height = h; draw(c.getContext('2d'));
  const t = new THREE.CanvasTexture(c); t.magFilter = THREE.NearestFilter; t.minFilter = THREE.NearestFilter;
  t.wrapS = t.wrapT = THREE.RepeatWrapping; if (rx) t.repeat.set(rx, ry); return t;
}

// ---- ground: grass, a dirt landing spot, a few trees ----
const grass = canvasTex(32, 32, g => { for (let i = 0; i < 32; i++) for (let j = 0; j < 32; j++) {
  const r = ((i * 7 + j * 13 + (i * j) % 5) % 10) / 10; g.fillStyle = r < .3 ? '#5f8a3c' : r < .7 ? '#6a9845' : '#77a34d'; g.fillRect(i, j, 1, 1); } }, 60, 60);
const ground = new THREE.Mesh(new THREE.PlaneGeometry(120, 120), new THREE.MeshLambertMaterial({ map: grass }));
ground.rotation.x = -Math.PI / 2; ground.receiveShadow = true; scene.add(ground);
const dirt = canvasTex(16, 16, g => { for (let i = 0; i < 16; i++) for (let j = 0; j < 16; j++) {
  const r = ((i * 5 + j * 11) % 7) / 7; g.fillStyle = r < .4 ? '#7a5a3a' : r < .8 ? '#866443' : '#6c4f33'; g.fillRect(i, j, 1, 1); } }, 7, 7);
const spot = new THREE.Mesh(new THREE.PlaneGeometry(7, 7), new THREE.MeshLambertMaterial({ map: dirt }));
spot.rotation.x = -Math.PI / 2; spot.position.set(0.5, 0.01, 4); spot.receiveShadow = true; scene.add(spot);
const leafMat = new THREE.MeshLambertMaterial({ color: 0x3f6d2c }), trunkMat = new THREE.MeshLambertMaterial({ color: 0x6b4d2e });
for (const [x, z, h] of [[-22, -14, 5], [24, -18, 6], [-26, 12, 4], [-12, -28, 6], [32, -4, 5], [-20, 26, 5]]) {
  const tr = new THREE.Mesh(new THREE.BoxGeometry(1, h, 1), trunkMat); tr.position.set(x + .5, h / 2, z + .5); tr.castShadow = true; scene.add(tr);
  const lf = new THREE.Mesh(new THREE.BoxGeometry(5, 3, 5), leafMat); lf.position.set(x + .5, h + 1, z + .5); lf.castShadow = lf.receiveShadow = true; scene.add(lf); }

// ---- the helicopter: olive blocks, door on its +z side, a lattice beam out over the door, the anchor under it ----
const olive = canvasTex(16, 16, g => { g.fillStyle = '#4e5539'; g.fillRect(0, 0, 16, 16); g.fillStyle = '#5c6444'; g.fillRect(1, 1, 14, 1); g.fillRect(1, 1, 1, 14);
  g.fillStyle = '#3f4530'; g.fillRect(1, 14, 14, 1); g.fillRect(14, 1, 1, 14); g.fillStyle = '#2b2f22'; g.fillRect(0, 0, 16, 1); g.fillRect(0, 0, 1, 16); g.fillRect(15, 0, 1, 16); g.fillRect(0, 15, 16, 1); });
const hullMat = new THREE.MeshLambertMaterial({ map: olive });
const glassMat = new THREE.MeshLambertMaterial({ color: 0x9fc4d8, transparent: true, opacity: 0.55 });
const darkMat = new THREE.MeshLambertMaterial({ color: 0x2b2e2a });
const heli = new THREE.Group(); scene.add(heli);
const unit = new THREE.BoxGeometry(1, 1, 1);
function block(x, y, z, m) { const b = new THREE.Mesh(unit, m || hullMat); b.position.set(x + .5, y + .5, z + .5); b.castShadow = b.receiveShadow = true; heli.add(b); return b; }
for (let x = -3; x <= 3; x++) for (let z = -1; z <= 1; z++) { block(x, -1, z); block(x, 2, z); }
for (let x = -3; x <= 3; x++) for (let y = 0; y <= 1; y++) for (const z of [-1, 1]) {
  if (z === 1 && (x === 0 || x === 1)) continue;          // the door
  block(x, y, z, x === 3 && y === 1 ? glassMat : hullMat); }
for (let z = -1; z <= 1; z++) { block(-3, 0, z); block(-3, 1, z); block(3, 0, z); block(3, 1, z, glassMat); block(4, 0, z); block(4, 1, z, glassMat); }
for (let x = -2; x <= 0; x++) block(x, 3, 0);
for (let x = -9; x <= -4; x++) block(x, 1, 0);
block(-9, 2, 0); block(-9, 3, 0); block(-8, 2, 0);
const mast = new THREE.Mesh(new THREE.BoxGeometry(0.4, 0.8, 0.4), darkMat); mast.position.set(-0.5, 4.4, 0.5); heli.add(mast);
const rotor = new THREE.Group(); rotor.position.set(-0.5, 4.85, 0.5); heli.add(rotor);
for (let k = 0; k < 4; k++) { const b = new THREE.Mesh(new THREE.BoxGeometry(6.5, 0.12, 0.45), darkMat); b.position.x = 3.4;
  const arm = new THREE.Group(); arm.rotation.y = k * Math.PI / 2; arm.add(b); rotor.add(arm); b.castShadow = true; }
const tail = new THREE.Group(); tail.position.set(-8.5, 3.4, 1.1); heli.add(tail);
for (let k = 0; k < 2; k++) { const b = new THREE.Mesh(new THREE.BoxGeometry(2.2, 0.25, 0.08), darkMat); b.rotation.z = k * Math.PI / 2; tail.add(b); }
for (const z of [-1.35, 2.35]) { const sk = new THREE.Mesh(new THREE.BoxGeometry(7.5, 0.18, 0.18), darkMat); sk.position.set(0.2, -1.55, z); heli.add(sk);
  for (const x of [-1.8, 2.2]) { const st = new THREE.Mesh(new THREE.BoxGeometry(0.14, 0.6, 0.14), darkMat); st.position.set(x, -1.25, z + (z < 0 ? 0.3 : -0.3)); heli.add(st); } }
put(heli, 'telescopic_boom', 0, 2, 2, 90);
const anchorUp = put(heli, 'rappel_anchor_stowed', 0, 1, 2), anchorDown = put(heli, 'rappel_anchor', 0, 1, 2);
const ANCHOR_EYE = new THREE.Vector3(0.5, 1 - 0.05, 2.5);   // RappelMath.START_DOWN under the anchor's bottom face

// ---- the rope: the crane's square steel rope (0.09 wide), one texture tile per block ----
const ropeTex = loader.load(TEX['radaraddon:block/crane_cable']); ropeTex.magFilter = ropeTex.minFilter = THREE.NearestFilter;
ropeTex.wrapS = ropeTex.wrapT = THREE.RepeatWrapping;
const rope = new THREE.Mesh(new THREE.BoxGeometry(0.09, 1, 0.09), new THREE.MeshLambertMaterial({ map: ropeTex }));
rope.castShadow = true; scene.add(rope);

// ---- the player: a blocky figure in olive, helmet, gloves; arms up on the rope ----
const man = new THREE.Group(); scene.add(man);
const uni = new THREE.MeshLambertMaterial({ color: 0x5d6447 }), skin = new THREE.MeshLambertMaterial({ color: 0xc89f7c }),
  helmet = new THREE.MeshLambertMaterial({ color: 0x3c4230 }), boot = new THREE.MeshLambertMaterial({ color: 0x262820 });
function part(w, h, d, m, x, y, z, parent) { const p = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), m); p.position.set(x, y, z); p.castShadow = true; (parent || man).add(p); return p; }
part(0.5, 0.72, 0.28, uni, 0, 1.08, 0); part(0.42, 0.42, 0.42, skin, 0, 1.66, 0); part(0.48, 0.18, 0.48, helmet, 0, 1.9, 0);
const legL = new THREE.Group(), legR = new THREE.Group(); legL.position.set(-0.12, 0.72, 0); legR.position.set(0.12, 0.72, 0); man.add(legL); man.add(legR);
part(0.24, 0.6, 0.26, uni, 0, -0.3, 0, legL); part(0.24, 0.6, 0.26, uni, 0, -0.3, 0, legR); part(0.25, 0.14, 0.32, boot, 0, -0.65, 0.03, legL); part(0.25, 0.14, 0.32, boot, 0, -0.65, 0.03, legR);
const armL = new THREE.Group(), armR = new THREE.Group(); armL.position.set(-0.36, 1.4, 0); armR.position.set(0.36, 1.4, 0); man.add(armL); man.add(armR);
part(0.2, 0.62, 0.22, uni, 0, -0.28, 0, armL); part(0.2, 0.62, 0.22, uni, 0, -0.28, 0, armR);

// ---- the game's rules (RappelMath, CraneRopeClimbMath) ----
const R = { MAX: 48, MIN: 1, SPEED: 0.35, LADDER: 0.15, HANG: 1.6, GRAB: 0.45, HOLD: 0.3, CLIMB: 0.2 };
const ropeLength = hit => { const l = Math.min(Math.max(hit, 0), R.MAX); return l < R.MIN ? 0 : l; };
const extraDrop = (sneak, climb, onGround, feet, bottom) => (sneak || climb || onGround) ? 0 : Math.max(0, Math.min(R.SPEED - R.LADDER, feet - (bottom - R.HANG) - R.LADDER));
const hangLift = (feet, bottom) => Math.max(0, bottom - R.HANG - feet);
// keep the distance from the rope's TOP; the offset turns with the helicopter (three.js turn about +y by dTurn)
function followTop(a0, b0, a1, b1, p, dTurn) {
  const d0 = b0.clone().sub(a0), l0 = d0.length(), s0 = l0 < 1e-9 ? 0 : Math.max(0, Math.min(l0, p.clone().sub(a0).dot(d0) / l0));
  const q0 = l0 < 1e-9 ? a0.clone() : a0.clone().addScaledVector(d0, s0 / l0);
  const d1 = b1.clone().sub(a1), l1 = d1.length(), q1 = l1 < 1e-9 ? a1.clone() : a1.clone().addScaledVector(d1, Math.min(s0, l1) / l1);
  const ox = p.x - q0.x, oz = p.z - q0.z, c = Math.cos(dTurn), s = Math.sin(dTurn);
  return new THREE.Vector3(q1.x + ox * c + oz * s - p.x, q1.y - q0.y, q1.z - ox * s + oz * c - p.z);
}

// ---- the scripted run (20 ticks a second, as the game) ----
const els = id => document.getElementById(id);
const hud = { phase: els('hud-phase'), key: els('hud-key'), speed: els('hud-speed') }, toast = els('toast');
const NAMES = { arrive: '飞抵悬停', deploy: '放绳', exit: '出舱抓绳', slide: '快速下滑', brake: '潜行刹停', slide2: '继续下滑', hang: '挂在绳尾', land: '落地松手', leave: '收绳离场' };
let height = 22, drift = true, speed = 1, playing = true, S;
let toastTimer = 0;
function say(text) { toast.textContent = text; toast.hidden = false; toastTimer = 70; }
function reset() {
  S = { t: 0, phase: 'arrive', pt: 0, hx: -46, hy: height + 1.6, hz: 0, turn: 0, base: { x: 0, turn: 0 }, deployed: false,
    top: null, bottom: null, len: 0, mode: 'cabin', local: new THREE.Vector3(0.5, 0, 1.3), p: new THREE.Vector3(), vy: 0, vz: 0,
    key: '—', vdown: 0, grip: null, walk: 0, holdTurn: 0, face: 0 };
  anchorUp.visible = true; anchorDown.visible = false; toast.hidden = true;
}
function go(phase) { S.phase = phase; S.pt = 0; }
function heliWorld(v) { return v.clone().applyAxisAngle(new THREE.Vector3(0, 1, 0), S.turn).add(new THREE.Vector3(S.hx, S.hy, S.hz)); }
function ropeNow() {
  if (!S.deployed) { S.top = S.bottom = null; S.len = 0; return; }
  const top = heliWorld(ANCHOR_EYE), len = ropeLength(top.y);       // flat ground at y 0: the ray hits it top.y down
  S.top = len > 0 ? top : null; S.len = len; S.bottom = len > 0 ? top.clone().add(new THREE.Vector3(0, -len, 0)) : null;
}
function onRopeTick(keys) {
  // carried with the rope (the anchor's tick): distance from the top kept, turned with the helicopter
  const d = followTop(S.grip.top, S.grip.bottom, S.top, S.bottom, S.p, S.turn - S.grip.turn);
  S.p.add(d); S.face += S.turn - S.grip.turn;
  S.grip = { top: S.top.clone(), bottom: S.bottom.clone(), turn: S.turn };
  // vanilla ladder physics, then the fast slide; the ground; hanging at the end
  const y0 = S.p.y, sneak = keys === 'sneak', climb = keys === 'climb';
  if (climb) S.p.y += R.CLIMB; else if (!sneak) S.p.y -= R.LADDER;
  if (S.p.y <= 0) S.p.y = 0;
  S.p.y -= extraDrop(sneak, climb, S.p.y <= 1e-9, S.p.y, S.bottom.y);
  if (S.p.y < 0) S.p.y = 0;
  S.p.y += hangLift(S.p.y, S.bottom.y);
  // held within HOLD of the rope (horizontally)
  const ox = S.p.x - S.top.x, oz = S.p.z - S.top.z, h = Math.hypot(ox, oz);
  if (h > R.HOLD) { S.p.x = S.top.x + ox / h * R.HOLD; S.p.z = S.top.z + oz / h * R.HOLD; }
  S.vdown = (y0 - S.p.y) * 20;
  return S.p.y <= 1e-9;
}
function tick() {
  S.t++; S.pt++;
  // the helicopter
  if (S.phase === 'arrive') { const k = Math.min(1, S.pt / 90), e = k * k * (3 - 2 * k); S.hx = -46 + 46 * e; S.hy = height + 1.6 + (1 - e) * 4; S.turn = 0; }
  const swaying = drift && ['exit', 'slide', 'brake', 'slide2', 'hang'].includes(S.phase);
  if (swaying) { S.sw = (S.sw || 0) + 1; S.hx = 2.2 * Math.sin(S.sw * 0.035); S.turn = 0.32 * Math.sin(S.sw * 0.022); S.hz = 0.8 * Math.sin(S.sw * 0.05); }
  else if (S.phase !== 'arrive' && S.phase !== 'leave') { S.hx *= 0.97; S.turn *= 0.97; S.hz *= 0.97; }
  if (S.phase === 'hang') S.hy = Math.max(S.hy - 0.08, 1.5);
  if (S.phase === 'leave' && S.pt > 30) { const k = Math.min(1, (S.pt - 30) / 110); S.hx = S.leaveX + 60 * k * k; S.hy = S.leaveY + 10 * k; S.turn = S.leaveTurn; }
  ropeNow();
  // the player
  let keys = '—';
  switch (S.phase) {
    case 'arrive': if (S.pt >= 100) go('deploy'); break;
    case 'deploy':
      if (S.pt === 12) { S.deployed = true; anchorUp.visible = false; anchorDown.visible = true; ropeNow();
        say(S.len >= R.MAX ? '放绳：48 格到头，够不到地面' : '放绳：竖直垂到地面，' + S.len.toFixed(1) + ' 格'); }
      if (S.pt >= 40) go('exit'); break;
    case 'exit':
      if (S.mode === 'cabin') { keys = 'forward'; S.local.z += 0.1; if (S.local.z >= 1.95) { S.mode = 'air'; S.p = heliWorld(S.local); S.vy = 0;
          const fwd = new THREE.Vector3(0, 0, 1).applyAxisAngle(new THREE.Vector3(0, 1, 0), S.turn); S.vx = fwd.x * 0.1; S.vz = fwd.z * 0.1; } }
      else if (S.mode === 'air') { keys = 'forward'; S.vy = (S.vy - 0.08) * 0.98; S.p.x += S.vx; S.p.z += S.vz; S.p.y += S.vy;
        const h = Math.hypot(S.p.x - S.top.x, S.p.z - S.top.z);
        if (h <= R.GRAB && S.p.y >= S.bottom.y - 0.2) { S.mode = 'rope'; S.grip = { top: S.top.clone(), bottom: S.bottom.clone(), turn: S.turn }; S.face = S.turn; say('掉进绳里：抓住了'); go('slide'); } }
      break;
    case 'slide': keys = 'none'; onRopeTick('none');
      if (S.p.y <= S.top.y - Math.min(S.len, S.top.y) * 0.5) { go('brake'); say('按住潜行：停在绳上'); } break;
    case 'brake': keys = 'sneak'; onRopeTick('sneak'); if (S.pt >= 34) go('slide2'); break;
    case 'slide2': keys = 'none';
      if (onRopeTick('none')) { S.mode = 'ground'; go('land'); say('脚着地：自动松手，不掉血'); }
      else if (S.p.y <= S.bottom.y - R.HANG + 1e-6) { S.hangT = (S.hangT || 0) + 1; if (S.hangT > 24) { go('hang'); say('绳不够长：挂在绳尾，直升机往下降'); } }
      break;
    case 'hang': keys = 'none'; if (onRopeTick('none')) { S.mode = 'ground'; go('land'); say('脚着地：自动松手，不掉血'); } break;
    case 'land': keys = 'back'; S.vdown = 0; S.p.z += 0.11; S.walk += 0.11; if (S.pt >= 34) { go('leave'); S.leaveX = S.hx; S.leaveY = S.hy; S.leaveTurn = S.turn; } break;
    case 'leave':
      if (S.pt === 14) { S.deployed = false; anchorUp.visible = true; anchorDown.visible = false; ropeNow(); say('再右键挂架：收绳'); }
      if (S.pt >= 170) reset(); break;
  }
  S.key = keys;
}

// ---- drawing ----
const KEYS = { '—': '—', forward: '前进', none: '松开按键', sneak: '潜行', back: '走开', climb: '前进 / 跳' };
const steps = [...document.querySelectorAll('#steps li')];
function draw(alpha) {
  heli.position.set(S.hx, S.hy, S.hz); heli.rotation.y = S.turn;
  rotor.rotation.y += reduce ? 0.02 : 0.55; tail.rotation.z += reduce ? 0.03 : 0.8;
  if (S.top) { rope.visible = true; rope.scale.set(1, S.len, 1); rope.position.set(S.top.x, S.top.y - S.len / 2, S.top.z); ropeTex.repeat.set(1, S.len); rope.rotation.y = S.turn; }
  else rope.visible = false;
  // the figure
  let pos, face = S.turn, onRope = S.mode === 'rope';
  if (S.mode === 'cabin') pos = heliWorld(S.local); else pos = S.p.clone();
  man.position.copy(pos);
  if (onRope && S.top) { const dx = S.top.x - pos.x, dz = S.top.z - pos.z; face = Math.atan2(dx, dz); }
  else if (S.mode === 'ground' || S.mode === 'air' || S.mode === 'cabin') face = S.turn;
  man.rotation.y = face;
  const up = onRope ? -2.6 : 0, swing = (S.mode === 'cabin' && S.phase === 'exit') || S.mode === 'ground' ? Math.sin(S.t * 0.6) * 0.6 : 0;
  armL.rotation.x = up + swing; armR.rotation.x = up - swing; legL.rotation.x = onRope ? 0.25 : -swing; legR.rotation.x = onRope ? -0.15 : swing;
  // readouts
  hud.phase.textContent = NAMES[S.phase]; hud.key.textContent = KEYS[S.key] || '—';
  const v = onRope ? S.vdown : 0; hud.speed.textContent = v.toFixed(1) + ' 格/秒';
  els('s-rope').textContent = S.len.toFixed(1); els('s-alt').textContent = Math.max(0, pos.y).toFixed(1); els('s-speed').textContent = v.toFixed(1);
  els('s-off').textContent = onRope && S.top ? Math.hypot(pos.x - S.top.x, pos.z - S.top.z).toFixed(2) : '—';
  for (const li of steps) li.dataset.on = li.dataset.p === S.phase ? '1' : '0';
}

// ---- camera ----
let camMode = 'auto';
const camGoal = new THREE.Vector3(), lookGoal = new THREE.Vector3();
function shot(mode) {
  const H = S.hy, door = heliWorld(new THREE.Vector3(0.5, 1, 2.5)), man = S.mode === 'cabin' ? heliWorld(S.local) : S.p;
  if (mode === 'auto') mode = { arrive: 'wide', deploy: 'door', exit: 'door', slide: 'man', brake: 'man', slide2: 'man', hang: 'wide', land: 'below', leave: 'wide' }[S.phase];
  if (mode === 'wide') { const cx = S.phase === 'leave' ? S.hx * 0.45 : S.hx, dist = Math.max(30, H * 1.45 + 8);
    camGoal.set(cx + dist * 0.42, H * 0.5 + 3, S.hz + dist); lookGoal.set(cx, H * 0.48, S.hz + 1); }
  else if (mode === 'door') { camGoal.copy(door).add(new THREE.Vector3(7.5, 2.2, 10)); lookGoal.copy(door).add(new THREE.Vector3(-0.5, -1.2, 0)); }
  else if (mode === 'man') { camGoal.copy(man).add(new THREE.Vector3(5.5, 2.4, 8.5)); lookGoal.copy(man).add(new THREE.Vector3(0, 1.3, 0)); }
  else { const tgt = man.y > 4 ? man : man; camGoal.set(tgt.x + 4, 1.4, tgt.z + 8.5); lookGoal.set(tgt.x, Math.min(tgt.y + 1.4, 8), tgt.z); }
}
orbit.addEventListener('start', () => { camMode = 'free'; setPressed('[data-view]', null); });
function setPressed(sel, el) { document.querySelectorAll(sel).forEach(b => b.setAttribute('aria-pressed', b === el ? 'true' : 'false')); }
document.querySelectorAll('[data-view]').forEach(b => b.addEventListener('click', () => { camMode = b.dataset.view; setPressed('[data-view]', b); snapCam = true; }));
document.querySelectorAll('[data-speed]').forEach(b => b.addEventListener('click', () => { speed = +b.dataset.speed; setPressed('[data-speed]', b); }));
const playBtn = els('play');
playBtn.addEventListener('click', () => { playing = !playing; playBtn.textContent = playing ? '暂停' : '播放'; });
els('restart').addEventListener('click', () => { height = +els('height').value; reset(); snapCam = true; playing = true; playBtn.textContent = '暂停'; });
els('height').addEventListener('input', e => { els('v-height').textContent = e.target.value; });
els('height').addEventListener('change', e => { if (S.phase === 'arrive' || S.phase === 'leave') { height = +e.target.value; } else height = +e.target.value; });
els('drift').addEventListener('change', e => { drift = e.target.checked; });

function size() { const w = view.clientWidth, h = view.clientHeight; renderer.setSize(w, h, false); renderer.domElement.style.width = w + 'px';
  renderer.domElement.style.height = h + 'px'; cam.aspect = w / h; cam.updateProjectionMatrix(); }
size(); addEventListener('resize', size);
reset(); for (let i = 0; i < 70; i++) tick();         // open on the helicopter coming in
let snapCam = true;
shot('wide'); cam.position.copy(camGoal); orbit.target.copy(lookGoal);
let acc = 0, last = performance.now();
function frame(now) {
  const dt = Math.min(0.1, (now - last) / 1000); last = now;
  if (playing) { acc += dt * 20 * speed; while (acc >= 1) { acc -= 1; tick(); } }
  if (toastTimer > 0 && playing) { toastTimer -= dt * 20 * speed; if (toastTimer <= 0) toast.hidden = true; }
  draw();
  if (camMode !== 'free') { shot(camMode); const k = snapCam ? 1 : 1 - Math.pow(0.02, dt);
    cam.position.lerp(camGoal, k); orbit.target.lerp(lookGoal, k); snapCam = false; }
  orbit.update(); renderer.render(scene, cam);
  requestAnimationFrame(frame);
}
requestAnimationFrame(frame);
})();
</script>'''


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--three", help="directory with three.min.js + OrbitControls.js: inline them and write a full document")
    a = ap.parse_args()
    models = {n: json.loads((RES / f"models/block/{n}.json").read_text(encoding="utf-8")) for n in MODELS}
    tex = {}
    for m in models.values():
        for ref in m["textures"].values():
            tex.setdefault(ref, tex_uri(ref))
    lib = CDN
    if a.three:
        d = Path(a.three)
        lib = "<script>" + (d / "three.min.js").read_text(encoding="utf-8") + "</script>\n<script>" + \
              (d / "OrbitControls.js").read_text(encoding="utf-8") + "</script>"
    html = PAGE.replace("__LIB__", lib).replace("__MODELJSON__", json.dumps(models)).replace("__TEXJSON__", json.dumps(tex))
    if a.three:
        html = ('<!doctype html><html lang="zh"><head><meta charset="utf-8"><meta name="viewport" '
                'content="width=device-width, initial-scale=1, viewport-fit=cover"><style>body{margin:0}</style></head><body>'
                + html + "</body></html>")
    Path(a.out).write_text(html, encoding="utf-8")
    print("written", a.out, len(html) // 1024, "KiB")


if __name__ == "__main__":
    main()
