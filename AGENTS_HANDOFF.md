# 海猴当前交接

[合线清单](docs/ai/MERGE-QUEUE.md) · [部署记录](docs/ai/deploy-log.md) · [历史交接与未结验收项](docs/ai/archive/2026-12-27-handoff.md)

## 活跃任务

- **limb1227 / Codex** [触手、斜装和猎杀蛛程序](docs/ai/tasks/2026-12-27-limb-bio.md)，海猴 `feature-limb-bio-20261227@4f93f6754fa6` 已入 `integrate-rivers-20261226@c3a72bb90e55`，129/129。limb_drive 19 双端一致。18 组专项通过，待游戏退出由 rivers 统一封包安装。等用户 VMOD 后再按坦克流程转换。

- **guard-50 · 客户端性能 104**　`integrate-giant94-20261224` 的 `combat80/merged` 工作树从 `1c8889a4d` 开始排查内存、渲染提交和 CPU。按本地卡 `docs/ai/tasks/2026-12-26-perf104.md` 对照采样验证 P0–P2。未验改动留在本机，下一轮先核对 FM12 实装和并行提交。
- **rivers · 下轮统一组包与安装**　`integrate-rivers-20261226` 将从 `970366ce5` 接续。按本地卡 `docs/ai/tasks/2026-12-26-rivers.md` 验证城市 V56 河岸、大陆 V8 植被、阴雨与核霾混色。组包前核对 guard-50、nuke1226 的登记，避免并行覆盖。
- **nuke1226 · 面具外观**　[FM12](docs/ai/tasks/2026-12-26-nuke-fallout.md) 已装，新外观 `feature-mask-concept-20261227@9ee360a10ce9` 及精修 5124d49bf086 已由 rivers 接入，待统一安装。复核玩家与步兵穿戴、远近层级和光影。
- **实机回归**　[核爆与防化](docs/ai/tasks/2026-12-26-nuke-fallout.md)待验灰区、守军恢复与 Xaero 显示。[战地简报](docs/ai/tasks/2026-12-26-field-dispatch.md)、[行动卷宗](docs/ai/tasks/2026-12-26-ops07.md)、[研发蓝图](docs/ai/tasks/2026-12-26-tech07.md)按卡核对入口、领取与存档。已安装不代表实机通过。

## 最近 3 条结果

1. **12-27 00:10 · FM12 与 Xaero**　nuke1226 在海猴安装 `integrate-nuke-20261226@66ebcf71aeac`（`52855F7B`），含 `7e6a2d6e3ec2`、`94877053d7b3` 和上轮实装。覆盖前后清单分别为 123/123、122/122，已备份 `4EFBDACD`。交接提交 `970366ce5`。
2. **12-26 23:23 · [弹射和堆压力 103](docs/ai/tasks/2026-12-26-spike103.md)**　guard-50 安装 `40f939ab59e9`（`4EFBDACD`），含 `66141a9c191a` 和核爆 `2155945c534d`，campaign 29。覆盖前后 121/121、120/120。飞行堆压力仍需采样。
3. **12-26 13:17 · [内存 102 与 VS](docs/ai/tasks/2026-12-26-memory102.md)**　guard-50 安装 `e6e055beada7`（`BA14C713`），含船坞空包、槽位保护、旋风和远景 103。覆盖前后均为 113/113，实机压测待验。
