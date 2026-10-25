# 03a — 感知、武器与执行：当前公平边界

基线和运行限制同 [03](03-radaraddon-integration.md)。下面描述现状，不把“有对应类”写成“所有敌人已使用”。

## 1. 感知至少分三套

ACM：`AcmPilot.tick` 汇入本机雷达、目视、RWR、数据链，再交纯决策脑。目视每 10 拍最多 6 个候选，受距离和 LOS；弹体每 4 拍最多 8 个、最多 4 条射线，只把燃烧尾焰可见的运动学报告送入威胁模型；己方 VS m/s 转 blocks/tick。数据链每 10 拍收、错相 5 拍发。[目视与单位](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/acm/AcmSense.java#L63)、[融合入口](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/acm/AcmPilot.java#L122)。

ACM 雷达不是总有实体天线。`AcmRadar` 优先同船、已加载且通电的 `AirborneRadarBlockEntity`；否则退回虚拟机鼻雷达，20 拍扫描、5 拍跟踪，有限云台角、RCS 代理、LOS 和干扰门，并发布 RWR 可见锁定。因此可称“受观测规则限制”，**不能称“没有硬件就没有雷达”**。若未来要求天线破坏使敌机失明，必须新增模式契约；眼下拆掉真实雷达会进入虚拟分支。[真/虚雷达切换](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/acm/AcmRadar.java#L60)

旧导弹船/旧空战策略：`AiMissileTargeting` 有直接枚举 VS 船表并以距离、干扰、阵营和池状态筛选的分支；`isLegalBvr` 本身没有要求本机雷达已经观测。竞技场分支另用团队接触表，战役又有 `CampaignBodies.permits` 门。不能把 ACM 的感知约束推广到全部敌人。[旧策略合法性](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/AiMissileTargeting.java#L338)

TAOV 原生目标器被 air/naval mixin 按战役/竞技场筛选；旧 air 玩家列表在非战役路径被置空，舰目标按模式处理。该修改明确针对旧 `TaovAirTargeter`，不是实验 air 新 provider 的自动覆盖。新 air 的原生候选源、友军规则和武器 handle 必须按上游专篇另接适配。[旧目标器覆盖](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/mixin/taov/MixinTaovAirTargeter.java#L51)

## 2. 武器能力已存在，生效模式不同

`FighterAirPilot` 已有 FOX2/BVR、AGM、ARM、炸弹/精确弹、鱼雷、水雷、机首炮/尾炮/直升机枪及诱饵路径。V2 用 `DsActionProposal` 争用 LOCOMOTION、各 WEAPON 与 COUNTERMEASURE 资源，执行后用 ACCEPTED/FIRED/BLOCKED/FAILED 回执推进 VM 和冷却；“条件满足”本身不发弹。[提案→仲裁→回执](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/deadlystrike/v2/DsBrainRuntime.java#L162)

当前特意保留两种武器规则：`AiWeaponMode.legacyVirtual` 对非战役旧 AI 返回 true，旧路可持虚拟弹量和自行生成弹；战役、联合任务、V2、ACM 使用真实挂载。此为本提交已有玩法选择，不应偷偷作为 bug 删除。训练与战力对比必须记录模式，不能拿虚拟补弹单位和实物库存单位混算武器效率。[现行模式定义](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/AiWeaponMode.java#L6)

ACM 发射：`AcmBrain` 给意图 → 队列每飞行员每拍一条 → 世界 END/HIGH 统一提交 → `AcmRacks.fire` 查实际挂载 → `DsFireGate.fireSlot`。所有飞机先做本拍感知，才执行发射，避免先 tick 的蓝方弹立刻改变红方决定。只在真发射成功后 `brain.onLaunched`，失败更新库存/失败状态。卸载、停服清队列。[发射提交与确认](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/acm/AcmPilot.java#L152)、[统一提交时序](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/acm/AcmLaunchEvents.java#L17)

`DsFireGate` 再核战役授权、库存、冷却和训练禁火；FOX2 必须本架 IR 真截获且目标相符，不能用雷达目标假扮红外锁定；AGM 先建立光学上下文。实际执行下沉 `LaserPodRackScan` / contraption / Ordinance；只有 `DsLaunchContext.confirmed` 得到已接纳实体才记 shot，并为学习、敌我和击杀归属加标记。[真实武器末级门](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/deadlystrike/DsFireGate.java#L70)

TAOV 机枪适配也不是无条件 `shouldFire=true`：查连接弹箱、枪口世界点/向量、角窗、己方船遮挡、实际 `poll()`，加入世界失败退弹，成功才记 shot。载机速度 m/s 除 20 后加到弹体 blocks/tick。战役直升机对步行玩家另允许较宽射界，并每 100 拍补到至少 16 发；这属于补给玩法，后续需要跟真实资源账一致。[TAOV 枪执行与退弹](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/deadlystrike/DsTaovGuns.java#L94)、[直升机枪击与补弹](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/campaign/CampaignHeliSteer.java#L43)

## 3. 水面、CC 和坐标

`DsServerTick` END 先导弹船后水面脑；后者每 10 拍轮转最多 32 艘，跳过显式/Ghost 空战脑、优先联合任务和 V2。旧导弹船每拍最多 16 艘，V2/联合接管则退出。该 16 艘限额没有和 DsShipBrain 一样的轮转游标；大量船时应测后排饥饿。[统一服务周期](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/deadlystrike/DsServerTick.java#L68)。

`DsSurfaceDriver` 通过 `VsPhysics.applyForce` 加水平力，未在该方法内读取真实舵机/推进器，也不是闭环速度跟踪；同船 TAOV ai_naval 的控制权需要专门验。CC 现有 Cimulink Plant 暴露自研旋翼 thrust/horizontal/vertical 和 TEL，Lua 暴露雷达；蓝图导入另修 CC 关节。它们是可复用接口，不是已训练的多兵种执行器。[现行水面推力](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/deadlystrike/DsSurfaceDriver.java#L44)、[旋翼端口](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/compat/cc/HeliRotorCcPlant.java#L10)

坐标合同：船坞 BlockPos 只定位 BE；武器出口必须转换到世界坐标。世界点用 pointToWorld，方向只用 directionToWorld，不能把方向当带平移的点；旋转船的炮口还需要 pointVelocity 而非仅船心速度。VS/TAOV 常用 blocks/second，Minecraft 弹体和 ACM 内部常用 blocks/tick；每次换算应在边界命名和测试固定。力单位 N、力矩 N·m、冲量接口 Δv，不能给它们共用“最大力”裁剪。施力/冻结统一走 VsPhysics；物理线程只消费快照，不在物理回调扫描世界。
