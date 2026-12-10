# FarMesh V2 数据源与增量照明证据

## 本次结果与范围

数据源专项已用官方 Minecraft 1.20.1 类和 DH 3.2.0-b / 3.4.0 类分别运行，各 **192 条行为断言**（已有 165 条 + 编辑收尾 27 条）。真实原版 DedicatedServer 已完成“已存但未加载区块 → FULL → detached copy → build → codec/store → 长持有后编辑 → 重复编辑 → 照明确认 → 退票 → 取消第二个真实请求 → 正常保存停服”的链路。

这是本地实现与专项验证记录，**不构成任务卡 §8 的正式独立审查结论**。本次没有推送 GitHub、打游戏包或部署；候选发布及独立审查由主执行者完成。

- 任务基线：`integrate-20261014@46068567dff2feaa89b531ae1cfbf71cabaa4a99`，完整树 `a8f7b6c19dffdd4e166c4c840f19264910480866`。本地稀疏快照历史不得推送。
- 本范围：服务端 Store / Watch / Server、准备队列及 Minecraft 后端、物理请求 permit、保存区块头扫描、DH 公开接口和有界读 worker、客户端 DH source / work，以及相应测试工具。
- 来源清单与内容哈希见 [source-files.txt](source-files.txt)、[source-sha256.txt](source-sha256.txt)；运行库哈希见 [source-runtime-sha256.txt](source-runtime-sha256.txt)。

## 数据来源与调度约束

服务端先使用已加载的真实区块。自身对象磁盘缓存恢复后属于待复核数据；未加载位置先通过原版异步 `ChunkScanAccess` 查询小型存档头，已有存档优先交由真实 Minecraft 取到 FULL。不存在已保存区块时才尝试 DH 完整列；没有可用完整列，再由受限生产者请求真实 FULL。存档头只决定来源优先级，并不把任意 NBT 头当作完整可渲染区块。

DH 接入只反射公开 API，不写 DH 配置、数据库或生成接口。导入要求完整 16×16 列及合法高度、材质、天空光与方块光；内部缺列/缺段不能转换为空地。DH 返回的 Y 在两版官方实现中已经是绝对高度，不能再加一次世界最低高度。客户端与服务端各有唯一的物理读 worker；超时取消只取消本方结果，忽略中断的第三方调用未实际结束时不另开线程。世界、连接、epoch 和精确 wrapper 身份隔离旧结果。

准备队列全服共享。默认物理并发 2，配置范围 1–4；活动队列上限为配置并发加 4，FULL 城市/采集租约不继续占用生成中的名额。每 tick 最多启动一个原版请求。FULL 票据 radius 0 对应 level 33，不授予方块/实体 ticking；真实测试另查了 `isPositionTicking=false`。服务器负载高于阈值时不启动新工作，清理和已有结果处理继续运行。取消订阅时立即撤私有票据，但物理 permit 只在原版共享 future 实际结束后归还。

官方字节码核对记录在 [source-official-bytecode.txt](source-official-bytecode.txt)：Minecraft 的 `getChunkFuture` 在主线程调用会 `managedBlock`，所以生产入口在唯一 dispatcher 中调用并经原版 mailbox 回主线程；不存在服务器 tick 内 `join/get` 等待。保存头扫描也是异步 mailbox 操作。

Store 的同 tick 复制仍由全服统一选择的单个世界执行，之后 palette/build 使用 detached 数据。发送预算按实际 codec 长度计费；当前上限 8192 spans、最大编码 263965 bytes，单玩家 384 KiB/tick、全服 512 KiB/tick，最大合法包不会被较小发送额度永久饿死。codec/material/快照本身的专项归 [capture.md](capture.md)。

## 这次收敛的具体风险

### 增量照明不能只看 `isLightCorrect`

真实测试在空中放置 glowstone 后，立即观察到 `isLightCorrect=true`，但临近空气的引擎方块光和同 tick 快照光都为 0。这个标记不能证明刚发生的编辑已完成增量光照。

`changed()` 现在增加 entry generation，并重新建立该编辑自己的两阶段观察：首次至少延后 2 tick；首次结果后再采一次，第二次不得早于最新编辑后 20 tick，也不得早于首次结果后的 2 tick。`current()` 在确认记录仍存在时为 false，因此准备完成的私有票据继续保留。`advance()` 先检查 generation，旧的 detached job 即使完成，也不能发布成新编辑的首次观察或确认。没有使用全世界 `hasLightWork()` 等待条件。

这是一项有界延后与复核策略，**不是针对任意光照队列拥塞的完成屏障**。本轮真实场景的第二次结果与引擎一致；没有测任意持续过载下的最坏收敛时间。

### 长时间城市持有后，旧 ready 年龄会提前退票

修复前：tick 2 达到 FULL，城市每 20 tick 续租到 tick 300；最后编辑令 `captured=false`，然后释放城市 owner。tick 301 因最早 ready 年龄超过 200 tick，私有票据仍会被超时释放，确认尚未完成。相同回归断言在旧编译产物上失败，在当前实现上通过：

- [source-lease-counterexample-before.txt](source-lease-counterexample-before.txt)：`active=0 releases=1 timeout=1`，退出码 1。
- [source-lease-counterexample-current.txt](source-lease-counterexample-current.txt)：`active=1 releases=0 timeout=0`；确认完成后只释放一次，退出码 0。
- [source-lease-before-bytecode.txt](source-lease-before-bytecode.txt)：实际旧 queue 字节码与对应 class 哈希见上述反例输出。

现在仅未 ready 的生成 future 受原始 1200 tick 请求超时约束；已 ready 且合法续租的工作继续保留租约。最后 owner 离开后才开始 200 tick 的有限复制/确认宽限。无人确认不会无限保票，订阅消失仍立即清理。编辑专项另覆盖了持续续租到 tick 1300、最终确认前保票、确认后释放，以及始终无确认时的宽限超时。

### 异常保留栈，资源清理后继续传播 fatal Error

Store 之前只把异常拼成文本；现保留异步根因及完整栈，仍以 200 tick 限频。准备后端与 DH 接口的原有 10 秒带栈限频继续保留。同步 acquire / 保存头扫描失败也清理本方资源；可降级的运行时/链接失败保留上一份完整数据，其余 fatal Error 清理后重新抛出。专项通过受控异常验证根因链、限频、私有 job / permit 清理；未向真实 Minecraft 人为注入 JVM 致命错误。

## 验证结果与原始记录

| 验证 | 实际执行内容 | 结果与证据 |
|---|---|---|
| 官方 MC + DH 3.2.0-b | 真实官方接口与 block/biome 值，DH 服务响应为 fixture；实际原版 region scanner 写读存档头 | 192 断言；[编译](source-official-32-compile.txt)、[输出](source-official-32-checks.txt) |
| 官方 MC + DH 3.4.0 | 同上，换用另一官方 DH jar | 192 断言；[编译](source-official-34-compile.txt)、[输出](source-official-34-checks.txt) |
| 新增编辑状态机 | 真实生产 Store/Queue，控制 detached future 完成顺序 | 27 断言；重复编辑、旧确认结果、最终租约、超时、日志栈及 fatal 清理均覆盖 |
| 真实原版服务端最新照明运行 | 真实 chunk/worldgen/light engine + 生产 producer/store/capture/codec；复用此前生成的存档 | [编译](source-live-light-compile.txt)、[完整服务端日志](source-live-light-server.txt)、[结果](source-live-light-result.txt) |
| 此前未探索区首次生成 | seed 848291，chunk 128,-128，初始未加载；本次收尾复用原始记录，没有重跑首次场景 | [服务端原始日志](source-live-initial-generation.txt)、[结果](source-live-initial-result.txt) |
| 此前保存区块优先 | `saved=1`，未调用 DH 查询，真实 FULL 加载后采集 | [服务端原始日志](source-live-saved-world.txt)、[结果](source-live-saved-result.txt) |
| 此前自动对象需求 | 无城市 owner，自动需求取得真实 FULL、采集、退票 | [服务端原始日志](source-live-automatic.txt)、[结果](source-live-automatic-result.txt) |

最新真实运行的关键输出：

```text
LIVE_FULL_CAPTURED spans=5373 materials=54 treeRuns=321 bytes=89570 lightCorrect=true ticking=false
LIVE_EDIT_QUEUED lightCorrect=true engineBlockLight=0 sameTickSnapshotLight=0 heldTicks=220 ownerReleased=true privateTickets=1
LIVE_REPEAT_EDIT detachedJobActive=true newMaterial=minecraft:sea_lantern current=false
LIVE_EDIT_LIGHT_PASS delayTicks=23 initial=0 snapshotInitial=0 final=14 encoded=14 current=true repeatedMaterial=minecraft:sea_lantern privateTickets=1
LIVE_RELEASED privateTickets=0 active=0 nonTicking=true
LIVE_CANCELLED privateTickets=0 active=0 physicalRequests=1
LIVE_FINAL_PHYSICAL physicalRequests=0
```

实际场景先持有 FULL 220 tick，再放灯并立即释放城市 owner；在旧 detached job 仍活跃时将光源替换为 sea lantern。新编辑后 23 tick 的结果既有最终材质，也有与真实引擎相等的方块光 14。每个未确认 tick 都断言 `active=1/privateTickets=1`，确认后退票至 0。随后取消另一个真实原版请求，物理请求由 1 收敛到 0，日志继续记录正常停服、玩家/区块保存和全部维度保存完成，runner 退出码 0。

最新运行总时长 13.651 秒，主要包含有意等待的 220 tick 持有期。`maxProducerServiceMs=2.977121`、`maxProbeTickMs=21.051179` 是测试回调的计时，并非完整游戏 MSPT 或 FPS。复制两次中一次超过合作式 deadline 后拒收，日志 `maxCopyMs=2.543548`，所以 2 ms 目标不是 JVM 单次调用的硬实时上限。不能将这些数字用于“比 DH 更快”的结论。

## 可复跑命令

运行库已在 scratch 中准备，不需重新下载。每个 `--output` 使用独立目录，避免覆盖证据来源：

```bash
python tools/ai/farmesh_v2_sources/run_sources_checks.py \
  --runtime /workspace/scratch/9486b68cb995/continent-real-runtime \
  --dh /workspace/scratch/9486b68cb995/farmesh-v2-runtime/DistantHorizons-3.2.0-b-1.20.1-fabric-forge.jar \
  --output /workspace/scratch/9486b68cb995/farmesh-v2-sources-final-32

python tools/ai/farmesh_v2_sources/run_sources_checks.py \
  --runtime /workspace/scratch/9486b68cb995/continent-real-runtime \
  --dh /workspace/scratch/9486b68cb995/farmesh-v2-runtime/DistantHorizons-3.4.0-1.20.1-fabric-forge.jar \
  --output /workspace/scratch/9486b68cb995/farmesh-v2-sources-final-34

python tools/ai/farmesh_v2_sources/run_live_worldgen.py \
  --runtime /workspace/scratch/9486b68cb995/continent-real-runtime \
  --output /workspace/scratch/9486b68cb995/farmesh-v2-live-light-final \
  --existing-world /workspace/scratch/9486b68cb995/farmesh-v2-live-worldgen-8192/server/world \
  --edit-check
```

原始日志的来源绝对路径与 SHA256 见 [source-raw-origins.txt](source-raw-origins.txt)。`ObjectEditChecks` 是明确控制 future 顺序的状态机测试；`ReadyLeaseCounterexample` 对旧/新真实 Queue class 执行同一组行为断言；`ObjectLiveWorldgenProbe` 才运行真实 DedicatedServer。三者证据用途不同。

## 尚未覆盖

- 真实服务端运行没有启动 Forge；Forge 事件、配置、VS 排除和订阅校验是明确 fixture。测试 agent 只在 server tick 末尾加回调并跳过出生点预热，Minecraft chunk/worldgen/light 类未替换。`zoneMixins=not-loaded`，因此不能由此证明战区大陆/群岛过渡或完整城市施工在整合包内已验收。
- 官方 DH 类与字节码已核对，但没有启动真实 DH 数据库/整合包客户端；材质、光照与列数据的 DH 服务响应是 fixture。不能把 API 导入通过写成实际 DH 可见覆盖通过。
- 没有完成同场景、相近画质的 DH 与新版本帧时间、卡顿、内存、可见距离对照。此前冷过渡 1.824 秒风险没有在本次消除或重新测量。
- 最新真实运行仍出现网络环境无法访问 Mojang 公钥服务的原始栈；测试服以 loopback/offline 模式运行，之后成功完成测试和停服。日志没有删去该环境事实。
- 整包 `reobfJar --offline`、sealCores、部署及用户实机画面/实飞状态，由总证据和任务卡继续明确记录；本文件不将这些未完成项记为通过。
