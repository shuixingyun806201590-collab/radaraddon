# VS 清场重复删船 / Krunch 体素拷贝炸客户端

- 状态：runtime-pending
- owner：Grok / 本会话；构建负责人：本会话
- 基线：实现树 `D:/5-deploy` `integrate-20261014`；对照 VS 2.3.0-beta.10 `QueryableShipDataImpl.remove(J)`、`KrunchUnsafeVoxelChunk16Reference.copyVoxel16ChunkUnsafe`
- 文件范围：`mixin/vs/MixinQueryableShipDataRemoveSafe.java`、`mixins.radaraddon.json`、`RadarMixinPlugin`、`bench/BenchRunner.java`、`arena/TaovAiBridge.java`、经验/交接

## 目标与验收
- 用户想得到的行为：ACM FOX3 mix 3v3 换局后游戏不崩。
- 成功条件：日志不再有 `Removing ship id:… couldn't be found`；换局后下一局能打完，无 `0xe06d7363`。
- 必读：本卡（根因未证实，暂不写经验；证实后再建 lessons）

## 本轮实施任务
- `remove(id)` 船已不在表则返回 null，不抛。
- 清场先冻船+丢本轮空空弹，1 秒后再删船，再等 10 秒开下一局。
- `ShipTeleportDataImpl` 改走 `Double` 构造，去掉每船刷的 forceTeleport 失败。
- 不改协议、不改船坞/网络共享文件。

## 排查与进度
- 事实：02:06:44 `BLUE_WIN` 后客户端 `ShipObjectClientWorld.removeShip` IAE（3846/47/48/38）；02:06:57 `Thread-94` 在 `copyVoxel16ChunkUnsafe` 未捕获 C++ 异常。`hs_err_pid56076.log`。
- 已改：上述文件。
- Opus 复核（10-17，VS beta.10 字节码 javap）：
  - 客户端 `removeShip` 只做 `_loadedShips.remove`+发卸载事件，整段自带 try/catch 打栈 → IAE/NPE 只是噪声，不会打乱船表；客户端守卫等价保留。
  - 服务端 `deleteShip`：船在 `_loadedShips` 才进 `deletedShipObjects`，第二次删只在 `allShips.remove` 抛 → **不会重复删物理体**；`remove` 返 null 的 mixin 对 VS 调用方安全，保留。
  - 协程守卫原写法吞 `Throwable` 且每条刷 stderr：改为只接 `Exception`、10 秒限频、首条带栈；语义（run 后返回 true）不变。
  - 因此"重复删船 → Krunch 崩"**未证实**。崩溃线程 `Thread-94` 在 12 秒后、物理侧拷体素；待证假设：删船后仍有方块改动/体素更新落到已删船区块（爆炸、残骸清扫、残留弹）。下次崩溃要 `hs_err` 里 Thread-94 的 Java 帧和崩前 2 秒的 `[ArenaAI]`/purge 行。
  - 顺带：本次新增 21 处 `D:/5` 调试写盘与 `TickOccupancyProbe` 未受 `DebugProbe.ON` 控制（每局/每机写盘），已全部加门；新增 `tools/ai/test_debug_probe_gate.py`。
- 同批顺修（Opus）：`tickAcm` 恢复先短路开关（关 ACM 时不再每 20 拍跑 `acmEligible` 扫直升机机体）；`AcmPairCue` 速度换算改走 `AcmManeuverBrain.perSecond`（机动层唯一换算点）；Grok 提交带坏的 test_bench（3v3 已支持）/test_bench_acm（桩缺 `ActiveMissileSnap`/`discard`）补齐；台架守卫放行只读 `BenchAcmGate` 查询。
- 下一步：全退再进后重训 FOX3 mix，看换局是否还崩；崩了按上一条收证据。

## 交付与复核
- 检查：`reobfJar --offline` + `sealCores` 通过；三包 `41FA7B91…` 59808761；含 mixin class 与 f/r/p.dat
- 运行验收：未运行；须全退再进后重训 FOX3 mix
