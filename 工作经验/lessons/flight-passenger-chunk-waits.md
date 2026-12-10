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

AmmoHeightWorker每区块9×9点重复构建NoiseChunk；复用ContinentNativeColumns逐线程64-buffer缓存，保留原采样和snapshot失效。真实MC573项与整包324点差分过；4×81点冷CPU328–375→31–47ms。微测不等于整包流畅；固定PAC单对TPS13.9→17.6、FPS仍13。网格稠密度与道路/城市边界另见[高度缓存](terrain-height-cache-density.md)。

独立Forge mapped runtime仅Bootstrap不足：必须初始化真实BlockState.initCache，并断言石头solid、水非solid和采样海陆高度非空；否则新旧两侧都会回最小高度，形成假的等价通过。首轮此类成绩已作废。工具tools/ai/flight_stalls_1211/test_ammo_height_cache.py固定旧源码ref，避免提交后把新路径误作基线。

入口：RiderWorldHeight、MixinEntityRiderNoSyncChunk、MixinEntityWetAirNoWait、WetAirReadTransform、FlightReadScope；专项 tools/ai/flight_stalls_1211。

眼部旧MixinContraptionEyeFluid漏真实乘员；pending票不算FULL。WALL只包原anyMatch，混合已加载墙仍true；floor保留float 0.2F与异位support/VS分支，前序getOnPos缓存support读仍未覆盖。后续body碰撞和Slice&Dice雨水HEAD再次等块：只对乘员小body扫掠/原feet与头顶两格，未就绪世界列才跳过，保留原雨水短路及已加载列。
眼部69/旧22/身体108、Wall98、Floor230、body/rain166专项过且封存包实飞。065902约100速/290米转弯58FPS/20TPS，仍有169ms长帧；下一轮又抓到isInBubbleColumn等待7.8秒，修复待验见任务卡。不能用单轮无长park断言永不等块，也不能把GC参数对照中的所有停顿归因GC。
