# 飞行乘员的只读查询同步生成区块

- 状态：阻塞调用链、正式字节码接线、座椅漏项与专项反例已验证；整体 FPS/TPS 流畅性尚未验收。
- 环境：Minecraft 1.20.1 / Forge 47.3.32 / VS 2.3 beta.10 / Slice & Dice 3.2.0，Java21；2026-12-11。
- 检索词：低空转弯、PAC后TPS、wetAir、getChunkBlocking、seat_2、findSupportingBlock、MixinMerged。
- 来源：[任务卡](../../docs/ai/tasks/2026-12-11-flight-stalls.md)；外部实机数据 D:/CodexBuilds/flight-stalls-1211/runs。

## 已确认的事实

服务器天气 tickChunk 的 BIOMES 读取、VS 乘员 supportingBlock 读取和 Slice & Dice 的湿空气灭火判断均可同步等待未就绪区块。JFR 中线程 park 时长不是整个 tick：等待期间主线程还会执行队列任务，必须按 tick 时间窗检查全部栈。

021946 候选的 11.76 秒 tick 经真实依赖字节码定位为 Slice & Dice EntityMixin.baseTick 的脚下 getBlockState。ae87 候选正式启动已打印 wet-air bridge matched=1，但 030026 PAC 仍有约7秒等待。原因是身份门仅接受 create:seat，而真实 F15 的 Seat2Entity 注册为 radaraddon:seat_2。成功启动和 Mixin 命中均不能代替业务条件实际成立。

SeatblockBlock.sit 在座椅原方块坐标创建 Seat2Entity，正常 startRiding；该实体没有另行改写乘员坐标。只接受精确两种座椅ID，并保留座椅位于船坞、玩家位于世界、相同真实ServerLevel、主线程、移动载具、近距列和已加载列保护。

## 修复边界

- 天气 BIOMES,false 查询窄 scope：已有 FULL 或已完成 BIOMES future 可用；没有则走原版噪声生物群系回退，不发起加载。
- 支撑查询只包围原 findSupportingBlock；已驻留列仍用原碰撞读取，不改VS甲板接触，不全局伪造空气。
- 湿空气只替换经指纹确认的 Slice & Dice 单次读取；未就绪世界列只能延后这一次灭火判断。不得推广到实体全部 getBlockState、方块实体读取或弹丸碰撞。
- 发行jar没有refmap，新增Shadow需检查真实SRG别名。Mixin0.8.5用正则定位其他Mixin的合并handler无效：MemberMatcher的匹配数量使InjectionInfo跳过MixinMerged。当前采用插件postApply，严格来源和唯一调用校验；禁止require=0掩盖失败。

## 回归与误判防范

1. 用真实非FakePlayer、真实座椅与客户端相机验证测试链。level.players的第一个对象可能是战役假驾驶员。
2. 同一冻结探针/世界/依赖/VM配置前后对照；PAC要检查具体PAC2/PAC3库存、发射和命中，全局导弹数不足以证明PAC参与。
3. 新旧生产方法专项：56读取、36两座椅湿空气边界、29真实ASM/JVM；ae87旧方法在seat_2正向准确失败。封存包实机确认身份条件命中。
4. 交战自然击毁飞机导致离座时保留INCOMPLETE；可以分析共同存活窗口，不冒充完整航线通过。
5. 低空诊断841ms长帧仅188ms线程CPU、无GC暂停，且整机CPU曾99%；不能把所有长帧都归为GC。背景桌面、线程竞争和图形提交仍需对照验证。
6. JFR默认ThreadPark阈值会漏掉managed-block内部短轮询；没有>20ms park不等于没有等块。结合真实日志、服务器CPU/墙钟和调用点判断。

## 导弹地形采样的持续开销

AmmoHeightWorker的9×9网格复用ContinentNativeColumns逐线程64-buffer，保留采样和snapshot失效；真实MC573项/整包324点差分过。微测收益不等于交战流畅；道路/城市稠密度边界见[高度缓存](terrain-height-cache-density.md)。

独立Forge mapped runtime仅Bootstrap不足：必须初始化真实BlockState.initCache，并断言石头solid、水非solid和采样海陆高度非空；否则新旧两侧都会回最小高度，形成假的等价通过。首轮此类成绩已作废。工具tools/ai/flight_stalls_1211/test_ammo_height_cache.py固定旧源码ref，避免提交后把新路径误作基线。

入口：RiderWorldHeight、MixinEntityRiderNoSyncChunk、MixinEntityWetAirNoWait、WetAirReadTransform、FlightReadScope；专项 tools/ai/flight_stalls_1211。

普通桥接接口禁止放Mixin配置包内；独立ASM测试不能代替整包加载。

眼部旧MixinContraptionEyeFluid漏真实乘员；pending票不算FULL。WALL只包原anyMatch，已加载墙仍true；floor保留float 0.2F。travel自身液体、摩擦、攀爬feet缓存及getOnPos前序support读须分别审；临时AIR不得写feet缓存。body小扫掠/雨水原feet和头顶格保留FULL与短路；VS船坞/HEAD及远处support保持原读。
气泡179项、travel/feet/support1222项、熔岩3251项及组合封存启动过；熔岩仅加强原守卫FULL，保留RNG/点火。074408为56FPS/20TPS，仍checkInsideBlocks等611ms；103949交战同链845ms。该方法原hasChunksAt只验票，区域缺FULL应延迟整次回调，不能给entityInside伪造AIR；inside专项待最终记录见卡。不能凭单轮无长park断言解决，或把GC对照所有停顿归因GC。

## PAC重复预取（2026-12-11）

CampaignCombat的v是格/tick，已有v×20显式预取；兼容queryFlight仍按1/80秒子步把segment×80再预取，主推进距离因此被扩大4倍，命中确认还可再次追加。改走queryFlightPrepared关闭这次隐式预取，保留ships=null和原碰撞/缺块规则；不能用空ships列表代替，否则会切换碰撞语义。70a934529真实Provider/旧版对照34项、reobf/seal过；单改预取距离的旧实飞并未稳定提高FPS，不能称全部TPS/FPS根因已解决。

后台road/town规划虽脱离主线程，仍可持续占核并大量分配；同探针暂缓/恢复曾复现FPS17.88→13.89。a224在两个异步任务内绑定合作式工作/休息，主线程未绑定直接返回、scope退出清理，RoadPlanner保持进度并将硬超时20→40min。19项线程/中断/计时检查与构建过；这是生成速度换前台资源，非硬CPU配额，也不能以此代替实飞验收。

SamMesh逐面四顶点若法线raw bits完全相同，可仅做一次法线矩阵变换；不同/正负0仍逐顶点，勿丢法线或改变模型LOD。士兵三个SamNode循环也可走完整vertex路径，保留consumer/endVertex扩展、动画和光照。2980真实MC572项属性/normal bits/顺序检查与封存过；降低重复计算不等于已证明FPS提升。
