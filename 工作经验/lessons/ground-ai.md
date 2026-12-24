# 地面 AI 坦克经验入口（GV / RD）

- 状态：入口页｜2026-10-30｜计划 [PL-007](../../docs/ai/plans/PL-007-ground-ai-tank-20261029.md)
- 关键词：AI坦克 T-72 履带驾驶 炮塔 寻路 路网 桥 隧道 城镇 战术 战役 视觉 听觉 轮式 ground_ai turret did not assemble 血 0% 卡着不动 步战车 no path 电车

| 主题 | 经验 |
|---|---|
| 驾驶 / 履带输出 | [ground-ai-drive](ground-ai-drive.md) |
| 炮塔 / 射击 | [ground-turret](ground-turret.md) |
| 炮塔装不上 / 刷了又没 / VS 建船断开 CBC 炮链 / 熔断（GV-8） | [ground-turret-assemble](ground-turret-assemble.md) |
| TAOV 结构炮塔（炮座 + companion）/ 池船 T72 / 几秒被回收（质量线）/ 炮座伺服（GV-9） | [TK-010](../tech/TK-010-taov-tank-turret.md) |
| 服务器卡顿坦克蹦跳、不会开（车轮过期） | [wheel-server-lag](wheel-server-lag.md) |
| 寻路；生成器路 / 城 / 桥弯（GV-20、RD-10） | [ground-nav](ground-nav.md)、[ground-world-roads](ground-world-roads.md)、[桥弯](road-deck-bend.md) |
| 战术（排、掩体、侧翼） | [groundtac](groundtac.md) |
| 乘员战术（打烟、抢修履带、脱离接触、危险区寻路，GV-11） | [ground-crew](ground-crew.md) |
| 二次召唤失灵（TAOV 船号复用）/ 存蓝图丢炮塔 / AI 烟看不见（GV-12） | [ground-reuse](ground-reuse.md) |
| 巷战爬窝、街角不开火（GV-12） | [ground-urban](ground-urban.md) |
| 窄街篱笆可碾、打掉后还打残骸、斜置卡墙角、装填掩蔽（GV-13） | [ground-crush-nav](ground-crush-nav.md) |
| 不再全知：视野 / 发现要时间 / 蹲草丛夜里 / 听枪炮引擎 / 炮塔扫视 / 绕圈搜索 / 少躲（GV-14） | [ground-vision](ground-vision.md) |
| 步战车：AI 操纵重型机炮遥控武器站（机炮 + 反坦克导弹，锁定 / 限速 / 无玩家发射）（GV-15） | [ground-ifv](ground-ifv.md) |
| 程序生成蓝图用 Copycats+ 伪装方块（形状 / 朝向 / 方块实体 / 不写 Item 变空框） | [copycat-shapes](copycat-shapes.md) |
| 挨一发就 0 血躲着不动（扣血按 100 t 默认质量）/ 步战车走 TAOV 池船（GV-16） | [ground-hp-debit](ground-hp-debit.md) |
| 城镇里全部 no path / 隔街看不见（电车锁链当成地面，GV-16c） | [ground-overhead](ground-overhead.md) |
| T-72 不爱动：行进间射击、对战台架训练参数、抢修烟幕补放（GV-17） | [ground-move-fire](ground-move-fire.md) |
| 红蓝对峙蹲坑：威胁圈、重伤隐蔽、AI 对 AI 训练（GV-18） | [ground-standoff](ground-standoff.md)、[城镇空档GV-20](ground-town-lull.md) |
| 对射像 WoT：看得见打不着（俯角）、退掩体被当击毁、炮线跨路缘、步兵坦克共享视野（GV-21） | [ground-wot-duel](ground-wot-duel.md) |
| 对人压迫：并列机枪、向藏身的墙打高爆（GV-21） | [ground-coax-suppress](ground-coax-suppress.md) |
| 排协同：火力分配、击毁共享、不去搜残骸（GV-21 P3） | [ground-team-play](ground-team-play.md) |
| 城里开得拉跨：广场干等（静态等待不原地转）、给停着的友车一直让路、台阶街锁低档、实机遥测文件（GV-21 P4） | [ground-city-mobility](ground-city-mobility.md) |
| 开轮式车（汽车：不原地转、电子差速、转弯圆、倒车，GV-10） | [ground-wheeled](ground-wheeled.md) |
| 战役接入（`/campaign config ground_ai 0` 回退静态 T-72） | [ground-campaign](ground-campaign.md) |
| 据点争夺地面反攻：坦克 / 步兵从据点的公路上来、冷却、停火走远消失（CZ-G） | [contest-ground](contest-ground.md) |
| TR-6 履带重调后的再标定 | [ground-tr6-retune](ground-tr6-retune.md) |
| 路网 / 桥（RD-1） | [campaign-roads](campaign-roads.md) |

均为替身/离线测试通过，实机待验。

- [巨履94](../../docs/ai/tasks/2026-12-24-giant94.md) 炮塔受击方向不能代替发射船 ID。只取同维度同刻命中，不能复用击杀归属的 40 刻窗口。新蓝图核对正向和实际炮口偏移。

- [N1000 实测](../../docs/ai/tasks/2026-12-24-giant94.md) TAOV 支援车的地面是最高实心方块，需额外加一格再加质心和落差。沿用旧炮座锚点会把履带算进地下。多炮座按控制器左邻选择主座，装完所有有炮的 CBC 炮座再装外壳，固定控制器排除在胶区之外。单看主座 assembled 会漏检。加载后还要核对联动器和四个相对偏移，空座必须保持未装配。

## 2026-12-25 车体丢失与远程命令
293 日志同时有炮塔脱离成功和 no complete hull snapshot。先分开核对车体快照容量、编码字节和物理点数，再看回收计时。N1000 蓝图 2824 格，旧 512 格上限无法涵盖完整车体。虚拟步兵入表时也可能 real=true，不能据此认定现场有实体，需由保存队列提供真实来源。检查 RegionOrders.publish 是否把 waiting 写成原地目标。详见[任务卡](../../docs/ai/tasks/2026-12-25-armor96.md)。
