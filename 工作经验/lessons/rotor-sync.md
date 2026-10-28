# 旋翼别人看不转、扬尘时有时无：方块实体包只到 VS 观察者

- 状态：编译与离线复现通过；游戏待验（RS-1）
- 适用范围：`rotor/`、`client/HeliRotor*`、VS 2.3.0-beta.10、Create 0.5.1.j；双端；2026-10-28
- 检索词：旋翼 螺旋桨 不转 别人看 扬尘 sendData getPlayers 船坞区块 观察者 untrackChunk
- 来源：[RS-1 任务卡](../../docs/ai/tasks/2026-10-28-rs1.md)；`tools/ai/test_rotor_sync.py`

## 事实与根因
- 客户端转桨/扬尘/声音只看 `spinRatio()` = Create `speed`（过载为 0），只来自方块实体更新包。
- Create `sendData` → `blockChanged` → `ChunkMap.getPlayers(船坞区块)`。船坞区块离所有人千万格，名单 = VS 观察者（VS `MixinChunkMap.postGetPlayersWatchingChunk`，javap 核实）。
- VS unwatch：先 `untrackChunk`（我们的 `MixinServerPlayerShipYardUntrackGuard` 会拦），然后**无条件** `setExecutedChunkWatchTasks` 把人移出观察者。客户端留着区块，方块实体停在最后快照（停机时 0）：桨不转、客户端不出尘。
- 服务端扬尘 `sendParticles` 按地面世界坐标发 32 格内的人，与区块追踪无关 → "个别人有扬尘但桨不动"。
- 未证：现场是哪一次 unwatch 让旁观者掉出观察者（离船再回、守卫 48 m、传送等）。修法不依赖这一点。

## 修复与无效尝试
- 转速比单独走 `radaraddon:rotor` 包，按旋翼**世界坐标** 192 m 内的玩家发；变化 ≥3% 才发（≥4 tick），新进范围的人 1 s 内补发。客户端优先用它。
- 桨叶角按渲染时游戏时间积分，不靠客户端 tick 累加。
- 扬尘只在客户端按同一转速比生成，服务端不再 `sendParticles`（原先每 3 tick 上百个粒子包）。
- 不要：加大 `sendData` 频率或改 Create 包（收不到的人还是收不到）；去掉船坞守卫（会回到"船中间缺一块"）。

## 下次如何验证
- 两个客户端：A 开直升机，B 站 20 m 外（再试 B 先走远 250 m 再回来）。B 看到桨转、扬尘与 A 相同、有旋翼声。
- A 关车：B 的桨在 1 s 内停。日志无 `RotorNetwork` 异常。

## 定位入口
`rotor/RotorSpinSync`、`network/RotorSpinSyncPacket`、`client/HeliRotorClientHooks.applySpin`、`HeliRotorBlockEntity.bladeAngleRad`。其他船上方块实体动画（起落架、履带）同样只走 `sendData`，旁观者可能同病。
