# 海猴 12 月 28 日之前的交付与待复验项

- **nuke1226 · [贴地辐射尘霾](../../../工作经验/lessons/2026-12-27-fallout-ground.md)**　海猴 integrate-fallout-ground-20261227@c20b2f241bfa 沿 c9ddbca69，7 个云着色器已推登记。TK-017 hot_shader rainroom08dust 两图已审，9/9。已随 425c27416dbe 安装。前景水面接缝仍待远景线排查。
- **rivers · [雨雾与远景恢复](../tasks/2026-12-27-rainroom.md)**　integrate-rainroom-20261227@ae90697ed929，已推登记并装入海猴，已通知相关会话。保留原协议和插帧附件。待玩家确认实际听感和长航程表现，密集区块超限、区外海面拼接另查。
- **limb1227 / Codex** [S50 战斗](../tasks/2026-12-27-s50-combat.md) 海猴，C:/Users/3k9s/CodexBuilds/limb1227，feature-s50-combat-1227，基于导演 5abdb5035，机枪、蝎尾、载具与跳杀联调。

- **director1227 / Codex** [导演 v2](../tasks/2026-12-27-director.md) 海猴，D:/CodexBuilds/director1227，integrate-director-20261227@4fa83fa1b5a8 已装，含 507008a08979 和 fcd61d8c0c2d。已通知 limb1227。[工具与示例](../../../tools/director/README.md)。待完整光影环境、多人和重载实飞复验。

- **guard-50 · [客户端性能104](../tasks/2026-12-26-perf104.md)**　integrate-giant94-20261224@b380df1a9356 含 9ede92be4、9adbe05ab，基线 e71866ee2。采样、地图、HUD、上传和客户端查询已联编验证，已合入 c3a72bb90e55，待实飞。
- **rivers · [河岸与阴雨](../tasks/2026-12-26-rivers.md)** 新版中大雨 ae3ed715fb1f 已随 d37f4543fa4f 装入海猴。待实机检查雾距、河段与林缘。
- **limb1227 / Codex** [机械肢、S50 和仿生作战部队](../tasks/2026-12-27-limb-bio.md) fix-s50-activation-20261227@fcd61d8c0c2d 已合入 764e2cf78c47，随 4fa83fa1b5a8 装入海猴。隔离世界通过巡视、接敌、起跳、滑翔、追抓和撤回，待机与追抓爪尖跨度 10.63 / 35.01 格。抓牢、抛掷及完整图形环境待验。
- **nuke1226 · 面具外观**　[FM12](../tasks/2026-12-26-nuke-fallout.md) 已装，新外观 `feature-mask-concept-20261227@9ee360a10ce9` 及精修 5124d49bf086 已装。复核玩家与步兵穿戴、远近层级和光影。

## 先前发布记录

- **12-27 11:05 · 暴雨精修与残骸 106**　rivers 安装 cedf377851dd，CE6DDA54，前后 148/148。旧 8BEDBDAD 已备，保留独立插帧附件与 FC7C05E5 对照配置。rainfinish15 四机位 14 张原图和 50 项检查通过。
- **12-27 10:35 · 导演原生联验**　director1227 安装 c1c79d4f4360，8BEDBDAD，前后 146/146，旧 0501233F 已备。双机与 S50、原生断件和殉爆，air02 和 ground05 通过。
- **12-27 23:00 · [M18 烟雾](../tasks/2026-12-27-m18-rain.md)**　rivers 合包 555b3f45e56e / E63BE06F 已装，旧 F9A84C68 已备。TK-017 m18final02 四天气和水面 16 图、[日报](../tasks/2026-12-27-rear-daily.md) dispatch03、[四联装](../tasks/2026-12-27-quad-cbc.md) quadcbc01 通过。campaign 31、四联装需双端同版。

**12-28 09:58 · 地面**　groundiff 安装 194ba37db6c1 / F9939EB5，含城市巡逻、T6、日报与性能 110。

**12-28 11:06 · 海上 FOB 与电台**　guard-50 安装 6fb1e57da86a / 89C55696，旧 F9939EB5 已备。factory07-flow03、sea03 和 radio69-release1 验过，radionet 23。余项见任务卡。

**12-28 11:59 · [1.0.0-alpha](docs/ai/tasks/2026-12-28-alpha.md)**　guard-50 安装 212d4f67d0f9 / 1E42AA68，已备 89C55696。清单 213/213，单实例 radio69-alpha01 进入世界，保留上游 Mixin 警告记录。

**12-28 13:27 · [装甲冲阵](docs/ai/tasks/2026-12-28-assault.md)**　guard-50 安装 integrate-flow-1228@eb7b039891ed / 6E919501，含 d3219e315aac、954c7c7b2c9e。旧 8F50926F 已备份，TK-017 平地干壕 N54 双向三车实弹，清单 217/217。
