# PL-008 FC-2 火控席第二期：手动跟踪 / 打击结果 / 火控画面 / 用接线选火控

- 状态：待审
- 来源：[PL-008](../plans/PL-008-diy-radar-console-20261029.md) 第二期；用户 10-30"第二期"（回答"先合线验第一期还是继续第二期"）
- 执行：Claude 云会话；审查：主会话 Claude
- 基线：`feat/pl008-fc1-fire-control@232bc2dc`｜分支：`feat/pl008-fc2-manual-track`（推送即交付，不合线、不开 PR、不部署）
- 相关技术卡：[TK-007](../../../工作经验/tech/TK-007-radar-console.md) §20（FC-1）、§21（本卡登记）
- 不许碰：火控雷达锁定后的自动跟踪 / 制导 / 发射规则；主通道包与协议；Registry ID

## 1 目标与玩家可见结果
1. **手动跟踪**（SAM Simulator 式）：手动开关接通且火控未锁定时，操纵杆 / 手轮的速率带火控天线转方位、仰角，旋钮 / 推子调距离门；目标落进波门（±4°、距离 ±6 %）亮"波门有目标"，按 LOCK 捕获该目标转自动跟踪。
2. **打击结果**：剩余飞行时间（数码管）、命中 / 未命中（字牌亮 3 s）。
3. **火控画面**：新视频口 `out.video_fc`，CRT 画绑定火控的方位–仰角画面（波门十字、锁定目标）。
4. **用接线选火控**：`ext.fc_sel` 序号 0 = 最近、1 = 次近……（同船 48 格内）。

## 2 设计（已实现，详见 TK-007 §21）
- 核心背面 4..15 格（左面 ext 已满）：IN `ext.fc_man`(B)、`ext.fc_az_rate`/`ext.fc_el_rate`(N −1..1)、`ext.fc_gate`(N 0..1)、`ext.fc_sel`(N 0..7)；OUT `ext.fc_ttg`(N s)、`ext.fc_hit`/`ext.fc_miss`(B 3 s)、`ext.fc_in_gate`(B)、`ext.fc_az`/`ext.fc_el`(N)、`out.video_fc`(V=5)。
- 包 7 追加火控席段（绑定火控坐标、手动方位 / 仰角 / 门、标志），console 协议 5 → 6。
- 纯几何在 `ConsoleFireControlPorts`（`steer/aimOf/inGate/pickInGate`），世界读写在 `ConsoleFireControl`。

## 3 验收（不许删改）
- `test_console_fc.py` 扩展：速率积分 / 仰角夹限 / 方位环绕、罗盘角换算、波门内外与挑选、手动时 LOCK 捕获波门目标且非手动走标记目标、未接线不动火控、选火控序号、TTG / 命中 / 未命中脉冲窗口、包 7 火控席段编解码与坏包拒收；`--mutate` 全杀；`--old` 失败。
- 其余 `test_console*.py` 全过；`workspace.py check` 0；javac 替代法改动文件 0 错。
- 游戏内（运行待验）：手动模式拉杆天线跟着转、画面十字跟着动；目标进门灯亮按 LOCK 锁上；发射后 TTG 递减、命中 / 未命中字牌；两台火控时序号切换。

## 4 结果
- **编译通过（替代法）**：真 Forge 47.2.0 类路径 javac，基线 5811 = 本分支 5811，改动 / 新增文件（含 `TrackingRadarBlockEntity`、`FcrStrikeTracker`、`FcScopePainter`）0 错。
- **替身通过**：`test_console_fc` 85 项、`--mutate` 9/9、`--old` EXPECTED-FAIL；12 个 `test_console*.py` 全过；`test_fcr_weapon_split` 95、`test_iff_registry`、`test_airborne_ant`、`test_ai_radar_evade`、`test_vls_gps_heading` 过；`test_ew09_c10` 在基线同样失败（既有）。
- **已知限制**：碟只有方位一个转轴（Create 轴承），手动"仰角"是逻辑波门，天线不会抬头；火控画面无回波幅度 / 杂波；预览图里火控画面那块 CRT 是占位画面（游戏里由 `FcScopePainter` 画）。
- **运行待验**：第 3 段游戏内各项。
- 效果图：`art/radar_console/a3/fire_control_front.png`（4 列）、`fire_control_desk.png`、`fire_control_back.png`。
