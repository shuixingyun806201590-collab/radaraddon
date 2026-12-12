# 交战掉落与收轮地形
构建负责人 Codex，源码提交 perf/combat-client-probe-20261212@51b2ef83f，基线 d3209f7f9（游戏 e915aad2f）。独立工作树，已纳入道路 0ff48850d，未改主线、已覆盖海猴并核对 SHA256 与包内版本。

## 行为与边界
- 既有 DestructionDrops 已禁止 VS 方块本身的战利品，但 setBlock 的 onRemove、邻接处理仍可抛出库存。自研爆炸创建 VS 快照时按三维速度达到 VsAheadConfig.onSpeed（默认 24 格/秒）或有玩家实际乘坐判定，按船记录，含跨 tick 及保存恢复。慢速无人船不新增货物清除。没有距离门槛。沿用原船体破坏量。
- 仅同步移除和邻接回调期间在服务端 Containers.dropItemStack 拆分前消耗原栈，第三方同步创建的新 ItemEntity 在入世事件兜底取消，地面、已有物品、读盘及单纯动能接触不在新增范围。未扫描周边。第三方延后生成、脱离自研服务的爆炸不在此钩子内。每个符合条件的块按实际破坏时执行，不预清未受损库存。
- 收轮以 VsPhysics.seatedShip 关联的控制器为准，所有可收放轮及门关闭后，FlightChunkRadius 令地形半径为零，覆盖中心、原版发送与兼容的 Chunk Sending 4.1 队列。放轮、离座立即恢复半径 2，再按队列扩张。保留实体 tick、船坞、远景、服务器模拟与其他玩家的区块。适用现有 adaptiveFlightRadius 路径。客户端缺脚下区块时仅对收轮乘客放开 LocalPlayer.tick 的首个区块检查。
- dh_ground 协议 16，双端同版完全重启。未覆盖整合包，不需重新入库。

## 验证
- 52 项生产服务模拟、11 项掉落、R4 142242 项、231 项半径、43 项发送队列、10 项实体交接、4000 并发计数与 CSV 列宽通过。实际编译的监听器搭配模拟事件，4096 次拦截及读盘、客户端、普通掉落、非物品排除通过。GearCheck 使用真实控制器、89 次舱门与轮状态、拆轮和 32 个协议边界。正式 Forge 47.3.32 的 LocalPlayer 和 ItemEntityRenderer SRG 入口已核对，混入生效待实机。
- 旧样本 1797068326245 第 362457 ms 起 2543 ms，单次交换 16/18 帧 6.41 Hz、每帧分配 43.44 MB、5 次 FX。仅作定位，非当前对照。tools/ai/combat_window_compare.py 基线CSV 起点毫秒 持续毫秒 --compare 候选CSV 起点毫秒。另测持续 25 秒、静止、独立发射窗口。少于 100 帧不报 1% low。
- workspace.py check 既有交接与多篇经验超预算，未改他人内容。构建默认 768 MiB 内存不足，改为单次 3072 MiB。Gradle 丢空 Git 环境值，独立构建脚本补回两个空值，按实际 Git 记录核验。
- 首版 reobfJar + sealCores 通过，包内与清单均为 3e4479f7e283，dirty=false，三份密封数据、明文移除及新增客户端入口已核对。SHA256 78091d971949b30c2953985664d40c06de8c5a14b5d3c7e75281df6955bd48e9。

## 隔离复测
- 在 D:/CodexBuilds/combat-terrain-1212 重建隔离启动，使用独立模板和副本，原整合包未变。首版 3e4479f7e 的 gear1 和 spill1 均正常退出。
- gear1 三轮控制器，海平面上约 166–179 格，飞行约 100 格/秒。894 个间隔中两段 gear_terrain_off 分别 137、93 个间隔，均零 client_chunk_loads，含两次超过 2 秒的间隔（2269、2150 ms，堆占用 12234、12130 MiB，客户端加载和卸载均为零，GC 累计时间包含并发工作，不能当作停顿）。服务端收轮期间半径 0、sent 0、累计 delivered 分别保持 1360 和 1369，放轮后半径从 2 恢复。高速段 known 可能为零，不能替代静止低空回测。
- spill1 静止有人 VS，9 桶 243 栈，破坏 4 桶。服务端累计新物品 1→1、客户端 3→3，409 次入世拦截。测试时另有游戏实例启动，帧率不作验收。首版仍构造临时实体，故追加提前消耗。
- bfa3de1f7585 的 reobfJar、sealCores、清单和包内版本、dirty=false、三份密封数据及明文移除均核验通过。SHA256 c8af50635aeb1ee73f0dbc8588f37a29dcac8ef4d5b4c5783ad4a8e4a738a7d6。verifyspill.py 对实际重映射字节码配模拟接口，108 栈、空栈、客户端和范围前后普通掉落通过。未证明游戏内注入生效。
- 游戏空闲后在隔离目录依次 python testspill.py base1 base、python testspill.py spill2 candidate、python teststatic.py static1 candidate，分组日志后 python measurewarm.py base1 spill2、python checkterrain.py static1。核对破坏数、integrated_ship_stacks_consumed 108、integrated_ship_spills_blocked、入世差值及渲染，static1 设 Y=90 验证静止、离地不足 48 格的收放轮。容器实验不能替代同场景特效和发射实测。十倍尚未验证。

- checkterrain.py gear1 已复核服务端两次 0→2→7 及对应客户端完整区间。旧交战样本 362457–365000 ms 峰值 11606 MiB，2 次 GC 计时共 174 ms，不能用 gear1 的近满堆状态解释旧样本。独立测试加入 JVM 分配停顿和阶段日志，按组查看后对比。
- spill1 事件前 5 秒仍加载 97 区块。新对照两侧统一 spillwarm.py 编译的探针，600 tick 预热、事件后 560 tick，校验 9 桶 243 满栈和剩余 5 桶 135 满栈，分别统计首 2543 ms、10 s 及 25 s。旧 spill1 只能用 measure.py，不能混比。

## 独立交付 2026-12-12
海猴 1.20.1 独立完整模组包 bcf14d4489b8
包含已部署道路版 865fd4075 的改动。主协议 385，dh_ground 16，联机两端同包，完全退出后替换旧同名包并重启。不需重新入库。
高速 VS（默认三维速度至少 24 格/秒）或任意玩家实际乘坐的 VS 在本模组爆炸中，已破坏容器的库存直接消失。未破坏容器不预清，其他模组异步生成的物品不保证拦截。
全部可收放轮及舱门闭合时，现有自适应路径暂停给乘员发送普通地形，保留远景、船坞和服务器模拟。放轮或离座从近圈恢复。
掉帧时逐级降低装饰火花生成量，正常负荷保留原密度。
完整构建、封存、文件校验、控制器和特效离线测试通过。最终版未在游戏或专用服实测，未做帧率对照，不承诺十倍。

目录 D:/CodexBuilds/releases/combat-terrain-bcf14d448，SHA256 7a2a35d11c13ad2e41ee4f73471ec833251b41ba49cff4bdce3a5f90cdaa4454。旧包条目缺失 0，56 个 Road 类内容未变。GearCheck、StreakCheck、verifyspill、52 项服务模拟、11 项掉落、并发计数、231 项半径、43 项队列、10 项实体、22 项规划预算通过。用户暂不做新旧对照。

## DH 2.4.5b 上传和队列 51b2ef83f
- Spark kHj6llyXu7 单渲染线程 20:15:00–20:16:00，60 s 内 DH 入口 7496 ms，队列执行 3552 ms，提交调用栈展开 868 ms。各项嵌套。依据运行 jar 字节码，按三个类的 SHA256 选择混入。兼容开关 -Dradaraddon.disableDhLazyGlTask=true 和 -Dradaraddon.disableDhFreshStorage=true。未降低画质、距离、生成线程及原 4 ms 队列预算。
- tools/ai/DhQueueCheck.java 使用编译类加构建 classpath，原样模拟 eager 队列和调用真实 lazy 回调。深度 8/32/64，每轮 4096 任务，预热 3 轮、中位 7 轮，游戏退出后 5619→743、7997→1325、11302→2154 ns，1872→792、3896→1472、6368→2152 B。仅 CPU 队列微测，不能外推上传或 FPS。
- D:/CodexBuilds/combat-terrain-1212/testdh.py dh1 candidate 正常退出，天然首次上传 901248 字节。另用 dhcheck.py 在真实渲染线程逐字节读回 4 次 VBO（首次 ID 保持、二次更新、两次模式切换），GL 错误均 0，FIFO 200/200。checkterrain.py dh1 通过，静止离地 25.05 格，收轮 183 间隔零加载、放轮恢复 661。另见远景物体快照超过上限及 ControlCraft 兼容提示，未归入上传收益。未做整机对照。
- reobfJar、sealCores、ZIP CRC、包内提交、旧条目保留、实际覆盖哈希均核验。海猴 D259EB78，备份及完整哈希见部署日志。主协议 385，dh_ground 16 不变。

## 12 月 12 日晚客户端渲染
Codex 执行及自查，integrate-render-20261212 基于 62e4cefb4，代码 e51c54bd59fb。保留已部署 1cde989d2 的战略地图、道路、v3 大陆和先前 DH 优化。独立工作树 combat-client。未改协议、飞行判定、碰撞或游戏内容。

- farmesh-flight-1797083309523，收轮段约 195 秒无客户端区块加载仍有低帧。[Spark](https://spark.lucko.me/fFl4D5ch7B) 两分钟渲染线程 glBufferData 26.308 秒，其中共享批次结束调用链 12.224 秒。DhGroundMesh 14.996 秒含约 4.868 秒上传。以上重叠。方块实体约 9.98% 分布于不同渲染器，VS 移动约 1.71%，未跳过渲染和物理查询。
- DynamicVertexUpload、MixinDynamicVertexUpload 与 mixins.radaraddon.json 只对 RTX 5060 Laptop、GL 4.5、动态顶点至少 256 KiB 走同一可变 VBO 的 named data。禁用参数 -Dradaraddon.disableDynamicUpload=true。CombatPerfProbe 中 dynamic_upload 与 named_upload 分別统计回退和命中次数、字节、CPU 提交耗时，near_queries_saved 记录免查询数。
- DhGroundFrameTail、DhGroundNearCoverage 只在收轮暂停地形的全缺失窗口复用 7 帧，装卸事件使结果失效。DhGroundPartBounds 简化曲率计算。near_coverage_probe.py 反射夹具 184/184，变换包围盒 30000，半径 231、发送 43、实体交接 10、GearCheck、StreakCheck、DhQueueCheck 和采样检查通过。
- DynamicUploadCheck.java 在游戏 JRE 和实体显卡上逐字节读回，关闭光栅化、变长批次、每组收尾同步，11 轮中位，最大 384/512/1024/2048 KiB 的上传加绘制分别 141542→79714、286156→119337、537879→215562、985812→643900 ns。仅组件测量。隔离 Mixin 0.8.5 发行类对 Forge SRG VertexBuffer 实际转换命中一次，LaunchWrapper 有启动阶段及 Java 版本兼容提示。完整模组共存、命中率和帧率未验。
- reobfJar --offline 与 sealCores 成功，零丢失条目，56 个道路类不变。D:/CodexBuilds/releases/render-e51c54bd5/early-warning-0.1.7.0.jar SHA256 33f27e574bb00614f589046f73c462f7d7ff5762dc26a9eed90a0aef6a1292b8，同目录备份 previous-1cde989d2-early-warning-0.1.7.0.jar（CAD1A513）。游戏退出后已覆盖海猴，SHA256、包内提交和 ZIP CRC 均通过，专服未同步。
