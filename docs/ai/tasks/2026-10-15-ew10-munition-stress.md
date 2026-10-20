# EW-10 弹药压测入口 + 场景 1–2

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：**已合整合线** `integrate-20261014@d01be2f`（2026-10-16 Opus 复审通过 `b047755`）；未部署；第 4 段 B 随下一次部署后做；封存钥匙随 EW-14 处理
- 来源：[PL-001](../plans/PL-001-review-20261015.md) #10；正式化旧卡 [G1](archive/2026-10-14-cr-g1-munition-stress.md) 的第 0 步与场景 1–2（G1 场景 3–6 不在本卡）
- 执行：Grok 4.7 / xhigh（本机，碰存档读数）（用户 2026-10-16：无 Sonnet/Haiku，改由 Grok）；允许替代：无
- 准入：执行者能推送 GitHub、能在检出根目录用 JDK 17 跑 `python3 tools/ai/test_munition_*.py`；`compileJava --offline` / `reobfJar --offline`（含 sealCores）执行者在本机 `D:/5` 自己跑，输出贴第 6 段。做不到不许接
- 审查：Claude Opus 5.5 / 高；不是本卡规格作者，也不是执行会话；专责验收：无
- 实测：用户；Grok 4.6 整理日志与记录表（第 4 段 B）
- 基线：`integrate-20261014@b1008b4`｜分支名：`ew10-munition-stress`
- 部署：本卡不部署；审查通过合整合线，随下一次 EW-02 式部署（Grok 4.6）后再做第 4 段 B
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无弹药相关技术卡；经验读 [运行边界](../../../工作经验/lessons/runtime-boundaries.md)
- 不许碰：弹药运行时内部逻辑**只读**——`MunitionRuntime`（tick/collide/commitImpact/等待/隔离）、`AmmoChunkLeases`、`MunitionCodec`、`MunitionSavedData`（键名与读写）、`MunitionTypes` 注册表、`MunitionNetwork` 协议 `"6"`、主通道协议；任何阈值常量（`WAIT_LIMIT_TICKS`、`EVENT_WAIT_LIMIT_TICKS`、`MAX_ACTIVE`、`MAX_ADDS_PER_TICK`）。例外只有两处：`MunitionEvents.commands` 里挂新子命令、`MunitionServerTiming` 加只读 getter

## 1 目标与玩家可见结果
弹药运行时（kind 0–5）已经在整合线上，游戏证据只有 G0 的 15 发火箭。本卡做两件事：
- **代码**：管理员能一条命令打出 200/500 发弹药，一条命令看到服务端当前的在飞/等待/隔离/区块票/耗时数字，一条命令核对"保存退出再进来"前后每一发弹是否对得上。
- **实测**：用户跑场景 1（200 发、500 发）和场景 2（齐射中保存退出重进），填第 4 段 B 的记录表。

看得见：聊天栏和 `latest.log` 里有 `MUNSTAT …` 和 `MUNSAVE …` 两种固定格式的行，数字能直接抄进表。

**以后新增任何弹种（往 `MunitionTypes.CATALOG` 加定义）之前，必须先跑本卡场景 1–2，把新弹种的数字贴进那张卡。** 执行者在 `docs/ai/MODULES.md` 弹药那一行加这句。

## 2 已证事实（`integrate-20261014@b1008b4`）
- 现有命令 `/radar_munition`（权限 2）只有 `status`、`reset_metrics`、`prototype_on`、`prototype_off`（`munition/runtime/MunitionEvents.java:37-48`），**没有齐射命令**。
- 旧齐射探针被撤回：`338a202` 里 `MunitionEvents.java:51,58` 引用了 `MunitionSalvoOps`，但这个类从没入库，分支编译不过（[C2 审查](archive/2026-10-14-cr-c2-munition-leases.md)）；`9a0a41f` 把 `salvo` 撤掉（"G4 探针，不进本批"，旧参数 `kind 0..5`、`count 1..80`）。本机 `D:/5` 可能还留着未提交的 `MunitionSalvoOps`，**不许搬**，按本卡重写。
- `status` 现在输出：`MunitionRuntime.report()`（`MunitionRuntime.java:429-431`）+ `MunitionServerTiming.report()` + `WeaponFlightChunkSupport.report(sl)`（`MunitionEvents.java:41-43`）。都是累计计数和 p95/p99，**没有按 kind 的当前数量、没有 p50、没有"现在有多少在等"**。
- `MunitionMetrics`（`MunitionMetrics.java:4-8`）公开字段：`total/physics/collision` 计时、`impacts`、`invalidSteps`、`waitTimeouts`、`eventTimeouts`、各等待计数。`MunitionTiming` 是 1200 格环形缓冲，`percentile()` 只在调用时排序（`MunitionTiming.java:5-15`）。
- `MunitionServerTiming` 量的是整服 tick 事件区间，不是挂钟 TPS（`MunitionServerTiming.java:9`）；`times`、`over50`、`ticks` 都是 private，只有拼好的字符串 `report()`（`:24-26`）。
- 逻辑弹记录：`MunitionRuntime.records()` 只读视图（`MunitionRuntime.java:43`）；`MunitionRecord` 公开字段 `kind`、`virtual`、`waitingTerrain`、`pendingImpact`、`dudTicks`、`generation`、`state`（`MunitionRecord.java:12-47`）。
- 接入条件：新弹只有在本维度 `enabled()` 为真、实体 `tickCount<=1`、类在 `MunitionTypes.CATALOG` 里时才被接管（`MunitionRuntime.java:80-85`）。`enabled` 是本维度 SavedData 布尔，默认 false，只有 `prototype_on` 会打开（`MunitionSavedData.java:14,20`；`MunitionEvents.java:47`）。
- 弹种：kind 0 炸弹、1 火箭、2 中型炸弹、3 近距导弹、4 滑翔炸弹、5 组装导弹（`MunitionTypes.java:31-76`；`OrdinanceAssembly.java:12`）。实体由 `MunitionDefinition.create(level)` 生成（`MunitionDefinition.java:45-50`）。kind 5 的 profile 要从装配快照解析，缺快照会抛异常（`OrdinanceAssembly.java:44-57`）。
- 存档：SavedData 名 `radaraddon_munition_runtime_v1`，键 `enabled`/`munitions`/`unread`（`MunitionSavedData.java:11,33-37`）；读档失败或重复 id 的记录进 `unread`（隔离，`:26-28`），`unread` 是 public。单条记录 schema `VERSION=3`（`MunitionCodec.java:9`），存位置/速度/四元数/elapsed/燃料/`impactPending` 等（`:13-45`）。
- **读档会把 `generation` 加 1**（`MunitionCodec.java:82-84`），读回的记录一律 `virtual=true`；实体随区块卸载时 `onLeave` 也会 `generation++`（`MunitionRuntime.java:421-427`）。所以"前后对得上"不能比 generation 相等。
- 等待上限：`WAIT_LIMIT_TICKS=200`、`EVENT_WAIT_LIMIT_TICKS=40`（`MunitionRuntime.java:31-32`），超时走 `isolateWait`（`:288-297`）。
- 区块票：`AmmoChunkLeases.MAX_ACTIVE=512`、`MAX_ADDS_PER_TICK=8`（`AmmoChunkLeases.java:30,32`）；只读计数 `active(level)`（`:265`）、`pending(level)`（`:257`）、`rejected(level)`（`:299`），每次调用走一遍表。
- 停服清理：`MunitionEvents.stop` → `MunitionRuntime.clearAll()`（`MunitionEvents.java:30`；`MunitionRuntime.java:38-42`）；维度卸载 `MunitionRuntime.clear`（`MunitionEvents.java:24-29`）。
- 1.20.1 没有 `/tick freeze`，不能把世界停住再比。

## 3 设计（定死）
新包 `com.yourname.radaraddon.munition.stress`，全部顶层类。纯 Java 类不 import 任何 `net.minecraft`/`net.minecraftforge`，供测试直接编译。

**A. 齐射 `/radar_munition salvo`**
- 语法：`/radar_munition salvo <kind> <count> [spread] [speed] [seed]`，以及 `/radar_munition salvo mix <count> [spread] [speed] [seed]`。`kind` 取 0–4；`mix` 按 0,1,2,3,4 轮流。`count` 1–500，`spread` 0–64 格（默认 4），`speed` 0–400 m/s（默认 60），`seed` 默认 1001。权限沿用 `/radar_munition` 的 2。
- 拒绝（`sendFailure`，不排队）：执行者不是玩家；kind 5（提示"组装导弹需要装配快照，本入口不支持"）；本维度 `enabled()` 为假（提示先 `/radar_munition prototype_on`，**不自动打开**，那会写存档）；本维度已有未发完的齐射。
- 纯类 `MunitionSalvoPlan`：`static List<MunitionSalvoShot> plan(double ox,double oy,double oz,double lx,double ly,double lz,int[] kinds,int count,double spread,double speed,long seed)`。`MunitionSalvoShot` 是顶层 record `(int kind,double x,double y,double z,double vx,double vy,double vz)`，速度单位 m/s。规则：起点 = 眼睛 + 视线×6；在垂直视线的平面内用 `new java.util.Random(seed)` 均匀撒在半径 `spread` 的圆内；速度 = 视线单位向量×`speed`。参数越界抛 `IllegalArgumentException`。
- MC 类 `MunitionSalvoQueue`：每维度一个队列，在 `TickEvent.LevelTickEvent` END 每 tick 最多生成 **25** 发：`def.create(level)` → 按速度设朝向 → `setDeltaMovement(v/20)` → 是 `Projectile` 就 `setOwner(player)` → `level.addFreshEntity`。生成失败 `LOGGER.warn` 带堆栈，`failed++`，继续下一发。`LevelEvent.Unload` 清该维度队列，`ServerStoppedEvent` 清全部。
- 成功提示 + `LOGGER.info`：`MUNSALVO kind=<k|mix> count= spread= speed= seed= origin=x,y,z look=x,y,z perTick=25`。

**B. 状态 `MUNSTAT` 行**
- `status` 原有中文那行**一字不改**，后面换行追加一行 `MUNSTAT …`，同时 `LOGGER.info` 同一行。只在执行命令时计算一次，不进 tick。
- 纯类：顶层 record `MunitionStatRow(int kind,boolean virtual,boolean waitingTerrain,boolean pendingImpact,boolean dud)`；`MunitionStatLine.count(Iterable<MunitionStatRow>)` 返回计数，状态**互斥**按顺序判：`dud`（`dudTicks>0`）→ `waitEvent`（`pendingImpact`）→ `waitTerrain`（`waitingTerrain`）→ 其余 `flying`。`virtual` 单独计。`MunitionStatLine.line(...)` 按下面固定顺序拼：
  ```
  MUNSTAT t=<gameTime> dim=<维度id> total= k0= k1= k2= k3= k4= k5= flying= waitTerrain= waitEvent= dud= virtual= quarantine= tickets= ticketsPending= ticketsRejected= rtP50= rtP95= srvP50= srvP95= srvOver50= impacts= waitTimeouts= eventTimeouts= invalid= salvoQueued= salvoFailed=
  ```
- 数据来源：行 ← `MunitionRuntime.get(level).records()`；`quarantine` ← `MunitionSavedData.get(level).unread.size()`；`tickets*` ← `AmmoChunkLeases.active/pending/rejected`；`rtP50/rtP95` ← `metrics.total.percentile(.5/.95)`；`srv*` ← 给 `MunitionServerTiming` 新加的只读 `percentile(double)`、`over50()`、`ticks()`；`impacts` 等 ← `metrics` 公开字段；`salvo*` ← `MunitionSalvoQueue`。毫秒保留 3 位小数，`Locale.ROOT`。

**C. 存档核对 `/radar_munition savecheck`**
- `savecheck`：置位"已布防"（静态布尔，服务端线程），提示"现在保存并退出，再进同一个存档"。`savecheck result`：打印最近一次 `MUNSAVE` 行（没有就说没有）。
- 纯类：顶层 record `MunitionSaveRow(String dim,UUID id,int kind,long generation,double px,double py,double pz,double vx,double vy,double vz,double elapsed,double fuel,int dudTicks,boolean pendingImpact)`；`MunitionSaveCheck.toCsv/fromCsv`（double 用 `Double.toString`，往返必须逐位相等）；`MunitionSaveCheck.compare(before,after)` 返回顶层 record `MunitionSaveResult(int before,int after,int matched,int missing,int extra,int changed,int generationNotNewer,int duplicate)`，`line(int quarantine)` 输出：
  ```
  MUNSAVE before= after= matched= missing= extra= changed= genNotNewer= duplicate= quarantine=
  ```
  按 `(dim,id)` 配对。`changed`：kind、px..vz、elapsed、fuel、dudTicks、pendingImpact 任一不**逐位相等**。`genNotNewer`：after.generation ≤ before.generation（读档应 +1，只要求变大，不要求正好 +1）。`duplicate`：同一侧出现重复 `(dim,id)`。
- MC 类 `MunitionSaveCheckEvents`（`@EventBusSubscriber` FORGE）：
  - `ServerStoppingEvent`：已布防才做。对 `server.getAllLevels()` 里每个 `isLiveMinecraftLevel` 的维度，从 `MunitionSavedData.get(level).records` 取未终止的记录（和 `save()` 同一过滤），写 `<游戏目录>/logs/radar_munition/savecheck-<存档文件夹名>-before.csv`，然后撤防。停服路径不在 tick 里，允许同步写。
  - `ServerStartedEvent`：存在对应 `-before.csv` 才做。对所有维度读 `MunitionSavedData.get(level).records`，`quarantine` = 各维度 `unread.size()` 之和；比较；写 `-after.csv`、`-result.txt`；`LOGGER.info` MUNSAVE 行；把 before 文件改名加时间戳，免得下次重用。
  - `ServerStoppedEvent`：撤防、清空最近结果。
- 只读：只读 SavedData 里的记录，不改任何字段，不 `setDirty`。

**D. 其他**
- 存档 / 网络 / 注册 ID：都不改。不新增 SavedData 键。
- 明确不做：G1 场景 3–6（切维度/切存档、双人、专用服、Spark）；kind 5 齐射；改阈值；改 `status` 原有中文行；性能优化。

## 4 验收（不许删改；要改先在卡上申请）
**A. 代码（审查者逐条核）**
1. 新增 `tools/ai/test_munition_stress.py`，用 javac 编译**真实的** `MunitionSalvoShot`、`MunitionSalvoPlan`、`MunitionStatRow`、`MunitionStatLine`、`MunitionSaveRow`、`MunitionSaveResult`、`MunitionSaveCheck`（不许为它们写替身）：
   - 齐射：同 seed 两次结果逐项相等；换 seed 不同；`count=500` 得 500 发；每发偏离视线轴 ≤ spread；`|v| = speed`（误差 1e-9）；`mix` 的 kind 序列是 0,1,2,3,4,0…；`count` 0/501、`spread` 65、`speed` 401 抛 `IllegalArgumentException`。
   - 状态：一条既 dud 又 pendingImpact 的记录只算 dud；k0..k5 之和 = total；flying+waitTerrain+waitEvent+dud = total；固定输入下 `line()` 与期望字符串逐字相等。
   - 存档核对：两边相同 → matched=n、其余 0；少一条 → missing=1；多一条 → extra=1；**条数相同但 id 不同 → missing=1、extra=1**；px 差 1e-9 → changed=1；after.generation 等于 before → genNotNewer=1；after 重复 id → duplicate=1；CSV 往返后 double 逐位相等。
   - **回归演示**：把 `compare` 改成只比条数，"条数相同但 id 不同"那条失败；把状态判定改成不互斥，"只算 dud"那条失败。两次失败输出贴第 6 段。
2. 现有 `tools/ai/test_munition_*.py` 全部通过，逐个写通过数；不放宽、不删已有断言。
3. `git diff b1008b4 --stat` 里 `MunitionRuntime.java`、`AmmoChunkLeases.java`、`MunitionCodec.java`、`MunitionSavedData.java`、`MunitionTypes.java`、`MunitionNetwork.java` 为空；`MunitionEvents.java` 只动 `commands`；`MunitionServerTiming.java` 只加 getter。
4. 没有新代码在 tick 里遍历全部记录或做文件 IO（审查者读 diff 确认；队列每 tick ≤25 发）；新静态状态（齐射队列、布防标志、最近结果）在维度卸载/停服时清掉。
5. Grok 4.6 本机 `compileJava --offline` 与 `reobfJar --offline`（sealCores 成功）输出末几行。

**B. 实测（合并部署后；用户跑，Grok 4.6 整理）**
准备：新建单人世界（普通地形，种子写进表），开作弊；`/radar_munition prototype_on`；每个场景前 `/radar_munition reset_metrics`。站在离地 100 格的柱子上。每个场景记三次 `MUNSTAT`：开火前、最后一发生成后 3 秒（峰值）、`total` 回到 0 时（120 秒还没回 0 就记那一刻，并记"滞留"）。场景结束跑 `python tools/ai/workspace.py log <latest.log> --match radaraddon`，记新的错误组数。
- 场景 1（吞吐）：
  - 1a：kind 0、1、2、3、4 各一次 `salvo <k> 200 8 60 1001`，平视。
  - 1b：`salvo mix 500 8 60 1001`，平视，陆地。
  - 1c：同 1b，站在深海上空。
  - 1d：`salvo mix 500 8 200 1001`，仰 30°（打远、跨区块、大部分转虚拟）。
  - 判定（只判正确性，性能先只记不设线）：不崩；`quarantine=0`；`salvoFailed=0`；120 秒内 `total` 回 0；radaraddon 新错误组 0。
- 场景 2（存档退出重进）：
  - 2a：`savecheck` → `salvo mix 500 8 120 1001`（仰 30°）→ 等 `salvoQueued=0` → Esc 保存并退出 → 重进同一存档 → `savecheck result`。
  - 2b：同 2a，但 `speed=200`，退出前 `MUNSTAT` 的 `virtual>0`。
  - 判定：`MUNSAVE` 行 `missing=0 extra=0 changed=0 genNotNewer=0 duplicate=0 quarantine=0`，`before` 等于退出前最后一次 `MUNSTAT` 的 `total`（允许最后一次 MUNSTAT 之后又有弹落地：差额写明）；重进后 `impacts` 最终值 ≤ `after`（没有重复爆炸）；120 秒内 `total` 回 0。
- 记录表（Grok 4.6 填进第 6 段，一个场景一行）：
  | 场景 | jar 提交 | 世界种子 | 前 MUNSTAT | 峰值 MUNSTAT | 末 MUNSTAT | 回 0 用时 s | MUNSAVE（场景 2） | 新错误组 | 判定 | 原始日志路径 |
  |---|---|---|---|---|---|---|---|---|---|---|

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：`ew10-munition-stress@808c3cb56b5886d744259bef860e5a5c9a94db68`（从开工时 `origin/integrate-20261014@b581de5` 拉出；卡面基线文字仍是 `b1008b4`）
- [x] 编译通过（本机 Grok 4.7；`compileJava --offline` 与 `reobfJar` 过。`sealCores` 自检失败，不当作封存成功，见第 6 段）
- [x] 验收 1：`python tools/ai/test_munition_stress.py` → `PASS 1572` / `ALL PASS`，退出 0。两条回归演示失败输出见第 6 段
- [x] 验收 2：下列脚本退出码都是 0。`test_munition_sync_policy.py` 无自有条数，内部断言含 `PASS interest and generation/tick ordering`
- [x] 无吞异常：生成失败 `LOGGER.warn` 带堆栈后 `failed++` 并继续下一发；存档核对 IO 失败打 error 后抛 `IllegalStateException`。齐射队列与失败计数在维度卸载和 `ServerStoppedEvent` 清空；布防标志与最近 `MUNSAVE` 在 `ServerStoppedEvent` 清空
- [x] 协议 / 存档键 / 注册 ID：未改。弹药通道仍 `"6"`。不新增 SavedData 键。`reset_metrics` 只多清本维度齐射失败计数，原文「诊断窗口已清空；弹药状态保持连续。」未改
- [x] `git merge-tree --write-tree origin/integrate-20261014 HEAD`：树 `fe54f71d44c0c9cca197c0dcfbcfbb14ef182221`，退出 0，无冲突名。对方当时是 `b581de5`
- [x] 验收 3 的 `git diff --stat` 见第 6 段
- [x] `docs/ai/MODULES.md` 弹药行已加「以后新增任何弹种（往 `MunitionTypes.CATALOG` 加定义）之前，必须先跑 EW-10 场景 1–2，把新弹种的数字贴进那张卡。」

## 6 结果（执行者填）

代码在 `D:/5-ew10`，未改脏工作区 `D:/5`。部署：否。第 4 段 B 全部 **运行待验**（本卡不部署，等审查合入后再由 Grok 4.6 整理）。

**编译。** `compileJava --offline`：`BUILD SUCCESSFUL in 1m 1s`，`77 个警告`，0 错误（警告是原有 Mixin SRG，不是本卡）。`reobfJar` 完成，随后 `sealCores` 失败：

```
seal [D:\5-ew10\build\libs\early-warning-1.0.0.jar]
Caused by: javax.crypto.AEADBadTagException: Tag mismatch!
> Task :sealCores FAILED
BUILD FAILED in 1m 34s
```

外置密钥文件 `C:/Users/3k9s/.gradle/ew-seal-key.bin`，SHA-256 前 8 位 `c1cd4be4`，32 字节。`SealJar` 用该文件加密，`SealLoad` 用整合线里已烘焙的另一把密钥解密，自检对不上。未改 `SealLoad`，未把密钥字节写进卡、提交或日志。封存工具只在构建时临时放进工作树，提交前已删。该 jar 不能部署，也没有部署。

**验收 1。** 真实类编译，没有替身。`PASS 1572`。

回归演示（改临时副本，生产源未留下这两处坏逻辑）：

只比条数的 `compare`，退出 1：

```
Exception in thread "main" java.lang.AssertionError: same count different id
	at Ew10Harness.check(Ew10Harness.java:6)
	at Ew10Harness.main(Ew10Harness.java:88)
```

状态不互斥，退出 1：

```
Exception in thread "main" java.lang.AssertionError: dud exclusive
	at Ew10Harness.check(Ew10Harness.java:6)
	at Ew10Harness.main(Ew10Harness.java:66)
```

**验收 2。** 退出码 0：`client_fx` 141；`farflight_runtime` 17；`final_runtime` 47；`g2_boundary` 18；`g2_core` 9186；`g3_lifecycle` 35；`g4_core` 9408；`g4_runtime` 19；`kernel` 73841；`registry` 65；`runtime` 70；`spatial_index` 170038；`terrain` 173；`sync_policy` 退出 0（见第 5 段）。没有放宽或删除已有断言。

**验收 3。** 相对开工提交 `b581de5`，`MunitionRuntime` / `AmmoChunkLeases` / `MunitionCodec` / `MunitionSavedData` / `MunitionTypes` / `MunitionNetwork` 的 diff 为空。`MunitionEvents.java` 只动 `commands`（status 在原中文行后加换行和 `MUNSTAT`；`reset_metrics` 原文保留并清失败计数；挂上 `salvo` / `savecheck`）。`MunitionServerTiming.java` 只加 `percentile` / `over50` / `ticks`。

相对卡面基线 `b1008b4`，上述文件多出整合线已有的一行，不是本卡改的：`MunitionNetwork.java` 增加 `protocol()`，返回原常量 `"6"`。

**停服顺序（第 7 段）。** Forge 47.2.0 映射源码 `MinecraftServer.runServer`：主 tick 循环结束后才 `handleServerStopping`（约 671 行），`saveAllChunks` 在随后的 `stopServer`（约 584 行）。顺序与卡一致，没有放宽比较。中间还有一段清区块票的 `chunkSource.tick`，不是主循环。`onLeave` 仍可能在写盘前把 `generation` 加一；比较本来就不要求代次相等，只要求变大，位置和速度不在 `onLeave` 里改。

**第 4 段 B。** 未进游戏。场景 1a–1d、2a–2b 和记录表都是运行待验。不用重启，不用入库；合入并按 EW-02 部署之后才测。

**2026-10-16 复审必改（Grok 4.7）**：`ew10-munition-stress@b047755d` 已推。必改① `MunitionSaveCheckEvents` started/stopping 捕获全部异常、带堆栈 error、`lastLine=MUNSAVE error=…`、坏 CSV 改名 `-bad-<stamp>`，不往上抛。必改② `worldFolder` 用 `root.toAbsolutePath().normalize().getFileName()`。必改③ `test_munition_stress.py` 按 `--jdk` / `JAVA_HOME` / `which javac`。`PASS 1572` ALL PASS。`compileJava --offline` BUILD SUCCESSFUL 49s。协议仍 `"6"`。sealCores 仍环境钥匙不符（见审查第 2 点），本分支未碰封存。第 4 段 B **运行待验**。不部署。

## 7 风险与未知
- `ServerStoppingEvent` 一定在世界停止 tick 之后、存档写盘之前触发——这是按 Forge 1.20.1 行为推断，仓库里没有 Forge 源码可核。执行者要在 Forge 47 源码或实际日志里确认顺序；如果顺序不对，`before` 不等于存盘内容，停下写第 6 段，不要放宽比较。
- 停服时实体卸载会触发 `onLeave`，改 `entityData`/`generation`/`virtual`，但不改位置速度；所以比较不含这三项（generation 只要求变大）。
- kind 3 近距导弹没有目标时怎么飞（直飞、自毁还是哑弹）没核，按实际记录。
- `prototype_on` 默认关、按维度存。三包的存档里是否打开过不知道，所以"kind 2–5 已经在三包里跑"不一定成立——本卡在新世界里测，不回答这个问题。
- 25 发/tick 是拍的数，目的是 500 发在 1 秒内打完又不把单个 tick 撑爆；审卡可改。
- `MunitionServerTiming` 只量 tick 事件区间；挂钟 MSPT 以 F3 / `/forge tps` 截图为辅，不当判定。
**已定（用户 2026-10-15 同意写卡人建议）**：
- 本卡的齐射命令同时满足 G4 第 5、6 项（见 [EW-07](2026-10-15-ew07-g4-rework.md)）：运行时开关关着时只拒绝、不替用户打开；不吞异常（失败打带堆栈的日志）。这两点在第 4 段对应的用例就是 G4 这两项的证明。
- 齐射不支持 kind 5（缺装配快照），命令遇到 kind 5 直接拒绝并说明原因。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

**审卡 2026-10-15 Fable 5.1：通过，可开工**（[记录](../reviews/2026-10-15-cards-ew08-ew10-ew11-fable.md)）。命令现状、接管条件、`MunitionSavedData.records` 是运行时活表（停服时读到的就是内存态，与存盘只差"未终止"过滤）、`generation+1`、租约常数全部核实。齐射不自动开开关、失败带堆栈，正好补 EW-07 D5/D6。第 7 段 `ServerStoppingEvent` 顺序由执行者核实的写法正确。

**代码审查 2026-10-16 Claude Opus 5.5 / 高：修后合。** 对象 `ew10-munition-stress@808c3cb`，基线 `b581de5`（卡写 `b1008b4`，执行者已申报；前者为后者后代）——**接受**。
1. **验收**：A1 完成（审查环境 `PASS 1572 / ALL PASS`；`--demo count`、`--demo exclusive` 失败行与第 6 段一致；编译真实类）；A2 完成（14 个现有脚本分支与 `b581de5` 计数完全相同：client_fx 141、farflight 17、final 47、g2_boundary 18、g2_core 9186、g3 35、g4_core 9408、g4_runtime 19、kernel 73841、registry 65、runtime 70、spatial 170038、sync_policy OK、terrain 173）；A3 相对 `b581de5` 六个禁碰文件 diff 为空（相对 `b1008b4` 的 `MunitionNetwork` 1 行来自 EW-01，非本卡）；`MunitionEvents` 只动 commands，`reset_metrics` 多清齐射失败计数——轻微越界，已申报，接受；A4 完成（每 tick ≤25 发、空队列直接返回、静态状态停服清）；A5 未达成——**环境原因**；B 运行待验。
2. **sealCores 失败根因（我亲自核对）**：整合线 `seal/SealLoad.java` 写死的旧钥匙 SHA-256 前 8 位 `555c3802`；执行者本机封存工具已是 EW-14 的新钥匙（`c1cd4be4`），EW-14 未合整合线，GCM 校验 `AEADBadTagException: Tag mismatch` 必然失败。本分支未碰 `build.gradle`、`seal/`、三个 `*Work` 类，新类都在 `munition/stress` 且无内部/匿名类；N0 卡第 6 段在另一分支报了同样失败。**不是本分支问题**；但整合线部署前必须先定钥匙：EW-14 合入，或用旧工具封存——交 EW-14 审查与 Grok 4.6 部署卡。
3. **问题**
   - **中（必改①）存档核对文件坏了会每次开档崩溃**：`MunitionSaveCheckEvents.started :90-119` 只 `catch (IOException)`，`MunitionSaveCheck.fromCsv`（`:102`）对截断/改表头的 CSV 抛 `IllegalArgumentException`/`NumberFormatException`，从 `ServerStartedEvent` 冒出；改名在比较之后，坏文件留着，同一存档每次打开都崩。停服写文件失败（`:82-84` 抛 `IllegalStateException`）也会出崩溃报告。改：捕获全部异常、带堆栈打 error、`lastLine` 写一行 MUNSAVE 错误说明、坏文件改名 `-bad-<时间戳>`（不是吞异常）。
   - **中（必改②）存档文件夹名恒为 "world"**：`:270-275` 对 `getWorldPath(LevelResource.ROOT)`（1.20.1 返回 `…/saves/<名字>/.`）取文件名得 "."，被映射成 "world"；A 存档布防后开 B 存档会拿 A 的 before.csv 比较并消耗掉。改 `root.toAbsolutePath().normalize().getFileName()`；实测验收里写明两存档切换的检查。（返回值形式据 MC 源码记忆，执行者实测确认。）
   - **中（必改③）测试只能在执行者机器上跑**：`tools/ai/test_munition_stress.py:24-25` 写死 `C:/Program Files/BellSoft/...`，违反本卡准入"检出根目录 JDK 17 可跑"。照 `test_munition_kernel.py:203-210` 按 `--jdk`、`JAVA_HOME`、`which javac` 查找。
   - 低：`MunitionStatLine :75-83` 未知 kind（≥6）只加 total 不加任何 k，和不再相等且无提示——加 `kOther` 或遇到即报；`salvoFailed` 被下一次齐射与 `reset_metrics` 清零的语义写进卡。
   - 已核无问题：齐射朝向符号与 `MunitionRuntime.adopt` 一致；`setOwner` 在 `addFreshEntity` 前；无新 SavedData 键与 `setDirty`；协议仍 `"6"`；status 原有中文行未改。
4. **结论：修后合**。执行者 Grok 4.7 修必改①–③，复审一次后合整合线；整合线部署的封存钥匙问题随 EW-14 处理。

**复审 2026-10-16 Claude Opus 5.5（`808c3cb..b047755`）：通过，已合 `integrate-20261014@d01be2f`。** 必改①：存档核对两处 `catch (Exception)` 带堆栈 `LOGGER.error`、`lastLine` 写 `MUNSAVE error=…`，比较失败把坏文件改名 `-bad-<时间戳>`，不再从 `ServerStartedEvent` 冒出。必改②：存档名取 `toAbsolutePath().normalize().getFileName()`（两存档切换的实测随 B 段）。必改③：`--jdk` → `JAVA_HOME` → `which javac`；审查环境（Linux）直接跑 `test_munition_stress.py` → `PASS 1572 / ALL PASS`。合并后整合线上 stress、runtime 70、registry 65、weapon_destruction 3186 照过。协议仍 `"6"`；OP-01 的 6→7 后合时由 OP-01 负责合后回归。
