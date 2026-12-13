# 摩托化炮火支援行为台架

本台架编译并执行 **12 份实际生产源码**，包含完整 `MotorArtillery` 协调器、账本/任务/炮弹记录、`SiegeGroup` 真实观测入口、`SoldierSquad`、`ChunkLineLoaded`，以及电台的 `MiluStrikeOps`、`MiluStrikeCannon`、任务和弹种目录。生产源直接复制编译，不改写其条件或算法。输入场景独立按用户要求构造。

## 执行

完整 Git 仓库已有 Java 17 时，在仓库根目录执行：

```sh
python tools/ai/motor_artillery_20261213/test_behavior.py
```

也可指定 JDK：

```sh
python tools/ai/motor_artillery_20261213/test_behavior.py --jdk /absolute/path/to/jdk17
```

默认旧源基线为真实远端 `1965b4b4192b3254ad567de08502cccd930126e3`。它需存在于当前 Git 对象库中。`--skip-baseline` 只用于本轮不需要重新验证旧源时，不能当作旧源反例已经执行。

当前容器只有独立稀疏快照，实际运行命令为：

```sh
python tools/ai/motor_artillery_20261213/test_behavior.py --jdk /workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2 --baseline d57d444
```

`d57d444` 是本机稀疏快照标识，不是推到 GitHub 的提交，也不是供原机使用的基线。旧源的实际 Git blob 已核对为：

| 文件 | 对应真实远端基线 blob |
|---|---|
| MiluStrikeOps.java | `dfaa41442bb9462c0ae94e47c41800da7b828bb7` |
| MiluStrikeCannon.java | `28bb72c04a7701dbf4639daf629ea2e18ae9a170` |

## 当前结果

- **14 个场景、8,186 个断言，0 失败**。其中 2,000 次散布抽样各验证实际创建、80m 圆盘界限、固定目标高度与有限速度；断言数不是 8,186 个独立实机场景。
- 当前原生插入拒绝专项通过：`addFreshEntity(false)` 返回失败，且不发起 flight pulse。
- 同一 `CannonRejectedCheck.java` 编译运行在上述两份**未经修改的旧源**上，按预期失败：旧实现把被拒绝的插入报告为成功。其余目录/类型使用同一测试边界，测试断言没有调整。
- 生产源码运行前后 SHA256 一致；清单及实际退出码在 `evidence/behavior-result.json`。该文件同时记录旧源 blob 与真实远端基线。

| 场景 | 直接验证的行为 |
|---|---|
| 权限与共享名额 | 普通/改名/未登记/死兵/不再需要/错班/FakeLevel/异线程拒绝；多城、测试班、跨维度共用名额 |
| 真实观测入口 | `SiegeGroup.sighted` 接到支援；原玩家观察记忆保持；无玩家 UUID 的士兵目标也能接入 |
| 目标坐标 | 非有限值、船坞量级、80–2500m 范围外与未加载目标拒绝 |
| 一轮五发 | 实际电台目录的 CBC HE ID40、5 发、80m、600 tick 首发、8 tick 间隔；最后创建仍占名额，最后终结才释放 |
| 发射失败 | 插入拒绝、缺注册弹种、路径未加载不消耗弹数；有限重试；部分已发的炮弹保持占位 |
| 异常顺序 | 发射钩子/入世前异常可收敛；入世后异常仍追踪真实炮弹 |
| 取消与伤亡 | 只取消本城待发任务；已发炮弹保留；原观察者死亡时同班存活者可继续 |
| 卸载/重载 | `UNLOADED_TO_CHUNK` 不视为完成，按同 UUID 重新绑定，无任意寿命超时删弹 |
| 账本保存读取 | 已发 UUID、维度、任务标识保留；待发任务在重启恢复时取消；不同服务器实例隔离；未知 schema 保守拒绝 |
| 缺失与恢复 | 未完成实体加载不能凭 UUID 查询为空释放；读取完成且可见区域的缺失确认清理旧账；弹体标记可恢复漏记记录 |
| 维度/世界卸载 | 切维度重新绑定；世界卸载取消待发任务 |
| 隐藏实体/取消入世 | 已加载但非 ticking/HIDDEN 不能证明实体不存在；入世事件之后取消的候选实体不会永久占位 |
| 原生传送事件顺序 | 目标世界新实例先 join，原世界旧实例后 leave；旧实例迟到事件不覆盖新维度或误清真实活弹 |
| 玩家电台与散布 | 玩家仍能选两轮并按轮收费；取消退款独立；AI不扣玩家钱/不串玩家任务；真实散布半径/分布与共享音效计数 |

## 真实生成入口专项

`test_spawn.py` 独立验证 `SiegeInfantry.spawn` 到炮火权限的连接。它从当前生产文件按完整方法签名和匹配花括号提取 `private static boolean spawn(...)`，保留方法的访问修饰符、参数和全部正文原文；将该方法放入有明确外部状态边界的 `SiegeInfantry` 容器，通过反射调用。测试没有手写或改写 `motorized` 赋值，也没有在测试 fixture 中给班组授权。

```sh
python tools/ai/motor_artillery_20261213/tests/test_spawn.py --jdk /absolute/path/to/jdk17
```

当前容器命令：

```sh
python tools/ai/motor_artillery_20261213/tests/test_spawn.py --jdk /workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2
```

当前结果为 **227 个断言、0 失败**，单独记录在 `evidence/spawn.log`、`evidence/spawn-javac.log`、`evidence/spawn-result.json`。除上述 12 份完整源码外，还编译完整生产 `MotorSquad` 和 `SoldierKind`；所提取的生成方法为 1,596 字节，SHA256 为 `9cf5ef57b12fb1e1a6676f851f5cebacc5f97eaa93972861c4fc6a9762ff9a29`。JSON 记录全文件/方法 hash、脚本 hash、退出码及运行前后生产源码未变。

专项动态执行 13 人的实际生成方法：`MotorSquad.ORDER` 订单产生有权限的班组；普通订单 `0` 和其他订单 `12`、`14` 均无权限。四组故意使用同一份真实摩托化 13 人角色名册（含榴弹兵），并都持有“摩托化”名字。每名生成士兵均接到真实 `MotorArtillery.eligible`，每个完整班组还调用真实 `MotorArtillery.sighted`。数量、角色或改名不会授予支援权限。插入被拒的摩托化士兵及缺失士兵类型也经过动态断言。

此专项的外部边界在 `test_spawn.py` 中显式列出：`SoldierContent` 提供可控实体工厂；`SiegeSoldier` 提供字段/身份/位置/名称接口；`SoldierWorld.standable` 固定为可站立，`SoldierSquads.offset` 提供固定队形偏移；`CampaignSiegeInfantryOrder` 是字段容器；原生成功插入回调只登记已经由生产方法写好身份的士兵，不改变班组权限。`SiegeInfantry` 的其他调度、注册与查询依然是边界替身。因此结果证明真实 `spawn` 的授权连接，不等于整个类的队列调度、地形选点或原机 13 人正式部署验收。

## 明确的验证边界

`tests/facades.py` 明列全部边界替身，生成的 Java 类只用于本测试目录的构建。它们包括：

- Minecraft 世界、实体插入/删除、区块可见性、事件回调和实体引用。场景显式控制事件先后与 `addFreshEntity` 的真假/异常，**没有运行 Minecraft 服务器**。
- Forge 事件注解/注册表，以及 edited CBC 原生炮弹的构造、owner、速度和引信设置边界。没有执行修改版 CBC 的真实运动、撞击、爆炸或真实区块文件 I/O。
- NBT 使用明确的内存类型容器，执行生产 `MotorArtilleryData.save/load`。这证明代码所写字段的内存往返，**不等于原生 NBT 文件存取、崩溃恢复或整合包存档验收**。
- 主台架的 `SiegeInfantry` 名册查询和 `SiegeSoldier` 基础身份是可控边界。`SoldierSquad` 默认身份和 `SiegeGroup` 接入为真实源执行；生成入口专项另行执行真实 `spawn` 方法，如上节所述。清班命令、实际目标选择、视觉射线和原机 13 人正式部署仍需原机验收。
- 未参与本次业务的队列、经济库存、网络、音效设备与兵种辅助类使用显式边界。玩家电台**实际控制逻辑**仍执行生产 `MiluStrikeOps.call/fireAt/tick/cancel`；真实券物品和客户端网络未运行。
- 本行为台架不证明真实 API 编译。真实 MC/Forge API 编译属于单独检查；`ServerStartedEvent` 预热 hook 在本台架编译，但没有单列启动时序行为断言。

不会强加载地形或运行原生炮弹物理。上面所有 PASS 都是生产逻辑在已声明边界下的行为结果，不能替代完整 `reobfJar`/`sealCores`、edited CBC 依赖及游戏内验证。
