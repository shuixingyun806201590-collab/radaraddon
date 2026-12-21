# 修复经验索引

[模板](../docs/ai/templates/lesson.md)·[技术卡](tech/INDEX.md)

## 定位
- [交战尖峰、战壕演练与虚拟驻军交接](lessons/2026-12-22-combat80.md)
- [AI 补帧空白、共享纹理接回与退出诊断](lessons/2026-12-22-frame79.md)
- [原生插帧倍率、历史重置和卡顿判读](lessons/2026-12-21-frame78.md)
- [原生帧生成的实际输出、清晰度和退出时机](lessons/2026-12-21-frame77.md)
- [云边跳闪、保留 X2、DH 穿墙与缩放闪退](lessons/2026-12-21-frame76.md)
- [面包架设、远距交战、接送与 VS 炮塔跟踪](lessons/2026-12-20-zone74.md)
- [天空合成出现蓝色圆盘与远景过亮](lessons/2026-12-21-frame75.md)
- [光影预览可用，游戏资源名无效](lessons/2026-12-20-optics74.md)
- [城防落点、分区耗时与录像玩家隔离](lessons/2026-12-20-zone72.md)
- [卧姿枪口指地与接地](lessons/2026-12-20-soldier-motion.md)
- [开关远景无反应且基础绘制为零](lessons/2026-12-18-farmesh-reserve.md)
- [登录报无效玩家数据且连接关闭](lessons/2026-12-18-arch-login.md)
- [战役机身份与机场回收](lessons/2026-12-18-air-wing.md)
- [防空失效后无飞机与工具枪卡顿](lessons/2026-12-18-air-tps.md)
- [N-54 VMOD 转 TAOV 双蓝图与设备显示核验](lessons/2026-12-17-n54.md)
- [守城刷车选址、队列占位与实体化复查](lessons/2026-12-17-siege-road.md)
- [远景驻留清理与覆盖坐标复用](lessons/2026-12-17-flight-sweep.md)
- [飞行尾帧与世界元数据压缩](lessons/2026-12-17-flight-tail.md)
- [蓝图首次写入与长帧判读](lessons/2026-12-17-flight-smooth.md)
- [DH 移窗越界与飞行采样](lessons/2026-12-17-flight-stalls.md)
- [转桨、超载与弹射崩溃](lessons/seat-heli.md)
- [远景调速、并发压测与系统内存](lessons/dh-pressure.md) · [铁路重试、慢帧与渲染提交](lessons/rail-pacing.md) · [上传分流](lessons/stream-recovery.md)
- [远景查询与客户端更新](lessons/client-tick.md)
- [天空和小批次上传](lessons/sky-stream.md)
- [跨城、转向、测试车身份与旧残骸](lessons/region-march.md)
- [VSafe 施力计时冲突](lessons/vs-inducer-vsafe.md)
- [铁路交汇](lessons/rail-junction.md)
- [关节实例绘制与远景复用](lessons/hinge-instances.md)
- [中型顶点流和关节](lessons/medium-stream.md)
- [大厅、城镇公路与关节渲染](lessons/hall-road.md)
- [首都优先和地形续读](lessons/city-dispatch.md)
- [半城与据点续建](lessons/city62.md) · [城市收尾、战略地图与攻城](lessons/city-tail.md) · [大陆分省、街区与路旁聚落](lessons/city54.md) · [河道与城市回放](lessons/atlas55.md) · [地貌支撑、拱洞与净空](lessons/wonders56.md)
- [v53 街区与首都选址](lessons/city53.md)
- [腿型轮廓、步态直操、VS 预览、按键冲突、多人分工和四节以上关节](lessons/limb-studio.md)
- [铰链限位与移动俯瞄、光矛轴线与扫掠、驾驶松键、光矛末段、机械肢存档、跑跳、自动攻击、触手反馈、悬吊、街区跨障与 VS 抓取](lessons/limb-drive.md)
- [地形与 VS 网格分帧](lessons/mesh52.md)
- [首都千米跑道与规划分配](lessons/city52.md)
- [单 JAR 上传自适应](lessons/upload-tuning.md)
- [四页轮转慢帧](lessons/stream-pages.md)
- [海猴 PCL GC 与大批绘制](lessons/pace8.md)
- [客户端光照队列与慢帧](lessons/render-pacing.md)
- [混合材质缓存](lessons/mixed-frozen.md)
- [扩城与铁路](lessons/city-scale-rail.md)
- [列表复制崩溃](lessons/layout-snapshot.md)
- [施工记录长 tick](lessons/journal-load.md)

- `GroundTacGun.ammo IFV8 遥测空指针` → [车辆状态崩溃](lessons/ground-telemetry-null.md)
- [履带预览时钟](lessons/track-preview-clock.md)
- [Copycats VirtualChunk 强转 LevelChunk 渲染崩溃](lessons/virtual-render-dirty.md)
- `RPG 穿墙 穿船 首tick 枪口 12格` → [碰撞](lessons/rpg-collision.md)
- `N90M Z90M 管理块 炮塔胶 只转炮管 创造模式不打步兵 玩家VS载具 APS四发 装填` → [近卫坦克火控](lessons/guard-tank-combat.md)；`击毁回正 车尾四块 炮塔爆反 殉爆 弹塔 RPG断履带` → [接续与损伤](lessons/guard-tank-damage.md)
- `RPG打中无特效 爆反只消失 APS有弹空模型 VMOD蓝图`→[命中反馈与弹药外观恢复](lessons/rpg-aps-feedback.md)；源码/台架/API已验，实机待验
- [TAOV 蓝图错位](lessons/taov-palette.md)
- [河口断流、含水半砖和奇观洞底](lessons/2026-12-18-estuary.md) · 土墙/洞口/河湖/泡水→[地表水系](lessons/continent-surface-hydrology-v3.md)
- `云影 时间回退`→[天气云影](lessons/weather-rain-thunder-scope.md)
- `低空转弯 PAC后TPS wetAir getChunkBlocking seat_2 MixinMerged SamMesh法线 士兵顶点`→[飞行乘员同步等块](lessons/flight-passenger-chunk-waits.md)
- [单大陆城镇与公路预建](lessons/campaign-infrastructure-prebuild.md)
- `城市 道路 NoiseChunk 高度缓存 32格 8格 双高度 air-solid`→[缓存与采样间距](lessons/terrain-height-cache-density.md)
- `大陆采样 EnhancedBeardifierData getEnhancedRigidIterator 空指针 Integrated API`→[空结构采样兼容](lessons/continent-empty-beardifier.md)
- `FarMesh 未探索 光照 managedBlock FULL票 物理在途许可 4096段 DH-only细节恢复 LOD驻留`→[远距数据/基础设施预建](lessons/farmesh-world-data-lighting.md)
- `FarMesh 建筑树林 绿色突起 屋顶 竖墙 一格树干 桥下空气 缓存淘汰返航 subscription token`→[真实地物远景](lessons/farmesh-observed-objects.md)
- `大陆默认 TERR2 全局覆盖 群岛主世界 薄壳 INITIAL 高位河水 远景缓存 L0晚覆盖 世界快照`→[大陆生成与远景一致性](lessons/continent-farmesh-consistency.md)
- `城市 岩浆池 荷叶 流动岩浆 填土预算 断渠重启 整池清单 undo取消`→[城市液体景观](lessons/city-lava-ponds.md)
- `雷达弹擦过玩家VS 红外命中 无anchor 同目标重捕 snap空停扫 radar-flight 分频hold 连续舵令 control_exit`→[雷达船体近炸与重捕](lessons/radar-player-vs-fuze-reacquire.md)
- `机载雷达 近处消失 拉远出现 雷达屏中心点不中 黄框没出现 红外圈一直捕获中 临近雷达串图 高速 NONE S0 红外探针 空中分类未通过 TAOV默认船舶 1200m 雷达贴脸 丢失后 SLV`→[近距离航迹显示](lessons/airborne-close-contact-display.md)
- `超速飞机 X 预热圈停在原地 挂架数据中断回中`→[机载预热圈逐帧投影](lessons/aam-warmup-render-pose.md)
- `静态船回调 超时丢命中 靶墙干扰`→[原生接触结果](lessons/native-contact-publication.md)
- `TAOV假驾驶员 多AI FPS 客户端遍历 seenBy`→[假驾驶员客户端工作裁剪](lessons/ai-fake-player-client-work.md)
- `召唤AI 天气channel空指针 FakePlayer`→[假玩家发包保护](lessons/weather-fake-player-channel.md)
- `AESA漏点 干扰框冻结 TWS窄窗 ESM续龄 PPI点不中 型号/量程/候选扩展`→[机载观测](lessons/airborne-observation-hud.md)
- `机载HUD重复读数 REJ丢目标 告警 地空大小筛选 僚机分类副本 误归因普通卡顿`→[HUD开销归因](lessons/airborne-hud-cost-attribution.md)
- `本车在途 回收串弹 同弹观察仍线控`→[来源与视角](lessons/2026-12-02-crew-roster.md)
- [云合成/判空/负优化](lessons/cloud-composite-work.md)·[上传兼容](lessons/weather-buffer-upload-compat.md)·[上传/近景/C2ME](lessons/combat-terrain.md)·[云深度与座舱玻璃](lessons/volumetric-cloud-depth.md)·[远云与缺云](lessons/cloud60.md)·[云雨](lessons/weather-cloud-interaction.md)·[DH](lessons/fm-dh-fog.md)·[凝结动画](lessons/vapor-animation.md)·[雨声/落点/闪电/云影](lessons/weather-immersion.md)·[云影性能对照](lessons/weather-shadow-performance.md)
- `小雨看不见 雨珠过亮 周围短闪 云外远雷 VS船坞 雷暴过密`→[雨量与雷声范围](lessons/weather-rain-thunder-scope.md)
- `FarMesh颜色 临时数组 分配等待 线程scratch`→[颜色工作区所有权](lessons/farmesh-colour-scratch.md)；实机收益见任务卡
- `Gradle commit=unknown GIT_CONFIG_VALUE_0`→[构建身份](lessons/windows-gradle-git-identity.md)
- 高速飞机动态舵面闪黑、明暗条纹、光照取样错位→[VS 装配体光照坐标](lessons/vs-contraption-light-coordinates.md)
- [战壕接驳与损毁](lessons/front-sites.md) · 战役身份/增援/回收→[领奖](lessons/campaign-identity.md)；`支线战区炸不掉`→[战区开关](lessons/campaign-zone-strike-off.md)；`TAOV删战役机 一船两单位`→[互不删](lessons/taov-campaign-separation.md)/[船主](lessons/campaign-hull-owner.md)；`工业维`→[维度](lessons/campaign-dimension.md)；`核弹锁节点`→[3小时](lessons/campaign-nuke-lock.md)；岸舰RWR→[链路](lessons/campaign-asm-chain.md)；`来袭`→[CZ3](lessons/cz3-herald.md)
- `光电 运镜 三圈 飞控 L/F`→[光电](lessons/eo-observation-authority.md)
- `HUD干扰弹有弹不能发射 四联挂架不合并 发射后选中空管`→[挂架发射与分组](lessons/hud-rack-live-ammo.md)
- `导弹过靶 AGM回追 关车悬停`→[气动](lessons/missile-aero-energy.md)；`弹入海`→[海面](lessons/fleet-sea-level.md)；`目标点-64 抢锁`→[ONX](lessons/onx-target-point.md)
- 红外/AI/乘员→[排错](lessons/ir-ai-vehicle-capture.md)
- `固定VS CAPT后打不中 擦过绕圈 目标点随弹偏移 离架MEMORY 无引擎热 旧船位 AamOrient反号 挂架锁太阳 2度60tick太阳延迟`→[红外发射接续](lessons/ir-rack-flight-handoff.md)
- `工坊 上传 下载串包 付费重放 dsDeploy 船坞坐标 假发射`→[部署](lessons/ds-workbench-deployment.md)；V2未放行
- `jh17/直升机/串台/战区机拉开距离`→[瞄准](lessons/ga-aim.md)/[直升机](lessons/heli-aim.md)/[RTS 双图/编制/心理/搜楼换窗/快移](lessons/radio-squads.md)/[接送与进近卡停](lessons/heli-flight.md)/[逼近](lessons/aggr1.md)
- `虚拟IR丢跟踪 模块点火延迟 无尾烟 反复装配 powered`→[适配](lessons/munition-adapter-audit.md)
- `失锁旧方向 哑弹继续飞 动态配置 穿透重复 船几何`→[寻的接触](lessons/munition-guidance-contact.md)
- `spark 票普查 存档 genHeight 走栈 GPS 变速慢帧 近景光照`→[性能汇总](lessons/perf.md)；`Seat2 查水等块`→[眼部探测](lessons/seat-eye-fluid-stall.md)；`UNKNOWN票`→[PERF4](lessons/perf4-sync-chunk-loads.md)；`AI交界减速`→[票](lessons/ai-terrain-tickets.md)；`高速船 空气墙 light票`→[VSPEED-2](lessons/vs-overspeed-no-new-chunks.md)；`多船高速 TPS低MSPT低`→[2b](lessons/vs-many-fast-players.md)；`vsphys 重启掉静态船`→[vsphys](lessons/vsphys-static-ownership.md)；`多船同屏掉帧 剔面`→[SHIPFPS](lessons/shipfps-ship-face-culling.md)；`静态壳 传送朝向`→[静态壳](lessons/campaign-shell.md)；`Create 幽灵转速`→[传动](lessons/create-kinetics-guard.md)；待验
- `滑翔定速 舵角存档 预测过期 未知高度 封存测试`→[控制预测](lessons/munition-control-prediction.md)
- `逻辑弹 UUID 区块 弹轴 舰速 座椅 尖啸 音爆 拖尾`→[逻辑弹](lessons/munition-runtime.md)、[越区停弹、显示抖动与声音](lessons/hse-flight-presentation.md)
- `EVENT 169 租约全表扫描 等待永不过期 owns kind3`→[EVENT](lessons/munition-event-leases.md)；替身过G1/G2
- `虚拟弹/扫射特效 烟预算 高度代次 ID冲突`→[特效高度](lessons/munition-fx-height.md)
- `机炮吊舱 开一炮卡一下 CBC穿甲高爆`→[吊舱弹](lessons/gun-pod-cbc.md)
- `Mixin 同名 @Unique 静态字段 radar$looked 桥接静默失效`→[混入字段串用](lessons/mixin-unique-static-clash.md)
- `CBC TAOV 炮弹消失 鱼雷 船坞 pin discard`→[弹坐标](lessons/projectile-shipyard.md)；`炮射哑弹`→[碰炸](lessons/hull-contact-fuze.md)；`巨炮没坑多方块`→[重置](lessons/naval-gun-reset.md)；`舰船AI核心 敌我 炮塔`→[SH-3](lessons/ship-ai-player-core.md)/`浮力`→[SH-4](lessons/ship-ai-buoyancy.md)
- `车轮`→[轮](lessons/vs-wheels.md)/[抖](lessons/wheel-jitter.md)/[履带](lessons/tracks.md)/[巨履](lessons/track-giant.md)/[碾树](lessons/track-tree-crush.md)/[肘](lessons/track-bogie.md)/[起落](lessons/landing-gear.md)/[弹](lessons/emals-deck.md)/[阻](lessons/arresting-gear.md)；`AI坦克 路网 桥 河城 内饰 屋顶 港池 真实地形 城修复 城边正圆 城边起伏 弧形街 农田 悬空吊线 自然景观 群系 软写入 工地 脚手架 高层 塔楼 城太空 补街 峡谷 街墙 斜房开门 内院后屋 百货大楼 斯大林格勒 城实机 刷怪 暗格 美术建筑 剧院 教堂 洋葱顶 补灯 会掉 废墟 前广场 街道加宽 街口 坦克寻路参考`→[GV](lessons/ground-ai.md)/[路](lessons/campaign-roads-rd3.md)/[地形台](lessons/terrain-bench-1112.md)/[城边](lessons/city-edge-1112.md)/[自然](lessons/city-nature-1114.md)/[工地高层](lessons/city-sites-towers-1114.md)/[补街](lessons/city-gap-streets-1115.md)/[街墙](lessons/city-blocks-1115.md)/[后屋](lessons/city-yards-1116.md)/[大楼](lessons/city-grand-1116.md)/[城实机](lessons/city-realgame-1117.md)/[美术楼](lessons/city-art-1117.md)/[补灯](lessons/city-lights-1117.md)/[废墟](lessons/city-ruins-1117.md)/[宽街](lessons/city-streets-1117.md)/[阵地](lessons/campaign-node-villages.md)/[城件](lessons/campaign-city-fixtures.md)/[河城](lessons/city-river-towns.md)
- `所有船消失 industry dropShips claim 维度`→[删船](lessons/ship-dimension.md)；`box too big DISTXFORM 票`→[LOG-1](lessons/server-log-vs-box-dist.md)
- `VarInt too big 锁定掉线 256 registerMessage 协议`→[网络容量](lessons/network-capacity.md)
- `Block.getId stateById 方块编号 存档格式 换模组 撤销放错方块`→[存档按名字](lessons/campaign-state-names-1117.md)
- `武器栏合并 舰空绑垂发 rackKind 复合挂架新弹 冷离架`→[自有kind](lessons/fleet-rack-kinds.md)；`四联装 构件库存 局部坐标 扣弹同步`→[四联装](lessons/quad-moving-inventory.md)
- `伞兵没门 运输机半砖`→[蓝图门](lessons/para-blueprint-floor-door.md)

## 旧笔记
[历史](legacy-index.md)：tick/火控/飞行弹/远距

## 维护

[物理、渲染、步行机及运行维护](maintenance-index.md)（原条目与待验状态完整保留）。

- [Terrain accessor SRG/refmap startup failure](lessons/2026-12-02-terrain-accessor-runtime.md)
- [DH 半径与原版归属](lessons/dh-radius-bound.md) · [整页与航向预览](lessons/dh-pages.md)
- `飞行落地不加载 个人重连恢复 CHUNK-R1 未来圈互等`→[扩圈恢复](lessons/flight-radius-recovery-liveness.md)；策略已验，专服待验

- `F15 控制学 seatblock 乘员漂移 高速弹射 换座 EscapeRide 弃机 CrashRide 通用固定翼 俯仰反向 油门超调 高速翻摆 隐式气动阻尼`→[实飞校准](lessons/f15-controlcraft-native-flight.md)

- `摩托化 火炮 HE 全服名额 原生炮弹 卸载/维度交接` → [支援生命周期](lessons/motor-artillery-lifetime.md)；源码/台架/API已验，原机待验。


- [头盔 HUD C 飞控读数与雷达重叠](lessons/helmet-hud-c.md)
