# 海猴飞行长帧

Codex guard-50 · 1797456538395 / ZOv3vGYkN0 / HW1BAkBkcV，P0–P6。9.6 s BIOMES 等待、3.4 s 流体等待、78 帧超过 100 ms。只动可选读取、渲染调度、后台节奏与诊断，保留所有实体更新和已有存档。

## 实现及复测

- P0 只对携带玩家本人脚下的 LocationPredicate 读启用 BIOMES 非阻塞路径。保留原 getBiome 取样和已完成的 BIOMES，未就绪按 LevelReader 走生成器。后者可能暂时看不到人为改写的群系。FULL、方块实体及其他位置仍按原规则。
- P1 VS 2.3.0-beta.10 的第 198 行是原始世界包围盒，保留世界、载具、身体范围、已加载和船坞检查，在速度读数暂时丢失且门仍开时沿用已有近期飞行状态。旧样本没记录具体漏过条件。看 FlightReads 的 bodyOver20、scopedOver20 和 grace。
- P2 小动态上传 named 单次达到 12 ms 才退让 2 秒，普通上传也慢则提早复位。无法避免首次阻塞。P3 两次船体准备后限制后续调度，实体耗时给 90 ms 短预算。保留实体 tick、强制网格、队列所有权和每类进度。
- P4 规划器复用同一斜街地块试选期的列信息，地面相对高差和候选边界仍重算。写入压实保持最后写入顺序，直接传调色板下标。仅单人地形压力且堆达 85% 时规划线程每页短让步，不暂停主线程。
- P5 仅精确匹配 DH 2.4.5b 的两个类，迭代跳过已移出窗口的旧根，其他读写越界照常失败。P6 FrameStalls 每 10 秒最长慢帧的 CPU、实体、网格、单次上传、已有围栏超时和运行中 tick 年龄。不是 GPU 时间，窗口内不同事件可能重叠。
- 开关 radaraddon.disableFlightLocation、disableFlightFluidGrace、disableUploadBackoff、disableShipBurstBudget、disableDhRootWindow（后四项同前缀）。无新配置或协议要求。

## 离线验证

tools/ai/frame_peaks 下 check_hooks.py、DhShiftCheck、CityOrderCheck、StallChecks、PeakChecks，另跑原 UploadTunerCheck 和 MeshBudgetCheck。真实 DH 原类 24 次越界，织入后 24 次通过且越界 getNode/setValue 仍抛出。100 万次覆盖写入按 LinkedHashMap 删除再插入对照，159694 个有效项一致。
基于 e5e110eab 的 CityAllocationCheck 120/210/360 同种子、同平地、1.6 GB 堆，方块序列哈希逐项一致。主线程累计分配 739/17925/18791 → 739/8115/10736 MiB，单轮耗时 2859/24979/24976 → 2632/15172/17889 ms。最终整合城市版本另验，不可等同玩家实飞。实机目标 1% low ≥30，>100 ms 次数/分钟较 12.58 降 90%，无秒级同步等块，接近 20 TPS，尚未验收。

## 海猴交付

功能 b61a394e9229 推送并登记，已通知城市、DH、协调会话。基于已装 ee22ab91642b 合线 a764f90b01a0。离线 reobfJar 和 sealCores 完成，dirty=false，CRC 与 11 个目标的 Mixin 转换检查均通过。无游戏进程时覆盖海猴 F72DFB03，已核验原包备份 3B0EB00E（.ee22ab91642b.previous），覆盖前 51 项、后 50 项无遗漏。仓库已有交接和索引超预算、历史断链，workspace.py check 未全绿。

同版本城市对照使用最终编译类，旧组在类路径前置 ee22ab91642b 的 CityPlan、CityWrites、CityPlanner、CityTramWires。半径 120/210/360 依次有 364008/1212826/3757863 块，序列哈希 b56ed87ab30944dc/b03e8a9fcdafd15c/20af6bdf7586fbef 两组一致。累计分配 MiB 为 655/17898/18695 → 656/8119/10766，单轮 ms 为 2918/23897/24547 → 3677/19855/18343。小城没有收益，反序复测 120 预热后三次中位数 1266 → 1344 ms。单种子离线数据，不能据此推出 TPS 或实飞帧率。实机需观察 FlightReads、FrameStalls、同路线 FarMesh CSV 和 Spark。
