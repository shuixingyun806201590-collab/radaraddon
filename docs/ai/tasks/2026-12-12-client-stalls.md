# 客户端掉落物和远景上传
1797068326245 单帧与多次交换分开分析。只处理客户端远景、静止物品和纹理绘制。

e915aad2f 已快进集成并部署海猴 25056DDD。ClientStallCheck -ea 隐藏 GL 上下文验证先前和本次 1282 区分，64 个物品 16 tick 的策略延后次数为 0/512/768。探针并发和列宽、reobfJar/sealCores 通过。待实机检查两项新计数 resting_items_deferred 和 sprite_interpolations_skipped、掉落物移动与拾取以及远景上传日志。客户端远处静物可晚 3 tick 更新，服务端不变。
