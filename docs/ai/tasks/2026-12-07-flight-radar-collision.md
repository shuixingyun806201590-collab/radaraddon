# 高速飞行、雷达与碰撞联动修复

用户目标：帧数稳定性排查优化；六雷达水平/垂直范围分级（最高水平240°）；更快锁定；鼠标飞控兼容左Alt雷达HUD，第三人称提高约6格；垂直飞行按三维对地速度判断高速；未加载地面及VS载具导弹碰撞可靠。完整目标不能用单项通过代替。

基线：海猴e3f9d7ae8165/B13CBAA8，源码工作树D:/CodexBuilds/radar-claude-1202，基线记录60573a6fd。owner本会话；范围radar/Airborne*、block/entity/AirborneRadarBlockEntity、client/screen/HeadTrackRenderer、testflight/craft/client、world/Rider*与FlightChunkRadius；弹药碰撞需先定位后登记。保留其他会话修复。集中改完再针对性测试，单MC串行。

验收项（当前均未完成）：
1. 最新用户帧记录1796622166173：275.3s、155帧>50ms、41帧>100ms；对齐日志、栈和帧时，解释主要等待并验证修复收益，不能用高空无负载帧率冒充低空结果。
2. 六雷达实际扇区和HUD一致、可区分；计划水平90/120/150/180/210/240°，垂直40/50/60/70/90/120°。最高型能发现侧后方110°目标，120°外拒绝；保留用户显式缩窄设置。
3. 缩短有效回波捕获时间，保留多样本确认和信号质量门槛；验证实际锁定耗时，不把缩短常数等同瞬时锁定。
4. 左Alt移动/点击/滚轮操作HUD不改变飞机目标或油门；退出继续原目标。第三人称世界高度+6，第一人称不改，碰撞裁剪仍生效。
5. 同样总速度水平/垂直/斜向飞行均保持高速无生成策略；转为真正低速才恢复。区块平面预取几何继续用XZ，不能机械替换所有水平距离。
6. 跨入未加载区域后对地及VS实体命中正确；验证海面不误炸、陆地与船体体素触发、空船包围盒不误命中。不得把未知地形一概当空气/实心，也不靠服务端同步生成整片地形修复。
7. 集中构建封存、独立实机测试、备份部署与报告；未经验证项明确保留，不宣布整个目标完成。

已确认：FlightChunkRadius.horizontalDistance与RiderChunkGate载机速度均忽略Y。六型中五型水平上限同为±60°，且AirborneScanRaster全局也钳到60°。CraftClient提前吃掉鼠标增量，旧HUD依赖玩家角度变化驱动虚拟指针，存在输入竞争。

性能线索：latest.log有5次Flywheel `Could not map buffer`，需核对与慢帧时间关系；不能直接认定根因。

## 候选源码进展（尚未部署）
- 三维速度、制动方向与雷达六档扫描/捕获参数已实现。HUD输入转交、6格抬高、240°扇面绘制/拾取统一。首次编译发现包名/绘制参数引用错误，已修；第二次全源码compileJava通过。
- 雷达专项：光栅/调度7106、航迹106；三维乘员/制动18项通过。最高型后侧目标与HUD实机尚待验。
- KH31属于FleetCruisemissileEntity原生路径，不在MunitionTypes逻辑接管清单。原生高度兜底只查终点，已补跨区块扫掠；16段/40tick内保留待异步高度的轨迹，溢出/过期单列unresolvedExpired。2012个真实扫掠类断言通过。高度仍是近似地形，不能声称体素精确。
- 原生/逻辑无区块查询的高度补请求发现受逻辑enabled单独开关挡住；增加offerChunkFree，保持两个开关独立。水面采样改OCEAN_FLOOR_WG，与原生弹药穿水规则一致。自定义生成器支持情况、实际船体穿透原因仍须实机确认。
- 性能原记录155个>50ms；前240s为76个，其中68个重叠GC；最后35s为79个，仅10个重叠GC。155帧中只有16帧服务端tick>50ms。最大272.5ms帧渲染线程CPU78.125ms、GC66ms、服务端4.206ms。重叠不是归因；该记录speed_est全为0、高度固定-118.696、远景绘制数0，不能当作已知低空同航线对照。需新录JFR/GC与飞行遥测。
- 后续：封存候选、单客户端原生F15垂直航线与KH31实际碰撞；保留13/当前DH64画质。整个目标未完成，正式包仍B13CBAA8。

## 12-07 集中修复与复测准备（正式包未动）
- 原生 KH31 基线 `20261207-184900-base-4bce4` 与初版候选 `185226-candidate-6fe38` 都穿过未加载世界内的 VS 羊毛墙；原版已加载墙正常触发并破坏 49/49。候选不是已通过。
- 诊断 `185614-candidate-970ac`：船对象 loaded=true、armed=true、实际本地轨迹穿过墙体；clipShip 返回 null。地面用例已经拿到初始列高度，但转弯后途经列排在大量旧预测列之后，最终虚空移除，未触发爆炸。
- `190651-candidate-8d335` 加入 level.getBlockState 诊断后船体命中恢复，说明该诊断会改变加载状态；此轮不能作为修复验收。后续探针只读 getChunkNow/已有 holder/getLastAvailable，不以读方块触发加载。
- 新增候选：船坞射线可读取可见 holder 已完成的 LevelChunk/ImposterProtoChunk；普通地形不走回退，未完成 ProtoChunk 不当作实心。只在服务端所属线程读取，不 join/get future、不加票、不触发生成。真正缺少船体数据仍属待解决情形，必须复测。
- 高度队列：实际飞过的列置前，预测走廊最多占112个全局槽，保留16个碰撞槽；仍为2后台线程/128待办/原9×9采样。逻辑弹药普通请求保留原FIFO。187项地形/队列/租约检查通过；船坞读取10项边界检查通过（MC替身，不是实机）。
- 雷达：真实纯Java内核206项通过，包括最高型110°可见、121°拒绝，以及六档垂直边界。航迹124项通过，按各自dwell输入理想有效回波，六型捕获分别40/30/24/12/10/8tick；不是只看常数推断。最高型当前8tick调度下仍需8tick，不能宣称4tick实锁。
- 普通圆形PPI补TWS实际扫描扇区边界，使前三型的90/120/150°窗口也能直接区分。
- 用户要求集中改完再统一测试。当前游戏已退出；准备把KH31与真实F15垂直航线放在同一启动里，前后版本串行。高空结果不代替低空FPS验收，Alt-HUD真实输入/画面也尚待验。

## 合并场景实机结果与下一批修复
- 基线 `20261207-193001-base-39117` 与候选 `20261207-193742-candidate-12172` 使用同一合并探针。候选源码 be898965d201，jar SHA256 af84b7f668a89ae0e663ea655b75df52a3c963ad42aea1d044826a4e834e9b2b；正式 B13CBAA8 未替换。两次均正常退出，无残留进程清理。
- 两侧已加载普通墙均破坏49/49；候选 KH31 未加载陆地原生爆炸成功，命中 (48041.233864,32,48200)，nativeContacts=1、hitFailures=0；基线落入虚空。高度是生成器海底高度近似，不是全地形体素精确判定。
- 远处 VS 墙两侧仍失败：readonly 诊断 now/holder/last 都为 null，船对象 loaded=true 不等于方块驻留。完成 holder 回退不足以解决完全卸载的船坞。未把 AABB 当作命中，未添加船坞区域票。实际 VS 2.3 的 PhysicsWorldReference 没有新版 rayTrace API；不得用2.4库接口当作当前能力。物理碰撞体是否仍驻留尚未证实。
- 基线垂直样本284个：speed>=200、水平<100、|vy|>150；RiderChunkGate 均true，但 FlightChunkRadius 出现 flying=false 并恢复13圈。只检查 gate 会漏掉原问题，分析脚本已补 flying 状态。
- 基线旧高空航线最终撞地，候选在flight640控制租约结束，未进入垂直段。两侧不能作完整FPS对照或3D修复通过证据。下批探针统一从30000m开始，避免原6000m起点下长时间垂直俯冲撞地；仍须记录实际航迹与完整性，高空结果不代替低空体验。
- 候选 JFR 有 Render/Server 同期分配等待约150/143ms，以及Server一次215ms。日志“Can't keep up 2342ms”是累计落后，不是某次区块调用耗时。当前无法把中止确认为输入超时，新增释放原因/inputAge/outputAge日志以便区分。
- 已集中新增：起落架复用渲染器自有 Vector4f，保留Gecko4.7全部顶点属性；控制租约在一次>500ms检查间隔后只给予500ms恢复宽限，连续卡顿无新输入不能无限续租。离座/控制器替换立即解除规则保留。真实Gecko/JOML顶点等价及超时边界共530049断言通过（40000顶点多属性断言，不代表这么多功能）。尚未新包实机验证。
- JFR稳态分配样本提示起落架Vector4f及DH事件派发临时集合值得优化；采样权重仅估计，不能当精确分配统计。首个线程分配样本包含录制前区间，已经排除。完整JFR保留本机，报告不上传巨大JSON导出。
- 用户再次要求尽量一次做完、集中测试：当前不因每个小改启动MC；统一构建、确认探针/场景完整性后再串行验证。正式画质配置不变。
- 本批源码41aebaf4e227：`reobfJar --offline` / `sealCores` 成功（2m02s），CRC与三份封存/无明文核心校验通过，build.properties dirty=false。候选 `D:/CodexBuilds/flight-radar-1207/candidate-41aebaf4e.jar` SHA256 `a9a6370302fb1c10891f6d189885f02a8c935ae79c8ca1f2717d0771aff2aa1b`。修订合并探针也已编译；尚未再次启动MC，不把构建算实机通过。
- 原版VS2.3 native离线可行性：`tools/ai/ShipVoxelReadProbe.java` 创建真实Krunch体素shape，copyVoxel16Chunk副本中读取getLod1SolidBlockStateId；100次复制/关闭、每次4096体素，仅(3,4,5)为实心，其余空气，409600次核对通过。注册表能解出真实solidBoxes/negativeBoxes。运行脚本和输出在本机 `D:/CodexBuilds/flight-radar-1207/check_native_read.py`、`native-read/result.txt`。这证明存在不依赖Minecraft Level读块的底层读取路径；**不证明卸载船坞之后物理shape仍驻留**。下一步先通过VsPhysics入口在物理线程读取有界副本，返回不可变结果，所有爆炸/方块破坏仍在服务端线程；禁止跨线程操作Level或直接持有unsafe native指针。未接生产，未启动MC。
- 已补 `VsPhysics.probeShipVoxel` 显式诊断入口：临时attachment每船最多一个请求、2秒超时，仅物理回调读取一个section副本并finally关闭；主线程只读结果字符串。不查Level、不加载块、不唤醒/施力、不自动运行。合并探针在KH31船体用例dt1请求、dt1..12和dt60记录结果，旧版无方法时明确标记不可用。compileJava离线通过（50s），修订探针编译通过；本次还未reobf封存，A9A63703包不含此入口。应集中重封存后再跑完整合并场景，不把本诊断误报成碰撞修复。
- 20:23集中封存并启动：源码ab425025f422，dirty=false；reobf/seal成功1m58s，CRC及封存检查通过。`candidate-ab425025f.jar` SHA256 `6618481b94d473fac88d1232e714b8552d44a8f8504244e4975719bbc882d6ea`，合并探针SHA256 `ce9bdb364e12eadbde491b113104fd2ddde442d3beef9de83a8490bd8efb1c5a`。后台运行 `20261207-202303-candidate-e9aa9`，启动日志 `D:/CodexBuilds/flight-radar-1207/combined-readback-candidate-launch.log`；主机命令session57906、MC PID43188（后续须重新核对是否仍存活，不能据此重复启动）。结果待收集，正式包未改。
- 上述运行已异常结束：process-exit.json exit=3221226505（0xC0000409）、cleanedSavedResidue=false，命令session57906终态exit1。普通墙49/49通过，船体dt60读回为expired-no-physics-result，日志最后到船体dt80；没有完整船体RESULT、陆地结果或F15航线。不能报FPS/三维判定改善，也不能据超时断言物理体素已空。运行目录未发现hs_err；本次查询的Windows Application 1000/1001及用户CrashDumps未找到对应报告，原生退出根因未知。VS2.3字节码确认setAttachment确实调用applyAttachmentInterfaces，并非只挂数据不注册回调。下一步查回调/船体物理生命周期及原生退出，不立即重开相同失败场景。探针与分析源码归档tools/ai/flight_radar_1207/，正式包仍未动。
- 12-08离线定位超时：VS2.3 `org.valkyrienskies.core.impl.shadow.Aq` 字节码314检查isStatic，317直接跳至507，跳过385的applyForces和409的applyForcesAndLookupPhysShips。靶船设置static=true，因此旧诊断超时是回调不可达，不能归因于物理体素卸载。新增probeShipVoxelVia由已活动载机回调lookup目标PhysShip；不解冻靶船、不加力、不加载世界。合并探针在F15飞行100tick请求静态靶船，120/160tick记录；目标ID和单个坐标以值保留。
- 修正验收干扰：结果统计不再level.isEmptyBlock同步加载船坞，改getChunkNow，未知单列unavailable；该问题不能据此认定为0xC0000409根因。修订源码compileJava通过59s、合并探针编译通过。未新开游戏、未封存部署本批，原生退出仍待查。现有正式包未动。
- 12-08 11:00本批统一reobf/seal通过2m38s，源码6b291e0fb5f2 dirty=false，候选SHA256 `300768becb22ede89e265551d96a8aadba8e66f9bfee3a0bb1d96bbed10d4d97`（candidate-6b291e0fb.jar）。已启动合并场景 `20261208-110022-candidate-5176c`，启动命令session80732、MC PID24816（仅定位提示，后续须查实际存活，不能重复启动）。本轮JDK_JAVA_OPTIONS增加ErrorFile到flight-radar-1207/hs_err_pid%p.log和CreateCoredumpOnCrash，不能保证捕获所有Windows原生异常。正式包未改，待收集终态。
- 本轮终态已确认exit0、cleanedSavedResidue=false；F15 END above400=2759/above500=1948。284个垂直高速样本（151爬升、133俯冲）全部flying=true、radius5/13；本场景三维速度判定通过，不代替低空FPS对照。普通墙49/49、未加载陆地原生爆炸通过；VS船体未爆炸且49块均unavailable，合并接触验收仍INCOMPLETE。活动F15物理回调两次读回静态靶船physics-section-present solidId=1908，证明本场景卸载Minecraft船坞后仍有真实物理碰撞数据可读；后续需接弹道扫掠和服务端原生命中/破坏，不能把诊断读点当成碰撞修复。证据归档docs/ai/evidence/flight-radar-20261208/candidate-5176c，未上传完整JFR或世界。没有复现上轮原生退出，但不代表根因已修复。正式包仍未替换。
- 真实形状求交内核：新增VoxelShapeRay，求线段与实心盒并集减去空洞盒并集的最近交点，支持半砖、反向射线、起点内部、重叠且无序的空洞，拒绝非有限/溢出输入。2012条离线几何断言通过；尚未接入原生弹道，不作为武器修复通过证据。VS2.3 Lod1SolidShapeUtils字节码确认max端点先+1再除16，转换native盒时须遵守，不能把最大值15直接除16缩小实体。
- NativeVoxelRay已接真实Krunch体素副本与注册表，按局部坐标DDA遍历、实际solidBoxes减negativeBoxes求最近表面。每条最多256个方块/8次section副本/32种形状，每种最多64正盒与64负盒；缺失且未fullyLoaded、未知后端/形状、预算耗尽返回incomplete而不是miss。副本finally关闭，无Level访问；native缓冲每线程复用。离线原版VS2.3验证正/反向精确表面、空气、unknown、预算、100次重复关闭读取，以及真实半砖上半穿过/下半命中均通过。尚未接导弹异步请求/爆炸破坏，不能报完成；本轮未启动MC，正式包未动。
- VsPhysics.traceNativeShipVia异步入口已实现：主线程提交纯坐标/目标ID，活动driver物理回调查目标并按当时transform转局部射线；返回不可变命中/未命中/失败状态，无Level或native句柄跨线程。每driver队列32、每回调最多2条，回调间检查2ms预算（非单次native硬超时），500ms过期，原生调用返回后再检查过期。compileJava离线通过1m；尚需队列/过期/移动目标回归以及导弹消费、原生爆炸与卸载船体破坏链路接入，不能声称武器已修。未再次开游戏或部署。

- 批量修复续进：ChunkFreeWeapons已接异步船体扫掠消费，保留原生命中回调和引信/本机保护。每世界tick最多提交32条、每弹最多16条，按弹道tick等待同组结果并取最近真实表面；结果超过500ms或10tick不触发，已移除实体不消费。报告新增hullContacts/hullUnresolved。compileJava离线通过58s，未启动游戏、未封存部署。仍待：移动目标时序、同段被忽略的本机子结构与后方敌船、未知结果重试、原生回调对船坞BlockPos的加载影响及真正卸载船体破坏。不得据此宣称穿船已完全修好。破坏服务sample当前会在shipWaitOver后把不可读船体当空，下一步需解决此链路；禁止以加载全船/大范围船坞票绕过。

- 异步生命周期续修：新增cancel，实体离开/失效、起爆、世界卸载和服务器停止均取消尚未消费的查询；物理线程取队列与native返回后检查取消/到期。排队结果即使在取消之后回写hit也不能重新触发。NativeShipRayRequestCheck 8项离线检查通过，覆盖迟到hit、过期hit和受控双线程取消/完成交错。提交前用fuzeTargetOk过滤发射载机、出生载机及OwnAirframe子结构，避免本机子结构占据最近命中后把后方敌船丢掉。本批未开游戏，未打包部署；上述变更待与下一批一起编译。实际KH31 onHitBlock走FleetCruisemissileEntity原生burst，未调用父类方块碰撞；其余弹型仍须逐类核对。VS静态靶船的原测试先于活动F15启动，没有可用physics driver；下一轮需把真正载机发射放在飞行期间，不能把地面发射的失败混作高速VS载机验收。

- 卸载船体破坏候选：核对实际VS2.3-beta10中IPlayer.getForceWatchingShips、MinecraftPlayer的HashSet实现，以及core.impl.chunk_tracking.h字节码324..356，确认该集合参与远距离船体watch判定。新增MixinImpactShipWatch，按UUID把短时关注集合合并到返回副本，原集合不改；通过VsPhysics统一入口，仅精确native hull命中请求。优先弹体实际玩家owner，否则同维度最近的真实在线玩家；无玩家/上限拒绝明确计数。每玩家2艘、全服8个关注项、5秒墙钟TTL，服务器停止清除，不发船坞region ticket、不直接调用forced加载、不造假IPlayer。原生VS watch仍可能传送整个目标船体，性能和生命周期必须实机验证，不能把有限关注数量等同于有限船体字节数。
- ImpactWatchLeaseCheck 23项通过：无活动时返回原集合、不改外部关注、逐玩家/全服上限、续期、过期、与外部同ID关注共存、清除及nanoTime回绕。连同此前取消查询变更compileJava离线通过1m2s；没有启动MC或部署。尚未证明方块及时加载/实际破坏/释放后船体完整；Native目标moving pose时序、未知重试和无活动driver仍待验。报告增加hullWatch接受/拒绝计数。外部Mixin仅桥接VsPhysics MethodHandle，2.4及更新版本不启用此2.3专用Mixin。
- 注意引用准确性：上游https://github.com/ValkyrienSkies/Valkyrien-Skies-2/issues/1563描述通过船坞坐标传送到卸载船时穿透；它本身不是region-ticket移除破坏的证据。现存项目关于票的防护依据另保留，不把本次查到的issue标题当作新机制安全证明。

- 合并探针补CarrierHullProbe：在用户F15蓝图的已加载船坞范围添加一个真实KH31P挂架，正常reload并经LaserPodRackScan.fire发射，未改弹体位置/速度/引信年龄，载机控制持续。仅speed>=200、挂架世界区块full=false/ticking=false时释放，记录出生UUID、launchShip、首20tick位置与载机速度、80/160tick真实拆块/不可读数。静态靶船移到预计发射方向800m，故这是高空船体碰撞专项，不是对地制导验收；原普通墙、未加载地形诊断仍保留。VS靶墙扩大25×25用于穿越容差，不隐藏未知格。探针SRG编译通过；sources.json与外部台架源码同步，尚未启动本批游戏。

- 12-08 本批reobfJar/sealCores通过2m58s，封存候选candidate-f0433d5.jar，代码f0433d5418bd dirty=false，SHA256 472cacdad36cd8c069c8040a8345d633d12d1f7e06c8f48bb3148abd1c9bd880。zipCRC和三份seal资产校验通过，正式B13CBAA8未替换，Gradle已停止，无MC。启动前发现BrokenArrow PID15896于11:11:43（上一轮MC完成后）重新启动、工作集约12GB，空闲物理内存5.72GB；已异步询问是否正在使用，不把之前“已经不用”的答复当作新进程的状态。等待答复期间继续源码/已有证据分析，不同时启动MC。
- 复查candidate-5176c的JFR（本机latest-jfr-top.txt）：共7次>=70ms的Render/Server等待，均ZAllocationStall，包括渲染217ms与服务端201ms近同时发生、126/116ms近同时发生。不是把这些被卡住的分配点认定为主要分配源。加权分配汇总里DH ApiEventInjector->DependencyInjector->ArrayList.grow在4个worldgen线程均有624/683/668/689样本，需检查无监听事件派发；当前源码未见该路径的优化Mixin。初始JFR instrumentation单样本41GB权重明显跨越启动统计窗口，不能计入稳定阶段速率，后续统计需显式排除启动窗口，不使用其总和作精确分配量。此分析未再次开游戏，也未宣称FPS提升。

- FPS批次新候选：实际DH2.4.5-b的DependencyInjector.getInternalLogic在无监听器时构造ArrayList并add(null)，随后fireAllEvents还构造待移除列表与迭代器。新增DhEmptyEventPatch，仅在原一次性事件参数记录之后、getAll之前检测真实依赖列表空/不存在并return false；非空仍执行原方法。ApiEventInjector和DependencyInjector双类SHA256门控，未匹配不应用。使用Mixin插件的零回调分配字节码补丁，避免每事件创建CallbackInfo；已测试展开/压缩两种StackMap。初版混用F_FULL与F_NEW被独立JVM验证拒绝，现已按输入frame格式生成，两种实际加载均通过，未曾进正式包。
- 实际DH jar语义对照：原版/候选各9项（空事件、一次性晚注册取首次参数、普通监听、解绑后空、自动移除、取消、clear、未初始化监听抛错等）通过。解释器模式ThreadMXBean测100000次无监听派发，原版16800000bytes、候选0；这是确定的局部无监听分配收益，不是整机FPS保证。实际ASM变换本身测试形状匹配和重复应用拒绝。证据docs/ai/evidence/flight-radar-20261208/dh-empty-events及check_dh_empty_event.py；尚无整机A/B。
- 分配采样窗口修正：JFR起始03:03:26 UTC、218秒；分析显式从03:03:31起，丢弃每线程窗口内首样本以免带入前窗权重。DH四个worldgen线程ArrayList.grow仍有624/683/668/689样本、加权估计2267.4/2213.8/2064.7/2006.7MiB；是采样权重估算，不是精确累计分配或内存占用。初始instrumentation 41GB样本已排除。现封存f0433d5尚不含该优化，正式包未改；本批compileJava离线通过1m3s，未再次封存或启动MC。

- 本批代码e6962e8cb209统一封存成功2m1s，dirty=false，候选candidate-e6962e8cb.jar SHA256 5c0afc6db049b9d5304845ee629d81fe034b57abd0770efdc8df3a056ecc09c0。实际BrokenArrow退出、空闲20.62GB后串行启动20261208-121721-candidate-262d5。DH补丁matched=true、VS关注Mixin挂接成功；普通墙49/49、未加载地形nativeContacts1通过；旧静态无driver诊断仍失败。真实F15挂架创建/装弹成功，飞到950tick时探针target placement failed主动退出；process-exit exit0，cleanedSavedResidue=false，不是游戏崩溃或完整验收。根因已核对VS2ShipOps.isReasonableWorldPos要求Y<4096，旧探针起点30000，静态靶船在飞行120/160tick仍可原生读到solid1908，不得误报目标丢失。
- 探针修正起点3000；俯冲阶段7/8当高度低于6000时只通过现有鼠标目标改为平飞，不写力/姿态/速度，保留足够垂直高速样本同时避免撞地。诊断增加aim与位置范围，SRG编译通过。候选jar不变；前后版本必须同此新探针/航线，不能用旧30km航线比较FPS。已启动20261208-122834-candidate-8c7f6（启动session80371，须按真实存活状态续查，禁止重复启动）；正式包未动，尚待终态。

- 12-08 12:35 综合运行8c7f6已END，启动命令80371终态exit0，无新MC启动。250个垂直高速样本全部gate=true/flying=true；普通墙49/49与未加载陆地terminal通过。真实挂架338.45m/s、full=false/ticking=false成功离架，但目标在(−99.12,2856.35,6249.90)，导弹dt40→60从y2888.82升至2930.77、z6065.08→6360.67，从靶墙上方经过，不能认定为穿靶漏碰撞。载机同期速度降至2.08m/s，疑似撞靶干扰，尚需几何/接触日志核实。该设置不适合性能对照，必须把靶体避开载机航线，并核对真实弹道相交。静态无active-driver诊断仍未通过。
- 本轮原始统计平均58.16FPS、1%low8.69、>50ms246帧、最长572.12ms；不是有效A/B，不能宣称优化收益或把全部慢帧归因于碰撞。证据candidate-8c7f6已本地归档，未上传完整JFR/世界。分析器新增carrier_results/carrier_passed及comparison_validated=false，防止把飞行END误当整体验收。遵循用户集中修改后统一测试要求：暂不再开相同场景或立即跑无效基线，正式包未替换。下一批需一起处理静态原生查询驱动/未决结果、无干扰命中布置、HUD/雷达实机验收后再统一测试。

- 12-08 集中源码补修：NativeShipRayRequest原来在读取时只看创建后500ms期限，会抹掉期限内已算出的命中；现由complete在发布时检查期限，按时完成的不可变结果可等待服务端消费，仍由队列10tick历史上限/实体身份/取消限制。晚发布、取消优先、失败不覆盖成功、受控线程竞争共11项纯Java检查通过；nanoTime比较改为差值，取消/超时状态复用常量。消费或过期移出队列时取消请求，避免丢弃后仍消耗物理工作。未宣称这已解释用户全部漏碰撞。
- 船体诊断细分hullExpired/hullNoDriver/hullIncomplete，保留总unresolved与已有所有失败，下一轮可区分请求期限、无活动回调和不完整体素，不能统称未命中。compileJava --offline成功1m10s，未封存/部署；日志D:/CodexBuilds/flight-radar-1207/contact-lifetime-compile.log。
- 同批探针：F15_CONTACT=false只跑原F15航线，不造靶/发弹/加挂架，避免碰撞破坏性能对照。碰撞模式保留原失败诊断：真实弹发射后dt40..60，仅当预测靶点距载机未来六秒直线轨迹>=80m时，固定靶墙一次到导弹当前速度预测6tick的位置；不改弹体运动，之后不追弹移动靶墙，记录PLANE_CROSS和径向偏移。该布置是碰撞专项，不是对地制导验收；尚需实机确认确实穿过真实体素、native接触和拆块。初次探针编译发现跨包CONTACT引用，已改环境开关读取，最终SRG探针编译通过。没有启动新MC。
- 下一轮前仍需解决/审查：静态目标无活动driver、未决原生结果是否需补查、弹体真实命中与拆块、HUD左Alt/抬高6m及六雷达实机边界；性能模式A/B必须同probe与航线。本轮不降低原验收门槛，不把静态诊断从结果里隐藏。

- 12-08 静态目标查询改为统一物理阶段候选：实际VS2.3 Aq.a(Vector3dc,double,boolean)依次处理拓扑队列、全船pose快照、动态船force callbacks，最后唯一一次runBlocking启动异步simulation。新增MixinNativeShipRayPhase仅在该runBlocking之前读取h维度→PhysShip表；原类SHA256=15676a04b2efe8925374ef27c6f2627f9507cc4da09e0c88f2b2c1383a949f00严格匹配才启用。静态船无需force callback，亦不调用唤醒/施力/静态切换/区块加载。现有KrunchQueuedSnapshot改的是b(Aj)，注入目标不同，仍需实机验证组合挂接。
- NativeShipRayBatch全局有界队列64，物理阶段每次最多4条、条间检查2ms预算（不是单条硬中断）；500ms发布期限/取消语义保留。请求只含维度字符串、shipId、线段和结果，无Level/Entity/native指针跨线程；查询按维度查表，未知目标维度拒绝。关闭世界取消实体请求，ServerStopped清队列。已挂接时不依赖活动载机；未匹配的VS版本保留旧载机路径，不宣称静态目标支持。
- 离线真实Krunch形状+静态PhysShip包装测试：精准x=3命中、错误维度不命中、取消、非法坐标、64队列上限、每批<=4、全批完成、退出取消共9项通过。包装对象拒绝任何施力/唤醒调用；这不等于实际VS场景验收。原始字节码4项结构核对通过（哈希、唯一边界、拓扑/姿态/回调/步进顺序、h字段）；证据native-phase目录。compileJava通过1m3s。未开MC、未reobf/部署、未声称穿船爆炸已修好。

- HUD集中补修：HeadTrackRenderer.onScroll在鼠标飞控ownsView且未按Alt时直接让出滚轮，避免原activeFcrPos无条件cycleArm分支与CraftClient抢输入（不依赖Forge同优先级注册顺序）。滚轮/鼠标按钮入口先tickAltCursor，修正同次事件轮询先按Alt再操作、客户端tick尚未更新altCursor的问题。
- 合并探针新增F15_HUD=true可选检查，生产包无注入：测试Mixin只提供明确标记的synthetic Alt状态，真实游戏内调用HeadTrackRenderer/CraftClient原处理器，验证未Alt滚轮归油门、Alt游标移动且aim不变、Alt滚轮不改油门、释放后继续aim；字段/输入在finally恢复，异常记验收失败。不代替真实面板点击/实体锁定验收。RenderTick另核对高空第三人称6m高度与横向误差；记录实际六型号profile/dwell参数，仅作为部署运行参数证据。探针SRG编译通过，未启动游戏。

- 综合封存a87c3eb1c70e完成3m05s，dirty=false，CRC/三seal通过；candidate-a87c3eb1c.jar SHA256 077b12494527e56dd1b98a12aa881a0ea81c8d2fd5dbe15efa431b0ccc5ce718，未部署。发现BrokenArrow新PID35944工作集约10GiB、创建时间2026-12-08 12:32:57.923+08，与8c7f6后半程重叠，因此该轮全程FPS另有外部干扰，不能用于提升结论；已询问用户是否仍在使用，未关闭它，没开MC，Gradle已退出。
- 8c7f6 JFR起始04:31:32 UTC、218s。部分Render/Server ZAllocationStall在04:32:03(124/106ms)及04:32:25(96ms)发生，早于BrokenArrow启动，不能全归因于外部游戏。显式分配窗口04:31:37..04:32:50，丢弃每线程窗口首样本后，radaraddon-base-height-0/1中CubicSpline流式映射、NoiseChunk临时函数为主要采样项：单栈约897..1082MiB加权估计、101..146样本，不是精确分配量。过滤栈与窗口输出已归档，完整JFR未复制上传。JfrAlloc新增可选结束时间参数。
- 因此追加同批高空采样裁剪：船体native查询后，仅当上一点/当前点均高于维度maxBuildHeight+1且按当前下降速度20tick后仍高于上限，才停止新的地形请求。已排队旧低空段继续补查；GroundContact补查旧段之后，不把整段位于世界最高建筑高度之上的新段加入队列。不会关实体tick、渲染或船体查询；接近地形提前恢复，世界自定义高度按实际level读取。GroundSamplingCheck 103727个边界组合通过（不是这么多功能），涵盖跨越高度界、快速下降、自定义4096、pending与非有限值。此追加改动尚未重封存，a87包不含它；下轮应统一封存后测收益。

- 最新综合源码2d23fee16已reobfJar/sealCores成功2m23s，含高空采样裁剪；dirty=false、CRC/三seal/无Work明文核对通过。candidate-2d23fee16.jar SHA256 5c56d6d2c03da6fea6ec2655ad40c3ad8f427ef2b0391b326b72212774cd758f；探针587da6dfc415c7ed6d5a20e60b2f01e5ca4c2d73465517786b27014d18ae0330，11个归档源文件与外部台架指纹一致。未部署/未实机。BrokenArrow PID35944仍运行约10.8GiB，等待用户答复，未关闭、未启动MC。workspace check仅原交接13.5KiB和4篇旧经验超限，本轮索引7634bytes/50行过，未改无关文件。

- 12-08 用户要求先完善源码，暂不启动游戏。本批继续修改ChunkFreeWeapons/Contact/Policy：地形与船体结果统一携带原线段tick、段内fraction和shipId，保留最早候选，等待更早未决段后才提交接触，取消/传送清理候选。船体瞬时失败在原10tick期限、每世界32查询预算内最多三次尝试原线段；确定miss/取消等不重试，未知仍计数，不冒充已检查空域。
- 地形历史段补只读驻留区块的真实形状射线，解决区块后来加载而历史段既未由原版检查、又被高度图跳过的缺口。精确命中位置之后的未知列不再延迟该命中；之前的未知列继续等待。新ContactOrderCheck共46项通过，包含返回乱序、tick优先、同段fraction、重试期限/次数、未知前缀与命中后缀。
- 边界仍保留：高度图是近似地形，船体查询使用处理时的姿态，移动靶历史姿态尚未补偿；超预算/过期记未知，不能保证任意负载下无漏判。该批不宣称实机通过；旧2d23fee16封存包不含以上修改，正式整合包未替换。

- 本批最终compileJava --offline成功1m4s（contact-final-compile.log），含驻留区块补查和命中前缀限制；无新MC启动、未部署。

- 12-08 移动靶补修：服务器提交时捕获prevTick/current姿态，将弹道两个端点分别转入对应船体局部坐标；不可变NativeShipRayFrame随请求与重试保留，物理阶段不再拿排队后的新姿态重解释旧弹道。静止弹体也检查移动船体。结果保留局部接触点，最终起爆时重新投影到当前船体位置，避免对着船已离开的旧世界位置起爆。该方法是tick内相对线段近似，不宣称任意高速旋转的连续曲线精确求交；现有粗筛64格余量不等于无限速度保证。
- 使用实际Krunch体素的批处理检查15项通过，新增横穿静止弹体、输入矩阵后续变更隔离、重试沿用姿态、旋转端点和局部接触点；不是游戏验收。初次完整编译暴露本地Ship编译接口缺少两姿态getter，已改VsPhysics内部缓存反射获取，实际运行VS2.3 javap确认接口存在。最终compileJava成功51s。

- 综合封存eca12e17a，reobfJar/sealCores成功2m37s，CRC/三seal/无Work通过，SHA256 e4571ddd52e66279712422015b340a06176d675c959ec80f36b9a2bfd0c41337。隔离运行20261208-142949-candidate-bc977正常END/exit0，flight4440、above400=2764、above500=1953。HUD synthetic9项+相机6m通过（真实调用生产输入处理器，不代替物理鼠标点击完整雷达面板）；相机lift6.0、horizontalError0，六档实际profile已记录。
- 碰撞结果：普通墙49/49拆除；静态无driver诊断nativeContacts1、terminal=true，末次625块均unavailable所以不能声称该诊断拆块已核实；未加载陆地terminal=true。真实KH31挂架FIRE338.02m/s/full=false/ticking=false，native命中后起爆，dt80读取确认250/625拆除、unavailable0；dt160已释放关注导致625不可读，不能覆盖前次成功或解释成修复丢块。载机持续约350m/s。完整证据candidate-bc977；本轮含靶场、爆炸和HUD操作，平均102.44/low14.96不是性能对照，不据此宣称FPS收益。

- 同一探针、同一航线、13/DH64、单MC、无碰撞/HUD操作的一对性能复测：base-02be2与candidate-eba05均END/exit0。400..4400tick平均81.93→97.99 FPS，1% low13.20→20.90，>50ms66→38，>100ms19→11，最长580.59→355.95ms。爬升low15.44→50.46，俯冲21.37→45.52；垂直合格249/250样本，误判183→0。水平段>50ms36→37，不能宣称水平长帧已稳定减少；本轮是高空航线，不冒充低空证据，单对不等于多轮稳定保证。
- 新版筛选JFR未抓到Render/Server>=70ms的ZAllocationStall/ThreadPark/MonitorEnter；DH读锁等待累计39ms（>=15ms事件），SamNode绘制等为CPU采样热点。并发GC的178..324ms事件不是同长STW暂停，不据此认定356ms帧根因。JFR全量留本机，只归档过滤文本。

- 15:09 按既有授权备份替换海猴为eca12e17a/E4571DDD，回读一致，备份deployment-backups/20261208-150912。仅海猴客户端，未同步专服/未启动正式游戏，13/DH64与存档不改。当前仍不宣布全部验收完成：六雷达实际目标侧后扇区/锁定耗时、物理HUD点击、移动靶实机、水平与低空长帧稳定性尚缺完整证据；代码及本批已有实机结果交付，不以部署代替这些结论。

- 雷达专项c69cb：实际六天线与地面控制台+450m静态VS羊毛靶，8用例仅范围外130°拒绝项通过；部分型号仅首回波、未形成稳定锁定。此时尚未区分目标持续加载/静态目标数据与扫描问题，不能当成六雷达已通过。第二轮b55ea改120m且加诊断，建靶同步组装卡在ShipAssemblyKt→ServerChunkCache.getChunkBlocking，尚未进入雷达；线程栈归档。仅结束已核对独立目录的一次性PID12820，正式存档未使用；后续改用已经跑通的VMod队列蓝图放置避免这个建靶路径。

- 雷达4fb81使用真实F15蓝图静态靶后仍出现仅首回波。正常诊断queryAge持续增加，表明扫描停止而非回波强度不够。审查探针发现玩家虽creative但未开启飞行、无站立地板，从y251跌落后离开悬空雷达范围，HEADTRACK注册清理，SensorTickGate正常拒绝重扫。c69cb/4fb81因此不用于宣称产品扫描失效，也不能当成通过。补3×3平台、player位置和gate日志，保留原失败结果，不改产品门控。

- 雷达15e27补玩家平台后5/8通过，但目标诊断显示首轮仰角从+9.3°变成-57°，靶机实际下坠；因此不能拿预设位置判定扫描边界。探针改为每tick解析当前live船对象并校验冻结成功，增加实际靶位置记录；不改变生产扫描判定。保留失败日志。

- 雷达daa21实机8/8通过、正常END/exit0。玩家平台及live靶船冻结校验生效，各SAMPLE靶位置恒定。六型首次回波/首次稳定锁定tick为36/76、11/41、28/52、60/72、26/36、32/56；首次回波后捕获40/30/24/12/10/24tick，最高型本轮受搜索/跟踪槽调度影响为24tick，不能用离线理想8tick替代。最高型110°为16/24tick，130°400tick无回波。原始日志与可复现探针已归档；实际HUD画面与垂直边界不由这8项代替。

12 月 9 日玩家补报高速红外无热源、雷达丢失后难以重获。本轮观测与机载 HUD 修复的源码、前后对照和实机验收条件见[高速 VS 目标重新发现](2026-12-09-vs-target-reacquisition.md)。
