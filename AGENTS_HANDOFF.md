# 海猴当前交接

[合线清单](docs/ai/MERGE-QUEUE.md) · [部署记录](docs/ai/deploy-log.md) · [历史交接与未结验收项](docs/ai/archive/2026-12-27-handoff.md)

## 活跃任务
- [12-30 机载航炮](docs/ai/tasks/2026-12-30-cannon.md) · Codex · D:/CodexBuilds/cannon1230，feature/cannon-20mm-1230@d38eb74d8f3d 六档特效、三包 PCM。海猴 integrate-cannon-1230@903761f32e13 保留雨面，已装 50638AB9，269/269，已通知 guard-50。TK-017 通过，seat_cannon v4 双端同步。飞行与多人待验。
- 12-30 海猴 · guard-50 · integrate-flow-1228 在 flow1228 负责原生主炮与座椅两期、火控、视觉与音效。单实例验收后统一备份覆盖。
- 12-30 海猴 · guard-50 · integrate-flow-1228 · [战线四层遭遇](docs/ai/tasks/2026-12-30-encounters.md) 涉战役、瞄具只读接入与独立音效。功能 fa4c9a88b、1619b0c29 已离线验证，合入同轮航炮后推送，随坦克统包。
- 12-29 海猴 · guard-50 · integrate-flow-1228@e807c146aae7 光电重捕、离架轴向与短按 T 圆弧运镜。已装 integrate-haihou-orbit-1229@b3b656a677fb / C9CDA65A，254/254，未跑 TK-017。合包单独保留 a45cec35dffb 雨天试验，雨效待确认再回主线。
- 12-29 海猴 · rivers · investigate-wet-footprint-1229 · 湿面连续覆盖、顶面法线与草地亮度。用户指定跳过 TK-017，退出后备份并安装独立测试包，待原景确认再合线。
- guard-50 · [交接与待验](docs/ai/archive/2026-12-29-flow.md) 原机高帧、火箭双视角仍待实机。服务端由玩家同步。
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

- **rivers · [光影深度](docs/ai/tasks/2026-12-28-pack-depth.md) 与 [体积暴雨](docs/ai/tasks/2026-12-29-rain-depth.md)**　海猴 integrate-atmos-depth-1228@e5aa95ae22a4 五组 160 张通过本轮重点核验，已入 fcecd3c30a23。内置高空冷块直边、海面零星黑点、急速入雨细亮缝待跟进。

- **rivers · [远景大气与四包兼容](docs/ai/tasks/2026-12-28-atmosphere.md)**　海猴 integrate-atmosphere-1228 沿 3305d19d7、a2d60db6d3ea，含奇观。18:42:13 已装 cda016664920 / B92C2FB4，前后 223/223，原 A8E74B3F 已备。TK-017 五组 75 图与旧 Photon 对照 15 图，双槽已空。未改配置，外部包需按[设置](docs/ai/SHADER-PACKS.md)关闭包内云。俯视海面接缝旧版同样可见，见卡。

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

- [已交付与待复验](docs/ai/archive/2026-12-28-handoff-prior.md)　核尘与面具、河岸与远景、机械肢和 S50、导演 v2、性能 104。
- **实机回归**　[核爆与防化](docs/ai/tasks/2026-12-26-nuke-fallout.md)待验灰区、守军恢复与 Xaero 显示。[战地简报](docs/ai/tasks/2026-12-26-field-dispatch.md)、[行动卷宗](docs/ai/tasks/2026-12-26-ops07.md)、[研发蓝图](docs/ai/tasks/2026-12-26-tech07.md)按卡核对入口、领取与存档。已安装不代表实机通过。

## 最近 3 条结果

1. **短按 T 与光电末段** guard-50 · integrate-flow-1228 · b1474c424、6426aece2 合入 d03c3082c482，已推登记。海猴安装 9AA3EE46，250/250。旋翼 27 组、框内裁剪、飞行内核通过，游戏待复核。
2. **键位与旋翼** f33a26cd92b9 / 30061873，已被本轮替代。
3. **科技树** 17e05e2c090c / C27A4CEC，已合入。
