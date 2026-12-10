# 战区飞行 TPS / 帧率停顿

- 执行/构建：本会话 Codex；独立审查 review_pac；源码基线 integrate-sead-dead-20261210 @750307567，现装529ca4787d33 / C6405611。
- 用户要求：战区新/旧区域飞行均需流畅；暂无法补客户端 Spark。不能把局部优化或编译通过写成流畅已验收。
- 输入：用户 farmesh-flight-1796922751492.txt / frames.csv；Spark https://spark.lucko.me/HDNLNkAU7J，原始采样与调用树在 build/perf-20261211。latest.log 分组后读取同时间段。
- 81.8s/2547帧，均32.10ms、1%low6.4、max431.51ms，108次GC累计计数5839ms（不可直接等同全部停顿）。最长两帧Render CPU328/265ms；Spark仅Server thread，无客户端函数采样，客户端根因仍待定。
- 服务端107320ms采样：约12%在tickChunk的生物群系读取等块；4.5%乘员findSupportingBlock等块；4.5%其他Entity.baseTick等块；2.7%草蔓延等块。37.2%的park是服务器正常等待，不能一起归为阻塞。日志01:16:42报落后4967ms。
- 当前阶段：已修特定天气/乘员等块读取、导弹高度重复构图；正验证道路按网格选择缓存、城市固定8格缓存和后台并发预算。不得放宽全局RiderNoWait的hasChunk守卫（历史CC空BE崩溃），保留地形/河水/路由结果和画质。正式存档/配置/安装包未改。
- 验证：自主使用冻结世界副本和真实F15，约100m/s、低于300m并持续转弯；分别记录新/旧区域和真实PAC交战。独立方法检查、构建封存、真实Forge/C2ME差分和相同探针飞行对照须分别记录，不能用局部通过冒充全部流畅；无需用户再提供材料或确认。最新源码/实机/未验状态见末节。

## 用户补充与自主实机
- 用户明确追加目标：约100m/s，低于300m并转弯机动掉帧；PAC发射后TPS卡顿。无需再问问题，自行读日志、技术卡并运行测试。已读TK-017与现有Windows完整包台架；原进程已自行退出，不强杀或修改正式世界。
- 原世界`新的世界`，种子1035533366142517453，主世界战区；单PAC测试已启用，节点1=(8861,78,13295)。原玩家最后位置约(7859,95,13301)。日志有PAC2/PAC3_MSE/S400_9M96E2发射爆炸，城市/道路线程及约5000物理体素区块。
- 冻结独立世界副本和原日志/帧文件/529ca4787d33安装包于D:/CodexBuilds/flight-stalls-1211；1421MiB，世界不使用硬链接。每轮再完整复制，mod依赖只读复用。
- Spark VM参数证实Java21.0.7、G1/15GiB、32MiB region/50ms pause goal。既有台架原是ZGC，已改成此次实际G1参数；画质配置沿用13/6视距与VSync，窗口1600×900单独记录。
- 新探针真实VMod F15C AC0蓝图→真实坐席→CraftSessions100m/s，控制准星连续转向约700m半径、230m高度；低空与PAC两例。PAC例调用真实/campaign test pac流程，等待清理；统计实际导弹/飞行轨迹，JFR含Render/Server/物理与GC。测试探针在外部台架，待稳定后归档，不进发行jar。
- 窄修复：天气仅BIOMES,false，优先FULL并保留holder已完成BIOMES future（不挂票/不join）；支撑只在onGround且movement=null的移动CreateSeat玩家原findSupportingBlock内。正常地面/VS碰撞/下船/远列不变，未知支撑记录可暂空。独立49生产方法检查及750307567旧码反例通过；compileJava通过。Mixin正式命中及性能收益等待实机。

## 第二轮诊断 / 尚未验收
- 初始三轮探针错误使用level.players第一个元素，命中AiBoundFakePlayer；飞行和客户端视角未绑定真实HseBench。所有FPS/TPS成绩作废，不作为A/B验收。第三轮有S400发射，但也不是有效PAC对照。新探针按真实玩家类型和HseBench名字筛选，并记录客户端坐席/坐标；PAC改按实际位置维持节点700m圆周，避免TPS降低把按tick转向航线拉长。
- 初始JFR仅作热点线索：DH地形采样ThreadLocalMap.Entry估计多GB分配；道路worker持续getBaseColumn重建NoiseChunk；机载挂载模型占Render采样较多。不能把分配权重当精确实际分配或把线程采样当全部帧耗时。
- 扩大本会话范围：TerrainWorldSnapshot.close保留null槽、SamNode普通draw改SamMeshVertices完整顶点接口。快照真实生产类独立25项生命周期新旧均过；每次绑定64B→32B微测，不保留world/snapshot/scope。模型真实MC默认接口500项位置/法线/颜色/UV/light/overlay/顺序相同；独立审查实际Embeddium/Oculus完整接口仍触发endVertex扩展。尚无游戏收益结论。
- 显式Shadow别名m_8364_已按真实SRG字节码核对；此项目发行jar无refmap，不能依赖默认remap。构建与真实启动待验。

- 候选源码d6638c07dda7 / clean，reobfJar+sealCores通过，SHA256 0869c4306a5b095ee909fd27c812772ae00ed65209f016144c6415ece70a6955；仅外部隔离测试，未部署正式包。最终jar显式Shadow别名已核验；候选真游戏已加载世界并真实HseBench驾驶。
- 020806基线真实玩家起飞50tick被近距S400/TOR击毁，记录INCOMPLETE，不作为A/B。后续PAC改为3000m距离、飞行300tick后调用真实重置；需确认实际节点和PAC2/PAC3参与，不能只看全局导弹数。
- 021946候选低空位于大陆海岸，截图确认F15与真实相机；首圈出现减速。仍需同探针原包对照，以及大陆腹地/新区域和PAC发射场景，不能仅凭海岸环绕验收。
- workspace.py check存在历史交接/经验长度超限，未扩大任务去重写其他会话记录。

- 有效海岸A/B（同探针、真实HseBench、END2200、tick300起）：原包022514平均40.73FPS、1%low7.12、35帧>100ms、墙钟TPS18.75、最大tick事件3.75s；候选021946平均40.16、low5.08、89帧>100ms、TPS17.06、最大11.76s。仅一对且轨迹受卡顿影响，不支持候选整体收益；禁止以旧作废样本报提升。GC事件原111次/5.14s→候选89次/4.22s，仍未解决流畅性。
- 候选tick328按epoch/nano与JFR窗口对应18:22:52.617–18:23:04.377Z；Server阻塞栈Entity.handler$bej000$baseTick→Level.getBlockState→同步等块。debug.log混入列表+实际sliceanddice-forge-3.2.0.jar字节码定位WET_AIR灭火判断。新增owner范围compat/WetAirReadTransform、MixinEntityWetAirNoWait、plugin+json：指纹+MixinMerged来源限定单一调用，真实移动乘员缺失脚下世界列只延后湿空气判定，保留已加载/客户端/普通实体/船坞读取。
- 正则匹配merged handler方案经独立审查否决：Mixin0.8.5 MemberMatcher maxMatchCount为MAX，InjectionInfo跳过MixinMerged方法。改用已有Canary式postApply单调用桥接，不用require=0掩盖未命中。第二候选仍在验证构建，未部署。

- 第二候选源码ae87b9d9745a / clean，reobf+seal过，SHA256 9afd8b6a4e0aba3e23a8afb0912bdb74a1683fbb1c89c51d45bf6598dab985ac。024317真实启动打印wet-air read bridge matched=1，海岸同FF995探针END2200：TPS19.62、最大tick事件748.9ms（原包18.75/3749.5ms）；FPS36.54、1%low3.25、max1217ms，客户端仍未达标。仅一对，不报稳定收益。
- 第二候选frame400的1.217s窗口（18:46:27.696–18:46:28.914Z）只有约114.5ms GC，Render CPU采样很少，无Render ThreadPark/Monitor/Sleep事件；尚不能归因Java热点，需补帧CPU/GLFW阶段或前台运行排除后台窗口调度。别继续把GC当全部长帧原因。
- 023350 PAC 3000m真实玩家END但全程无PAC发射，radar无航迹，节点placed=false；此场景不满足交战验收。
- 最新PAC隔离探针：700m圆周/290m高度、节点49块强制驻留、测试副本tor_range=500，飞行300tick重置PAC；pac-full则重置时恢复tor_range=2500。不改正式存档或生产防空规则；仍需验证真实PAC2/PAC3发射与库存下降。024855-base-d1b91当前运行中（会话1151），不要并行另开MC。
- low保持冻结FF9956218563B2A1E388DE30B959F034E9E5713C1072A2A2CBBF6609C54680ED探针，不与后续PAC探针混配。工具源码归档tools/ai/flight_stalls_1211/game，原数据/世界仍只在外部D:/CodexBuilds/flight-stalls-1211。正式海猴仍C6405611，未部署候选；目标未完成。
- 更新：024855 PAC隔离试验已在准备阶段超时退出，持续提示未找到已加载的控制学Lua飞控；没有进入采样或交战，禁止纳入结果。下一步先分组该轮日志确定准备失败原因；目前没有测试MC在运行。

## 真实 PAC 交战与座椅漏项
- 024855 的 Lua 查找失败经日志确认是预热阶段 PAC 已击中静止飞机，不是控制器加载故障。新隔离探针先重置节点、预热暂停防空、flight300 恢复防空；冻结 probe-pac-prepared-v3.jar / E2AF0AC5F0BB42C12FF88C426626A5F2C5F3678A22648A940655AB5FA678BC1E。真实 PAC2/PAC3 库存下降并命中，未禁用伤害。
- 025437-base-df415 与 030026-candidate-c705f 均真实转弯飞行并交战，分别因飞机受损离座在1303/1009结束（INCOMPLETE，不能冒充END验收）。共同300..1000窗口原包/ae87：墙钟TPS13.33/14.68，tick事件max3.53s/7.06s，FPS13.08/13.31；只有一对且轨迹/受损时刻不同，不支持目标完成。
- 候选tick320（19:04:00.022–19:04:07.082Z）的JFR仍有 Entity.radaraddon$wetAir→同步getChunkBlocking；发现真实飞机为radaraddon:seat_2，而原RiderWorldHeight和support guard仅接受create:seat。此前海岸运行没有证明乘员窄修复实际命中，不能把TPS变化直接归因于该修复。
- 新范围：RiderWorldHeight.isFlightSeat统一识别上述两个已审阅座椅，support/wet-air沿用全部原世界/船坞/驻留/速度限制；其他座椅仍排除。56生产方法检查和旧750反例过；独立审查补充实际座椅与ae87反例中。
- 030950-candidate-18f4e运行诊断探针：逐帧CPU与>70ms线程栈，仅定位、不纳入FPS验收。已观察到纹理/顶点上传native调用及客户端tick追赶，尚未证明单一根因。JFR ThreadAllocationStatistics在024317记录111s约173GiB实际线程分配，道路worker占42.35GiB；不是ObjectAllocationSample估算。未擅自关闭道路、降低画质或改正式配置。
- seat_2独立复核无阻断：SeatblockBlock.sit在原船坞block创建座椅并正常startRiding，座椅无positionRider坐标改写；既有双船坞边界成立。36项两种座椅湿空气边界、29实际ASM/JVM、56读路径与旧支持反例过；ae87真实旧missingWorldColumn在seat_2正向准确失败。030950诊断已END2200；下一步封存含座椅修复的候选实测。
- ff1b4f6a9d9c / clean reobf+seal通过，SHA256 a5a7af2dc593b6a82b7cbcf0a524aad538c37bd82e61db060d78603b55f5ecce。031747-candidate-41e7f正在同PAC冻结探针复测；截图确认真实座椅/战区低空/100m/s飞控。正式包仍C6405611未替换。
- 030950最长采样帧flight331为840.76ms，线程CPU187.5ms；JFR该窗口无GC，18个SafepointBegin合26.54ms、VM操作合5.61ms。03:13:02附近machineTotal98.72%/JVM94.70%，线程CPU热点主要道路与4个DH World Gen。尚不能由单次相关性判定唯一根因。准备了FLIGHT_VISIBLE=1前台窗口对照路径（语法过，运行待验），其余冻结世界/画质/依赖/静音patch不变。
- ff1b PAC 031747真实PAC2/PAC3多次命中后1309离座结束。共同300..1000窗口TPS12.19、FPS14.30，最大tick4.41s：整体仍未解决。tick666完整栈是真实ServerPlayer→Forge body-fluid→VS afterFluidStateUpdate→Level.getFluidState等块；tick626=3.74s来自草方块随机tick setBlockAndUpdate→邻居读取等块，暂不动草传播语义。湿空气仍有少量等块事件，需按发生时间区分座椅失效/低速等原边界，不可简单扩大全局门。
- 新owner范围：FlightReadScope.FLUID、RiderWorldHeight.missingFluidCell、MixinEntityRiderFluidScope、MixinLevelRiderFluidNoWait、json。仅非Fake移动两种船坞座椅玩家、与当前身体相交的未加载世界格，延后流体检测；已加载和船上流体原读、AircDry原调用保留。独立字节码确认真实Forge47.3.32/编译47.2.0均有无参和Predicate两个方法，VS原混入指向无参HEAD，必须双wrapper+finally，不能只凭JFR同名栈猜描述符。实现已写，独立专项进行中。
- 前台诊断032340因静音自检源码路径写错在启动MC前失败；已修为background-audio/SilentProbe.java，032356-candidate-a2ca4/PID4120启动中，候选仍ff1b，FLIGHT_STACKS=1，仅诊断不是FPS验收。
- 草方块增加单独ReadyGrassArea/MixinGrassReadyArea：仅强化原随机tick的两处isAreaLoaded守卫，原false直接保留，原true还需原radius1/3涵盖的至多4个列全部getChunkNow就绪；否则延后本次随机tick。没有改全局hasChunk或丢弃邻居更新。此改动不保证覆盖守卫前canBeGrass读取或更远递归邻居链。
- 独立review_pac复核：fluid真实Forge/VS方法描述符与无参HEAD覆盖检查、100项生产scope/helper/hook边界过；草真实两个调用点、10115项生产整类与wrapper检查过，包括极值/负坐标、原false、已加载、异常、非真实world。完整Mixin/游戏待下一候选验证，测试不能代替实机。
- 前台032356已END2200：300起FPS33.36/low3.04/max1042ms，TPS19.73；1000起FPS44.78/low8.98/max194ms、TPS20.00。仍不流畅，不能仅归为后台桌面。后续准备单一配置变量FLIGHT_DH_THREADS=2（只改测试副本DH并发4→2，画质/视距不变，尚未运行），检验后台竞争假设。
- ebd328b10首次构建未过：项目编译MixinExtras0.3.5没有WrapMethod（真实运行别的依赖提供新版，不能据运行栈假定编译API）。已改现有WrapOperation包baseTick的唯一m_20073_()Z body-fluid调用，Named/SRG group min1/max1；该外层调用覆盖Forge两重载及VS无参HEAD，返回后的眼部读不在scope。不升级依赖。独立实际Forge调用链和0.3.5 API真实javac、108项最终生产方法边界过；compileJava过，准备重新封存。先前“双wrapper”方案已被此入口替代。
- 最新候选08ce1c11dad5 / clean，完整reobf+seal成功，SHA256 c6c49173defa7c91c78d706f06baf7a55edfec6df1074c1faf21232df2d9426b。033826-candidate-bb84e同冻结PAC探针启动中，外部进程会话22154；不要并行另开MC或在采样时重构建。之后仍需客户端DH并发对照及大陆腹地/重复航线，未部署正式包。

## 04:05 继续定位（目标未完成）
- 033826 的 JFR 在飞行160启动，启动延迟使控制输入超过2秒，162即INCOMPLETE；属于探针干扰，不作交战成绩。v4改在已坐稳、尚未开启飞控的预热期启动JFR，冻结SHA311CD7EA；保留产品飞控超时边界。
- 034936-candidate-f887e / 08 / PAC v4真实交战至1541后INCOMPLETE。300–1000墙钟TPS13.91、平均FPS10.21、最大tick597ms；JFR未见旧body-fluid/grass的>20ms等块栈。不同探针不可直接作v3/v4总体A/B；持续TPS和FPS仍差，未验收。
- 同ff候选/前台/冻结8f诊断探针：032356原DH4平均33.36FPS；034246 DH2平均40.02/max1199ms；035614 DH2+自研ground线程2（原auto=8）平均41.24/max1100ms、TPS20.43（含追赶）。均END2200，但长帧未消失，单次均值不代表稳定收益。只修改各测试副本，正式配置未改。
- 当前040227-candidate-ed79e / 08 / inland-v2：起点(20000,290,9000)，原冻结世界该点未生成，名义环线128点仅2已生成；实际轨迹仍需复核。增加server CPU累计值和客户端wait/block计数，监控版只作诊断。此轮无DH/ground线程覆盖，保持原质量/并发。
- 交战JFR 19:53:04–50Z两个base-height worker各约1280样本；生产AmmoHeightWorker每区块9×9=81点，旧AmmoVanillaHeightColumn逐点创建NoiseChunk图。新owner范围AmmoVanillaHeightColumn/Sampler与ContinentNativeColumns公开floorHeight：复用既有有界原生插值/含水层缓存，网格/地形snapshot/失效门不变。实现初稿，独立审查/逐点真实MC与分配基准待验；不把源码推断当性能完成。
- 040227已END2200，tick300起43.21FPS/1%low9.25/max267.83ms、16帧>100ms、墙钟TPS20.32/max事件898ms；高度290.4–297.2，实际速度中位133.2（初期超速慢慢减速），不是精确100m/s验收。Server CPU/墙钟0.354；最大事件811中CPU203ms/墙钟898ms，同窗GC36ms、日志有RiderChunkGate已挂票未FULL等块及TAOV generate around；JFR没有>20ms Server park不等于没有较短managed-block轮询等待，不能由absence断言全部无阻塞。
- Ammo复用独立review_pac无阻断，build/ammo-height-independent.log真实MC573项过：7种原版settings/裁剪/负坐标/64LRU/线程隔离/失效/私有包区域快照。真实4×81点冷采样旧CPU328–375ms、新31–47ms；旧分配304–308MB、新16–17MB。warm CPU低于Windows计时分辨率，不称零耗时。基线固定a5704da9570e原文仅类名重命名。首轮因独立Bootstrap未调用BlockState.initCache、所有固体谓词为false而无效，已加入真实24135状态初始化及石头/水/非空海陆断言。独立runtime不是实际整包混入证明；已准备FlightHeightValidation预热期324点同输入旧路径对照，待封存新包执行。
- cf8d5b08dc13 / clean完整reobf+seal过，候选SHA7858a55c4bfcc288fb3d9c394204daac56fc7f09e003fd7516a7592700ef0581。校验应只断言三个封存Work不存在，不能用所有*Work.class：许多正常工作类合法存在。该过宽工具断言已纠正，未动jar。
- 041817-candidate-9ec9a：新height-v1探针预热真实Forge/C2ME模组混入环境HEIGHT_RUNTIME_PASS checks=324 min=33 max=120 snapshot=true，新capture.sample与旧同输入detached getBaseHeight跨PAC/腹地/海岸/负坐标全部一致。实际PAC3_MSE命中ship48，1213离座INCOMPLETE；300–1000 TPS19.97、FPS13.26、max tick496ms/max frame357ms。是新探针诊断，不能与v4直接声称严格A/B。
- 固定PAC v4复测042503-candidate-8e5bf / 同cf源：真实交战1826离座INCOMPLETE；300–1000 TPS17.56、FPS13.16、max tick347ms/max frame295ms。对应旧08的034936同v4为13.91TPS/10.21FPS，单对有所改善但仍不流畅，尤其FPS未解决。
- 客户端CPU/墙钟041817平均57/75ms每帧，GPU两次飞行读数15–25%、约1.1GiB显存；进程Normal优先级/FFFFFFFF亲和32线程全开。042503交战整机CPU Time76%、Utility137%、性能179%基频；CPU竞争仍是候选因素，不能仅因低GPU利用率确定单一根因。
- 当前043033-candidate-e8fca / cf / 固定PAC v4，外部会话50146、PID44232：仅测试副本组合预算DH4→1、自研ground auto8→2、C2ME9→4，画质/视距/存档模板不变；目的是检验后台总并发竞争，不能将组合结果分别归因给某一项。正式配置/世界/安装jar未改，目标仍未完成。
- 043033已结束，1968离座INCOMPLETE；同300–1000窗口20.00TPS、21.50FPS、P99帧131ms/max153ms、max tick370ms。对照042503相同jar/探针，组合后台预算改善明显但仍不流畅，需新区域/既有区域复核；未正式修改配置。C2ME启动日志确认4→4；GPU29%、CPU Time61%/Utility123%（瞬时取样不当全程平均）。
- 下一步owner扩展ContinentNativeColumns+CampaignRoadNoise双高度缓存初稿：复用原生含水层/插值，一次获取floor与surface，保持Road owner/snapshot/river修正及原采样坐标。独立review_pac验证真实双高度、共享Ammo回归，以及32格稀疏/8格细网/密集探针CPU与分配；不得只拿密集81点成绩证明路网收益。未构建/未进游戏，City尚未改。城市现genTerrain的floor/water在8格memo两次genRaw取高度，也有重复构图，但需先证明新双高度在对应网格有效。
- 独立审查发现双高度首稿阻断：32格256点冷CPU旧313–328ms→新500–531ms，分配247→287MB；8格旧328–344→281ms/246→111MB；2格明显改善。不能全量替换。另旧road.column遇air-but-solid会在surface尚未找到时结束，必须保留其minHeight语义。已返修：NativeColumns新增batchCell=false按请求单列下降，仍复用16-block图/切片；原3参true用于Ammo不变；Road.column在river修正前surface<floor时恢复minHeight。新稿未构建、独立复验中，原573共享Ammo回归首稿已过但不代替新稿验证。City仍未改。
- 单列模式第二轮32格仍慢30–36%（344–359→469ms，分配持平），8格改为203–219ms/71.9MB，说明仍需按实际网格分流。第三稿新增owner road/RoadTerrain、RoadHeights：3参column(x,z,spacing)默认透传旧2参；RoadHeights传当前cell；RoadNoise spacing<=0或>=16和无spacing的旧2参全部保留原整列扫描，单独floor/surface也恢复原getBaseHeight。仅0<spacing<16使用单列缓存；不改任何采样坐标/网格/路由参数。四文件未提交/未构建，review_pac正在验证第三稿真实入口、默认透传、稀疏/细网性能和必要道路算法回归；无MC进程。两轮失败日志已保留，City尚未改。
- 第三稿经真实RoadHeights入口基准：32格旧313–344/新313–344ms，约247MB两侧相同；8格旧313–328/新188ms、246→72–73MB；2格旧344/新31–47ms、248→14.7MB。余等价性/算法回归仍由review_pac完成。随后新增owner CampaignCityNoise+CampaignCities：主线程批准门捕获脱离Level的输入，每worker原生缓存；原固定8格memo/floor/water、世界河水修正和未知生成器fallback保留。两城市文件未提交/未构建，等待独立审查与双查询基准；后续需整包城市/道路与旧genRaw差分，不能只拿独立计算成绩算FPS完成。
- 最终独立review_pac无剩余阻断：道路1413、旧切片9、共享Ammo573、城市598项过（真实私有包区域配方、河水、两worker、失效、原8格gen入口）。城市256点512查询最终CPU562–609→187–203ms，分配482→74MB；capture实际ServerLevel与Forge/C2ME混入待整包验证。探针height-v2已实际SRG编译：预热期增加实际CampaignCities.genTerrain ground/water对旧CampaignTerrain.genRaw的324点差分，并验证实际RoadNoise.capture后2/8/32三spacing对旧2参整列路径972点；不在飞行测量期间做这些额外计算。准备提交及完整封存。

## 05:19 同条件交战与腹地复测
- 源码ffc9b19795f4 / clean完整reobf+seal成功，SHA256 872d4ad108c6761cf76b5bc26676e93fdbad9ef1aba849dc435c7ccbc3095cb5。候选candidate-ffc9b1979.jar，构建日志build/perf-20261211/build-ffc9b1979.log。
- 050433-candidate（height-v2、DH1/ground2/C2ME4）：真实服务器主线程捕获后HEIGHT_RUNTIME_PASS checks=324 min=33 max=120 snapshot=true cityEntryChecks=324 roadChecks=972；实际Forge/C2ME环境新旧高度一致。PAC3真实命中后610离座，300–600仅18.54TPS/19.40FPS；诊断探针与短窗口不能冒充固定v4全程验收。
- 050959-candidate-2cd6c使用冻结PAC v4、与043033相同DH1/ground2/C2ME4配置和世界模板；1911离座INCOMPLETE。300–1000墙钟TPS20.008，平均FPS18.818，tick均33.75/P95 69.14/max361.29ms，帧P99 143.93/max267.55ms。对照cf043033的20TPS/21.50FPS，未证明城市道路缓存带来整场FPS收益；后台处理更快仍可能持续占满worker。不可用微基准代替流畅验收。
- 同窗JFR：town-search1658、base-height1470/1450、roads1451、Server813、Render666个样本；Render中BER139、FleetLauncher56、DhGroundMesh56、Xaero66，均为inclusive采样，不相加当精确CPU占比。道路线程已有历史MIN_PRIORITY饿死记录，不盲目恢复低优先级。
- 051654-candidate-5584c / ffc / inland-v2已启动，DH1/ground2/C2ME4，真实腹地20000,290,9000，需核对实际速度/高度及转弯；不并行游戏/重构建。原包仍C6405611，原配置/存档未动。
- 051654已END2200，tick300起55.456FPS、1%low12.10、P99 64.52/max205.99ms、5帧>100ms、墙钟TPS20.33（含追赶）、tick最大318.59ms；实际高度288.88–298.98，速度中位119.43，不能称全程100。1600–2200速度102.81–113.41、高度291.04–291.47，65.43FPS/19.98TPS；仍有206ms长帧，不算流畅验收。
- 真实轨迹对冻结模板只读region header：300–1000的36个位置中35个没有原region槽，1001–1600为30/30、1600–2200为31/31；表示原存档无这些列记录，不等于各时刻尚未被本轮预生成/折返加载，不能冒充新旧区域严格分组。
- 最长frame2062为205.990ms，Render CPU31.25ms。epoch/ns映射21:21:21.2–21.42Z内JFR GC265停顿174ms；原gc.log为GCLocker Initiated GC 8708M->6812M(9952M) 173.622ms，足以解释这次长帧大部分。其他历史长帧无同窗GC，不能推成全部卡顿根因。准备测试副本FLIGHT_G1_NEW_PERCENT=5单变量（原20，默认保持20），不改生产启动器。
- 原游戏terrainMode=legacy；已合PR31预期native，但这两种模式显示并不完全相同。新增仅副本FLIGHT_TERRAIN_MODE=native/legacy，记录metadata，未设置时不改配置。052158-candidate-117e2正在用相同ffc/PAC-v4/DH1/ground2/C2ME4仅切native；需画面和性能核对，不能以关闭远景作优化。原DistantHorizons.toml的enableRendering=false属于debugging wireframe，绝不能误认为关闭正常DH绘制。
- a57233e4e已推origin/integrate-sead-dead-20261210；最新游戏源码仍ffc9b19795f4，之后仅工具/文档变化。原运行包未部署。

## 05:33 剩余长帧与眼部等块
- 052158 native/PAC v4在845被PAC命中后离座INCOMPLETE；300–800约20TPS/25.67FPS，max frame373ms。早期flight100截图地面明显缺失，不能当等价画质收益；原生远景未验收。只读副本DH数据库：模板LOD0 7845条/PAC附近849，结束7883/879，并非完全没有PAC地区LOD。准备记录真实玩家block/chunk、DH查询和camera坐标及600tick后截图，不先断言坐标错误。
- 052609旧远景/inland v2、仅G1NewSizePercent20→5，END2200：52.79FPS、1%low9.85、P99 72.78/max214.07ms，22帧>100ms；TPS20.00但tick最大1603.92ms。实际速度中位99.63m/s、高度286.40–290.72，比上一轮航迹/速度不同，不作严格数值因果。没有稳定流畅收益，不将GC5部署。
- tick810窗口21:29:27.412–29.016Z，JFR明确出现Server ThreadPark经Entity.radaraddon$loadedEyeFluid→Level.getFluidState→ServerChunkCache.getChunkBlocking；ThreadPark累计88ms不等于完整1.6s，managed-block还能执行任务/短等。原日志6998 TAOV tried generate around，6999 RiderChunkGate票已在但FULL未就绪(1186,573)。旧MixinContraptionEyeFluid仅为AbstractContraptionEntity/LoadedEyeFluidProbe返回EMPTY，真实乘员漏掉。
- 新增owner mixin/create/MixinContraptionEyeFluid：只在this真实ServerPlayer、真实ServerLevel复用现有RiderWorldHeight.missingFluidCell；限制移动识别座椅、自己的body世界列、getChunkNow未就绪，保留FakePlayer/普通实体/静止/已加载/船坞及原contraption分支。不改全局hasChunk守卫。已交review_pac独立审查，未构建；当前游戏中先只读审查不跑重测试。
- 053129-candidate-c9d40 / PID40576 / session7443：ffc jar、native、DH1/ground2/C2ME4、G1原20、诊断probe-dh-v1 SHA BD655D7E76A8E6C70900B033B29867D9752237754947E5B682E0F04673732CC4。冻结旧v4/inland探针未覆盖，诊断新增每100tick坐标/每600tick截图，仅作定位。原始包/配置/存档仍未修改。
- 053129已结束（PAC命中后706离座）。DH_POSITION实际玩家block/chunk与DH返回完全一致，如t100=(9380,283,13793)、DH chunk=(586,862)，camera=(9403.9,295.9,13764.9)，均为世界坐标；船坞坐标误用假设被否定。flight600截图仍缺地面，native显示问题未定位，不采用native性能成绩作优化验收。
- 眼部窄修review_pac独立审查无阻断：69项新专项含固定a57233e4真实旧方法反例、pending票但无FULL、两种座椅、已加载水和排除边界；原眼部22项只补stub未放宽断言；身体流体108项及真实Forge/VS descriptor检查过。日志build/eye-fluid-{independent,original-regression,body-regression}.log。准备提交与完整封存；未把方法测试当实机混入证明。
- 3deeba616538 / clean完整reobf+seal成功（1m58s），candidate-3deeba616.jar SHA256 6ab5acf6559e45aa189ceed388b18a4b747d388182455f1b84e391ddd22559a5。053916-candidate-27eab开始真实腹地复测，冻结inland-v2、旧远景、DH1/ground2/C2ME4、G1=5；与052609保持同参数以隔离眼部改动，GC5仍不是拟部署配置。运行中不并行重任务。
- 新渲染线索（尚未改）：052609慢刻窗口Render栈多次TieredAirborneRadarItemRenderer→BBModelRenderer→GuiGraphics热栏绘制。该renderer固定硬件、time=0、纯cutout；现有FleetIconCache只接FleetItemRenderer，机载雷达图标未缓存。若后续采用缓存须验证四种模型/GUI比例/资源重载/边界裁剪，不能只扩大白名单后声称同像素收益。
- 053916 / 3deeba / 同inland-v2与G1=5 END2200：57.95FPS、1%low12.02、P99 62.75/max167.49ms、9帧>100ms、约20TPS；速度中位99.64、高度282.82–294.04。对应旧052609为52.79FPS/22帧>100ms/1604ms最长tick，单对改善但不算稳定验收。新最长tick811仍712.64ms；JFR旧眼部栈未在该窗出现，改为Entity.lambda$isInWall$11→getBlockState→getChunkBlocking，44ms长park仅是managed-block等待的一部分。
- 新owner扩展FlightReadScope.WALL、MixinEntityRiderWallScope、MixinLevelRiderWallNoWait、mixins注册：只包原Entity.isInWall()中的Stream.anyMatch，同步原predicate运行期间、仅移动真实乘员自身未就绪世界body格返回AIR；保留已加载格/VS船坞/非乘员，以及嵌套null遮蔽/finally恢复。客户端映射isInWall→bt、mcp bt()Z→m_5830_已查。独立review_pac正在验证实际Forge/VS调用、混合已加载固体与缺格、边界/嵌套/异常及旧回归；尚未编译构建。
- 3deeba源码GitHub推送两次因网络Connection reset失败；a57233e4仍为最后确认远端版本。不是审批拒绝，不向用户请求确认，后续重试。
- Wall独立review_pac最终无阻断：新test_wall_reads.py 98项，真实MC完整原isInWall predicate与BlockState/Shapes，仅把原anyMatch接生产wrapper；跨区块缺x15+已加载石块x16仍true，loaded石/水/air/slab、noPhysics早退、嵌套ordinary/不同玩家/同玩家、异常finally、线程隔离/四scope互不串及旧pending反例全部过。两真实Forge m_5830_唯一anyMatch、VS实际mixins无该目标、MixinExtras0.3.5实际API编译、json唯一注册过。身体108/眼部69/旧眼部22回归过。日志build/wall-*.log；新Wall整包混入及实飞尚未验证。
- 87dfdbda2f23 / clean完整reobf+seal过（1m56s），candidate-87dfdbda2.jar SHA256 2c80290d10ddf3ae823db409113dccaa2017ffb6b78e3f9b04571e2a7b9838e7；随后网络恢复，87dfdbda2已成功推送origin整合分支。
- 055353-candidate-30914，冻结inland-v2、旧远景/DH1/ground2/C2ME4/G1=5：END2200，56.26FPS、1%low10.92、P99 67.36/max210.35ms、13帧>100ms、约20TPS；速度中位103.70、高度289.97–293.19。Wall新混入正常启动，但整体帧率/最长tick未改善；tick811仍713.896ms，不称解决。
- 新JFR同窗21:57:18.86–19.59Z的Server等待改为Entity.m_217002_→LivingEntity.m_5806_→ServerPlayer.m_5806_，映射分别getBlockStateOnLegacy和onChangedBlock。真实Forge源码前者调用getBlockState(getOnPosLegacy())；无support时位置floor(x,y-(double)0.2F,z)，缓存support分支另有原读取。与之前body/eye/wall相同，pending世界列的首个环境读取依次暴露，不放宽全局getChunk/hasChunk守卫。
- 新增owner MixinEntityRiderFloorNoWait及注册：仅真实非Fake移动座椅ServerPlayer、真实服务器世界、原脚下精确格与未就绪世界列，使用WrapOperation保留原调用链；已加载/缓存support异位/船坞/其他格均保持原操作。只包getBlockStateOnLegacy，不重写FrostWalker/移动音效业务。待独立审查/构建实飞。
- Floor独立review_pac无阻断：230项生产方法+真实MC Mth/BlockState过，y=100.2对(float)0.2F的floor=99而double0.2为100，原精确格跳过/异格original，60组负坐标与float邻界×双座椅、pending票、已加载石/水/air/slab、同receiver/同pos original恰一次、异常原样及排除条件均过。两Forge实际唯一Level.m_8055_与前序getOnPos链、VS getOnPos HEAD/legacy无目标、MixinExtras0.3.5整类编译过。build/floor-independent.log；getOnPos缓存support前序读仍未覆盖，新完整混入/实飞待验。
- c3c49c210完整reobf/seal过（1m57s），clean候选SHA256 B26E7D68EE5B0CA249C131B80B52DB576545AF335D3D460F3FE16E382091DE82，已推送。060859-candidate-fe0e6，同inland-v2/legacy/DH1/ground2/C2ME4/G1=5，END2200：52.67FPS、1%low10.48、P99 72.00/max301.93ms、12帧>100ms，20.13TPS、max tick176.31ms；速度中位99.65、高度289.86–291.79。此前811约714ms本轮810仅137.77ms，22:12:19–19.5Z JFR无Server长park且未见此前legacy floor阻塞栈；仅此轮服务器长停顿改善，帧率未改善，不算整体验收。
- 最新061403-candidate-c66ac / c3c49，固定PAC-v4、legacy/DH1/ground2/C2ME4，G1恢复原20；会话54360/PID31416，正在实测。原包和世界未改。
- 061403已结束INCOMPLETE1842；300–1000共同窗20.00TPS、19.65FPS、max tick431.24ms/max frame359.53ms。真实PAC2在06:17:32命中，后续受损飞机升至330米，不算完整低空验收。最慢tick320的22:17:17.47–17.92Z JFR是CampaignBases.place→FleetStructure.fill→部件neighborChanged→FleetRedstone.powered反复扫描，不是乘员缺块；根部件装配导致平方级重复扫描。
- 602fb3f17只将final静态TieredAirborneRadarItemRenderer纳入现有FleetIconCache。独立源码审查四默认cutout/无时间和NBT输入/GUI模型与reload无阻断，真实像素仍待验。完整构建1m54s过，但writeBuildInfo在文档提交前取到602fb3f1724d dirty=true；仅诊断用SHA C17C3714DB52460945CF5907B33710AD45C36DCC3ABB6C56C6AA8E5ECF9A095E，不作为发布产物。062252-candidate-8d57a静止阶段验证四图标实际原始/缓存两路RGBA和宽FBO裁剪；冻结probe-icons-v1 SHA46942048DD73A27667B80FF5301DE0BF68EEC57B4372BB00428C022C99F69D80，之后inland，G1=20。原固定inland/PAC探针不改。
- 新owner FleetLauncherBlockEntity/FleetLauncherBlock/FleetStructure/CampaignBases：仅战役所有权根部的fillCampaign期间，实例临时标志跳过本发射架重复红石扫描；原fill与flag3方块通知、其他发射架与普通玩家放置不变，结束对仍存活同BE根一次原neighborChanged同步power；异常finally还原标志、原异常传出，失败回滚仍同步存活根。既有requestNative拒绝CampaignBases.at非空的普通红石发射，未改变战役授权发射。待独立审查/构建实机。
- 84aa24144已推（首次连接GitHub超时、重试成功）；独立test_campaign_fill.py 1181项PASS。生产fill/canFill/owns/fillCampaign/neighborChanged/powered方法运行于显式同步通知fixture：80部件原80扫描/3240信号读→新1扫描/81信号读，80通知保留。嵌套/false回滚/异常/finally/根替换删除/其他架/普通玩家路径过；build/campaign-fill-independent.log。尚无真实Forge装配收益，不能用fixture代替。
- 062252图标逐像素实测失败并终止（未开始飞行）：scale3前三款RGBA零差异、非空且无裁剪；N036 1072个实像素中1068个cached比raw亮0–2RGB、alpha及轮廓一致。四模型均静态且路径相同，可能旧热栏缓存与新queue的缓存年龄/实时光照不同；未确认根因，不能只排N036或放宽断言冒充全通过。
- 7e8cf3b3e已推，撤下Tiered图标atlas候选，FleetIconCache恢复原状态；原失败PNG/报告与外部FlightIconValidation归档保留。改BBModelRenderer.renderFaces逐调用复用Vector4f/Vector3f，保留真实矩阵乘法与RGBA/UV/NO_OVERLAY/light/normal，并走完整VertexConsumer接口；继续每帧实时光照/动画/纹理，不做图像缓存。独立真实MC顶点差分和依赖接口审查进行中，尚未构建。
- 台架新增显式FLIGHT_GC=g1|zgen，仅副本诊断选项、默认仍原G1；zgen为Java21 UseZGC+ZGenerational且不带G1专用flags、堆上限仍15360m，metadata单独记录。当前只做Java21.0.7参数启动与Python语法检查，尚未跑该模式游戏、未采纳到正式启动配置。
- BB独立验证1254项PASS（test_bb_vertices.py/BBVerticesCheck.java，build/bb-vertices-independent.log）：真实生产新旧renderFaces→真实MC VertexConsumer/BufferBuilder NEW_ENTITY逐属性与逐字节一致；250随机矩阵含负/非均匀/非仿射、非1RGBA/随机light/非单位normal、空/无纹理/cull/order、真实VertexMultiConsumer双分发过。实际Embeddium MatrixHelper旧矩阵路径0差异，安装SodiumBufferBuilder完整vertex仍调用endVertex、Oculus fillExtendedData hook未绕过。真实vanilla BufferBuilder微测1600面×300旧CPU93.75–109.375ms→31.25ms；分配两边相同30,760,840B，不宣称减少分配或已改善游戏FPS。待clean封存/整包实测。
- workspace check：本轮lesson4971B；历史handoff17KiB及另外五篇非本任务lesson超预算仍报FAIL，未修改他人交接或经验，不是本轮运行阻断。
- bfcba9888b71 clean完整reobf/seal成功1m54s，SHA256 bc1dc63095a330673e4fa3dda65605f4c3e305c9c77d4ed317719afa02b2e4bd；已推，候选candidate-bfcba9888.jar。063625-candidate-fe11b，冻结inland-v2、legacy/DH1/ground2/C2ME4/G1=20，PID6608、会话23191，当前实飞启动中。通过真实Windows返回窗口选中Minecraft并切前台、启动画面核对；以实际轨迹/END/帧尾为准，不提前报收益。
- 063625 END2200：31.55FPS/1%low8.03/P99 100.47/max230.88ms、33帧>100ms；19.30TPS/maxTick3287.95ms，速度中位99.63但811后数次近0，高度277.10–291.83。不能以END或中位速度掩盖暂停。tick811 first-stall.txt CPU样本显示BlockCollisions.column→Entity.collide/VS collideWithShips→Player.travel同步缺块，GC仅其中40ms；tick874 worst-tick.txt显示Level.handler$isRainingAt→Entity.m_20285_同步等待。真正雨水注入为Slice&Dice3.2.0 LevelMixin，扫描pos.above(2)到pos的WET_AIR三格，非VS雨水hook。
- 064523-base-c2a84 / 旧c3c49，完全相同inland-v2/legacy/DH1/ground2/C2ME4/G1=20且显式前台，END2200：26.30FPS/low6.72/P99 119.35/max227.65ms、62帧>100ms；18.72TPS/maxTick6483.57ms，速度中位99.63、高度278.55–290.90。初段出现122速，轨迹与新包有差，不能严格量化源码因果。1600–2200稳定100速尾窗旧32.79FPS/19.96TPS，新bfc43.43FPS/20.00TPS。前后均仍不流畅；也不能把新bfc31与旧G1=5未确认前台53直接相减当BB回退。
- 2976411a5已推（ee6f1e6df主改）：新增FlightPassengerRead、Entity雨水精确两处WrapOperation、既有BlockCollisions新增独立body乘员字段。仅非Fake双座椅、真实同ServerLevel/主线程/世界与船坞分离、own body扩1格且两AABB全有限，missingWorldColumn先过再用movingSeat||既有fast携带延续状态；constructor和column重复边界，旧support/height优先顺序不变。雨水仅feet或floor(body.maxY)原两格，不主动执行第二查询，组min2max2；FULL/船坞/大sweep/其他实体/普通玩家均原路径。全局hasChunk/碰撞体素/旧fluid/eye/wall/floor资格不改。独立正式审查与专项正在进行，未构建。
- 现已读Windows Computer Use skill及guidance/confirmations/api；通过node_repl @oai/sky按真实唯一返回窗口激活两轮游戏。只有窗口激活和画面核对，无键盘飞行输入、无改用户桌面配置。当前两轮已结束，无MC；等待新rain/body检查后构建。ZGC模式仅准备，尚未实机，不当已验证建议。
- Rain/body独立review_pac最终无阻断：test_passenger_reads.py 166项PASS（实际旧collision反例、完整原rain OR及生产history/边界），旧scope56/history18 PASS，旧断言未改；只有旧fixture补新字段与throwing stub以保证原分支不误入新规则。真实Forge47.2/47.3两雨水调用及短路、实际SD三格HEAD读取核实，三个完整生产类对真实MC+MixinExtras0.3.5编译通过。FULL/船坞/静止非fast/不同世界/下船/大sweep/非有限box、列时重新检查与既有support/height保留；build/passenger-*.log。实际Mixin与飞行仍待验，微测world/VS为显式fixture。
- 2da587c9c0d3 clean完整reobf/seal成功1m53s，候选candidate-2da587c9c.jar，SHA256 4239b6ad10eccb38be4fa453664b00e5735238b3bdd6ab3c7afa30ed45917451。065902-candidate-3ccff正在原G1=20/前台/同inland-v2与后台预算实测；PID42400、会话30837，窗口启动画面核对过。暂未出飞行成绩；下一步收END/轨迹/最长tick栈，再继续真实PAC/pac-full和帧尾优化。GitHub最近两次测试/文档提交推送Connection reset，最后确认远端生产源码2976411a5；本地2da测试/文档保留待重试，不是审批阻断。
- 065902 END2200，2da新雨水/body正式混入启动成功：58.16FPS、low11.81/P99 62.01/max169.41ms、7帧>100ms；20.00TPS、max tick324.73ms；速度中位99.64、高度286.72–290.83，先前811–1000速度归零未复现。此前同条件bfc31.55FPS/3.3s、旧c3 26.30FPS/6.5s；单轮改善明确但仍有长帧、不算整包流畅验收。tick1588最长时间窗JFR无Server长park/CPU样本、无GC暂停，暂未解释该324ms，不能直接归因GC。原810本轮146.98ms。
- c9b21e6f0及前序2da测试文档现已成功推送，网络暂恢复。070500-candidate-df8ad正在同2da/冻结inland-v2/legacy/DH1/ground2/C2ME4/显式前台测试FLIGHT_GC=zgen，PID28548、会话58164。真实jvm.txt仅UseZGC+ZGenerational无G1参数，gc日志确认ZGC；堆仍15GiB。未出结果、未更改正式启动配置，后续仍需PAC与原TOR范围pac-full验证。
- 070500 ZGC END2200但18.70FPS/low2.85/P99 227.67/max722.86ms、121帧>100ms；17.33TPS、max tick7828.93ms，速度中位99.64、高度273.31–292.20，不能采纳此GC配置。tick852窗口23:09:41.16–49Z JFR明确Entity.m_20305_/onIsInBubbleColumn→getBlockState→getChunkBlocking；74ms长park只是managed-block一部分，CPU样本同链处理区块。此7.8秒停顿不能直接归因GC；gc.log启动资源阶段有Allocation Stall，但不代表飞行同窗。
- 新owner FlightPassengerRead.missingFeetCell、MixinEntityRiderBubbleNoWait、json：只包isInBubbleColumn原唯一getBlockState，真实非Fake飞行乘员/精确feet格/同ServerLevel主线程/未就绪世界列且movingSeat或既有fast延续才AIR；已加载、船坞、普通实体和外部方法wrapper保留。独立review_pac先只读核对，正式专项待游戏退出；不把其他未证实环境读取一律改AIR。
- 071154-candidate-02244正在2da原G1/冻结PAC-v4的pac-full实测，原TOR2500交战范围、legacy/DH1/ground2/C2ME4、前台、真实伤害，PID33504/session10003。尚未出结果，未改正式包/配置/世界；气泡柱改动不在此运行jar内。
- 071154 INCOMPLETE1858（飞机受损、Control lease ended），300–1858约14.17TPS/9.28FPS、max tick1454.31ms/max frame597.59ms，不通过。真实PAC3/S400爆炸日志及ammo下降确认交战；探针TRACK missiles只数FleetCruisemissileEntity，不含其他SAM，零值不能解释成没开火。300–1500渲染每帧平均墙钟102.23ms/CPU84.43ms，客户端有持续CPU负载。tick887同窗JFR是LavaFluid.randomTick→getBlockState→getChunkBlocking，非PAC发射架装配。combat-profile.txt：80秒窗base-height两worker、town-search、roads持续占CPU；Server主要区块tick/实体/序列化，Render含舰载架SamMeshVertices、模型/纹理/map更新。GC95次共4.99s最大81.96ms；不能仅凭总样本把全部负载归因一种组件，也不能拿本轮full与旧TOR500成绩直接当代码退化。
- ffb2d2217已推；气泡柱独立审查最终无阻断，新test_bubble_reads.py 179项PASS、两真实Forge目标唯一/整类编译过，实际VS Addition onIsInBubbleColumn字节码隔离执行保留空气舱短路与原路径。build/bubble-independent.log/bubble-vsaddition-bytecode.txt。原方法与外围OR/真实BlockState谓词、FULL/船坞/静止非fast/Fake/不同世界线程/精确feet/负坐标/原异常均检查；Level/VS仍为明确fixture，整包合并和实飞待验。新测试无旧断言放宽。准备clean构建。
- 9a1aac27a885/clean完整reobf+seal成功2m6s；candidate-9a1aac27a.jar SHA256 ad76f115bf0af1f9b55df5d78659d96b28b9ad0b0196205a217ef58a112c10bf。072423-candidate-09c62正在相同inland-v2/G1=20/legacy/DH1/ground2/C2ME4/前台复测气泡柱，会话49781。9a测试文档首次push网络reset，生产ffb已远端，后续重试；不影响本地真实游戏。
- lava阻塞对应真实Forge已有isLoaded/hasChunkAt守卫只验证票，随后FULL读取仍能等。新增owner MixinLavaReadyCells/json，仅加强原randomTick两处isLoaded与两版isFlammable的hasChunkAt结果：先调用原守卫，true且严格真实ServerLevel主线程才检查getChunkNow；不预扫半径、不改随机调用顺序、已加载点火/流动/事件保持原分支，不改全局hasChunk。自检注册唯一/diff过，独立专项与实机尚未跑，当前气泡柱运行包不含它。
- af33fecb5已推，包含此前9a测试文档；Lava独立专项最终3251项PASS（build/lava-independent.log），完整Forge四方法+200组FULL/负坐标/船坞随机序列、原事件参数及返回替换一致；三随机分支和邻列pending旧反例、false短路/异常/线程/特殊Level边界通过。实际VS LavaFluidMixin仅TAIL递归，不替换原守卫；双Forge目标2+2和整类编译通过。注意缺失可燃邻格按原unloaded分支跳过，可继续其他邻格；不是所有情况整tick统一推迟。算法来自真实源，世界/块/事件为fixture，实机仍待验。
- 072423气泡柱包END2200但31.25FPS/low7.61/max234.89ms、35帧>100ms；18.61TPS/max tick2945.75ms，中位速度107.95、高度267.63–295.58，811后掉速，仍失败。first-stall.txt(811/2280ms)和worst-tick.txt(852/2946ms)明确LivingEntity.travel(m_7023_)→Level.getFluidState(m_6425_)同步等块，不是已修的气泡柱。新owner MixinLivingEntityRiderTravelNoWait、FlightPassengerRead.missingTravelFloor/json：只包travel原唯一feet液体和摩擦方块读取，后者限制无support的精确floor(y-(double)0.500001F)，共享既有非Fake双座椅/主线程/同世界/未ready列/历史资格；FULL液体与原friction方法/缓存异位support/VS船坞原样。自检JSON/diff过，独立专项待验；不禁用整个travel或全局读方块。
- 独立审查沿travel后续源码发现确定未覆盖读：handleRelativeFrictionAndCalculateMovement→handleOnClimbable→onClimbable→getFeetBlockState，以及Entity.move碰撞后无条件legacy floor读；前者不依赖jumping/horizontalCollision，VS梯子TAIL不能阻止原读。同轮补MixinEntityRiderMovementReads：feet仅原缓存null时窄门HEAD回AIR且不写缓存；Entity.move仅ordinal0精确0.2F脚下，getBlockSpeedFactor两处仅feet/0.500001F精确格，保留移动/VS碰撞和第二个非乘员脚步分支。真实Entity feet字段f_185934_、getter m_146900_、move m_6478_、speed m_6041_已查；独立专项待验。前序61fdcd302两次push网络reset，远端af33，继续重试；不阻塞本地修复。
- b7d337470及61已成功推送。随后独立构造getOnPos缓存support在travel floor hook之前同步读的反例；2b133545a追加仅该方法原唯一getBlockState的wrapper，support只允许feet dx/dz±1、dy[-2,0]、long差值防溢出并复用既有资格，已加载/远处缓存/船坞与VS HEAD保留。2b两次push网络失败，远端最后确认b7，不影响本地检查。
- 独立test_travel_reads.py最终1222项PASS（build/travel-independent.log），生产travel/helper/MovementReads三整类真实MC+MixinExtras0.3.5编译通过。原fluid同步等待、原feet缓存空读、原cached support反例保留；真实水/熔岩/自注册模组液体对象、摩擦块同身份、原call次数/异常，精确float 0.2F/0.500001F，feet不污染缓存/FULL同位置恢复/已有缓存、完整getOnPos算法与真实fence/wall/gate竖向行为、support边界/long溢出均过。真实VS move HEAD/collide与getOnPos/getBlockPosBelow HEAD不被新hook抢占。当前只有fixture+真实类/字节码验证，组合封存与实飞待验；无MC运行。

- Travel最终1222包含898之后固化的实际VS字节码检查，以及把原身份资格矩阵应用到move/speed/support/feet缓存、三wrapper异常身份；未放宽断言。review_pac已停止写工具，无运行任务，可clean构建。

- bcfac2144405及前序2b均已成功推送；clean完整reobf+seal成功1m57s，candidate-bcfac2144.jar SHA256 102b5f4aedf072f60be54c7d72c66e032a7ce64b479094efa1d954393765a6a5，三.dat与精确Work移除核对过。074408-candidate-33533正在同inland-v2/G1=20/legacy/DH1/ground2/C2ME4低空复测组合lava+travel+MovementReads，session25858；尚未出结果。原C640包/配置/存档未改，后续仍需完整防空持续负载优化与交战复测。
