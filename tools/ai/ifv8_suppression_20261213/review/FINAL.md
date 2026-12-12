# IFV8-COMBAT2 独立源码审查

审查者：suppression_review；2026-12-13。结论：**源码通过，可正常合线；完整发行构建与原生游戏验收仍未完成。**

## 审查对象与基线

最终已推生产提交为 `97bcb4ab967b24e95d812be5f86555a5a962f882`（局部返修见末节）。首轮分支 `feat/ifv8-infantry-suppression-20261213` 的生产提交为 `b37f4ec9a9beb2f86c73ac0b2026604d2e7de6cd`，直接父提交 `299ab81b30260f1a85a2778131c2e3ccfbe17e96`。审查者独立通过 GitHub 读取提交及全部 10 个生产文件：远端 blob 与本地审查/测试源码完全一致，见 [production-sha256.json](production-sha256.json)、[remote-readback.json](remote-readback.json)。

原施工基线 `7538770714f70d4805bfa36c6f086daab3b8bb56` 到新父提交的 4 个提交已独立比对，见 [base-advance.json](base-advance.json)。并行修改包含榴弹兵角色/服装；`SoldierMob.kind/roleId/grenadier/setKind` 变化不改变本轮使用的实体继承、`side()`、`FriendlySoldier.owner()`、空间查询和身份 API。生产修改均在 `ai/ground/ifv`；没有改动原生炮弹碰撞、伤害、驾驶、TAOV 生成、Registry、NBT 或网络协议。

本地 `8569149` 是稀疏镜像的合成历史，只用于旧源码反例，不能推送其履历。旧 Combat/Targets 的 Git blob 经独立读回父提交核对一致，分别为 `0215665e369dccea0182b9565b94fdc9d7577bb7` 与 `8b329c570f3dfda1a95699ca998e8a16423e5bbb`。

## 追加验收逐项结论

| 验收 | 结论与证据 |
| --- | --- |
| 默认攻击玩家友军步兵，真实 owner/阵营持续复查 | 源码/专项通过。`GroundIfvTargets.infantry/gather/refresh` 自动接 native FriendlySoldier，无需 provider；同源 owner/team/IFF 豁免；换 owner 使旧身份失效。原生 campaign 步兵默认作为敌方 IFV 的友军阻线；有效玩家自有 IFV 可按关系反向攻击 campaign 步兵。实际游戏伤害待验。 |
| 遮挡记忆冻结，首次发现需要证据 | 通过。`GroundIfvContact` 保存目视 80 tick、声音 40 tick；Combat 隐蔽分支只用观测点及零速度，refresh 的隐藏坐标不进入解算。真实玩家实体声音或地面冲刺位移提供有范围的首次接触；静止、未暴露的墙后玩家无接触。 |
| 掩体压制遵循原生炮弹 | 接线通过。`loadedLine/pathLoaded` 放宽地形遮挡但仍查全路径已加载；原 `GroundRcwsGun.fire` 未改，继续原生 CBC 发射/碰撞。声音横向粗化到 2m 网格；30 tick 周期中 12 tick 的窗口允许原生射速点射。没有直接扣墙后玩家生命。真实穿透/破坏表现待验。 |
| 豁免、友军、未加载、手动控制 | 通过。逐 tick/逐发资格复核均保留；原生最短 8m 炮管预检及曲线路径都检查区块；玩家、原生步兵、外部 provider、友方 VS hull 的弹道检查仍执行。Controller 反例覆盖发射前第二次复核撤销、角块缺失、曲线友军、手动炮手与武器未就绪。 |
| 回收/卸载/停服/回退清理，有界声音缓存 | 通过。clearTarget 清 Contact，既有 forget/coreRemoved/heartbeat/unload/stop 路径复用；Hearing 按 ServerLevel 身份隔离、最多 128 源、每源 20 tick 限频，声音到期/回退清理，重复读取旧声不续期。 |
| 编译、独立审查、实际发行边界 | 部分完成。22 份生产源真实 MC/Forge API 联合编译与本轮行为验证完成；完整 reobfJar/sealCores、发行 JAR、部署、客户端/专服实机与性能均未完成，沿用既有环境阻塞说明。 |

## 已发现并关闭的问题

1. **中：多车听觉顺序影响。** 原草稿把观察者距离写入共享 motion 缓存的删除条件；近车记录后远车会擦掉同一玩家的位移样本，近车长期无法听见冲刺。已改为仅由玩家运动状态决定采样，返回声音时再按观察者距离过滤。HearingChecks 同时验证近车先/远车先，及远车仍听不到。
2. **低：纵向瞬移误当足音。** 原草稿仅检查水平最大位移，改变高度并横移少量可产生错误足音。已保留水平最小步距、用三维位移约束最大步距，纵向瞬移反例通过。
3. **低：已移除声音仍提供证据。** 原草稿检查取消与音量但不检查 null 音源。真实 Forge 47.2 API 已确认 `getSound()`；生产监听器现在拒绝 null，静音移除反例通过。

这三处修复已包含在上述已推生产提交中；未见确定的剩余源码集成阻断。

## 审查者实际执行

审查者读取了断言原文，并独立运行了相关测试，记录见 [reviewer-rerun.json](reviewer-rerun.json)：

- Contact：61 项通过；真实生产状态类与真实 MC Vec3。
- Hearing：73 项通过；真实生产监听逻辑，世界/玩家/声音事件为明确的状态边界；覆盖上述 3 个修复。
- Combat：64 项通过；真实生产 coreTick/State/Contact/Gate/ChunkLineLoaded、真实 MC/Forge 类型，目标/机炮/视觉/听觉为受控项目边界。
- 目标策略：原 127 项与新增 native infantry 58 项通过；审查者重新编译/执行，原 127 断言未改。
- 同一 native 测试替换旧 Targets：编译成功，旧 127 项通过，首次自动获取 FriendlySoldier 的断言如预期失败。
- 同一 Combat 测试替换旧 Combat：编译成功，`wall occlusion still prevents every suppression shot` 如预期失败；审查者再次执行，见 [combat-baseline-rerun.json](combat-baseline-rerun.json)。

22 源联合 API 编译记录见 [api-result.json](../evidence/api-result.json)。这项编译使用真实 MC1.20.1/Forge47.2/JDK17 及明确列出的项目签名边界，不等于整个模组或原生 VS/TAOV/CBC 验证。未重复未修改的旧机炮 helper、回池、失败生成持久标记等既有测试；本轮实际覆盖了修改后的控制器清理接线。

## 实机待验与合线条件

接触时间按服务器 tick 计算；默认 20TPS 下目视约 4 秒、声音约 2 秒。声音入口只接受有明确玩家身份的 AtEntity 事件，位置声音不猜测归属；实际枪械是否产生此类事件依赖其声音实现，近距地面冲刺有独立入口。步兵按八个 UUID 桶感知，首次获取可增加约 1.6 秒；每次返回数量有上限，但 MC 空间查询的 predicate 访问次数并非严格最多 128。

合线须保留本报告列出的 10 个生产 blob；若整合线继续前进，按实际差异核对共享文档和所依赖接口。本轮源提交直接建立在已核对的整合父提交上，无需推送合成的本地 Git 历史。没有删除前轮验收，本次用户明确追加仅扩展旧“遮挡必停火”为有限接触压制。

最终应在原环境确认玩家及步兵实战、掩体命中/穿透/破坏、音效、换模式、多人混合阵营、TAOV 回收再生与 FPS/MSPT。预测友军路径检查不构成已发弹丸、散布或爆炸波及的绝对免伤保证。

## 最后局部返修：小幅时钟回退的听觉证据

主审在首轮通过后发现：时间从160回退到159，Combat重建产生20 tick热身；等到179再次调用Hearing.world，时钟已超过其旧160，旧声音仍在40 tick有效期内，可能重用回退前证据。只清Contact不足以关闭该路径。

已推修复 `97bcb4ab967b24e95d812be5f86555a5a962f882` 以首轮提交为父，仅改变 GroundIfvCombat 两处：coreTick检测回退重建时立即清此世界听觉；END heartbeat首先发现回退并移除控制器时同样立即清听觉。没有改其余9份生产文件。审查者独立读取远端提交差异、完整Combat与blob，确认只有这两个入口，清理操作仍在主线程且仅作用于对应ServerLevel。

同一新增测试在未修源码上编译成功，以 `small clock rollback retained pre-rollback hearing evidence` 失败，未修源码hash为28901b1a…；修复后审查者独立运行Controller **66项通过**（原64项加2项入口清理断言），见 [rollback-delta-rerun.json](rollback-delta-rerun.json)。已比对修前/修后测试源码hash相同；联合22源API编译重跑通过。Contact61、Hearing73和目标127+58没有相关源码变化，沿用前述已通过证据，不再次重跑。

最终Combat SHA256：`db37d344ee08603d64561de5a5588ec2061ee845db3ce6c91719f62868fb1102`；Git blob：`052eec38e6deb1851a794bf1d6a6daedc00cfdba`。最终10文件清单与remote-readback已更新并逐一校验本地hash，首轮执行记录保留。此局部问题已关闭，**最终源码通过结论保持**；原生发行与实机边界不变。
