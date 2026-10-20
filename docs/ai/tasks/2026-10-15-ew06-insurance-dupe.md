# EW-06 保险刷船热修

> 给执行者：经济漏洞，按最高强度做。第 3 段规则定死；第 4 段每条刷法都要有一个会失败的测试。
> 零返工一次通过 +10；漏掉一条刷法被终审抓到，按驳回 −5。

- 状态：**已合整合线**（`ew06-insurance@4ec0b78` → `integrate-20261014@0be8979`，2026-10-15 Fable 复核通过后 Opus 合入；已随 `03d7cca` 部署三包）；游戏内用例 1/3/10/4a/无主 AI 运行待验（Grok 4.6）
- 来源：[PL-001](../plans/PL-001-review-20261015.md) #6（热修，独立于 A 线）
- 执行：Claude Opus 5.5 / 最高；编译与游戏验证：Grok 4.6 / xhigh（本机跑并贴输出）
- 准入：执行者能推送 GitHub；编译者能在 D:/5 `compileJava --offline`
- 审查：审卡复审由另一 B 档会话或 Claude Fable 5.1 做（不能是写 v2 的会话）；代码终审 Claude Fable 5.1 / 最高（经济）；都不是执行会话
- 基线：`integrate-20261014@b1008b4`｜分支名：`ew06-insurance`
- 部署：本卡不部署；终审通过后合整合线，随下一次 EW-02 式部署
- 相关技术卡：已查，无（本卡完成后建 TK：保险/经济刷船）
- 不许碰：支票扣款逻辑、市场价格规则、`StoredShipRecord`/`AircraftBlueprint` 已有存档键（只许新增键）、`combat/` 包内的伤害计算（只订阅 `ShipDamageEvent`）、网络包

## 1 目标与玩家可见结果
保险只赔一种情况：投保的那条船**被其他玩家（不是自己、也不是共享伙伴）打掉了，而且在世界里已经不存在**。其余情况一律拒赔：原船还在（保管库、市场、无主池、别人手里、世界里，加载或未加载都算）、被系统收走、自己拆掉了大量方块、自己人打掉、被无主 AI 打掉、查不清楚。
**用户 2026-10-15 拍板**：被 TAOV 竞技场 AI、岛屿 AI 等无主 AI 船击沉**不赔**（防止玩家用自己的伴随船/僚机刷）；以后要保 AI 击沉，先立"AI 船归属表"卡。
看得见：理赔被拒时，聊天栏提示具体原因（第 3 段 D 的原因文案）；赔付时只放出一条空仓船体，**不删任何船**。

## 2 已证事实（`integrate-20261014@b1008b4`）
- `ShipYardOps.insureBuy`（1021）从保管库选 `storageId` 投保；`HullInsurancePolicy` 不存 storageId，只存名字和冻结蓝图（`HullInsurancePolicy.java`）。保单挂在 `PlayerYardProfile.insurance`（`PlayerYardProfile.java:37`），每人一张；`INSURE_CLAIMS=1`、有效期 2 天（`ShipYardConfig.java:49-50`）。
- `insureClaim`（1080）不看原船在哪；残骸取 `prof.primaryBoundId()`（1099），和投保的船无关。流程是先放出新船体（1114），再删残骸；删除失败只记审计"删失败已解绑"（1159），保单照样消耗。
- `store`（598）：`FullShipIO.captureKeepItems` 捕获 → `VS2ShipOps.deleteShip(…, DELETED_BY_SHIPYARD)` → 新建 `StoredShipRecord(UUID.randomUUID(), …)`（690）。删船失败时备份入库，原船留在世界。捕获时写 `bp.sourceShipId = 船 id`（`FullShipIO.java:148`，存档键 `srcShip`）。
- `retrieve`（726）：放出新船（新 id）→ 删库记录 → `vault.addBound(newId)`，`worldClaims[newId] = 库主`。`vault` 是库主的 `PlayerYardProfile`，出库者可能是共享伙伴。
- `buy`（966）：**不进买家库**，直接在世界放出、不绑定任何人（`:1004-1005`，提示"已生成在头顶上方（未绑定）"）。上架的记录 `listed=true`，仍在卖家库里（`listOnMarket` 927）。
- `transferStored`（876）把同一条记录（storageId 不变）移进对方库；`abandonStored`（801）把蓝图放进无主池（新的 `UnclaimedShipRecord`）。
- 离线回收：`reclaimWorldShipToOwnerVault`（1239）捕获后删船，库主库有空位就进库主库，否则进无主池；`reclaimWorldShip`（1301）进无主池。
- 会换船 id 的系统路径：`vs2/PhysAutoRemediation.java:254-267`（排障：捕获→删→重放）、`deadlystrike/DsRtbExchange.java:232`（删旧船）。本模组删船都走 `VS2ShipOps.deleteShip(level, ship[, reason])`（`VS2ShipOps.java:62-76`）；执行者要 grep 全部删船调用点，确认没有绕过它的（`arena/TaovAiBridge.java:280` 直接拿 ship world，要核实）。
- VS 查询：`VS2ShipOps.findOnServer`（400）→ `VS2ReflectionHelper.getShipById`（1910）会查 `getAllShips`（含未加载的船）。但 VS 反射失败时 `getAllShips` 返回空表（1171-1191，异常只打调试），"查不到"和"查询失败"分不出来。
- 损伤事件：`combat/ShipDamageEvent`（Forge 事件，服务端，每 tick 末发出）字段有 `targetShipId`、`attackerShipId`、`attackerPlayer`、`kind`、`amount`。玩家船的损伤来自 `WeaponDestructionService.java:393` → `ShipDamageEvents.blocks`，`kind=BLOCKS`，`amount` = 打碎的方块数。`SUNK`/`MASS_FRACTION` 只给 TAOV AI 船用（`AiCombatMass.java:71,299`），**玩家船被打沉不会产生 SUNK**。`ShipDamageLedger` 只在内存里（停服、卸载世界会清空）。
- `VS2ShipOps.deleteShip` 删除成功后同步调用 `ShipDamageEvents.lost(level,id,reason)`（`:67-75`），`deleteShipById` 也走它（`:82-85`）。`ShipDamageLedger.lost` 会因 `MAX_LOST` 溢出或 `sunkRecently` 过滤丢记录，不能当钩子。
- `PhysAutoRemediation.java:316-319` 重放成功后已经把 `worldClaims` 和绑定迁到新 id（主人不变）。
- 方块破坏事件：项目里已有多处 `BlockEvent.BreakEvent` 订阅（如 `ServerEvents.java:97`）；船上方块所属船用 `VS2ReflectionHelper.getShipManagingPos`（`BombDropSafe.java:392` 有用法）。
- 玩家能指挥的 AI（工坊伴随船 `DsCompanionGroup`、僚机、舰载机、AI 炮击）在 `worldClaims` 里**没有**主人记录；整合线上只有船坞和 `PhysAutoRemediation` 写 `worldClaims`。
- G4 返修分支 `g4-a11-rework` 做过部分修复，审查指出仍可经市场/转让刷——不要从那里搬代码。

## 3 设计（定死）
**A. 存档**：`HullInsurancePolicy` 新增 5 个键，旧档缺省为 null/0/false/0/0：
- `sid`（UUID）：现在追踪的保管记录 storageId；
- `live`（long）：现在追踪的世界船 id，不在世界上时为 0；
- `gone`（boolean）：追踪的船被本模组删掉，而且没有被重新绑定；
- `fblk`（int）：追踪的船被外人打碎的方块累计数；
- `sblk`（int）：追踪的船被自己人亲手拆走的方块累计数。
`load` 先用 `hasUUID("sid")` 判断再读（真实 MC 的 `getUUID` 缺键会抛）。

**B. 追踪（新顶层类 `shipyard.InsuranceLineage`，只在服务端线程调用）**。每个操作只改保单字段，并维护 `ShipYardSavedData` 里的瞬态索引 `Map<Long, UUID> insuredLive`（live → 投保人；`load` 时重建，不存盘）：
| 时机（调用点） | 条件 | 动作 |
|---|---|---|
| `insureBuy` 成功 | — | `sid=rec.storageId, live=0, gone=false, fblk=0, sblk=0` |
| `retrieve` 放出成功后 | `vault.insurance` 存在且 `sid == rec.storageId` | `live=newId, sid=null, gone=false, fblk=0, sblk=0` |
| `VS2ShipOps.deleteShip` 删除成功后，紧挨现有的 `ShipDamageEvents.lost` 调用加一行 `InsuranceLineage.onModDeleted(server, id)`（定死这一处，不挂 Ledger）。现在 `getShipId(ship)` 放在 `try/catch Throwable ignored` 里（`:69-73`），取 id 出错时钩子会静默跳过；改成在 `deleteLoaded` 之前、try 外先取一次 id，钩子和 `lost` 都用这个值。id 取不到（≤0）就打一行带堆栈的 warn | `insuredLive` 里有这个 id | `gone=true`（`live` 不清，留作审计） |
| `store` 入库记录写入后 | 库主的保单 `live == shipId` | `sid=rec.storageId, live=0, gone=false, fblk=0, sblk=0`（重新绑定，抵消上一行的 gone） |
| `PhysAutoRemediation` 迁移 `worldClaims` 到新 id 的同一处（`:316-319`） | 主人保单 `live == 旧 id` | `live=新 id, gone=false`，`fblk`、`sblk` 保留（同一条船只是换了 id） |
| `reclaimWorldShipToOwnerVault` 进了**库主库**后 | 库主的保单 `live == id` | 同 store |
| `listOnMarket` / `transferStored` / `abandonStored` | 动到的记录 `storageId == sid` | 保单作废（`prof.insurance=null`），不退费，提示"该船保单已作废"，审计一行 |
| `ShipDamageEvent`（新顶层类 `shipyard.InsuranceDamageListener` 订阅） | `kind==BLOCKS` 且 `targetShipId` 在 `insuredLive` 里，攻击方是外人 | `fblk += round(amount)`，`setDirty` |
| `BlockEvent.BreakEvent`（新顶层类 `shipyard.InsuranceSalvageListener` 订阅，照 `ServerEvents.onBreak` 写；用 `@SubscribeEvent(priority = EventPriority.LOWEST)`，先查 `event.isCanceled()`，已取消就不计，免得保护区、吊舱禁挖等拦下的破坏也被计数） | 破坏者是玩家且属于自己人，方块所在船 `getShipManagingPos` 的 id 在 `insuredLive` 里 | `sblk++`，`setDirty` |
- 其余删船路径（DS 交换、回收进无主池、竞技场清船等）**不重新绑定**，靠 `gone=true` 拒赔。宁可让玩家这张保单失效，也不赔错。
- **外人判定**（`InsuranceLineage.isOutsider(H, P, S)`，纯函数）：自己人 = 投保人 H ∪ `H.partners` ∪ partners 里含 H 的库主。P = 攻击玩家（可为空），S = 攻击船 id（0 表示没有）。**按下表从上往下判，命中即返回**：
  | # | 条件 | 结果 |
  |---|---|---|
  | ① | P 不为空且属于自己人；或 S≠0 且 `worldClaims[S]` 属于自己人（包括 S 就是目标船自己） | 不算 |
  | ② | **P 为空**且 S≠0 且 S 不在 `worldClaims` 里（无主 AI，包括玩家自己的伴随船、僚机、舰载机；**用户 2026-10-15 定：有陌生玩家在无主船上开火不走这行，落到④**） | 不算 |
  | ③ | P 为空且 S=0（来源不明） | 不算 |
  | ④ | 其余：P 是陌生玩家，或 S 的主人是陌生玩家（P 可以为空，例如陌生人用船载武器方块开火） | **算外人** |
- 事件处理每次只查一次索引，不扫全部玩家，不做 IO；查到后再核对 `prof.insurance` 有效且 `live == targetShipId`（索引只用来加速，保单作废、消耗时移除；过期是 `isActive(now)` 懒判断的，所以事件处理里发现保单无效或 `live` 对不上，就顺手把这条索引删掉）。两个监听器都一样。

**C. 船在不在（新顶层枚举 `vs2.ShipPresence {PRESENT, ABSENT, UNKNOWN}`）**：`VS2ShipOps.shipPresence(MinecraftServer, long)` 直接查 VS 的全部船表（不用 `ensureIndex` 缓存，含未加载的船）。VS 不在、拿不到 ship world、任何异常 → `UNKNOWN`，并打一行带堆栈的 warn。

**D. 理赔判定（新顶层类 `shipyard.InsuranceClaimRule`，纯函数）**。输入是 `InsuranceClaimInput`（顶层 record）：保单 5 个新字段 + `blocks`，`sidStored`（任何玩家库/上架里有 `storageId==sid`），`liveStored`（任何玩家库、上架、无主池里有 `blueprint.sourceShipId==live`），`presence`。输出 `InsuranceVerdict`（顶层枚举），按顺序判定，命中即返回：
1. 旧保单（sid、live 都为空/0，且 gone=false、fblk=0）→ `REFUSE_LEGACY`：调用方**先作废保单、setDirty，再退 `premium`**，审计一行。
2. `sidStored` → `REFUSE_STORED` "原船仍在保管库或市场"。
3. `live == 0` → `REFUSE_NEVER_OUT` "原船没有出库"。
4. `gone` → `REFUSE_REMOVED` "原船已被入库、回收或系统移除，本保单不能理赔"。
5. `liveStored` → `REFUSE_STORED_AGAIN` "原船已被收回保管库或无主池"（兜底：钩子漏了也拒）。
6. `presence == UNKNOWN` → `REFUSE_UNKNOWN` "暂时无法确认原船状态，稍后再试"。
7. `presence == PRESENT` → `REFUSE_EXISTS` "原船仍在世界中"。
8. `sblk > ceil(blocks × INSURE_MAX_SELF_SALVAGE)`（新常量，默认 0.10）→ `REFUSE_SELF_SALVAGE` "原船有大量方块被自行拆走"。
9. `fblk < ceil(blocks × INSURE_MIN_OUTSIDER_FRACTION)`（新常量，默认 0.30）→ `REFUSE_NO_COMBAT` "没有原船被其他玩家击毁的记录"。
10. 否则 `ALLOW`。
两个常量都放 `ShipYardConfig`。

**E. 理赔流程（`insureClaim` 改写）**：去掉 `primaryBoundId` 取残骸和全部删船代码；收集输入 → 判定。任何 `REFUSE_*`（规则 1 除外）都只返回原因文案：不改保单任何字段、不消耗 `claimsLeft`、不动冷却。`ALLOW` 就沿用现有逻辑放出空仓船体、绑定、消耗保单、记冷却和审计。放出结果以 `FullShipIO.deployKeepItems` 的返回为准：返回 null 视为没放出，保单不消耗；如果它可能留下半条船（中途异常），审计一行、提示管理员，不自动重试。

**明确不做**：不改保费、有效期、次数；不赔 CBC 炮弹、TAOV 鱼雷等不经 `WeaponDestructionService` 造成的损伤，也不赔无主 AI 造成的损伤（见第 1、7 段）；不修 `store` 删船失败时的备份入库问题（另立卡）。

## 4 验收（不许删改）
`tools/ai/test_insurance_claim.py`（新）编译真实 `InsuranceClaimRule`、`InsuranceLineage`、`HullInsurancePolicy`（MC 类用桩，桩的 `CompoundTag.getUUID` 缺键要抛）。每条用例**断言具体的 Verdict 或保单字段**，不只断言"拒"；**交付时演示：去掉对应规则或追踪动作后，该用例失败**。
1. 投保后立刻理赔 → `REFUSE_STORED`。
2. 投保 → 出库 X → 入库（S2，重新绑定）→ 理赔 → `REFUSE_STORED`；保单 `sid==S2, live==0, gone==false`。
3. 接 2 → 再出库 Y → 理赔 → `REFUSE_EXISTS`；保单 `live==Y`。
4a. 接 3 → Y 被陌生玩家打碎 30% 方块、自己没拆、Y 消失（ABSENT）→ `ALLOW`。
4b. 同 4a，但外人只打碎 29% → `REFUSE_NO_COMBAT`。
4c. 同 4a，但自己又拆走 11% → `REFUSE_SELF_SALVAGE`。
5. 投保后上架 → 保单作废；理赔 → "没有有效保单"。
6. 出库 → 入库（S2）→ 上架 S2（卖给小号）→ 保单作废。
7. 过户给小号 → 保单作废。
8. 放弃到无主池 → 保单作废。
9. 出库后原船还在（加载或未加载都是 PRESENT）→ `REFUSE_EXISTS`。
10. 出库后自己拆光（ABSENT，`fblk=0`）→ `REFUSE_NO_COMBAT`。
11. `isOutsider`：本人开火、伙伴开火、本人另一条船、目标船自己、来源不明、**无主 AI 船（不在 `worldClaims`）** → 都不算；陌生玩家（徒手或在他自己的船上）→ 算。接 10：被这些"自己人"或无主 AI 打碎 100% → 仍 `REFUSE_NO_COMBAT`。
11a. 外人打 30% 后自己拆走 15% 再打空 → `REFUSE_SELF_SALVAGE`；外人打 30% 后自己只拆 5% → 不因自拆被拒（`ALLOW`）。
11b. 排障重放：`onModDeleted(旧 id)` 后同一处把 `live` 迁到新 id → 保单 `live==新 id, gone==false`，`fblk`/`sblk` 保留；新船还在 → `REFUSE_EXISTS`。
11c. P 为空、S 的主人是陌生玩家 → 算外人（表④）；**P 是陌生玩家、S 是无主 AI → 算外人（表④；用户 2026-10-15 定，原文「不算（表②先命中）」作废）**；P 为空、S 是无主 AI → 不算（表②）；P 是陌生玩家、S 是投保人自己的船 → 不算（表①）。
12. 出库后 `deleteShip` 钩子触发且没有重新绑定（模拟 DS 交换 / 回收进无主池 / 竞技场清船）→ `REFUSE_REMOVED`。
13. 离线回收进库主库 → 重新绑定 → `REFUSE_STORED`。
14. `presence=UNKNOWN` → `REFUSE_UNKNOWN`。
15. `gone=false` 但 `liveStored=true`（模拟钩子漏了）→ `REFUSE_STORED_AGAIN`。
16. 旧保单（缺 `sid` 等新键）→ `REFUSE_LEGACY`，保单已作废、只退一次费；再理赔 → "没有有效保单"。
17. 存读：5 个新键往返一致；旧 tag 读入为 null/0/false/0/0，不抛。
18. `ALLOW` 路径不调用任何删船方法（用桩记录 `deleteShip` 调用次数 = 0）。
19. 任何 `REFUSE_*`（规则 1 除外）后：保单所有字段、`claimsLeft`、冷却时间都和理赔前相同。
20. 监听器遇到过期保单的索引项：不计数，并把该索引项删除。
- 编译：Grok 4.6 本机 `compileJava --offline` 输出贴第 5 段。
- 游戏内（交实测，截聊天提示）：用例 1、3、10（自己拆光后理赔）、4a（被另一名非伙伴玩家用本模组炸弹/导弹击毁后理赔）、11 的无主 AI 一项（被 TAOV AI 击毁后理赔 → 拒）。

## 5 自检
- [x] 已推送，提交号：`ew06-insurance@d4df5fd`（基线改用当时的整合线头 `integrate-20261014@2702135`，不是卡头的 `b1008b4`；对整合线 `merge-tree` 无冲突）
- [x] 编译输出（Grok 4.6，`D:/5-ew06-insurance` detached `d4df5fdd898476702e2204eb596c34a74280b54d`，未动脏的 `D:/5`，未部署、未覆盖三包）
```
$env:GRADLE_USER_HOME='C:\Users\3k9s\.gradle'; $env:JAVA_TOOL_OPTIONS='-Xmx1024m'; .\gradlew.bat compileJava --offline
...
注: 有关详细信息, 请使用 -Xlint:unchecked 重新编译。
77 个警告
BUILD SUCCESSFUL in 43s
1 actionable task: 1 executed
```
`python tools/ai/test_insurance_claim.py`：
```
CASE 1 PASS
CASE 2 PASS
CASE 3 PASS
CASE 4a PASS
CASE 4b PASS
CASE 4c PASS
CASE 5 PASS
CASE 6 PASS
CASE 7 PASS
CASE 8 PASS
CASE 9 PASS
CASE 10 PASS
CASE 11 PASS
CASE 11a PASS
CASE 11b PASS
CASE 11c PASS
CASE 12 PASS
CASE 13 PASS
CASE 14 PASS
CASE 15 PASS
CASE 16 PASS
CASE 17 PASS
CASE 18 PASS
CASE 19 PASS
CASE 20 PASS
ALL PASS
demo 1: InsuranceClaimRule.java mutated -> case 1 FAIL (as required)
demo 2: InsuranceLineage.java mutated -> case 2 FAIL (as required)
demo 3: InsuranceClaimRule.java mutated -> case 3 FAIL (as required)
demo 4a: InsuranceLineage.java mutated -> case 4a FAIL (as required)
demo 4b: InsuranceClaimRule.java mutated -> case 4b FAIL (as required)
demo 4c: InsuranceClaimRule.java mutated -> case 4c FAIL (as required)
demo 5: InsuranceLineage.java mutated -> case 5 FAIL (as required)
demo 6: InsuranceLineage.java mutated -> case 6 FAIL (as required)
demo 7: InsuranceLineage.java mutated -> case 7 FAIL (as required)
demo 8: InsuranceLineage.java mutated -> case 8 FAIL (as required)
demo 9: InsuranceClaimRule.java mutated -> case 9 FAIL (as required)
demo 10: InsuranceClaimRule.java mutated -> case 10 FAIL (as required)
demo 11: InsuranceLineage.java mutated -> case 11 FAIL (as required)
demo 11a: InsuranceClaimRule.java mutated -> case 11a FAIL (as required)
demo 11b: InsuranceLineage.java mutated -> case 11b FAIL (as required)
demo 11c: InsuranceLineage.java mutated -> case 11c FAIL (as required)
demo 12: InsuranceLineage.java mutated -> case 12 FAIL (as required)
demo 13: InsuranceLineage.java mutated -> case 13 FAIL (as required)
demo 14: InsuranceClaimRule.java mutated -> case 14 FAIL (as required)
demo 15: InsuranceClaimRule.java mutated -> case 15 FAIL (as required)
demo 16: InsuranceClaimFlow.java mutated -> case 16 FAIL (as required)
demo 17: HullInsurancePolicy.java mutated -> case 17 FAIL (as required)
demo 18: InsuranceClaimFlow.java mutated -> case 18 FAIL (as required)
demo 19: InsuranceClaimFlow.java mutated -> case 19 FAIL (as required)
demo 20: InsuranceLineage.java mutated -> case 20 FAIL (as required)
demos 25/25: every case fails when its rule or tracking action is removed
```
- [x] 验收 1–20（含 4a/4b/4c、11a、11b、11c）通过数：25/25；反例演示 25/25（每条去掉规则/追踪后该用例失败）。Grok 4.6 本机复跑同上。
- [x] 只新增存档键（5 个：`sid` `live` `gone` `fblk` `sblk`）；旧档读入测试通过（用例 17，桩的 `getUUID` 缺键会抛）
- [x] 两个监听器（`InsuranceDamageListener`、`InsuranceSalvageListener`）是顶层类，只查一次索引，无 IO；拆方块监听器 LOWEST 且跳过已取消
- [x] 全部删船调用点：除 `VS2ShipOps` 自身外 19 处，全部是 `VS2ShipOps.deleteShip` / `deleteShipById`；`grep` 不经过它的删船为 0（`TaovAiBridge:280` 是传送，不是删船）
- [x] 无吞异常；`shipPresence` 失败打堆栈；事件处理无 IO、无全表扫描
- [x] 与整合线冲突文件：无

## 6 结果（执行者填）

**执行：Claude Opus 5.5 / 最高（本会话，2026-10-15）。分支 `ew06-insurance@d4df5fd`。未合整合线、未部署。** 编译与游戏验证待 Grok 4.6；代码终审待 Fable。

**改了什么**
- 存档：`HullInsurancePolicy` 加 5 个键；`load` 用 `hasUUID("sid")` 判断。
- 新顶层类：`InsuranceLineage`（追踪动作与外人判定，纯函数）、`InsuranceClaimRule` + `InsuranceClaimInput` + `InsuranceVerdict`（判定，纯函数）、`InsuranceClaimFlow`（理赔流程，世界与存档操作经 `Ports` 注入，**Ports 里没有删船能力**）、`InsuranceHooks`（服务端调用点与瞬态索引 `ShipYardSavedData.insuredLive`）、`InsuranceDamageListener`、`InsuranceSalvageListener`、`vs2.ShipPresence`。
- 调用点：`insureBuy`（onInsured）、`retrieve`（retrieved）、`store` 与 `reclaimWorldShipToOwnerVault` 进库主库（stored）、`listOnMarket` / `transferStored` / `abandonStored`（voidIfInsured，提示"该船保单已作废"）、`PhysAutoRemediation` 迁移 worldClaims 处（remapped）、`VS2ShipOps.deleteShip`（try 外先取 id；`lost` 与 `InsuranceHooks.onModDeleted` 共用；id 取不到打带堆栈的 warn）。
- `VS2ShipOps.shipPresence`：直接查 VS ship world 的 `getAllShips()`（含未加载），不走 `ensureIndex`；失败一律 UNKNOWN 并打堆栈。
- `insureClaim` 改写：删掉 `primaryBoundId` 取残骸和全部删船代码；拒赔只返回文案、不改保单/次数/冷却；`REFUSE_LEGACY` 先作废再退费；ALLOW 时先查世界绑定名额，放出以返回值为准。
- `ShipYardConfig`：`INSURE_MAX_SELF_SALVAGE=0.10`、`INSURE_MIN_OUTSIDER_FRACTION=0.30`。

**验证**：`python tools/ai/test_insurance_claim.py` → `ALL PASS`（25 个用例）+ `demos 25/25`。JDK 从 `RADAR_JAVAC`/`JAVA_HOME`/`PATH` 找，不写死路径。

**偏离卡面的地方（请终审定）**
1. 服务端胶水放在新类 `InsuranceHooks`，没塞进 `InsuranceLineage`：这样 `InsuranceLineage` 不依赖 `ShipYardSavedData`，测试能直接编译真实类。卡上写的 `InsuranceLineage.onModDeleted(server, id)` 对应 `InsuranceHooks.onModDeleted(server, id)`。
2. 放出中途抛异常（可能留下半条船）时**作废保单**，审计并提示联系管理员，不自动重试。卡上只写了"审计、提示管理员、不自动重试"，没说保单怎么办；不作废的话玩家可以反复点理赔，每次都可能留下半条船，所以选了安全一侧。
3. ALLOW 时如果世界绑定已满（`canBindMore` 为假），先拒并提示"保单未消耗"。原代码会顶替主绑定船（`replaceBound`），新规则理赔不碰旧船，只能先拒。
4. 验收 18 的"`deleteShip` 调用次数 = 0"：`InsuranceClaimFlow.Ports` 根本没有删船方法，测试改为断言 ALLOW 路径的调用序列**恰好**是 `liveStored → presence → canBind → deploy → bind → consume → audit`；反例是在 ALLOW 路径多插一步，用例失败。
5. 拆方块计数在 `insuredLive` 为空时直接返回，不做 `getShipManagingPos`，避免每次挖方块都查船。

**游戏内待验（交实测，截聊天提示）**：用例 1、3、10、4a（另一名非伙伴玩家用本模组炸弹/导弹击毁）、11 的无主 AI 一项。

2026-10-16 Grok 4.6：三包已覆盖 `03d7cca` SHA `B1915CB3…`。用例 1/3/10/4a/无主 AI **运行待验**（用户双端全退再进后测）。

## 7 风险与未知
- **只认本模组武器的损伤**：CBC 炮弹、TAOV 鱼雷等不经 `WeaponDestructionService` 的伤害现在不记账，被它们打沉的玩家船不赔。这是先保证不被刷的取舍，已告知用户；要扩大范围，另立卡订阅爆炸事件。
- **无主 AI 击沉不赔**（用户拍板）：被 TAOV 竞技场 AI、岛屿 AI 击沉的玩家船不赔，保险实际只保"被其他玩家打掉"。要改先立"AI 船归属表"卡。
- 残余风险：找小号（不是伙伴）打掉 30% 再理赔；用 Create 机械钻、活塞推走等不触发 `BreakEvent` 的方式拆方块，不计入 `sblk`。代价是每 2 天 1 次、保费 500–2000，可以接受。
- 系统路径（DS 交换、回收进无主池、竞技场清船）会让保单失效，玩家可能觉得冤；靠拒赔文案解释。排障重放已迁移，不会失效。
- VS 2.4 如果引入船体分裂（一条船变两条、换 id），会落进 `gone`/`ABSENT` 判定，到时要复查。
- `store` 删船失败时会把蓝图备份入库、原船留在世界，这本身就是刷船口子，不在本卡范围，记进积压清单。

## 8 审查结论（终审填）

**审卡 2026-10-15 Opus 5.5：驳回**（无交付分支，本次只审卡；详见 [审卡记录](../reviews/2026-10-15-ew-card-review.md)）。照这张卡实现，10 条验收全过也照样能刷船：
1. **阻断**：船换 id 的路径会被当成"已击毁"。投保 → 出库 X → 再入库（`store:690` 生成新 sid，source=X）→ 再出库 Y → 理赔：规则 2–5 都不命中，规则 6 放行，Y 还在又白得一条。上架卖给小号、离线回收、`PhysAutoRemediation` 排障重放、`DsRtbExchange` 都会换 id。修法：船被删时，如果是保单上的 live，就把 `ShipLostReason` 写进保单新键；规则 6 只在 SUNK 时放行，其余一律拒。要写进保单，因为 Ledger 只在内存里。补"入库再出库""卖给小号""排障重放"三条拒、"击沉"一条放行。
2. 高：第 2 段写错了，`buy`（`:1004`）是直接在世界里放出、不绑定，不进买家库。验收 3 测的是不存在的路径。
3. 高：`ALLOW_WRECK` 可以先拆下炮再理赔，按冻结蓝图白得完整船体。**审查者定（用户授权）**：删掉 ALLOW_WRECK，原船还在就拒。只赔"被别人击沉"：沉没时往保单写入原因、攻击方、`damageRatio`，必须同时满足 SUNK、攻击方（船主或开火玩家）不是投保人、damageRatio≥0.3。这样也能挡住"先拆再自沉"。
4. 高：现在是先放出后删除，删除失败只记审计（`:1114/:1159`），原船和新船体都在 = 刷船。改成先删后放；删除失败就拒赔、保单不消耗；放出失败时保单记"待放"，下次补发。
5. 中：VS 查询失败时返回空表，会被当成"船没了"直接放行。规则输入要区分"存在 / 不存在 / 失败"，失败就拒。
6. 中：验收 4 实际会被规则 3 先拒，"去掉规则 5 就失败"的演示做不出来，要重新对一遍每条用例由哪条规则负责。低：旧档用 `hasUUID("sid")` 判断，测试桩缺键时要抛；退保费要先作废保单再退。

**改卡 2026-10-15（v2）**：用户指示由审卡会话（Opus 5.5）按上面 1–6 重写第 1–5、7 段。第 3 条的决定改了一处：核对代码发现玩家船被打沉不会产生 SUNK（SUNK 只给 TAOV AI 船用，见第 2 段），所以把"只赔 SUNK"换成"船已不在 + 本模组没删过它 + 外人打碎 ≥30% 方块"。第 4 条随 ALLOW_WRECK 一起删掉了：理赔不再删船。因为 v2 是本会话写的，审卡复审要换另一个会话（B 档或 Fable）做，复审通过后才能开工。

**复审 2026-10-15 Fable 5.1：修后开工**（[复审记录](../reviews/2026-10-15-ew-card-rereview-fable.md)）。第 2 段行号全部属实；v2 方向正确（默认拒、理赔不删船）。但两条高危仍能刷：① 外人打 30% 后自己拆 70% 留着、再把船打空 → ABSENT → 全额赔；要加 `sblk`（自己人拆走方块数，订阅 BreakEvent）和 `REFUSE_SELF_SALVAGE`（默认 10%）。② "AI 船一律算外人"让玩家用自己的伴随船/僚机/AI 炮击刷 `fblk`；取安全修法：不在 `worldClaims` 里的无主 AI **不算**外人，代价是被 TAOV/岛屿 AI 击沉不赔——**用户 2026-10-15 已拍板：取安全修法，无主 AI 不算外人**；被 TAOV/岛屿 AI 击沉不赔，写进第 1 段玩家可见结果和第 7 段；要保 AI 击沉另立"AI 船归属表"卡。中：排障重放处一行代码把 `live` 迁到新 id；验收 4 拆成 4a/4b/4c（记录第 4 条是复审者笔误已撤回，卡第 2 段 `AiCombatMass` 那句属实）。低 3 条见记录。改完复审只看第 3、4 段。

**改卡 2026-10-15（v3，作者 Opus 5.5）**：Fable 复审 1–8 全部落进第 1、2、3、4、5、7 段：加 `sblk` 和 `REFUSE_SELF_SALVAGE`（BreakEvent，默认 10%）；无主 AI 不算外人（用户拍板，写进第 1、7 段）；排障重放处迁移 `live`；验收 4 拆成 4a/4b/4c，加 11a、11b、19、20；监听器清理过期索引；`REFUSE_*` 不改保单；放出失败以返回值为准。删船钩子定死在 `VS2ShipOps.deleteShip` 里紧挨 `ShipDamageEvents.lost` 的那一处，不挂 Ledger，因为 Ledger 会因溢出或过滤丢记录。请复审者看第 3、4 段。

**返修复审 2026-10-15 Fable 5.1：通过，可开工**（[复审记录](../reviews/2026-10-15-ew-card-rereview-fable.md) 返修段）。复审 1–8 全部落实，删船钩子定在 `deleteShip` 内不挂 Ledger 的理由成立。开工前把三条备注落进第 3 段、一条补验收：① 外人判定写成明确四行（子句与总结句现在不一致；推荐"S 的主人是陌生玩家 → 算外人，无论 P"），验收加 11c；② 拆方块监听器用 LOWEST 优先级并跳过已取消事件；③ `deleteShip` 在 try 外先取 id，钩子和 `lost` 共用。代码终审仍由 Fable 做。

**落卡 2026-10-15（作者 Opus 5.5）**：Fable 返修复审的开工前三条已写进第 3 段：外人判定改成四行表，按推荐"S 的主人是陌生玩家就算外人，不管 P"；拆方块监听器用 LOWEST 优先级并跳过已取消的事件；`deleteShip` 在 try 外先取 id，钩子和 `lost` 共用。验收加了 11c。只补了复审点名的内容，不改其他设计。可以开工。

**代码终审 2026-10-15 Fable 5.1：通过（代码层），可合**（[审查记录](../reviews/2026-10-15-ew06-code-review-fable.md)）。第 3 段 A–E 与两个监听器逐条对上；本地复跑 25 用例 PASS、`demos 25/25`，测试编译真实类；对整合线现头 `2702135` 无冲突。第 6 段 5 处偏离全部接受（胶水放 `InsuranceHooks`、放出异常作废保单、名额满先拒不消耗、验收 18 改成七步调用序列、索引空时不查船）。合并后游戏内验 1/3/10/4a/无主 AI。**建议交用户定**：外人判定表②排在④前，而 `ShipDamageEvents.attackerShip` 取的是攻击者所在的船——陌生玩家开着没认领的手搭飞机来炸，会被记成"无主 AI"不累计 `fblk`，4a 多半撞上 `REFUSE_NO_COMBAT`。这是按卡（11c）实现的，不是执行者的错；若要改，②改成"P 为空且 S 无主才不算"，`isOutsider` 两行 + 11c 一条断言反过来，安全性不变。


**用户拍板 2026-10-15：表②改成「没有攻击玩家、且攻击船无主才不算」**。已写进第 3 段表②与验收 11c（用户批准的验收修订）。执行者改：`InsuranceLineage.isOutsider` 的②加 `attacker == null` 条件（陌生玩家在无主船上开火落到④）；`test_insurance_claim.py` 的 11c 那条断言反过来，并加「P 为空、S 无主 → 不算」一条；反例演示照旧。改完推送，Fable 只看这两处，然后可合。真 AI（P 为空）仍不算外人，安全性不变。

**复核 2026-10-15 Fable 5.1：通过，可合**（`ew06-insurance@4ec0b78`）。`InsuranceLineage.isOutsider` 的②改为 `attacker == null && attackerShip != 0L && shipOwner == null`，与第 3 段表②一字对应；11c 用例改成 r2（陌生玩家、无主船）为真、新增 r4（无玩家、无主船）为假，反例突变同步改成新语句。本地复跑 `ALL PASS`、`demos 25/25`；对整合线现头无冲突。合并后游戏内验 1/3/10/4a/无主 AI。
