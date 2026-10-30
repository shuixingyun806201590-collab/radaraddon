# 断带链条：一处断 = 一整条链，横向每销 ≤ 3°，画面不抽，不粘轮

- 状态：离线仿真过（TR-5 C R4–R9，R7 扫描未全过，余项见卡）；游戏待验
- 适用范围：`TrackUnwind`、`TrackChainLayer`、`client/TrackUnwindView`；2026-10-30
- 检索词：断带 链条 断成几节 悬空 叠板 交叉 U 形 侧弯 折回 堆高 坑 自由端 瞬移 抽一下 端轮没了 粘轮 滚落 帧数低 卡顿 插值
- 来源：[TR-5](../../docs/ai/tasks/2026-10-29-tracks-tr5.md) C 段 R2–R9；`test_track_sim.py` 的 `unwind*_ / *Gone_` 每帧门

## 根因
- 断成几节：三份各摆各的再平滑；U / 交叉：每销容 24° 侧转；越堆越高：倒退折回再叠 Z 字。
- R3 抽一下：断头摆 ↔ 贴环带一刀切；Verlet 端头压平一 tick 翻 130°。R4 粘轮：链头过了端轮顶仍随环带转。
- R9 帧数低：渲染每帧拿插值的输入现摆，但折线 / 路径 / 铺了几块一 tick 一份，摆法分支在两 tick 间切 → 滚落 20 Hz 一跳、铺下一块那帧整段弹 0.25 m。

## 修复与反例
- 有效：挂着那截 = 锚沿地面路径躺 → U 底兜开 → 上凸包拉到 D；铺向夹 ±3°；D 往回过锚才折回铺。
- R4 滚落 `curl`：起点 = 那一刻画面上的销，每点往"摊开 + 端轮圆往外滚"处挪（≤ 3 m/s）；方向跟锚那块；落定按画面的销铺。无效：从 D 折回再滚、按弧长渐变（板沿线滑 0.4 m）、抬量抹坡（台阶处飘 0.26 m）。
- R5：锚那块只在斜着（> 0.3 rad）时给折回头一块算支承；链头吊在支承边按 `hangTail` 算挂着。
- R6：悬空量端面 / 角，配 `drop`；折回抬按斜板真实上表面；摆着的断头随挂点整段平移。无效：弧上折回抬多遍。
- R7：只在一个开火时机过不算（扫 0/1/2/3/5/8 游戏 tick）。滚落抬高时竖着那列只算不在头顶上的；铺过平板按板头重算锚。
- R9：tick 时摆好记快照，每帧两份逐块插值（车上的按环带刚体插值走圆弧）；每 tick 验的门看不见帧间，按渲染器时序 60 Hz 量 `frameLump`。无效：只插值滚落折线。

## 验证
`test_track_sim.py --tr5 --verbose`；`TR5_SNAP=<标签>_<种类>_<侧>` 打每帧板位；`jumpRel` = 挪的 / max(0.15, 2 vd + 0.2)；`TR5_LIVE=1` 按旧渲染量 `frameLump`（0.10–1.2 m）。

## 定位
`TrackUnwind.curlStart/curlShape/layAlong/layoutPiece/pieceSl/swing/snapshot/render`、`test_track_sim.py` 的 `chainFrame/viewStep/clingStep/frameCont`。
