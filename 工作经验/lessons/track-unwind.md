# 断带链条：一处断 = 一整条链，横向每销 ≤ 3°，画面不抽

- 状态：离线仿真过（TR-5 C R3；倒车过坎 / 打掉端轮那一下见卡）；游戏待验
- 适用范围：`TrackUnwind`、`TrackChainLayer`、`client/TrackUnwindView`；2026-10-29
- 检索词：断带 链条 断成几节 悬空 叠板 交叉 U 形 侧弯 折回 堆高 坑 自由端 瞬移 抽一下 端轮没了
- 来源：[TR-5](../../docs/ai/tasks/2026-10-29-tracks-tr5.md) C 段 R2 / R3；`test_track_sim.py` 的 `unwind*_ / *Gone_` 每帧门

## 根因
- 断成几节：车上 / 挂着 / 铺下三份各摆各的再平滑；U / 交叉：每销容 24° 侧转（真履带 2–4°/节）；越堆越高：倒退折回再叠 Z 字。
- R3 抽一下：断头摆 ↔ 贴环带按长短差一刀切；`overSpan` 按半个板宽圆量（铺下一块前误抬 D 7.7 px）；Verlet 端头压平一 tick 翻 130°。

## 修复与反例
- 有效：挂着那截 = 锚沿地面路径躺 → U 底兜开 → 上凸包拉到 D，车上那截从 D 按同一弧长排销；铺向夹 ±3°；D 往回过锚才折回铺。
- 有效（R3）：断头混合权只随挂点连续变；`overSpan` 按挂着那块脚印；坑里 U 用 `dShift` 挪 D 不抬板；折回压板头一遍才许抬端轮弧上的销。
- 有效（端轮没了）：同一发断 → 那头几块整段落地；铺着才打掉 → D 改在最外一个轮子外侧（`pieceSl`，存的 owed 不改），掉下来的链铺开。
- 无效：两头各拖；强制折回；`ground` 里锚坡（互插）；抬 U 底（松开跳 0.4）；折叠垂挂 / 剩下整段平铺（瞬移 3–4 m）；按画面位置冻结（竖板塌成缝）。

## 验证
`test_track_sim.py --tr5 --verbose`；`TR5_SNAP=<标签>_<种类>_<侧>` 打每帧板位；`jumpRel` = 挪的 / max(0.15, 2 vd + 0.2)。

## 定位
`TrackUnwind.layoutPiece/overSpan/dShift/pieceSl/pile/tails/path`、`test_track_sim.py` 的 `chainFrame/viewStep`。
