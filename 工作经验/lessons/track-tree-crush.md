# 履带碾树：撞树被挡 / 半截树干悬空 / 林子推不动 / 倒树插在地里

- 状态：离线 + 容器真客户端台架已验（Forge 47.2.0，无 VS）；VS 坦克实机待验
- 适用范围：`vehicle/tree/*`、`TrackCrushPlan.tree`、`TrackHullSampler`（巨型履带推树）；MC 1.20.1 / Forge 47；2026-11-17
- 检索词：碾树 推树 倒树 树干悬空 树冠 被挡住 粗细 2×2 林子 树枝连树 落地角 插进地 FallingTreeEntity falling_tree 多米诺
- 来源：[TC-1](../../docs/ai/tasks/2026-11-17-tc1-track-tree-crush.md)；`tools/ai/test_track_tree.py`、`tools/ai/tree-tests/TreeRegressionProbe.java`、真机 `tools/ai/tree-tests/realgame/`

## 事实与根因
- 基线把树干当一列 hardness 2 的墙：树冠从树干第 3 格起贴着树干，那几层"墙厚"按树叶算成 3 层 → 20 t 3 m/s 撞 5 格细橡树**被挡住**；
  6 m/s 拆 3 格原木（一列封顶 4 格 / 船顶），**上面 2 格树干 + 整个树冠悬空**（`TreeRegressionProbe --against` 基线：4 项 3 项失败）。
- 林子里大橡树的枝会搭到邻树树干上（26 邻接连成一块）：按整块量粗细 = 几棵树根之和 > 4 → "too_thick"，真机 3 格间距林子 40 t 10 m/s 的车 1–3 棵就被挡死。
- 落地按全部格（含树叶）判：树冠前下沿先碰地，平地上树停在约 50° 斜插着（离线 F2：50.1°）。

## 修复与无效尝试
- 树走单独判定（`TreeScan` 认整棵 + `TreeFell` 按粗细^1.5 × 树干格数算能量），不当墙；推不倒就当被顶住，**绝不拆半截树干**。
- 连成一块时每格树干归最近的扎根树根簇（多源广度优先，扎根格按坐标排序分簇 → 同样远的树枝格归属与从哪棵撞进来无关），只取被撞那棵。
- 落地只用树干采样格判（树叶软，压扁）：平地 90.6°。
- 树叶按原版距离属性分给最近的树（d ≤ distance 才算这棵）：相邻树冠不被一起带走。
- 拿掉方块：外表面 `UPDATE_ALL`（RD-3：不通知邻格的树冠永不凋落），内部 `UPDATE_CLIENTS|UPDATE_KNOWN_SHAPE`。
- 性能（用户要"确认优化"）：分项计时查到结算那一 tick 逐格查战利品表 2.5 ms / 棵（几棵同 tick → 40–54 ms 尖峰）→ 倒的过程中分摊算、只存内存；
  每 tick 预算从 12000 格收到 1500 格 / 4 棵；p95 21.1 → 19.2、最大 54 → 39 ms（容器噪声大，只比同一轮）。
- 审查返修：原版树叶距离属性对任何原木都算 1 → 只靠"有天然树叶"会把贴树冠的原木栅栏 / 木屋当树（巨型档整段栅栏放倒）→ 加树根层实心紧凑条件。
  一边拆一边通知邻居时，贴地树干先拆、可可果被原版先掉一次，快照又掉一次（真机 8 个 → 12 颗）→ 先整棵静默拿掉再通知外表面（8 颗）。
  推不倒的冷却不能包括"太慢 / 能量不够"，否则换重车 / 加速也推不动（真机车道 B 被 cooling 挡死）。
- 无效：只看 `#logs` 26 邻接不分树根（林子里连成一片）；按全部格判落地（插地 50°）。

## 下次如何验证
1. `python tools/ai/test_track_tree.py`（全过；`--against <基线根>` 看回归探针在旧代码上失败）。
2. `test_track_crush.py`、`test_track_giant_terrain.py` 不退。
3. 真机：`RG=… bash tools/ai/tree-tests/realgame/build.sh.txt && RG=… bash tools/ai/tree-tests/realgame/run.sh.txt`，看 `game/tree-test.log` 的 PASS/FAIL 与 PERF 行。

## 定位入口
`TreeScan.scan`（1b 树根簇归属）、`TreeFell.decide/direction/pivot`、`TreeFallSim`（角度表 / `hits`）、`TrackCrushPlan.tree`、`TreeFellService.start`、`FallingTreeEntity.settle`。
