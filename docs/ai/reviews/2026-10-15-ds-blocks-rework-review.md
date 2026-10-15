# 积木/支付返修复审（`cr-ds-blocks@b3de001`）

- 审查：Claude Opus 5.5 / 高｜日期 2026-10-15｜结论：**修后再审**（1 条阻塞，3 条非阻塞）
- 版本归属：本分支属 PL-001 冻结项（工坊/积木/支付本版不合），本次只记审查结论，不排合并
- 复跑（本机 JDK，改测试里写死的 Windows `javac.exe` 路径后）：`test_ds_payment` PASS 18、`test_ds_blocks` PASS 170、`test_ds_blocks_p5` PASS 16；`test_ds_v2_gap_review` 未在本机跑通（同样写死 Windows JDK），未复核

## 已确认修好
| 项 | 依据 |
|---|---|
| 失败退款刷船 | 退款改为只在台账 `spawnStatus` 为 `ABSENT`（还没开台账、世界未动）或 `FAILED`（`create` 里 `deployKeepItems` 返回空——装配失败已把放下的方块清成空气；或伴生船挂接失败且父船已删）时才退；异常、`CREATING`、`BLOCKED` 都不退。读了 `DsRtbExchange.create` 与 `FullShipIO.deployKeepItemsUnguarded`，推理成立 |
| 管理员退款 | 只退给台账记录里的玩家、只退一次、控制台或玩家不在线不动 |
| 机头炮不开火 | `GUN_READY` 在余量未量到时按"可射"处理，冷却/无炮仍为否；`DsBrainRuntime` 用挂架库存补未测余量 |
| 导弹机无人控制 | 内置 fox2/aam_far/bvr/agm 模块加了 `fly_to_target` 占 `LOCOMOTION`，与武器资源分开仲裁 |

## 阻塞（必须修）
**B1 "交给续接完成绑定"是空的。** `DsPaymentService.continueBinds` 调 `DsPaymentTxn.resume(book, now, row -> false)`：判定函数恒为假，所以
- 所有 `BIND_PENDING` 永远不会自动变 `SETTLED`——哪怕台账早已 `READY`；5 分钟（`BIND_LIMIT=6000`）后一律变 `STUCK` 等管理员；
- 台账后来变 `FAILED`（证明没船）的那笔也不会自动退；
- 管理员对 `STUCK` 行执行退款时**不查台账**，船其实已生成也照退 → 管理员一操作就是一次刷船。

修法（定死）：`continueBinds` 的判定改为查 `DsRtbExchange.spawnPhase(玩家, requestId)`（玩家离线就跳过本轮）：`READY` → `SETTLED`；`FAILED`/`ABSENT` → 走与当场退款同一条路径退回（玩家在线才退，否则保持待处理）；其余保持。`DsPaymentAdmin` 退款前同样查 `spawnPhase`，`READY`/`PENDING` 拒退并提示"船已生成或仍在生成"。每条补一个测试，演示去掉检查后失败。

## 非阻塞
1. 生成成功时记录的 `shipId` 是占位的 `1`（`placed ? 1L`），不是真实船 id；台账里有真 id（`claimedShipId`），建议回填，否则账本对不上船。
2. 玩家在"已扣费、绑定中"时看到的是 `BLOCKED`（`DsPaymentService` 只把 `OK/DONE` 映成 OK），提示语却是"已生成，正在完成绑定"——建议单独回 `PENDING`，避免玩家以为没生成而重复下单。
3. `DsSurfaceDriver` 从"设定速度"改成"每 tick 施加 `mass*rate/80` 的推力"，没有按速度误差收敛，也没有上限；船会一直加速到水阻平衡。**运行待验**，建议按 `目标速度 - 当前速度` 施力。
4. 测试脚本写死 `C:\Program Files\BellSoft\LibericaJDK-17\bin`，云端审查跑不了；建议与其他测试一样从 `JAVA_HOME`/`PATH` 找 JDK。

## 复审（`cr-ds-blocks@442e9fb`，2026-10-15）——**通过**
- B1 已按定死修法改：`continueBinds` 逐行查 `spawnPhase`，玩家离线跳过；`READY` → `SETTLED`；`FAILED/ABSENT` → 与当场失败同一个 `refundEmpty`（价清零、状态 `SETTLED`，之后管理员再退只退 0，不会双退）；其余等待，超时 `STUCK`。管理员退款前查台账，`READY/PENDING` 拒退。
- 离线玩家的单在跳过分支里不会走到超时，不会被误标 `STUCK`。
- 复跑：`test_ds_payment` PASS 29、`test_ds_v2_gap_review` PASS 34（本机 JDK）。
- 新增非阻塞（写卡人责任，卡里写的是黑名单）：管理员退款只挡 `READY/PENDING`；台账读异常返回的 `UNKNOWN`、`CONFLICT` 仍可退。建议改白名单：只有 `FAILED/ABSENT` 才允许管理员退款。
- 第一轮的 4 条非阻塞（占位 `shipId=1`、绑定中显示 `BLOCKED`、水面推力无上限、测试写死 Windows JDK）仍未改，留在本分支解冻前处理。
- 本分支仍属 PL-001 冻结项，不排合并。
