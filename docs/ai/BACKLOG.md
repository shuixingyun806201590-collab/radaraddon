# 积压清单

每行一项：优先级（必须修 / 值得做 / 以后）｜内容｜链接。新问题随手加；策划每轮整理一次。

| 优先级 | 内容 | 链接 |
|---|---|---|
| 已完成 | 构建身份：启动打印版本/提交号/各通道协议；部署日志必填提交号（PL-001 #1，排第一） | [PL-001](plans/PL-001-review-20261015.md)；EW-01 已合 `d79d78d` |
| 已完成 | 许可证 MIT → All Rights Reserved；Early Warning 1.0.0 正式化（显示名/作者/创造栏/语言/jar 名与部署脚本）；内部 id 不改 | [PL-001](plans/PL-001-review-20261015.md) #13；EW-01 已合（`mods.toml` All Rights Reserved） |
| 已完成 | 炮镜绑定后坐在椅子上交互出 bug（用户报告；无修复证据）。先证伪：界面保持判定用炮镜船坞坐标算距离 | [PL-002](plans/PL-002-rcws-20261015.md) R0；R0 关闭：用户实测四格未复现 |
| 已完成 | 封存工具入库、钥匙出包（构建时注入） | [PL-001](plans/PL-001-review-20261015.md) #14；EW-14 已合 `16cd041` |
| 已完成 | 炸弹/导弹打 VS 船不掉方块（第 3 轮），先用整合线 jar + trace 复测 | [TK-001](../../工作经验/tech/TK-001-vs-shipyard-blast.md)；EW-03 通过（用户 10-16 决定） |
| 以后 | 积木/支付：失败退款可刷船；机头炮不开火；机炮 80 次后失效；导弹机无人控制飞行。未发布分支，本版冻结不合 | 分支 `cr-ds-blocks`，审查结论见对话 2026-10-15 |
| 已完成 | G4 保险仍可刷船（市场卖给小号 / 转给小号） | 分支 `g4-a11-rework`；EW-06 已合 `0be8979`、EW-07 已合 |
| 已完成 | 船坞入库删船失败时把蓝图"备份入库"、原船留在世界 = 一船两份（`ShipYardOps.store` 删船失败分支；离线回收同理进无主池） | [EW-06](tasks/2026-10-15-ew06-insurance-dupe.md) 第 7 段；已修 `5b0ca63`（删不了先拒；删失败不另存；排障异常分支同修） |
| 值得做 | 保险扩到 CBC 炮弹 / TAOV 鱼雷造成的击沉（订阅爆炸事件记外人损伤） | [EW-06](tasks/2026-10-15-ew06-insurance-dupe.md) 第 7 段 |
| 已完成 | C10：AI AGM 锁不上无吸波涂层的普通目标；AI 雷达 10 分钟后永久关机 | 分支 `cr-c10-rest`；EW-09 已合 `2702135` |
| 已完成 | C4 破坏性能合并（修 5 个局部问题后） | 分支 `cr-c4-destruction-perf`；EW-08 已合 `d1114c6` |
| 已完成 | 武器站：稳像/锁定在客户端算、开火方向用操作者的船、炮弹全服清单超 48 发丢弹（源码风险，未实测） | [PL-002](plans/PL-002-rcws-20261015.md) R2/R3；R2 已合 `bfdb904e`（服务端稳像/锁定、站自己的船；rcws 协议 3）；48 发清单 R3 已改为按维度 512、满了拒射 |
| 已完成 | 武器站界面与手感对齐吊舱（界面卡 UI-002 可先出效果图） | [PL-002](plans/PL-002-rcws-20261015.md) R1/R4；UI-002/R4 已合 `9b2cfdd8` |
| 以后 | 武器站炮弹并入弹药运行时、机枪/机炮打船规则统一、通用装填；等弹药压测过后 | [PL-002](plans/PL-002-rcws-20261015.md) |
| 已完成 | 吊舱测试补证：修回编译失败的 field_client 测试，给客户端层（提示音/偏好/LASE/发世界方向/天顶）加真断言 | [EO-T1](tasks/2026-10-15-eo-t1-pod-test-evidence.md)；停测（用户 10-16） |
| 已完成 | IFF 不存档、一船多方块各存一码、最后加载者说了算（近防炮打自己飞机一类不可排查） | [PL-003](plans/PL-003-tacnet-20261015.md) N0；N0 已合 |
| 以后 | 1.1 主题候选「联合火力」：战术网 + 共享标点 + 支援任务板 + ESM 可侦测通信 | [PL-003](plans/PL-003-tacnet-20261015.md) |
| 已完成 | PL-004 预备件（1.1 期间）：W1 动作契约、W2 鱼雷空投、W3 对战基准命令与两个场景 | [W1](tasks/2026-10-15-pl004-w1-action-contract.md) [W2](tasks/2026-10-15-pl004-w2-torpedo-airdrop.md) [W3](tasks/2026-10-15-pl004-w3-bench-scenarios.md)；W1 `70621cc`、W2 `b46abb8`、W3 `5dacb7b` 已合 |
| 已完成 | 1.2「Wild Weasel」：W4 AI 告警感知（前置 W1）、W5 雷达方会躲（前置 W4、C10 第 5 项）、W6–W10 等 1.1 战术网与 W6 架构 | [W4](tasks/2026-10-15-pl004-w4-ai-rwr-sense.md) [W5](tasks/2026-10-15-pl004-w5-radar-evade.md) [PL-004](plans/PL-004-ai-strike-20261015.md)；W4 `d77a4fb`、W5 `7440ef1` 已合；W6–W10 仍待 1.1 |
| 已完成 | 雷达内核：黄金场景测试（零测试）、杂波射线长度随方位序号变短（疑似预算语义混用）、干扰两套模型不一致 | [PL-005](plans/PL-005-radar-core-20261015.md) K1–K3；K1 `156119f`、K2 `cd17eec`、K3 `b581de5` 已合 |
| 以后 | 1.2 雷达半边：统一散射体、带误差的观测与航迹、干扰几何、快照收口 | [PL-005](plans/PL-005-radar-core-20261015.md) K4–K7 |
| 已完成 | 核心包混淆（B2），类加载复测有结论后做；A 档先定不许动的名字清单 | [PL-001](plans/PL-001-review-20261015.md) #15；已合 `c0f39e1`，默认关闭，`-PewObfuscate=true` 开启 |
| 值得做 | 吊舱 STB / 闸门捕获 / 过顶万向节实测 | [整合卡](tasks/archive/2026-10-14-integrate-jar.md) 第 9 项 |
| 以后 | A11 AGM 迁入弹药运行时（GPT 6 Astra 验收）；本版冻结 | 分支 `g4-a11-rework` |
| 以后 | 类加载崩溃复测：对崩溃时间与部署时间 | [复测卡](tasks/archive/2026-10-14-stability-classload.md) |
| 以后 | 雷达内核现状疑点（K1 录现状时发现，只记不修）：薄山脊（<约 16 格）被刀刃采样跳过；刀刃在掠射处跳变；`gain` 填 dB 却被平方当倍数（先请 GPT 6 Astra 判断是否有意）；COAST 在 MTI 里算海、在杂波功率里不算；两个多径函数取目标高度口径不一 | [K1](tasks/2026-10-15-k1-radar-golden-tests.md) 第 7 段；归 1.2 K4/K7 |
| 已完成 | `/radarsight` 的 `firstReturn`（固定 96 步）与 K2 新杂波图对齐 | [K2](tasks/2026-10-15-k2-clutter-rays-diag.md) 第 7 段；已合 `3995d0e`（与 K2 杂波采样一致） |
| 已完成 | 武器站界面标题栏改画 `this.title`（`RcwsStationScreen.java:649` 仍写死"机炮吊舱/重型机炮遥控/机枪遥控"），R6 统一的名字才会显示 | [R6](tasks/2026-10-15-r6-rcws-naming.md) 第 8 段；归 UI-002 后续；已修 `5b0ca63` |
| 以后 | EW-09 小尾巴：`FighterAirPilot.tick` 在待命台（`DsStagingGate`）前就续租，待命机雷达不闲置关机；`SensorIdlePower.IDLE_SLEPT` 删除船的条目到维度卸载才清 | [EW-09](tasks/2026-10-15-ew09-c10-rework.md) 第 8 段 |
| 以后 | R6 调试日志 `[R6] rcws container title=` 每次开界面打 info，改 debug 或去前缀 | [R6](tasks/2026-10-15-r6-rcws-naming.md) 第 8 段 |
| 以后 | `RcwsStationMenu.stillValid` 炮镜分支（`:53`）仍是裸 `distanceToSqr`，与同文件 `:47/:74` 的 `NetworkGuards.isPlayerNear` 不一致；R0 实测四格未复现，下次动这个文件时顺手统一 | [R0](tasks/2026-10-15-r0-rcws-scope-seat.md) |
| 已完成 | 鱼雷没有 owner、不写 `radaraddon_host_ship`，命中产生的船损事件攻击方为空，EW-06 保险判"来源不明"不赔；在 `finishSpawn` 写 host_ship、手持投放 `setOwner`（先核 `IncomingMunitionFilter`、`FighterAirPilot` 读这个键的副作用） | [W2 审卡](reviews/2026-10-15-pl004-w1-w5-card-review.md)；已修 `5b0ca63`（`finishSpawn` 写发射舰；鱼雷管无玩家，不 setOwner） |
