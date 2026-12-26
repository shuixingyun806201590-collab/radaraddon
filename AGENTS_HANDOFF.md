# 海猴当前交接

[合线清单](docs/ai/MERGE-QUEUE.md) · [部署记录](docs/ai/deploy-log.md) · [历史交接与未结验收项](docs/ai/archive/2026-12-27-handoff.md)

## 活跃任务

- **guard-50 · [客户端性能104](docs/ai/tasks/2026-12-26-perf104.md)**　integrate-giant94-20261224@b380df1a9356 含 9ede92be4、9adbe05ab，基线 e71866ee2。采样、地图、HUD、上传和客户端查询已联编验证，已合入 c3a72bb90e55，待实飞。
- **rivers · [河岸与阴雨](docs/ai/tasks/2026-12-26-rivers.md)**　`integrate-rivers-20261226` 已安装首版，待实机验证雾距、河段与林缘。新增音效 `ae3ed715fb1f` 中雨 16 秒、大雨 18 秒交 limb1227 一并组包。
- **limb1227 / Codex** [触手、斜装和猎杀蛛程序](docs/ai/tasks/2026-12-27-limb-bio.md)，海猴 feature-limb-bio-20261227，接 537427cca。负责 limb、音效、专项测试，limb_drive 19。4f93f6754fa6 已装，后续 S50 与下一轮合线由 limb1227 接续。
- **nuke1226 · 面具外观**　[FM12](docs/ai/tasks/2026-12-26-nuke-fallout.md) 已装，新外观 `feature-mask-concept-20261227@9ee360a10ce9` 及精修 5124d49bf086 已装。复核玩家与步兵穿戴、远近层级和光影。
- **实机回归**　[核爆与防化](docs/ai/tasks/2026-12-26-nuke-fallout.md)待验灰区、守军恢复与 Xaero 显示。[战地简报](docs/ai/tasks/2026-12-26-field-dispatch.md)、[行动卷宗](docs/ai/tasks/2026-12-26-ops07.md)、[研发蓝图](docs/ai/tasks/2026-12-26-tech07.md)按卡核对入口、领取与存档。已安装不代表实机通过。

## 最近 3 条结果

1. **12-27 01:46 · 河岸与阴雨**　rivers 已安装 `c3a72bb90e55`（`FE303BC0`），含 507e2a658584、5124d49bf086、ac4b37aa52be、4f93f6754fa6。limb_drive 19 双端一致，清单前 129/129 后 128/128，旧 52855F7B 已备。未留覆盖任务。
2. **12-27 00:10 · FM12 与 Xaero**　nuke1226 在海猴安装 `integrate-nuke-20261226@66ebcf71aeac`（`52855F7B`），含 `7e6a2d6e3ec2`、`94877053d7b3` 和上轮实装。覆盖前后清单分别为 123/123、122/122，已备份 `4EFBDACD`。交接提交 `970366ce5`。
3. **12-26 23:23 · [弹射和堆压力 103](docs/ai/tasks/2026-12-26-spike103.md)**　guard-50 安装 `40f939ab59e9`（`4EFBDACD`），含 `66141a9c191a` 和核爆 `2155945c534d`，campaign 29。覆盖前后 121/121、120/120。飞行堆压力仍需采样。
