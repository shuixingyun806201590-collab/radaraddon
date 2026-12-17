# 海猴内存压力下的远景与区块边界等待

guard-50，fix-farmesh-reserve-20261218，诊断时已装 0089549c0429，打包前合入实装城市版 873a999063d1 和交接 83a0593c8。用户反映三个版本远景空洞，开关无改善。未改玩家配置、协议、存档或其他模组。

12 月 18 日海猴 latest.log 中 mesh 已开，前 117 条内存报告均为 level=2。06:24:16 第 3 代场景第 23400 帧 asked、answered、tiles、baseDraws 均为 0。06:27:16 短暂回落至 1，06:28:00 已有 175 请求、167 个瓦片和 10 次基础绘制。历史 -2、-3 也有绘制记录。原 DhGroundMesh 同时拦截请求和构建，开关无法解除保护。

只给基础地表独立预算。二级压力下需可用物理内存 ≥640 MiB、Windows 提交余量 ≥768 MiB、堆余量 ≥1024 MiB。前 117 条有 109 条满足，属离线判断。每圈参数至多 12 格，起始层至少 2，目标距离上限 8192 格，实际半径随分层向上取整。每 100 ms 最多请求两块，慢帧时 250 ms 一块，计入在途和待着色，达到 6 暂停。每 80 ms 最多启动一层构建。低于底线暂停新请求和新构建，仍消费在途结果。离开二级 15 秒后恢复。重型地物、DH 和真值导入仍沿用原保护。实机看 FarMeshMemory 的 baseRoom 和 FarMeshHorizon 的 compact、room、baseDraws，并检查换世界、近景接缝、低空移动和压力恢复。

[Spark S0ty8CsdjA](https://spark.lucko.me/S0ty8CsdjA) 仅有 Server thread。68320 ms 样本内 10172 ms 落在破坏收尾的邻居通知跨区块同步等待路径。DestructionBreaker.settle 在源已卸载时跳过，只有直接相邻区块缺失时才逐个通知加载侧，保留事件、顺序和间接形状回调。未给缺失侧补发，模组回调仍可能另行读取区块。实机复测观察 getChunkBlocking、边缘水流和红石。

隔离回归使用 JDK 17 与 Minecraft 1.20.1 编译依赖，启用断言跑 MemoryGuardChecks、BaseBudgetChecks。内存策略 46164 项，400 组环带、请求与覆盖回放最多 69 张叶瓦片，假设立即回包。test_weapon_destruction_settle.py 2111 项，test_settle_boundary.py 58800 个方向、取消、调试组合和缺失源区块检查。均未启动玩家世界。
