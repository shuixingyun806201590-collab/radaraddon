// LIMB-4: the approved hinge look (art/limb/preview/hinge.html @4aff4b53, user 11-17 「基本满意了」) as data for the game: the
// preview's own part definitions (helpers .. rodParts) evaluated as they are, no three.js. Writes, per hinge kind, every
// body's boxes (px in the preview's frame: pivot at the cell centre (8, 8, 8), +y toward the child, +z forward, pin along x)
// and the rig numbers the pose needs (pins, lever, cylinder lengths). The players' blocks are left out.
//   node tools/ai/limb/hinge_art_export.mjs [out.json]      (default: stdout)
import { readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..', '..');
const html = readFileSync(join(root, 'art/limb/preview/hinge.html'), 'utf8');
const from = html.indexOf('// regular octagon = union of 4 equal bars');
const to = html.indexOf('// ---------- scenes:');
if (from < 0 || to < 0) throw new Error('hinge.html: part definitions not found');
const src = html.slice(from, to);
const api = new Function(src + '\nreturn { CFG, LAYER, YAWCYL, YAWBARREL, YAWROD, yawCyls, partsBase, partsParent, partsFork, partsLink, partsLever, barrelParts, rodParts, oct };')();

const keep = els => els.filter(e => e.m !== 'block').map(e => {
  const o = { f: e.f.map(v => +v.toFixed(4)), t: e.t.map(v => +v.toFixed(4)), m: e.m, n: e.n || '' };
  if (e.r) o.r = { axis: e.r.axis, a: e.r.a, o: e.r.o.map(v => +v.toFixed(4)) };
  if (e.flat) o.flat = true;   // a round part: plain faces
  return o;
});
const out = { source: 'art/limb/preview/hinge.html', layer: api.LAYER, kinds: {} };
for (const key of Object.keys(api.CFG)) {
  // the game's kinds: std and (R3h, 1x1) wide; the first 1x1x4 wide-angle design (its bucket linkage) is the preview's only
  const c = api.CFG[key], wide = !!c.big;
  if (c.big) continue;
  const k = {
    cfg: c,
    parent: keep(api.partsParent(c)), fork: keep(api.partsFork(c, wide)), link: keep(api.partsLink(c)),
    lever: keep(api.partsLever(c)),
    barrel: { '-1': keep(api.barrelParts(c.barrel, -1)), '1': keep(api.barrelParts(c.barrel, 1)) },
    rod: { '-1': keep(api.rodParts(c.rod, -1)), '1': keep(api.rodParts(c.rod, 1)) },
  };
  if (c.yaw) {
    k.yawCyl = api.yawCyls(c);
    k.yawBarrel = keep(api.oct('y', 8, 8 + api.YAWBARREL, 8, 8, 1.0, 'barrel', 'ybarrel'));
    k.yawRod = keep(api.oct('y', 8, 8 + api.YAWROD, 8, 8, 0.55, 'rod', 'yrod'));
    k.yawRodLen = api.YAWROD;
  }
  out.kinds[key] = k;
}
// fixed blocks (no joint): the leg's base (user 11-18)
out.fixed = { base: keep(api.partsBase()) };
const text = JSON.stringify(out, null, 1) + '\n';
if (process.argv[2]) writeFileSync(process.argv[2], text); else process.stdout.write(text);
