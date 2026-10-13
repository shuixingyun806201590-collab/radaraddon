# 弹药体系：Grok 分批接入任务卡

> 后续：[区块优化](2026-10-13-munition-terrain-perf-grok.md)。

> 2026-10-13 用户新指定任务：[导弹气动与 AGM 过靶回追修复](2026-10-13-missile-aero-grok.md)。本轮按新卡实施、交 GPT 验收；下文保留历史批次，不代表当前运行协议或新任务已完成。

状态：kind 0–5 已接。G4 普通 HE/AP 已进三包，主353/弹药5/schema3。接口见[G34](2026-10-12-munition-g34-core.md)。实机未验。

## 开始条件与边界

先读AGENTS/交接/本卡；只做GPT放行的一批。不开新聊天；缺核心接口交回GPT。

当前目录含 kind 0–5，按精确实体类型接入，默认关闭。`/radar_munition prototype_on` 开启本维度新弹；`prototype_off` 不停止已存逻辑弹；`status` 查看指标。测试用复制存档，不改开关默认值。

保持 Registry ID、原弹头伤害/爆炸/配方/引信语义。CBC/TAOV 外部原生弹药不接管。先清点每种弹的全部速度、位置、重力写入者；迁移后仅 Runtime 推进一次，旧制导不得直接 setDeltaMovement、setPos、最低速补能。不要删除旧分支，未迁移弹继续旧路径。新数据类型用顶层类；不引入新工作线程。

## 已冻结的原型接口

以 `src/main/java/com/yourname/radaraddon/` 为下列源码前缀。

- `flight/FlightKernel.step(MunitionProfile, MunitionState, FlightCommand, EnvironmentSnapshot, FlightStepResult, FlightScratch): void`。固定四子步/游戏tick；输入状态不写回，读取 `result.valid/statusCode`，由 Runtime 在碰撞通过后提交 `result.nextState`。`pathX/Y/Z[5]` 是四段扫掠路径，不能只检查最终点。
- `FlightKernel.sampleEnvironment(long seed, long gameTick, double altitude, EnvironmentSnapshot out): void`。纯数值层不访问世界/实体；`FlightKernelWork` 是封存公式入口，不迁走公式。
- 单位：位置格，时间秒，速度格/s，加速度格/s²，质量kg，面积格²，惯量kg·格²，力kg·格/s²，力矩kg·格²/s²。仅实体边界速度 `/20`；角速度rad/s。姿态四元数XYZW，弹体前向+Z，body→world。
- `FlightCommand`：发动机ignition/throttle；旧profile支持raw力/力矩，新受控profile使用guidance目标，由4子步舵面执行。详见G2冻结卡。`MunitionProfile`只读带id/version，最多两段发动机，数组防御复制。
- `munition/runtime/MunitionRuntime.get(ServerLevel)/find(ServerLevel)`、`records()`、`handle(UUID)`、`resolve(UUID)`、`entityTick(Entity): boolean`、`interceptImpact(Entity, Vec3): boolean`。逻辑UUID是身份，实体ID不是；返回true表示旧实体路径本次不得再执行。
- `MunitionRecord` 持有 `state/command/result/scratch/environment`；热循环不反复建这些对象。`representation` 可是未加入世界的交互壳；不能把“有这个对象”当成“已实体化”。`virtual/generation/pendingImpact/terminated` 由核心管理。
- `RepresentationAdapter.change(ServerLevel, MunitionRecord, boolean virtual): boolean` 及 `apply(Entity, MunitionRecord): void` 只由 Runtime 调用。存档通过 `MunitionCodec.save/load`，恢复代次+1，未知schema/profile保留隔离，禁止静默套用现默认参数。
- `AmmoTerrainProvider.query/queryFlight`区分exact/approximate/unknown。授权远距近似可续飞；未知等待并异步准备，不当空气，不热循环同步生成地形。
- `MunitionNetwork.sync`只在END调用，空集合仍发删除。独立通道`radaraddon:munition`协议5，S2C，每批状态/删除各≤128。布局字节随快照下发。
- `MunitionClientBridge.apply(Entity): boolean` 供客户端实体tick调用；仅插值，不运行气动。`tracked(UUID)`仅查询。新字段/弹种必须同步codec、协议和客户端；decoder按注册ID/profile版本验证。

## 批次及交付顺序

### G0：普通炸弹/无制导火箭原型验收（用户已确认通过）

用户已确认通过。巨船/入水、存档/多人/压力转后续。特效保持客户端 tick。

### G1：其余普通/高阻炸弹与无制导火箭

kind 2 已接且不得改号。爆炸仍走 `MediumBombexplodeProcedure`。燃烧、毒气、集束、高阻未接。近远命中未测。

### G2：滑翔/制导炸弹

kind 4 已接。受管后跳过旧 trail 定速，旧分支保留。四发射口、制导切换、近远、单次命中、重启舵角与 200/500 发未做游戏验收。

### G3：导弹

第一批只接 kind 3 `closemissile_1tanshe`（近距红外）。id 即原注册名，profile `radaraddon:prototype_close_missile` v1。爆炸仍走 `CloseMissileexplodeProcedure`（实体伤害半径 18，HE 16 留在过程里）。冷发射/哑弹不点火。寻的仍由原系统给出方向；`CloseMissileCommand.observe` 是唯一的 `FlightGuidance` 写入者。失锁有效期和落地哑弹由 G34 修复。2026-10-12 补了低空扫掠落地替身：未点火、带冷发射标志的弹碰地后变哑弹，三轴速度为 0，爆炸次数不增加，下一 tick 位置不变。`test_munition_g3_lifecycle.py` 30 项通过。这是世界边界替身，不是游戏实测。`prototype_on` 后低空投放、拾取或 45 秒消失、点火后命中仍待实机。未接近距 2、中距、远距、地空、对地、巡航。发行基线见交接 G4。

### G4：模块化及 CBC 派生弹

首批只接本模组 `OrdinanceMissileEntity` kind 5，`radaraddon:ordinance_missile` / `prototype_ordinance` v1。普通段仅 MOTOR、CHARGE、NOSE、NOSE_AP、FILLER，且恰好一个 HE 或 AP 头。默认 MOTOR+CORE+NOSE、导引、ECM、毒气/核/集束/燃烧不接管。燃料只读 `ord_fuel_l` 然后 `ord_fuel`，不读 `ord_fuel_q`；有发动机但没有燃料标记则留在旧路径。地图 v1：干重 40/15/30/45/20 kg，1000 单位=1 kg；助推 2.4 s、巡航 8 s、燃油比例 0.35；加速度 40 与 48 再乘 `ord_mid`/`ord_term`。点火 16 tick，引信仍是 `airborneSafeTicks`。HE 直接引爆，AP 方块只走穿透接口，最终爆炸仍是 `OrdinanceWarhead`。集束钩子存在且未调用。出生速度沿用 Runtime 的一次 ×20。弹药通道 5。替身 assembly 16、resolve 12、registry 61、runtime 70、g4runtime 19、g4core 9408、lifecycle 30、kernel 73841、client 134、terrain 169。三包 `7E4163263629ACC14B3316B369F9F20AD3268F27C910033EF4E1E50B8C65DA51`，57442065 字节。实机命中、穿透距离、制导弹和 200/500 发未验。未接管 CBC/TAOV 原生弹。

## 验证、证据与停点

源码根目录运行现有工具：

```text
python tools/ai/test_munition_kernel.py
python tools/ai/test_munition_terrain.py
python tools/ai/test_munition_runtime.py
python tools/ai/test_munition_sync_policy.py
python tools/ai/test_missile_smoke_budget.py
python tools/ai/workspace.py check
```

内核工具检查确定性、四子步/能量与分配；terrain/runtime含替身，不证明真实Forge/VS行为；同步工具不证明协议往返/联机。改游戏代码后由唯一构建者按环境说明跑 `reobfJar --offline`，确认sealCores与双端同包；不得并发Gradle。

必交回归证据：相同seed/状态重复推进一致；存档前后质量/燃油/角速度/发动机阶段连续；代次变化后旧结果不得应用；一次碰撞只产生一次效果；加入/离开兴趣、切维度、退出重连不残留/双显；同tick不双推进；高速四段扫掠不穿过已知地形。编译、替身测试、游戏实测分别报告。

没有 0/50/200/500 与近远/海面采样，不得写 TPS/FPS。`status` 不是整服剖面。

GPT待办：相机调度、近实体滚转、空间/天气风场、爆炸与雷达/APS交互。地形进度见前述后续卡。远距2Hz/2tick外推仍待实测；原型默认关闭，全弹种/近炸/预测未验收。

回报修改文件、参数来源、实际命令/结果、待验项与下一批门槛。已验证修复写工作经验；假设留任务卡。
