# 海猴当前交接

[合线清单](docs/ai/MERGE-QUEUE.md) · [部署记录](docs/ai/deploy-log.md) · [历史交接与未结验收项](docs/ai/archive/2026-12-27-handoff.md)

## 活跃任务

- 对地攻击 AI / Codex，D:/CodexBuilds/lmur1229，海猴 integrate-optics-20261228@27c5219e27ad。航线、投弹、机动台和测试已推登记并通知 cannon。编译和 GA 343 项通过，临时模拟 JDAM 1689≤1750 米。按用户要求保留 R6 缺依赖及直升机 12 项历史失败。待统包，未部署或实飞。

- 高空战役 AI / Codex，D:/CodexBuilds/lmur1229，海猴 integrate-optics-20261228，范围 VsTerrainAhead 与 CampaignFlightRuntime，7b78aeb57984 已推登记并通知 cannon 统包，编译及离线通过，待合线，未部署或实飞。

- **cm31229 · [近距离格斗导弹三型](docs/ai/tasks/2026-12-29-close3.md)**　Codex，D:/CodexBuilds/cm31229，海猴 integrate-optics-20261228@dc8f0f8f3eaa 含 e1206fa26b9d，88／主协议 390，251 包。初版 23 组通过，前翼后掠及薄尖已修，封装及单实例 TK-017 九图已复验。交 guard-50 统包，未覆盖。

- **lmur1229 · [产品 305](docs/ai/tasks/2026-12-29-lmur.md)**　Codex 在 D:/CodexBuilds/lmur1229，integrate-optics-20261228。单挂/四联、红外/电视与头瞄已接入，按用户意见移除尾翼双突出件。TK-017 单世界 13 图通过，交统包，未部署。

- **aammed1229 · [中距主动双型](docs/ai/tasks/2026-12-29-aam-med.md)**　Codex 在 D:/CodexBuilds/aammed1229，海猴 integrate-optics-20261228@baa7a0dd316a。83/87，主通道 389，251 包。四档、单世界 10 图通过，交 guard-50 合线，未部署。

- **optics28 · [观瞄与跟飞](docs/ai/tasks/2026-12-28-optics.md)**　Codex，D:/CodexBuilds/radar-optics-1226，海猴 integrate-optics-20261228 基于 987fb6c5ef49，B/T、激光与弹效 be4a1e53a0a1 含 4b2cf889cf3e。两轮 TK-017 已验，底栏 TOF 去重已编译和回归。交 guard-50 合包，未部署。

- **[红外五档](docs/ai/tasks/2026-12-29-irtiers.md)**　Codex，D:/CodexBuilds/irtiers1229，integrate-optics-20261228。38dd797a5414，14 组回归通过，交统包，未部署。

- 海猴武直与 RTS · Codex 70a83 · integrate-heli-rts-1228 · D:/CodexBuilds/heli-rts1228 · [任务卡](docs/ai/tasks/2026-12-28-heli-rts.md) · 基线 987fb6c5ef49，接口先行，本轮不覆盖。
- **rivers · [v6 远景壳](docs/ai/tasks/2026-12-28-far-shell.md)**　海猴 feature-v6-shell-1228 基于 987fb6c5ef49。负责 §5.3、§5.4 的作战载具损伤、目标和通用壳，独立 farshell 与 far_shell 通道。后勤另负责 §5.2，不部署。
- **hall07 · 第三册**　integrate-factory-1228 基于 987fb6c5ef49，工厂产线、物流出货口、补给层与美术，和后勤通过 FactoryLink 对接。交主线组包，见 [工厂](docs/ai/tasks/2026-12-28-factory07.md)。

- **limb1227 · T6**　海猴 integrate-bionic-t6-1227，C:/Users/3k9s/CodexBuilds/limb1227，基于 953bcb618。限仿生军团、徽章、巡逻编制与 S50 联动，已合 dd6f4d82d011、3c2e705ad917 和性能 110 第二轮，交 groundiff 本轮统包。见 [T6](docs/ai/tasks/2026-12-27-bionic-t6.md)。

- **dispatch · [后方日报像素图版](docs/ai/tasks/2026-12-27-rear-daily.md)**　Codex，C:/Users/3k9s/CodexBuilds/nuke1226，integrate-dispatch-20261227 基于 953bcb618b8c。仅 Dispatch 图片、排版、归档图号、印刷脚本与回归。无协议变更，待实测后交统一合线。

- **groundiff1227 · [地面敌我识别](docs/ai/tasks/2026-12-27-ground-iff.md)**　Codex，D:/CodexBuilds/groundiff1227，海猴 integrate-ground-iff-1227。地面 IFF、战壕机动、殉爆、城市巡逻，合日报、性能110、T6。987fb6c5ef49 复查 700 m 进入与错峰，第二班未到，追加集结及路肩修正后复验。1228 新项目另轮。

- **guard-50 · [性能110](docs/ai/tasks/2026-12-27-perf110.md)**　接续实装 555b3f45e56e，三车履带、远景调色和分配。保留 630 秒标记。
- **guard-50 · [性能109](docs/ai/tasks/2026-12-27-perf109.md)**　0edf3f982099 随 555b3f45e56e / E63BE06F 实装。TK-017 三车近景与颜色峰值未达标。X2 保留，已设单次回采，待原机 CSV。 保留独立 continuity 8E6B4C52 与 EE5EA1C6。

- **director1227 · V5 返工**　db298836e6a7 随 555b3f45e56e 已安装，炮塔姿态材质、弹轴与步兵远显待实拍。[任务卡](docs/ai/tasks/2026-12-27-director-v3.md)。保留 V4 原件 83050CD8。

- **limb1227 · S50 机枪**　三挺机枪各 200 格，ef7b43b27d85 已安装。23/23 离线专项，游戏内效果待验。

- **guard-50 · [装甲和插帧108](docs/ai/tasks/2026-12-27-frame108.md)**　integrate-frame108-20261227@c7ac7617f73c 含 d2712f2ba，12:40 已安装 F9A84C68，前后 152/152，TK-017 坦克与 S50 三轮通过。用户恢复 Vulkan + X2，关闭超分，保留独立 continuity 8E6B4C52、配置 EE5EA1C6，取代 106 临时对照。待 RTX 高压验证。池已释放。

- **guard-50 · [测试池让路](工作经验/tech/TK-017-real-game-test-in-container.md)**　integrate-playguard107-20261227，基于 8740a76a5，[记录](docs/ai/tasks/2026-12-27-playguard107.md)。仅工具 d739ca45ff26，WSL 玩家在线时让路，20 项模拟通过。保留 FC7C05E5，不接主包。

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

1. **12-27 23:00 · [M18 烟雾](docs/ai/tasks/2026-12-27-m18-rain.md)**　rivers 合包 555b3f45e56e / E63BE06F 已装，旧 F9A84C68 已备。TK-017 m18final02 四天气和水面 16 图、[日报](docs/ai/tasks/2026-12-27-rear-daily.md) dispatch03、[四联装](docs/ai/tasks/2026-12-27-quad-cbc.md) quadcbc01 通过。campaign 31、四联装需双端同版。
2. **12-27 11:05 · 暴雨精修与残骸 106**　rivers 安装 cedf377851dd，CE6DDA54，前后 148/148。旧 8BEDBDAD 已备，保留独立插帧附件与 FC7C05E5 对照配置。rainfinish15 四机位 14 张原图和 50 项检查通过。
3. **12-27 10:35 · 导演原生联验**　director1227 安装 c1c79d4f4360，8BEDBDAD，前后 146/146，旧 0501233F 已备。双机与 S50、原生断件和殉爆，air02 和 ground05 通过。
