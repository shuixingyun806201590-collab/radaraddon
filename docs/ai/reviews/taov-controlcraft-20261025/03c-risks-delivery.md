# 03c — 接入风险、扩展顺序与整层验收合同

此为研究结论和后续任务规格，不是已实施修复。本轮不改生产代码，不部署。基线见 [03](03-radaraddon-integration.md)。

## 1. 需要优先证伪/处理的接入风险

1. **直升机角速度开关影响其他飞机，源码可确认。** `MixinAIAirHoverYaw:48–58` 用 `HeliAirHover.anyLive()`；只要任一船400ms内pulse，就把当次任意 AIAirForceInducer 的 `wm` 换成 hypot(maxPitchOmega,maxYawOmega)。没有检查当前船号；虽另有 `allows(ship)`，这里没有用。它可能令同场固定翼摆脱原来的速度限制，改变训练环境。最小方向：在带当前IPhysObject/LogicalAir身份的边界作每船判定；物理线程安全快照；两架不同种类、两维度、低TPS同时测，关闭直升机不能改变固定翼曲线。[全局判断调用](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/mixin/taov/MixinAIAirHoverYaw.java#L48)、[400ms脉冲与按船接口](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ship/HeliAirHover.java#L16)

2. **接管失败仍可先静默原AI，源码可确认顺序。** `tickTakeover:61–62` 先muteAir再writeFlight；没有 ai_flight 或反射写失败就 false，但原AI已停。常规 tickAcm 调用方没有检查布尔值。应先证明执行器可用/写成功再提交控制权，失败保持安全原控制或显式停机回执；测试缺 ai_flight、接口缺失、network不可用，不能只检查正常方向字段。[非原子的接管](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/compat/taov/TaovAirFlightBridge.java#L49)

3. **控制退出恢复不完整，需运行复现。** `release` 只重新开启两类 air tick；没有恢复进入前的 manual/idealSpeed/速度。`FighterAirPilot.onRemoved` 清 ACM、lease、雷达，却不直接调用该release；Ghost因装配变化移除时也走这里。原AI在重新tick后可能覆盖部分状态，不能据此保证全部恢复。拟建带 epoch/owner/lease 的 takeover token，释放只恢复自身保存值，不覆盖后来接手者；测拆脑、拆架、V2切ACM、返航、换世界和船池复用。[释放语义](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/compat/taov/TaovAirFlightBridge.java#L118)、[飞行员退出](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/ai/FighterAirPilot.java#L4934)

4. **海面双控制器风险，当前只是入口证据。** `DsSurfaceDriver` 直接施力，未在该方法内关闭 TAOV naval 航行输出；V2 仲裁只管本VM，不能约束外部TAOV/CC控制器。先给同船各输出记录 owner/拍号/力矩，验证是否相互抵消/叠加，不凭抖动现象猜结论。水面任务执行器应接统一推力/舵命令或明确独占物理控制。[直接施力边界](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/deadlystrike/DsSurfaceDriver.java#L44)

5. **新air接管≠新air能力集成。** radaraddon 能通过TaovAIBase入口接管实验air，随后关闭其整条tickAI；旧air目标器Mixin不自动改新provider，新的AirWeaponHandle也不自动等价旧WeaponProvider。启用新导航、感知、武器桥必须逐项接线和验收，不能只换蓝图方块ID。上游专篇中的500格候选与旧武器适配缺口应先解决。

6. **传感器与库存模式会污染比较。** 真实雷达移除后ACM回退虚拟雷达；非战役旧AI虚拟弹药，战役实体枪另自动补弹；shell用逻辑BVR。必须把这些放进场景指纹与评分分桶，不能把更宽感知/免费补给误当更聪明。该项是模式定义/实验设计问题，不授权直接改变旧玩法。

7. **单拍预算不等于长期公平。** 普通船脑32艘有轮转；旧导弹船前16艘固定遍历，后排需测；DsAirPilotClaim仅船号+tick，不含世界epoch。新统一调度要验证跨世界及船号复用、过期命令拒收和长期无饥饿，而不是只验证第一个单位开火。

## 2. 依赖与真实装载核对

固定提交 `build.gradle:334–341` 编译依赖是 TAOV 0.7.2 与 CC 2.24.13；本轮运行样本则0.7.21/2.25.6。mods.toml 将二者设为可选、宽版本区间；不等价于ABI都兼容。`mixins.radaraddon.json` 声明 required=true，列出TAOV/CC条目；插件按class资源判加载，其中CC同步特判2.25.6字段，Lua25按ServerPlantLib识别。require=0只允许注入缺失，不证明功能仍生效。[资源与版本门](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/mixin/RadarMixinPlugin.java#L30)

固定证据：[构建依赖](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/build.gradle#L334)、[实际Mixin注册](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/resources/mixins.radaraddon.json#L14)。[完整引用清单](03d-external-reference-inventory.json) 扫固定src/main/java得到368处字面引用、100个文件，并附48条注册TAOV/CC mixin。包含import/反射字符串/注释；是检索证据，不是368条调用都已执行的声明。

CC除物理/控制外还有camera、蓝图关节、Lua、同步/Executor接口；与TAOV的炮塔、血量、AI池/生成/回收共同影响生命周期。`MixinPhysShipWrapperForceScale`是无效力/暴走过滤、唤醒与预算削峰，力矩明确区别于力；`MixinOnShipCombatMass`覆盖的是受战损扣账的mass观测。不得将二者混成“提升所有飞机推力”。[力与力矩边界](https://github.com/shuixingyun806201590-collab/radaraddon/blob/89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29/src/main/java/com/yourname/radaraddon/mixin/controlcraft/MixinPhysShipWrapperForceScale.java#L135)

下一步的 S0–S4 完整交付与验收合同见 [03e](03e-delivery-plan.md)。
