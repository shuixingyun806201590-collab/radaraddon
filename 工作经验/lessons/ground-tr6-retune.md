# 地面 AI 坦克（GV-7）：履带物理一变，GV-4 对局台互撞 / 墙后不开火——AI 侧对轨迹的脆弱性

- 状态：离线台（16 个起点抖动种子）已验证；游戏内未验
- 适用范围：`ai/ground/GroundNavBridge`、`GroundDriver`、`ai/ground/nav/GroundLocal`/`GroundNavPilot`、`ai/ground/tac/GroundPlanner`/`GroundFirePos`；2026-10-29
- 检索词：GV-7 TR-6 coast spool holdLow stopClear boxGap touchFloor 起点抖动 混沌 atPosRadius 最近射程 盲开
- 来源：[GV-7 卡](../../docs/ai/tasks/2026-10-29-gv7-tr6-retune.md)、`tools/ai/test_ground_tac.py`（`*_j*` 场景）

## 事实与根因
- 逐项关 TR-5/6 新物理定位：只有 `TrackGearbox.coast`（刹车时供油回落、松刹 35 % 功率起）起作用；`GroundModel` 辨识不变。
- 它只是把混沌的对局台推到别的轨迹，暴露 AI 缺陷：GV-1 停车点模式（到达后停准 / 终点 10 m）不避车且带陈旧终点；"贴着"的友车只看中心距（倒车转弯车角转进去，且只查 0.4 s 采样点）；慢判据按指令比、被 1 档调速器误判卡住；射击位落进 60 m 最近射程 / 停在墙角盲点、重搜选回同一点。
- 基线起点抖 ±0.3 m：6/10 互撞（5–722 拍）。单条轨迹过门不说明安全。

## 修复与无效尝试
- `GroundDriveIntent.stopClear`（线段扫掠检查）不通不交停车点模式；到达后停车点 > 3 m 刹停；贴着友车中心距规则 + 盒间隙底线 0.15 m + 采样点间 4 分点；慢判据参考按 `GroundModel.accel` 爬升；射击位推到 `rangeMin+4`、到位须能开火、无视线重搜排除原点。
- 无效：只修一处看单轨迹；"间隙必须变大"替换中心距（独道桥让路车倒不出）；直接丢掉近射程候选（墙后候选清空）。
- 履带侧遗留：`coast` 不推进 `holdLow`（停车 16 s 后仍有 1.85 s 降档保持），交履带会话。

## 下次如何验证
`test_ground_tac.py`（含 `tac_platoon4_march_j1/j5/j10`、`tac_cover_1_j4`）；改物理后另跑多种子起点抖动（`GroundTacBench` 的 `Scen.jitter`）。
