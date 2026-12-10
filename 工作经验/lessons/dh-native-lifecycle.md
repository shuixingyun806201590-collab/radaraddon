# DH 原生模式：清退旧工作与有限建筑提交

日期：2026-12-10。任务：[DH-NATIVE-1](../../docs/ai/tasks/2026-12-10-dh-native-warzone.md)。源码/专项结论，整包与实机尚未完成。

## 已定位的问题

旧 `/radar_farmesh off` 仍会进入 DH 自定义粗块路径，不能充当“只用原生 DH”的对照。只关闭 draw 也留下旧对象导入、truth 入队、DH 上传顶点解析和每帧 section 扫描。客户端专项直接运行生产入口，冻结旧入口在 native 测试条件下失败。

旧 DH group worker 在切换之后返回，结果进入 DONE 队列；如果新模式不再执行旧循环，该组可能没有被消费/移除。修复须在主线程检查 generation，使用创建时的 DH 世界句柄异步移除晚完成对象；不能为清理重新开启整个旧流水线。

服务端专项还发现两处边界：`WorldBorder.isWithinBounds(ChunkPos)` 仅判断区块相交，不能证明玩家点或完整建筑在边界内；一次后续施工通知也不能把已有提交后的有限保留时间从40tick缩短到10tick。两条均保留修复前失败与修复后通过记录。

## 保持的约束

- native/off 停旧地形工作时，独立云仍须每帧重置深度，并保留 DH 相机投影信息。切回 legacy 需重新进入世界，让 DH 重新上传覆盖元数据后再公平比较。
- 完整城市选择 native/legacy 后固定后端；释放使用取得时的世界和后端。一个 native 玩家不能全局抹掉其他位置 legacy 玩家的需求。
- 只为已有建筑计划申请有界 FULL 非 ticking 区块。实际 MC future 完成前不释放物理并发名额；取消只取消自己的订阅，不取消共享世界生成 future。
- 所有 DH 外部调用在唯一受限 worker。世界 wrapper 需解包后与真实 ServerLevel 身份匹配；外部调用卡死不能通过增加线程绕过。
- `SUBMITTED_UNCONFIRMED` 仅表示公开 API 返回受理。有限租约宽限、成功调用和抽样读取均不能冒称 LOD 入库或客户端可见完成。
- 原生建筑更新只提交有限真实区块；不重试 TK-023 中把大量粗略伪区块塞入 DH 追高速的失败方案，不接管它的世界生成器。

专项入口：`tools/ai/dh_native_poi/client/`、`server/`、`access/`、`campaign/`。实际性能收益和远方建筑可见性须用同场景、同 DH 距离与同光影的游戏测量确认。
