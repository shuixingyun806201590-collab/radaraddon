# 海猴当前交接

[合线清单](docs/ai/MERGE-QUEUE.md) · [部署记录](docs/ai/deploy-log.md) · [历史交接与未结验收项](docs/ai/archive/2026-12-27-handoff.md)

## 活跃任务
- cannon1230 · Codex · [坦克一期与座圈](docs/ai/tasks/2027-01-02-dual.md) eab6a61b53a1 正式包 97F10B6E 未覆盖，2a90091501c2 半格与整格座圈仅静态资源，已实拍。
- 海猴 · Codex / integrate-cannon-1230 · [双联与四联塔](docs/ai/tasks/2027-01-02-dual.md) a896b3d49824，rcws 6，包 32B02BCC 仅交付待双端实测。
- [渲染、节点与供弹](docs/ai/tasks/2027-01-01-render-perf.md) ab5e718154a6 包70206146、[履带垮塌](docs/ai/tasks/2027-01-01-track-collapse.md) 8a1bba202f39 待实测。
- [手动开伞](工作经验/lessons/2027-01-01-ejection-reserve.md) f4ebe7dd41df、[战损](工作经验/lessons/2027-01-01-native-airframes.md) 069e9bd5bfc1、[创造页](工作经验/lessons/2027-01-01-tab-snapshot.md) 11189303d1a2、[红石](工作经验/lessons/2026-12-30-cannon-contact.md) bd510d2c5d12、[电台](docs/ai/tasks/2027-01-01-daily.md) 9473699d3ce4。parachute 3 专服用户同步，复连实听实弹开伞待验。
- 4cd77948da71 已合[大陆 V9 路桥与远景](docs/ai/tasks/2027-01-01-continent-v9.md) 65ae37241505 与 [四项修复](工作经验/lessons/2027-01-01-flight-laser.md) 2230788d0605、[每日任务及电台](docs/ai/tasks/2027-01-01-daily.md) 51eb7793fc7a。主通道 394、ext 21、dh_ground 17 需双端同步，Gradle 370/370。旧包 65C20533。
- 海猴 flow1228 · Codex · integrate-event-flow-1230@57b537947d04 [干线铁路与高拱隧道](docs/ai/tasks/2027-01-01-v9-rail-fit.md) 已推登记通知，含 2c9d119462de [旧弹药、失锁与殉爆](docs/ai/tasks/2027-01-01-ammo-balance.md)，613 项过，345/345。只交包 43BDBB01，未部署，实拍延期。
- 同包 [巨舰物理](docs/ai/tasks/2027-01-01-giant.md) · [远停与缺列](docs/ai/tasks/2027-01-01-idle.md) · [机场双机与航空机炮](docs/ai/tasks/2027-01-01-aircap.md) · [履带、远景、投掷物、航空器与节点](docs/ai/tasks/2027-01-01-tracks.md)，待服验。
- 12-31 · Codex / cannon1230 · integrate-cannon-1230@0b5356e88c03 [分片快照与离场延后票务](工作经验/lessons/2026-12-31-section-cme.md) 含 c0c2ba0c28da、91f9895cf868。已推登记通知 flow1228。Gradle 223/223，SRG 12/12，成品 26D9E3BF。按用户要求只交包，未覆盖、未开服。协议不变。
- 12-31 · Codex / cannon1230 · integrate-cannon-1230@356b81d13a16 [行省与机载系列炮座](docs/ai/tasks/2026-12-31-province-mount.md) 含 805b81a89707、99460688975f、1818e11ad045。已推登记并通知 flow1228。TK-017 行省、双座 22/22 与三轴联测 4/4 已过，海猴客户端备份覆盖读回 BA578269，清单前后 303/303。mount_shift 2、seat_cannon 10 双端需同步，服务端未动。旧战区脚本三项同基线失败见卡。
- 12-31 · Codex / cannon1230 · integrate-cannon-1230@805b81a89707 [投掷物、战壕哨钟与远景动作](docs/ai/tasks/2026-12-31-field-four.md) 含 99912222263f、57f7f27609f5。已推登记并通知 flow1228。TK-017 复拍及海猴客户端备份覆盖已完成，读回 4FEA9B77，前后 302/302。ext 19 需双端同步，服务端未动。
- 12-31 · Codex / cannon1230 · integrate-cannon-1230@99912222263f [四模块联修](docs/ai/tasks/2026-12-31-field-four.md) 含 7a42dbebb0ba，已推登记并通知 flow1228。TK-017 复拍及海猴客户端备份覆盖已完成，读回 37C231FC。hitsfx 4 / seat_cannon 9 / tank 2 需双端同步，服务端未动。性能边界见卡。
- 12-31 · Codex / cannon1230 · integrate-cannon-1230@5867aa7043d7 [步兵持枪光照](docs/ai/tasks/2026-12-31-soldier-proxy.md) 含 2924ae132b6b，已推登记并通知 flow1228。实拍昼昏及遮挡通过。海猴客户端 7a42dbebb0ba 已备份覆盖，读回 DBE8B824，299/299。soldier_lod 2 需双端同步，服务端未动。
- 12-31 · Codex / cannon1230 · integrate-cannon-1230@2924ae132b6b [战斗音频与误杀文字](docs/ai/tasks/2026-12-31-battle-audio.md)。含 a782b356dbfe 和 d2dc6aed1，已推登记、通知 flow1228。09:05 海猴客户端已备份覆盖并读回 AE2D1C1F，前后 298/298。主通道 393，服务端未改，双端实机待验。
- 12-31 · guard-50 / flow1228 · integrate-event-flow-1230 · [船体步兵远景、骨骼、踏台与装甲](docs/ai/tasks/2026-12-31-field-range.md) 3185ad060ee5 含 26160f643。已推登记，续合 d1e4a70b95de，297/297，主通道 392，vessel_lod 2 / soldier_lod 1。08:52 海猴客户端已备份覆盖并读回 E91244D4，合线 a782b356dbfe。服务端未动，双端实机待验。
- 12-31 · Codex / cannon1230 · integrate-cannon-1230 基于 integrate-event-flow-1230@3185ad060ee5，含 26160f64。处理[命中反馈与短按 T 换侧](docs/ai/tasks/2026-12-31-hit-side.md)，占用命中包与主协议、战区提示、音效注册、飞控相机及键位。已随 d1e4a70b95de 合包覆盖海猴客户端。
- 12-31 · guard-50 / flow1228 · integrate-event-flow-1230 · [城市战协同九项](docs/ai/tasks/2026-12-31-tactics.md) 沿 [上轮活动与攻城](docs/ai/tasks/2026-12-30-event-flow.md)。2816a8ea769e 已推登记，含 c7b6558b556e 与 c866bab60。海猴客户端 93614D47，前后 295/295，原包已备。服务端须同步，待实机。
- 12-30 · Codex / cannon1230 · integrate-cannon-1230 [战术活动平台](docs/ai/tasks/2026-12-30-event-platform.md) ff1a841d6355 已推登记。108 项、旧入口 1573 项、隔离实机 30 项通过。21:28:29 已备份覆盖海猴客户端 1D41A131，含下列航炮、掠过与脱挂声改动。event_platform 1 联机需同步，服务器未动。
- 12-30 · Codex / cannon1230 · integrate-cannon-1230@571bac046184 七款初速与双端寿命，1d950107d0af 移除船速掠过误报并平滑远端啸叫。已推登记、通知合线，292/292，86 项通过。只做离线验证，未打包覆盖，双机实测待验。见[机载航炮](docs/ai/tasks/2026-12-30-cannon.md)与[俯冲啸叫器](docs/ai/tasks/2026-12-30-dive-siren.md)。
- 12-30 · Codex / cannon1230 · integrate-cannon-1230@9e9831e2d530 两档脱挂声增益 0.48 → 0.60，尖啸不变。用户指定只改源码，不构建、打包或覆盖。海猴仍为 b254064a9668。
- 12-30 · Codex / cannon1230 · integrate-cannon-1230@b254064a9668 已推登记，两档脱挂机械声与四档延迟起鸣。海猴 13:55:58 已覆盖 05BF034C，289/289，80 项通过。未启游戏、未同步服务端。见[音频交接](docs/ai/tasks/2026-12-30-whistle.md)。
- 12-30 · Codex / cannon1230 · integrate-cannon-1230@dab25e63be4b 已推登记，取消挂架起播。按先试听顺序交离线包 093A1BF0，288/288，79 项通过。已随 b254064a9668 覆盖。见[音频交接](docs/ai/tasks/2026-12-30-whistle.md)。
- 12-30 · Codex / cannon1230 · integrate-cannon-1230@f36194f9fa86 含座椅清音 731636cafb89 与四档航弹尖啸。海猴客户端 12:57 已覆盖 E24F10DC，287/287，77 项通过。munition 12 / ext 18 / craft_input 14，未启游戏、未同步服务器。见[音频交接](docs/ai/tasks/2026-12-30-whistle.md)。
- [气流俯冲啸叫器](docs/ai/tasks/2026-12-30-dive-siren.md) · Codex / cannon1230 · integrate-cannon-1230@fc3aa9fdfa30 已推登记，含 f773ede20467，停声低转速缓降。独立通道 dive_siren 1 需双端同步。73 项通过。12:26 已按用户新指令覆盖海猴客户端 C59EFE76，285/285。未启动、未同步服务端。
- 12-30 海猴 · guard-50 · perf-render-1230 / flow1228 · [客户端渲染](docs/ai/tasks/2026-12-30-render-perf.md) 基于 c4befb5e1，弹链与发射架、船厂索引、地物队列、云状态和光影缓存。09d1134f3179 单实例 15 图已审，未推送、未覆盖。
- 12-30 海猴 · guard-50 · [原生主炮与座椅两期](docs/ai/tasks/2026-12-30-tank-system.md) 已装 integrate-haihou-tank-1230@5b3c8d9dc0f2 / 6867795D，含 6b578e7fa073。33 项和单实例 33 图、两处补拍通过。联机需同步 tank 1，未动服务端。
- [12-30 机载航炮](docs/ai/tasks/2026-12-30-cannon.md) · Codex / cannon1230 · integrate-cannon-1230@e629ca948c46 已推登记。座舱玻璃、多桨、冷舱 I 键、枪管热色与四档穿甲，含 4b50599e0bea。craft_input 13 需要双端一致。已随 fc3aa9fdfa30 覆盖海猴客户端，未启动。
- 12-30 guard-50 · [战线四层遭遇](docs/ai/tasks/2026-12-30-encounters.md) · c42eacd3ffb8 已随武器站覆盖。
- 12-29 海猴 · guard-50 · integrate-flow-1228@e807c146aae7 光电重捕、离架轴向与短按 T 圆弧运镜。已装 integrate-haihou-orbit-1229@b3b656a677fb / C9CDA65A，254/254，未跑 TK-017。合包单独保留 a45cec35dffb 雨天试验，雨效待确认再回主线。
- 12-29 海猴 · rivers · investigate-wet-footprint-1229 · 湿面连续覆盖、顶面法线与草地亮度。用户指定跳过 TK-017，退出后备份并安装独立测试包，待原景确认再合线。
- guard-50 · [交接与待验](docs/ai/archive/2026-12-29-flow.md) 原机高帧、火箭双视角仍待实机。服务端由玩家同步。
- [12-29 海猴联机交界](docs/ai/tasks/2026-12-29-dh-seam.md) · integrate-flow-1228 已装 0199b1e5ce25 / A1B7F819，244/244。服端由玩家同步。

- 12-29 [VS2 机库遮雨](docs/ai/tasks/2026-12-29-shiprain.md) · integrate-shiprain-1229@1c708337f7c6 含 705e5f84dd8b，已推登记。客户端专项编译、姿态与离屏已过，实机舱室待验，交 guard-50 统包。
- 高空战役 AI / Codex，D:/CodexBuilds/lmur1229，海猴 integrate-optics-20261228，范围 VsTerrainAhead 与 CampaignFlightRuntime，7b78aeb57984 已推登记并通知 cannon 统包，编译及离线通过，待合线，未部署或实飞。

- **cm31229 · [近距离格斗导弹三型](docs/ai/tasks/2026-12-29-close3.md)**　Codex，D:/CodexBuilds/cm31229，海猴 integrate-optics-20261228@dc8f0f8f3eaa 含 e1206fa26b9d，88／主协议 390，251 包。初版 23 组通过，前翼后掠及薄尖已修，封装及单实例 TK-017 九图已复验。交 guard-50 统包，未覆盖。

- [12-27 至 12-29 各组交付与原待复验事项](docs/ai/archive/2026-12-30-flow-history.md)

## 最近 3 条结果

1. **短按 T 与光电末段** guard-50 · integrate-flow-1228 · b1474c424、6426aece2 合入 d03c3082c482，已推登记。海猴安装 9AA3EE46，250/250。旋翼 27 组、框内裁剪、飞行内核通过，游戏待复核。
2. **键位与旋翼** f33a26cd92b9 / 30061873，已被本轮替代。
3. **科技树** 17e05e2c090c / C27A4CEC，已合入。
