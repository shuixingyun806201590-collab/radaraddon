# 城市收尾与上传
2026-12-14 海猴 f9e71312768f，备份在用户 .codex/releases/f9e71312768f。截图城0 v52 半径481 已写2531/2531，无法区别铁路与邻接校正。原 largeBuildBusy 会阻挡后续大城，校正按排序后的区块逐个处理且未存档。完成集合核对后只保留坐标、区块索引、站点、曲线等信息，允许一座收尾时下一城准备，两座收尾则限流。只预扫边界，应用仍逐格核对实际方块。按区块保存 shapeCursor 和 shapeTotal，换址清空。状态看 /campaign cities status 的铁路连接、连接校正。既有存档首次仍需重算 v52 计划和首次收尾，未确保指定城实际完工。
CityTailCheck 真实类离线验证2531项存盘、恢复、换址、紧凑数据和曲线保留。DH 连续慢帧走原限时轮转，临界值与下限测试通过。20:37:43 海猴启动失败，latest.log 779、913 行提示 Non-private field cannot be aliased。整合包的 VertexBuffer.f_231217_ 不能用私有 @Shadow 别名。编译和 JAR 封装检查无法验证实际 Mixin 变换。2148065b19ee 移除该 shadow，恢复 glGetInteger(GL_ARRAY_BUFFER_BINDING)，两项类文件与 f401fe4e3c8f 的封装包逐字节相同。保留工业、城市收尾和 DH 调度，游戏启动待验。

## 2026-12-18 战略地图与攻城

beginShapes 释放完整图纸，planOf 会返回空。原 OperationAtlas 只重建 BUILT，导致已写完的城市在连接校正阶段长时间无图。不能把收尾摘要当完整图，不能提前写 BUILT。规划时缓存独立小图并随城市存盘，旧档异步恢复，失败冷却后重试。用 operational 同步攻城、接壤签名与工事火力，按施工编号对照状态。见[城32与首都回放](../../docs/ai/tasks/2026-12-18-city-ready70.md)。
