# 03 — radaraddon 当前接入：谁生成、谁思考、谁真正推动载具

本章基线：`origin/integrate-20261014@89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29`。仅审固定源码与本次用户 JAR 反编译；没有运行游戏，不能据此填写“飞控实机通过”。后续见 [感知与武器](03a-perception-weapons.md)、[训练与协同](03b-learning-cooperation.md)、[风险和阶段验收](03c-risks-delivery.md)。

## 1. 三套运动链必须分清

- 实体飞机：战役/任务/ACM 决策 → `TaovAirFlightBridge` → TAOV `AIFlightBlockEntity` 的方向、速度、手动角速度 → TAOV 飞控物理 attachment → VS。我们替换较高层决策，仍复用 TAOV 底层飞控。
- 水面 V2 程序：`DsShipBrain` → `DsUnitController` → `DsSurfaceDriver` → `VsPhysics.applyForce`。这条可直接水平施力；旧 TAOV 航行脑仍可能在同船存在。
- 弹体：导引头/制导 → `FlightPublisher` 或托管 `MunitionRuntime` → `FlightKernelWork` 积分 → 弹体写回。它不是 AI 飞机的机翼/发动机控制器。`FlightPublisher.steer` 遇到托管弹体先转交 `CloseMissileCommand`；内核以 0.05 秒/拍、四子步处理刚体弹药。证据：[弹体发布入口](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/flight/FlightPublisher.java#L35)、[弹药积分步长](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/flight/FlightKernelWork.java#L11)。

## 2. 战役生成到蓝图绑定

`CampaignRuntime` 仅在主世界服务端 END tick、启用且没有暂停时工作；没有有效玩家则保持暂停。每拍推进战斗、威胁和移动单位；每 20 拍处理据点、情报、袭击与实体调度，每 200 拍重平衡。移动单位有 VIRTUAL、MATERIALIZING、LIVE；LIVE 又区分真实物理与 shell。[战役生产周期](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/campaign/CampaignRuntime.java#L28)

`CampaignBodies.materialize` 找 TAOV 模板、确保池有空位，调用 `TaovAISpawningUtils.spawnVehicleFromUnit`。仅在 SUCCESS 且返回正船号后绑定；绑定写 `AIBlockNetwork.AI_INFO` 队伍和 slug、姿态、世界速度、作战程序与库存。战斗机分配 BVR；轰炸机分轰炸/AGM；直升机分普通/AGM；水面单位用相应对地程序。不能把“生成命令已调用”当作实体已被正确接管。[生成与绑定入口](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/campaign/CampaignBodies.java#L375)

缺失实体先核船表和等待窗口，不立即复制；恢复 VIRTUAL 保留 hp/ammo/fuel 并增加 generation。归池船号再次分配时清旧标记。数据键应采用“世界 + 战役单位 ID + generation”，不能永远只认可复用船号。[消失与回收处理](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/campaign/CampaignBodies.java#L298)

Shell 是另一种玩法/性能层：保留可见船体、静态船、由战役运动学移动；远程 FOX3 可由 `CampaignShell.fire` 发逻辑 R-37M，每机最多两枚、同机限在途弹。它不是实体挂架射击，也不是 TAOV 自主决策；训练/统计必须标清此模式。[shell 武器链](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/campaign/CampaignShell.java#L153)

## 3. 空战脑如何进入现有蓝图

显式 `FighterAirBrainBlockEntity` 与 `BvrAirBrainBlockEntity` 都持有 `FighterAirPilot`。无脑方块的飞机则由已注册的 `MixinTaovAiBaseBvr` 在 TAOV `TaovAIBase.tickServer` HEAD 调 `BvrAirGhost.tickFromAiBase`。Ghost 接受旧 `.ai_air.` 与新 `.experimental_ai.AiAir` 两种类名；40 拍缓存装配检测，看到 radaraddon 空空架/跟踪雷达/AESA/旋翼且没有显式脑才接管，每船每拍用 `DsAirPilotClaim` 保证一个飞行员。Ghost 世界变化、卸载/停服会清理；claim 本身只以船号和拍号作键。[Ghost 生产入口](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/BvrAirGhost.java#L34)、[装配门槛](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/BvrAirFitScan.java#L20)。

`FighterAirPilot.tick` 顺序是：战役 holdsPilot → staging/返航隔离 → 外部轰炸编队 → 联合任务 → V2 组合程序 → ACM → 旧图/规则。ACM 开关开启且机型符合时，联合任务主动退出；手工绑定 V2 仍先于 ACM。**多套 AI 并存不等于同时生效**。[入口优先级](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/FighterAirPilot.java#L319)、[联合与 V2 门控](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/FighterAirPilot.java#L3583)

## 4. 接管的实际范围

`tickTakeover` 找同船 `AIBlockNetwork`，对旧 `AIAirBlockEntity` 和实验 `AiAirBlockEntity` 均执行 `setShouldAITick(false)`，再给所有 `AIFlightBlockEntity` 设置 manual=false、idealSpeed、目标单位方向、speed。`tickHoverYaw` 则 manual=true、速度零、yaw 非零、pitch/roll 零。速度是 blocks/second；ACM 内部 blocks/tick，执行边界必须乘 20。[接管与静默](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/compat/taov/TaovAirFlightBridge.java#L49)、[方向速度写入](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/compat/taov/TaovAirFlightBridge.java#L149)、[ACM 单位换算](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/FighterAirPilot.java#L4854)

本次 TAOV JAR 的两种 air 决策都在 `tickAI()` 内，受同一个 shouldAITick 门控制。对实验 air 静默会连同感知、目标、决策、导航、武器请求一起停掉；并非“我们叠加战术，TAOV 新导航照常工作”。不接管/释放后才恢复其原高层。飞控 BE 自己仍运行。新旧上游链详见 TAOV 专篇。

战役也不是总让 TAOV 飞：巡逻/返航/补给由 `CampaignBodies.holdsPilot` 写飞控；对有效船目标且跟踪新鲜时可放回攻击脑。对步行玩家的直升机由 `CampaignHeliSteer.strafe` 自己飞枪击航线；未装 radaraddon gear 的飞机另从 `CampaignBodies.update` 接管/释放，故不能只查 Ghost。[战役控制权](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/campaign/CampaignBodies.java#L151)、[无 Ghost 的补充入口](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/campaign/CampaignBodies.java#L332)

水面调度、ControlCraft 适配与武器链见下一篇。
