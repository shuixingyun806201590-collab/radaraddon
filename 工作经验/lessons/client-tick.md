# 远景查询与客户端更新

旧样本 farmesh-flight-1797278279709 只取 poll_calls、flip_calls 各为 1 的 65,531 行。342 帧超过 100 ms，332 帧跑多次客户端更新，273 帧 client_tick_ns 合计超过 10 ms，68 帧有区块加载，131 帧有 GC。集合重叠，补 tick 可能是前帧阻塞的结果，不能直接当成原因。

[渲染线程采样](https://spark.lucko.me/42Ghwlsjg3) 中 tick 124928 ms，实体更新 56456 ms，DhGroundClient.onClientTick 9340 ms，二者都是包含下层调用的耗时。远景页筛选时 HashMap 的树查找反复出现。打包 X/Z 的 Long 哈希会让多组坐标落入同一桶。换成保序原始长整型键，仍按原顺序淘汰。距离是评分下界，先按距离和已有页面惩罚排除不可能胜出的候选，延后其覆盖检查，仍从实际缓存读取成员。不能提前把未检查的组判为已覆盖。

同一飞行更新内按区块查一次，保留真实区块接手和空缺时启停逻辑。粗页材质只在完整准备后标记，资源重置换代，预算中断须可续。烘焙按面先累加定向模型，再逐面分配一次固定种子的通用模型结果。不要在新查询后继续引用模型上一次返回的临时列表。

旧 client_tick_ns 是 START 最高优先级到 END 最高优先级的累计值，已含 client_pre_ns 和 client_entities_ns。client_post_ns 量到 END 最低优先级回调，包含 dh_client_tick_ns，均为事件观察窗口。client_tick_max_ns 是单次最长窗口。client_tick_alloc_bytes 记该线程窗口内累计分配，平台不支持时为零。chunk_packet_ns 和 chunk_packet_calls 只记客户端主线程正常返回的区块包处理。各列不可无差别相加。详见[任务卡](../../docs/ai/tasks/2026-12-15-client-tick.md)。
