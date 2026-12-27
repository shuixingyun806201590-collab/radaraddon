# 海猴当前交接

[合线清单](docs/ai/MERGE-QUEUE.md) · [部署记录](docs/ai/deploy-log.md) · [历史交接与未结验收项](docs/ai/archive/2026-12-27-handoff.md)

## 活跃任务

- **guard-50 · [原生退出对照与残骸106](docs/ai/tasks/2026-12-27-frame106.md)**　integrate-frame106-20261227@b5c48bef5f3e 含 746e125c9、实装 c1c79d4f4360。修正 168 格车体快照超限，573 项离线断言通过，已随 rivers 统一安装 cedf377851dd / CE6DDA54，复查 148/148。用户选择暂时 OPENGL、插帧 OFF、跳过 Vulkan 初始化，海猴配置 FC7C05E5，请保留；原 DFD5D1A1 已备。实际 NVIDIA 回归待验。

- **guard-50 · [插帧105](docs/ai/tasks/2026-12-27-frame105.md) / [TK-017](工作经验/tech/TK-017-real-game-test-in-container.md)**　integrate-frame105-20261227，07:49 已单独安装 bb99646c11a0 的 continuity 6B6BC096，旧件已备。910833369939 含测试池多阶段探针与异常收尾，模拟 16 项通过。待 NVIDIA 实机与真游戏审图。主包由 rivers 负责。
- **director1227 · [原生联验](docs/ai/tasks/2026-12-27-director-native.md)** integrate-director-20261227@c1c79d4f4360 含 425c27416dbe，混合双机、S50 机枪与步态、原生断件和殉爆回放。TK-017 air02、ground05 通过。10:35 仅海猴已装 8BEDBDAD，146/146，已通知合线。
- **rivers · [分层雨幕与水纹](docs/ai/tasks/2026-12-27-rainveil.md)**　integrate-rainveil-20261227@425c27416dbe，已推登记并安装海猴。TK-017 六机位和双时钟审计通过，已通知合线。区外远景海面拼接另查。
- **nuke1226 · 辐射氛围精修**　integrate-fallout-ground-20261227，近场云雾、FalloutSky、NukeFalloutClient 与世界滤镜 adb349c6e98e 随 425c27416dbe 已装。雨幕与贴地尘霾共同复核通过。

- **nuke1226 · [贴地辐射尘霾](工作经验/lessons/2026-12-27-fallout-ground.md)**　海猴 integrate-fallout-ground-20261227@c20b2f241bfa 沿 c9ddbca69，7 个云着色器已推登记。TK-017 hot_shader rainroom08dust 两图已审，9/9。已随 425c27416dbe 安装。前景水面接缝仍待远景线排查。
- **rivers · [雨雾与远景恢复](docs/ai/tasks/2026-12-27-rainroom.md)**　integrate-rainroom-20261227@ae90697ed929，已推登记并装入海猴，已通知相关会话。保留原协议和插帧附件。待玩家确认实际听感和长航程表现，密集区块超限、区外海面拼接另查。
- **limb1227 / Codex** [S50 战斗](docs/ai/tasks/2026-12-27-s50-combat.md) 海猴，C:/Users/3k9s/CodexBuilds/limb1227，feature-s50-combat-1227，基于导演 5abdb5035，机枪、蝎尾、载具与跳杀联调。

- **director1227 / Codex** [导演 v2](docs/ai/tasks/2026-12-27-director.md) 海猴，D:/CodexBuilds/director1227，integrate-director-20261227@4fa83fa1b5a8 已装，含 507008a08979 和 fcd61d8c0c2d。已通知 limb1227。[工具与示例](tools/director/README.md)。待完整光影环境、多人和重载实飞复验。

- **guard-50 · [客户端性能104](docs/ai/tasks/2026-12-26-perf104.md)**　integrate-giant94-20261224@b380df1a9356 含 9ede92be4、9adbe05ab，基线 e71866ee2。采样、地图、HUD、上传和客户端查询已联编验证，已合入 c3a72bb90e55，待实飞。
- **rivers · [河岸与阴雨](docs/ai/tasks/2026-12-26-rivers.md)** 新版中大雨 ae3ed715fb1f 已随 d37f4543fa4f 装入海猴。待实机检查雾距、河段与林缘。
- **limb1227 / Codex** [机械肢、S50 和仿生作战部队](docs/ai/tasks/2026-12-27-limb-bio.md) fix-s50-activation-20261227@fcd61d8c0c2d 已合入 764e2cf78c47，随 4fa83fa1b5a8 装入海猴。隔离世界通过巡视、接敌、起跳、滑翔、追抓和撤回，待机与追抓爪尖跨度 10.63 / 35.01 格。抓牢、抛掷及完整图形环境待验。
- **nuke1226 · 面具外观**　[FM12](docs/ai/tasks/2026-12-26-nuke-fallout.md) 已装，新外观 `feature-mask-concept-20261227@9ee360a10ce9` 及精修 5124d49bf086 已装。复核玩家与步兵穿戴、远近层级和光影。
- **实机回归**　[核爆与防化](docs/ai/tasks/2026-12-26-nuke-fallout.md)待验灰区、守军恢复与 Xaero 显示。[战地简报](docs/ai/tasks/2026-12-26-field-dispatch.md)、[行动卷宗](docs/ai/tasks/2026-12-26-ops07.md)、[研发蓝图](docs/ai/tasks/2026-12-26-tech07.md)按卡核对入口、领取与存档。已安装不代表实机通过。

## 最近 3 条结果

1. **12-27 09:37 · 雨幕、穿云与贴地尘霾**　rivers 安装 425c27416dbe，0501233F，前后 145/145。含 31124c0a7、c20b2f241bfa、adb349c6e98e 和上版 ae90697ed929。旧 9DEF304A 已备，独立插帧与配置未动。rainveil12 的 32 张原图、106 项检查和六机位审图通过。池已退出。
2. **12-27 08:29 · 雨雾与远景**　rivers 安装 ae90697ed929，9DEF304A，前后 142/142。含 218c101cb99b、f3a8413a87b3、7fb9ecb37db5、910833369939。87A1BA2D 已备，独立 6B6BC096 未动。TK-017 五组 32 图，96% 模拟 125.34 秒无紧急降级、无空绘制窗口。池已退出。
3. **12-27 04:28 · 导演与 S50**　director1227 安装 4fa83fa1b5a8，479A53FD，清单前后 136/136，12C2B4F4 已备。隔离 Forge 录制 63.5 秒，零丢弃。取消、完成后恢复 8/8，已导出带原生音效的 1080p 无字幕短片。无待覆盖项。 **12-27 04:03 · S50 尾爪隔离验证**　limb1227 实测 fcd61d8c0c2d，整队召唤、5 友军、巡视、跳杀和追抓、撤回通过，追抓时爪尖在船体坐标内跨度 35.01 格。已随导演合包。
