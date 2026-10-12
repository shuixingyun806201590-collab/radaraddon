# 弹药体系：Grok 分批接入任务卡

状态：G1 中弹已接入。G2 只登记滑翔弹，自动驾驶接口仍缺，未改源码。GPT 负责核心/验收。

## 开始条件与边界

先读AGENTS/交接/本卡；只做GPT放行的一批。不开新聊天；缺核心接口交回GPT。

当前只接管精确类型 `BombtansheEntity`、`RocketstanshewuEntity`，kind=0/1，默认关闭。`/radar_munition prototype_on` 仅开启当前维度新弹；`prototype_off` 停止新弹接入，既存逻辑弹继续运行；`status` 查看原型指标。测试用复制存档，不能把开关默认改成开。

保持 Registry ID、原弹头伤害/爆炸/配方/引信语义。CBC/TAOV 外部原生弹药不接管。先清点每种弹的全部速度、位置、重力写入者；迁移后仅 Runtime 推进一次，旧制导不得直接 setDeltaMovement、setPos、最低速补能。不要删除旧分支，未迁移弹继续旧路径。新数据类型用顶层类；不引入新工作线程。

## 已冻结的原型接口

以 `src/main/java/com/yourname/radaraddon/` 为下列源码前缀。

- `flight/FlightKernel.step(MunitionProfile, MunitionState, FlightCommand, EnvironmentSnapshot, FlightStepResult, FlightScratch): void`。固定四子步/游戏tick；输入状态不写回，读取 `result.valid/statusCode`，由 Runtime 在碰撞通过后提交 `result.nextState`。`pathX/Y/Z[5]` 是四段扫掠路径，不能只检查最终点。
- `FlightKernel.sampleEnvironment(long seed, long gameTick, double altitude, EnvironmentSnapshot out): void`。纯数值层不访问世界/实体；`FlightKernelWork` 是封存公式入口，不迁走公式。
- 单位：位置格，时间秒，速度格/s，加速度格/s²，质量kg，面积格²，惯量kg·格²，力kg·格/s²，力矩kg·格²/s²。仅实体边界速度 `/20`；角速度rad/s。姿态四元数XYZW，弹体前向+Z，body→world。
- `FlightCommand`：`ignitionRequested`、`throttle[0,1]`、`bodyForceX/Y/Z`、`bodyTorqueX/Y/Z`。只是受限请求，不能据此假定已有自动驾驶或执行机构模型。`MunitionProfile` 为不可变、带id/version的数据；当前最多两段发动机，数组由构造器复制。
- `munition/runtime/MunitionRuntime.get(ServerLevel)/find(ServerLevel)`、`records()`、`handle(UUID)`、`resolve(UUID)`、`entityTick(Entity): boolean`、`interceptImpact(Entity, Vec3): boolean`。逻辑UUID是身份，实体ID不是；返回true表示旧实体路径本次不得再执行。
- `MunitionRecord` 持有 `state/command/result/scratch/environment`；热循环不反复建这些对象。`representation` 可是未加入世界的交互壳；不能把“有这个对象”当成“已实体化”。`virtual/generation/pendingImpact/terminated` 由核心管理。
- `RepresentationAdapter.change(ServerLevel, MunitionRecord, boolean virtual): boolean` 及 `apply(Entity, MunitionRecord): void` 只由 Runtime 调用。存档通过 `MunitionCodec.save/load`，恢复代次+1，未知schema/profile保留隔离，禁止静默套用现默认参数。
- `munition/terrain/AmmoTerrainProvider.query(ServerLevel, Vec3 from, Vec3 to, long skipShip): TerrainResult`；必须区分exact、approximate、unknown。当前未知区域明确等待，不得将未知当空气，也不得在热循环同步生成地形。
- `munition/runtime/net/MunitionNetwork.sync(ServerLevel, Collection<MunitionRecord>, MunitionMetrics): void` 只在END统一调用；空集合仍需发送删除。独立通道`radaraddon:munition`协议2，S2C，每批状态/删除各≤128。
- `MunitionClientBridge.apply(Entity): boolean` 供客户端实体tick调用；仅插值，不运行气动。`tracked(UUID)`仅查询。新字段/弹种必须同步codec、协议和客户端；decoder按注册ID/profile版本验证。

## 批次及交付顺序

### G0：普通炸弹/无制导火箭原型验收（用户已确认通过）

用户已确认通过。巨船/入水、存档/多人/压力转后续。特效保持客户端 tick。

### G1：其余普通/高阻炸弹与无制导火箭

中弹已接入，kind=2 不得再改号。id `radaraddon:medium_bombtanshe`，profile `radaraddon:prototype_medium_bomb` v1，系数同原型炸弹，爆炸仍走 `MediumBombexplodeProcedure`（HE 7）。引信 `BombDropSafe.blockDetonation`。准备半径 32：溅射 14、伤害约 9、弹坑 4，不是巨船完备证明。Rack 26、`MediumBombrackgo`、`Mixedmediumbombrackfire`、`shoot` 都进同一实体。特效 `BOMB_FALL`。0/1 未改。燃烧、毒气、集束、高阻未接。替身 registry 45、runtime 66、farflight 12、client 134。游戏近远命中未测。协议仍主 353、弹药 2。

### G2：滑翔/制导炸弹

前置仍缺：自动驾驶→`FlightCommand`、舵面权限/状态、预测服务。未改源码，未接入。滑翔弹 `glidebombtanshe`：Rack 30、`Glide_bomb_go`、`Mixed_glide_bomb_rack_go`、`shoot`。`Glide_bomb_trailProcedure` 10 tick 后 `setNoGravity`、`push`、`setDeltaMovement`（指令速度 2；激光 `tryMitlGuide` 或 GPS `JdamGpsSteer`）。命中 `GlideBombexplodeProcedure`。没有接口不能删这段速度修正。无动力不得凭空定速。

### G3：导弹

第一批只接 kind 3 `closemissile_1tanshe`（近距红外）。id 即原注册名，profile `radaraddon:prototype_close_missile` v1。爆炸仍走 `CloseMissileexplodeProcedure`（实体伤害半径 18，HE 16 留在过程里）。冷发射/哑弹不点火。寻的仍由原系统给出方向；`CloseMissileCommand.observe` 是唯一的 `FlightGuidance` 写入者，舵面力矩由内核自动驾驶施加。接管后 `FlightPublisher`/`MissileSteering` 不再 `setDeltaMovement`。`prototype_on` 才接入，旧路径保留。发射口：`shoot`、Rack 13、`CloseMissile1rackgo`。未接近距 2、中距、远距、地空、对地、巡航。替身 registry 50、runtime 70、farflight 12、client 134、kernel 73841。游戏点火/滑行/失锁/近炸未测。协议仍主 353、弹药 2。未打包。

### G4：模块化及 CBC 派生弹

GPT先提供模块组合到质量/惯量/发动机数据的计算器及专用碰撞/穿透事件适配。Grok按已定接口接入注册的本模组弹体，逐一核对子弹药出生、继承速度、一次性引爆与存档。不得接管CBC/TAOV原生弹，不得以pin/discard解决坐标或通过复制爆炸函数改伤害。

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

性能固定机器/存档/画质，以0/50/200/500枚、近视角/远景/跟飞/海面光影、单机与专服多人对照。记录服务器整体MSPT和本模块分项p50/p95/p99、帧时间p95/p99、分配/GC、网络状态/批次数、区块租约和实际粒子。`status`当前主要是模块样本，不代替整服/FPS剖面；没有采样不得承诺“不掉TPS”。

GPT待办：5Hz预测、相机调度、近实体滚转、空间/天气风场、爆炸与雷达/APS交互。地形进度见前述后续卡。远距2Hz/2tick外推仍待实测；原型默认关闭，全弹种/近炸/预测未验收。

回报修改文件、参数来源、实际命令/结果、待验项与下一批门槛。已验证修复写工作经验；假设留任务卡。
