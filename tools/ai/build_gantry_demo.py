"""Gantry crane 3D demo (PL-015; user 11-06 "你在旁边的3D演示里面给我演示龙门吊"): an interactive page built from the mod's
own block models and textures - two heavy rails on a quay, the gantry base at the end of one, a travel bogie under each
leg, a lattice portal, the trolley hung under the girder with its boom head and hook. Three sliders drive the three
joints with the game's rules: travel (the base's back shaft, at most 2 blocks/s, stops before the end of the rail line:
rails ahead of the base minus the foot), trolley (left shaft, 4 blocks/s, not into the legs), hoist (right shaft,
2 blocks/s, the hook stops at the ground); the half shafts turn in the base's ports while their joint moves; "disassemble"
puts everything back at once (the user's choice). Not game logic, not a game screenshot.
Run: python tools/ai/build_gantry_demo.py --out <file.html>            (artifact page: three.js from the CDN)
     python tools/ai/build_gantry_demo.py --out <file.html> --three <dir>  (stand-alone page, libraries inlined, for
                                                                           headless screenshots)
"""
from pathlib import Path
import argparse
import base64
import io
import json

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"
MODELS = ("crane_trolley", "crane_gantry_base", "crane_rail", "crane_gantry_bogie", "telescopic_boom",
          "crane_boom_head", "crane_hook")
CDN = ('<script src="https://cdnjs.cloudflare.com/ajax/libs/three.js/r128/three.min.js"></script>\n'
       '<script src="https://cdn.jsdelivr.net/npm/three@0.128.0/examples/js/controls/OrbitControls.js"></script>')

PAGE = r'''<title>龙门吊演示</title>
<meta name="claude:viewport-fit-sides" content="cover">
<link rel="preconnect" href="https://fonts.googleapis.com">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Barlow+Condensed:wght@500;600;700&family=IBM+Plex+Mono:wght@400;500&family=Noto+Sans+SC:wght@400;500;700&display=swap">
<style>
/* Layout: the quay fills the view edge to edge; a control rail on the right (under the view on phones). */
:root {
  --bg: #e8ebee; --panel: #f5f6f7; --fg: #1c1e21; --muted: #59606a; --line: #d2d7dd; --chip: #e2e6ea;
  --accent: #9a6d05; --accent-fill: #d8a72a; --accent-ink: #1c1e21; --moving: #9a6d05; --limit: #b0442a;
  --sky-top: #9cbcd9; --sky-bottom: #e2eaf0; --label-bg: rgba(28, 30, 33, .82); --label-fg: #f5f6f7;
  --font-display: "Barlow Condensed", "Noto Sans SC", system-ui, sans-serif;
  --font-body: "Noto Sans SC", system-ui, sans-serif;
  --font-mono: "IBM Plex Mono", ui-monospace, monospace;
}
@media (prefers-color-scheme: dark) { :root:not([data-theme="light"]) {
  --bg: #111316; --panel: #191c20; --fg: #e5e7ea; --muted: #99a1ab; --line: #2a2f35; --chip: #23282e;
  --accent: #e6b84a; --accent-fill: #d8a72a; --accent-ink: #111316; --moving: #e6b84a; --limit: #ec8466;
  --sky-top: #1d2833; --sky-bottom: #4a5866; --label-bg: rgba(245, 246, 247, .9); --label-fg: #111316; color-scheme: dark } }
:root[data-theme="dark"] {
  --bg: #111316; --panel: #191c20; --fg: #e5e7ea; --muted: #99a1ab; --line: #2a2f35; --chip: #23282e;
  --accent: #e6b84a; --accent-fill: #d8a72a; --accent-ink: #111316; --moving: #e6b84a; --limit: #ec8466;
  --sky-top: #1d2833; --sky-bottom: #4a5866; --label-bg: rgba(245, 246, 247, .9); --label-fg: #111316; color-scheme: dark }
html, body { height: 100%; }
body { background: var(--bg); color: var(--fg); font-family: var(--font-body); font-size: 14px; line-height: 1.55; }
.app { display: grid; grid-template-columns: minmax(0, 1fr) 344px; height: 100%; }
.view { position: relative; min-width: 0; min-height: 0; overflow: hidden;
  background: linear-gradient(var(--sky-top), var(--sky-bottom)); }
.view canvas { display: block; width: 100%; height: 100%; touch-action: none; }
.tag { position: absolute; left: 0; top: 0; pointer-events: none; white-space: nowrap; font: 600 13px/1 var(--font-display);
  letter-spacing: .04em; padding: 4px 7px; border-radius: 3px; background: var(--label-bg); color: var(--label-fg);
  transform: translate(-50%, -130%); }
.tag[data-on="1"] { background: var(--accent-fill); color: #1c1e21; }
.toast { position: absolute; left: 50%; bottom: max(16px, env(safe-area-inset-bottom, 0px)); transform: translateX(-50%);
  background: var(--label-bg); color: var(--label-fg); padding: 8px 14px; border-radius: 4px; font-size: 13px;
  max-width: calc(100% - 32px); }
.panel { background: var(--panel); border-left: 1px solid var(--line); overflow-y: auto; padding-block: 22px 28px;
  padding-left: max(16px, env(safe-area-inset-left, 0px)); padding-right: max(16px, env(safe-area-inset-right, 0px));
  display: flex; flex-direction: column; gap: 18px; }
.eyebrow { margin: 0; font: 600 12px/1 var(--font-display); letter-spacing: .14em; text-transform: uppercase; color: var(--muted); }
h1 { margin: 6px 0 0; font: 700 34px/1 var(--font-display); letter-spacing: .02em; text-wrap: balance; }
.hazard { height: 6px; margin-top: 12px; background: repeating-linear-gradient(135deg, var(--accent-fill) 0 8px, #1c1e21 8px 16px); }
.lede { margin: 12px 0 0; color: var(--muted); }
.axes { display: flex; flex-direction: column; gap: 14px; }
.axis { display: grid; gap: 8px; padding-top: 12px; border-top: 1px solid var(--line); }
.axis-head { display: flex; align-items: baseline; gap: 8px; flex-wrap: wrap; }
.axis h2 { margin: 0; font: 600 22px/1 var(--font-display); letter-spacing: .03em; }
.src { color: var(--muted); font-size: 12.5px; }
.chip { margin-left: auto; font: 500 12px/1 var(--font-body); padding: 4px 8px; border-radius: 999px; background: var(--chip); color: var(--muted); }
.chip[data-s="move"] { background: var(--accent-fill); color: #1c1e21; }
.chip[data-s="limit"] { color: var(--limit); box-shadow: inset 0 0 0 1px var(--limit); background: transparent; }
.readout { display: flex; align-items: baseline; gap: 6px; font-variant-numeric: tabular-nums; flex-wrap: wrap; }
.num { font: 500 20px/1 var(--font-mono); }
.unit { color: var(--muted); font-family: var(--font-mono); font-size: 12.5px; }
.rule { color: var(--muted); font-size: 12.5px; }
input[type=range] { width: 100%; accent-color: var(--accent-fill); margin: 0; }
.row { display: flex; gap: 8px; flex-wrap: wrap; }
button { font: 500 13.5px/1 var(--font-body); padding: 9px 12px; border-radius: 4px; border: 1px solid var(--line);
  background: var(--chip); color: var(--fg); cursor: pointer; }
button:hover { border-color: var(--muted); }
button:focus-visible, input:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }
button.primary { background: var(--accent-fill); border-color: var(--accent-fill); color: #1c1e21; font-weight: 700; }
.views button { flex: 1 1 auto; }
.check { display: flex; align-items: center; gap: 8px; color: var(--muted); font-size: 13px; }
.blocks { margin: 0; padding: 0; list-style: none; display: grid; gap: 6px; border-top: 1px solid var(--line); padding-top: 14px; }
.blocks li { display: flex; gap: 8px; align-items: baseline; }
.blocks b { font-weight: 500; }
.new { font: 600 11px/1 var(--font-display); letter-spacing: .08em; padding: 3px 5px; border-radius: 2px;
  background: var(--accent-fill); color: #1c1e21; }
.note { margin: 0; color: var(--muted); font-size: 12.5px; }
@media (max-width: 820px) {
  html, body { height: auto; }
  .app { grid-template-columns: 1fr; height: auto; }
  .view { height: 58vh; min-height: 320px; }
  .panel { border-left: 0; border-top: 1px solid var(--line); overflow: visible; }
}
@media (prefers-reduced-motion: reduce) { .toast { transition: none; } }
</style>
<div class="app">
  <div class="view" id="view">
    <div class="tag" id="tag-travel">后面轴 · 大车</div>
    <div class="tag" id="tag-trolley">左面轴 · 小车</div>
    <div class="tag" id="tag-hoist">右面轴 · 起升</div>
    <div class="toast" id="toast" hidden></div>
  </div>
  <aside class="panel">
    <header>
      <p class="eyebrow">PL-015 · 扁平吊机 · 龙门吊</p>
      <h1>龙门吊演示</h1>
      <div class="hazard" aria-hidden="true"></div>
      <p class="lede">用模组自己的方块模型和贴图搭的一台：两条重轨，行走座压在一条的端头，两个行走台车托着门腿，主梁下挂小车座、吊臂头和吊钩。拖滑块开三个关节，速度和限位按游戏里的规则走。</p>
    </header>
    <div class="row">
      <button class="primary" id="auto" type="button">暂停演示</button>
      <button id="disassemble" type="button">拆开（瞬间回原位）</button>
    </div>
    <div class="axes">
      <section class="axis">
        <div class="axis-head"><h2>大车</h2><span class="src">行走座后面的轴</span><span class="chip" id="st-travel">停</span></div>
        <input type="range" id="travel" min="0" max="18" step="0.25" value="0" aria-label="大车目标位置">
        <div class="readout"><span class="num" id="v-travel">0.00</span><span class="unit">/ 18 格</span>
          <span class="rule">最快 2 格/秒；能走的距离 = 前方 19 格重轨 − 1 格脚长；吊钩碰到方块也停</span></div>
      </section>
      <section class="axis">
        <div class="axis-head"><h2>小车</h2><span class="src">左面的轴</span><span class="chip" id="st-trolley">停</span></div>
        <input type="range" id="trolley" min="-3" max="3" step="0.25" value="0" aria-label="小车目标位置">
        <div class="readout"><span class="num" id="v-trolley">+0.00</span><span class="unit">格，−3 到 +3</span>
          <span class="rule">最快 4 格/秒；走到门腿前停；吊钩碰到方块也停</span></div>
      </section>
      <section class="axis">
        <div class="axis-head"><h2>起升</h2><span class="src">右面的轴</span><span class="chip" id="st-hoist">停</span></div>
        <input type="range" id="hoist" min="0" max="6" step="0.25" value="0" aria-label="起升放绳长度">
        <div class="readout"><span class="num" id="v-hoist">0.00</span><span class="unit">格放绳</span>
          <span class="rule">最快 2 格/秒；吊钩碰到地面或方块就停</span></div>
      </section>
    </div>
    <div class="row views" role="group" aria-label="视角">
      <button type="button" data-view="all">总览</button>
      <button type="button" data-view="base">行走座和轴</button>
      <button type="button" data-view="bogie">行走台车</button>
      <button type="button" data-view="trolley">小车</button>
    </div>
    <label class="check"><input type="checkbox" id="follow" checked> 镜头跟着大车走</label>
    <ul class="blocks">
      <li><b>重轨</b><span class="src">台身 12 px，钢轨头齐方块顶</span></li>
      <li><b>行走座</b><span class="src">不动；后、左、右三面透明轴口里能看到 Create 半轴转</span></li>
      <li><b>行走台车</b><span class="new">新</span><span class="src">门腿的脚，双轮缘轮子骑在轨头上</span></li>
      <li><b>小车座</b><span class="src">6 px 圆轮，挂在主梁下</span></li>
      <li><b>门腿 / 主梁</b><span class="src">这里用伸缩钢臂示意，游戏里随便搭</span></li>
    </ul>
    <p class="note">这是网页里的示意，不是游戏截图：光照以游戏为准；游戏里台车和小车的轮子是静态方块模型，不会转。</p>
  </aside>
</div>
__LIB__
<script>
(function () {
const MODELS = __MODELJSON__, TEX = __TEXJSON__;
const view = document.getElementById('view');
const renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true, preserveDrawingBuffer: true });
renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
renderer.shadowMap.enabled = true; renderer.shadowMap.type = THREE.PCFSoftShadowMap;
view.prepend(renderer.domElement);
const scene = new THREE.Scene();
const cam = new THREE.PerspectiveCamera(38, 1, 0.1, 400);
const orbit = new THREE.OrbitControls(cam, renderer.domElement);
orbit.enableDamping = true; orbit.dampingFactor = 0.12; orbit.maxPolarAngle = Math.PI * 0.49; orbit.minDistance = 1.5; orbit.maxDistance = 70;
scene.add(new THREE.HemisphereLight(0xeef3f8, 0x51493c, 0.72));
const sun = new THREE.DirectionalLight(0xfff2dc, 0.85); sun.position.set(-14, 26, -6); sun.castShadow = true;
sun.shadow.mapSize.set(2048, 2048); sun.shadow.bias = -0.0004;
Object.assign(sun.shadow.camera, { left: -26, right: 26, top: 26, bottom: -26, near: 1, far: 90 });
sun.target.position.set(4, 0, 10); scene.add(sun); scene.add(sun.target);

// ---- the mod's block models (Minecraft model JSON -> meshes, cutout, nearest filtering) ----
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
    const fuv = f.uv || [u0, v0, u1, v1];
    const n = NORMAL[dir]; let order = [0, 1, 3, 0, 3, 2];
    const sub = (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
    const cr = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
    const nn = cr(sub(pts[1], pts[0]), sub(pts[3], pts[0]));
    if (nn[0] * n[0] + nn[1] * n[1] + nn[2] * n[2] < 0) order = [0, 3, 1, 0, 2, 3];
    const pos = [], uv = [];
    for (const i of order) { const p = pts[i]; pos.push(p[0] / 16 - .5, p[1] / 16 - .5, p[2] / 16 - .5);
      const fu = (au[i][0] - u0) / ((u1 - u0) || 1), fv = (au[i][1] - v0) / ((v1 - v0) || 1);
      uv.push((fuv[0] + fu * (fuv[2] - fuv[0])) / 16, 1 - (fuv[1] + fv * (fuv[3] - fuv[1])) / 16); }
    const geo = new THREE.BufferGeometry();
    geo.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3));
    geo.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2)); geo.computeVertexNormals();
    const m = new THREE.Mesh(geo, mat(tn)); m.castShadow = m.receiveShadow = true; g.add(m); }
  BUILT[name] = g; return g.clone();
}
// a block at (x, y, z), block-state rotations as Minecraft applies them: x first, then y (degrees, clockwise from above)
function put(parent, name, x, y, z, ry, rx, rz) {
  const m = buildModel(name), p = new THREE.Group(); p.add(m);
  if (rx) m.rotation.x = -rx * Math.PI / 180; if (rz) m.rotation.z = rz * Math.PI / 180;
  p.rotation.y = -(ry || 0) * Math.PI / 180; p.position.set(x + .5, y + .5, z + .5); parent.add(p); return p;
}
function canvasTex(w, h, draw, rx, ry) {
  const c = document.createElement('canvas'); c.width = w; c.height = h; draw(c.getContext('2d'));
  const t = new THREE.CanvasTexture(c); t.magFilter = THREE.NearestFilter; t.minFilter = THREE.NearestFilter;
  t.wrapS = t.wrapT = THREE.RepeatWrapping; if (rx) t.repeat.set(rx, ry); return t;
}

// ---- the quay: concrete slabs, rails sunk to their bed top, water off the east edge, some crates ----
const RAIL_LEN = 20, SPAN = 8;
const quay = canvasTex(64, 64, g => { g.fillStyle = '#8d8e8f'; g.fillRect(0, 0, 64, 64);
  for (let i = 0; i < 64; i++) for (let j = 0; j < 64; j++) if ((i * 31 + j * 17) % 23 === 0) { g.fillStyle = '#868789'; g.fillRect(i, j, 1, 1); }
  g.fillStyle = '#6f7072'; g.fillRect(0, 0, 64, 1); g.fillRect(0, 0, 1, 64); }, 10, 12);
const ground = new THREE.Mesh(new THREE.BoxGeometry(40, 2, 48), new THREE.MeshLambertMaterial({ map: quay }));
ground.position.set(-7.5, 0.74 - 1, 10); ground.receiveShadow = true; scene.add(ground);
const waterTex = canvasTex(32, 32, g => { g.fillStyle = '#3e6a77'; g.fillRect(0, 0, 32, 32);
  for (let i = 0; i < 40; i++) { g.fillStyle = i % 2 ? '#4a7885' : '#365f6b'; g.fillRect((i * 13) % 32, (i * 7) % 32, 3, 1); } }, 30, 30);
const water = new THREE.Mesh(new THREE.PlaneGeometry(120, 120), new THREE.MeshLambertMaterial({ map: waterTex }));
water.rotation.x = -Math.PI / 2; water.position.set(72.5, -0.6, 10); water.receiveShadow = true; scene.add(water);
const crateTex = canvasTex(16, 16, g => { g.fillStyle = '#9b7442'; g.fillRect(0, 0, 16, 16); g.fillStyle = '#7a5a31';
  for (const y of [5, 10]) g.fillRect(0, y, 16, 1); g.fillStyle = '#5d4424'; g.fillRect(0, 0, 16, 1); g.fillRect(0, 15, 16, 1);
  g.fillRect(0, 0, 1, 16); g.fillRect(15, 0, 1, 16); g.fillStyle = '#b48a52'; g.fillRect(1, 1, 14, 1); });
const crateMat = new THREE.MeshLambertMaterial({ map: crateTex });
const GROUND = 0.74, CRATES = [[3, 1, 9], [4, 1, 9], [3, 2, 9], [5, 1, 10], [3, 1, 10], [-4, 1, 6], [-4, 1, 7], [-4, 2, 6]];
const crateBoxes = [];
for (const [x, y, z] of CRATES) {   // crates stand on the quay (y - 0.25 .. y + 0.75)
  const c = new THREE.Mesh(new THREE.BoxGeometry(1, 1, 1), crateMat); c.position.set(x + .5, y + .25, z + .5);
  c.castShadow = c.receiveShadow = true; scene.add(c);
  crateBoxes.push({ x0: x, x1: x + 1, y0: y - .25, y1: y + .75, z0: z, z1: z + 1 }); }
for (let z = 0; z < RAIL_LEN; z++) { put(scene, 'crane_rail', 0, 0, z); put(scene, 'crane_rail', SPAN, 0, z); }
put(scene, 'crane_gantry_base', 0, 1, 0, 180);   // facing south (+z): the gantry and its travel are that way

// Create half shafts in the base's ports, out to the shafts that drive them: back = travel, left (east) = trolley,
// right (west) = hoist; they turn while their joint moves
const shaftTex = canvasTex(16, 4, g => { g.fillStyle = '#a19f96'; g.fillRect(0, 0, 16, 4); g.fillStyle = '#6e6c66';
  g.fillRect(0, 0, 16, 1); g.fillStyle = '#c4c2b8'; g.fillRect(0, 2, 16, 1); }, 1, 1);
const shaftMat = new THREE.MeshLambertMaterial({ map: shaftTex });
function shaft(len, axis) {
  const s = new THREE.Mesh(new THREE.BoxGeometry(len, .22, .22), shaftMat); s.castShadow = true;
  const holder = new THREE.Group(); holder.add(s);
  if (axis === 'z') holder.rotation.y = Math.PI / 2;
  scene.add(holder); return { holder, mesh: s };
}
const SH = { travel: shaft(2.0, 'z'), trolley: shaft(1.5, 'x'), hoist: shaft(1.5, 'x') };
SH.travel.holder.position.set(0.5, 1.5, -0.5);
SH.trolley.holder.position.set(1.25, 1.5, 0.5);
SH.hoist.holder.position.set(-0.25, 1.5, 0.5);
const TAG_AT = { travel: new THREE.Vector3(0.5, 1.75, -1.45), trolley: new THREE.Vector3(2.0, 1.75, 0.5), hoist: new THREE.Vector3(-1.0, 1.75, 0.5) };

// the gantry (travels along +z): bogies on the rails, lattice legs and girder, trolley group, hook group
const gantry = new THREE.Group(); scene.add(gantry);
put(gantry, 'crane_gantry_bogie', 0, 1, 1); put(gantry, 'crane_gantry_bogie', SPAN, 1, 1);
const TOP = 9;
for (let y = 2; y < TOP; y++) { put(gantry, 'telescopic_boom', 0, y, 1); put(gantry, 'telescopic_boom', SPAN, y, 1); }
for (let x = 0; x <= SPAN; x++) put(gantry, 'telescopic_boom', x, TOP, 1, 0, 0, 90);
const TX = 4;
const trolley = new THREE.Group(); gantry.add(trolley);
put(trolley, 'crane_trolley', TX, TOP - 1, 1, 90, 180);  // hung under the girder, travelling along it (x)
put(trolley, 'crane_boom_head', TX, TOP - 2, 1, 90);
const hook = new THREE.Group(); trolley.add(hook);
put(hook, 'crane_hook', TX, TOP - 3, 1, 90);
const ropeMat = new THREE.MeshLambertMaterial({ color: 0x2b2a2e });
const ropes = [-0.13, 0.13].map(dx => { const r = new THREE.Mesh(new THREE.CylinderGeometry(.03, .03, 1, 6), ropeMat);
  r.castShadow = true; r.position.x = TX + .5 + dx; r.position.z = 1.5; trolley.add(r); return r; });

// ---- the three joints: value -> target at most at the game's speed; limits as the game sets them ----
const AX = {
  travel: { v: 0, t: 0, min: 0, max: 18, speed: 2, limit: '到轨道尽头', apply: v => { gantry.position.z = v; } },
  trolley: { v: 0, t: 0, min: -3, max: 3, speed: 4, limit: '到门腿', apply: v => { trolley.position.x = v; } },
  hoist: { v: 0, t: 0, min: 0, max: 6, speed: 2, limit: '放到头', apply: v => { hook.position.y = -v; } },
};
// what the game's probe does (RIG-4 / GAN-2): a move that would put the hook into a block or the ground stops there
function hookBox(travel, tro, hoist) { const hx = TX + tro, hz = 1 + travel, hy = TOP - 3 - hoist;
  return { x0: hx + .22, x1: hx + .78, y0: hy + 1 / 16, y1: hy + 15 / 16, z0: hz + .22, z1: hz + .78 }; }
function hit(b) {
  if (b.y0 < GROUND) return '吊钩碰地';
  return crateBoxes.some(c => b.x0 < c.x1 && b.x1 > c.x0 && b.y0 < c.y1 && b.y1 > c.y0 && b.z0 < c.z1 && b.z1 > c.z0)
    ? '碰到货箱' : null; }
const fmt = (k, v) => (k === 'trolley' && v >= 0 ? '+' : '') + v.toFixed(2);
function setTarget(k, t) { const a = AX[k]; a.t = Math.min(a.max, Math.max(a.min, t)); document.getElementById(k).value = a.t; }

// auto demo: drive to a stack, lower, lift, run to the end of the rail, come back
const STEPS = [{ travel: 8 }, { trolley: -1 }, { hoist: 4.5 }, { wait: .8 }, { hoist: 1 }, { travel: 18, trolley: 3 },
  { wait: 1.2 }, { hoist: 4.5 }, { wait: .8 }, { hoist: 0 }, { travel: 0, trolley: 0 }, { wait: 1.6 }];
const reduce = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
let auto = !reduce, step = 0, waitLeft = 0;
const autoBtn = document.getElementById('auto');
function setAuto(on) { auto = on; autoBtn.textContent = on ? '暂停演示' : '自动演示'; autoBtn.classList.toggle('primary', on); }
setAuto(auto);
autoBtn.addEventListener('click', () => setAuto(!auto));
function runAuto(dt) {
  if (!auto) return;
  if (waitLeft > 0) { waitLeft -= dt; return; }
  const busy = Object.values(AX).some(a => Math.abs(a.t - a.v) > 1e-4);
  if (busy) return;
  const s = STEPS[step]; step = (step + 1) % STEPS.length;
  if (s.wait) { waitLeft = s.wait; return; }
  for (const k in s) { AX[k].blocked = null; setTarget(k, s[k]); }
}
for (const k in AX) document.getElementById(k).addEventListener('input', e => { setAuto(false); AX[k].blocked = null; setTarget(k, +e.target.value); });

const toast = document.getElementById('toast'); let toastTimer = 0;
function say(msg) { toast.textContent = msg; toast.hidden = false; clearTimeout(toastTimer); toastTimer = setTimeout(() => { toast.hidden = true; }, 2600); }
document.getElementById('disassemble').addEventListener('click', () => {
  setAuto(false); step = 0; waitLeft = 0;
  for (const k in AX) { AX[k].v = 0; AX[k].blocked = null; setTarget(k, 0); AX[k].apply(0); }
  say('已拆开：整台瞬间回到组装时的位置，方块放回原处');
});

// ---- camera ----
const VIEWS = {
  all: () => [[-11, 11, -9], [4, 3.5, 6]],
  base: () => [[-3.4, 3.4, -3.6], [0.6, 1.4, 0.4]],
  bogie: z => [[-2.4, 1.6, z + 2.5], [0.5, 1.35, z + 1.5]],
  trolley: z => [[TX + AX.trolley.v - 3.2, TOP - 1.2, z + 5.2], [TX + AX.trolley.v + .5, TOP - 2.2, z + 1.5]],
};
function setView(name) {
  const [p, t] = VIEWS[name](gantry.position.z);
  cam.position.set(p[0], p[1], p[2]); orbit.target.set(t[0], t[1], t[2]); orbit.update();
}
document.querySelectorAll('[data-view]').forEach(b => b.addEventListener('click', () => setView(b.dataset.view)));
window.setView = setView;
window.look = (p, t) => { cam.position.set(...p); orbit.target.set(...t); orbit.update(); };
window.demo = { setAuto, setTarget, AX, jump: (k, v) => { AX[k].v = v; setTarget(k, v); AX[k].apply(v); } };
setView('all');
const follow = document.getElementById('follow');

const tags = {}; for (const k in AX) tags[k] = document.getElementById('tag-' + k);
const tmp = new THREE.Vector3();
function size() { const w = view.clientWidth, h = view.clientHeight; renderer.setSize(w, h, false);
  renderer.domElement.style.width = w + 'px'; renderer.domElement.style.height = h + 'px'; cam.aspect = w / h; cam.updateProjectionMatrix(); }
size(); window.addEventListener('resize', size);
if (window.ResizeObserver) new ResizeObserver(size).observe(view);
let last = performance.now();
function frame(now) {
  const dt = Math.min(0.1, (now - last) / 1000); last = now;
  runAuto(dt);
  const zBefore = gantry.position.z;
  for (const k in AX) {
    const a = AX[k], d = a.t - a.v, stepMax = a.speed * dt;
    let mv = Math.max(-stepMax, Math.min(stepMax, d));
    if (mv !== 0) {
      const c = { travel: AX.travel.v, trolley: AX.trolley.v, hoist: AX.hoist.v }; c[k] += mv;
      const why = hit(hookBox(c.travel, c.trolley, c.hoist));
      if (why) { mv = 0; a.t = a.v; a.blocked = why; document.getElementById(k).value = a.v; } else a.blocked = null;
    }
    a.v += mv; a.apply(a.v);
    const vel = dt > 0 ? mv / dt : 0;
    SH[k].mesh.rotation.x += vel * 3.2 * dt;
    const chip = document.getElementById('st-' + k);
    const s = Math.abs(a.t - a.v) > 1e-4 ? 'move' : a.blocked ? 'limit' : (a.v >= a.max - 1e-6 ? 'limit' : 'stop');
    const text = s === 'move' ? '在走' : s === 'stop' ? '停' : a.blocked || a.limit;
    if (chip.textContent !== text) { chip.dataset.s = s; chip.textContent = text; }
    tags[k].dataset.on = s === 'move' ? '1' : '0';
    document.getElementById('v-' + k).textContent = fmt(k, a.v);
  }
  // the hoist ropes: from the boom head's sheave down to the hook's shackle
  const top = TOP - 2 + 0.02, bottom = TOP - 3 + 15 / 16 - AX.hoist.v, len = Math.max(0.02, top - bottom);
  for (const r of ropes) { r.scale.y = len; r.position.y = bottom + len / 2; }
  if (follow.checked) { const dz = gantry.position.z - zBefore; cam.position.z += dz; orbit.target.z += dz; }
  orbit.update();
  renderer.render(scene, cam);
  const w = view.clientWidth, h = view.clientHeight;
  for (const k in tags) { tmp.copy(TAG_AT[k]).project(cam);
    const on = tmp.z < 1 && Math.abs(tmp.x) < 1.05 && Math.abs(tmp.y) < 1.05;
    tags[k].style.display = on ? '' : 'none';
    if (on) tags[k].style.transform = `translate(${(tmp.x + 1) / 2 * w}px, ${(1 - tmp.y) / 2 * h}px) translate(-50%, -130%)`; }
  requestAnimationFrame(frame);
}
requestAnimationFrame(frame);
})();
</script>'''


def tex_uri(ref):
    """A texture reference as a data URI: the mod's own PNGs; Minecraft / Create ones (not in the repo) as a flat stand-in."""
    if ref.startswith("radaraddon:block/"):
        p = RES / "textures/block" / (ref.split("/", 1)[1] + ".png")
        return "data:image/png;base64," + base64.b64encode(p.read_bytes()).decode()
    from PIL import Image
    colour = {"minecraft:block/redstone_lamp": (110, 60, 40, 255), "minecraft:block/redstone_lamp_on": (250, 200, 120, 255)}
    im = Image.new("RGBA", (16, 16), colour.get(ref, (120, 120, 120, 255)))
    buf = io.BytesIO()
    im.save(buf, "PNG")
    return "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode()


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
