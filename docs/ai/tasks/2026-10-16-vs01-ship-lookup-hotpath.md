# VS-01 查船热路径：世界坐标不再反射问 VS

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：**已合整合线** `integrate-20261014@10c9457`（2026-10-16 Opus 复审通过 `beefdad`）；未部署；游戏内 2–5 运行待验（验收 4 前先 `vslookup reset`）
- 来源：用户 2026-10-16（借鉴外部模组 Bons and Furious 的 VS 查询优化思路；该模组 GPL-3.0，**只借思路、不抄代码**，见第 3 段"明确不做"）
- 执行：Grok 4.7 / xhigh（本机）；允许替代：无
- 准入：本机 `D:/5` 能 `compileJava --offline`、`reobfJar --offline`（含 sealCores）、能进游戏（单人 + 专用服各一次）、能推送 GitHub；能用 `javap` 读本机 VS `2.3.0-beta.10` jar；做不到不许接
- 审查：Claude Opus 5.5 / **最高**（全模组查船唯一入口，380 处调用）；不是执行会话（写卡人可以审代码）；专责验收：无
- 基线：`integrate-20261014@cd17eec`｜分支名：`vs01-ship-lookup`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 按 EW-02 流程部署
- 相关技术卡：[TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)（船坞坐标 ~2.8e7；本卡不改爆心换算，只改"这个坐标属于哪艘船"的查询速度）
- 不许碰：`VsPhysics` 的施力/冻船/唤醒；`BlastWorldPoint` 的换算逻辑；任何 Registry ID、NBT、SavedData、网络协议；`.cursor/rules/vs-physics.mdc` 规定的专用服禁区（不许在专用服反射 `ClientLevel` 重载）

## 1 目标与玩家可见结果
世界坐标（地面、海面、岸上）的"这里有没有船"查询，不再每次反射调用 VS，只用整数运算判断"不在船坞带里 → 没有船"。结果和现在**一模一样**，只是更快。玩家看到的是：岸基雷达多、爆炸逐格拆块、多架 AI 飞机时 MSPT 更低；功能上什么都不变。

## 2 已证事实（文件:行号，基线 `cd17eec`）
- 全模组查船几乎都走一个入口：`grep` 出 `VS2ReflectionHelper.getShipManagingPos` / `getLoadedShipManagingPos` 共 402 行、`VsPhysics.shipAt` 77 行（都含定义与注释行，实际调用点约 380 / 60）；直接调 `VSGameUtilsKt.getShip*ManagingPos` 的只有 `VS2ReflectionHelper` 自己 1 处。
- `VsPhysics.shipAt`（`vs2/VsPhysics.java:21-24`）先调 `getLoadedShipManagingPos`，为空再调 `getShipManagingPos`。
- `getLoadedShipManagingPos`（`vs2/VS2ReflectionHelper.java:1360-1373`）**没有缓存**：每次先反射 `getShipObjectManagingPos(ServerLevel,Vec3i)`，再反射 `getShipObjectManagingPos(Level,Vec3i)`，都为空再落到 `getShipManagingPos`。所以世界坐标每查一次 `shipAt`，至少 2 次 `Method.invoke`，再加一次缓存查找。
- `getShipManagingPos`（`:1256-1264`）有本 tick 位置缓存 `POS_CACHE`（`:606-612`），用 `HashMap<Long,Object>`，每次查找和写入都把 `long` 装箱成 `Long`；没命中就走 `lookupShipManagingPosUncached`（`:1290-1351`），按顺序最多反射 4 个 VS 方法。
- `lookupShipManagingPosUncached` 末尾（`:1324-1328`）：世界坐标（`|x|,|z| ≤ 100000`）且 VS API 已回答（`apiAnswered`），就直接返回 null，不再拿舰体世界盒猜。也就是说，**只要 VS API 可用，世界坐标的结果永远是 null**。只有 VS API 一个都没解析到（专用服 DistCleaner 退化）时，才会用船坞区块索引和舰体世界盒兜底（`:1330-1350`）。
- 船坞带判断已经有反射入口：`isOfficialShipyardChunk`（`:835-857`）调 `VS2ChunkAllocator.isChunkInShipyardCompanion(int,int)`（`:230-234` 解析）。
- 外部参考（不抄代码，只借思路）：Bons and Furious 1.0.42 对 VS **2.4.11** 的 `valkyrien_ship_lookups` 先用整数运算判断"区块在不在船坞声明范围"，不在就跳过 VS 查询。它的常数是按 2.4.11 定的，**不能直接当成 2.3.0-beta.10 的事实**；第 3 段 A 要求执行者从本机 VS jar 里核出 2.3 的常数，并在运行时自检。

## 3 设计（定死）

### A 船坞带纯函数（新顶层类 `com.yourname.radaraddon.vs2.ShipyardBand`）
- 不依赖任何 MC/VS 类，只有 `int`/`long`/`boolean`，方便 `javac` 直接测试：
  - `static boolean configure(int minClaimX, int maxClaimXExcl, int minClaimZ, int maxClaimZExcl, int claimShift)`：装入常数，返回是否合法（min < max、shift 在 0..16）。
  - `static boolean maybeShipyardChunk(int chunkX, int chunkZ)`：未装入或已停用时**一律返回 true**（保守，等于不预判）；否则按 `floorDiv(chunk, 1<<claimShift)` 比范围。
  - `static boolean maybeShipyardBlock(int x, int z)`：`maybeShipyardChunk(x >> 4, z >> 4)`。
  - `static void disable(String reason)` / `static boolean enabled()` / `static String status()`。
- 常数来源：执行者用 `javap -c -p` 读本机 `valkyrienskies-120-2.3.0-beta.10.jar` 里 `VS2ChunkAllocator`（以及它调用的 core 类）的 `isChunkInShipyardCompanion` 字节码，把范围常数和 claim 尺寸**原样**写进第 6 段（贴 `javap` 原文片段），代码里写成常量并注明出处。核不出来就停下写第 7 段，**不许照抄 2.4.11 的数**。

### B 启动自检（同一类，或 `VS2ReflectionHelper` 内的私有方法）
- VS 反射初始化成功、`m_isChunkInShipyardCompanion` 存在时，在首次查询前跑一次自检：对一组固定样本（每条边界 ±1 区块、四个角、原点附近、典型船坞坐标 ~(2.8e7/16) 附近、`±100000/16` 附近，共不少于 64 点），比较 `ShipyardBand.maybeShipyardChunk` 与 VS 的 `isChunkInShipyardCompanion`。
- 判据：只要有一点 **VS 说在船坞带、纯函数说不在**，就 `disable(...)`，打一条 WARN（写明第一处不一致的坐标），之后全程回到旧路径。反过来（纯函数说可能在、VS 说不在）允许，只是少省一点。
- **持续检查（真船是最终判据）**：`ensureIndex` 每 tick 往 `chunkToShip` 放区块时（`VS2ReflectionHelper.java:738`、`:758`），对每个放入的区块断言 `ShipyardBand.maybeShipyardChunk(cx, cz)` 为 true；任一为 false 就 `disable("loaded ship outside band at cx,cz")` 并打一条 WARN（只打一次）。成本是每 tick 几十次整数比较。固定样本只能证明在样本点上包住 VS 的带，这条防的是常数核错到和 VS 的带不相交。
- 没有 companion 方法时，不装入常数（`maybeShipyard*` 永远 true），等于本卡不生效。

### C 两个查询入口加预判（`VS2ReflectionHelper`）
- `getShipManagingPos` 与 `getLoadedShipManagingPos` 开头，在现有的 `isVS2Present / isLiveMinecraftLevel / pos==null` 判断之后加：
  ```java
  if (vsApiResolved() && !ShipyardBand.maybeShipyardBlock(pos.getX(), pos.getZ())) { LookupStats.prechecked(); return null; }
  ```
  `vsApiResolved()` 读一个 `volatile boolean` 字段，**在 `lookupShipManagingPosUncached` 或 `getLoadedShipManagingPos` 里任一次 VS 查船反射 `invoke` 成功返回（不抛，结果可以是 null）之后才置 true**，之后不再置回。方法解析到了但每次调用都抛（签名不符的退化）时，旧路径会走世界盒兜底，此时字段一直是 false，**不预判**，与旧行为等价。四个方法都没解析到（专用服退化）同理不预判，旧的兜底路径原样保留。
- 依据：第 2 段已证，VS API 可用时世界坐标的旧结果一定是 null（`:1324-1328`），船坞带外的坐标也不在任何船坞区块里，所以预判和旧结果等价。审查按这一条核等价性。
- 预判不写 `POS_CACHE`（省掉一次写入）。

### D 去掉装箱（`VS2ReflectionHelper`）
- `PosCache.map` 改成 `it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<Object>`（MC 自带 fastutil），`get/put` 用 `long` 键；`POS_MISS` 语义不变；每 tick 清空用 `clear()`，不新建对象。
- 不改 `Method.invoke`（换 `MethodHandle` 涉及专用服签名解析，留第 7 段，等 E 的数据说明值不值）。

### E 计数与诊断（新顶层类 `com.yourname.radaraddon.vs2.LookupStats` + 诊断子命令）
- `LookupStats`：`LongAdder` 计数——`prechecked`（预判直接返回）、`cacheHit`、`reflectCalls`（每一次 `Method.invoke` 查船都 +1）、`loadedCalls`。`static String report()`、`static void reset()`；只在服务端线程用，不进存档，停服时 `reset()`。
- 在 `RadarDiagCommands` 的 `radar_diag` 字面量下加 `vslookup`（显示 `report()` 和 `ShipyardBand.status()`）与 `vslookup reset`。注意 [W4](2026-10-15-pl004-w4-ai-rwr-sense.md) 和 K2 也在同一字面量下追加 `.then(...)`，合并时保留各方。
- 再加 `vslookup selftest <n>`（OP 权限）：在执行者所在维度、玩家周围 ±512 格与船坞带边界附近随机取 `n` 个 `BlockPos`，对每点分别算"新入口结果"和"跳过预判、强制走旧路径的结果"（加一个仅此命令用的私有参数，不改公开签名），输出不一致数量和第一处坐标。"强制旧路径"只绕过预判，**仍可读 `POS_CACHE`**（预判不写缓存，缓存里只有反射结果），执行者在第 6 段写明这一点。

### 明确不做
- **不抄 Bons and Furious 的任何代码**（GPL-3.0，我们是 MIT 且发行包要 sealCores）。提交说明和注释里不许出现它的类名或代码片段；可以写"思路参考公开的 VS 查询优化讨论"。
- 不碰 VS 内部混淆类（`core.impl.shadow.*` 之类），只用现有反射入口和 `VS2ChunkAllocator`。
- 不做船坞包围盒按版本缓存、`ExistingBlockEntities` 扫描缓存、`MethodHandle` 改造：等本卡 E 的计数和 spark 数据出来，另开卡。
- 不改任何调用方（380 处一处都不动），只改入口内部。

## 4 验收（不许删改；要改先在卡上申请）
1. **纯函数测试**（**演示**）：新增 `tools/ai/test_vs_shipyard_band.py`，`javac --release 17` 编译真实 `ShipyardBand`：
   - 未 `configure` 时任何坐标都返回 true；`disable` 后同样返回 true；
   - 按第 6 段核出的 2.3 常数装入后，每条边界两侧 ±1 区块、四个角、负数坐标的 `floorDiv` 结果逐点断言；世界常用范围（|x|,|z| ≤ 100000 格）全部返回 false；
   - 非法参数 `configure` 返回 false 且不生效。
   - 演示：把边界比较从 `<` 改成 `<=`（或类似的一处）后测试失败，贴输出。
2. **自检真实运行**：单人进世界，日志里有一行自检结果（通过时写样本数；失败时写第一处不一致坐标并停用）。贴日志原文。
3. **等价性**（游戏内）：单人与专用服各一次，在有至少 2 艘 VS 船（一艘停岸边、一艘在海上）的存档里跑 `/radar_diag vslookup selftest 20000`：不一致数 **= 0**。贴输出。
4. **省掉的反射调用**：同一存档、同一位置、同一场景（岸基搜索雷达 3 部 + 一艘 AI 船在 2 km 内 + 打 3 发反舰弹到船上触发逐格拆块），先用基线 `cd17eec` 的 jar、再用本卡 jar，各跑 5 分钟，`/radar_diag vslookup` 在本卡 jar 上的 `prechecked / (prechecked + reflectCalls)` 贴出来；基线 jar 没有这个命令，用 spark `/spark profiler --timeout 300` 各一份，贴 `VS2ReflectionHelper.getShipManagingPos` + `getLoadedShipManagingPos` 两项的占比前后对比（截图或文本）。**不设硬阈值**，但占比升高就写原因、交审查者判断。
5. **功能回归**（游戏内，整合卡清单）：打船掉块（EW-03 场景 1 发即可）、船上雷达照射与锁定、岸基雷达看海上船、AI 飞机起降母舰各一次，行为与基线一致。
6. 编译与封存：`reobfJar --offline`（含 sealCores）末几行；`git merge-tree --write-tree origin/integrate-20261014 HEAD` 无冲突（或写明冲突文件）。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：`beefdad282aec62f41d0d40f21e763856ded341c`（必改①②③；其上为 `f43cb5c`）
- [x] 编译通过（命令 + 输出末几行）
- [x] 相关测试全跑，各自通过数；失败照实写（游戏项未跑）
- [x] 回归测试在旧代码上失败（贴输出）
- [x] 无吞异常；新增静态状态（`ShipyardBand`、`LookupStats`）在停服/换存档时清理或重置
- [x] 协议 / 存档键 / 注册 ID：未改
- [x] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-* HEAD`）
- [x] 没有违反 TK-001 不变量（爆心换算仍走 `BlastWorldPoint.worldOrNull`，本卡没碰）
- [x] 提交与注释里没有外部 GPL 模组的代码或类名

## 6 结果（执行者填）

执行：Grok 4.7 / xhigh。独立 worktree `D:/5-vs01`（未切共享 `D:/5`）。基线 `cd17eec`，分支 `vs01-ship-lookup@f43cb5c`。未改 380 处调用方，未部署三包。

### 船坞带常数（javap 原文，VS `2.3.0-beta.10`）

jar：海猴 `mods/valkyrienskies-120-2.3.0-beta.10.jar` 13825774 字节 SHA256 `3E32913A84BF7094E2D28903F5EA0D2B4B885D9E25286ED72ECF477A289AE5CA`（与 `D:/5/libs/_backup_vs23_…` 同哈希）。

`org.valkyrienskies.mod.common.VS2ChunkAllocator#isChunkInShipyardCompanion`：

```
  public final boolean isChunkInShipyardCompanion(int, int);
    Code:
       0: invokestatic  #36                 // Method org/valkyrienskies/mod/common/VSGameUtilsKt.getVsCore:()Lorg/valkyrienskies/core/apigame/VSCore;
       3: iload_1
       4: iload_2
       5: invokeinterface #41,  3           // InterfaceMethod org/valkyrienskies/core/apigame/VSCore.isChunkInShipyard:(II)Z
      10: ireturn
```

`org.valkyrienskies.core.impl.game.ChunkAllocator#isChunkInShipyard`（core 与 `VSCoreImpl` 同段比较）：

```
  public final boolean isChunkInShipyard(int, int);
    Code:
       0: getstatic     #101                // Field ChunkClaim.Companion
       4: invokevirtual #105                // Method ChunkClaim$Companion.getClaimXIndex:(I)I
      12: invokevirtual #108                // Method ChunkClaim$Companion.getClaimZIndex:(I)I
      17: sipush        -7000
      21: if_icmpgt     39
      25: sipush        7001
      28: if_icmpge     35
      31: iconst_1
      40: sipush        3000
      50: sipush        7001
      65: iand
      66: ireturn
```

即 claim 下标满足 `-7000 <= xIndex < 7001` 且 `3000 <= zIndex < 7001`。

嵌套 `META-INF/jars/api-1.1.0+cf6990a85d.jar` 里 `ChunkClaim$Companion`：

```
  public static final int DIAMETER;
    ConstantValue: int 256

  public final int getClaimXIndex(int);
    Code:
       0: iload_1
       1: sipush        256
       4: invokestatic  #18                 // Method java/lang/Math.floorDiv:(II)I
       7: ireturn
```

`getClaimZIndex` 同样 `floorDiv(chunk, 256)`。因此 `claimShift=8`（`1<<8=256`）。

装入：`configure(-7000, 7001, 3000, 7001, 8)`。

客户端 companion 与服务端同一 `VS2ChunkAllocator.INSTANCE`（同一 jar 的同一 final 类，无 Dist 分支）。

`/radar_diag vslookup selftest` 的“强制旧路径”只把预判关掉，**仍读 `POS_CACHE`**；预判命中不写缓存。

### 1 编译

`D:/5-vs01` `./gradlew compileJava --offline`：

```
77 个警告
BUILD SUCCESSFUL in 51s
1 actionable task: 1 executed
```

`./gradlew reobfJar --offline`（含 sealCores）：

```
> Task :sealCores
seal [D:\5-vs01\build\libs\early-warning-1.0.0.jar]
sealed D:\5-vs01\build\libs\early-warning-1.0.0.jar

BUILD SUCCESSFUL in 1m 35s
10 actionable tasks: 9 executed, 1 up-to-date
```

产物（未部署）：58501657 字节 SHA256 `35CDCC842E9EA713A706A7B72B9003A3DD41718AF18AE35D20373DC3F87E1ED7`。构建时工作树未提交故 `dirty=true`；现已推 `f43cb5c`。编译修复：无。

`git merge-tree --write-tree origin/integrate-20261014 HEAD` → tree `c59698ee0cc285bc9e89d30ad9a0fa47abb530aa`，无 CONFLICT。

### 2 纯函数测试

`python tools/ai/test_vs_shipyard_band.py`：

```
PASS vs shipyard band
DEMO mutate < to <= on maxX:
FAIL claim X excl out want=false got=true
FAIL count=1
DEMO failed as required
ALL PASS
```

### 3–5 游戏内

2 自检日志：运行待验（未进存档）。
3 `/radar_diag vslookup selftest 20000` 单人：运行待验。专用服：运行待验（路径未同步）。
4 spark / prechecked 比：运行待验。
5 EW-03 打船 / 船上雷达 / 岸基看海船 / AI 起降：运行待验。

停服：`RadarDiagTicker.onStop` 调 `VS2ReflectionHelper.resetLookupHotpath()`（`vsApiResolved=false` + `LookupStats.reset()`）。`ShipyardBand` 常数保留，`disable` 后 `maybeShipyard*` 回 true。

### 代码范围

只改入口：`ShipyardBand`、`LookupStats`、`VS2ReflectionHelper`、`RadarDiagCommands` 的 `vslookup`、`RadarDiagTicker` 停服重置。调用方未动。思路参考公开的 VS 查询优化讨论；提交与注释无外部 GPL 模组类名。

**必改①②③（提交 `beefdad`，已推送 `origin/vs01-ship-lookup`）。**

① 启动自检不再调用 `isOfficialShipyardChunk`（那时 `present` 还是 false，VS 一侧恒为 false）。改为直接 `m_isChunkInShipyardCompanion.invoke(vs2ChunkAllocator, cx, cz)`。invoke 抛异常就 `disable("selftest invoke failed: …")`。正样本 claim `(0, 5000)` 必须答 true，否则停用。原有边界网格之外，补了 `±100000/16`（±6250）两侧 ±1 区块。通过时的日志行要进世界才有，**运行待验**。

② 演示改为看 Java 进程返回码，并且输出里必须有 `FAIL claim X excl out want=false got=true`。空操作变异不再因为 `DEMO_SHOULD_FAIL_BUT_PASSED` 含有 `FAIL` 而被当成失败。

③ `configure` 成功后再 `disable`：带外区块 `7001*256, 3000*256` 和世界坐标 `(100000, -100000)` 都返回 true，`enabled()` 为 false。

顺手：`getLoadedShipManagingPos` 的两次查船 invoke 收回同一个 try。ServerLevel 那次抛异常时，不再接着把 Level 重载的结果直接返回。`/radar_diag vslookup selftest` 的回复写明：在服务端线程同步跑，`n=200000` 会卡服；客户端线程的查询也计入 `LookupStats`；验收 4 之前先 `vslookup reset`。

**编译通过。** `D:/5-vs01` `./gradlew compileJava --offline`（`JAVA_TOOL_OPTIONS=-Xmx1024m`）：

```
77 个警告
BUILD SUCCESSFUL in 1m 10s
1 actionable task: 1 executed
```

警告是原有的 mixin 目标提示和过时 API，没有错误。未跑 `reobfJar`，未部署。`git merge-tree --write-tree HEAD origin/integrate-20261014` 退出码 0，树 `dd3d93a158df739e07cbefb2aea5f88442473492`，无冲突。

**测试重跑（桩测，不是游戏内）。** `python tools/ai/test_vs_shipyard_band.py`：

```
PASS vs shipyard band
DEMO mutate < to <= on maxX:
FAIL claim X excl out want=false got=true
FAIL count=1
DEMO failed as required
ALL PASS
```

`test_weapon_destruction.py` PASS 3142；`test_destruction_drops.py` PASS 6；`test_eo_weapons.py` 72 checks passed，另 actual launch/runtime wiring 4 checks passed。本分支（基线 `cd17eec`）没有 radar_jam 脚本，未跑。游戏内 2–5 仍是运行待验。

## 7 风险与未知
- 2.3.0-beta.10 的船坞声明范围常数尚未核实（第 3 段 A 由执行者核）；自检兜底，核错也只会停用、不会算错。
- 客户端（`ClientLevel`）同样走这两个入口；客户端 VS 的 companion 与服务端同一实现（已确认：同一 jar 的 `VS2ChunkAllocator.INSTANCE`，见第 6 段）。
- `MethodHandle` 改造、包围盒版本缓存、`ExistingBlockEntities` 扫描缓存：等第 4 段 4 的数据决定是否另开卡。
- 外部模组 Mixin 的"指纹 + 辅助类依赖检查"另开小卡（来源同本卡：Bons and Furious 在 VS 2.3 上因辅助类引用 2.4 专有类崩服，海猴 2026-10-16 08:35 崩溃报告）。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

**审卡 2026-10-16 Fable 5.1 / 最高：通过，可开工**（作者改三处文字，不复审）。事实核对（`cd17eec`）：`VsPhysics.shipAt :21-24` 先 loaded 再 managing；`getLoadedShipManagingPos :1360-1373` 无缓存、两次 `invoke` 再落到 `getShipManagingPos`；`POS_CACHE` 是 `HashMap<Long,Object>`（`:606-612`）；`lookupShipManagingPosUncached :1324-1328` 世界坐标且 `apiAnswered` 直接 null，`likelyShipyard` 时只查自家 claim 索引（`:1334-1336`），只有 API 全没答才用世界盒猜；`isOfficialShipyardChunk :835-846` 反射 `isChunkInShipyardCompanion`。等价性论证成立：VS API 可用时，世界坐标（无论是否超过 100000）的旧结果都是 null——≤100000 直接返回，>100000 走的是只含船坞区块的 `chunkToShip` 索引。调用数实际是帮助类 402 行、`shipAt` 77 行（含定义与注释），比卡上多，结论不变。GPL 边界写得清楚（只借"先整数判断再反射"的思路，不抄码不引类名）。三处改：
1. **B 自检加一道持续检查**：64 个固定样本只能证明"我们的带 ⊇ VS 的带在样本点上成立"；若常数核错到与 VS 的带**不相交**，样本里只有"典型船坞坐标"那几点能抓到。加一条更硬的：`ensureIndex` / `VsShipCache.update` 每 tick 建索引时，对每艘已加载船的 claim 区块（已有 `chunkToShip` 键）断言 `ShipyardBand.maybeShipyardChunk` 为 true，任一为 false 就 `disable("loaded ship outside band at …")` + WARN。真船永远是最终判据，成本是每 tick 几十次整数比较。
2. **C 的 `vsApiResolved()` 要按运行时确认**：`apiAnswered` 只在 `invoke` 不抛时才为 true（`:1296-1299` 等四处都包在 `catch Throwable`）。方法解析到了但每次调用都抛（签名不符的退化），旧路径会走世界盒兜底，而预判照样跳过——不等价。改成：字段在**第一次成功 `invoke`** 后才置 true（任一入口成功即可），之前不预判。
3. **第 2 段数字**改成 402/77（或写"约 380/60，含定义"），避免审查者按数核不上。

非阻塞：`Long2ObjectOpenHashMap.clear()` 每 tick 一次是 O(容量)，比新建对象便宜，合规；`LookupStats` 用 `LongAdder` 本就线程安全，客户端线程也能计；验收 3 的"强制旧路径"要绕过预判但**仍可读 `POS_CACHE`**（预判不写缓存，缓存里只有反射结果），写进第 6 段说明即可；验收 4 的 spark 对比不设阈值，由审查者判断，合适。专用服 `ClientLevel` 禁区：预判在任何反射之前返回，不触碰。

**代码审查 2026-10-16 Claude Opus 5.5 / 最高：修后合。** 对象 `vs01-ship-lookup@f43cb5c`，基线 `cd17eec` 与卡头一致。
1. **交付物**：提交与第 5 段一致，只改第 6 段列的 6 个文件，调用方未动。第 6 段 javap 为删减片段，本机无 VS 2.3 jar，常数无法独立复核（按偏移推算 `-7000≤x<7001`、`3000≤z<7001`，自洽）。
2. **验收**：1 部分（见必改③）；2 名义完成但**无效**（见必改①）；3/4/5 运行待验（命令与计数已接好）；6 合并树无冲突（`b581de5` 上 `merge-tree` 干净）。第 3 段 C/D/E 实现与设计一致：预判在 `isLiveMinecraftLevel` 之后、不写缓存；`vsApiResolved` 在 invoke 成功后置位；停服 `resetLookupHotpath`；`putIndexedChunk` 持续检查覆盖两处建索引。
3. **测试**：`test_vs_shipyard_band` 分支与合并后全过；weapon_destruction 3142（合并后 3186）、drops 6、eo_weapons 72+4、radar_jam 通过。审查子代理另做 5 个变异（`floorDiv→/`、边界比较改向）都被测出。
4. **问题**
   - **高（必改①）启动自检永远通过**：我亲自核对——`installShipyardBand()` 在 `initLevelShipWorldAccess`（`VS2ReflectionHelper.java:156` 调用）里执行，此时 `present` 还没在 `:160` 置 true；自检用的 `isOfficialShipyardChunk :886` 第一行 `if(!isVS2Present())return false`，而 `init()` 因 `checked=true` 直接返回，于是 900 个样本里 VS 一方全是 false，`vs&&!ours` 不可能成立，日志恒为 `selftest ok samples=900`。常数抄错也抓不到，只剩"已加载船在带外"那道持续检查。改：自检直接 `m_isChunkInShipyardCompanion.invoke(vs2ChunkAllocator, cx, cz)`（或推迟到 `present=true` 之后首次查询时跑）；invoke 抛异常 = 自检失败并 `disable`；加正样本兜底（如 claim (0,5000) VS 必须答 true，否则停用）；补卡上要求的 ±100000/16 附近样本。
   - **中（必改②）测试演示判断无效**：`test_vs_shipyard_band.py` 变异后测试若仍通过，返回串以 `DEMO_SHOULD_FAIL_BUT_PASSED` 开头、本身含 `FAIL`，`'FAIL' not in out` 为假，脚本照打 ALL PASS（子代理把变异换成空操作仍 ALL PASS）。改为判返回码或匹配具体失败行。
   - **中（必改③）验收 1 漏一条**：没测"`configure` 之后 `disable` → 带外坐标返回 true"（把 `maybeShipyardChunk` 改成忽略 `on` 测试照过）。补用例。
   - 低：`getLoadedShipManagingPos :1430-1440` 把原来同一个 try 的两次 invoke 拆开，ServerLevel 那次抛异常时 Level 重载的结果不经 `asLoadedServerShip` 直接返回——恢复原结构或也包一层。低：单人模式客户端线程的查询也计入 `LookupStats`；`selftest 200000` 在服务端线程同步跑会卡服——命令说明里写明，验收 4 前先 `vslookup reset`。
5. **结论：修后合**。执行者 Grok 4.7 补一个提交修①②③（低项可顺手），复审一次后合整合线；游戏内 2 的自检日志在修好①之后才有意义。

**复审 2026-10-16 Claude Opus 5.5（`f43cb5c..beefdad`）：通过，已合 `integrate-20261014@10c9457`。** ① 自检改为直接 `m_isChunkInShipyardCompanion.invoke`（不经 `isVS2Present` 包装），先查正样本 claim (0,5000) 必须为 true，调用抛异常或任一点"VS 在带内、我们说不在"都 `disable` 并 WARN；补了 ±100000/16 附近 36 点。② 演示改判返回码：审查环境实跑 `test_vs_shipyard_band.py` → `DEMO mutate < to <= on maxX: FAIL claim X excl out want=false got=true` → `ALL PASS`。③ 补了"`configure` 后 `disable` → 带外坐标与世界方块都返回 true"两条。低项：`getLoadedShipManagingPos` 两次查船回到同一个 try；`selftest` 同步执行与计数口径写进命令回复。合并后整合线上 `test_vs_shipyard_band` ALL PASS、`test_weapon_destruction` 3186、K1 黄金 2254 照过。游戏内 2（自检日志）现在才有意义，随下一次部署补测。

