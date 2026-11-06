# 地面 AI：城镇里 AI 对 AI 长时间不开火（GV-20）

- 状态：离线台架已验（54 场镜像对战 + test_ground_tac）；游戏内未验
- 适用范围：`GroundPlanner`（换位 / 受伤隐蔽）、`GroundFirePos.preferRangeMax`、`nav/GroundRouteFollower`（终点限速）；2026-11-05
- 检索词：mir_urban 对峙 空档 quietMax 换位 后退 受伤 隐蔽 车体掩蔽 hurtHideMax scootKeepRange 终点 限速 0 僵住 BREAK
- 来源：[GV-20 卡](../../docs/ai/tasks/2026-11-05-gv20-road-city-driving.md)

## 事实与根因
- 换位打分偏向 300 m：200 m 互射后两车各退 30 m 绕到街角，互相丢失，搜 45 s。
- 25 % 血只肯从车体掩蔽位再战，城镇里没有这种位置 → 一直躲。
- 跟线器限速剖面按投影进度读：冲过 15 m 撤退路线的弯、停在终点旁 8 m → 投影在终点、限速 0，不算到达也不偏航重规划 → BREAK 僵 40 s（GV-INT"按到终点直线距离放行"被 d = 0 项盖掉）。

## 修复与无效尝试
- 有效（训练集城镇 18 场：平均最长空档 34.3 → 19.9 s，超 25 s 5 → 1 场，无结果 1 → 0）：`scootKeepRange` 换位偏好距离不超过当前；`hurtHideMax` 140（不被压制、在 reengageHp 之上时躲 7 s 后任意射击位）；剖面从 max(剩余弧长, 到终点直线) 折算的进度读。三项各关一项都变差。
- 无效：隐蔽上限 100（s3 64 s）/ 300（3 场超）；只看单个种子调参会乱跳——用训练集。
- 剩余：s8 77 s（对方射速未知按被压制继续躲，GV-18 为困难敌炮保留）。
- 坑：GV-17"友车旁也绕圈"变异体的编队重叠在 12 个抖动种子里都显不出 → 改由单元检查 `weave_not_beside_mate` 抓。

## 下次如何验证
tac 台架 `--train` 跑 `mir_*_{s,x}1..9` 看 quietMax；`test_ground_tac`（`mir_urban_s3 / s5` 门 + 3 个变异体）。

## 定位入口
`GroundPlanner.plan / hurtNow / hide`、`GroundFirePos.search`、`GroundRouteFollower.update`、`GroundTacBench`（`-Dtac.trace`、`quietFrom`）。
