# Early Warning 1.21.1 / NeoForge / Sable 迁移

状态：首日静态范围审计与计划完成；依赖锁定、全部间接调用追踪和运行验证待办；未开始运行功能迁移。2026-10-27。

本目录是长期项目唯一计划入口：[审计](AUDIT.md)、[依赖/API矩阵](DEPENDENCIES.md)、[验收](ACCEPTANCE.md)、[每日记录](DAILY.md)、[下一步](NEXT.md)。机器可重算证据在 evidence/，工具为 tools/ai/audit_sable_port.ps1。任务卡：../../ai/tasks/2026-10-27-sable-port.md。

用户授权独立分支开发与推送；禁止合并主线、部署、修改实际存档或已有工作树。日更必须记录真实提交、验证和阻塞，不能把定时触发当作有效开发工时。每日调度由父任务管理，本分支不另建重复自动化。

## 里程碑与工作量（累计，非承诺）

1 人日按 8 小时有效工程工作计。代码行数只确定规模，不按逐行搬运估算。范围是保留现有玩法：替代 TAOV 飞控/船体生命周期及关键兼容功能，不能以关闭模块冒充完成。

用户追问的“四个月全量包完”列为争取目标，不是硬保证。以上人日是工程预算，不是AI生成耗时预测。四个月按每天6小时、每周5天约只有65人日，与全量100–180人日初估有明显差距；必须用真实试验吞吐量校准，不能为了满足日期删功能后称完整迁移。

初始两周以骨架和“雷达→锁定→导弹”闭环作为技术试验方向。当前工具链/依赖未锁，两周约7.5人日少于完整M1的10–20人日，不能承诺两周全模组闭环。最小可验证切片：锁定真实依赖、独立NeoForge客户端/专用服启动、真实Sable子世界UUID/坐标查询及一条调试载荷往返；有余量再接一个雷达目标和一种弹药。记录每天有效工时、实际迁移文件/接口、编译错误消减、双端场景通过率与返工量；第5和第10个工作日重新估算，依赖阻塞或里程碑偏移当天报告。

|阶段|累计工程量|每天6小时、每周5天的日历条件|退出条件|
|---|---:|---|---|
|M1 可启动骨架|10–20 人日|约3–6周|锁定真实依赖；Java21/NeoForge客户端及专用服启动；基础注册与真实Sable只读查询可运行|
|M2 核心功能可玩|45–80 人日|约3–5个月|雷达→火控→代表弹药→移动船体命中闭环；网络/UI/基础物理与存取经双端回归|
|M3 完整功能稳定|100–180 人日|约6–11个月|AI/舰队/战役/观察回放/船坞/全部弹药与兼容清单完成；存档、压力、长时运行通过|

若每天只有约2小时，每周5天，则三个累计窗口约为2–4个月、8–15个月、18–33个月。AI代码生成时间不能替代有效验证工时。缺少可用依赖、原始模组替代需要新增玩法、无法取得客户端/专用服测试环境时，日历上限不成立，需重新估算。

## 阶段拆分（增量）

- P0 审计、依赖锁定、隔离构建、最小真实API试验：3–5人日。
- P1 Java21/NeoForge构建、注册、基础资源/数据API、双端启动：7–15人日。P0+P1=M1。
- P2 物理后端、UUID/维度身份、逻辑/渲染坐标、射线/碰撞/施力：12–20人日。
- P3 载荷协议、基础UI、雷达/火控与代表弹药闭环：15–25人日。
- P4 核心场景联调、基础船坞存取与回归：8–15人日。到此M2=45–80。
- P5 TAOV飞控替代、AI/战役/舰队、全弹药与嵌套结构：25–45人日。
- P6 完整船坞/蓝图/回收、观察回放、渲染兼容与旧数据策略：15–30人日。
- P7 性能/多人/断线/长时/存档恢复与缺陷收敛：15–25人日。到此M3=100–180。

关键路径：JDK与可解析依赖 → NeoForge启动 → Sable身份/坐标/物理时序 → 雷达与命中 → AI控制和船体存取 → 跨模块双端稳定性。每完成一个阶段重新估算剩余量。未检查的兼容包和旧存档转换都单独显示为风险，不能静默删功能。

### 2026-10-27 D0 third verification: real NeoForge API compile PASS

- Both Selector providers passed with the bounded, process-only absent-path fallback described in BUILD-BLOCKER.md. No system configuration changed; explicit AF_UNIX remains failed.
- Real Gradle9.2.1 / ModDevGradle2.0.148 / JDK21.0.12.1 / MC1.21.1 / NeoForge21.1.228 completed artifact generation, mappings, patches and compilation. Sable2.0.6 and Companion1.6.0 common compileOnly artifacts resolved. BUILD SUCCESSFUL in 9m32s; two tasks executed. Full log: evidence/neoforge-api-compile-pass.txt.
- SableApiProbe compiled unchanged against actual APIs: containing sublevel/UUID, logical pose position transform, sublevel-aware distance, valid RigidBodyHandle and linear impulse call. No stub or production feature removal.
- This is a compile-only signature check, not a registered/playable mod or full runtime dependency resolution. Create/Aeronautics runtime, native physics, client/server startup, units/thread safety, nested coordinates, saves, radar-lock-missile and full production source remain NOT RUN.
- Next: resolve and lock the runtime graph, add an isolated registered NeoForge smoke-test mod and dedicated-server load check, then validate UUID/coordinate round trips before gameplay slices. Four months remains a target, not a completion guarantee.
