# G2 控制与预测前置

Owner GPT。三项前置已实现并冻结。本卡是给Grok的可执行交接，G0用户验收继续有效。

## 基线与范围

源码 `D:/5`；先读根AGENTS与最新交接。目录已有0普通炸弹、1无制导火箭、2中弹、3近距红外。不得覆盖G1/G3代码或复用编号；本批滑翔弹使用尚未注册的kind=4，canonical ID `radaraddon:glidebombtanshe`。主协议353；本次弹药通道升3，避免旧客户端接收新目录/控制语义。后续新增弹种能力仍须核对通道版本。

GPT修改：flight下控制数据/状态/Profile/Command/Scratch/Environment/封存Work；runtime的Definition/Record/Runtime/Codec；新增GlideBombGuidance、MunitionGuidanceAdapter、MunitionPredictions；新增flight/prediction七个类型与G2测试。G3现场改动保留，未把它的游戏验收视作完成。

## 冻结控制接口

- `MunitionDefinition`新增最后一个参数 `MunitionGuidanceAdapter`；旧9参数构造保持兼容。适配器签名 `observe(ServerLevel, Entity, MunitionState, FlightCommand)`。只生成控制观测，不得改速度/姿态/质量/发动机时钟、引爆或另建线程。
- Runtime在出生/载入后首次读取，随后按UUID错峰每4 tick读取一次；读取前clear旧观测。环境与碰撞等待均保持原权威提交顺序。不得在实体tick中重复调用控制器。
- `FlightCommand.guidance.set(x,y,z,directionOnly,fovRad,expiresAtSeconds)`：世界坐标点或世界方向、弧度视场、逻辑飞行已逝秒数的过期时间；非速度请求。丢失目标用clear；GPS可用有限的Double.MAX_VALUE。不要复活过期激光观测。
- `ControlSurfaceProfile(axes,maxDeflectionRad,slewRadPerSecond,attitudeGain,rateDamping,deploymentSeconds)`；轴位X=1/Y=2/Z=4。用profile.withControls创建只读配置。新的受控profile不再使用raw bodyForce/bodyTorque请求；发动机仍读ignition/throttle。
- 自动驾驶公式在FlightKernelWork，每tick固定4子步；姿态误差与角速度阻尼生成有限速舵角，再生成受动态压力/总力矩上限约束的请求。风/重力照常。无动力零速不会被抬至指定速度。
- `MunitionState.surfaceX/Y/Z`是真实舵角，随下一飞行状态一起提交；碰撞等待不能单独推进舵角。Codec保持schema2并增加controlStateVersion=1：非零舵角保存，旧无控弹缺字段可载入；新受控弹缺失/损坏/越权舵角隔离。目标观测重启后重新读取，不复用旧激光。

`MunitionProfile.prototypeGlideBomb()`已提供首版玩法参数：12kg、无燃料无推力；翼面积.4、Cd .07、升力斜率4/最大Cl1.2、诱导阻力.08；控制力0/最大力矩8/参考动压100；XY舵、最大.35rad、速率1.2rad/s、增益.55/阻尼.25、展开.5秒。这是可验证的游戏起点，非现实/战争雷霆采样数据。Grok本批直接复用，不自行增速补能或调平衡；实机射程与平衡交GPT下一轮评估。

`GlideBombGuidance::observe`已给接入样例：FakeLevel/离架安全检查；手动方向优先、激光点其次、GPS最后；无效手动方向不回落GPS；GPS保留90度视场；激光有效期.25秒。GPS仅在未被其他制导合同占用时启用。有GPS时失照会回落该坐标，此行为必须纳入游戏验收；其它激光NBT授权/照射规则由原激光查询提供。

## 冻结预测接口

- 全维度共享 `MunitionPredictions` 的惰性服务，唯一后台线程；每服务最多64个发射键、每键5Hz、每轨迹最多1200 tick/60秒、两秒清理闲置键。新版本覆盖待算/正在算旧版，逐tick取消校验；满队列返回拒绝，不阻塞主线程。
- 活跃弹：主线程 `MunitionPredictions.request(level,id,version,ticks,terrain)` 返回PredictionKey或null；poll(key,generation,version,maxAgeNanos)立即返回匹配结果或null。同一发射状态HUD/地图/AI共用key/version；暂停请求时cancel。层卸载清维度，停服关闭线程并换session。
- 投放前：主线程捕获输入，用 `MunitionPredictions.requestLaunch(level,launchKey,generation,version,ticks,profile,state,command,environment,terrain)` 提交同一共享服务；多界面复用拟发射UUID与版本。禁止界面各new线程，底层FlightPredictionService只供统一宿主/测试。
- 请求复制可变状态，后台无Entity/Level/回调；使用实际FlightKernel与sampleEnvironment。预测只假设冻结的控制观测，遵守其有效期，不预知未来操控/目标转向/世界事件。
- `PredictionTerrain`只接已捕获、最多64×64的基础高度网格；NaN/越界未知。按四段路径扫过网格，命中仅APPROXIMATE_HIT；任何前方未知都保留UNKNOWN_TERRAIN。`UNKNOWN`允许只算轨迹，不能当空气或“可靠投放”。不得后台读世界以补网格。
- Result只读轨迹点、版本/代次、状态、采样时间与dynamicWind标记；poll按采样年龄拒绝过期结果。高度交点单独插值，copyEndState是最后完整tick状态。尚无HUD接线、风场落点区间、精确船体预测；这些属于后续预测展示验收，不冒充已完成。

## Grok本批实施步骤

1. 只接GlidebombtansheEntity：目录kind4/profile上述工厂/惰性GLIDEBOMBTANSHE工厂/BombDropSafe::blockDetonation/BOMB_FALL，最后参数 `GlideBombGuidance::observe`。事件半径从旧过程及其子调用核对，不缩小伤害；巨船完整事件区域仍是既有专项待办。
2. 参照已迁移炸弹，在entity.tick最前调用MunitionRuntime.entityTick，受管后return；onHit及GlideBombexplodeProcedure按现有受管炸弹的防重入方式交回Runtime。保留旧注册/发射口/爆炸效果。
3. Rack30、Glide_bomb_go、Mixed_glide_bomb_rack_go、shoot四入口必须进同一目录实体。发射初速只转换一次（MC格/tick→核心格/秒）。不得重置离架/引信元数据。
4. 受管路径跳过Glide_bomb_trailProcedure中的setNoGravity/push/setDeltaMovement与固定速度2。保留未接管旧分支；审查外部FlightPublisher/MissileSteering等写速度入口也不能二次推进受管弹。
5. 不添加新线程/封存公式/动态注册/碰撞降精度/独立运动插值。不改燃烧、毒气、集束、高阻、JDAM或其它导弹；它们下一批逐一登记。
6. 测试、完整封存构建、按环境说明部署；更新本卡与批次卡。返回源码文件、协议、jar hash、测试输出、游戏未测项，不能只写“完成”。

## 检查与门槛

源码根依次运行 `python tools/ai/test_munition_g2_core.py`、`test_munition_g2_boundary.py`、`test_munition_kernel.py`、`test_munition_registry.py`、`test_munition_runtime.py`、`test_munition_farflight_runtime.py`、`test_munition_client_fx.py`（后六个同在tools/ai）。新增弹种同步补边界替身。`python tools/ai/workspace.py check`检查交接。

本次结果：G2核心9186＋观测/非零舵角存档18；旧内核73841、registry50、存档70、实际Runtime替身12、客户端134均过。G2含200弹与单弹一致、生产滑翔profile不同初速稳定、零速不增能、控制限幅/延迟/失控、预测与实际逐字段一致、队列上限/取消/代次/高度未知。控制热循环10000步分配0字节。正式jar上也跑同一9186检查，实际验证封存加载，不仅裸源码。

游戏待验：四入口、手动/激光/GPS切换与失照、展开/离架安全、近远飞行/虚实切换/命中一次、重启舵角连续；再测200/500枚MSPT/FPS。以上替身和纯数学测试不证明游戏TPS。

发布：reobfJar/sealCores已过；13027份源码/资源构建前后一致。57,413,877字节，SHA256 `FDF971177BA6942CFC588AC49640E1B72AA2D393DDA13CA846A4F6D4DE97CFEA`。证据 `build/releases/20261012-munition-g2-core`；备份 `backups/munition-g2-core-20261012-204837`。海猴/TAOV2/2.3c已同包覆盖（无运行中Java）；专用服未部署。双端同包重启，不用重新入库。

## 接入

kind4已部署三包，详见批次卡。
