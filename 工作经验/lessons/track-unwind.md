# 断带链条：一处断 = 一整条链，横向每销 ≤ 3°，画面不抽，不粘轮

- 状态：离线仿真过（TR-5 C R4；倒车过坎 / 急转堆垛的链头见卡）；游戏待验
- 适用范围：`TrackUnwind`、`TrackChainLayer`、`client/TrackUnwindView`；2026-10-30
- 检索词：断带 链条 断成几节 悬空 叠板 交叉 U 形 侧弯 折回 堆高 坑 自由端 瞬移 抽一下 端轮没了 粘轮 滚落
- 来源：[TR-5](../../docs/ai/tasks/2026-10-29-tracks-tr5.md) C 段 R2–R4；`test_track_sim.py` 的 `unwind*_ / *Gone_` 每帧门、`cling`

## 根因
- 断成几节：三份各摆各的再平滑；U / 交叉：每销容 24° 侧转；越堆越高：倒退折回再叠 Z 字。
- R3 抽一下：断头摆 ↔ 贴环带一刀切；`overSpan` 按半个板宽圆量；Verlet 端头压平一 tick 翻 130°。
- R4 粘轮：链头过了端轮顶仍按环带随车拖着转（没东西拉着也贴轮）。

## 修复与反例
- 有效：挂着那截 = 锚沿地面路径躺 → U 底兜开 → 上凸包拉到 D；铺向夹 ±3°；D 往回过锚才折回铺。
- 有效（R4 滚落 `curl`）：起点 = 那一刻画面上的销；之后每点往"从锚起摊开 + 端轮圆往外滚"的位置挪、一 tick ≤ 3 m/s × dt；方向跟锚那块（折回时顺着已铺那几块的销，转弯不横跨）；锚比 D 低 0.15 m 以上不滚、顺 `path` 躺；落定后按画面上的销一块块铺（相邻共用销，拖动不错开）。
- 无效（R4）：从 D 折回再滚（锚 → D → 下段 U 叠板）；按弧长渐变（长度变 → 板沿线滑 0.4 m）；抬的量按"差多少"抹坡（台阶处整段飘 0.26 m）；墙边按前后点查地（坑壁变斜坡）；锚那块直接算支承（起步一 tick 抬一层）。
- R5：锚那块只在斜着（> 0.3 rad，倒车搭上坎那块）时、只给折回头一块算支承；链头吊在支承边按协调口径 `hangTail`（≥ 60°、长 < 落差、不互插）算挂着。`revKerb` 余 3 门根因见卡，未定论。

## 验证
`test_track_sim.py --tr5 --verbose`；`TR5_SNAP=<标签>_<种类>_<侧>` 打每帧板位；`jumpRel` = 挪的 / max(0.15, 2 vd + 0.2)；`cling` 关掉滚落时 4–7 块。

## 定位
`TrackUnwind.curlStart/curlShape/curlBase/layAlong/layoutPiece/pieceSl/swing`、`test_track_sim.py` 的 `chainFrame/viewStep/clingStep`。
