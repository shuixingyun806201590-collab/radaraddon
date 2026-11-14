# VB-1 大号谢尔曼 VVSS 重型履带（新方块，配 0.75 半径大端轮）

- 状态：做完（`feat/track-bigend`，叠在 VV-3 上），未合整合线；编译通过（全源码 javac，改动文件 0 错），运行待验
- 来源：用户 11-11「那个大轮是之前说的 0.75 半径的轮？如果是这样还得做一个更大的悬挂和负重轮」→ 选「一组跨 4 格」「另做新方块」
- 执行 / 审查：协调会话（Claude Opus 5.5）；用户「不需要太多审查 / 测试」→ 编译 + 关键回归 + 先给用户看 3D
- 基线：`feat/track-bigend@14b6e80d`（VV-3 托带轮按需画）
- 部署：不部署；合入后由 Grok 4.6 构建
- 不许碰：已有 Registry ID / NBT 键（只新增 ID `track_heavy_vvss_big`，不加 NBT 键、不加包）

## 1 设计
- 新方块 `radaraddon:track_heavy_vvss_big`：`TrackStyle.VVSS_BIG`，种类 = 重型；`TrackBlock.vvss()` 对两种 VVSS 都 true（物理同 VVSS：整排强制平衡肘、不做液气、没侧裙），`vvssBig()` 区分。
- 画法：小号 VVSS（支架 / 两臂 / 托带轮支臂 / 托带轮 / 辐条轮）在侧视平面（y、z）整体放大 `VVB_S` = 16 / 9.2 ≈ 1.739（x 不放大，履带宽度不变）：
  两只大负重轮正好在格界上（组内车头格 z +8、+40），支架在 +24，大负重轮半径 9.57 px（底边贴物理轮底：轮心比物理轮心高 2.57）。
- 自带负重轮下移 `VVB_DROP` 24 px（托带轮顶仍在方块顶下面；整条履带约 2.8 格高、1.8 格挂在方块下面）。
- 分组：物理照旧每格一个负重轮、VVSS 两两配对（`vvRange`）；画面上相邻两对 = 一大组（组头 = 第一格画整组：大支架 + 两臂 + 两只大轮 + 托带轮），
  两只大轮的高 = 各自那对两格减震的平均；凑不成大组剩下的一对 / 一格照小号 VVSS 画（随总下移）。
- 环带：每格负重轮圆不变（物理 / 下段不变）；大组不往外挪（`ws` 0），托带轮圆换成大组的（组中心后 `VVB_ROLLER_DZ`、放大的高 / 半径）；
  画出来的轮子（履带板让开）换成两只大轮。托带轮仍按上段压不压画（VV-3）。
- 打坏的负重轮：大组照旧按两格平均画，不歪（简化）。
- 扫描后加的（`animcheck --vvb`）：大组的一对在环带里两格都按这对的平均高（同画出来的大轮；不然一对两格一高一低时下段折太急、板互碰 0.76）；
  大号方箱上角倒角 `VVB_BOX_CH` 2.3（小号尺寸）、不画沙色顶板（上段从第一组托带轮斜着下到低的大端轮时擦支架前上角 0.8 → 0）。

## 2 文件
`TrackStyle.VVSS_BIG` / `TrackBlock.vvssBig()`（`vvss()` 两种都 true）/ `TrackPose`（`VVB_*`、`vvbLead`、`vvb`）/ `TrackLoop`（`OPT_VVB`、大托带轮、
一对平均高、`drawnWheels(…, vvbUs)`）/ `TrackBones`（`vvb_*` 7 根骨骼，`of(…, vvb, vvBig)`）/ `TrackBlockEntity`（`vvssBigBlock`、`gearDrop`、`loopOpts`、
`vvbLead`）/ `client/TrackRenderer`（组头格 `vvbPose`）/ `RadarAddonMod`（新方块 + 物品 + 方块实体）/ `MixinPartialBlockDamageManager` / 语言；
`art/track/{geometry,build,animcheck}.py`（`vvss_big_parts` 把小号整组放大、`vvb_pose`、`check_vvb`）、`preview/template.html`（「大号 VVSS」按钮）；
测试 `test_track_assets`（资源、TrackBones / JS 姿态、环带 + 整排履带板 Java = Python = JS）。

## 3 验证
- `animcheck.py --vvb`：6 / 10 格 × 两头大 / 小端轮 × 端轮偏移 × 减震（含组内满摆 / 下垂）× 相位 × 左右，0 穿模 0 闪烁；两臂远端离大轮轴 ≈ 1e-14 px。
- Java = Python = JS：大组骨骼（含托带轮不画、再加下移、左右）、160 排大号的环长 + 每块履带板（最大差 1e-13）、托带轮显隐。
- 运行待验：放一排 4k + 2 格配两头大端轮看三大组；扳手调端轮高看托带轮显隐。
