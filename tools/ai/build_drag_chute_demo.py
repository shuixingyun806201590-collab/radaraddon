"""PC-5 fighter drag chute demo (user 11-12 "那就正好做一下飞机用的减速伞", "主要是看战斗机的"): a block-built fighter lands
on a runway and streams its drag chute - the same numbers as the game: DM below is DragChuteMath and XS CrossShape line
for line (test_drag_chute runs both and compares them), RS the round canopy (build_parachute_demo's port of RoundShape).
Two housings, as in the reference photos (card): one ribbon canopy on a long riser from the fin root (J-10 / F-16 /
Typhoon: white, dark crown and skirt bands), or a pair of cruciform canopies on their lines straight from the tail cone,
splayed apart (Su-27 / Su-30 / J-11: orange crown, cream ribbon walls); both trail an orange pilot chute. The jet
touches down nose high, the armed housing counts the gear on the ground, the chute comes out (bag, streamer, crown
first), pulls (DM.drag per canopy) while the nose comes down; slowing, it sags and empties, is let go below taxi speed,
drifts down and lies on the runway. Colours, speed, camera. Not a game screenshot.
Run: python tools/ai/build_drag_chute_demo.py --out <file.html>            (artifact page: three.js from the CDN)
     python tools/ai/build_drag_chute_demo.py --out <file.html> --three <dir>  (stand-alone, libraries inlined)
"""
from pathlib import Path
import argparse
import base64
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_gantry_demo import CDN, RES  # noqa: E402
from build_parachute_demo import PAGE as CHUTE_PAGE, SHAPE_JS  # noqa: E402

# DragChuteMath + CrossShape, ported line for line (keep in step: test_drag_chute compares them on sample inputs)
DRAG_JS = r'''
const DM = (() => {
  const G = 10.0, DT = 0.05;
  const DESIGN_MASS = 30000.0, DESIGN_SPEED = 60.0, DESIGN_DECEL = 12.0;
  const KNEE = 60.0;
  const K = DESIGN_MASS * DESIGN_DECEL / (DESIGN_SPEED * DESIGN_SPEED);
  const FILL_FROM = 8.0, FULL_TICKS = 26.0;
  const MAX_G = 2.0;
  const V_TEAR = 90.0, V_AUTO = 15.0, V_RELEASE = 6.0, V_SAG = 12.0;
  const GROUND_TICKS = 10, SLOW_TICKS = 10;
  const ON_GROUND = 1.5;
  const clamp = (v, lo, hi) => v < lo ? lo : v > hi ? hi : v;
  function open(ticks) {
    const p = clamp((ticks - FILL_FROM) / (FULL_TICKS - FILL_FROM), 0.0, 1.0);
    return 1.0 - (1.0 - p) * (1.0 - p);
  }
  function drag(v, mass, open) {
    const speed = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    if (speed < 1.0E-6 || open <= 0.0) return [0.0, 0.0, 0.0];
    const f = Math.min(K * Math.max(speed, KNEE) * speed * open, Math.min(MAX_G * G * mass, mass * speed * 0.5 / DT));
    return [-v[0] / speed * f, -v[1] / speed * f, -v[2] / speed * f];
  }
  const tears = (speed, ticks) => ticks <= FULL_TICKS && speed > V_TEAR;
  const autoDeploy = (groundTicks, speed) => groundTicks >= GROUND_TICKS && speed >= V_AUTO && speed <= V_TEAR;
  const release = slowTicks => slowTicks >= SLOW_TICKS;
  const fill = speed => clamp(speed / V_SAG, 0.0, 1.0);
  function trail(dir, speed, ride) {
    const s = fill(speed);
    return [dir[0] * s, dir[1] * s - 0.8 * (1.0 - s) + ride, dir[2] * s];
  }
  function overFloor(d, atY, floor, reach, clearance) {
    const len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
    const u = len < 1.0E-9 ? [0.0, 0.0, 1.0] : [d[0] / len, d[1] / len, d[2] / len];
    if (Number.isNaN(floor)) return u;
    const min = clamp((floor + clearance - atY) / reach, -1.0, 0.95), h = Math.hypot(u[0], u[2]);
    if (u[1] >= min || h < 1.0E-9) return u;
    const k = Math.sqrt(1.0 - min * min) / h;
    return [u[0] * k, min, u[2] * k];
  }
  const SWAY_CONE = 0.05, SWAY_SHAKE = 0.012, PULSE = 0.025;
  const ease = (dtTicks, tau) => dtTicks <= 0.0 ? 0.0 : 1.0 - Math.exp(-dtTicks / tau);
  function sway(time, speed, seed) {
    const cone = fill(speed) * (0.4 + 0.6 * clamp(speed / DESIGN_SPEED, 0.0, 1.0)), shake = clamp(speed / 40.0, 0.0, 1.0);
    const across = SWAY_CONE * cone * Math.sin(0.157 * time + seed)
      + SWAY_SHAKE * shake * (Math.sin(0.69 * time + 1.7 * seed) + 0.6 * Math.sin(0.97 * time + 2.9 * seed));
    const up = 0.7 * SWAY_CONE * cone * Math.cos(0.168 * time + seed)
      + SWAY_SHAKE * shake * (0.9 * Math.sin(0.83 * time + 2.3 * seed) + 0.5 * Math.sin(1.21 * time + 0.4 * seed));
    return [across, up];
  }
  function pulse(time, speed, seed) {
    const k = clamp(speed / 30.0, 0.0, 1.0);
    return PULSE * k * (Math.sin(1.1 * time + seed) + 0.5 * Math.sin(1.73 * time + 2.1 * seed));
  }
  const torque = (r, f) => [r[1] * f[2] - r[2] * f[1], r[2] * f[0] - r[0] * f[2], r[0] * f[1] - r[1] * f[0]];
  return { G, DT, K, KNEE, ease, sway, pulse, FILL_FROM, FULL_TICKS, MAX_G, V_TEAR, V_AUTO, V_RELEASE, V_SAG, GROUND_TICKS, SLOW_TICKS, ON_GROUND,
    open, drag, tears, autoDeploy, release, fill, trail, overFloor, torque };
})();

const XS = (() => {
  const ARMS = 4;
  const HALF = 1.05, ARM = 2.3, LINE = 6.4;
  const DEPTH = 2.1, DOME = 0.35, FLARE = 1.2, BOW = 0.3, SPREAD = 0.55, CURL = 0.25, SKIN = 0.02;
  const RIPPLE = 0.05, FLAP = 0.08;
  const CROWN_S = HALF / (HALF + ARM);
  const SKIRT_R = HALF + FLARE * Math.sin(Math.PI * 0.8);
  const SKIRT_Y = Math.sqrt(LINE * LINE - SKIRT_R * SKIRT_R);
  const PILOT_R = 0.35, PILOT_DEPTH = 0.28, BRIDLE = 1.8;
  const LINES_PER_ARM = 4;
  const clamp = (v, lo, hi) => v < lo ? lo : v > hi ? hi : v;
  const lerp = (a, b, t) => a + (b - a) * t;
  const smooth = t => t * t * (3.0 - 2.0 * t);
  function point(arm, u, s, outer, deploy, time) {
    const th = 0.5 * Math.PI * arm, a = 2.0 * u - 1.0;
    const e = RS.fill(s, deploy), fe = Math.min(1.0, e);
    const crown = s <= CROWN_S;
    let radial, across, y;
    if (crown) {
      const l = s / CROWN_S;
      radial = HALF * l;
      across = a * HALF * l;
      y = SKIRT_Y + DEPTH + DOME * (1.0 - l * l);
    } else {
      const g = (s - CROWN_S) / (1.0 - CROWN_S), belly = Math.sin(Math.PI * g), a4 = a * a * a * a;
      radial = HALF + FLARE * Math.sin(Math.PI * 0.8 * g) + BOW * (1.0 - a * a) * belly - CURL * a4 * belly;
      radial *= 1.0 + 0.02 * Math.sin(time * 0.45 + arm * 1.3) * fe;
      radial += RIPPLE * belly * Math.sin(2.0 * Math.PI * g - time * 0.9 + arm * 1.7) * fe;
      radial += FLAP * a4 * Math.sin(time * 1.6 + arm * 2.1 + s * 4.0) * fe;
      across = a * HALF * (1.0 + SPREAD * g);
      y = SKIRT_Y + DEPTH * Math.cos(0.5 * Math.PI * g);
    }
    const q = smooth(clamp((deploy - RS.INFLATE_FROM) / RS.STREAM_TICKS, 0.0, 1.0));
    const rStream = 0.1 + 0.06 * (1.0 - s);
    const yStream = LINE * lerp(0.95, 0.98, q) + (1.0 - s) * (HALF + ARM) * 0.9 * q;
    radial = lerp(crown ? rStream * (s / CROWN_S) : rStream, radial, e);
    across = lerp(a * rStream * 0.5 * (crown ? s / CROWN_S : 1.0), across, e);
    y = lerp(yStream, y, fe);
    if (!outer) {
      if (crown) y -= SKIN; else radial -= SKIN;
    }
    const sin = Math.sin(th), cos = Math.cos(th);
    return [radial * sin + across * cos, y, radial * cos - across * sin];
  }
  const apex = (deploy, time) => point(0, 0.5, 0.0, true, deploy, time);
  const pilot = (from, time) => [from[0] + 0.15 * Math.sin(time * 0.9), from[1] + BRIDLE, from[2] + 0.12 * Math.sin(time * 1.3 + 1.0)];
  function bag(deploy) {
    if (deploy >= RS.BAG_TICKS) return null;
    const k = 1.0 - Math.pow(1.0 - clamp(deploy / RS.BAG_TICKS, 0.0, 1.0), 3.0);
    return [0.0, lerp(0.1, LINE * 0.95, k), 0.0, 0.36 * (1.0 - 0.3 * k)];
  }
  const rowS = (j, crownRows, wallRows) => j <= crownRows ? CROWN_S * j / crownRows : CROWN_S + (1.0 - CROWN_S) * (j - crownRows) / wallRows;
  return { ARMS, HALF, ARM, LINE, DEPTH, CROWN_S, SKIRT_R, SKIRT_Y, PILOT_R, PILOT_DEPTH, BRIDLE, LINES_PER_ARM, point, apex, pilot, bag, rowS };
})();
'''

STYLE = CHUTE_PAGE[CHUTE_PAGE.index("<style>"):CHUTE_PAGE.index("</style>") + len("</style>")]

PAGE = r'''<title>战斗机减速伞</title>
<meta name="claude:viewport-fit-sides" content="cover">
<link rel="preconnect" href="https://fonts.googleapis.com">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Barlow+Condensed:wght@500;600;700&family=IBM+Plex+Mono:wght@400;500&family=Noto+Sans+SC:wght@400;500;700&display=swap">
__STYLE__
<div class="app">
  <div class="view" id="view">
    <div class="hud" aria-live="polite"><span id="hud-phase">进近</span><span class="key" id="hud-key">—</span><span id="hud-speed">0 km/h</span></div>
    <div class="toast" id="toast" hidden></div>
  </div>
  <aside class="panel">
    <header>
      <p class="eyebrow">PC-5 · 战斗机减速伞</p>
      <h1>减速伞</h1>
      <div class="hazard" aria-hidden="true"></div>
      <p class="lede" id="lede"></p>
      <p class="note">伞的形状、开伞过程和拉力都和游戏里用同一套公式。</p>
    </header>
    <div class="row modes" role="group" aria-label="伞舱">
      <button type="button" data-mode="single" aria-pressed="true">单伞（歼-10 式）</button><button type="button" data-mode="twin">双十字伞（苏-27 式）</button>
    </div>
    <div class="row">
      <button class="primary" id="play" type="button">暂停</button>
      <button id="restart" type="button">再降一次</button>
      <span class="row" role="group" aria-label="播放速度">
        <button type="button" data-speed="0.5">0.5×</button><button type="button" data-speed="1" aria-pressed="true">1×</button><button type="button" data-speed="2">2×</button><button type="button" data-speed="4">4×</button>
      </span>
    </div>
    <div>
      <div class="lab"><b>伞衣颜色</b><span class="unit" id="v-color"></span></div>
      <div class="swatches" role="group" aria-label="伞衣颜色" id="swatches"></div>
      <p class="note">游戏里用染过色的空投伞重新装伞，伞衣就是这个颜色（深色伞顶和伞边、橙色伞顶不变）。</p>
    </div>
    <div class="row views" role="group" aria-label="视角">
      <button type="button" data-view="chase" aria-pressed="true">尾随</button>
      <button type="button" data-view="side">跑道边</button>
      <button type="button" data-view="behind">伞后</button>
      <button type="button" data-view="free">自由</button>
    </div>
    <div class="stats">
      <div><span>速度</span><span><span class="num" id="s-speed">0</span> <span class="unit">km/h</span></span></div>
      <div><span>减速</span><span><span class="num" id="s-decel">0.00</span> <span class="unit">g</span></span></div>
      <div><span>滑跑</span><span><span class="num" id="s-roll">0</span> <span class="unit">格</span></span></div>
      <div><span>伞</span><span class="num" id="s-chute">待命</span></div>
    </div>
    <ul class="keys" id="keys">
      <li><kbd>着陆</kbd><span>主轮着地 0.5 秒、速度 15–90 m/s：自动开伞（红石脉冲也能开）</span></li>
      <li><kbd>拉力</kbd><span>30 吨的飞机 60 m/s 时一顶伞约 1.2 g，两顶加倍；60 m/s 以下拉力降得慢，代替轮刹把飞机收住</span></li>
      <li><kbd>抛伞</kbd><span>慢到 6 m/s 以下：伞瘪下、自动抛掉，落在跑道上（红石脉冲随时抛伞）</span></li>
      <li><kbd>滑跑</kbd><span>从 72 m/s 到抛伞：单伞约 380 格、13 秒；双伞约 230 格、7.5 秒</span></li>
      <li><kbd>撕裂</kbd><span>超过 90 m/s 开伞会被扯断</span></li>
    </ul>
    <p class="note">网页里的示意，不是游戏截图。飞机和跑道是示意方块；伞衣布料贴图和伞舱贴图用的是模组里的。飞机放伞后只有轮子摩擦，没有刹车。</p>
  </aside>
</div>
__LIB__
<script>
__SHAPE__
__DRAG__
(function () {
const TEX_ROUND = '__TEX_ROUND__', TEX_CROSS = '__TEX_CROSS__', TEX_SHELL = '__TEX_SHELL__', TEX_DOOR = '__TEX_DOOR__';
// DragCanopyEntity / DragCanopyRenderer numbers
const RISER_ROUND = 5.5, RISER_CROSS = 0.4, SPLAY = 0.29, EMPTY_TICKS = 20, ROUND_XZ = 0.64, ROUND_Y = 1.1;
const RIDE_ROUND = 0.05, RIDE_CROSS = 0.2, REACH_ROUND = 12.5, REACH_CROSS = 7.6, CLEAR_ROUND = 2.3, CLEAR_CROSS = 2.5, FLOOR = 0.02;
// DragCanopyEntity.stream: trailing, riding up the wake, sagging when slow, kept over the runway
function stream(kind, dir, speed, atY, floor) {
  const cross = kind === 'cross';
  const d = DM.trail(dir, speed, cross ? RIDE_CROSS : RIDE_ROUND);
  const clear = (cross ? CLEAR_CROSS : CLEAR_ROUND) * (0.4 + 0.6 * DM.fill(speed));
  return DM.overFloor(d, atY, floor, cross ? REACH_CROSS : REACH_ROUND, clear);
}
const MASS = 30000, MU = 0.04;                                              // the demo jet; the wheels' rolling drag (g)
const view = document.getElementById('view');
const renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true, preserveDrawingBuffer: true });
let dpr = Math.min(window.devicePixelRatio || 1, 1.75);                    // lowered on its own if frames come slow
renderer.setPixelRatio(dpr);
renderer.shadowMap.enabled = true; renderer.shadowMap.type = THREE.PCFSoftShadowMap;
view.prepend(renderer.domElement);
const scene = new THREE.Scene();
scene.fog = new THREE.Fog(0xc9dbe8, 140, 520);
const cam = new THREE.PerspectiveCamera(40, 1, 0.1, 1200);
const orbit = new THREE.OrbitControls(cam, renderer.domElement);
orbit.enableDamping = true; orbit.dampingFactor = 0.12; orbit.maxPolarAngle = Math.PI * 0.495; orbit.minDistance = 3; orbit.maxDistance = 200;
scene.add(new THREE.HemisphereLight(0xf2f6fa, 0x8f977c, 0.86));
const sun = new THREE.DirectionalLight(0xfff1d8, 0.8); sun.castShadow = true; sun.shadow.mapSize.set(1536, 1536); sun.shadow.bias = -0.0006;
Object.assign(sun.shadow.camera, { left: -40, right: 40, top: 40, bottom: -40, near: 1, far: 260 });
scene.add(sun); scene.add(sun.target);

function canvasTex(w, h, draw, rx, ry) {
  const c = document.createElement('canvas'); c.width = w; c.height = h; draw(c.getContext('2d'));
  const t = new THREE.CanvasTexture(c); t.magFilter = THREE.NearestFilter; t.minFilter = THREE.NearestFilter;
  t.wrapS = t.wrapT = THREE.RepeatWrapping; if (rx) t.repeat.set(rx, ry); return t;
}
const loadTex = (u, mip) => { const t = new THREE.TextureLoader().load(u); t.magFilter = THREE.NearestFilter; t.minFilter = mip ? THREE.LinearMipmapLinearFilter : THREE.NearestFilter; return t; };
// ground and runway: 2.4 km of asphalt along +x, 45 wide, a dashed centre line, threshold bars
const grass = canvasTex(32, 32, g => { for (let i = 0; i < 32; i++) for (let j = 0; j < 32; j++) {
  const r = ((i * 7 + j * 13 + (i * j) % 5) % 10) / 10; g.fillStyle = r < .3 ? '#5f8a3c' : r < .7 ? '#6a9845' : '#77a34d'; g.fillRect(i, j, 1, 1); } }, 700, 300);
const ground = new THREE.Mesh(new THREE.PlaneGeometry(2800, 1200), new THREE.MeshLambertMaterial({ map: grass }));
ground.rotation.x = -Math.PI / 2; ground.position.set(1000, 0, 0); ground.receiveShadow = true; scene.add(ground);
const RW_LEN = 2400, RW_W = 45, RW_X0 = -260;
const asphalt = canvasTex(64, 64, g => { for (let i = 0; i < 64; i++) for (let j = 0; j < 64; j++) {
  const r = ((i * 5 + j * 11 + (i * j) % 7) % 9) / 9; g.fillStyle = r < .35 ? '#4b4f53' : r < .75 ? '#54585c' : '#5d6165'; g.fillRect(i, j, 1, 1); } }, RW_LEN / 8, RW_W / 8);
const runway = new THREE.Mesh(new THREE.PlaneGeometry(RW_LEN, RW_W), new THREE.MeshLambertMaterial({ map: asphalt }));
runway.rotation.x = -Math.PI / 2; runway.position.set(RW_X0 + RW_LEN / 2, 0.02, 0); runway.receiveShadow = true; scene.add(runway);
const paint = new THREE.MeshLambertMaterial({ color: 0xe9e9e2 });
const markPos = [];                                                      // every marking in one mesh: one draw call
function mark(x, z, w, d) { const a = x - w / 2, b = x + w / 2, c = z - d / 2, e = z + d / 2, y = 0.04;
  markPos.push(a, y, c, a, y, e, b, y, e, a, y, c, b, y, e, b, y, c); }
for (let x = RW_X0 + 80; x < RW_X0 + RW_LEN - 40; x += 50) mark(x, 0, 30, 0.9);
for (const z of [-RW_W / 2 + 1, RW_W / 2 - 1]) mark(RW_X0 + RW_LEN / 2, z, RW_LEN - 10, 0.9);
for (let k = -7; k <= 7; k++) if (k !== 0) mark(RW_X0 + 22, k * 2.6, 30, 1.6);
for (const x of [RW_X0 + 300, RW_X0 + 450]) for (const z of [-9, 9]) mark(x, z, 22, 4);
{ const g = new THREE.BufferGeometry(); g.setAttribute('position', new THREE.Float32BufferAttribute(markPos, 3)); g.computeVertexNormals();
  const m = new THREE.Mesh(g, paint); m.receiveShadow = true; scene.add(m); }

// the fighter: blocks (a stand-in for a player's VS aircraft), local x forward, y up, the origin under the main gear
const greyTex = col => canvasTex(16, 16, g => { g.fillStyle = col[1]; g.fillRect(0, 0, 16, 16); g.fillStyle = col[2]; g.fillRect(1, 1, 14, 1); g.fillRect(1, 1, 1, 14);
  g.fillStyle = col[0]; g.fillRect(1, 14, 14, 1); g.fillRect(14, 1, 1, 14); g.fillStyle = col[3]; g.fillRect(0, 0, 16, 1); g.fillRect(0, 0, 1, 16); g.fillRect(15, 0, 1, 16); g.fillRect(0, 15, 16, 1); });
const MATS = {
  j10: new THREE.MeshLambertMaterial({ map: greyTex(['#8e969c', '#9fa7ad', '#b4bbc0', '#6f767b']) }),
  su: new THREE.MeshLambertMaterial({ map: greyTex(['#7f93a6', '#90a4b6', '#a7b8c7', '#647585']) }),
  dark: new THREE.MeshLambertMaterial({ color: 0x2c2f33 }), glass: new THREE.MeshLambertMaterial({ color: 0x6f8fa6, transparent: true, opacity: 0.8 }),
  radome: new THREE.MeshLambertMaterial({ color: 0x3a3e42 }), tyre: new THREE.MeshLambertMaterial({ color: 0x1d1f21 }),
  shell: new THREE.MeshLambertMaterial({ map: loadTex(TEX_SHELL) }), door: new THREE.MeshLambertMaterial({ map: loadTex(TEX_DOOR) }),
};
// [x0, y0, z0, x1, y1, z1, mat]: the J-10 (delta, canards, one fin, the chute in the fin root) and the Su-27 (twin fins, twin engines, the chutes in the tail stinger)
function j10() {
  const b = [], m = 'j10';
  b.push([-7, 1, -1, 7, 3.2, 1, m], [7, 1.3, -0.7, 9, 2.7, 0.7, m], [9, 1.6, -0.4, 10.4, 2.4, 0.4, 'radome'], [3.5, 3, -0.5, 6.5, 3.8, 0.5, 'glass']);
  b.push([0, 0.6, -0.9, 5, 1, 0.9, m], [-8.4, 1.2, -0.8, -7, 2.8, 0.8, 'dark']);
  for (let x = -6; x <= 1; x++) { const half = 1 + (1 - x) * 0.72; b.push([x, 1.6, -half, x + 1, 2, half, m]); }
  b.push([3, 2.2, -2.6, 4.2, 2.45, 2.6, m]);
  for (let k = 0; k < 4; k++) b.push([-7.6 + k * 0.15, 3 + k, -0.2, -3.2 - k * 0.9, 4 + k, 0.2, m]);       // the fin, its leading edge swept back
  b.push([-2.6, 0, -2.2, -1.6, 1, -1.6, 'tyre'], [-2.6, 0, 1.6, -1.6, 1, 2.2, 'tyre'], [5.5, 0, -0.3, 6.3, 0.9, 0.3, 'tyre']);
  b.push([-2.25, 0.8, -2.0, -1.95, 1.6, -1.8, 'dark'], [-2.25, 0.8, 1.8, -1.95, 1.6, 2.0, 'dark'], [5.75, 0.8, -0.1, 6.05, 1.4, 0.1, 'dark']);
  return { boxes: b, pack: [-8, 3, 0], exit: [-8.5, 3.5, 0], cg: [-0.5, 2, 0] };
}
function su27() {
  const b = [], m = 'su';
  b.push([-6, 1.4, -1, 9, 3, 1, m], [9, 1.6, -0.7, 11, 2.8, 0.7, m], [11, 1.9, -0.4, 12.4, 2.6, 0.4, 'radome'], [5.5, 3, -0.5, 8.5, 3.9, 0.5, 'glass']);
  for (const z of [-2.2, 1.2]) b.push([-9, 1, z, 1, 2.4, z + 1, m], [-10, 1.1, z + 0.1, -9, 2.3, z + 0.9, 'dark']);
  b.push([-11, 1.6, -0.5, -6, 2.4, 0.5, m]);
  for (let x = -8; x <= 1; x++) { const half = 2.2 + (1 - x) * 0.55; b.push([x, 2.2, -half, x + 1, 2.6, half, m]); }
  for (let x = -10; x <= -7; x++) b.push([x, 2.2, -4.6, x + 1, 2.5, 4.6, m]);
  for (const z of [-2.0, 1.7]) for (let k = 0; k < 4; k++) b.push([-9.6 + k * 0.15, 2.6 + k * 1.1, z, -5.4 - k * 0.8, 3.7 + k * 1.1, z + 0.3, m]);
  b.push([-2.6, 0, -2.6, -1.6, 1, -2.0, 'tyre'], [-2.6, 0, 2.0, -1.6, 1, 2.6, 'tyre'], [7, 0, -0.3, 7.8, 0.9, 0.3, 'tyre']);
  b.push([-2.25, 0.8, -2.4, -1.95, 1.6, -2.2, 'dark'], [-2.25, 0.8, 2.2, -1.95, 1.6, 2.4, 'dark'], [7.25, 0.8, -0.1, 7.55, 1.6, 0.1, 'dark']);
  return { boxes: b, pack: [-12, 1.5, 0], exit: [-12.5, 2.0, 0], cg: [-1, 2, 0] };
}
const jet = new THREE.Group(); scene.add(jet);
const bodyRoot = new THREE.Group(); jet.add(bodyRoot);              // pitched about the main gear
let JET = j10();
function buildJet() {
  while (bodyRoot.children.length) bodyRoot.remove(bodyRoot.children[0]);
  for (const [x0, y0, z0, x1, y1, z1, m] of JET.boxes) {
    const mesh = new THREE.Mesh(new THREE.BoxGeometry(x1 - x0, y1 - y0, z1 - z0), MATS[m]);
    mesh.position.set((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2); mesh.castShadow = true; mesh.receiveShadow = true; bodyRoot.add(mesh); }
  // the housing: the mod's block, its door aft (-x)
  const p = JET.pack, w = mode === 'twin' ? 0.875 : 0.75, h = mode === 'twin' ? 0.625 : 0.75;
  const faces = [MATS.shell, MATS.door, MATS.shell, MATS.shell, MATS.shell, MATS.shell];   // +x, -x (aft: the door), +y, -y, +z, -z
  const mesh = new THREE.Mesh(new THREE.BoxGeometry(0.85, h, w), faces); mesh.position.set(p[0] + 0.5, p[1] + 0.5, p[2]); mesh.castShadow = true; bodyRoot.add(mesh);
}

// ---- the canopies: one per DragCanopyEntity ----
const texRound = loadTex(TEX_ROUND, true), texCross = loadTex(TEX_CROSS, true);
const lineMat = new THREE.LineBasicMaterial({ color: 0xd2d2c8 });
const strapMat = new THREE.MeshLambertMaterial({ color: 0xd8c8a0 });
const pilotMat = new THREE.MeshLambertMaterial({ color: 0xe0522a, side: THREE.DoubleSide });
const bagMat = new THREE.MeshLambertMaterial({ color: 0x3d4430 });
const RU = 3, RSN = 8, RG = RS.GORES, RPER = (RU + 1) * (RSN + 1);
const XU = 4, XCR = 3, XWR = 9, XSN = XCR + XWR, XPER = (XU + 1) * (XSN + 1);
const PG = 8, PR = 3;
function gridGeo(cells, per, au, sn, vOf) {
  const n = cells * per, pos = new Float32Array(n * 3), col = new Float32Array(n * 3), uv = new Float32Array(n * 2), idx = [];
  for (let c = 0; c < cells; c++) { const base = c * per;
    for (let a = 0; a < au; a++) for (let k = 0; k < sn; k++) { const i0 = base + a * (sn + 1) + k, i1 = i0 + sn + 1; idx.push(i0, i1, i1 + 1, i0, i1 + 1, i0 + 1); }
    for (let a = 0; a <= au; a++) for (let k = 0; k <= sn; k++) { const i = base + a * (sn + 1) + k; uv[i * 2] = 0.5 * a / au; uv[i * 2 + 1] = 1 - vOf(k); } }
  const g = new THREE.BufferGeometry();
  g.setAttribute('position', new THREE.BufferAttribute(pos, 3)); g.setAttribute('color', new THREE.BufferAttribute(col, 3));
  g.setAttribute('uv', new THREE.BufferAttribute(uv, 2)); g.setIndex(idx); return g;
}
function makeCanopy(kind, side) {
  const c = { kind, side, outer: new THREE.Group(), axis: new THREE.Group(), scaled: new THREE.Group() };
  scene.add(c.outer); c.outer.add(c.axis); c.axis.add(c.scaled);
  const cross = kind === 'cross';
  c.geo = cross ? gridGeo(XS.ARMS * 2, XPER, XU, XSN, k => XS.rowS(k, XCR, XWR)) : gridGeo(RG * 2, RPER, RU, RSN, k => k / RSN);
  const mat = new THREE.MeshLambertMaterial({ map: cross ? texCross : texRound, vertexColors: true, side: THREE.DoubleSide, alphaTest: 0.5 });
  c.mesh = new THREE.Mesh(c.geo, mat); c.mesh.castShadow = true; c.mesh.frustumCulled = false; c.scaled.add(c.mesh);
  if (!cross) c.scaled.scale.set(ROUND_XZ, ROUND_Y, ROUND_XZ);
  c.lineGeo = new THREE.BufferGeometry(); c.linePos = new Float32Array(64 * 2 * 3); c.lineGeo.setAttribute('position', new THREE.BufferAttribute(c.linePos, 3));
  c.lines = new THREE.LineSegments(c.lineGeo, lineMat); c.lines.frustumCulled = false; c.scaled.add(c.lines);
  c.plGeo = new THREE.BufferGeometry(); c.plPos = new Float32Array(16 * 2 * 3); c.plGeo.setAttribute('position', new THREE.BufferAttribute(c.plPos, 3));
  c.plLines = new THREE.LineSegments(c.plGeo, lineMat); c.plLines.frustumCulled = false; c.axis.add(c.plLines);
  const pidx = []; for (let g = 0; g < PG; g++) for (let k = 0; k < PR; k++) { const i0 = g * (PR + 1) + k, i1 = i0 + PR + 1; pidx.push(i0, i1, i1 + 1, i0, i1 + 1, i0 + 1); }
  c.pGeo = new THREE.BufferGeometry(); c.pGeo.setAttribute('position', new THREE.BufferAttribute(new Float32Array((PG + 1) * (PR + 1) * 3), 3)); c.pGeo.setIndex(pidx);
  c.pilot = new THREE.Mesh(c.pGeo, pilotMat); c.pilot.castShadow = true; c.pilot.frustumCulled = false; c.axis.add(c.pilot);
  c.bag = new THREE.Mesh(new THREE.BoxGeometry(1, 1, 1), bagMat); c.axis.add(c.bag);
  c.strap = new THREE.Mesh(new THREE.BoxGeometry(1, 0.07, 0.07), strapMat); c.strap.castShadow = true; scene.add(c.strap);
  return c;
}
function dropCanopy(c) { scene.remove(c.outer); scene.remove(c.strap); c.geo.dispose(); c.lineGeo.dispose(); c.plGeo.dispose(); c.pGeo.dispose(); }

const COLORS = [['原色', 0xffffff], ['黄色', 0xe8c23a], ['红色', 0xd04a3a], ['橙色', 0xe08a3a], ['蓝色', 0x5a86c8], ['橄榄绿', 0x8a9a60], ['黑色', 0x55585c]];
let dye = COLORS[0][1];
const swb = document.getElementById('swatches');
function pickColor(i) { dye = COLORS[i][1]; document.getElementById('v-color').textContent = COLORS[i][0] + (i === 0 ? '（默认）' : '');
  swb.querySelectorAll('button').forEach((x, j) => x.setAttribute('aria-pressed', j === i ? 'true' : 'false')); }
COLORS.forEach(([name, c], i) => { const b = document.createElement('button'); b.type = 'button'; b.title = name; b.setAttribute('aria-label', name);
  b.style.background = '#' + c.toString(16).padStart(6, '0'); b.setAttribute('aria-pressed', i === 0 ? 'true' : 'false');
  b.addEventListener('click', () => pickColor(i)); swb.appendChild(b); });
const rgb = (c, k) => [((c >> 16) & 255) / 255 * k, ((c >> 8) & 255) / 255 * k, (c & 255) / 255 * k];

// the canopy in its axis frame (+y down the stream), as DragCanopyRenderer / RoundCanopyDraw / CrossCanopyDraw draw it
function shapeCanopy(c, deploy, time, calm) {
  const pos = c.geo.attributes.position.array, col = c.geo.attributes.color.array;
  let n = 0; const L = (a, b) => { c.linePos.set(a, n * 6); c.linePos.set(b, n * 6 + 3); n++; };
  const O = [0, 0, 0];
  let tip, bagOut = false;
  const cross = c.kind === 'cross';
  if (cross) {
    const bag = XS.bag(deploy);
    c.bag.visible = !!bag; bagOut = !!bag;
    if (bag) { c.bag.position.set(bag[0], bag[1], bag[2]); c.bag.scale.setScalar(bag[3]); L(O, [bag[0], bag[1] - bag[3] / 2, bag[2]]); tip = [bag[0], bag[1] + bag[3] / 2, bag[2]]; }
    const show = deploy >= RS.INFLATE_FROM; c.mesh.visible = show;
    if (show) for (let arm = 0; arm < XS.ARMS; arm++) for (let s2 = 0; s2 < 2; s2++) {
      const outer = s2 === 0, base = (arm * 2 + s2) * XPER, t = rgb(dye, outer ? 1 : 0.72);
      for (let a = 0; a <= XU; a++) for (let k = 0; k <= XSN; k++) { const p = XS.point(arm, a / XU, XS.rowS(k, XCR, XWR), outer, deploy, time), v = base + a * (XSN + 1) + k;
        pos[v * 3] = p[0]; pos[v * 3 + 1] = p[1]; pos[v * 3 + 2] = p[2]; col[v * 3] = t[0]; col[v * 3 + 1] = t[1]; col[v * 3 + 2] = t[2]; }
      if (outer) for (let k = 0; k < XS.LINES_PER_ARM; k++) L(O, XS.point(arm, k / (XS.LINES_PER_ARM - 1), 1.0, false, deploy, time)); }
    if (!bag) tip = XS.apex(deploy, time);
  } else {
    const sw = RS.swing(time, Math.max(deploy, RS.INFLATE_FROM)), pitch = sw[0] * calm, bank = sw[1] * calm;
    const bag = RS.bag(deploy);
    c.bag.visible = !!bag; bagOut = !!bag;
    if (bag) { c.bag.position.set(bag[0] * ROUND_XZ, bag[1] * ROUND_Y, bag[2] * ROUND_XZ); c.bag.scale.setScalar(bag[3] * ROUND_XZ); L(O, [bag[0], bag[1] - bag[3] / 2, bag[2]]);
      tip = [0, (bag[1] + bag[3] / 2) * ROUND_Y, 0]; }
    const show = deploy >= RS.INFLATE_FROM; c.mesh.visible = show;
    if (show) for (let g = 0; g < RG; g++) for (let s2 = 0; s2 < 2; s2++) {
      const outer = s2 === 0, base = (g * 2 + s2) * RPER, t = rgb(dye, (g % 2 === 0 ? 1 : 0.88) * (outer ? 1 : 0.72));
      for (let a = 0; a <= RU; a++) for (let k = 0; k <= RSN; k++) { const p = RS.place(g, a / RU, k / RSN, outer, deploy, time, pitch, bank, 0, 0, -99), v = base + a * (RSN + 1) + k;
        const hem = k === 0 || k === RSN ? 0.85 : 1;
        pos[v * 3] = p[0]; pos[v * 3 + 1] = p[1]; pos[v * 3 + 2] = p[2]; col[v * 3] = t[0] * hem; col[v * 3 + 1] = t[1] * hem; col[v * 3 + 2] = t[2] * hem; }
      if (outer) L(O, RS.place(g, 0, 1, false, deploy, time, pitch, bank, 0, 0, -99)); }
    if (!bag) tip = deploy < RS.INFLATE_FROM ? [0, RS.LINE * 0.95 * ROUND_Y, 0] : [0, RS.point(0, 0.5, 0.0, true, deploy, time, 0.0)[1] * ROUND_Y, 0];
  }
  c.geo.attributes.position.needsUpdate = true; c.geo.attributes.color.needsUpdate = true; c.geo.computeVertexNormals();
  c.lineGeo.setDrawRange(0, n * 2); c.lineGeo.attributes.position.needsUpdate = true;
  pilotChute(c, tip, bagOut ? Math.min(1, deploy / 2) : 1, time);
}
// CrossCanopyDraw.pilotChute
function pilotChute(c, from, open, time) {
  const mouth = XS.pilot(from, time), knot = [mouth[0], mouth[1] - 0.45, mouth[2]];
  let n = 0; const L = (a, b) => { c.plPos.set(a, n * 6); c.plPos.set(b, n * 6 + 3); n++; };
  L(from, knot);
  const r = XS.PILOT_R * (0.3 + 0.7 * open), depth = XS.PILOT_DEPTH * (0.6 + 0.4 * open), P = c.pGeo.attributes.position.array;
  for (let g = 0; g <= PG; g++) { const th = 2 * Math.PI * g / PG;
    for (let k = 0; k <= PR; k++) { const phi = 0.5 * Math.PI * (1 - k / PR), rr = r * Math.sin(Math.PI * 0.5 - phi + 0.0001) * (1 + 0.06 * Math.sin(time * 1.7 + g));
      const i = g * (PR + 1) + k; P[i * 3] = mouth[0] + rr * Math.sin(th); P[i * 3 + 1] = mouth[1] + depth * Math.sin(phi); P[i * 3 + 2] = mouth[2] + rr * Math.cos(th);
      if (k === PR && g % 2 === 0 && g < PG) L(knot, [P[i * 3], P[i * 3 + 1], P[i * 3 + 2]]); } }
  c.pGeo.attributes.position.needsUpdate = true; c.pGeo.computeVertexNormals();
  c.plGeo.setDrawRange(0, n * 2); c.plGeo.attributes.position.needsUpdate = true;
}

// ---- the simulation: the jet's roll, the housing's watch (DragChuteBlockEntity), each canopy's tick (DragCanopyEntity) ----
let mode = 'single', S;
const V0 = 72, SINK = 3.0, FLARE_PITCH = 8;
function reset() {
  if (S) for (const c of S.canopies) dropCanopy(c);
  JET = mode === 'twin' ? su27() : j10(); buildJet();
  S = { t: 0, x: -170, h: 9, v: V0, pitch: FLARE_PITCH, dive: 0, phase: 'approach', touchT: -1, groundTicks: 0, packed: true, canopies: [], roll: 0, decel: 0, rolledFrom: 0, stopped: -1, prevExit: null };
  say(mode === 'twin' ? '苏-27 式：两顶十字伞从尾锥拉出，左右分开' : '歼-10 式：一顶带条圆伞，长吊带从垂尾根部拉出');
}
const local2world = (p, x, h, pitch) => { const a = pitch * Math.PI / 180, c = Math.cos(a), s = Math.sin(a); return [x + p[0] * c - p[1] * s, h + p[0] * s + p[1] * c, p[2]]; };
function exitAt(x, h, pitch) { return local2world(JET.exit, x, h, pitch); }
function deployCanopies() {
  const twin = mode === 'twin';
  for (const side of twin ? [-1, 1] : [0]) {
    const c = makeCanopy(twin ? 'cross' : 'round', side);
    Object.assign(c, { state: 'open', age: 0, stateAge: 0, slowTicks: 0, speed: S.v, dir: splayed([-1, 0, 0], side), pos: exitAt(S.x, S.h, S.pitch), free: [0, 0, 0], restY: NaN, prev: null,
      seed: 0.7 + side * 1.9, drawDir: null, drawSpeed: S.v, drawTime: -1 });
    S.canopies.push(c);
  }
  S.packed = false; say('主轮着地 0.5 秒：减速伞拉出（先引导伞，再伞包、伞绳，伞顶先鼓起）');
}
function splayed(back, side) { if (!side) return back; const d = [back[0], back[1], back[2] + side * SPLAY], l = Math.hypot(d[0], d[1], d[2]); return [d[0] / l, d[1] / l, d[2] / l]; }
const riser = c => c.kind === 'cross' ? RISER_CROSS : RISER_ROUND;
function letGo(c, state, vel) {
  const d = stream(c.kind, c.dir, c.speed, c.pos[1], FLOOR), r = riser(c);
  c.pos = [c.pos[0] + d[0] * r, c.pos[1] + d[1] * r, c.pos[2] + d[2] * r]; c.dir = d;
  c.free = vel; c.state = state; c.stateAge = 0;
}
function tick() {
  S.t++;
  const dt = DM.DT;
  for (const c of S.canopies) c.prev = { pos: c.pos.slice(), dir: c.dir.slice() };
  S.prevJet = { x: S.x, h: S.h, pitch: S.pitch };
  if (S.phase === 'approach') {
    S.x += S.v * dt; S.h = Math.max(0, S.h - SINK * dt); S.v -= 0.25 * dt;
    if (S.h <= 0) { S.phase = 'roll'; S.touchT = S.t; S.rolledFrom = S.x; say('主轮着地：机头还抬着'); }
  } else if (S.phase === 'roll') {
    // the nose comes down a second after touchdown (aerodynamic braking first, as the photos show)
    const since = (S.t - S.touchT) * dt, base = since < 1.0 ? FLARE_PITCH : Math.max(0, FLARE_PITCH * (1 - (since - 1.0) / 1.6));
    // the nose dips under the chute's pull (the nose gear's strut squats), easing back as it slows
    S.dive += (-0.12 * S.decel * DM.G - S.dive) * 0.2; S.pitch = base + S.dive;
    // the housing's watch: armed, the gear down, rolling fast enough
    if (S.packed) {
      if (S.v < DM.V_AUTO) S.groundTicks = 0; else if (S.t % 2 === 0) S.groundTicks = S.h <= DM.ON_GROUND ? S.groundTicks + 2 : 0;
      if (DM.autoDeploy(S.groundTicks, S.v)) deployCanopies();
    }
    let fx = 0;
    for (const c of S.canopies) {
      c.age++; c.stateAge++;
      if (c.state !== 'open') continue;
      c.pos = exitAt(S.x, S.h, S.pitch);
      const v = [S.v, 0, 0], speed = S.v;
      if (DM.tears(speed, c.age)) { letGo(c, 'torn', [v[0] * dt, 0, 0]); say('开伞太快：伞被扯断'); continue; }
      const f = DM.drag(v, MASS, DM.open(c.age)); fx += f[0];
      if (speed > 0.5) c.dir = splayed([-1, 0, 0], c.side);
      c.speed = Math.round(speed * 10) / 10;
      c.slowTicks = speed < DM.V_RELEASE && c.age > DM.FULL_TICKS ? c.slowTicks + 1 : 0;
      if (DM.release(c.slowTicks)) { letGo(c, 'released', [v[0] * dt, 0, 0]); say('慢到 6 m/s 以下：伞瘪下、抛伞，落在跑道上'); }
    }
    const a = fx / MASS - (S.v > 0 ? MU * DM.G : 0);
    S.decel = -a / DM.G;
    S.v = Math.max(0, S.v + a * dt); S.x += S.v * dt;
    if (S.v <= 0 && S.stopped < 0) { S.stopped = S.t; S.phase = 'stopped'; say('停稳'); }
  } else {
    S.decel = 0;
  }
  // free canopies (DragCanopyEntity.flyFree)
  for (const c of S.canopies) {
    if (c.state === 'open') continue;
    if (S.phase !== 'roll') { c.age++; c.stateAge++; }
    if (!Number.isNaN(c.restY)) continue;
    const to = [c.pos[0] + c.free[0], c.pos[1] + Math.min(c.free[1], 0) - 0.3, c.pos[2] + c.free[2]];
    if (to[1] <= 0.02) { c.pos = [to[0], 0.07, to[2]]; c.restY = 0.02; c.stateAge = 0; continue; }
    c.pos = [c.pos[0] + c.free[0], c.pos[1] + c.free[1], c.pos[2] + c.free[2]];
    const h = Math.hypot(c.free[0], c.free[2]);
    let lv = [c.dir[0], 0, c.dir[2]];                                       // a pair keeps its splay: they come down side by side
    if (Math.hypot(lv[0], lv[2]) < 1e-2 && h > 0.02) lv = [-c.free[0] / h, 0, -c.free[2] / h];
    if (Math.hypot(lv[0], lv[2]) > 1e-3) c.dir = unit(lerp3(c.dir, unit(lv), 0.15));
    c.free = [c.free[0] * 0.85, Math.max(c.free[1] - 0.03, -0.25), c.free[2] * 0.85];
  }
  S.roll = S.phase === 'approach' ? 0 : S.x - S.rolledFrom;
}

// ---- drawing, interpolated ----
const lerp = (a, b, t) => a + (b - a) * t, lerp3 = (a, b, t) => [lerp(a[0], b[0], t), lerp(a[1], b[1], t), lerp(a[2], b[2], t)];
const unit = d => { const l = Math.hypot(d[0], d[1], d[2]); return l < 1e-6 ? [-1, 0, 0] : [d[0] / l, d[1] / l, d[2] / l]; };
const Y = new THREE.Vector3(0, 1, 0);
// DragCanopyEntity.easeDrawn: the per-tick direction, speed eased every frame
function easeDrawn(c, now) {
  const dt = c.drawTime < 0 ? 0 : Math.max(0, Math.min(5, now - c.drawTime)); c.drawTime = now;
  if (!c.drawDir) { c.drawDir = c.dir.slice(); c.drawSpeed = c.speed; return; }
  c.drawDir = unit(lerp3(c.drawDir, c.dir, DM.ease(dt, 2.5)));
  c.drawSpeed += (c.speed - c.drawSpeed) * DM.ease(dt, 3.0);
}
// DragCanopyRenderer.swayed
function swayed(d, sw) {
  let ax = [d[2], 0, -d[0]]; const l = Math.hypot(ax[0], ax[2]); ax = l < 1e-3 ? [1, 0, 0] : [ax[0] / l, 0, ax[2] / l];
  const up = unit([ax[1] * d[2] - ax[2] * d[1], ax[2] * d[0] - ax[0] * d[2], ax[0] * d[1] - ax[1] * d[0]]);
  return unit([d[0] + ax[0] * sw[0] + up[0] * sw[1], d[1] + ax[1] * sw[0] + up[1] * sw[1], d[2] + ax[2] * sw[0] + up[2] * sw[1]]);
}
function draw(pt) {
  const pj = S.prevJet || { x: S.x, h: S.h, pitch: S.pitch };
  const jx = lerp(pj.x, S.x, pt), jh = lerp(pj.h, S.h, pt), jp = lerp(pj.pitch, S.pitch, pt);
  jet.position.set(jx, jh, 0); bodyRoot.rotation.z = jp * Math.PI / 180;
  const full = RS.FULL_TICKS, from = RS.INFLATE_FROM;
  for (const c of S.canopies) {
    const time = c.age + pt, attached = c.state === 'open', resting = !attached && !Number.isNaN(c.restY), r = riser(c);
    easeDrawn(c, time);                                                    // DragCanopyEntity.easeDrawn: no 20 Hz steps
    const speed = c.drawSpeed, seed = c.seed;
    let d = c.drawDir, at, conf, deploy;
    if (attached) {
      at = exitAt(jx, jh, jp);
      const s = DM.fill(speed);
      d = stream(c.kind, d, c.age > full ? speed : DM.V_SAG, at[1], FLOOR);
      d = swayed(d, DM.sway(time, Math.min(speed, time * 3.0), seed));     // swinging about the tail
      deploy = time < full || s >= 1 ? Math.min(time, full) : from + (full - from) * s;
      conf = [at[0] + d[0] * r, at[1] + d[1] * r, at[2] + d[2] * r];
    } else {
      conf = c.prev ? lerp3(c.prev.pos, c.pos, pt) : c.pos;
      const empty = 1 - Math.min(1, (c.stateAge + pt) / EMPTY_TICKS);
      const start = DM.FILL_FROM + (full - DM.FILL_FROM) * Math.min(0.6, DM.fill(speed));
      deploy = DM.FILL_FROM + (start - DM.FILL_FROM) * (0.75 + 0.25 * empty);
      const u = unit(d); at = [conf[0] - u[0] * r, resting ? conf[1] : conf[1] - u[1] * r, conf[2] - u[2] * r];
    }
    const u = unit(d);
    c.outer.position.set(conf[0], conf[1] + (resting ? 0.4 : 0), conf[2]); c.outer.scale.set(1, resting ? 0.18 : 1, 1);   // REST_LIFT
    c.axis.quaternion.setFromUnitVectors(Y, new THREE.Vector3(u[0], u[1], u[2]));
    const b = attached ? DM.pulse(time, speed, seed) : 0; c.axis.scale.set(1 + b, 1 - 0.5 * b, 1 + b);   // breathing in the wake
    shapeCanopy(c, deploy, time, attached ? 0.25 : 0.6);
    // the riser strap, tail to confluence
    const sx = conf[0] - at[0], sy = conf[1] - at[1], sz = conf[2] - at[2], sl = Math.hypot(sx, sy, sz);
    c.strap.visible = sl > 0.05; c.strap.position.set((at[0] + conf[0]) / 2, (at[1] + conf[1]) / 2, (at[2] + conf[2]) / 2); c.strap.scale.set(sl, 1, 1);
    c.strap.quaternion.setFromUnitVectors(new THREE.Vector3(1, 0, 0), new THREE.Vector3(sx / (sl || 1), sy / (sl || 1), sz / (sl || 1)));
  }
  sun.position.set(jx + 40, 80, 30); sun.target.position.set(jx - 6, 0, 0);
  const kmh = Math.round(S.v * 3.6);
  els('hud-speed').textContent = kmh + ' km/h'; els('s-speed').textContent = kmh; els('s-decel').textContent = S.decel.toFixed(2); els('s-roll').textContent = Math.round(S.roll);
  const st = S.canopies.length === 0 ? (S.phase === 'approach' ? '待命' : '待命') : S.canopies.every(c => c.state === 'open') ? (S.canopies[0].age < RS.FULL_TICKS ? '开伞中' : '拉着') : S.canopies.some(c => c.state === 'torn') ? '扯断' : '已抛';
  els('s-chute').textContent = st; els('hud-key').textContent = st;
  els('hud-phase').textContent = S.phase === 'approach' ? '进近' : S.phase === 'roll' ? '滑跑' : '停稳';
}

// ---- camera ----
let camMode = 'chase', snap = true;
const goal = new THREE.Vector3(), look = new THREE.Vector3();
function shot(pt) {
  const pj = S.prevJet || { x: S.x }, jx = lerp(pj.x, S.x, pt);
  const tail = JET.exit[0];
  if (camMode === 'chase') { goal.set(jx + tail - 26, 7.5, -15); look.set(jx + tail - 2, 2.8, 0); }
  else if (camMode === 'side') { goal.set(jx - 6, 2.2, -34); look.set(jx + tail - 2, 2.6, 0); }
  else { goal.set(jx + tail - 22, 2.6, 4.5); look.set(jx + tail + 2, 3.0, 0); }
}

// ---- UI ----
const els = id => document.getElementById(id);
let toastTimer = 0;
function say(t) { if (S && S.silent) return; const el = els('toast'); el.textContent = t; el.hidden = false; clearTimeout(toastTimer); toastTimer = setTimeout(() => { el.hidden = true; }, 3800); }
const LEDE = {
  single: '歼-10、F-16、台风这类：一顶带条圆伞，长吊带从垂尾根部拉出，伞顶后面拖一个橙色引导伞。主轮着地后自动开伞，滑跑减速，慢下来后抛伞。',
  twin: '苏-27、苏-30、歼-11 这类：两顶十字形伞，伞绳直接从尾锥拉出，左右分开。拉力是单伞的两倍。',
};
function setPressed(sel, el) { document.querySelectorAll(sel).forEach(b => b.setAttribute('aria-pressed', b === el ? 'true' : 'false')); }
function setMode(m) { mode = m; setPressed('[data-mode]', document.querySelector(`[data-mode="${m}"]`)); els('lede').textContent = LEDE[m]; reset(); snap = true; }
let playing = !(window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches), speed = 1;
const playBtn = els('play'); playBtn.textContent = playing ? '暂停' : '播放';
playBtn.addEventListener('click', () => { playing = !playing; playBtn.textContent = playing ? '暂停' : '播放'; });
els('restart').addEventListener('click', () => { reset(); snap = true; playing = true; playBtn.textContent = '暂停'; });
document.querySelectorAll('[data-speed]').forEach(b => b.addEventListener('click', () => { speed = +b.dataset.speed; setPressed('[data-speed]', b); }));
document.querySelectorAll('[data-view]').forEach(b => b.addEventListener('click', () => { camMode = b.dataset.view; setPressed('[data-view]', b); snap = true; }));
document.querySelectorAll('[data-mode]').forEach(b => b.addEventListener('click', () => { setMode(b.dataset.mode); playing = true; playBtn.textContent = '暂停'; }));
function resize() { const w = view.clientWidth, h = view.clientHeight; renderer.setSize(w, h, false); cam.aspect = w / Math.max(1, h); cam.updateProjectionMatrix(); }
window.addEventListener('resize', resize); resize();
pickColor(0);
setMode('single');
// for checking a moment: seek to tick n of a mode, paused
window.dragChuteDemo = { seek(n, m, v) { if (m && m !== mode) setMode(m); if (v) { camMode = v; setPressed('[data-view]', document.querySelector(`[data-view="${v}"]`)); }
  reset(); S.silent = true; for (let i = 0; i < n; i++) tick(); S.silent = false; playing = false; playBtn.textContent = '播放'; acc = 0; snap = true; },
  state: () => ({ phase: S.phase, v: S.v, roll: S.roll, t: S.t, canopies: S.canopies.map(c => ({ state: c.state, age: c.age, rest: c.restY, pos: c.pos, speed: c.speed, dir: c.dir, box: (() => { c.outer.updateMatrixWorld(true); const bb = new THREE.Box3().setFromObject(c.mesh); return [bb.min.toArray(), bb.max.toArray()]; })() })) }),
  // a check of smoothness: tick on, drawing frames at partial ticks; the canopies' confluence and axis at each
  frames(ticks, steps) { const out = []; for (let k = 0; k < ticks; k++) { for (let j = 0; j < steps; j++) { draw(j / steps);
      out.push(S.canopies.map(c => [c.outer.position.x - jet.position.x, c.outer.position.y, c.outer.position.z, c.axis.quaternion.x, c.axis.quaternion.y, c.axis.quaternion.z])); } tick(); }
    return out; },
  look(p, q) { camMode = 'free'; setPressed('[data-view]', document.querySelector('[data-view="free"]')); cam.position.set(p[0], p[1], p[2]); orbit.target.set(q[0], q[1], q[2]); orbit.update(); } };
let acc = 0, last = performance.now();
let slowFrames = 0;
function frame(now) {
  const dt = Math.min(0.1, (now - last) / 1000); last = now;
  // a slow device: fewer pixels (down to 1x) until frames come at ~40 fps or better
  slowFrames = dt > 0.026 ? slowFrames + 1 : Math.max(0, slowFrames - 1);
  if (slowFrames > 40 && dpr > 1) { dpr = Math.max(1, dpr - 0.25); renderer.setPixelRatio(dpr); resize(); slowFrames = 0; }
  if (playing) { acc += dt * 20 * speed; while (acc >= 1) { acc -= 1; tick(); }
    if (S.phase === 'stopped' && S.t - S.stopped > 100) { reset(); snap = true; } }
  const pt = playing ? acc : 0;
  draw(pt);
  if (camMode !== 'free') { shot(pt); const k = snap ? 1 : 1 - Math.pow(0.004, dt); cam.position.lerp(goal, k); orbit.target.lerp(look, k); snap = false; }
  orbit.update(); renderer.render(scene, cam);
  requestAnimationFrame(frame);
}
requestAnimationFrame(frame);
})();
</script>'''


def uri(rel):
    return "data:image/png;base64," + base64.b64encode((RES / rel).read_bytes()).decode()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--three", help="directory with three.min.js + OrbitControls.js: inline them and write a full document")
    a = ap.parse_args()
    lib = CDN
    if a.three:
        d = Path(a.three)
        lib = "<script>" + (d / "three.min.js").read_text(encoding="utf-8") + "</script>\n<script>" + \
              (d / "OrbitControls.js").read_text(encoding="utf-8") + "</script>"
    html = (PAGE.replace("__STYLE__", STYLE).replace("__LIB__", lib).replace("__SHAPE__", SHAPE_JS).replace("__DRAG__", DRAG_JS)
            .replace("__TEX_ROUND__", uri("textures/entity/drag_canopy.png")).replace("__TEX_CROSS__", uri("textures/entity/drag_canopy_cross.png"))
            .replace("__TEX_SHELL__", uri("textures/block/drag_chute_shell.png")).replace("__TEX_DOOR__", uri("textures/block/drag_chute_door.png")))
    if a.three:
        html = ('<!doctype html><html lang="zh"><head><meta charset="utf-8"><meta name="viewport" '
                'content="width=device-width, initial-scale=1, viewport-fit=cover"><style>body{margin:0}</style></head><body>'
                + html + "</body></html>")
    Path(a.out).write_text(html, encoding="utf-8")
    print("written", a.out, len(html) // 1024, "KiB")


if __name__ == "__main__":
    main()
