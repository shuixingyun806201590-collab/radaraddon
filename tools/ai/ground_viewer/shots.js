// GV-6 验收截图：node tools/ai/ground_viewer/shots.js [输出目录]（默认 docs/ai/assets/ground_viewer/）
// 用预装的 Playwright chromium 打开 file:// 的 index.html，逐张设场景 / 时刻 / 视角后截图；页面有 JS 报错则退出码 1。
const path = require("path");
const fs = require("fs");
const {chromium} = require("playwright");

const root = path.resolve(__dirname, "../../..");
const out = path.resolve(process.argv[2] || path.join(root, "docs/ai/assets/ground_viewer"));
const url = "file://" + path.join(__dirname, "index.html");
const SHOTS = [
  {file: "flat-overview.png", w: 1280, h: 800, id: "chain:flat", t: 18, sel: 0, view: null},
  {file: "river-bridge.png", w: 1280, h: 800, id: "chain:river_bridge", t: 29.2, sel: 0, view: [96, 24, 5.5], layers: {fan: true, vcap: true}},
  {file: "platoon2.png", w: 1280, h: 800, id: "chain:chain_platoon2", t: 13.5, sel: 1, view: [24, 66, 6], layers: {fan: true}},
  {file: "mobile-400.png", w: 400, h: 860, id: "chain:river_bridge", t: 29.2, sel: 0, view: [96, 24, 3.2], mobile: true},
];

(async () => {
  fs.mkdirSync(out, {recursive: true});
  const browser = await chromium.launch();
  const errors = [];
  for (const s of SHOTS) {
    const page = await browser.newPage({viewport: {width: s.w, height: s.h}, deviceScaleFactor: s.mobile ? 2 : 1, isMobile: !!s.mobile, hasTouch: !!s.mobile});
    page.on("pageerror", e => errors.push(`${s.file}: ${e.message}`));
    page.on("console", m => { if (m.type() === "error") errors.push(`${s.file}: console ${m.text()}`); });
    await page.goto(url);
    await page.waitForFunction(() => window.gv && window.gv.list().length > 0);
    await page.evaluate(s => {
      localStorage.clear();
      gv.load(s.id);
      for (const k in (s.layers || {})) gv.layer(k, s.layers[k]);
      gv.seek(s.t);
      gv.select(s.sel);
      if (s.view) gv.view(s.view[0], s.view[1], s.view[2]); else gv.fit();
    }, s);
    await page.waitForTimeout(250);
    await page.screenshot({path: path.join(out, s.file), fullPage: !!s.mobile});
    const st = await page.evaluate(() => gv.state());
    console.log(`${s.file}: ${st.id} t=${st.t.toFixed(2)} 选中 #${st.sel}`);
    await page.close();
  }
  // 自检：GV-4 扩展字段（tac / targets / fan）读到就画；字段缺失的最小回放不报错
  {
    const page = await browser.newPage({viewport: {width: 1280, height: 800}});
    page.on("pageerror", e => errors.push(`selftest: ${e.message}`));
    await page.goto(url);
    await page.waitForFunction(() => window.gv && window.gv.list().length > 0);
    await page.evaluate(() => {
      const src = JSON.parse(JSON.stringify(window.GV_REPLAYS.find(x => x.id === "chain:crossing").data));
      src.scenario = "gv4_fields_selftest";
      src.frames.forEach((f, k) => {
        f.targets = [[150, 20], {x: 170, z: 100}];
        f.tac = f.v.map((v, i) => ({target: i ? [170, 100] : [150, 20], los: k % 40 < 30, turret: Math.atan2(150 - v[0], 20 - v[1]), fire: k % 20 === 0, ammo: 40 - (k >> 4)}));
        f.fan = f.v.map(v => [[[v[0], v[1]], [v[0] + 10, v[1] + 3]], {pts: [[v[0], v[1]], [v[0] + 10, v[1] - 3]], ok: false}]);
      });
      gv.load(gv.add(src));
      gv.layer("fan", true);
      for (let t = 0; t < 40; t += 1.3) gv.seek(t);
      gv.load(gv.add({format: "radaraddon-ground-nav-replay-1", map: {x0: 0, z0: 0, w: 4, h: 3, classRows: ["1x4", "2x4"], heightRows: ["64x4"]},
        frames: [{t: 0, v: [[1, 1, 64, 0, 0, 0, "idle", 0, 0]]}, {t: 1, v: [[2, 1, 64, 0.5, 1, 1, "route", 1, 0.01]], tac: [null], drv: ["bad"]}]}, "minimal"));
      gv.seek(0.5);
      gv.load(gv.add({format: "radaraddon-ground-nav-replay-1", map: {x0: 0, z0: 0, w: 2, h: 2}, frames: []}, "empty"));
    });
    await page.evaluate(() => gv.load("file:gv4_fields_selftest"));
    await page.evaluate(() => { gv.seek(14); gv.select(0); gv.layer("fan", true); gv.view(150, 50, 3); });
    await page.waitForTimeout(200);
    await page.screenshot({path: path.join(out, "gv4-fields-selftest.png")});
    console.log("selftest: GV-4 字段 / 最小回放 / 空回放");
    await page.close();
  }
  await browser.close();
  if (errors.length) { console.error("页面报错:\n" + errors.join("\n")); process.exit(1); }
  console.log("写出 " + out);
})();
