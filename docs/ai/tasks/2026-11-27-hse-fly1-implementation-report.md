# HSE-FLY-1 implementation handoff / review candidate

- 基线 b9e701f43058837d79adbeb71e644c99e63ad259；分支 feat/hse-fly1-chunkfree-weapons。
- 原任务卡固定版本： [63498e5c7](https://github.com/shuixingyun806201590-collab/radaraddon/blob/63498e5c7/docs/ai/tasks/2026-11-27-hse-fly1-chunkfree-weapon-flight.md)。验收 0–13 原样保留，不作通过声明。
- 生产候选 fba60100；修订 1e9d361a；本报告随 R3 修订提交。未合并、未部署。

## 实现范围

A：显式展开现有 chunkload_weapons 中 79 个本命名空间 ID，保持 optional 元数据。新增默认 true 的 weaponsFlyWithoutChunks、weaponsTicketUnexplored。配置按启动/重启生效；在运行中直接撤掉 always-ticking 标记可能破坏 section membership，故暂不做热切换。
B：Entity 标志、Forge join/leave 生命周期、弱引用表、1024/Level 上限、ServerLevel 每实体 tick 的距离判断重定向。Mixin 插件核对注入调用数；缺服务端位则启动 WARN、拒绝新准入。Mojmap/SRG 的 onHit invoker 二选一。源文件只采用候选映射，未声称 47.3.32 已复核。
C：新 CHUNKFREE 栈作用域；仅最内层自身且 server thread、strict=0、OFF_THREAD=0 时返回空。保留已加载路径、玩家及其他实体原有分支。/radar_vsahead 增加 ready、hook mask、active、overflow、contacts、forced、missingHeight、visualPending、empty、blocked。
D：复用异步高度服务，真实接口 maxHeight()，速度按 blocks/tick 转 blocks/s；采样服务新独立开关，不打开旧逻辑弹药原型开关；队列和缓存上限不改。只在未加载、非船坞存储坐标处处理近似接触，沿原 onHit 分发，2 tick 兜底移除。非 Projectile 的 VIS-1 事件尚无网络类，按卡留 visualPending 计数；本卡未加包。无活动实体时也 drain 已完成的高度工作，维度卸载清理。
E：默认原有票据路径；仅配置 false 且出生点未确认存盘时，对该实体全生命周期抑制本模块票据。未加载处 shouldBeSaved=false；重启不保证保留无区块实体。现有前瞻票有超时；未改其生成/回收算法。
F：同 Entity 标志供客户端使用；客户端 TransientEntitySectionManager 的字节码 isAlwaysTicking 调用数自检只是候选，不能替代 47.3.32 源码核对。专用服两端 COMMON 配置需一致；此卡未新增配置同步协议。

## 已实际完成的验证

- 生产纯 Java 策略与 hook audit 两个文件及测试类的 Git blob SHA 分别为 ca6e24695f04b1708f1eda0c4755ed172d983018、55013bae9fe74d71b61aecd921798d659d02916f、75fb5a8260964ac295306757be85624092b87a2f；本机副本与 GitHub 一致。
- 本机 JDK 21 使用 javac --release 17 编译上述真实类并运行 ChunkFreePolicyChecks，输出：HSE-FLY-1 policy: 647 assertions passed。仓库复现命令：python tools/ai/test_hse_fly1_policy.py。
- 6/6 负向变异被断言拒绝：外部实体、越上限、嵌套作用域、off-thread、已加载处接触、部分 hook 激活。
- GitHub 读回标签检查：79 条、无重复/外部/嵌套条目、与基线展开完全相等、删除一项被检测。仓库 parity 脚本已提交，但未在完整 checkout 上执行。
- 上述不等于实机回归；不能把策略测试的断言数填为任务卡 14 项全过。

## 仍待审查方

- 验收 0：47.3.32 mapped 源/字节码逐条复核，尤其 ServerLevel 每实体 lambda、Persistent/Transient section manager 的加入及卸载、Projectile invoker 动态分派。环境无法获取对应 Forge jar。未验证实际 mixin 应用/整包编译。Mixin 0.8.5 的 MemberMatcher 支持 name/desc regex，此处只匹配指定实体签名与名称。
- 验收 1–3、5–13：容器真游戏与编译/旧基线失败对照、全部注册实体逐类 onHit/200 tick、存档、计数、性能、旧测试、workspace.py check。尚未执行，尤其 0 分配、最大 MSPT 差值与真实碰撞不作保证。
- 验收 4：标签 parity 和旧标签已注册类型启动警告已做；旧标签以外 Projectile 首次加入时 WARN。完整的全注册表 Projectile 类型扫描/显式 far_visible_exempt 仍需与 VIS-2 共用审计（不在活跃世界无差别构造全部 EntityType，避免未知构造副作用）。
- OFF_THREAD 非零时按原卡保守关闭空区块应答，并记录 blocked；因此真实运行时“武器同步等待 0 次”必须靠实机证据，不得根据代码推定。
- 未确认所有类型的旧 onHit/自毁行为；未确认保存路径是否还需补充 manager 级保护；无高度样本继续原流程。VIS-1/2 尚未实现，不将视觉留桩宣称为爆炸显示已完成。
- 共享高度服务改为双独立 enable 状态是为了不影响旧逻辑弹药的显式开关；请审查既有 terrain/runtime 测试以及服务停启/维度卸载。
- 不改武器原数值、trail/explode procedure、ChunkDemand、AmmoChunkLeases 上限、SavedData、Registry ID、既有网络协议。对照原卡进行 A 档审查后再考虑合并。

## R1 整改

已按台架 B 审查的双参数合成方法修正两个 Redirect。完整签名证据、79 项逐项对照、防漏审计覆盖限制及后续台架验收见 [R1 整改报告](2026-11-27-hse-fly1-review-r1-response.md)。
