# TAOV / ControlCraft：敌人 AI 全链路研究与扩展技术卡

- 状态：done（反编译与静态研究交付；不代表新 AI 已实现或实机验收通过）。
- owner / 研究整理：本会话 GPT；并行审读：TAOV、ControlCraft、radaraddon 三条链；后续实现须另行独立审查。
- 构建负责人：本轮不构建；运行验收：NOT_RUN；部署：无。仅上传研究资料与辅助校验器。
- 交付分支：`research/taov-controlcraft-ai-20261025`；归档起点 `reference/taov-controlcraft-20261025@6b71e59ba13883fb74fb15ffb545262c885fb206`。
- **radaraddon 分析基线**：`origin/integrate-20261014@89a24a4697c8a2ae7a2dc9cde2f86053e75cdc29`，从该提交单独提取源码；没有用脏工作区或归档分支的旧源码冒充当前实现。
- 修改范围：本卡、`docs/ai/reviews/taov-controlcraft-20261025/`、`docs/ai/reference/decompiled/`。不改生产代码、存档、配置或运行 jar。

## 1. 用户目标与研究边界

反编译用户指定的两个实际安装 jar，追踪敌人从资源/生成、决策、感知、武器，到航行/飞行/物理执行、回收与训练接缝；为更多武器、更丰富战术和空海联合对抗玩家提供可复核的实施依据。不能只列类名，也不能把实验代码或未连接接口当成已启用能力。

本卡覆盖上述 AI 主链与关键失败分支，不声称已逐行验证两个模组全部无关 GUI/经济/资源功能。第三方内嵌库、外部数据包、运行存档接线和 VS 实机表现有明确未验证边界。

## 2. 精确输入、来源与复现

- **TAOV 0.7.21**：用户的 `The Adventure of Valkyrien-Skies Forge-1.20.1-0.7.21-all.jar`；62,167,355 bytes；SHA256 `81911adf32859ee52ec2835fdf3922f14f250d15edeb26b370c76a954ab1b75d`；[归档说明](../reference/decompiled/taov-0.7.21/README.md)。
- **ControlCraft 2.25.6**：用户的 `Control Craft Forge-1.20.1-2.25.6-all.jar`；4,711,005 bytes；SHA256 `5491ebf8ddaa24bf4e728f5d5539593cdf152014a66dc4e17d801926ae7543e0`；[归档说明](../reference/decompiled/controlcraft-2.25.6/README.md)。

Vineflower 1.10.1 / Java17：TAOV 2,273 class→1,844 Java；ControlCraft 1,176 class→807 Java。内部类合入源文件，逐 class 有覆盖映射。CC 一处 UI 泛型恢复栈溢出已用单类关闭泛型重建恢复，方法和失败尝试已记录；不是改过原字节码。旧局部 TAOV 和 CC 2.24.13 归档保留，但不混入本次版本结论。

各版本保存原 jar 清单、来源、模组/Mixin 元数据、逐文件 SHA256；TAOV 另保存12份实际蓝图与相关 AI JSON，关键入口有字节码证据。未复制全部美术资源、未递归反编译内嵌依赖，未承诺反编译文本能直接重新构建。

## 3. 全链路结论

1. **TAOV 管敌人的组织和高层行为，ControlCraft 提供控制组件和执行接口。** 后者没有找到独立的敌人生成/选敌/战术学习主链；其飞行模板不等于游戏已安装了敌机脑。
2. TAOV 并存旧 Air、新实验 Air 和不稳定的 cruiser/jet 路径；必须由注册、实际蓝图与调用点判断启用哪一套。12份内置蓝图里的三种飞机仍是旧 `ai_air + ai_flight + ai_weapon`。
3. 水面旧链：生成池/蓝图→AINaval 行为树→AIHelm 命令→平滑控制→VS 力/力矩。飞机链：Air 决策→方向/速度/manual→AIFlight→AirController→AIAirForceInducer→VS。
4. radaraddon 实体飞机：战役/联合/程序/ACM→TaovAirFlightBridge→TAOV 飞控。接管会停止 TAOV 高层 tick，不能假定新 Air 导航/避障仍自动叠加。`FlightPublisher/FlightKernelWork` 属于弹体，不是飞机飞控。
5. 已有能力值得继续扩展：V2 资源仲裁与回执、DsJointTasks 联合角色、ACM 参数进化/换边晋级、执行前观察审计。当前回执不等于完整任务效果或因果反思；新增武器仍需实际执行适配。

## 4. 按主题读取（每篇都有源码入口）

- [01 敌人生成、船池与回收](../reviews/taov-controlcraft-20261025/01-taov-enemy-lifecycle.md)：入口与各代脑索引；附蓝图、海军、旧/新空军和武器分析。
- [02 ControlCraft 控制链](../reviews/taov-controlcraft-20261025/02-controlcraft-control-chain.md)：红石/CC/Lua/Cimulink→执行器→物理反馈；附线程、坐标/单位、模板与武器。
- [03 本项目真实接管链](../reviews/taov-controlcraft-20261025/03-radaraddon-integration.md)：战役、Ghost/显式脑、优先级、直升机与船；附感知/武器、训练、风险和368处依赖引用清单。
- [04 TAOV 运动控制](../reviews/taov-controlcraft-20261025/04-taov-motion.md)：舵机、飞机的实际方程与轴向；[04a 新 Air 导航](../reviews/taov-controlcraft-20261025/04a-air-navigation.md)：意图、异步规划、最终避障、命令失效。
- [05 后续体系设计](../reviews/taov-controlcraft-20261025/05-system-design.md)：在现有体系上增加更多武器、联合任务和可验证反思；[S0–S4 阶段合同](../reviews/taov-controlcraft-20261025/03e-delivery-plan.md)规定每层怎样完整交付。

## 5. 优先处理的接缝（本轮只研究）

- TAOV 新 Air arsenal 与旧武器接口不是自动兼容；不能只换脑块就宣布原武器都可用。
- 默认新 Air 世界候选扫描与现有 radaraddon 雷达/阵营契约不同；训练要区分合法感知、简化模式和全局真值。
- 接管先静默后写入、退出释放、全局直升机悬停影响、水面新旧施力叠加，须优先按[03c](../reviews/taov-controlcraft-20261025/03c-risks-delivery.md)补真实入口验证。
- jar 的三个资源池引用键不全包含在内置 NBT 中；外部资源可补，故**不能推断当前整合包必然生成失败**。先输出实际资源闭包，再训练。
- 多控制器、持久输出、物理线程读可变供给器及单位差异必须有合同；新业务仍经过项目 `VsPhysics`，不照搬依赖的裸 VS 调用。

这些问题分为源码可确认事实、尚需运行复现的风险、未来设计建议；各篇分别标明，未偷偷作为已修复交付。

## 6. 研究核验与证据

- [归档校验器](../reviews/taov-controlcraft-20261025/evidence/verify-reference.py)：逐文件长度/SHA256、完整文件集合、class→Java覆盖和反编译失败占位检查。
- [蓝图提取器](../reviews/taov-controlcraft-20261025/evidence/extract-taov-blueprints.py)及[输出](../reviews/taov-controlcraft-20261025/evidence/taov-blueprint-controllers.json)：直接读取 NBT 内的 key、方块和 BE 配置，避免文件名猜测。
- [CC 字节码核对](../reviews/taov-controlcraft-20261025/02d-controlcraft-bytecode-evidence.txt)、[TAOV 字节码](../reference/decompiled/taov-0.7.21/bytecode/)核对关键调用、字段和分支。
- 完整研究检查输出见[交付验证](../reviews/taov-controlcraft-20261025/evidence/validation.txt)。它验证归档与文档证据，不替代 AI 行为测试。

## 7. 下一阶段的实施范围

建议先做 **S0 兼容和唯一控制权闭环**，复用现有执行器。每阶段必须同时交付生产入口、失败恢复、可观察回执、自动检查和单机/专服场景；未运行写 NOT_RUN。完成一层后才扩大武器与协同训练，不靠接口数量或测试数量宣布整层通过。

S1 统一观察/武器合同；S2 校准机动并打通多武器单机；S3 复用联合任务完成混合编队；S4 建立任务效果账、归因复盘和冻结晋级。详见阶段合同，均是后续规格而非本轮已实现功能。

## 8. 交付边界

反编译与静态研究上传专用 GitHub 分支；不合并生产分支、不编译/部署游戏包、不重启、不改入库状态。没有扫描 saves，没有把用户电脑所有 mod 一并上传。保留作者声明；归档不赋予第三方额外许可。未做修复，因此本轮不把推断写入“已验证修复经验”。
