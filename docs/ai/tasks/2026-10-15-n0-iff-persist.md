# N0 IFF 持久化 + 一船一码（1.0 热修）

> 给执行者：第 3 段规则定死；读者接口（`get`/`isFriend`）签名一个字都不许改。每条"抢写/清码"路径都要有一个会失败的测试。
> 零返工一次通过 +10；漏改一个写入点被审查抓到，按返工 −5；改读者签名按驳回 −5。

- 状态：可开工（2026-10-15 Fable 返修复审通过）
- 来源：[PL-003](../plans/PL-003-tacnet-20261015.md) N0（用户 2026-10-15 拍板：1.0 内热修）
- 执行：Grok 4.7 / xhigh（本机写代码、纯函数测试、编译）（用户 2026-10-16：无 Sonnet/Haiku，改由 Grok）；游戏验证：Grok 4.6 / xhigh（部署后本机贴输出）
- 准入：执行者能推送 GitHub；编译者能在 D:/5 `compileJava --offline` 并进游戏
- 审查：Claude Opus 5.5 / 高（存档与写入点逐个核对；不是执行会话，写卡人可审）
- 基线：`integrate-20261014@b1008b4`｜分支名：`n0-iff-persist`
- 部署：本卡不部署；合整合线后随下一次 EW-02 式部署
- 相关技术卡：已查，无（本卡完成后建 TK：IFF 多写入点）
- 不许碰：`IffRegistry.get` / `isFriend` / `clamp` 签名与语义；`TaovAllyIff`；任何方块已有存档键（只许新增）；网络包；EW-06 保险代码

## 1 目标与玩家可见结果
一艘船只有一个 IFF 码：在雷达、近防炮、火控、电台任何一个方块上改，改的都是同一个；重进存档码还在；同船方块码不一致时以已存的船码为准、方块自动跟上，并在聊天提示一次。

## 2 已证事实（作者读代码，2026-10-15）
- `IffRegistry.java`（60 行）：`Map<维度, Map<船id, 码>>` 纯内存；`set(level, ship, 0)` 会**删除**该船码；`clearDimension` 在维度卸载时清空（`ServerEvents.java:134`）。不存档。
- 读者 38 个文件（`get`/`isFriend`），不动。
- 写入点 14 处，分两类：
  - **玩家改码**：`SearchRadarBlockEntity:154`、`TrackingRadarBlockEntity:210`、`CiwsBlockEntity:220`、`AirborneRadarBlockEntity:603`、`NavalFcActions:359`、`NavalFcSlewBridgeInner:2278`、`RadioStationPublish:65`（`bindFcrIff`）、`DroneStationBlockEntity:300`（僚机，键是 `WingmanContactRegistry.idOf(uuid)`，不是 VS 船）。
  - **读档重写**（BE 加载时把自己存的码再写一遍，谁最后加载谁说了算）：`SearchRadar:898`、`TrackingRadar:1306`、`Ciws:228`、`AirborneRadar:2121`、`TacticalRadioBlockEntity:75`。
- 两个具体 bug（代码可证）：
  1. `TacticalRadioBlockEntity.rebindShipIff`（:69–76）**不判 `iffCode == 0`**：一台码为 0 的战术电台加载就会把整船码删掉（其他 rebind 都判了 0）。
  2. `NavalFcSlewBridgeInner:272`：火控板码非 0 时**每 80 tick 强写一次**，玩家在雷达上改的码最多 4 秒后被火控板改回去。
- 已有 SavedData 写法可照抄：`radionet/RadioNetSavedData.java`。审计用 `debug/AgentDebugLog.info/op(cat="iff", …)`。

## 3 设计（定死）
**A. 存档 `IffSavedData`（顶层类，每维一份，`level.getDataStorage().computeIfAbsent(..., "radaraddon_iff")`）**
- 内容：`Map<Long 船id, Entry>`，`Entry = {int code, String source, long gameTime}`；NBT：`ships` 列表，每项 `id`(long) `code`(int) `src`(string) `t`(long)。版本键 `v=1`。
- `IffRegistry` 的内存表改为它的缓存：首次 `get` 某维时从 SavedData 载入；`clearDimension` 只清缓存，不清存档。

**B. 写入 API（替换全部 14 处调用，原 `set` 删除或改为 private）**
- `static void setByPlayer(ServerLevel, long ship, int code, String source, @Nullable ServerPlayer p)`：权威写。`code==0` = 玩家明确清码：**不删条目，写一条 `code=0` 的墓碑**（source、时间照记），这样重进存档后方块自存的旧码不会被 `adopt` 写回。写存档 + `setDirty()` + 审计一行 `iff set ship=<id> code=<c> src=<source> by=<玩家>`。
- `static int adopt(ServerLevel, long ship, int blockCode, String source)`：读档/周期路径专用。规则：
  1. 船**已有条目（含墓碑 `code=0`）** → **不写**，返回条目码（墓碑返回 0）；若 `blockCode != 0 && blockCode != 条目码`，审计一行 `iff conflict` 且**每船每次启动最多一行**（用一张内存集合记已报的船，`clearDimension` 时一并清空）。
  2. 船无条目且 `blockCode != 0` → 写入（source 记方块）并返回 `blockCode`。
  3. 船无条目且 `blockCode == 0` → 什么都不做，返回 0（修 bug 1）。
- `get` 对墓碑返回 0；`isFriend` 语义不变（0 不算友军）。
- `static void setTransient(ServerLevel, long contactId, int code)`：僚机这类非 VS 船键，进单独内存表，**不存档**；`get` 两表都查。
**C. 调用点改法**
- 8 处玩家改码 → `setByPlayer`（source 用方块类名短名 + 船 id，如 `ciws@ship=123`——船上方块坐标是船坞坐标，太长；有玩家就传玩家）。
- 5 处 rebind → `this.iffCode = IffRegistry.adopt(...)`，并 `setChanged()`（方块跟上船码，界面显示真实值）。
- `NavalFcSlewBridgeInner:272` 的 80 tick 强写 → 改为 `board.iffCode = IffRegistry.adopt(...)`（修 bug 2）。
- 僚机 → `setTransient`。
**D. 冲突提示**：`setByPlayer` 时若该船其他已加载方块码不同，不逐个改它们（下次加载/打开界面自然跟上）；给操作者聊天提示一次 `§e本船 IFF 已改为 XXXX（同船其他设备随之生效）`。
**明确不做**：队伍/网（N3）、IFF 界面重做、改码权限（谁能改）、旧存档里方块码的批量迁移（由 adopt 在加载时自然完成）。

## 4 验收（不许删改）
`tools/ai/test_iff_registry.py`（新）编译真实 `IffRegistry` 与 `IffSavedData`（level/存档用桩），每条一个用例，**交付时演示：把 adopt 改成"码 0 也照写（等于删码）"后用例 2 失败、恢复 80 tick 强写后用例 4 失败**：
1. `setByPlayer` 后存档往返（save→load 新实例）码不变。
2. 船有码 1234，一个码为 0 的电台 `adopt` → 船码仍 1234（bug 1）。
3. 船有码 1234，码 5678 的雷达 `adopt` → 返回 1234、船码不变、审计 1 行 conflict；同船第二次冲突不再加行。
4. 火控板周期路径：玩家 `setByPlayer(4321)` 后跑 10 次周期 `adopt(board=1111)` → 船码仍 4321（bug 2）。
5. 船无码时第一个 `adopt(9999)` 写入；之后 `get` = 9999。
6. `setTransient` 的僚机码 `get` 可读、存档里没有。
7. `clearDimension` 后再 `get` 从存档恢复。
8. 旧档（无 `radaraddon_iff`）：首次加载为空表、不抛。
9. 清码墓碑：船码 1234 → `setByPlayer(0)` → 存档往返 → 方块自存 1234 的 `adopt` 返回 0，船码仍 0。**演示：把清码改回删条目后本例失败。**
- `grep -rn "IffRegistry.set(" src/main/java` 结果为空（贴输出）。
- 编译：Grok 4.6 本机 `compileJava --offline` 输出贴第 5 段。
- 游戏内（交实测）：①雷达改 1234 → 重启 → 近防炮界面显示 1234；②同船放一台码 0 的战术电台 → 重启后友军判定仍有效；③有火控的船在雷达改码，等 10 秒不被改回。

## 5 自检
- [x] 已推送，提交号：`n0-iff-persist@70f972e`（开工时整合线头 `cd17eec`）
- [x] 编译输出（执行者 Grok 4.7 本机，见第 6 段）
- [x] 验收 1–9 全过；反例 2 / 4 / 9 的失败输出见第 6 段
- [x] 14 处写入点逐个列出改成了什么（战术电台玩家改码从同一行拆出，见第 6 段）
- [x] 读者签名 diff 为空；只新增存档键 `radaraddon_iff`
- [x] 无吞异常
- [x] 与整合线冲突文件：无（`merge-tree` 干净）。与 EW-07 同文件见第 6 段

## 6 结果（执行者填）

2026-10-16 Grok 4.7。分支 `n0-iff-persist@70f972e`，从开工时 `origin/integrate-20261014@cd17eec` 拉出。推送时整合线已到 `74355ba`（含 FX-01 A `03d7cca`），本分支没有重基。`git merge-tree --write-tree origin/integrate-20261014 HEAD` 树 `d975e4d`，无冲突文件。`git merge-tree --write-tree b8ea680 HEAD` 树 `f2c30fc`，无冲突文件。

**与 EW-07 同文件（只此一个）：** `NavalFcSlewBridgeInner.java`。EW-07 在清空方法里加了 `NavalFcPlotFxServer.clearAll()`；本卡改的是 80 tick 的 `adopt` 和开火时的 `setByPlayer`。两处不叠，merge-tree 能自动合上。EW-07 未改 `IffRegistry`、各雷达方块实体、电台、僚机。

**编译：** `compileJava --offline` 第二次 `BUILD SUCCESSFUL in 1m`（77 条原有警告，0 错误）。第一次失败是 `ChunkMap.getChunks()` 为 protected，已改读 `visibleChunkMap`，反射失败抛 `IllegalStateException`，不吞。`reobfJar` 任务本身完成。`sealCores` 跑了并失败：`AEADBadTagException: Tag mismatch`。整合线上 `SealLoad` 里编进的钥匙 SHA-256 前 8 位是 `555c3802`，本机 `ew-seal-key.bin` 是 `c1cd4be4`。EW-14 还没合进这条整合线，封存自检对不上。没有改封存设计，没有把钥匙字节写进卡、提交或日志。产物 jar 不能当可部署包。**未部署，未动三包。**

**测试：** `python tools/ai/test_iff_registry.py` → `PASS 1`…`PASS 9`，`ALL PASS 9`。另过 15 条写入点字符串（含战术电台玩家路径）和 `IffRegistry.set(` 为空。`get` / `isFriend` / `clamp` 签名未改；`clamp` 与 `isFriend` 方法体与开工基线逐字相同。

反例（改完已恢复，提交里是通过的版本）：
- 把 `adopt` 改成码 0 也删条目：`FAIL 2`，其余 PASS，`FAILED 1`。
- 周期路径改回 `setByPlayer`（`python tools/ai/test_iff_registry.py --demo-force`）：`FAIL 4`，其余 PASS，`FAILED 1`。
- 把 `setByPlayer(0)` 改回删缓存、不写墓碑：`FAIL 9`，其余 PASS，`FAILED 1`。

**14 处写入点：**
1. `SearchRadarBlockEntity.setIffCode` → `setByPlayer(..., "searchradar@ship=", null)`
2. `SearchRadarBlockEntity.rebindIffRegistry` → `iffCode = adopt(...)`，变了才 `setChanged()`
3. `TrackingRadarBlockEntity.setIffCode` → `setByPlayer(..., "trackingradar@ship=")`
4. `TrackingRadarBlockEntity.rebindIffRegistry` → `adopt`
5. `CiwsBlockEntity.setIffCode` → `setByPlayer(..., "ciws@ship=")`
6. `CiwsBlockEntity.rebindIffRegistry` → `adopt`
7. `AirborneRadarBlockEntity.setIffCode` → `setByPlayer(..., "airborneradar@ship=", player)`；无玩家的重载转 null
8. `AirborneRadarBlockEntity.rebindIffRegistry` → `adopt`
9. `NavalFcActions` SET_IFF → `setByPlayer(..., "navalfc@ship=", player)`
10. `NavalFcSlewBridgeInner` 80 tick → `board.iffCode = adopt(...)`（bug 2）。板码为 0 时仍每 tick 用 `get` 跟上
11. `NavalFcSlewBridgeInner.fireOrdinanceAt` → 板码非 0 才 `setByPlayer`（没有玩家对象，传 null）
12. `RadioStationPublish.bindFcrIff` → 有配对雷达就走 7；否则 `setByPlayer(..., "radiostation@ship=")`
13. `DroneStationBlockEntity.setIffCode` → `setTransient`（不存档）
14. `TacticalRadioBlockEntity.rebindShipIff` → `adopt`（bug 1，码 0 不再删船码）

战术电台的玩家 `setIffCode` 原来和读档重写是同一行 `set`。若整行改成 `adopt`，船上已有码时玩家在电台上的修改会被退回。所以玩家路径拆成 `setByPlayer`，20 tick / 首次 tick 仍走 `adopt`。`RadioNetOps.setIff` 把玩家传进去。`SetIffCodePacket` 按卡未改，雷达界面那条没有玩家引用，聊天提示只在调用处拿得到 `ServerPlayer` 时发（火控 SET_IFF、电台操作）。

读档重写去掉了 `iffCode == 0` 就返回，这样码 0 的方块加载时能跟上船码。`setChanged()` 只在码真的变了才调用，避免 80 tick 把区块一直标脏。

新存档名 `radaraddon_iff`（`v=1`，列表 `ships`：`id/code/src/t`）。没有改注册 ID，没有改方块原有 NBT 键，没有改网络包。`clearDimension` 只清缓存和冲突去重，不清存档。

**运行待验（部署后交 Grok 4.6）：** ①雷达改 1234 → 重启 → 近防炮界面显示 1234；②同船一台码 0 的战术电台 → 重启后友军判定仍有效；③有火控的船在雷达改码，等 10 秒不被改回。游戏内未跑。不要求蓝图重新入库；旧世界第一次写入才出现 `radaraddon_iff`。合整合线后随下一次 EW-02 式部署才需要双端全退再进。

## 7 风险与未知
- 船从船坞出库会换新 id（见 EW-06 第 2 段），旧 id 的码留在存档里成孤儿、新船无码——本卡不处理，记 BACKLOG（出库时可迁码，归 N3）。
- 删除的船条目会累积；条目极小，本卡不清理，记 BACKLOG。

## 8 审查结论（审查者填）

**审卡 2026-10-15 Fable 5.1：修后开工**（[记录](../reviews/2026-10-15-cards-r0-r3-n0-n1-k1-k3-fable.md)）。14 处写入点逐一对上，方向正确。中：玩家清码（`setByPlayer(0)` 删条目）后重进存档，方块自存旧码会经 `adopt` 规则 2 写回——改成写 `code=0` 墓碑、规则 1 按"已有条目（含 0）"判，加对应验收。低三条见记录。改完我看第 3 段 B。

**返修复审 2026-10-15 Fable 5.1：通过，可开工**。清码墓碑、`adopt` 按已有条目判、验收 9 的演示都对。无保留意见。
