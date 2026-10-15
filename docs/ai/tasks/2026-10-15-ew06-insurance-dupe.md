# EW-06 保险刷船热修

> 给执行者：经济漏洞，按最高强度做。第 3 段规则定死；第 4 段每条刷法都要有一个会失败的测试。
> 零返工一次通过 +10；漏掉一条刷法被终审抓到，按驳回 −5。

- 状态：草稿 v2（2026-10-15 按审卡意见重写；待另一会话复审卡后开工）
- 来源：[PL-001](../plans/PL-001-review-20261015.md) #6（热修，独立于 A 线）
- 执行：Claude Opus 5.5 / 最高；编译与游戏验证：Grok 4.6 / xhigh（本机跑并贴输出）
- 准入：执行者能推送 GitHub；编译者能在 D:/5 `compileJava --offline`
- 审查：审卡复审由另一 B 档会话或 Claude Fable 5.1 做（不能是写 v2 的会话）；代码终审 Claude Fable 5.1 / 最高（经济）；都不是执行会话
- 基线：`integrate-20261014@b1008b4`｜分支名：`ew06-insurance`
- 部署：本卡不部署；终审通过后合整合线，随下一次 EW-02 式部署
- 相关技术卡：已查，无（本卡完成后建 TK：保险/经济刷船）
- 不许碰：支票扣款逻辑、市场价格规则、`StoredShipRecord`/`AircraftBlueprint` 已有存档键（只许新增键）、`combat/` 包内的伤害计算（只订阅 `ShipDamageEvent`）、网络包

## 1 目标与玩家可见结果
保险只赔一种情况：投保的那条船**被别人打掉了，而且在世界里已经不存在**。其余情况一律拒赔：原船还在（保管库、市场、无主池、别人手里、世界里，加载或未加载都算）、被系统收走、自己拆掉、自己人打掉、查不清楚。
看得见：理赔被拒时，聊天栏提示具体原因（第 3 段 E 的原因文案）；赔付时只放出一条空仓船体，**不删任何船**。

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
- G4 返修分支 `g4-a11-rework` 做过部分修复，审查指出仍可经市场/转让刷——不要从那里搬代码。

## 3 设计（定死）
**A. 存档**：`HullInsurancePolicy` 新增 4 个键，旧档缺省为 null/0/false/0：
- `sid`（UUID）：现在追踪的保管记录 storageId；
- `live`（long）：现在追踪的世界船 id，不在世界上时为 0；
- `gone`（boolean）：追踪的船被本模组删掉，而且没有被重新绑定；
- `fblk`（int）：追踪的船被外人打碎的方块累计数。
`load` 先用 `hasUUID("sid")` 判断再读（真实 MC 的 `getUUID` 缺键会抛）。

**B. 追踪（新顶层类 `shipyard.InsuranceLineage`，只在服务端线程调用）**。每个操作只改保单字段，并维护 `ShipYardSavedData` 里的瞬态索引 `Map<Long, UUID> insuredLive`（live → 投保人；`load` 时重建，不存盘）：
| 时机（调用点） | 条件 | 动作 |
|---|---|---|
| `insureBuy` 成功 | — | `sid=rec.storageId, live=0, gone=false, fblk=0` |
| `retrieve` 放出成功后 | `vault.insurance` 存在且 `sid == rec.storageId` | `live=newId, sid=null, gone=false, fblk=0` |
| `VS2ShipOps.deleteShip` 删除成功后（新加一行钩子） | `insuredLive` 里有这个 id | `gone=true`（`live` 不清，留作审计） |
| `store` 入库记录写入后 | 库主的保单 `live == shipId` | `sid=rec.storageId, live=0, gone=false, fblk=0`（重新绑定，抵消上一行的 gone） |
| `reclaimWorldShipToOwnerVault` 进了**库主库**后 | 库主的保单 `live == id` | 同 store |
| `listOnMarket` / `transferStored` / `abandonStored` | 动到的记录 `storageId == sid` | 保单作废（`prof.insurance=null`），不退费，提示"该船保单已作废"，审计一行 |
| `ShipDamageEvent`（新顶层类 `shipyard.InsuranceDamageListener` 订阅） | `kind==BLOCKS` 且 `targetShipId` 在 `insuredLive` 里，攻击方是外人 | `fblk += round(amount)`，`setDirty` |
- 其余删船路径（排障重放、DS 交换、回收进无主池、竞技场清船等）**不重新绑定**，靠 `gone=true` 拒赔。宁可让玩家这张保单失效，也不赔错。
- **外人判定**（`InsuranceLineage.isOutsider`，纯函数）：自己人 = 投保人 H ∪ `H.partners` ∪ partners 里含 H 的库主。攻击玩家 P 不为空且属于自己人 → 不算；攻击船 S≠0 且 `worldClaims[S]` 属于自己人 → 不算（包括 S 就是目标船自己）；P 为空且 S=0 → 来源不明，不算。其余都算外人（AI 船没有 worldClaims，算外人）。
- 事件处理每次只查一次索引，不扫全部玩家，不做 IO；查到后再核对 `prof.insurance` 有效且 `live == targetShipId`（索引只用来加速，保单作废、消耗、过期时顺手移除）。

**C. 船在不在（新顶层枚举 `vs2.ShipPresence {PRESENT, ABSENT, UNKNOWN}`）**：`VS2ShipOps.shipPresence(MinecraftServer, long)` 直接查 VS 的全部船表（不用 `ensureIndex` 缓存，含未加载的船）。VS 不在、拿不到 ship world、任何异常 → `UNKNOWN`，并打一行带堆栈的 warn。

**D. 理赔判定（新顶层类 `shipyard.InsuranceClaimRule`，纯函数）**。输入是 `InsuranceClaimInput`（顶层 record）：保单 4 个新字段 + `blocks`，`sidStored`（任何玩家库/上架里有 `storageId==sid`），`liveStored`（任何玩家库、上架、无主池里有 `blueprint.sourceShipId==live`），`presence`。输出 `InsuranceVerdict`（顶层枚举），按顺序判定，命中即返回：
1. 旧保单（sid、live 都为空/0，且 gone=false、fblk=0）→ `REFUSE_LEGACY`：调用方**先作废保单、setDirty，再退 `premium`**，审计一行。
2. `sidStored` → `REFUSE_STORED` "原船仍在保管库或市场"。
3. `live == 0` → `REFUSE_NEVER_OUT` "原船没有出库"。
4. `gone` → `REFUSE_REMOVED` "原船已被入库、回收或系统移除，本保单不能理赔"。
5. `liveStored` → `REFUSE_STORED_AGAIN` "原船已被收回保管库或无主池"（兜底：钩子漏了也拒）。
6. `presence == UNKNOWN` → `REFUSE_UNKNOWN` "暂时无法确认原船状态，稍后再试"。
7. `presence == PRESENT` → `REFUSE_EXISTS` "原船仍在世界中"。
8. `fblk < ceil(blocks × INSURE_MIN_OUTSIDER_FRACTION)`（新常量，默认 0.30，放 `ShipYardConfig`）→ `REFUSE_NO_COMBAT` "没有原船被他人击毁的记录"。
9. 否则 `ALLOW`。

**E. 理赔流程（`insureClaim` 改写）**：去掉 `primaryBoundId` 取残骸和全部删船代码；收集输入 → 判定；拒赔就返回原因文案（不消耗保单、不动冷却）；`ALLOW` 就沿用现有逻辑放出空仓船体、绑定、消耗保单、记冷却和审计。放出失败：保单不消耗。

**明确不做**：不改保费、有效期、次数；不赔 CBC 炮弹、TAOV 鱼雷等不经 `WeaponDestructionService` 造成的损伤（见第 7 段）；不修 `store` 删船失败时的备份入库问题（另立卡）。

## 4 验收（不许删改）
`tools/ai/test_insurance_claim.py`（新）编译真实 `InsuranceClaimRule`、`InsuranceLineage`、`HullInsurancePolicy`（MC 类用桩，桩的 `CompoundTag.getUUID` 缺键要抛）。每条用例**断言具体的 Verdict 或保单字段**，不只断言"拒"；**交付时演示：去掉对应规则或追踪动作后，该用例失败**。
1. 投保后立刻理赔 → `REFUSE_STORED`。
2. 投保 → 出库 X → 入库（S2，重新绑定）→ 理赔 → `REFUSE_STORED`；保单 `sid==S2, live==0, gone==false`。
3. 接 2 → 再出库 Y → 理赔 → `REFUSE_EXISTS`；保单 `live==Y`。
4. 接 3 → Y 被 AI 船打碎 ≥30% 方块后消失（ABSENT）→ `ALLOW`。
5. 投保后上架 → 保单作废；理赔 → "没有有效保单"。
6. 出库 → 入库（S2）→ 上架 S2（卖给小号）→ 保单作废。
7. 过户给小号 → 保单作废。
8. 放弃到无主池 → 保单作废。
9. 出库后原船还在（加载或未加载都是 PRESENT）→ `REFUSE_EXISTS`。
10. 出库后自己拆光（ABSENT，`fblk=0`）→ `REFUSE_NO_COMBAT`。
11. `isOutsider`：本人开火、伙伴开火、本人另一条船、目标船自己、来源不明 → 都不算；AI 船、陌生玩家 → 算。接 10：被这些"自己人"打碎 100% → 仍 `REFUSE_NO_COMBAT`。
12. 出库后 `deleteShip` 钩子触发且没有重新绑定（模拟排障重放 / DS 交换 / 回收进无主池）→ `REFUSE_REMOVED`。
13. 离线回收进库主库 → 重新绑定 → `REFUSE_STORED`。
14. `presence=UNKNOWN` → `REFUSE_UNKNOWN`。
15. `gone=false` 但 `liveStored=true`（模拟钩子漏了）→ `REFUSE_STORED_AGAIN`。
16. 旧保单（缺 `sid` 等新键）→ `REFUSE_LEGACY`，保单已作废、只退一次费；再理赔 → "没有有效保单"。
17. 存读：4 个新键往返一致；旧 tag 读入为 null/0/false/0，不抛。
18. `ALLOW` 路径不调用任何删船方法（用桩记录 `deleteShip` 调用次数 = 0）。
- 编译：Grok 4.6 本机 `compileJava --offline` 输出贴第 5 段。
- 游戏内（交实测，截聊天提示）：用例 1、3、10（自己拆光后理赔）、4（被 AI 或另一名非伙伴玩家用本模组炸弹/导弹击毁后理赔）。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 编译输出（Grok 4.6 贴）
- [ ] 验收 1–18 通过数；每条去掉规则/追踪后失败的输出
- [ ] 只新增存档键；旧档读入测试通过
- [ ] 全部删船调用点列表（grep 输出），确认都经过 `VS2ShipOps.deleteShip`
- [ ] 无吞异常；`shipPresence` 失败打堆栈；事件处理无 IO、无全表扫描
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）

## 6 结果（执行者填）

## 7 风险与未知
- **只认本模组武器的损伤**：CBC 炮弹、TAOV 鱼雷等不经 `WeaponDestructionService` 的伤害现在不记账，被它们打沉的玩家船不赔。这是先保证不被刷的取舍，已告知用户；要扩大范围，另立卡订阅爆炸事件。
- 残余风险：找小号（不是伙伴）打掉 30% 再理赔，或者别人打掉 30% 后用第三方模组拆船再理赔。代价是每 2 天 1 次、保费 500–2000，可以接受。
- 系统路径（排障重放、DS 交换、回收进无主池）会让保单失效，玩家可能觉得冤；靠拒赔文案解释。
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
