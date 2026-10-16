# 逻辑弹药与六自由度纵向原型

- Owner：GPT 主会话；flight / terrain / client 三个实现子任务，主会话统一构建。
- 输入：2026-10-12获批气动计划；先验原型，再扩弹种。
- 基线：协议353；旧发行包 SHA256 `9CEB6DEAADC1792FEF746F788373B849352BF0055158F2730F1745547A52304C`。
- 回退：`D:/5/backups/munition-20261012-172410` 保留完整src及构建文件。没有 Git 仓库。
- 范围：新运行时、保存、独立网络、6DOF封存入口；BombtansheEntity / RocketstanshewuEntity 原型；地形分级、共享租约；烟预算/模块导弹裁剪；诊断与回归工具。
- 约束遵循AGENTS/BOUNDARIES；未实测不得承诺200枚达标。
- 原型须显式开启；正常旧弹药流程保持可回退。已有逻辑存档在开关关闭后仍须运行至终止，不能丢弃。
- 单位：格、秒、弧度；弹轴+Z；四元数body→world XYZW；固定4子步/tick RK4；近区真实船体素。
- 构建：`reobfJar --offline`，检查f/r/p.dat及Work.class不存在；发行部署必须遵循AGENTS_DEV_ENV。
- 状态：纵向原型已构建交付，默认关闭新弹接入。不是全计划完成；阶段3/全部弹种/真实性能验收仍待办。

## 已接通
- `flight/FlightKernelWork` 新增独立4子步RK4入口，保留旧入口；配置/状态/命令/环境/结果/scratch顶层类，变质量/惯量、分段发动机、四元数、受限控制和确定性风场接口（运行原型默认静风）。
- `munition/runtime` 每维单线程权威、UUID/代次、可选实体/脱离世界的兼容代理、版本化SavedData；实体不再单独保存飞行副本。只接原版注册的普通BombtansheEntity和RocketstanshewuEntity新出生弹。
- 四段扫掠只做一次实体候选查询；使用既有真实船体素。保留发射舰豁免、火箭武装期和炸弹安全引信，延迟事件提交前准备世界/实体区域。
- `munition/terrain` loaded/approximate/unknown明确区分，共享有界租约；卸载缺失不充当空气。
- `ActiveMissileIndex` 改为空间格索引，大范围退回人口扫描；雷达/APS/CBC空炸路径通过UUID解析兼容代理。
- 独立`munition`协议1：20/10/2Hz、观察者订阅、批量/删除、会话/代次/时间校验；远距现有模型代理不加入客户端世界。
- 两条烟路径统一生成/寿命预算、烟取消碰撞、模块导弹完整包围盒视锥裁剪。
- `/radar_munition status`：推进/未知/转换/引爆、物理/碰撞/链路p95、链路p99、租约与拒绝、整服tick事件区间p95/p99及>50ms计数；`reset_metrics`清窗口。

## 验证与边界
- `python tools/ai/test_munition_kernel.py`：73,841检查；预热后10,000步0字节分配观测，只代表纯内核，不代表游戏TPS。
- `python tools/ai/test_munition_runtime.py`：66检查；实际存档/表示源码配边界桩，覆盖完整状态往返、坏数据隔离、重复UUID不复活、插入重入回滚。
- `python tools/ai/test_munition_spatial_index.py`：170,038检查；1000点/500查询暴力对照及移动/清理/虚拟解析。
- `python tools/ai/test_munition_terrain.py`：29检查；实际地形/租约源码配边界桩，含169块事件入场，非Forge加载测试。
- `python tools/ai/test_missile_smoke_budget.py`、`test_munition_sync_policy.py`均通过；旧`probe_flight_kernel.py`输出保留原诊断结果，旧弹的已知气动问题没有借此宣布解决。
- 统一`compileJava --offline`已通过，完整重混淆/封存与部署结果见本卡发布项。
- 替身测试不等于游戏实测或2ms/8ms达标。

## 后续专项（用户确认G0通过后保留）
- UNKNOWN原型显式等待局部加载，会计数；当前近似缓存也不能独立授权续飞。不能据此通过用户要求的远距持续飞行和未知地形压力验收。
- 尚无原生基础高度场后台服务或Shao缓存适配；船坞缺块/流体事件需完善；EVENT租约512项不等于最多加载512块。
- 碰撞TOI目前停在扫掠命中点，姿态/燃料使用该tick末状态；精确事件时间回采仍需完善。
- 数值失败保留状态并计数，尚缺自动隔离/诊断导出；现prototype开关须在测试副本使用。
- 近实体渲染缺滚转，远距2Hz可能停顿；跟飞/摄像头仍需迁移稳定handle，当前不能声称完整跟踪验收通过。
- 预测服务、全部弹种、统一副视图调度、风场配置、所有烟/屏幕覆盖预算尚未实现。
- 旧jar不会推进新SavedData中的逻辑弹。回退前先`prototype_off`，等待active=0后完整保存退出；需要保留在飞弹时保留新jar或恢复升级前世界副本。

## 游戏验收入口
在世界副本以管理员执行`/radar_munition prototype_on`，只让随后出生的两类弹接入；旧在飞实体不会重置燃料。关闭用`prototype_off`，已有逻辑弹继续运行。
依次测0/50/200/500、已加载/卸载/未知、同舰发射/折返、未武装触地、拦截、进出384/256格转换、保存退出重进、重连、爆炸重复计数、客户端普通/光影视角。先预热，reset_metrics后同种子同JVM采集，并保留Spark与帧时间记录。发现未知等待时该组远飞验收直接记未通过。

## 交接
- [阶段3核心缺口](2026-10-12-munition-terrain-followup.md)
- [Grok分批任务卡](2026-10-12-munition-grok-batches.md)：用户已确认G0通过；G1先做正式注册接口，未自动向外部AI发送。
- 共享工作区另一会话正在改AI导弹船诊断AiMissileDbg，已保留其更新，不属于本任务结果。

## 发布
17:50原型构建及sealCores通过，源码清单/日志/原jar保存在`build/releases/20261012-munition-prototype`，源码备份见页首。其部署已被下述Grok G0包取代。主353+独立munition1，双端同包；专用服未部署，游戏验收未做。

## 2026-10-12 18:20 GPT阶段验收
结论：G0特效已部署，阶段3基础高度服务在开发；不放行完整G0/性能/全弹种验收。本轮只验收，没有修改游戏源码或部署。源码在审查期间仍被更新，本记录是阶段快照。
- 实际build和三整合包一致：57,143,609字节，SHA256 `3C162E84180DC6955BDD54503CE4D9D405BC1EC91895B4E1094384286F7F4C5C`，封存完整；jar内没有新增高度服务。此前17:50混合部署状态已被Grok新部署取代。
- 阻挡：`BaseHeightService.enqueue`未检查已有有效缓存，`runJob`重复追加order。实际源码+已有边界桩复现：同块100次请求→8100次列采样，cache=1、order=100；持续同路径会重复计算并使淘汰队列无界。先修缓存命中与去重，再放行高度服务开启。
- 阻挡：`Rocket_trailProcedure.visual`给NEWSMOKE_2只预留40tick，实际粒子寿命134tick。预算源码复现：120tick内允许6000颗、账本只有2000，破坏4096存活额度约束（不是游戏实际粒子计数）。改成真实最大寿命并补调用点回归。
- 特效不完整：新调用只在两种实体tick里；`MunitionDisplay`虚拟代理不tick，仅render。虚拟尾迹仍不生成；尖啸按client level的entityId查找，转换后会停，384–640格可听范围仍受影响。应按稳定逻辑身份在client tick调度特效，不能恢复实体物理。
- 本轮工具：runtime66、terrain/height111断言通过，烟预算和同步策略测试通过；`compileJava --offline`通过。已有工具没有覆盖上述新失败路径；没有游戏TPS/FPS或存档实机重启验收。源码仍在更新，最终交付须再冻结构建。
- 复现输出：`build/munition-acceptance-probes.txt`；编译日志：`build/munition-acceptance-20261012.log`。原始复现目录记在输出内。
- 文档检查另有一项失败：Grok批次卡8306字节超过8KiB。不是游戏bug，交接前需收短。

18:21追踪：地形文件继续被删除/重写，两套Height命名再次出现；之前编译通过不是最终冻结版本。缓存缺陷证据针对本轮已测试快照，重写后必须再跑重复已缓存区块回归，不能用临时缺文件认定已修复。
