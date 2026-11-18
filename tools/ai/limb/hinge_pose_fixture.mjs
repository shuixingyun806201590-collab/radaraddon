// LIMB-4: reference poses of the approved hinge (art/limb/preview/hinge.html) from the preview's OWN hingeRig() / pose()
// run on real three.js r128 (the version the preview loads) - the in-game LimbHingePose must give the same body matrices.
// One-time / on change of the preview: npm install three@0.128.0 somewhere, then
//   THREE_JS=<that>/node_modules/three/build/three.js node tools/ai/limb/hinge_pose_fixture.mjs > tools/ai/limb/hinge_pose_fixture.json
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const require = createRequire(import.meta.url);
const THREE = require(process.env.THREE_JS);
const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..', '..');
const html = readFileSync(join(root, 'art/limb/preview/hinge.html'), 'utf8');
const cut = (a, b) => { const i = html.indexOf(a), j = html.indexOf(b); if (i < 0 || j < 0) throw new Error('marker ' + a); return html.slice(i, j); };
const defs = cut('// regular octagon = union of 4 equal bars', '// ---------- scenes:');
const rig = cut('function hingeRig(st, key)', 'function footRig(st)');
const stubs = `const build = (els, body) => { const g = new THREE.Group(); g.userData.body = body; return g; };
const floor = () => {};`;
const api = new Function('THREE', stubs + defs + rig + '\nreturn { hingeRig, pose, CFG };')(THREE);

const st = { sc: new THREE.Scene(), cam: { position: { set() {} } }, ctl: { target: { set() {} } } };
const POSES = { std: [[0, 0], [45, 0], [-60, 10], [90, -20], [-90, 20], [30, 15], [-30, -12], [75, 5]],
  wide: [[0, 0], [-45, 0], [-60, 10], [-90, -20], [-122, 0], [-130, 20], [-30, 15], [-110, -12]] };
const out = { source: 'art/limb/preview/hinge.html', three: THREE.REVISION, units: 'blocks from the pivot, preview frame', kinds: {} };
for (const key of ['std', 'wide']) {
  const r = api.hingeRig(st, key);
  // the crank's group: on the link, or (v14, flipped) on the fork - the group turned by phi0
  const phi0 = r.c.phi0 * Math.PI / 180;
  const lever = [...r.yaw.children, ...r.pitch.children].find(g => g !== r.pitch && g.type === 'Group' && Math.abs(g.rotation.x - phi0) < 1e-12);
  const bodies = { P: r.root, F: r.yaw, L: r.pitch, LEVER: lever,
    BARREL_L: r.cyl[0].barrel, ROD_L: r.cyl[0].rod, BARREL_R: r.cyl[1].barrel, ROD_R: r.cyl[1].rod };
  r.ycyl.forEach((y, i) => { bodies['YB' + i] = y.barrel; bodies['YR' + i] = y.rod; });
  const poses = [];
  for (const [p, y] of POSES[key]) {
    const len = api.pose(r, p, y);
    r.root.updateMatrixWorld(true);
    const m = {};
    for (const [k, g] of Object.entries(bodies)) m[k] = g.matrixWorld.elements.map(v => +v.toFixed(9));
    poses.push({ pitch: p, yaw: y, cylLen: +len.toFixed(9), m });
  }
  out.kinds[key] = { poses };
}
process.stdout.write(JSON.stringify(out, null, 1) + '\n');
