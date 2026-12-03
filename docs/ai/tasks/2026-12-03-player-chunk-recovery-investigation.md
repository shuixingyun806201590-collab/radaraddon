# Per-player terrain recovery investigation

Report: one player loses visible terrain after prolonged flight, others nearby unaffected; reconnect restores it. Actual reporting player's logs/version unavailable. No claim that these findings uniquely explain the screenshot.

Audited baseline: source 6419ada3469d, local Chunk Sending 1.20.1-4.1 jar. Investigation baseline only; subsequent fix is recorded below.

Confirmed policy liveness defect: FlightChunkRadius.holdExpand blocks at average MSPT >40 without deadline; FlightRadiusState resets expandedAt every held tick. Prior isolated actual-policy test: after 12000 stopped ticks effective=5,target=13,flying=false; no-hold control effective=13.

Confirmed conditional queue deadlock: FlightChunkSendingMap.keySet excludes pending terrain outside the effective radius. FlightChunkSendingBridge.readyQueued counts ALL resident pending entries through entrySet, including those excluded from selection. holdExpand waits for this count to become zero before expansion. A loaded pending entry at chunk (10,0), radius 5, original 13 creates a cycle even with a healthy server.

Reproduction: compile actual FlightChunkSendingMap, ChunkSendQueue, FlightRadiusState, and the verbatim extracted readyQueued method with scoped Minecraft/config/range fixtures. Advance 12000 stopped ticks, selecting/removing eligible sends each tick. Result: radius=5 target=13 flying=false pending=1 selected=0 readyCount=1. This is a deterministic policy/queue reproduction, not a full Forge integration test.

Reachability evidence: javap of installed Chunk Sending 4.1 ChunkMapMixin shows playerLoadedChunk can attachToPending and cancel BEFORE ServerPlayer.trackChunk, where our known ledger is filled. Thus pending entries need not belong to our known/sent ledger, and its outside-radius cleanup cannot be assumed to clear all external entries. Actual dispatch copies keySet; external queue keeps excluded entries. All states are per-player and cleared/recreated on disconnect/world changes, consistent with but not proof of the user's observation.

Other audited paths: ahead sending already avoids spare() when chunksending is present and yields while adaptive radius manages player. Client shipyard guards target shipyard/far coordinate cases; no evidence yet that they caused the reported terrain holes. Do not call sent ledger a client acknowledgment: no such receipt proof exists here.

Fix requirements: only currently sendable terrain debt should block the next ring; preserve excluded debt for later sending, distinguish remote/shipyard entries and dimension teardown; add bounded progress under persistent server load without full-radius packet bursts. Add reason/debt-age diagnostics and two-player/real Chunk Sending integration tests. The initial investigation did not modify production code; see the subsequent fix below. Need reporter's server/client build and CHUNK-R1 state before reconnect for incident attribution.

## 修复交付（2026-12-03）

构建负责人：Codex；独占工作区 D:/CodexBuilds/radar-claude-1202。
源码提交：integrate-fix-terrain-access-20261202@868d2e55c。

- 外部发送队列仅把当前有效地形范围内、已驻留可发送的条目计为扩圈债务。使用生产原生 ChunkMap 范围判断；未来圈条目保留在外部模组的原队列，不丢弃、不强制发送。
- 服务端平均 tick 超过 40ms 改为每至少 100 tick 扩一圈。当前圈真实欠账仍硬阻塞；未负载时沿用原扩圈配置。没有改服务器原始视距、客户端13区块、DH距离或存档。
- 状态输出新增 recoveryDebt、recoveryBusy、eligibleExternalQueue，区分真正待发区块与服务器繁忙。未增加网络字段/协议。
- 新回归 tools/ai/test_flight_recovery_liveness.py：固定旧提交 cf9c5b88b，原样提取 readyQueued，编译生产 map/queue/policy，Minecraft对象和范围为最小替身。旧版12000 tick仍 radius=5、pending=1、selected=0；候选第122 tick恢复13，条目恰好发送一次。16项断言通过，覆盖当前圈债务、远端条目、保留未选项、每tick配额、持续繁忙渐进恢复和不绕过真欠账。
- 原有 test_flight_chunk_radius.py 28项策略/优先级断言通过，旧队列反例按预期失败。结果 build/player-recovery-tests.log。
- 这里的 tick 数是固定输入策略测试，不能当真实落地耗时。第二玩家隔离只测试状态独立，不是双人专用服实机验收。

运行待验：真实 Chunk Sending 4.1 专用服两玩家，一人长时间高速飞行再回到地面/下座椅，另一人旁观；恢复原视距、无永久洞、无突发全圈发送。复现时记录状态字段和双端版本。无受影响玩家日志，不能断言这两处缺陷解释全部截图；先前 DH 海面破洞仍为独立未验问题。

构建与部署：reobfJar --offline 与 sealCores 全部成功，CRC/三核心封存/clean构建身份通过。发行构建5d7116dfcbc9，包含源码868d2e55c；SHA256 B7FC9A189F1A6318AD8E3F7773897B14E89CF129DF947A21AA152AEE31D5C562。已确认MC不在运行，备份旧包0F09B63D并替换海猴客户端。归档 D:/CodexBuilds/releases/0.1.7.0-20261203-player-recovery，旧包在previous。专用服未部署；多人服必须同包更新服务端并重启后复测。未启动游戏，未改配置/存档。

文档检查：workspace.py check 未通过，现有交接/经验索引超预算，另有4篇既有经验超过5KiB；DH reflection 未设置DH_JAR而未运行。本轮不整理其他会话文档，修复文件自身 diff --check 通过。
