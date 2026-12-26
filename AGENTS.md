# radaraddon 协作入口｜用户拍板 → Gemini 策划与视觉评审 → GPT 实现、构建与验证

用户指令优先。Minecraft 1.20.1 / Forge。源码在 `D:/5` 及其工作树。聊天目录可能是运行包。

## 最少读取
- 新任务先读本文件、[当前交接](AGENTS_HANDOFF.md)、指定任务卡；未变不重读。
- 按需查 [模块路由](docs/ai/MODULES.md) 和 [经验索引](工作经验/INDEX.md)，只打开命中项；不默认加载旧流水、备份、整段日志。
- 协作/排错方法首次看 [工作流程](docs/ai/WORKFLOW.md)；构建/发布时看 [环境说明](AGENTS_DEV_ENV.md)。
- 协议、依赖、构建标识查源码或成品，可用 `python tools/ai/workspace.py context`。勿抄旧版本。

## 分工与交接
- 用户拍板方向与取舍 → Gemini 策划、视觉评审、出施工提示词 → GPT 实现、构建、验证。按[协作分工](docs/ai/AGENTS-ROSTER.md)记录负责人，不自动派发。
- 多会话开工先读[合线交接](docs/ai/MERGE-QUEUE.md)，每次在实际工作树执行 `python D:/5/tools/ai/merge_queue.py check`。
- 推送可交付游戏改动后，用同一脚本 `add <功能提交> "主题"`，更新交接并主动通知相关会话。构建前查 HEAD，覆盖前查成品与当前安装包。漏项先核对并合线，推送或通知不能代替合线。
- 写卡前查[技术卡索引](工作经验/tech/INDEX.md)，读命中项的不变量和无效试法。
- 跨 AI 或复杂任务用 `docs/ai/tasks/` 一张卡交接，模板见 `docs/ai/templates/`。简单修正不另写长计划。
- 改共享文件或打包前重读交接，登记负责人和范围。保留他人更新，勿按模型名定归属。
- 推送到 GitHub 才算交付。不得删改验收项，遵守[审查规范](docs/ai/REVIEW.md)。只从 `integrate-*` 部署。
- 重要修复更新 `工作经验/lessons/` 与索引，保留证据、验证和无效试法。未证实的根因留在任务卡。

## 必须保留的约束
- **性能与内存红线**　客户端渲染和 tick 热路径禁止无界集合或队列、高频分配临时对象，禁止逐帧或逐 tick 使用反射 `Method.invoke`、`Class.forName` 或 `StackWalker`。改包或缓存须写明容量上限与回收条件。
- EventBus/Screen/tick/render/网络字段所需数据类型使用顶层类；这是本项目防回归约束，CNF 仍须查真实原因。
- FakeLevel 先 `isLiveMinecraftLevel()`；扫描只读已有 BE/已加载块；世界渲染用自有 buffer；外部 Mixin 不硬引本模组实现。
- CBC/TAOV 自有炮弹鱼雷不要 pin/discard“修坐标”；VS 物理业务走 `VsPhysics`，相关任务读模块路由的物理规则。
- 不随意改 Registry ID、NBT、SavedData；不增加玩家船尺寸上限；船坞/回收/贸易/封存细则按需读 [边界约定](docs/ai/BOUNDARIES.md)。
- 改包字段/编号/双端语义更新对应通道协议；主通道数量须核对，不能继续无检查地追加。
- 游戏代码交付按现有授权执行 `reobfJar --offline`（须含 sealCores）并部署既定目标，除非用户指定暂不部署；打包前遵守环境说明。仅文档/工具改动不构建游戏 jar。
- 报告区分编译、实测与待验，禁屏蔽日志或吞异常代替修复。
- 真游戏截图仅走 [TK-017](工作经验/tech/TK-017-real-game-test-in-container.md) 两槽池，亲自审图，禁裸跑。纯逻辑只做轻测。

## 节省上下文
- 限定模块搜索。日志先用 `python tools/ai/workspace.py log <路径>` 分组，再读关键堆栈。
- 失败尝试写任务卡，无新证据不重复。已通过检查无新改动不重跑，不跳过必要验证。
- 根入口 ≤4 KiB / 45 行，交接和经验索引各 ≤10 KiB / 100 行，单条经验 ≤5 KiB。交接仅留活跃任务和最近 3 条结果，历史归档，保留未完成事项。
- 用 `python tools/ai/workspace.py check` 检查预算和链接。简洁中文回复，说明改动、验证、部署和重启或入库要求。
