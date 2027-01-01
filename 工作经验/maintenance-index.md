# 维护经验索引

[返回总索引](INDEX.md)

- [动态上传、步兵、履带、远景等价检查与炮座余箱](lessons/2027-01-01-render-perf.md) 离线过，实机待验

- `VS Krunch 物理岛 刚体0 闲置 休眠 唤醒`→[分岛计时和休眠](lessons/vs-idle-islands.md)，独立台架已验，游戏待验

- `气室 浮力 自由液面 稳心高 buoyantFactor 舱 破口`→[AIRC 静水](lessons/airc-hydrostatics.md)；`进水 满舱 困气 分段线性 水重 质心 allShips`→[AIRC 进水](lessons/airc-flooding-solver.md)；离线过，运行待验
- `真VS 容器 水下干舱 流体高度表 区块到达 遮罩深度 窗外水面 常驻力 施力器`→[AIRC 真 VS 实跑](lessons/airc-real-vs-run.md)；容器真 VS 已验
- `结构部件发黑 光照体积 glTexSubImage3D GPULightVolume 吊机部件 机械肢`→[Flywheel 光盒变大](lessons/flywheel-light-volume-grow.md)；容器真机已验
- `油门 溜行 停不住 对角两腿 原地踏步 松开W 步幅 高速转向 侧向加速度 档位 刹车`→[步行机油门](lessons/walker-throttle-stride.md)；离线已验
- `船上部件 暗斑 阴影 转向发黑 光照体积 lightBox MixinFlwContraption 外包盒`→[船上部件光照](lessons/vs-ship-part-light-rotated.md)；容器真机已验
- `多格方块 连带拆除 onRemove VS建船丢方块 PushReaction.BLOCK Create拒搬`→[多格方块](lessons/multiblock-cube-moves.md)；容器真机已验
- `S50 机枪穿人 尾爪悬停 抛车 破甲 跳杀 孤儿爪` → [战斗重构](lessons/s50-combat.md)，含原图碰撞和刚体回归。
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
