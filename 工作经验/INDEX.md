# 修复经验索引

[模板](../docs/ai/templates/lesson.md)·[技术卡](tech/INDEX.md)

## 定位
- `Create SRG remap final IBE`→[构建入口](lessons/create-srg-render-build.md)；`多级转台 出盒`→[复审](lessons/tel-nest-review.md)
- [回放/模型/交战/天空](lessons/replay-quality.md)/[补录](lessons/replay-server-feed.md)/[服录](lessons/replay-server-record.md)/[跟弹](lessons/observer-weapon-cam.md) · [GPS补绘](lessons/gps-shared-atlas.md)；[帧序](lessons/vs-render-frame-timing.md)/[音爆/BSL](lessons/sonic-boom-game-scale.md)/[光影落点](lessons/shader-pack-draw-landing.md)；隐形/F3+A→[VSR-1](lessons/vs-ship-render-heal.md)
- 战役身份/增援/回收→[收据](lessons/campaign-identity.md)；`支线战区炸不掉`→[战区开关](lessons/campaign-zone-strike-off.md)；`TAOV删战役机 一船两单位`→[互不删](lessons/taov-campaign-separation.md)/[船主](lessons/campaign-hull-owner.md)；`工业维`→[维度](lessons/campaign-dimension.md)；`核弹锁节点`→[3小时](lessons/campaign-nuke-lock.md)；岸舰RWR→[链路](lessons/campaign-asm-chain.md)；`来袭`→[CZ3](lessons/cz3-herald.md)
- `阵面朝向 收放卡住 BB动画 倾斜拼接 紫黑缺材质`→[阵面](lessons/fixed-array-modeling.md)
- `ECS 天线 余迹`→[观测授权](lessons/ecs-observation-authority.md)/[ECS-2](lessons/ecs2-reset.md)；`友弹被拦 电台`→[IFF](lessons/iff1.md)/[台](lessons/radio-net.md)
- `实物弹药 实扣 断链 挂架 假发射 跨世界`→[R2武器](lessons/ds-weapon-facts.md)
- `缺面 负缩放 开翼 挂架 红石 垂发 翻转 黑影`→[占位](lessons/fleet-model-rendering.md)；[贴图闪](lessons/zfight.md)；`透缝 孤立灰板 省面`→[封闭](lessons/block-model-closed-hull.md)；`操作台走线 3D部件`→[A3](lessons/console-3d-backwire.md)
- `半球坑 480 限额 船心补炸 穿甲方洞 核爆拉块 接触存档`→[破坏](lessons/weapon-destruction.md)；PvP船没坑→[绝对R](lessons/absolute-destruction-radius.md)；重弹→[卡](../docs/ai/tasks/2026-10-25-heavy-bombs-ingame.md)/[UMPK](lessons/fab-umpk-glide.md)/[原创](lessons/art-bombs.md)/[六发舱缺面](lessons/kg-model-fit.md)；`5分钟才坏 卡死 rays=128`→[调度](lessons/destruction-queue-latency.md)/[防空](lessons/aadmg.md)/[射线](lessons/blast-rays.md)
- `光电卡手 假锁 解锁误发 无人机横滚 串弹`→[光电](lessons/eo-observation-authority.md)
- `导弹过靶 AGM回追 关车悬停`→[气动](lessons/missile-aero-energy.md)；`弹入海`→[海面](lessons/fleet-sea-level.md)；`目标点-64 抢锁`→[ONX](lessons/onx-target-point.md)
- 红外/AI/乘员→[排错](lessons/ir-ai-vehicle-capture.md)
- `工坊 上传 下载串包 付费重放 dsDeploy 船坞坐标 假发射`→[部署](lessons/ds-workbench-deployment.md)；V2未放行
- `jh17/直升机/串台/战区机拉开距离`→[瞄准](lessons/ga-aim.md)/[直升机](lessons/heli-aim.md)/[逼近](lessons/aggr1.md)
- `虚拟IR丢跟踪 模块点火延迟 无尾烟 反复装配 powered`→[适配](lessons/munition-adapter-audit.md)
- `失锁旧方向 哑弹继续飞 动态配置 穿透重复 船几何`→[寻的接触](lessons/munition-guidance-contact.md)
- `spark 票普查 存档 genHeight 走栈 GPS`→[性能汇总](lessons/perf.md)；`UNKNOWN票`→[PERF4](lessons/perf4-sync-chunk-loads.md)；`AI交界减速`→[票](lessons/ai-terrain-tickets.md)；`vsphys 重启掉静态船`→[vsphys](lessons/vsphys-static-ownership.md)；`静态壳 传送朝向`→[静态壳](lessons/campaign-shell.md)；`Create 幽灵转速`→[传动](lessons/create-kinetics-guard.md)；待验
- `滑翔定速 舵角存档 预测过期 未知高度 封存测试`→[控制预测](lessons/munition-control-prediction.md)
- `逻辑弹 重复UUID 存档复活 代次 区块就绪 弹轴`→[逻辑弹](lessons/munition-runtime.md)
- `EVENT 169 租约全表扫描 等待永不过期 owns kind3`→[EVENT](lessons/munition-event-leases.md)；替身过G1/G2
- `虚拟弹/扫射特效 烟预算 高度代次 ID冲突`→[特效高度](lessons/munition-fx-height.md)
- `机炮吊舱 开一炮卡一下 CBC穿甲高爆`→[吊舱弹](lessons/gun-pod-cbc.md)
- `Mixin 同名 @Unique 静态字段 radar$looked 桥接静默失效`→[混入字段串用](lessons/mixin-unique-static-clash.md)
- `CBC TAOV 炮弹消失 鱼雷 船坞 pin discard`→[弹坐标](lessons/projectile-shipyard.md)；`炮射哑弹`→[碰炸](lessons/hull-contact-fuze.md)；`巨炮没坑多方块`→[重置](lessons/naval-gun-reset.md)；`舰船AI核心 敌我 炮塔`→[SH-3](lessons/ship-ai-player-core.md)/`浮力`→[SH-4](lessons/ship-ai-buoyancy.md)
- `车轮`→[轮](lessons/vs-wheels.md)/[抖](lessons/wheel-jitter.md)/[履带](lessons/tracks.md)/[巨履](lessons/track-giant.md)/[碾树](lessons/track-tree-crush.md)/[肘](lessons/track-bogie.md)/[起落](lessons/landing-gear.md)/[弹](lessons/emals-deck.md)/[阻](lessons/arresting-gear.md)；`AI坦克 路网 桥 河城 内饰 屋顶 港池 真实地形 城修复 城边正圆 城边起伏 弧形街 农田 悬空吊线 自然景观 群系 软写入 工地 脚手架 高层 塔楼 城太空 补街 峡谷 街墙 斜房开门 内院后屋 百货大楼 斯大林格勒 城实机 刷怪 暗格 美术建筑 剧院 教堂 洋葱顶 补灯 会掉 废墟 前广场 街道加宽 街口 坦克寻路参考`→[GV](lessons/ground-ai.md)/[路](lessons/campaign-roads-rd3.md)/[地形台](lessons/terrain-bench-1112.md)/[城边](lessons/city-edge-1112.md)/[自然](lessons/city-nature-1114.md)/[工地高层](lessons/city-sites-towers-1114.md)/[补街](lessons/city-gap-streets-1115.md)/[街墙](lessons/city-blocks-1115.md)/[后屋](lessons/city-yards-1116.md)/[大楼](lessons/city-grand-1116.md)/[城实机](lessons/city-realgame-1117.md)/[美术楼](lessons/city-art-1117.md)/[补灯](lessons/city-lights-1117.md)/[废墟](lessons/city-ruins-1117.md)/[宽街](lessons/city-streets-1117.md)/[阵地](lessons/campaign-node-villages.md)/[城件](lessons/campaign-city-fixtures.md)/[河城](lessons/city-river-towns.md)
- `所有船消失 industry dropShips claim 维度`→[删船](lessons/ship-dimension.md)；`box too big DISTXFORM 票`→[LOG-1](lessons/server-log-vs-box-dist.md)
- `VarInt too big 锁定掉线 256 registerMessage 协议`→[网络容量](lessons/network-capacity.md)
- `Block.getId stateById 方块编号 存档格式 换模组 撤销放错方块`→[存档按名字](lessons/campaign-state-names-1117.md)
- `武器栏合并 舰空绑垂发 rackKind`→[自有kind](lessons/fleet-rack-kinds.md)

## 旧笔记
[历史](legacy-index.md)：tick/火控/飞行弹/远距

## 维护
- `吊舱手感 甩鼠标 跟踪跳动 热像剪纸`→[吊舱](lessons/eo-tgp-feel.md)
- `打船不破坏 低伤害 船坞坐标 copycat 到达不炸 空空打地`→[坐标](lessons/destruction-ship-coords.md)/[船](lessons/vs-weapon-damage.md)/[AAM](lessons/aam-arm.md)/[闸](lessons/terminal-cancel.md)/[舰](lessons/own-ship-guard.md)/[失导](lessons/sam-blind-radar-sync.md)
- `气室 浮力 自由液面 稳心高 buoyantFactor 舱 破口`→[AIRC 静水](lessons/airc-hydrostatics.md)；`进水 满舱 困气 分段线性 水重 质心 allShips`→[AIRC 进水](lessons/airc-flooding-solver.md)；离线过，运行待验
- `真VS 容器 水下干舱 流体高度表 区块到达 遮罩深度 窗外水面 常驻力 施力器`→[AIRC 真 VS 实跑](lessons/airc-real-vs-run.md)；容器真 VS 已验
- `结构部件发黑 光照体积 glTexSubImage3D GPULightVolume 吊机部件 机械肢`→[Flywheel 光盒变大](lessons/flywheel-light-volume-grow.md)；容器真机已验
- `多格方块 连带拆除 onRemove VS建船丢方块 PushReaction.BLOCK Create拒搬`→[多格方块](lessons/multiblock-cube-moves.md)；容器真机已验
- `步行机 四足 脚掌 有效质量 横滚振荡 起身抛起 后空翻 爬行晃 VsFootInducer`→[步行机脚掌](lessons/walker-foot-contact.md)；容器真机已验
- `步行机 爬坡 下坡 台阶 原木 森林 落脚点 棱边 膝关节限位 三段腿 抬腿擦地 转向松开多转 LimbAdapt`→[步行机地形/转向](lessons/walker-terrain.md)；容器真机已验
- `步行机 跪地 脚掌竖直 三段腿IK 外放 变体统计 单种子不可靠 慢走翻车 慢速小跑侧倾 对角支撑 占空比 周期上限 急转 原地转`→[步行机姿态/机动](lessons/walker-posture-agility.md)；离线、容器真客户端已验
- `步行机 冲刺 80km/h 高速翻车 地面格子 物理线程姿态时差 离线复现不了 物理步抖动`→[步行机高速](lessons/walker-sprint.md)；离线、容器真客户端已验
- `步行机 俯仰 前俯后仰 前仰后俯 跳跃 落地弹跳 按脚按髋 低头砸脚 慢走偏航翻转 滞后姿态 站立限幅`→[步行机俯仰/跳跃](lessons/walker-pitch-jump.md)；离线、容器真客户端已验
- `乘员座 登车差一人 寻路精度 装船后座椅实体看不见 半空装船 测试驱动互扰`→[乘员座](lessons/crew-seat-boarding.md)；容器真机已验
- `多足 六足 八足 任意搭建 支撑余量 质心 三脚架 镜像成对 VS质心+0.5 多脚摩擦叠加 停下滑行 转向率爬升`→[任意搭建多足](lessons/walker-any-build.md)；离线、容器真客户端已验
- `拱腿 大角度关节 蜘蛛腿 逆解连续 膝反弯 高度带 转弯绕脚 脚站在髋外 坡上余量 跳跃推程`→[拱腿步行](lessons/walker-arch-leg.md)；离线已验
- `宽角关节 单向130 放置定弯向 扳手翻转 装反检测 踝余量 膝髋补位 落脚跳变 单例混沌`→[宽角单向](lessons/walker-wide-joint-one-way.md)；离线已验
- `原地转向 绕质心圆弧 偏航跟脚 摆动腿坐标插值 脚外伸 转速上限 跨弧落脚点 停转坡道 站立慢偏`→[原地转向](lessons/walker-spin-in-place.md)；离线已验
- `断腿 翻车 剩腿撑不住 按高度放平 趴平后脚离地 残段跟着回0 修好后起身 stand 拒绝`→[步行机断腿](lessons/walker-leg-loss.md)；离线已验，实机趴平已过
- Krunch：[计数](tech/TK-ACM-native-lifetime.md)/[快照](lessons/vs-krunch-voxel-remove.md)/[互卡](lessons/vs-collision-budget.md)；待验
- `静力绳 俯冲出门 不解锁 VS拖带20tick 甲板没记下`→[静力绳俯冲](lessons/static-line-dive-exit.md)；真 VS 已验
