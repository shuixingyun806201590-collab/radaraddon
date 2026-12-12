# 交战慢帧
Codex 开发与构建，基线 2c03536a7。对齐渲染阶段、GPU、服务端 tick 和特效。保留画面与玩法。以同场景平均 FPS 和 1% low 验证 10 倍目标。

de460ff2d 已合线。reobfJar、sealCores 通过，海猴 D53357A6，原包 C5B09510，备份见部署记录。
手动 /radar_farmesh trace start stacks，再 /radar_farmesh trace stop。GPU 时间戳延迟回读，含队列空闲，-1 缺测。跨 2 秒间隔保留并单列。窗口按客户端 FX 或单机 PAC 事件划分，并非仅 PAC。hmd、stores、icon 为嵌套计时。服务端最大 tick 按完成时归帧。
离线通过 4000 并发计数、100 行模拟 GPU 延迟、130 行模拟窗口和 CSV 90 列、R3 图标两种模式各 11805 项。旧 Spark 为改动前渲染线程聚合数据。没有游戏内对照，不推断提速倍数。
