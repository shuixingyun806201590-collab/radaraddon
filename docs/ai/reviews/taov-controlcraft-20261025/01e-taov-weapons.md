# TAOV：从武器意图到实际弹体

事实范围是用户提供的 TAOV jar。CBC、CBC Modern Warfare、CBC Swap 的内部伤害/碰撞实现不在这两个待解析依赖内；这里追到实际后端入口，不用“调用了 fire”冒充命中已验。

## 1. 旧飞机武器

AIWeaponBlockEntity 实现 WeaponProvider，经同船 AIBlockNetwork 被 TaovAirAwareness 找到，返回 AIMultiTossableWeapon。fireAt 先检查 cooldown≤0 且 remain>0，调用 doFire 后扣次数并设置连发/重装冷却。doFire：AIWeaponEnum 工厂造真实 Projectile → 武器组 processor 设置属性 → 世界发射点/速度 → shoot(speed/20,spread) → 速度>200时尝试 ConvertAll.dispatch 的 Shaojectile.spawn，否则 ServerLevel.addFreshEntity。依据：[AIMultiTossableWeapon:34](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air_weapon/AIMultiTossableWeapon.java#L34)。

旧 doFire 为 void，不返回 addFreshEntity 是否成功；调用者无从可靠分辨创建失败。冷却结束且次数耗尽自动补满 maxRemain，并无库存消耗事务。容量只是循环弹匣，不是有限战略弹药。依据：[AIMultiTossableWeapon:22](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/ai_air_weapon/AIMultiTossableWeapon.java#L22)。

旧 AIWeaponEnum 的18种条目涵盖 APHE/HE 火箭、flak/AP 机炮、APHE/HE 炸弹、鱼雷、APHE/HE 弹跳弹及多种大炮/双联炮弹；这和“模组全部武器都能被AI使用”不同。实际三份 dragonfly 仅各装其中一种，详见[蓝图](01a-taov-blueprints.md)。

## 2. 新武器注册与兼容陷阱

AiAirBlockEntity 使用 AIBlockNetworkAirArsenal，它只从同船表扫描 AirWeaponHandle，不扫描旧 WeaponProvider。ExperimentalAIWeaponBlockEntity 经 AbstractAirWeaponBlockEntity 实现 handle/view/controller。另有 LegacyAIBlockNetworkArsenal 适配旧武器，但对用户 jar 全部 Java 的引用核查只见该类自己，没有生产调用者。**只把旧 ai_air 换成 experimental_ai_air、保留旧 ai_weapon，并不能使新脑获得旧武器。**依据：[AIBlockNetworkAirArsenal:20](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/weapon/AIBlockNetworkAirArsenal.java#L20)，[LegacyAIBlockNetworkArsenal:16](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/weapon/legacy/LegacyAIBlockNetworkArsenal.java#L16)。

DefaultAirArsenal 以武器ID查找并返回 controller.tryFireAt 布尔值；AirWeaponSelectors 先按角色和上下文过滤，再优先ready、低冷却、多余弹，最后ID稳定排序。角色、物理族、具体配方分开，可扩展不同后端。依据：[DefaultAirArsenal:10](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/weapon/DefaultAirArsenal.java#L10)，[AirWeaponSelectors:8](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/weapon/AirWeaponSelectors.java#L8)。

AirWeaponDefinitions 仍是18条内建定义，不含 Hellfire、Tau 或 radaraddon 的 FOX/BVR/AGM。HellFireRack 虽存在并实现 LockProvider、接 director/目标位置，也没有实现此 AirWeaponHandle；不能凭导弹方块存在就宣称新飞机会自主发射制导导弹。依据：[AirWeaponDefinitions:38](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/weapon/definition/AirWeaponDefinitions.java#L38)，[HellFireRackBlockEntity:23](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/blocks/rocket_rack/hellfire/HellFireRackBlockEntity.java#L23)。

## 3. 新武器发射事务

ExperimentalAIWeapon.tryFireAt：服务端校验 → FIRE_POLICY.canFire → recipe.supports → family.resolvePhysics → recipe.create → AirProjectileSpawner.spawn。只有 spawned=true 才应用 onFire 状态并扣弹/进入冷却；比旧 void 链更适合做发射回执。依据：[ExperimentalAIWeaponBlockEntity:126](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/weapon/block/ExperimentalAIWeaponBlockEntity.java#L126)。

AirWeaponMountSnapshot 在船坐标定义位置、基点、偏移和方向，再转到世界；出膛速度包含旋转后的初速，可选叠加船线速度和 omega×炮口相对偏移。AirProjectileSpawner 用世界点设置实体、速度/20发射，写 source_ship_id，>200速度可用 CBC Swap Shaojectile，否则返回 addFreshEntity 的结果。该阈值不是射程，也不是每tick200格。依据：[AirWeaponMountSnapshot:10](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/weapon/AirWeaponMountSnapshot.java#L10)，[AirProjectileSpawner:20](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_ai/weapon/projectile/AirProjectileSpawner.java#L20)。

FIRE_POLICY 同样支持打空后自动重装，无实体弹药仓。BE 保存容量/冷却配置不等于保存本轮精确余弹状态；本轮没证明跨卸载/回收的有限弹药连续性。新高层 dispatchRequests 还忽略 tryFireAt 最终返回值，故完整链仍缺“请求ID→实际弹体ID→命中/结束原因”的回执，见[新脑](01d-taov-experimental-air.md)。

## 4. 舰炮和实验炮控

旧 AIBigCannonController 每拍更新搜索/瞄准/发射 worker；弹道算 yaw/pitch，经 CannonControllerBlockEntity 控炮座转速，角度容差/友军射线通过后 triggerFire，MixinCannonMount 最终调 CBC 已装配炮实体 onRedstoneUpdate。鱼雷也用炮座接口，但解算分支专用；详见[海军链](01b-taov-naval-decision.md)。

ExperimentalBigCannonController 已注册，实现 NavalBatteryHandle，接 NavalBatteryOrder。tickAI 遇过期/idle撤销，活跃时解算目标世界位置速度→世界炮口粗/细两段求解→变回船局部yaw/pitch；只有 autoFire、无hold、LOCKED、角窗合法且yaw误差≤5°/pitch≤3°才触发。反馈包含瞄准/等待原因，**不是弹体命中确认**。依据：[ExperimentalBigCannonControllerBlockEntity:155](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_naval/weapon/big_cannon/ExperimentalBigCannonControllerBlockEntity.java#L155)，[ExperimentalBigCannonControllerBlockEntity:238](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_naval/weapon/big_cannon/ExperimentalBigCannonControllerBlockEntity.java#L238)。

AIBlockNetworkNavalArsenal 能按接口聚合炮座，但全源引用只见自己，尚未找到生产海军脑使用它；实验炮控可从调试 spinalyzer 订单运行，不应写成新舰队脑已经接通。12个内嵌图也没有实验炮控。依据：[AIBlockNetworkNavalArsenal:12](../../reference/decompiled/taov-0.7.21/src/com/verr1/taov/experimental_naval/weapon/impl/AIBlockNetworkNavalArsenal.java#L12)。

## 5. 新武器接入应验什么

建议每个武器适配器明确：谁消费弹药、谁创建弹体、谁拥有制导/命中结果、失锁/友军/卸载如何中断。至少验证未装武器、冷却、无弹、目标不适配、创建拒绝、移动船角速度、同拍重复请求、回收重用八类边界。这样扩展武器数量不会仅增加“可选择的牌”，却没有真实发射或合理得分。
