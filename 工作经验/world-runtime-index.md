# 世界生成、渲染与运行

[返回修复经验索引](INDEX.md)

## 区块、远景与城市生成
- [船体远景预热、交接与缓冲释放](lessons/2026-12-30-vessel-range.md)
- [弹链与网格缓存、云状态和分片清理验证](lessons/2026-12-30-render-perf.md)
- [联机地形接缝、纹理反复释放与同机位量测](../docs/ai/tasks/2026-12-29-dh-seam.md)


- [VS2 船舱穿雨、随船水花和湿地](lessons/2026-12-29-shiprain.md)

- [湿地共享纹理、落点和进云权重](lessons/2026-12-29-camera-weather.md)

- [专服方格灰水、深色水柱与退出空拆箱](lessons/2026-12-28-water-colour.md)

- [专服 TERR-2 拒绝、客户端类解析与蓝图路径告警](lessons/2026-12-28-terr2-dedicated.md)

- [外部光影深度、交界侧壁、高空边线与区域暴雨](lessons/2026-12-29-farmesh-pack-depth.md)
- [V9 近基岩海床、深水含水层与 FarMesh 同源采样](lessons/2026-12-28-deep-ocean.md)

- [三车履带的缓存写入、冷态峰值与小块纹理等待](lessons/2026-12-27-perf110.md)
- [飞行堆贴顶、分配等待与 FarMesh 暂缓计数](lessons/2026-12-28-flight1228.md)

- [大地图跨帧与 ZGC 周期误判、远景和履带分配](lessons/2026-12-27-perf109.md)

- [雨幕、水纹稀疏、仰视空心、黑雨亮花、低帧率预热和双时钟复核](lessons/2026-12-27-rainveil.md)
- [辐射云悬空、海岸晴亮与地形尘霾](lessons/2026-12-27-fallout-ground.md)
- [区域雨、远景高堆恢复与 TK-017 实测](lessons/2026-12-27-rainroom.md)
- [城郊岩岸、分层含水与近景重复雨雾](lessons/2026-12-27-bank-rain.md)
- [飞行秒级尖峰、累计限流与实际队列](lessons/flight-perf104.md)

- [河口断流、含水半砖和奇观洞底](lessons/2026-12-18-estuary.md) · 土墙/洞口/河湖/泡水→[地表水系](lessons/continent-surface-hydrology-v3.md)
- [单大陆城镇与公路预建](lessons/campaign-infrastructure-prebuild.md)
- `城市 道路 NoiseChunk 高度缓存 32格 8格 双高度 air-solid`→[缓存与采样间距](lessons/terrain-height-cache-density.md)
- `大陆采样 EnhancedBeardifierData getEnhancedRigidIterator 空指针 Integrated API`→[空结构采样兼容](lessons/continent-empty-beardifier.md)
- `FarMesh 未探索 光照 managedBlock FULL票 物理在途许可 4096段 DH-only细节恢复 LOD驻留`→[远距数据/基础设施预建](lessons/farmesh-world-data-lighting.md)
- `FarMesh 建筑树林 绿色突起 屋顶 竖墙 一格树干 桥下空气 缓存淘汰返航 subscription token`→[真实地物远景](lessons/farmesh-observed-objects.md)
- `大陆默认 TERR2 全局覆盖 群岛主世界 薄壳 INITIAL 高位河水 远景缓存 L0晚覆盖 世界快照 水线坡层`→[大陆生成与远景一致性](lessons/continent-farmesh-consistency.md)
- `城市 岩浆池 荷叶 流动岩浆 填土预算 断渠重启 整池清单 undo取消`→[城市液体景观](lessons/city-lava-ponds.md)
- `FarMesh颜色 临时数组 分配等待 线程scratch`→[颜色工作区所有权](lessons/farmesh-colour-scratch.md)；实机收益见任务卡
- [DH 半径与原版归属](lessons/dh-radius-bound.md) · [整页与航向预览](lessons/dh-pages.md)
- `飞行落地不加载 个人重连恢复 CHUNK-R1 未来圈互等`→[扩圈恢复](lessons/flight-radius-recovery-liveness.md)；策略已验，专服待验

## 飞行卡顿、VS 与渲染

- `低空转弯 PAC后TPS wetAir getChunkBlocking seat_2 MixinMerged SamMesh法线 士兵顶点`→[飞行乘员同步等块](lessons/flight-passenger-chunk-waits.md)
- `spark 票普查 存档 genHeight 走栈 GPS 变速慢帧 近景光照`→[性能汇总](lessons/perf.md)；`Seat2 查水等块`→[眼部探测](lessons/seat-eye-fluid-stall.md)；`UNKNOWN票`→[PERF4](lessons/perf4-sync-chunk-loads.md)；`AI交界减速`→[票](lessons/ai-terrain-tickets.md)；`高速船 空气墙 light票`→[VSPEED-2](lessons/vs-overspeed-no-new-chunks.md)；`多船高速 TPS低MSPT低`→[2b](lessons/vs-many-fast-players.md)；`vsphys 重启掉静态船`→[vsphys](lessons/vsphys-static-ownership.md)；`多船同屏掉帧 剔面`→[SHIPFPS](lessons/shipfps-ship-face-culling.md)；`静态壳 传送朝向`→[静态壳](lessons/campaign-shell.md)；`Create 幽灵转速`→[传动](lessons/create-kinetics-guard.md)；待验
- [Copycats VirtualChunk 强转 LevelChunk 渲染崩溃](lessons/virtual-render-dirty.md)
- 高速飞机动态舵面闪黑、明暗条纹、光照取样错位→[VS 装配体光照坐标](lessons/vs-contraption-light-coordinates.md)
- `所有船消失 industry dropShips claim 维度`→[删船](lessons/ship-dimension.md)；`box too big DISTXFORM 票`→[LOG-1](lessons/server-log-vs-box-dist.md)
- [交战负载、道路规划、SamMesh 法线与士兵顶点](lessons/flight-combat-load.md)

## 云雨与光照

- [FarMesh 光影包末端天空、深度让位与闪电采样](lessons/2026-12-28-farmesh-atmosphere.md) · DH 让位零值、各槽混合状态、天气分工与验图

- [M18 烟雾挖穿雨雾、半透明写深度与合成时机](lessons/2026-12-27-m18-rain.md)

- [雨声卡顿、校时重播与 OpenAL 循环接缝](lessons/2026-12-27-rainloop.md)

- `云影 时间回退`→[天气云影](lessons/weather-rain-thunder-scope.md)
- [云合成/判空/负优化](lessons/cloud-composite-work.md)·[上传兼容](lessons/weather-buffer-upload-compat.md)·[上传/近景/C2ME](lessons/combat-terrain.md)·[云深度与座舱玻璃](lessons/volumetric-cloud-depth.md)·[远云与缺云](lessons/cloud60.md)·[云雨](lessons/weather-cloud-interaction.md)·[DH](lessons/fm-dh-fog.md)·[凝结动画](lessons/vapor-animation.md)·[雨声/落点/闪电/云影](lessons/weather-immersion.md)·[云影性能对照](lessons/weather-shadow-performance.md)
- `小雨看不见 雨珠过亮 周围短闪 云外远雷 VS船坞 雷暴过密`→[雨量与雷声范围](lessons/weather-rain-thunder-scope.md)

## 网络、存档与构建
- [联机创造背包注册缺项与物品页图标保护](lessons/2027-01-01-tab-snapshot.md)

- `Gradle commit=unknown GIT_CONFIG_VALUE_0`→[构建身份](lessons/windows-gradle-git-identity.md)
- `Mixin 同名 @Unique 静态字段 radar$looked 桥接静默失效`→[混入字段串用](lessons/mixin-unique-static-clash.md)
- `VarInt too big 锁定掉线 256 registerMessage 协议`→[网络容量](lessons/network-capacity.md)
- `Block.getId stateById 方块编号 存档格式 换模组 撤销放错方块`→[存档按名字](lessons/campaign-state-names-1117.md)
- [Terrain accessor SRG/refmap startup failure](lessons/2026-12-02-terrain-accessor-runtime.md)

## 城市布局与施工

- [铁路交汇](lessons/rail-junction.md)
- [大厅、城镇公路与关节渲染](lessons/hall-road.md)
- [首都优先和地形续读](lessons/city-dispatch.md)
- [半城与据点续建](lessons/city62.md) · [城市收尾、战略地图与攻城](lessons/city-tail.md) · [大陆分省、街区与路旁聚落](lessons/city54.md) · [河道与城市回放](lessons/atlas55.md) · [地貌支撑、拱洞与净空](lessons/wonders56.md)
- [v53 街区与首都选址](lessons/city53.md)
- [首都千米跑道与规划分配](lessons/city52.md)
- [扩城与铁路](lessons/city-scale-rail.md)
- [列表复制崩溃](lessons/layout-snapshot.md)
- [施工记录长 tick](lessons/journal-load.md)

## 上传、光照与绘制

- [地形与 VS 网格分帧](lessons/mesh52.md)
- [单 JAR 上传自适应](lessons/upload-tuning.md)
- [四页轮转慢帧](lessons/stream-pages.md)
- [海猴 PCL GC 与大批绘制](lessons/pace8.md)
- [客户端光照队列与慢帧](lessons/render-pacing.md)
- [混合材质缓存](lessons/mixed-frozen.md)
- [关节实例绘制与远景复用](lessons/hinge-instances.md)
- [中型顶点流和关节](lessons/medium-stream.md)
