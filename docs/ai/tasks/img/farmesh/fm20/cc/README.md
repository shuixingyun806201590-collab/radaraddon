# CC 显示器崩溃复现（整机台架已验：单人，llvmpipe，canary replace_streams=false 偏差；不是实机已验）
场景：fb2 副本；高级电脑 -200,100,-600，东侧 3×2 高级显示器（未拼合，6 个独立 BE），startup.lua 每 0.05 s 刷新；
玩家 y700，datapack tick 每 tick 传送 2 m（40 m/s），x -200 ↔ +200 往返，每段 10 s，显示器区块与玩家相距 0–25 区块，反复跨过 10 区块视距边缘。
每 2 分钟 `/forge tps` + `/radar_vsahead`（samples.txt）；HITCH/stall/MonitorBlockEntity 行在 hitch-lines.txt。

| 组 | jar | 时长 | 结果 |
|---|---|---|---|
| A | 0.1.6.8 原版 810e3b9b09b9 | 20 min | **未崩，复现未达成**。门控只在第一趟触发（2688 reads answered without waiting, 1 fast player），之后计数不再增加；Overall tick 5.4–19.4 ms，TPS 20；无 HITCH/stall |
| A（作废） | 0.1.6.8 | — | 显示器在世界出生点（-200,64,-600）的出生区块内，常驻加载，窗口不可达。datapack bench_dp |
| A2 | 0.1.6.8 原版 810e3b9b09b9 | 20.5 min | **未崩，复现未达成**。datapack bench_dp2：显示器 2800,100,-600（离出生点约 3 km），玩家 y700、60 m/s、x 1300↔4300 往返。`execute if loaded` 探针（probe.txt，每秒一次）显示显示器区块重新加载 25 次；只有玩家在 ±100–200 m 内时为 1。CC 每次重新加载都重启并刷新显示器（bench.log：03:11 改日志后 19 次 boot、139 条 draw 记录）。门控 answered without waiting：0→18524→36355→37079，之后 15 分钟只 +48、+48（37175）；fast players 全程 1。Overall tick 6.8–14.9 ms，TPS 20；无 HITCH/stall/MonitorBlockEntity |
| B（smoke，不是修复证明） | 0.1.6.8a af6ca08b7（bench-key） | 10.5 min | 同 A2 路线。未崩，无 MonitorBlockEntity/Expected CC 异常。显示器区块重新加载 13 次，CC 每次重启（13 次 boot）。门控 answered without waiting 共 112（A2 为 37175），`[RiderChunkGate] a chunk on its way` 日志 0 行，`/radar_vsahead` 显示 `chunks on their way left to vanilla 0`。Overall tick 依次 8.3/97.3/66.2/13.1/10.9/8.7/9.5/13.6/9.1/8.4 ms，TPS 20/10.3/15.1/20…；`Can't keep up` 5 次（2.3、2.1、13.3、2.1、6.8 s 落后），A2 同路线为 0 次。原因未查，不下结论 |
