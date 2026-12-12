# IFV8-COMBAT 独立源码审查

执行审查：独立 combat_review 子会话。用户本轮直接指定接入；本审查未修改生产代码、蓝图或远端，也未替换游戏包。

**结论：本轮确定问题已修后复审，当前未发现仍需阻止源码集成的确定缺陷。完整发行/游戏验收仍未完成。**

基线 `integrate-sead-dead-20261210@e4f9342d87fd1d3a80c00e2e7962908f58cfdc15`。本次最终读回的 15 份生产文件精确 SHA256 见 `production-sha256.json`；后续改动若不匹配，应只复查变化部分。

## 发现与处理

| 编号 | 真实场景与原问题 | 本轮修复与复审 |
|---|---|---|
| R1 高 | 预检射线自行 cap 250 / 加 1m，但原生 `GroundRcwsGun.fire` 用 `max(8, range)`。近距或炮口偏离车心时，保护门未覆盖真实射线全段。 | 已读回 `fireRayEnd()`，直接使用同一 `range` 与 `max(8,range)`；controller 先验证该完整方向的加载、地形及烟幕。原生 WorldShipRayClip 本身不会强制加载区块，先前“会加载块”的初步假设已排除。 |
| R2 高 | CBC 弹继承本船速度并受重力。只查炮管直线会漏掉实际曲线上的受保护角色；实际生产方程反例见下。 | `firePath()` 使用生产 launchVelocity / position，包含原生 0.45m 出生偏移，最多 8 段；各段检查加载/地形/烟幕，玩家/provider 每发收集一次后逐段检查，另检查曲线上的原生 IFF 友船。 |
| R3 高 | 机炮原生射程为 220m，但初版索敌 250m。240m 可见目标会 `lead=null` 且持续占住目标，令更近可解目标无法获得射击机会。 | `GroundIfvCombat.RANGE` 直接引用原生 `GunPodBallistics.RANGE`；连续无解 20 tick 后清目标，对该 key 暂停选择 40 tick，避免立刻循环重选。空弹和冷却不被当成无解。 |
| R4 中 | `finish(false)` 仅标完成、并不删除已生成的船。原查询从 ACTIVE 消失就允许自动武装，使明确初始化失败的车恢复开火。 | spawner 只对 IFV8 完成结果通知 combat；失败按世界+船号拒绝并在已知/迟到核心持久化 `IfvCombatBlocked`。核心仍运行旧驾驶，但被阻止进入战斗。成功新 build 清标记；pool / unload / stop 清索引。旧核心缺键默认 false。 |

## 复核范围

- 固定排除创造、旁观、假玩家、非生存模式、死亡、已移除、离线或其它维度玩家；不调用 campaign `engage_creative` 豁免开关。候选及每次开火前都重新读取身份、位置、模式、归属和 IFF。
- 目标 key 分隔玩家 UUID、船号和 provider 身份。玩家上/下船改变身份后重新捕获；同船候选去重。预留 provider 默认空，明确归属、按 ServerLevel identity 注册，收集和解析工作有上限。
- 玩家正在操作原生武器站或车组炮手占用时让出；`ceaseFire` 只丢弃本 AI 的射击解，不替玩家移动炮塔、装弹或清锁。
- 新控制只连 IFV8；原 `goto` / 轮胎驾驶不被新层覆盖，蓝图 `kind=unarmed` / 西向出生角度、外观、TAOV 质量与回池主流程保留。重型原生机炮有限备弹和换箱沿用，未新增导弹补弹。
- 同船多核心在同一 tick 只运行一次；核心移除/卸载、TAOV 回池、世界卸载、停服清理运行状态。失败的已知核心保存/重进后仍阻止战斗；新增可选 NBT 键不改变旧核心读入默认值。
- 感知每 4 tick 错峰，候选最多 32、每次至多 8 条候选视线；每发预测至多 8 段。这里是静态工作上界，不是整合包 FPS/MSPT 测量。

## 本审查实际执行的独立证据

1. `IfvNativeShotCorridor.java` 直接编译、运行原生产 `RcwsBallistics` / `GunPodBallistics`。炮口 `(0,2,0)`、目标 `(0,0.9,200)`、车体横向 6m/s：半程点到炮管直线相差 **3.50977m**；对应射击解到目标的数值误差小于 1e-12。240m 的生产 `lead` 返回 null。输出在 `native-shot-corridor.txt`。
2. `IfvPathVetoCheck.java` 使用真实 Minecraft `Vec3` / `AABB`，实际调用生产 `GroundIfvTargets.intersects`，并以生产 CBC 方程生成含 0.45m 原生出生偏移的路径。对静止车与横向 6m/s 的两个反例，旧炮管单线都未拦截曲线中的受保护包围盒，新 8 段路径均拦截。输出在 `native-path-veto.txt`；`path-javac.txt` 为空，javac/运行退出码为 0。

上述几何回归没有构造真实游戏世界，没有运行真实 VS/TAOV/CBC 发射实体。测试类路径中项目外围的 signature facades 不构成原生依赖兼容性证明；Minecraft 的几何类与 CBC 弹道纯源码确为实际依赖/生产源码。

## 仍需由发行环境验收

- 完整 ForgeGradle `reobfJar --offline` 和 `sealCores`，包括带 Forge 注入钩子的真正 BlockEntity 编译；云环境缺 Gradle 缓存、VS/TAOV/Create/CBC jar，不能将本轮局部编译写成整包通过。
- 游戏内初次装弹、真实弹丸/伤害/音效、炮塔机械盲区、多人模式切换、TAOV 失败/回池/再生、存档重进及性能。预测路径用于阻止新的误射，不承诺消除已出膛弹丸、随机散布或爆炸的所有波及。
- 当前没有部署用户游戏目录或专服，不能写“进入游戏即可使用”。
