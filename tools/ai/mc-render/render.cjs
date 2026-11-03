// Draws a scene written by mc_render.py (scene.bin + atlas.png + meta.json) in headless Chromium with WebGL and saves PNGs.
// node render.cjs <sceneDir> <out.png> <views: iso,iso2,front,top> <width> <height> <zoom> <sky>
const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');

const [dir, out, views, W, H, zoom, sky] = process.argv.slice(2);

const PAGE = `<!doctype html><html><body style="margin:0;background:${sky}"><canvas id=c width=${W} height=${H}></canvas><script>
async function draw(view) {
  const meta = await (await fetch('/meta.json')).json();
  const img = new Image(); img.src = '/atlas.png'; await img.decode();
  const c = document.getElementById('c');
  const gl = c.getContext('webgl', {antialias: true, preserveDrawingBuffer: true});
  const vs = 'attribute vec3 p; attribute vec2 t; attribute vec4 k; uniform mat4 m; uniform float pf; varying vec2 vt; varying vec4 vk; varying float d;' +
    'void main(){ gl_Position = m * vec4(p,1.0); vt = t; vk = k; d = pf > 0.0 ? gl_Position.w / pf * 2.0 - 1.0 : gl_Position.z; }';
  const fs = 'precision mediump float; uniform sampler2D s; uniform float cut; uniform vec3 fog; uniform float fogk; varying vec2 vt; varying vec4 vk; varying float d;' +
    'void main(){ vec4 c = texture2D(s, vt) * vk; if (c.a < cut) discard; gl_FragColor = vec4(mix(c.rgb, fog, clamp(d*0.5+0.5,0.0,1.0)*fogk), c.a); }';
  function sh(type, src) { const o = gl.createShader(type); gl.shaderSource(o, src); gl.compileShader(o); if (!gl.getShaderParameter(o, gl.COMPILE_STATUS)) throw gl.getShaderInfoLog(o); return o; }
  const pr = gl.createProgram(); gl.attachShader(pr, sh(gl.VERTEX_SHADER, vs)); gl.attachShader(pr, sh(gl.FRAGMENT_SHADER, fs)); gl.linkProgram(pr); gl.useProgram(pr);
  const tex = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, tex);
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, img);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
  const [mn, mx] = meta.bounds;
  const cx = (mn[0]+mx[0])/2, cy = (mn[1]+mx[1])/2, cz = (mn[2]+mx[2])/2;
  // camera: yaw around y, pitch down; orthographic, fitted to the bounds' projected corners
  const V = {iso: [135, 30], iso2: [225, 30], back: [45, 30], front: [180, 4], top: [180, 89.9], side: [90, 8]}[view] || [135, 30];
  const yaw = V[0]*Math.PI/180, pitch = V[1]*Math.PI/180;
  function rot(x, y, z) { x -= cx; y -= cy; z -= cz;
    const x1 = x*Math.cos(yaw) - z*Math.sin(yaw), z1 = x*Math.sin(yaw) + z*Math.cos(yaw);
    const y2 = y*Math.cos(pitch) - z1*Math.sin(pitch), z2 = y*Math.sin(pitch) + z1*Math.cos(pitch);
    return [x1, y2, z2]; }
  let a = [1e9,1e9,1e9], b = [-1e9,-1e9,-1e9];
  for (const X of [mn[0], mx[0]]) for (const Y of [mn[1], mx[1]]) for (const Z of [mn[2], mx[2]]) { const r = rot(X,Y,Z); for (let i=0;i<3;i++){a[i]=Math.min(a[i],r[i]);b[i]=Math.max(b[i],r[i]);} }
  const asp = ${W}/${H};
  let hw = (b[0]-a[0])/2*1.04, hh = (b[1]-a[1])/2*1.04;
  if (hw/hh > asp) hh = hw/asp; else hw = hh*asp;
  hw /= ${zoom}; hh /= ${zoom};
  const ox = (a[0]+b[0])/2, oy = (a[1]+b[1])/2, zn = a[2]-1, zf = b[2]+1;
  // matrix = ortho * view rotation (column-major)
  const cyw = Math.cos(yaw), syw = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
  // view rows: x' = x*cyw - z*syw ; y' = y*cp - (x*syw + z*cyw)*sp ; z' = y*sp + (x*syw+z*cyw)*cp  (after translating by -c)
  const R = [[cyw, 0, -syw], [-syw*sp, cp, -cyw*sp], [syw*cp, sp, cyw*cp]];
  const sx = 1/hw, sy = 1/hh;
  const rows = [
    [sx*R[0][0], sx*R[0][1], sx*R[0][2], -sx*(R[0][0]*cx+R[0][1]*cy+R[0][2]*cz) - sx*ox],
    [sy*R[1][0], sy*R[1][1], sy*R[1][2], -sy*(R[1][0]*cx+R[1][1]*cy+R[1][2]*cz) - sy*oy],
    null,
    [0, 0, 0, 1]];
  const zs = 2/(zf-zn);   // larger z' is nearer the camera: it maps to smaller depth
  rows[2] = [-zs*R[2][0], -zs*R[2][1], -zs*R[2][2], zs*(R[2][0]*cx+R[2][1]*cy+R[2][2]*cz) + zs*((zf+zn)/2)];
  let pf = 0, fogk = 0.18;
  if (view.startsWith('eye:')) {         // perspective from a point: eye:x,y,z,yaw,pitch,fov (street-level views)
    const e = view.slice(4).split(',').map(Number);
    const ey = e[3]*Math.PI/180, ep = e[4]*Math.PI/180, f = 1/Math.tan((e[5] || 70)*Math.PI/360), n = 0.3, far = 400;
    const c1 = Math.cos(ey), s1 = Math.sin(ey), c2 = Math.cos(ep), s2 = Math.sin(ep);
    const Q = [[c1, 0, -s1], [-s1*s2, c2, -c1*s2], [s1*c2, s2, c1*c2]];
    const tv = Q.map(r => -(r[0]*e[0] + r[1]*e[1] + r[2]*e[2]));
    rows[0] = [f/asp*Q[0][0], f/asp*Q[0][1], f/asp*Q[0][2], f/asp*tv[0]];
    rows[1] = [f*Q[1][0], f*Q[1][1], f*Q[1][2], f*tv[1]];
    const A = (far+n)/(n-far), B = 2*far*n/(n-far);
    rows[2] = [A*Q[2][0], A*Q[2][1], A*Q[2][2], A*tv[2] + B];
    rows[3] = [-Q[2][0], -Q[2][1], -Q[2][2], -tv[2]];
    pf = far; fogk = 0.55;
  }
  gl.uniform1f(gl.getUniformLocation(pr, 'pf'), pf);
  gl.uniform1f(gl.getUniformLocation(pr, 'fogk'), fogk);
  const M = new Float32Array(16); for (let r=0;r<4;r++) for (let col=0;col<4;col++) M[col*4+r] = rows[r][col];
  gl.uniformMatrix4fv(gl.getUniformLocation(pr, 'm'), false, M);
  const skyc = [${parseInt(sky.slice(1,3),16)}/255, ${parseInt(sky.slice(3,5),16)}/255, ${parseInt(sky.slice(5,7),16)}/255];
  gl.uniform3fv(gl.getUniformLocation(pr, 'fog'), skyc);
  gl.viewport(0, 0, ${W}, ${H});
  gl.clearColor(skyc[0], skyc[1], skyc[2], 1); gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
  gl.enable(gl.DEPTH_TEST); gl.depthFunc(gl.LEQUAL);
  const P = gl.getAttribLocation(pr, 'p'), T = gl.getAttribLocation(pr, 't'), K = gl.getAttribLocation(pr, 'k');
  const cut = gl.getUniformLocation(pr, 'cut');
  async function layer(L) { for (const c of (meta.layers[L] || [])) { if (!c.count) continue;
    const bin = await (await fetch('/' + c.file)).arrayBuffer();
    const buf = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, buf); gl.bufferData(gl.ARRAY_BUFFER, bin, gl.STATIC_DRAW);
    gl.vertexAttribPointer(P, 3, gl.FLOAT, false, 24, 0); gl.enableVertexAttribArray(P);
    gl.vertexAttribPointer(T, 2, gl.FLOAT, false, 24, 12); gl.enableVertexAttribArray(T);
    gl.vertexAttribPointer(K, 4, gl.UNSIGNED_BYTE, true, 24, 20); gl.enableVertexAttribArray(K);
    gl.drawArrays(gl.TRIANGLES, 0, c.count); gl.finish(); gl.deleteBuffer(buf); } }
  gl.disable(gl.CULL_FACE);
  gl.uniform1f(cut, 0.5); await layer('solid');
  gl.enable(gl.BLEND); gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA); gl.depthMask(false);
  gl.uniform1f(cut, 0.02); await layer('blend');
  gl.depthMask(true); gl.disable(gl.BLEND);
  return 'ok';
}
</script></body></html>`;

(async () => {
  const browser = await chromium.launch({ args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader'] });
  const page = await browser.newPage({ viewport: { width: +W, height: +H } });
  page.on('console', m => console.log('page:', m.text()));
  page.on('pageerror', e => console.log('page error:', e.message));
  await page.route('http://render.local/**', async route => {
    const p = new URL(route.request().url()).pathname;
    if (p === '/' ) return route.fulfill({ contentType: 'text/html', body: PAGE });
    const f = path.join(dir, p.slice(1));
    const type = p.endsWith('.png') ? 'image/png' : p.endsWith('.json') ? 'application/json' : 'application/octet-stream';
    route.fulfill({ contentType: type, body: fs.readFileSync(f) });
  });
  await page.goto('http://render.local/');
  const list = views.includes('eye:') ? views.split(';') : views.split(',');
  for (let i = 0; i < list.length; i++) {
    const r = await page.evaluate(v => draw(v), list[i]);
    const file = list.length === 1 ? out : out.replace(/\.png$/, '-' + (list[i].startsWith('eye:') ? 'eye' + i : list[i]) + '.png');
    await page.locator('#c').screenshot({ path: file });
  }
  await browser.close();
})().catch(e => { console.error(e); process.exit(1); });
