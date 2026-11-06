# CL-OWN 集束罐开罐炸到自己的载机

> 用户 11-06："集束炸弹全炸自己身上了"，附 latest.log（cfa15f25）。

- 状态：待审
- 来源：用户直接需求（RADIO 续；机型 jh17-cbu，见 [GA-8](2026-11-05-ga8-jh17-cbu.md)、[GA-8b](2026-11-06-ga8b-cbu-release-lag.md)）
- 执行：Claude（RADIO 会话）；审查：按 AGENTS-ROSTER 由集成会话指派
- 准入：推送 GitHub；容器内无 gradle（编译/实机待验）
- 基线：`feat/cbu-anti-tank@ccd663d8d`（= 整合线 + CBU-AT + GA-8b）
- 部署：本卡不部署
- 相关：[TK-012 本舰保护](../../../工作经验/tech/TK-012-own-ship-guard.md)（规则 3 的窄口径不动，本卡是集束罐定时开罐的单独口径）
- 不许碰：子弹（数量、散布、飞行、拆块、CBU-AT 加成）、开罐时机 / 高度、通场飞法、BreadMissileVsSafety 规则 1–6、协议、存档

## 1 证据
- 7258 `ai-combat-mass ship=224 fraction=0.220 source=cluster500_bomb`：扣的是投弹的队友机 224 自己（威力 10 = 0.22）。
- 爆炸 f328b273 在 187.6, 137.2, −980.2，`ships=[224] shipBroken=31`：开罐爆炸拆了载机 31 块。
- 罐 1848 弹龄 12 tick 时 `ignore_hit:own_hull`、`own_ship_blast` declined：碰本舰已被忽略，问题只在 30 tick 定时开罐。

## 2 根因
- 集束罐离机 1.5 s（`ClusterHobFuze.TIMER_TICKS` 30）开罐，开罐本身是一次威力 10 的高爆：`WeaponDestruction.withEntityDamage` + `AiCombatMass.onBurst` + `splashNearbyShips` + `craterForHe`。
- 1.5 s 时罐只落了约 11 m，投弹机（加速通场 / 平飞）就在它上方 / 前方 10–20 m → 爆炸、扣血条、拆块全落在载机上。
- 本舰保护规则 3 只管"弹龄 < 60 tick 且距本舰体素 ≤ 2 格"，开罐点离体素十几米，按设计不拦。

## 3 修复（已实现）
- 新 `munitions/ClusterCarrier`（纯规则 + VS 查船）：开罐点在发射船（`launchShipId`，挂架 / AI 投放时盖章）世界包围盒外扩 `max(16, 3×威力)` 米内（500 kg 罐 30 m）= 挨着载机。
- `ClusterSubOps.openCanister` 加私有 `airburst` 参数，只有 `tickAirburst` 传 true：
  - 挨着载机：只抛撒（子弹、闪光、声音照旧），不做开罐爆炸、扣血条、溅射、弹坑；`TerminalDiag` 记 `cluster_open_carrier`。
  - 离载机远、别的船、没盖章：原样。
  - 碰撞开罐（含碰到自己船体）与弹头集束（`OrdinanceWarhead`）传 false：原样。
- 玩家自己 KG 挂架低空投集束同样受益（同一盖章）。

## 4 验收
- `tools/ai/test_cbu_anti_armor.py`（编译真实 `ClusterCarrier`）：
  - 间距 30 m（500 kg）/ 16 m（下限）；
  - 日志开罐点挨着 224 的包围盒算挨着；下方 57 m、别的船、没盖章不算；
  - 源码契约：只有 tickAirburst 传 true，爆炸 / 扣血 / 溅射 / 弹坑都在 `if (!carrier)` 之后；
  - 变异体"间距 2 m""任何船都算载机"被抓。
- `tools/ai/test_cluster_sub_ops.py`（77 项）：驱动 tickAirburst 29+1 拍——挨着载机：无爆炸、无扣血，有演出，之后 16 颗子弹照常触地；碰撞开罐挨着载机：原路径；离载机远：原开罐爆炸。
- 回归：见第 6 段。
- 游戏内检查项：
  - ① 叫 jh17-cbu 打标记点：队友机不再掉血 / 掉块，日志无 `ai-combat-mass ship=<队友机>`，有 `cluster_open_carrier`；
  - ② 地面照样每罐 16 颗子弹；
  - ③ 玩家飞机挂 KG 集束低空投：自己不掉块；
  - ④ 高空投（开罐点离飞机 > 30 m）、地面车辆打集束：开罐爆炸照旧。

## 5 自检
- [x] 已推送（见交付消息）
- [ ] 编译通过：容器无 gradle；`ClusterCarrier` 在离线台架 javac 过（替身 VS/实体 API），`VS2ReflectionHelper.getShipAABB/getShipById`、`TerminalDiag.note`、`launchShipId` 签名已核对 —— gradle/实机待验
- [x] 相关测试全跑（第 6 段）

## 6 结果
- `test_cbu_anti_armor` 18/18 + 8/8 变异体；`test_cluster_sub_ops` 77 项。
- 回归 22 个脚本（引用 `ClusterSubOps` / `BreadMissileVsSafety` 的 17 个 + `test_napalm_fx`、`test_r6_wingman`、`test_radio_r1`、`test_ai_ship_damage`、`test_ship_damage`）：20 过；`test_campaign_shell`（"shell is a 0/1 switch"）与 `test_fleet_catalog`（fleet 替身 javac 失败）在未改的 `ccd663d8d` worktree 上输出逐行相同 —— 零新增失败。
- 实机待验（第 4 段 ①~④）。

## 7 风险与未知
- 包围盒按 VS 世界 AABB：斜着的飞机盒更大，30 m 外扩之外才算"离远"。
- 目标就在载机 30 m 内（贴脸投）时，开罐那一下对目标也不炸；子弹照旧。
- 罐没盖发射船章（旧存档里飞着的罐、别的模组投放）时照旧全爆。
