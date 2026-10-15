# EW-06 保险刷船热修

> 给执行者：经济漏洞，按最高强度做。第 3 段规则定死；第 4 段每条刷法都要有一个会失败的测试。
> 零返工一次通过 +10；漏掉一条刷法被终审抓到，按驳回 −5。

- 状态：驳回（审卡）——重写第 3、4 段后复审
- 来源：[PL-001](../plans/PL-001-review-20261015.md) #6（热修，独立于 A 线）
- 执行：Claude Opus 5.5 / 最高；编译与游戏验证：Grok 4.6 / xhigh（本机跑并贴输出）
- 准入：执行者能推送 GitHub；编译者能在 D:/5 `compileJava --offline`
- 审查：Claude Fable 5.1 / 最高（终审，经济）；不是本卡作者会话
- 基线：`integrate-20261014@b1008b4`｜分支名：`ew06-insurance`
- 部署：本卡不部署；终审通过后合整合线，随下一次 EW-02 式部署
- 相关技术卡：已查，无（本卡完成后建 TK：保险/经济刷船）
- 不许碰：支票扣款逻辑、市场价格规则、`StoredShipRecord`/`AircraftBlueprint` 已有存档键（只许新增键）

## 1 目标
保险只能赔"投保的那条船在世界里真的没了"这一种情况。任何"原船还在（保管库、市场、无主池、别人手里、世界里）"都拒赔。

## 2 已证事实（`integrate-20261014`）
- `ShipYardOps.insureBuy`（1021）：从保管库选 `storageId` 投保，但 `HullInsurancePolicy`（`HullInsurancePolicy.java`）**不存 storageId**，只存名字与冻结蓝图。
- `insureClaim`（1080）：完全不看原船在哪。**投保后立刻理赔 → 原船仍在库里，又白得一条空仓船体。**
- 残骸取 `prof.primaryBoundId()`（1101），与投保的船无关：名下有别的绑定船时，**那条无关的船会被当残骸删掉**。
- 出库 `retrieve`（726）：新船 id 写入 `addBound`；重新入库 `store`（598）每次生成新 `storageId`（`UUID.randomUUID()`，约 691）——所以"原船回库"不能按 storageId 追踪。
- 捕获时 `FullShipIO.java:148` 写 `bp.sourceShipId = 船 id`，存档键 `srcShip`——可按它查"这条船是否被收进了某个库/池"。
- 上架 = `StoredShipRecord.listed=true` 仍在卖家库里；成交后进买家库（`buy` 966）；转让 `transferStored`（876）；放弃 `abandonStored`（801）进无主池；自动回收 `reclaimWorldShip*`（1239/1301）。
- G4 返修分支 `g4-a11-rework` 做过部分修复，审查指出仍可经市场/转让/无绑定船刷——**不要从那里搬代码**，按本卡规则重写。

## 3 设计（定死）
**存档**：`HullInsurancePolicy` 新增两个键，旧档缺省为 0/null：
- `sid`（UUID，投保时的 storageId）
- `live`（long，该 storageId 出库后的船 id；未出库为 0）

**投保**：`insureBuy` 写 `pol.storageId = rec.storageId`。

**出库**：`retrieve` 成功后，若 `vault.insurance != null && rec.storageId.equals(vault.insurance.storageId)`，写 `vault.insurance.liveShipId = newId`（保单在库主名下，出库者可能是共享伙伴）。

**理赔判定**——新顶层类 `shipyard.InsuranceClaimRule`，纯函数，输入是下面这些查询结果，输出 `ALLOW_DESTROYED` / `ALLOW_WRECK(id)` / `REFUSE(原因)`：
1. `pol.storageId == null` → 拒，原因"旧保单无法核对原船，已退保费"（调用方退 `premium` 并作废保单，审计一行）。
2. 任何玩家库里仍有 `storageId == pol.storageId` 的记录（含已上架）→ 拒"原船仍在保管库/市场"。
3. `pol.liveShipId == 0` → 拒"原船从未出库"。
4. 任何玩家库、任何上架、无主池里有 `blueprint.sourceShipId == pol.liveShipId` 的记录 → 拒"原船已被收回库/池"。
5. VS 里仍有 `liveShipId` 这条船：
   - 未加载 → 拒（沿用现有提示）；
   - `worldClaims.get(liveShipId)` 不是本人 → 拒"原船归属已变"；
   - 是本人 → `ALLOW_WRECK(liveShipId)`：删它（沿用现有删船+伴生船逻辑），放出新船体。
6. VS 里已无这条船 → `ALLOW_DESTROYED`：只放出新船体，**不删任何别的船**。
- 删掉现有 `primaryBoundId()` 取残骸的逻辑。

**转让与放弃**：`transferStored`、`abandonStored`、`listOnMarket` 动到投保的 storageId 时作废保单（不退费，提示"该船保单已作废"）。规则 2/4 已能兜底，这里是让玩家得到明确提示。

## 4 验收（不许删改）
`tools/ai/test_insurance_claim.py`（新）编译真实 `InsuranceClaimRule` 与 `HullInsurancePolicy`，每条刷法一个用例，**交付时演示：去掉对应规则后该用例失败**：
1. 投保后立刻理赔（原船在库）→ 拒。
2. 投保后上架（未成交）→ 拒。
3. 上架卖给小号（买家库里有 sourceShipId 记录）→ 拒。
4. 转给小号、小号出库 → 拒（规则 5 归属已变）。
5. 出库后再入库（新 storageId，但 sourceShipId 命中）→ 拒。
6. 出库后放弃到无主池 → 拒。
7. 名下另有绑定船、原船被击毁消失 → 允许，**不删那条无关船**。
8. 原船在世界里且归本人 → 允许并删原船。
9. 旧档保单（无 sid）→ 拒并退保费、作废。
10. `HullInsurancePolicy` 存读：新键往返；旧 tag 读入为 0/null 不抛。
- 编译：Grok 4.6 本机 `compileJava --offline` 输出贴第 5 段。
- 游戏内（交实测）：用例 1、3、5、7 各实测一次，截聊天提示。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 编译输出（Grok 4.6 贴）
- [ ] 验收 1–10 通过数；每条去规则后失败的输出
- [ ] 只新增存档键；旧档读入测试通过
- [ ] 无吞异常；删船失败沿用现有审计
- [ ] 与整合线冲突文件

## 6 结果（执行者填）

## 7 风险与未知
- 共享伙伴代库主出库的路径要覆盖（保单在库主名下）。
- 自动回收到库主保管库（`reclaimWorldShipToOwnerVault`）由规则 4 兜底，需确认它走 FullShipIO 捕获、`sourceShipId` 有值。

## 8 审查结论（终审填）

**审卡 2026-10-15 Opus 5.5：驳回**（无交付分支，本次只审卡；详见 [审卡记录](../reviews/2026-10-15-ew-card-review.md)）。照这张卡实现，10 条验收全过也照样能刷船：
1. **阻断**：船换 id 的路径会被当成"已击毁"。投保 → 出库 X → 再入库（`store:690` 生成新 sid，source=X）→ 再出库 Y → 理赔：规则 2–5 都不命中，规则 6 放行，Y 还在又白得一条。上架卖给小号、离线回收、`PhysAutoRemediation` 排障重放、`DsRtbExchange` 都会换 id。修法：船被删时，如果是保单上的 live，就把 `ShipLostReason` 写进保单新键；规则 6 只在 SUNK 时放行，其余一律拒。要写进保单，因为 Ledger 只在内存里。补"入库再出库""卖给小号""排障重放"三条拒、"击沉"一条放行。
2. 高：第 2 段写错了，`buy`（`:1004`）是直接在世界里放出、不绑定，不进买家库。验收 3 测的是不存在的路径。
3. 高：`ALLOW_WRECK` 可以先拆下炮再理赔，按冻结蓝图白得完整船体。**审查者定（用户授权）**：删掉 ALLOW_WRECK，原船还在就拒。只赔"被别人击沉"：沉没时往保单写入原因、攻击方、`damageRatio`，必须同时满足 SUNK、攻击方（船主或开火玩家）不是投保人、damageRatio≥0.3。这样也能挡住"先拆再自沉"。
4. 高：现在是先放出后删除，删除失败只记审计（`:1114/:1159`），原船和新船体都在 = 刷船。改成先删后放；删除失败就拒赔、保单不消耗；放出失败时保单记"待放"，下次补发。
5. 中：VS 查询失败时返回空表，会被当成"船没了"直接放行。规则输入要区分"存在 / 不存在 / 失败"，失败就拒。
6. 中：验收 4 实际会被规则 3 先拒，"去掉规则 5 就失败"的演示做不出来，要重新对一遍每条用例由哪条规则负责。低：旧档用 `hasUUID("sid")` 判断，测试桩缺键时要抛；退保费要先作废保单再退。
