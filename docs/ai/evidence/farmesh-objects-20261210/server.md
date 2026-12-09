# 服务端订阅、调度与模块编译

## 已执行

`tools/ai/farmesh_objects_server/run_server_checks.py --runtime <official MC runtime> --output <temporary results>` 对本轮全部 `DhGroundObject*.java`（common/server）、实际 `DhGroundNetwork` / `DhGroundChannelVersion` 重新编译。

- Minecraft：官方 mapped 1.20.1 的 ServerLevel/ServerPlayer/Chunk/BlockState/PalettedContainer/FriendlyByteBuf；Netty 和 JOML 等来自官方 server bundle。
- 明确的边界替身：Forge 事件包装/注解、SimpleChannel 传输、VS integration、未改动的五个旧 packet binding、项目 config/logger 引用。不会在替身中模拟 live Minecraft 世界；实际调用禁止的 live/transport 边界会抛异常。
- 主机 JDK 使用 `-source 17 -target 17`，没有宣称 `--release 17` / 整包 Forge / 封存通过。

检查通过的独立场景：

1. 半径 0、1、2、16、128、257 的方形螺旋扫描；正负及世界边缘坐标；每完整轮没有遗漏/重复，下一轮回到中心。
2. 圆形范围按区块 footprint 相交判定，边界部分区块保留，乘法不发生 int 溢出。
3. 128 待发送记录 / 4MiB 上限、保留靠近玩家的对象、近者优先发、修订去重、空修订可替换。
4. 发送字节预算、8192 sent 修订上限、传送后删除越界待发送记录；access-order 保留热点证明，RD32 的 65×65 近圈加远圈更新不会整轮淘汰导致持续重发。
5. 10 tick 内的多个订阅更新合并为最新 token，10 tick 到时应用并重新扫描。不能丢掉客户端唯一一次新 token 请求。
6. 实际 FriendlyByteBuf 的固定 14-byte demand 往返，非法长度/半径/负 token 不排服务端工作；旧 format 11 被跳过。
7. S2C 完整空区块携带 dimension、world epoch、subscription token；独立通道 12、消息 5/6 与旧五项一起登记，旧通道 11 不接受。

循环断言数量只是穷举坐标，不把它写成同样数量的独立测试。

## 运行设计与限制

- 只接受开启/半径/订阅 token，不接受客户端世界或坐标；使用实际 ServerPlayer、VS 世界位置和 Level 实例。FakeLevel 首先排除，VS 船坞不采集。
- 全服至多 64 订阅者 / 8 世界；每 tick 只选择一个有订阅的世界，采集总 deadline 为 0.5ms，至多尝试一次完整同 tick section 复制。后续 worker 只读 detached palette。
- 核心服务循环 deadline 1ms，包含采集、完成结果、发送和新扫描；这是协作式检查，不是 JVM 可抢占的硬实时保证。有限的订阅位置/VS 核验在核心计时前，单次 palette copy / 字节编码 / GC 也不可被中途抢占。
- 新扫描至多 64 坐标/tick。先发送已经准备好的更新，再做发现扫描，避免慢扫描永久饿死发包。
- 字节硬额度：全服 128KiB/tick、每玩家 64KiB/tick；`1024 + 8×span` 保守估计包含包头。一片最大约 33KiB，能独立进入预算。
- 40 tick 心跳 / 120 tick 租约；移动 256 格、范围变化或重载产生新 token，断线/维度实例变化清订阅。闲置世界最终关闭，停服释放服务。
- 周期扫描/重采样覆盖未发 Forge 事件的模组改动；正常放置/打破/液体事件加速脏标记。不能承诺所有模组直接写块都在同一 tick 更新远景。

原始输出见 `server-compile.txt`、`server-checks.txt`。真实性边界是 API/纯状态与真实 byte buffer 验证；没有实际多人服、TPS 或用户存档飞行结论。
