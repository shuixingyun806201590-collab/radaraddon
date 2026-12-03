# 修复经验索引

[模板](../docs/ai/templates/lesson.md)·[技术卡](tech/INDEX.md)

## 定位
- `本车在途 回收串弹 同弹观察仍线控`→[来源与视角](lessons/2026-12-02-crew-roster.md)
- [云](lessons/volumetric-cloud-depth.md)·[核爆云](lessons/weather-cloud-interaction.md)·[DH](lessons/fm-dh-fog.md)·[凝结动画](lessons/vapor-animation.md)
- `Gradle commit=unknown GIT_CONFIG_VALUE_0`→[构建身份](lessons/windows-gradle-git-identity.md)
- 高速飞机动态舵面闪黑、明暗条纹、光照取样错位→[VS 装配体光照坐标](lessons/vs-contraption-light-coordinates.md)
- 战役身份/增援/回收→[收据](lessons/campaign-identity.md)；`支线战区炸不掉`→[战区开关](lessons/campaign-zone-strike-off.md)；`TAOV删战役机 一船两单位`→[互不删](lessons/taov-campaign-separation.md)/[船主](lessons/campaign-hull-owner.md)；`工业维`→[维度](lessons/campaign-dimension.md)；`核弹锁节点`→[3小时](lessons/campaign-nuke-lock.md)；岸舰RWR→[链路](lessons/campaign-asm-chain.md)；`来袭`→[CZ3](lessons/cz3-herald.md)
- `光电卡手 假锁 解锁误发 无人机横滚 串弹`→[光电](lessons/eo-observation-authority.md)
- `导弹过靶 AGM回追 关车悬停`→[气动](lessons/missile-aero-energy.md)；`弹入海`→[海面](lessons/fleet-sea-level.md)；`目标点-64 抢锁`→[ONX](lessons/onx-target-point.md)
- 红外/AI/乘员→[排错](lessons/ir-ai-vehicle-capture.md)
- `工坊 上传 下载串包 付费重放 dsDeploy 船坞坐标 假发射`→[部署](lessons/ds-workbench-deployment.md)；V2未放行
- `jh17/直升机/串台/战区机拉开距离`→[瞄准](lessons/ga-aim.md)/[直升机](lessons/heli-aim.md)/[逼近](lessons/aggr1.md)
- `虚拟IR丢跟踪 模块点火延迟 无尾烟 反复装配 powered`→[适配](lessons/munition-adapter-audit.md)
- `失锁旧方向 哑弹继续飞 动态配置 穿透重复 船几何`→[寻的接触](lessons/munition-guidance-contact.md)
- `spark 票普查 存档 genHeight 走栈 GPS 变速慢帧 近景光照`→[性能汇总](lessons/perf.md)；`UNKNOWN票`→[PERF4](lessons/perf4-sync-chunk-loads.md)；`AI交界减速`→[票](lessons/ai-terrain-tickets.md)；`高速船 空气墙 light票`→[VSPEED-2](lessons/vs-overspeed-no-new-chunks.md)；`多船高速 TPS低MSPT低`→[2b](lessons/vs-many-fast-players.md)；`vsphys 重启掉静态船`→[vsphys](lessons/vsphys-static-ownership.md)；`多船同屏掉帧 剔面`→[SHIPFPS](lessons/shipfps-ship-face-culling.md)；`静态壳 传送朝向`→[静态壳](lessons/campaign-shell.md)；`Create 幽灵转速`→[传动](lessons/create-kinetics-guard.md)；待验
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
- `气室 浮力 自由液面 稳心高 buoyantFactor 舱 破口`→[AIRC 静水](lessons/airc-hydrostatics.md)；`进水 满舱 困气 分段线性 水重 质心 allShips`→[AIRC 进水](lessons/airc-flooding-solver.md)；离线过，运行待验
- `真VS 容器 水下干舱 流体高度表 区块到达 遮罩深度 窗外水面 常驻力 施力器`→[AIRC 真 VS 实跑](lessons/airc-real-vs-run.md)；容器真 VS 已验
- `结构部件发黑 光照体积 glTexSubImage3D GPULightVolume 吊机部件 机械肢`→[Flywheel 光盒变大](lessons/flywheel-light-volume-grow.md)；容器真机已验
- `油门 溜行 停不住 对角两腿 原地踏步 松开W 步幅 高速转向 侧向加速度 档位 刹车`→[步行机油门](lessons/walker-throttle-stride.md)；离线已验
- `船上部件 暗斑 阴影 转向发黑 光照体积 lightBox MixinFlwContraption 外包盒`→[船上部件光照](lessons/vs-ship-part-light-rotated.md)；容器真机已验
- `多格方块 连带拆除 onRemove VS建船丢方块 PushReaction.BLOCK Create拒搬`→[多格方块](lessons/multiblock-cube-moves.md)；容器真机已验
- `四足 脚掌 有效质量 横滚振荡 起身抛起 后空翻 爬行晃 VsFootInducer`→[步行机脚掌](lessons/walker-foot-contact.md)；容器真机已验
- `爬坡 下坡 台阶 原木 森林 落脚点 棱边 膝关节限位 抬腿擦地 转向松开多转 LimbAdapt`→[步行机地形/转向](lessons/walker-terrain.md)；容器真机已验
- `跪地 脚掌竖直 三段腿IK 外放 慢走翻车 慢速小跑侧倾 对角支撑 占空比 周期上限 急转`→[步行机姿态/机动](lessons/walker-posture-agility.md)；离线+实机已验
- `冲刺 80km/h 高速翻车 地面格子 物理线程姿态时差 离线复现不了 物理步抖动`→[步行机高速](lessons/walker-sprint.md)；离线+实机已验
- `俯仰 前俯后仰 跳跃 落地弹跳 按脚按髋 低头砸脚 慢走偏航翻转 滞后姿态 站立限幅`→[步行机俯仰/跳跃](lessons/walker-pitch-jump.md)；离线+实机已验
- `多足 六足 八足 任意搭建 支撑余量 质心 三脚架 停下滑行 转向率爬升`→[任意搭建多足](lessons/walker-any-build.md)；离线+实机已验
- `步行机 腿损毁 CBC打不中部件实体 onClip 炮口 残骸漂浮 move不保留速度 底座露黑 墙内黑`→[腿损毁](lessons/walker-leg-damage.md)；真机已验
- `拱腿 大角度关节 蜘蛛腿 逆解连续 膝反弯 高度带 转弯绕脚 脚站在髋外 坡上余量 跳跃推程`→[拱腿步行](lessons/walker-arch-leg.md)；离线已验
- `宽角关节 单向130 放置定弯向 扳手翻转 装反检测`→[宽角单向](lessons/walker-wide-joint-one-way.md)；离线已验
- `原地转向 绕质心圆弧 偏航跟脚 脚外伸 转速上限 跨弧落脚点`→[原地转向](lessons/walker-spin-in-place.md)；离线已验
- `断腿 翻车 挪车身 捕获点 按高度放平 趴平后脚离地`→[步行机断腿](lessons/walker-leg-loss.md)；离线已验，实机趴平已过
- `新核心 能转不能走 vMax0 包围盒当船体`→[新核心](lessons/walker-core-in-game.md)；实机已验
- `触手 撑地翻车 甩飞 悬吊`→[触手](lessons/tentacle-in-game.md)；`砸地摔死 船员`→[砸抓](lessons/tentacle-strike-in-game.md)；`爬行卡死`→[爬行](lessons/tentacle-crawl-in-game.md)；`隐形 瞬移 太重`→[实机](lessons/tentacle-render-motion-mass.md)；`穿模 抓重船不动 砸一次 鬼畜`→[穿模](lessons/tentacle-clip-lift-jitter.md)；`激活掉帧 铰链`→[掉帧](lessons/tentacle-hinge-render-fps.md)
- `乘员座 登车差一人 寻路精度 站位差一格 座椅实体看不见 半空装船 驱动互扰`→[乘员座](lessons/crew-seat-boarding.md)；容器真机已验
- Krunch：[计数](tech/TK-ACM-native-lifetime.md)/[快照](lessons/vs-krunch-voxel-remove.md)/[互卡](lessons/vs-collision-budget.md)；待验
- `静力绳 俯冲出门 不解锁 VS拖带20tick 甲板没记下 删船摘钩`→[静力绳俯冲](lessons/static-line-dive-exit.md)；真 VS 已验
- `粒子 公告板 quadSize 半宽 硬边矩形 加色 白天看不见 火花太细`→[公告板与混合](lessons/particle-billboard-blend.md)；容器真游戏已验
- 远景网格：`瓦片边 亮度台阶 z=0 纹理槽`→[槽接缝](lessons/farmesh-slot-seam.md)；`UV2 漏写 Not filled 哨兵 丢整包 长帧 spark DH读锁 尾烟穿山 转镜头尾烟乱串`→[格式](lessons/farmesh-vertex-sentinel.md)；`卡顿 333ms 四叉树 取色 水色交界线 1% low askOrder`→[卡顿水色](lessons/farmesh-stutter-water.md)；`细档饿死`→[队列](lessons/fm-starve.md)
- `替身区块 BE为null Create眼部查水`→[替身区块](lessons/rider-gate-empty-chunk-be.md)；运行待验
- 高速弹药：跟踪交接、远爆裁剪、回显分配见[弹药运行边界](lessons/munition-runtime.md)。
- 高速变速、DH 区块包装分配、GPS 地图列和 1% low 的实包校验见[高速地形分配](lessons/high-speed-terrain-allocation.md)。

- [Terrain accessor SRG/refmap startup failure](lessons/2026-12-02-terrain-accessor-runtime.md)

- [DH radius bounds and distinct vanilla ownership](lessons/dh-radius-bound.md)

- `飞行落地不加载 个人重连恢复 CHUNK-R1 未来圈互等`→[扩圈恢复](lessons/flight-radius-recovery-liveness.md)；策略已验，专服待验
