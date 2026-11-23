# VSPEED-3 高速飞进已加载区：区块发送分摊

- 状态：待审（Fable 必审：VSPEED 钩子）
- 来源：[PL-025](2026-11-23-pl025-speed-dh-four-issues.md) 第 5 段 VSPEED-3 草稿（方案 a）；用户 11-23“基地卡、野地不卡”
- 执行：Claude Opus 5.5（实现会话）｜审查：Fable（AIRC 会话 session_01AcTM7RwTmU4xiUJQxVQZV1）
- 基线：`integrate-20261014@950c02a1`｜分支：`feat/vspeed3-send-spread`｜不部署
- 相关：[VSPEED-2](2026-11-18-vspeed2-physics-terrain-ahead.md)、[2b](2026-11-18-vspeed2b-many-fast-ships.md)、[TK-023](../../../工作经验/tech/TK-023-distant-horizons.md)、[TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)
- 不碰：5 个钉哈希的 `vs2/` 类、`FastPlayerPlace`/`RiderChunkGate` 逻辑（只读其 `tooFast`/`ticks`/`onServerThread`）、主通道、注册 ID

## 1 机制（读码 + 1.20.1 字节码）
- `ChunkMap.move` 对新进视野的区块调 `updateChunkTracking(p, pos, cache, wasLoaded=false, load=true)` → 区块已 ticking 就立刻 `playerLoadedChunk` 发包，无限速；太快的玩家被 `FastPlayerPlace` 一跳 2+ 区块，飞进基地一两秒几百个带方块实体的区块。
- 已就绪才会发；未就绪的由 `prepareTickingChunk` 就绪时经 `playerLoadedChunk` 直接发。
- 本模组无其他 Mixin 织这两个方法（`mixins.radaraddon.json` 已查）。

## 2 改动
- `mixin/MixinChunkMapSendSpread`（priority 1090，两名字 + `remap=false, require=0`，同 FastPlayerPlace 写法）：`updateChunkTracking` 头部——进视野 → `ChunkSendSpread.defer` 为真则取消；出视野 → `forget` 为真（欠着从没发过）则取消（不发 forget 包、不触发 UnWatch）；`playerLoadedChunk` 头部 → `sent`：原版另路发了就不再欠。
- `world/ChunkSendSpread`（顶层，EventBus）：太快或慢下来后 5 s 且 100 tick 内（`ChunkSendOwed`）、非旁观、距脚下区块 3..40（≤2 立刻发；>40 视为船坞等非视野区块，立刻发）、`getChunkNow` 已有 → 入待发表。每 tick 末每人按近到远发 `chunksSentPerTick`（默认 6）个，经反射调原版 `updateChunkTracking(…, false, true)`（`updateChunkTracking`/`m_183754_`），同包、同 Forge Watch 事件。换世界/掉线 → 整表丢；配置关或 A/B 开关关 → 余下的每 tick 最多 256 个尽快发完。反射失败 → 记错误、此后全走原版。
- `world/ChunkSendQueue`（纯）：去重、≤4096（满了这一个立刻发）、取最近 N 个（先大轴、再欧氏）。`world/ChunkSendOwed`（纯）：分摊窗口。
- 配置 `radaraddon-vsahead.toml`：`spreadChunkSends`（默认 true）、`chunksSentPerTick`（6，1–256）；`/radar_cruise opt off` 一并关。`/radar_vsahead` 加一行计数（欠着、后发、原版就绪发、出视野未发、丢、满了立刻发、最多欠、单 tick 最多发）。
- 方案 b（船同步分摊）未做：等用户 ④ spark 指向船渲染再议。

## 3 验收
- 离线 `python3 tools/ai/test_chunk_send_spread.py`：14 过 0 失败（键、近到远顺序、去重、4096 封顶、2 万次随机对照集合、分摊窗口时间与 tick 都要过；8 个变异全被发现）。退出/换世界清空在胶水类里（游戏类型），离线未覆盖。
- 编译：容器官方名类路径编 `ChunkSendSpread/Owed/Queue` + Mixin + `VsAheadConfig`（`RiderChunkGate` 替身）0 错。
- TK-017 台架“200 m/s 飞进 21×21 已生成区块、20 艘船”：**本轮未跑**（运行待验）。C2ME 共存：未测（运行待验）。
- 用户实机（运行待验）：按 PL-025 ①–④ 复测；高速飞进基地最低帧 ≥ 慢速飞进同处的 70%；`/radar_vsahead` 的“most sent in a tick”应 ≤ 6 + 脚下。

## 4 风险
- 欠着的区块晚到：6/tick=120 区块/秒，250 m/s 时前方远处的已加载区块可能飞过了才到（只影响已生成区；野地本来就不生成）。嫌慢调 `chunksSentPerTick`。
- 别的模组若也在 `updateChunkTracking` 头部取消/改写（C2ME 等），顺序未验。
- 不再发 forget 包的前提：欠着的区块客户端没有；若有别的模组另路发过同一区块且不经 `playerLoadedChunk`，客户端会多留一个区块直到下次出视野。
