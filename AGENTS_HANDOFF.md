# 海猴当前交接

[合线清单](docs/ai/MERGE-QUEUE.md) · [部署记录](docs/ai/deploy-log.md) · [历史交接与未结验收项](docs/ai/archive/2026-12-27-handoff.md)

## 活跃任务
- 12-29 海猴 · rivers · investigate-wet-footprint-1229 · [湿面原景测试](docs/ai/tasks/2026-12-29-wet-footprint.md) a45cec35dffb / D1FC685D 已推登记、部署，已通知主线。用户指定跳过 TK-017，待原景确认再合线。
- 12-29 海猴 · guard-50 · integrate-flow-1228 · 短按 T 和长按吊舱隔离、光电空地弹末段，范围 client/eo、craft、flight、fleet 及纯逻辑校验。
- 12-29 海猴 · guard-50 · integrate-flow-1228 · 光电挂架与离架、T 视角避障及局部热像、键位和旋翼悬停。f5d69c1aa87d 合入 f33a26cd92b9 已推登记，249/249，海猴安装 30061873，备份见部署记录。下一挂架改句号，预指改小键盘小数点。悬停仿真 27 组通过，双端同包实机待验。未见其他活跃合线会话。
- 12-29 海猴 · guard-50 · integrate-flow-1228 · 工厂空战与光电配方、合入观瞄 ad132ede875f，保留雷达烧穿与导引头修正。17e05e2c090c 已装海猴 C27A4CEC，协议 390，双端同包；三组纯逻辑通过，联机待验。
- [12-29 海猴联机交界](docs/ai/tasks/2026-12-29-dh-seam.md) · integrate-flow-1228 已装 0199b1e5ce25 / A1B7F819，244/244。服端由玩家同步。


- 12-29 [VS2 机库遮雨](docs/ai/tasks/2026-12-29-shiprain.md) · integrate-shiprain-1229@1c708337f7c6 含 705e5f84dd8b，已推登记。客户端专项编译、姿态与离屏已过，实机舱室待验，交 guard-50 统包。
- **cm31229 · [近距离格斗导弹三型](docs/ai/tasks/2026-12-29-close3.md)**　Codex，D:/CodexBuilds/cm31229，海猴 integrate-optics-20261228@dc8f0f8f3eaa 含 e1206fa26b9d，88／主协议 390，251 包。初版 23 组通过，前翼后掠及薄尖已修，封装及单实例 TK-017 九图已复验。交 guard-50 统包，未覆盖。

- **lmur1229 · [产品 305](docs/ai/tasks/2026-12-29-lmur.md)**　Codex 在 D:/CodexBuilds/lmur1229，integrate-optics-20261228。单挂/四联、红外/电视与头瞄已接入，按用户意见移除尾翼双突出件。TK-017 单世界 13 图通过，交统包，未部署。

- **aammed1229 · [中距主动双型](docs/ai/tasks/2026-12-29-aam-med.md)**　Codex 在 D:/CodexBuilds/aammed1229，海猴 integrate-optics-20261228@baa7a0dd316a。83/87，主通道 389，251 包。四档、单世界 10 图通过，交 guard-50 合线，未部署。

- **optics28 · [观瞄与跟飞](docs/ai/tasks/2026-12-28-optics.md)**　Codex，D:/CodexBuilds/radar-optics-1226，海猴 integrate-optics-20261228 基于 987fb6c5ef49，B/T、激光与弹效 be4a1e53a0a1 含 4b2cf889cf3e。两轮 TK-017 已验，底栏 TOF 去重已编译和回归。交 guard-50 合包，未部署。

- **[红外五档](docs/ai/tasks/2026-12-29-irtiers.md)**　Codex，D:/CodexBuilds/irtiers1229，integrate-optics-20261228。38dd797a5414，14 组回归通过，交统包，未部署。

- 12-29 [电台航空支援与兵牌](docs/ai/tasks/2026-12-29-radio-ui.md) · integrate-radio-ui-1229，菜单、兵牌和航向盘交互。
- **[FOB COP](docs/ai/tasks/2026-12-29-fob-cop.md)** Codex，D:/CodexBuilds/fob1229 integrate-fob-cop-1229 基于 362020013，后勤状态、factory07 通道、终端与扳手，开发中。

- **survey-price1229**　Codex，D:/CodexBuilds/taxi1229，integrate-survey-price-1229，SurveyStrip 航测整单八倍、radionet 26 与边界验证。

- **vslod1229 · [VS 远景](docs/ai/tasks/2026-12-29-vslod.md)**　Codex，D:/CodexBuilds/vslod1229，integrate-vslod-1229 接 fb55a6241。仅船快照、独立通道、显示设置、代理绘制与近景交接。开发中。

- **radio-ui1229 · [电台航空支援与兵牌](docs/ai/tasks/2026-12-29-radio-ui.md)**　Codex，D:/CodexBuilds/taxi1229，integrate-radio-ui-1229，海猴 705e5f84dd8b，含 5da427fc8548。radionet 25。已推登记并通知，封存 e7513994292e，合线 236/236。玩家在线，TK-017 未启动，待七图、统包与双端同步。

- **survey1229 · [航线侦察](docs/ai/tasks/2026-12-29-survey.md)**　Codex，D:/CodexBuilds/taxi1229，integrate-survey-1229，海猴 5da427fc8548，含 f7e4c457fa50。radionet 24。已推登记并通知，封存 634590beaafe，合线 235/235。玩家在线，TK-017 未启动，待三图验收、统包与同包重启。

- **taxi1229 · [分级着陆](docs/ai/tasks/2026-12-29-impact.md)**　Codex，integrate-taxi-1229，D:/CodexBuilds/taxi1229，海猴 f7e4c457fa50 含 dc529308b。已推登记并通知，integrate-flow-1228 已合入。接地 60、坠机 18 项通过，封存 d39c17d5baf9。玩家在线未覆盖，待统包与实机验证。

- **taxi1229 · [起落架滑行](docs/ai/tasks/2026-12-29-taxi.md)**　Codex，D:/CodexBuilds/taxi1229，integrate-taxi-1229 基于 b80472325。65c7037b6453 已推登记，guard-50 已合。catapult 3，专项 88 项及 521 项回归通过，玩家在线未覆盖。

- **rivers · [湿地、远景交界与 3D 云雨](docs/ai/tasks/2026-12-29-wet-mesh.md)**　integrate-wet-mesh-1229@cf3d25992d90 已登记，含 guard-50 的 de57f0134。9 源联编、离屏与纹理生命周期检查通过。玩家在线，实机对照及安装交 guard-50。

- **guard-50 · [后勤登陆与对地升级](docs/ai/tasks/2026-12-29-shore.md)**　海猴 03:40:40 已覆盖 integrate-flow-1228@fcecd3c30a23 / DC34950D，含 673ba731a77e、e5aa95ae22a4、桥头堡与道路缓冲复用。前后 228/228，旧 B92C2FB4 已备。40 人交火、道路和九项专项见任务卡，桥头堡只做离线校验。专服另需同包。

- **rivers · [光影深度](docs/ai/tasks/2026-12-28-pack-depth.md) 与 [体积暴雨](docs/ai/tasks/2026-12-29-rain-depth.md)**　海猴 integrate-atmos-depth-1228@e5aa95ae22a4 五组 160 张通过本轮重点核验，已入 fcecd3c30a23。内置高空冷块直边、海面零星黑点、急速入雨细亮缝待跟进。

- **rivers · [远景大气与四包兼容](docs/ai/tasks/2026-12-28-atmosphere.md)**　海猴 integrate-atmosphere-1228 沿 3305d19d7、a2d60db6d3ea，含奇观。18:42:13 已装 cda016664920 / B92C2FB4，前后 223/223，原 A8E74B3F 已备。TK-017 五组 75 图与旧 Photon 对照 15 图，双槽已空。未改配置，外部包需按[设置](docs/ai/SHADER-PACKS.md)关闭包内云。俯视海面接缝旧版同样可见，见卡。

- **guard-50 · 火箭 CCIP 与 T 视角**　integrate-flow-1228 沿 3e099d30c289。未发射时按下一挂架预瞄，缺地形用虚线 EST，选中非制导火箭与自由落体弹时机头接管鼠标。12:45:43 已按用户要求覆盖海猴 954c7c7b2c9e / 8F50926F，前后 215/215。旧包 1E42AA68 备于 D:/CodexBuilds/flow1228-test/sight/backup-212d4f67d0f9-1E42AA68/。火箭路径、挂架 24 项、离线落点与 100 轮输入切换通过。原进程 16876 未关，双视角与实际飞行待重启验证。

- **guard-50 · 呼叫电台**　integrate-flow-1228 接 67558b661c80。战区侦察与日报按主世界换日更新，移除手动刷新，保留告警、号外和签收。大厅与日报 10 组离线回归、24,000 刻客户端模拟通过。已随 954c7c7b2c9e 覆盖。

- **guard-50 · [海猴 1.0.0-alpha](docs/ai/tasks/2026-12-28-alpha.md)**　integrate-flow-1228。正式合线接 6fb1e57da86a 和交接 2a9fdfa42392，含武直 047a9525148d、外海 3c297ec7b3af、OKB-07 4223058b46f2、双军团 d01b0ab7ffd7。已装 212d4f67d0f9 / 1E42AA68，协议未变。

- **guard-50 · [海上 FOB、电台库存与极速测试](docs/ai/tasks/2026-12-28-sea-support.md)**　integrate-flow-1228 接 [前期合流](docs/ai/tasks/2026-12-28-flow1228.md) c4aab271e665。含登陆 5cc8c42aea73、队包 db0b058b8270、空支 3c0ecd94fc81，radionet 23。原包 6fb1e57da86a 已含在本次发布中。
- 1228 各组保留 [后勤](docs/ai/tasks/2026-12-28-logistics.md)、[观瞄](docs/ai/tasks/2026-12-28-optics.md)、[武直 RTS](docs/ai/tasks/2026-12-28-heli-rts.md)、[v6 壳](docs/ai/tasks/2026-12-28-far-shell.md)、[工厂](docs/ai/tasks/2026-12-28-factory07.md)。已合武直 8fe16af010f6、观瞄 be4a1e53、远景 5f6300ac3032、驻防 5b184454、后勤 247b927e。

- **limb1227 · T6**　海猴 integrate-bionic-t6-1227，C:/Users/3k9s/CodexBuilds/limb1227，基于 953bcb618。限仿生军团、徽章、巡逻编制与 S50 联动，已合 dd6f4d82d011、3c2e705ad917 和性能 110 第二轮，交 groundiff 本轮统包。见 [T6](docs/ai/tasks/2026-12-27-bionic-t6.md)。

- **dispatch · [后方日报像素图版](docs/ai/tasks/2026-12-27-rear-daily.md)**　3c2e705ad917，42 张档案照与 2 张生成插图，移除图注。TK-017 dispatch44 随机翻 11 期、十版实机通过。已交 groundiff1227 统一部署。

- **groundiff1227 · [地面敌我识别](docs/ai/tasks/2026-12-27-ground-iff.md)**　Codex，D:/CodexBuilds/groundiff1227，海猴 integrate-ground-iff-1227。地面 IFF、战壕机动、殉爆、城市巡逻，合日报、性能110、T6。7ec27ae5e35c 定位领车着地异常，已验错峰、读档损伤、补给和易主，追加着地复核再验。1228 新项目另轮。

- **guard-50 · [性能111](docs/ai/tasks/2026-12-28-perf111.md)**　integrate-perf109-20261227 接 987fb6c5ef49，续查近景履带和颜色提交、FramePulse。仅自有客户端代码与测试。
- **guard-50 · [性能110](docs/ai/tasks/2026-12-27-perf110.md)**　8e9ca3da17b6 随 fae87310d7f9 复测，详见三车与运动记录。近景最慢帧及分配仍有差距。交 ground-iff 统包。
- **guard-50 · [性能109](docs/ai/tasks/2026-12-27-perf109.md)**　0edf3f982099 随 555b3f45e56e / E63BE06F 实装。TK-017 三车近景与颜色峰值未达标。X2 保留，已设单次回采，待原机 CSV。 保留独立 continuity 8E6B4C52 与 EE5EA1C6。
- **perf1228 · [飞行内存与采样](docs/ai/tasks/2026-12-28-flight1228.md)**　Codex，D:/CodexBuilds/perf1228，海猴 integrate-flight-memory-1228@9b01767567bb，基于 987fb6c5ef49。地表缓存、堆压力、区块分配与渲染热点。十项离线检查通过，交 guard-50 统一合线，未覆盖，实机待验。

- **director1227 · V5 返工**　db298836e6a7 随 555b3f45e56e 已安装，炮塔姿态材质、弹轴与步兵远显待实拍。[任务卡](docs/ai/tasks/2026-12-27-director-v3.md)。保留 V4 原件 83050CD8。

- **limb1227 · S50 机枪**　三挺机枪各 200 格，ef7b43b27d85 已安装。23/23 离线专项，游戏内效果待验。

- **guard-50 · [装甲和插帧108](docs/ai/tasks/2026-12-27-frame108.md)**　integrate-frame108-20261227@c7ac7617f73c 含 d2712f2ba，12:40 已安装 F9A84C68，前后 152/152，TK-017 坦克与 S50 三轮通过。用户恢复 Vulkan + X2，关闭超分，保留独立 continuity 8E6B4C52、配置 EE5EA1C6，取代 106 临时对照。待 RTX 高压验证。池已释放。

- **guard-50 · [测试池让路](工作经验/tech/TK-017-real-game-test-in-container.md)**　integrate-playguard107-20261227，基于 8740a76a5，[记录](docs/ai/tasks/2026-12-27-playguard107.md)。仅工具 d739ca45ff26，WSL 玩家在线时让路，20 项模拟通过。保留 FC7C05E5，不接主包。

- [已交付与待复验](docs/ai/archive/2026-12-28-handoff-prior.md)　核尘与面具、河岸与远景、机械肢和 S50、导演 v2、性能 104。
- **实机回归**　[核爆与防化](docs/ai/tasks/2026-12-26-nuke-fallout.md)待验灰区、守军恢复与 Xaero 显示。[战地简报](docs/ai/tasks/2026-12-26-field-dispatch.md)、[行动卷宗](docs/ai/tasks/2026-12-26-ops07.md)、[研发蓝图](docs/ai/tasks/2026-12-26-tech07.md)按卡核对入口、领取与存档。已安装不代表实机通过。

## 最近 3 条结果

1. **12-28 18:06 · [导弹平滑与道路预算](docs/ai/tasks/2026-12-28-flight-smooth.md)**　guard-50 已装 integrate-flow-1228@a2d60db6d3ea / A8E74B3F，前后 222/222，旧 AA12A12F 已备。专服强制回退 1,200 刻 300.48 ms，联机旁观四段已验。单人高帧率待真机，远端未更新。
2. **12-28 17:07 · [联机海面](docs/ai/tasks/2026-12-28-water-colour.md)**　guard-50 安装 integrate-flow-1228@07d0c363a534 / AA12A12F，含 [战役雷达与 IFF](docs/ai/tasks/2026-12-28-sam-iff.md) 2f8bba5e9、奇观 d1e3135bf3a4，旧 F9400D4E 已备。专服电子战 15 项、海面联机回执通过。远程服未改。
3. **12-28 14:22 · [专服地形诊断](docs/ai/tasks/2026-12-28-mp-sea.md)**　guard-50 安装 integrate-flow-1228@aed58a6e6a48 / 90CA513B，沿 eb7b039891ed，旧 6E919501 已备。两种专服预设和 V9 重启通过，清单 218/218。远程服未改。
