# 高速放行替身空区块 → 第三方读到 BE 为 null（2026-11-25）

## 现象
- 0.1.6.8（810e3b9b0），单人，无光影，玩家在约 y=716 高速飞行。
- 服务端 tick 报 `IllegalStateException: Expected CC:Tweaked MonitorBlockEntity at (2404,71,-12331), got null`，栈顶是 `TickScheduler.tickToken`，经 `CommonHooks.onServerTickStart` 调入。
- 显示器所在区块距玩家 (9,11) 个区块，处于加载边缘。同时有 12/7/3 s 的整进程停顿。

## 根因（读码推断 + CC 字节码核对）
- `MixinServerChunkCacheRiderNoWait`：主线程 `getChunk(FULL, create=true)` 时，若 `getChunkNow` 为 null 且 `RiderChunkGate.open()` 为真，直接返回 `EmptyLevelChunk`。
- `open()` 原来不只在高速实体自身 tick 内为真：高速玩家 NEAR(12) 内、高速船 NEAR_SHIP 内的任何调用方读取都放行；`fastNow` 跨 tick 保留。
- CC 1.115.0 `TickScheduler.tickToken`（javap，jar 的 sha512 与 Modrinth 一致，前缀 cdfdfa85…）的判断顺序：
  1. `owner.isRemoved()` 为真就返回；
  2. `Level.isLoaded(pos)`（m_46749_）为假，就挂到区块列表等待；
  3. 否则 `getBlockEntity(pos) != owner` 就抛异常。
- `isLoaded` 在服务端是 `ServerChunkCache.hasChunk`，只比较票级（≤33），不要求 FULL 已完成。
- 加载边缘的区块降级后重新升级时，有窗口期：`hasChunk` 已为 true，`getChunkNow` 仍为 null。原版此时阻塞等待真实区块，我们返回了替身空区块，于是 BE 为 null。

## 修复（fix/rider-empty-chunk：ca21c0287 + 185cc094a；编译通过，运行待验）
- `open(level,cx,cz)` 只在高速实体自身 tick 内放行：`depth>0`，或 `ownDepth>0` 且在 OWN_NEAR 内。其余调用方一律走原版语义。
- 附加保护：即使放行，只要 `hasChunk(x,z)`（区块有票、正在加载途中）就交回原版。限频 warn `[RiderChunkGate] a chunk on its way`；`/radar_vsahead` 显示计数。

## 不变量 / 做法
- 对原版区块语义的任何"替身"，都只能作用在发起者自己的调用链内，不能按位置放行给任意调用方。
- "已加载"有两种口径：票级（`isLoaded`/`hasChunk`）和 FULL 已完成（`getChunkNow`）。第三方模组用前一种判断后，紧接着就读 BE。
- 残余风险：完全无票的区块，在自身 tick 内仍会返回替身。是否还有非本模组的调用方读到它，用 who-asks 计数清点，另开任务卡。

## 实机验证要求（未做）
- A：复现本次崩溃。CC 显示器接电脑持续刷新，y=700、相距约 10 个区块，高于 riderSpeed，沿视距边缘来回飞 2–5 分钟。要求修前崩、修后不崩。
- C：同场景换成 Create 运转设备和漏斗链，物品数、转速与静止对照组一致，日志里没有 BE 为 null。
- D：VSPEED-2 原有的高速骑乘场景，用 `/radar_vsahead` 记录修前修后的停顿次数与时长（预期部分停顿回来）。
- 对照组：riders 关。

## Create 结构眼部查水等待区块（2026-11-28）

spark 报告 9JaZ4c744f 的服务端线程曾有 12.272 s 在 Create 结构眼部流体查询下同步等区块。VS 会先取当前位置的流体，再对转换后的位置调用同一内层查询。应在每个实际读取坐标检查 FULL 区块是否已就绪；只检查原实体坐标会漏船外查询。对已就绪的区块继续走 Level 原始流体查询，保留水面高度和船内流体处理。

台架使用真实 Create 结构执行眼部更新，让船坞中的眼部位置跟随 201 m/s 的 VS 载机，在九个新区块记录查询前后就绪状态。加载世界水、船内水和仅 VS 转换后可见的水要分别核对，测试读到的 Forge eye fluid。[实机结果](../../docs/ai/tasks/2026-11-27-hse-integration.md)
