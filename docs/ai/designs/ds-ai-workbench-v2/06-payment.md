# 06 工坊 V2 支付、退款与伴随船：架构与细则

- 作者：Claude（2026-10-14），用户已决定**做支付**（[D1](../../tasks/archive/2026-10-14-cr-d1-workbench-economy.md)）。本文**取代** 01 §7“不碰经济”及分支上 `DsPaymentJournal` / `DsSpawnReceipt` / 自动退款的做法；与 01–05 冲突处以本文为准。
- 依据代码：分支 `fix/ds-review-20261014`(1c413a9) 的 `deadlystrike/DsSpawnQuote`、`DsRtbExchange`、`DsCompanionGroup`、`v2/DsPaymentJournal`、`v2/DsDeploymentLedger`；main 的 `shipyard/ChequeCurrency`、`BlueprintImportOps.pay`、`TaovHarborPriceLookup`、`BlueprintImportScan`。

## 1. 核心原则：一次调用、一份权威、钱只在当场动

1. **单 tick 事务**：校验 → 扣券 → 生成主船与伴随船 → 绑定，全部在服务端主线程**同一次**包处理（`enqueueWork`）里完成。Minecraft 只在 tick 之间自动存档，同一次调用中的扣券与生成要么一起落盘、要么一起随崩溃回滚。由此不存在“扣了钱没船”“有船又退款”的中间态。
2. **唯一权威在世界存档**：支付记录放 `SavedData`（随世界保存），不再写世界目录外的 properties/txt。船、玩家背包、记录在同一批存档点落盘。
3. **钱只在支付调用里动**：调用返回后，任何自动流程（登录、重启、tick 恢复）都**不再扣款或退款**。之后的异常只能“保留船、继续绑定”或交管理员处理。
4. **世界里的船是事实**：记录只用于去重、审计、未完成绑定的续接和管理员处置；判断“有没有船”以 VS 船表 + 船内标记方块为准（沿用现有 `stamp/markerMatches`）。

## 2. 组件

| 组件（顶层类） | 职责 |
|---|---|
| `DsQuoteService` | 生成报价：校验蓝图、计价、发 `quoteId`。报价只在内存（`Map<UUID 玩家, DsQuote>`），停服/下线清空；丢了只需重新报价，不涉及钱 |
| `DsPaymentService` | 唯一的支付入口 `pay(player, quoteId, nearShipId)`，执行 §4 的单 tick 事务 |
| `DsPaymentSavedData` | 权威记录，键 `radaraddon_ds_workbench_payments`，存主世界 DataStorage，schema 1 |
| `DsPaymentRecord` | 一条记录（字段见 §3） |
| `DsSpawnPlacer` | 从现 `DsRtbExchange.create/finish` 拆出的纯放置逻辑：落点检查、放主船、放伴随船、盖标记、绑定脑；**不碰钱** |
| `DsPaymentAdmin` | 管理员命令 `/dsworkbench payments …` |
| `DsPaymentLifecycle` | 订阅 ServerStopped/PlayerLoggedOut：清内存报价与限流表 |

删除：`v2/DsPaymentJournal`、`v2/DsSpawnReceipt`、`DsSpawnQuote.resume/refund` 的自动退款、`spawnStatus` 的“ABSENT”推断、`ds-ai-v2/payments/*.properties`。`DsDeploymentLedger` 的 txt 改并入 SavedData（见 §6）。

## 3. 数据

`DsQuote`（内存）：`quoteId(UUID)`、`player`、`hullHash`、`assetHash`、`assetId+revision`、`price(int)`、`priceBreakdown`、`createdGameTime`、`expiresGameTime`（10 分钟 = 12000 tick）、`dimension`。

`DsPaymentRecord`（SavedData）：

| 字段 | 说明 |
|---|---|
| `requestId` | = quoteId，唯一键 |
| `player` | UUID |
| `kind` | `SPAWN` / `RTB` |
| `price` | 实收券数（创造/OP 为 0） |
| `hullHash`、`assetId`、`revision` | 审计 |
| `dimension`、`shipId`、`companionIds[]`、`oldShipId`（RTB） | 生成结果 |
| `phase` | `SETTLED` / `BIND_PENDING` / `STUCK` / `ADMIN_REFUNDED` / `ADMIN_KEPT` |
| `gameTime`、`note` | 时间与最近一次原因 |

上限：每玩家保留最近 64 条、全服 2048 条；`SETTLED` 超过 7 天（游戏时间）裁剪；`BIND_PENDING/STUCK` 不裁剪。

## 4. 支付事务（`DsPaymentService.pay`，全部在主线程一次调用内）

预检（失败即返回，零副作用）：
1. 限流：同一玩家 2 秒内只受理 1 次；`DsAssetLimits` 改为按玩家的会话/频率配额。
2. 去重：`requestId` 已有记录 → 返回该记录结果（“已生成，不重复扣费”），不做任何事。
3. 报价有效：属于本人、未过期、维度一致；重新计算当前蓝图与资产 hash，必须等于报价。
4. 资格：不在对战（`ArenaOps.blocksShipYard`）、`/myship` 开关（`ShipYardPlayerAccess.mayUse`）、`DsWorkbenchAccess.allowed`、绑定余量 `canBindMore()`（主船 + 伴随船数都要放得下）。
5. 落点：`emptyFootprint`（含伴随船包围盒）、区块已加载，不加载新区块。
6. 余额：`ChequeCurrency.balanceInInventory ≥ price`（创造/OP 记 0）。

执行（同一调用内，顺序固定）：
7. `ChequeCurrency.tryTake(player, price)`；失败 → 返回“扣款失败”，零副作用。
8. `DsSpawnPlacer.place(...)`：放主船 → 伴随船 → 盖标记 → 绑定脑。任何一步失败，**在本调用内**删除已放的全部船（`attach` 已有此行为），然后 `giveChequePoints` 退回同额，写一条 `SETTLED` 但 `shipId=0`、`note=失败原因`、`price=0`（便于去重与审计），返回“生成失败，已当场退回”。
9. 成功：写 `SETTLED`（含 shipId、伴随 ids），加入 `ShipYardSavedData.worldClaims` 与玩家绑定，写船坞审计，返回“已扣 N 券并生成”。
10. 若船已放好但需下一 tick 才能完成的动作（例如 `finish` 遇到船未加载、`teleportShipPose` 失败）→ 记 `BIND_PENDING`，**钱不退**，返回“已生成，正在完成绑定”。

续接（每 20 tick，最多处理 4 条）：`BIND_PENDING` 用标记方块找回同一艘船继续 `finish`；成功 → `SETTLED`。连续 6000 tick（5 分钟）未完成或船已不存在 → `STUCK`，通知在线管理员，等 `/dsworkbench payments resolve`。

## 5. 计价

- 价格 = `TaovHarborPriceLookup.price(player, billable)`，`billable` 来自 `BlueprintImportScan.inspect(sanitize(主船 + 全部伴随船))`；与船坞导入同一张价目表，避免两边套利。
- 货物、弹药等库存一律剥离（`sanitize`），不随船生成。
- AI 脑/模块本身免费（本期不做作者分成）；以后要做分成，另开卡，并同 C 设计局“自购不分成、标价不低于造价”规则。
- 价格超出 `Integer.MAX_VALUE/4` 或任何一行拒绝计价 → 不出报价。

## 6. RTB 换船（用新蓝图/新脑替换已有 AI 船）

- 价格 = `max(0, 新船价 − 旧船现存方块按同表计价)`，**差价为负不退钱**（防止“低价换高价船再换回”套利）；旧船价按换船当刻实际存在的方块捕获计价，不用历史蓝图。
- 事务同 §4：预检 → 扣差价 → 放新船 → 绑定 → 删旧船。新船放置或绑定失败：删新船、退差价、旧船不动。删旧船失败：新船保留，记 `BIND_PENDING(oldShipId)`，续接里重试删旧船；不退款（新船已交付）。
- 现 `DsDeploymentLedger`（txt）并入 `DsPaymentSavedData` 的 RTB 字段；`CREATING` 等歧义状态不再存在（因为同一调用内完成）。

## 7. 伴随船

- 伴随船与主船同一事务；全部成功才算成功，部分失败删全部并退款（现 `DsCompanionGroup.attach` 已删除失败的 parent 与已放 companions，保留）。
- 绑定计数：主船 1 + 伴随船各 1，都受 `canBindMore` 约束；船坞自动回收与“附属船跳过”规则沿用 `BlueprintControlCraft.collectAllReferencedCompanionIds`。
- 伴随船不单独计价之外的额外费用；计入 §5 总价。

## 8. 管理员处置

`/dsworkbench payments list [player] [phase]`、`show <requestId>`、`resolve <requestId> keep|refund|delete-ship`：
- `refund`：退 `price`，记 `ADMIN_REFUNDED`；不自动删船，需要时另用 `delete-ship`。
- 只有管理员命令能在支付调用之外动钱，并写审计。

## 9. 迁移（分支已存在的数据）

首次加载 `DsPaymentSavedData` 时：读取旧 `ds-ai-v2/payments/*.properties` 与 `ds-deploy-v2/*.txt`；`SETTLED/REFUNDED/ABORTED` 只导入为审计；`RESERVED/TAKEN/UNKNOWN/REFUNDING` 与歧义部署行一律导入为 `STUCK` 交管理员，不自动退款；旧文件改名 `.migrated`，不删除。

## 10. 网络与界面

- C2S 只发 `quoteId` 与 `nearShipId`；价格、hash 全由服务端重算。沿用 ds 独立通道，新增字段则升该通道协议号。
- 结果回包携带 `requestId + phase + 文本`；界面显示：报价中 / 应付 N / 已生成 / 正在完成绑定 / 失败已退回 / 待管理员处理。不在客户端推断状态。

## 11. 验收

代码（Java17 生产类 + 桩，标明覆盖类）：
- P01 预检任一失败 → 余额、船表、记录均不变。
- P02 扣款后放置失败（主船失败、伴随船部分失败、标记校验失败）→ 同调用内删净、退回同额、记录 `price=0`。
- P03 同一 `requestId` 重复、双击、两包同 tick → 只扣一次、只生成一次。
- P04 `BIND_PENDING` 续接成功/超时转 `STUCK`；续接过程中余额从不变化。
- P05 计价与船坞导入同表；货物剥离；RTB 差价为负时不退钱。
- P06 迁移：各旧 phase 导入为 §9 所述状态，无自动退款。
- P07 静态检查：除 `DsPaymentService.pay` 与 `DsPaymentAdmin` 外，无任何 `tryTake/giveChequePoints` 调用点属于工坊。

游戏实测（单人 + 专用服）：
- G-P1 余额不足 / 落点被占 / 区块未加载：不扣钱、无船。
- G-P2 正常支付含伴随船：扣钱、船齐全、绑定数正确、`/forceload query` 无残留。
- G-P3 支付后立即强杀进程、重进（未到自动存档）：钱和船都回到支付前；支付并等自动存档后强杀：钱已扣、船在、记录 `SETTLED`。
- G-P4 换维度/换存档登录：不会触发任何退款。
- G-P5 RTB 正价、零价、负价三种；删旧船失败路径（可用管理员冻结模拟）。
