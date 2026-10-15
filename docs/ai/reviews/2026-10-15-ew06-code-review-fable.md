# EW-06 代码终审（Fable 5.1，2026-10-15）

交付物：`ew06-insurance@d4df5fd`（1 个提交，叠在整合线 `2702135` 上）；执行者 Claude Opus 5.5（卡头一致）。审查按 [REVIEW](../REVIEW.md) 六步。

## 结论：通过（代码层），可合；游戏项待 Grok 验
- 对整合线现头 `2702135` 的 `merge-tree` 0 冲突（审查者复跑）。
- 本地复跑 `python tools/ai/test_insurance_claim.py`：25 用例 PASS，`demos 25/25`（每条用例去掉对应规则或追踪动作都失败）。编译的是真实 `InsuranceClaimRule / InsuranceClaimInput / InsuranceVerdict / InsuranceClaimFlow / InsuranceLineage / HullInsurancePolicy`。
- 第 6 段 5 处偏离全部接受（见下）。
- 合并后游戏内仍要验：用例 1、3、10、4a（另一名非伙伴玩家用本模组炸弹击毁）、11 的无主 AI 一项。4a 之前先看下面"建议"那条，否则 4a 很可能验出 `REFUSE_NO_COMBAT`。

## 逐条核对第 3 段
- **A 存档**：5 个键，`load` 用 `hasUUID("sid")`；旧档缺省 null/0/false/0/0。✓
- **B 追踪**：`insureBuy→onInsured`、`retrieve→retrieved`（要求 `storageId.equals(pol.storageId)`）、`store`/离线回收进库主库→`stored`（记录写入后，重新绑定抵消 gone）、`listOnMarket/transferStored/abandonStored→voidIfInsured`（作废不退费、审计、提示）、`PhysAutoRemediation` 迁移处→`remapped`（累计数保留）、`VS2ShipOps.deleteShip`：try 外先取 id，`lost` 与 `onModDeleted` 共用，id≤0 打带堆栈 warn，钩子异常只记 error 不打断删船调用方；`deleteShipById` 走同一个 `deleteShip`。✓
- **外人判定** `InsuranceLineage.isOutsider`：四行表顺序与卡一致（①自己人/目标船自己 → ②攻击船无主 → ③来源不明 → ④外人）。✓（见建议）
- **C 船在不在** `VS2ShipOps.shipPresence`：直接反射 `getAllShips()`，不走 `ensureIndex`；VS 不在/ship world 空/异常 → UNKNOWN 并打堆栈。✓
- **D 判定** `InsuranceClaimRule.judge`：10 条顺序与卡一字不差；`needsPresence` 在前五条已拒时跳过 VS 全表查询，不改结果。两常量在 `ShipYardConfig`。✓
- **E 流程** `InsuranceClaimFlow.run`：`REFUSE_LEGACY` 先 `voidPolicy` 再退费再审计；其余拒赔只返回文案，不动保单/次数/冷却（`insureClaim` 里只在 ALLOW 的 `consumePolicy` 才写 `claimsLeft/lastActionMs`）；`Ports` 没有删船方法，旧的 `primaryBoundId` 取残骸与伴随船删除代码整段删除；放出以 `deployHull` 返回值为准，0 不消耗。✓
- **监听器**：`InsuranceDamageListener` 只收 `BLOCKS`，查一次 `insuredLive`，`track()` 发现保单失效/`live` 不符就删索引；`InsuranceSalvageListener` LOWEST 优先级、已取消不计、`insuredLive` 为空直接返回（偏离 5）。✓ `rebuildIndex` 在 `ShipYardSavedData.load` 末尾。✓

## 5 处偏离：全部接受
1. 胶水放 `InsuranceHooks`、`InsuranceLineage` 保持纯函数——比卡写的更利于测试，调用点一个不少。
2. 放出中途异常作废保单——安全一侧，卡没说保单怎么办，这个选择对。
3. 绑定名额满先拒且不消耗——旧代码顶替主绑定船在新规则下等于删船，拒是对的。
4. 验收 18 改成断言 ALLOW 路径调用序列恰好是七步——`Ports` 根本没有删船能力，比"调用次数 0"更强。
5. `insuredLive` 为空不查船——省掉每次挖方块的反射。

## 建议（不阻塞合并，交用户定）
外人判定表②"攻击船不在 `worldClaims` 就不算外人"排在④之前，而 `ShipDamageEvents.attackerShip` 取的是**攻击者所在/发射的船**。于是一个陌生玩家开着一架没在船坞认领过的手搭飞机来炸船，`attackerShipId` 是那架无主飞机，命中②，记成"无主 AI"，`fblk` 不累计，理赔 `REFUSE_NO_COMBAT`。整合包里玩家自己搭的飞机大多没认领，4a 的游戏验证多半会撞上这条。这是按卡实现的（卡 11c 明写"P 陌生 + S 无主 → 不算"），不是执行者的错。若要让"陌生玩家在无主船上开火"算外人，把②改成"P 为空且 S 无主才不算"即可：真 AI（P 为空）仍不算；陌生玩家算。安全性不变——被赔的前提仍是原船真的被打掉 30% 且已不在世界，小号自炸只是用一条真船换一具空仓船体，没有复制。改不改由用户定；改的话 11c 的一条断言反过来，`isOutsider` 改两行，加一条用例。

## 小记（不要求改）
- `sidStored`/`liveStored` 每次理赔扫全部玩家库与无主池，理赔频率低，可接受。
- 每次拒赔打一行 INFO（含 verdict 与五个字段），排障够用、不刷屏。
- 商店售出的记录是否沿用 `storageId` 未核；无论如何保单在上架时已作废，不影响结论。
