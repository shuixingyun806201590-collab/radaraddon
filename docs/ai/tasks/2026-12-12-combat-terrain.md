# 交战掉落与收轮地形
构建负责人 Codex，源码提交 perf/combat-client-probe-20261212@3e4479f7e，基线 d3209f7f9（游戏 e915aad2f）。独立工作树，未合线、未部署。

## 行为与边界
- 既有 DestructionDrops 已禁止 VS 方块本身的战利品，但 setBlock 的 onRemove、邻接处理仍可抛出库存。自研爆炸创建 VS 快照时按三维速度达到 VsAheadConfig.onSpeed（默认 24 格/秒）或有玩家实际乘坐判定，按船记录，含跨 tick 及保存恢复。慢速无人船不新增货物清除。没有距离门槛。沿用原船体破坏量。
- 仅同步移除和邻接回调期间取消服务端新 ItemEntity，地面、已有物品、读盘及单纯动能接触不在新增范围。未扫描周边。第三方延后生成、脱离自研服务的爆炸不在此钩子内。每个符合条件的块按实际破坏时执行，不预清未受损库存。
- 收轮以 VsPhysics.seatedShip 关联的控制器为准，所有可收放轮及门关闭后，FlightChunkRadius 令地形半径为零，覆盖中心、原版发送与兼容的 Chunk Sending 4.1 队列。放轮、离座立即恢复半径 2，再按队列扩张。保留实体 tick、船坞、远景、服务器模拟与其他玩家的区块。适用现有 adaptiveFlightRadius 路径。客户端缺脚下区块时仅对收轮乘客放开 LocalPlayer.tick 的首个区块检查。
- dh_ground 协议 16，双端同版完全重启。未覆盖整合包，不需重新入库。

## 验证
- 52 项生产服务模拟、11 项掉落、R4 142242 项、231 项半径、43 项发送队列、10 项实体交接、4000 并发计数与 CSV 列宽通过。实际编译的监听器搭配模拟事件，4096 次拦截及读盘、客户端、普通掉落、非物品排除通过。GearCheck 使用真实控制器、89 次舱门与轮状态、拆轮和 32 个协议边界。正式 Forge 47.3.32 的 LocalPlayer 和 ItemEntityRenderer SRG 入口已核对，混入生效待实机。
- 旧样本 1797068326245 第 362457 ms 起 2543 ms，单次交换 16/18 帧 6.41 Hz、每帧分配 43.44 MB、5 次 FX。仅作定位，非当前对照。tools/ai/combat_window_compare.py 基线CSV 起点毫秒 持续毫秒 --compare 候选CSV 起点毫秒。另测持续 25 秒、静止、独立发射窗口。少于 100 帧不报 1% low。
- 实机待验。隔离脚本缺 D:/CodexBuilds/radar-bench-1129 的 run_isolated_flight.py、background_flight.py、isolated-launch.json 及原生环境。相同场景、画质、运动、相机、箱内物品与事件数，分别采样 /radar_farmesh trace start 和 /radar_farmesh trace stop。关注 integrated_ship_spills_blocked（单机）、client_item_joins、item_draws、item_draw_ns、gear_terrain_off 与 client_chunk_loads。收轮稳定后验证地面加载为零、乘坐输入和视野，放轮及离座正常恢复。10 倍目标尚无新旧实机对照。
- workspace.py check 既有交接与多篇经验超预算，未改他人内容。构建默认 768 MiB 内存不足，改为单次 3072 MiB。Gradle 丢空 Git 环境值，独立构建脚本补回两个空值，按实际 Git 记录核验。
- 最终 reobfJar + sealCores 通过，包内与清单均为 3e4479f7e283，dirty=false，三份密封数据、明文移除及新增客户端入口已核对。SHA256 78091d971949b30c2953985664d40c06de8c5a14b5d3c7e75281df6955bd48e9。
