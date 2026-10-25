# 全部 PR 整合构建（2026-10-25）

- owner：Claude（会话 determined-merkle-30c4cf）；分支 `integrate/all-prs-20261025`；用户要求“先整合一个所有 PR 更新的版本”，只上 GitHub，不部署三包。
- 基线 `origin/release/0.1.2-20261021`（已含 PR #12 PFM 世界生成修复）。

## 合入
| 来源 | 方式 | 说明 |
|---|---|---|
| PR #10 绝对破坏半径 | merge | 无冲突 |
| PR #11 WR-1 扳手调 Fleet 小发射架 | merge | 无冲突 |
| `integrate-20261014`（GA-3…GA-6、HA-1、TR-1、FV-80） | merge | 交接冲突：两边条目都留 |
| PR #13 旧面包挂载尺寸 | merge | 无冲突 |
| PR #8 带货托盘 | merge | 发行线已含该方块；语言文件取发行线，合并后无净变化 |
| PR #9 机载雷达自锁/AESA/串台（已合进 main） | cherry-pick 4 提交 | main 落后发行线 827 提交，只摘提交 |

- 冲突处理：`SensorScanOps.trackingQuery` 补 `ownIds/procGain/multiPrf`；`ExistingBlockEntities` 保留发行线 `playerShip`（先认座椅）+ PR #9 的 `shipContaining/standsOn`；`RadarQuery` 两边字段都留。
- 合并后编译错：发行线 `AirborneRadarBlockEntity.inLockRange` 引用了 PR #9 删掉的 7000 m 常量，改为 `lockRange()`（AESA 4500 / 机械 2700），WSO 交接上锁距离随之缩短。
- `test_airborne_self_exclusion.py` 补拷 `debug/TickOccupancyProbe`、`DebugProbe`（发行线 SensorCore 依赖）。
- 未纳入：#1/#2/#3（10-14 旧 main/审查线）、#6（仅文档，目标 main）。

## 验证
- 替身：破坏 6213、掉落 6、入口门禁 54、机载自排除 22 通过。
- 构建：`reobfJar --offline` + `sealCores` 成功（`build/abs/build-all.log`），f/r/p.dat 在、Work 类不在；jar `early-warning-0.1.2.jar` 67,130,761 字节，SHA256 `0be23568…50f3`（源码提交 `5864ad48`）。
- 网络：无注册/通道变化；`SetHudCuesPacket` ID 上限 3→8（编码写计数，双端同 jar 即可）。
- 运行待验：全部合入内容均未进游戏；未部署三包。
