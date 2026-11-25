# CC 显示器崩溃复现（整机台架已验：单人，llvmpipe，canary replace_streams=false 偏差；不是实机已验）
场景：fb2 副本；高级电脑 -200,100,-600，东侧 3×2 高级显示器（未拼合，6 个独立 BE），startup.lua 每 0.05 s 刷新；
玩家 y700，datapack tick 每 tick 传送 2 m（40 m/s），x -200 ↔ +200 往返，每段 10 s，显示器区块与玩家相距 0–25 区块，反复跨过 10 区块视距边缘。
每 2 分钟 `/forge tps` + `/radar_vsahead`（samples.txt）；HITCH/stall/MonitorBlockEntity 行在 hitch-lines.txt。

| 组 | jar | 时长 | 结果 |
|---|---|---|---|
| A | 0.1.6.8 原版 810e3b9b09b9 | 20 min | **未崩，复现未达成**。门控只在第一趟触发（2688 reads answered without waiting, 1 fast player），之后计数不再增加；Overall tick 5.4–19.4 ms，TPS 20；无 HITCH/stall |
