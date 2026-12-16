# 蓝图首次写入与长帧判读

样本 1797461296199 的预览错误来自 Copycats 材质读取通知触发 VMod FakeLevel 区块源断言。随后 355 ms 的服务器栈在 SchemPlacementItem.placeChunk 同步取块。两者要分开核对。预览只拦精确匹配的虚拟世界通知，真实世界仍需更新。

VMod 1.3.0 在整块返回后才检查超时，仅缩短预算挡不住首次取块。主线程 getChunkFuture 也可能进入 managedBlock。仅在第一笔写入前暂缓，避免部分写入后重放。返回 false 前确认游标未自增，外层轮转后退出以免同 tick 空转。升级时复核类指纹和实际织入顺序。

AFTER_SKY 间隔可能跨多次交换或轮询。用原始总计和独立分组交叉验证，不能按时长一刀切。旧样本回放与实机待验项见[任务卡](../../docs/ai/tasks/2026-12-17-flight-smooth.md)。
