# IFV8 遮挡接触与火力压制：专项验证

基线：`integrate-sead-dead-20261210 @ 7538770714f70d4805bfa36c6f086daab3b8bb56`。
本目录验证本轮实际修改的感知、记忆、射击门控和生命周期；没有修改生产代码。
最终源文件与工具哈希见 [verification-manifest.json](evidence/verification-manifest.json)。

## 结果

| 项目 | 实际结果 | 证据与边界 |
|---|---|---|
| 联合 API 编译 | 22 份生产源码，0 错误、0 警告 | [api-result.json](evidence/api-result.json)。真实 JDK17、MC1.20.1 Mojmap、Forge47.2 与 62 个依赖 jar；36 个明确列出的项目签名 facade，另有 Nullable 注解元数据；不生成替代 MC/Forge 类。 |
| 接触记忆 | 61 条断言通过 | [contact-result.json](evidence/contact-result.json)、[输出](evidence/contact-behavior.log)。直接执行生产 GroundIfvContact 与真实 MC Vec3，没有复制算法。 |
| 听觉与动静证据 | 73 条断言通过 | [hearing-result.json](evidence/hearing-result.json)、[输出](evidence/hearing-behavior.log)。直接执行生产 Hearing/Contact/Noise，世界、玩家和声音事件是明确的状态模拟边界；真实 Forge 事件 API 由上一项编译核对。 |
| 核心开火与生命周期 | 66 条断言通过 | [combat-current-result.json](evidence/combat-current-result.json)、[输出](evidence/combat-current-behavior.log)。直接执行生产 Combat/State/Contact/FireGate/ChunkLineLoaded；用真实 MC ServerLevel、ServerChunkCache、Forge 事件类型，项目武器、目标、光学和声音入口是可控边界。 |
| 旧源码反例 | 旧 Combat 编译成功，行为按预期失败 | [combat-baseline-result.json](evidence/combat-baseline-result.json)、[输出](evidence/combat-baseline-behavior.log)。同一测试在旧 Combat 的首个墙后压制断言失败：`wall occlusion still prevents every suppression shot`。 |
| 小时间回退反例与修复 | 未修版本编译成功，新增断言失败；修后通过 | [combat-rollback-pre-fix-result.json](evidence/combat-rollback-pre-fix-result.json)、[输出](evidence/combat-rollback-pre-fix-behavior.log)。160→159 时核心虽清目标，声音缓存未清；补核心 tick 与 END 心跳的回退清理后，66 条核心断言及联合 API 重验通过。 |
| 完整构建、封存、发行与实机 | 未运行 / 未交付 | 沿用上轮明确的 Gradle8.1.1 未缓存与网络阻塞事实；本轮没有出现环境恢复证据，不重复同一失败尝试。没有发行 JAR、换包、真实 VS/TAOV/CBC 或 FPS 结论。 |

## 覆盖的具体行为

- 视觉位置冻结 80 tick、声音位置冻结 40 tick；旧声音反复读取不延期，旧声音不覆盖较新目视；未来时间、NaN、空键和时钟回退不能留下授权。
- 隐蔽目标横移和速度变化不进入瞄准解；压制使用最后观测点、零目标速度和有间歇的短点射窗口。
- 从未见过、没有声音且静止的墙后玩家不会被发现。明确玩家大音量事件和近距离落地冲刺位移可建立声音接触；静音、取消、非玩家声源、蹲行、空中、瞬移及远距离动静不建立接触。
- 近车与远车的两个调用顺序均能正确处理同一人的脚步，远车不能抹掉近车的运动样本。声源每 20 tick 限频、最大 64m、最多 128 源；世界隔离与到期清理得到验证。
- 遮挡后能够到达原武器 `fire()` 调用；每 tick 和每发前的目标资格仍需通过。验证中该目标资格入口是可控边界，具体玩家模式、阵营和原生步兵策略另由目标模块专项验证。
- 预测曲线友军与友船门控保留；原生炮口预检和弹道曲线任一经过未加载角块都会停火。这里使用生产 ChunkLineLoaded 的逐区块边界遍历，不用采样点替代。
- 手动炮手、调试停火、回池、核心移除、世界卸载、停服、时钟回退和心跳失效均清除接触；卸载、停服、核心 tick 小时间回退及 END 心跳先观察到的回退均清理声音缓存。

## 如何复跑

默认沿用上轮 [api-command.json](../ifv8_combat_20261213/evidence/api-command.json) 中实际存在的 JDK 与 classpath。换环境时给 `compile_api.py --reference-command <已核对真实依赖的命令文件>`；其他脚本的依赖来源可同样调整。缺少真实 jar 时脚本直接失败。

```bash
python tools/ai/ifv8_suppression_20261213/compile_api.py
python tools/ai/ifv8_suppression_20261213/run_contact.py
python tools/ai/ifv8_suppression_20261213/run_hearing.py
python tools/ai/ifv8_suppression_20261213/run_combat.py
python tools/ai/ifv8_suppression_20261213/run_combat.py --baseline
```

本云工作区是只读下载后建立的稀疏本地快照，不持有真实 Git 历史。旧反例运行使用显式 `--baseline-ref 8569149`，该本地快照的旧 Combat 字节来自上述真实基线；最终证据记录了旧生产 SHA256。真实仓库直接使用脚本默认的完整基线 SHA 即可。新 State 增加的字段供同一测试读取，旧 Combat 完全保持原样且不会调用新的接触路径；没有通过编译失败冒充旧行为失败。

旧整合线的墙后压制反例使用最初 64 断言版核心测试，失败发生在新增的两个时钟缓存断言之前。小时间回退另在已实现压制但尚未修回退缓存的源码上确认失败，其生产 Combat SHA256 为 `28901b1a779e72e233650dcbf5e44a4353df36099c53a61a4c25f943aa3ccc70`。修复只影响 Combat，因而仅重跑核心测试和联合 API 编译；Contact、Hearing 和目标模块的已通过行为结果保留原哈希，没有重复运行。

## 验证限制与已处理的验证工具问题

核心路径测试通过 `Unsafe.allocateInstance` 构造受控的真实 Minecraft 世界/区块类型，避免启动游戏服务；其编译有 4 条仅针对测试工具使用 Unsafe 的警告。生产 API 编译没有这些警告。武器边界记录发射调用，不实际生成原生 CBC 弹丸，故不能据此证明掩体穿透、命中、音效或多人网络效果。

首次核心台架编译漏列已有 RcwsBallistics 源码，随后发现测试中 ServerTickEvent 构造器参数不完整；补齐真实依赖与真实 Forge 构造参数后通过。原始失败日志分别保留在 [缺少辅助源](evidence/combat-initial-missing-helper.log) 和 [测试事件构造器](evidence/combat-initial-event-constructor.log)。这两项是验证脚本问题，没有修改生产代码或放宽验收断言。
