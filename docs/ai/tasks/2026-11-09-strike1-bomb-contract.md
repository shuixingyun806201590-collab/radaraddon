# STRIKE-1 公司电台轰炸合同（侦察照片 + 红粉笔目标框 + 精度结算）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 零返工一次通过 +10 分（[scoreboard](../scoreboard.md)）。报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：待审（已推，未编译）
- 来源：用户 11-09 需求（原话见第 1 段）；无策划卡（编排会话直接派单，设计在本卡定死）
- 执行：Claude Opus 5.5 / 高（本云会话）；允许替代：无
- 准入：能推送 GitHub、能跑 javac 离线替身；**本机无 Minecraft/Forge 依赖，不能 compileJava**（交付标【未编译】，整合时编译）
- 审查：Claude Fable 5.1 / 最高（碰经济、存档、网络协议 → A 档）；不是执行会话；专责验收：无
- 基线：integrate-20261014@065ceba5 ｜分支名：feat/strike-bomb-contract
- 部署：本卡不部署 ｜ 合并整合线后由 Grok 4.6 部署
- 相关技术卡：TK-001（爆心必须世界坐标；钩子放在 `submitChecked` 已换算世界坐标之后）、TK-009（不碰破坏队列本身）；其余已查无
- 不许碰：破坏队列/射线（`WeaponDestructionService` 内部）、炸弹威力数值、CityPlanner 规划结果、现有 Registry ID / NBT 键 / SavedData 名

## 1 目标与玩家可见结果
用户原话：“需要几个新的玩法，也就是玩家需要轰炸城市的某个区域。这个任务在我们 mod 里的‘公司电台’可以选择任务，进行轰炸任务。开启后会 2 个小时内，玩家需要在对应城市的某块区域内（这个一开始就会在目标区域上空拍照，手绘一个照片，类似于二战的高空侦察相机拍下的照片，并且会用类似于红色粉笔的线条画出轰炸范围，具体怎么做看你）投放一定当量的炸弹（大概是需要 8 颗 32 威力的炸弹左右上下）。结束后会计算玩家的炸弹精准度是否落在了固定范围，如果偏离太远会惩罚扣钱。”

进游戏看：公司电台右侧新增「05 合同」页 → 有「轰炸」合同（某城·某区，需 256 当量，2 小时）→ 接单后几秒~1 分钟内背包收到「侦察照片」（右键看：棕褐黑白俯视图、颗粒暗角、胶片编号/日期、比例尺、指北针、红粉笔手绘框+箭头+批注）→ 去炸 → 合同页实时显示已投当量、框内占比、CEP、剩余时间 → 达到当量 10 秒后或 2 小时到期自动结算 → 回电台「结算」领奖或交罚款。

## 2 已证事实（文件:行号，基线 065ceba5）
- 合同：`company/CompanyContract.java:14` `enum Kind { CARGO, SWEEP, HOLD }`；NBT 存 `kind.name()`(:75)、网络 `writeEnum`(:117 按序号) → **只能尾部追加**。`CompanyOffer` 同构。
- `CompanyOps.ensureOffers`(:304) 依赖 TAOV 联系人 ≥2 才生成任何 offer(:307-310)；`tickHolds`(:269) 每 20 tick 用 **真实毫秒** `expiresAtMs` 判超时(:279)；`complete`(:212) 同样按毫秒判超时；`pay`(:388) 受日封顶 `MarketConfig.dailyProfitCap`(rep<15 时 24 券)。`CompanyProfile.treasury` 全仓无人写入（占位）。
- **电台界面当前没有合同页**：`CompanyHallScreen.renderContracts`(:870) 无调用者，Tab 只有 HALL/TECH/FACTORY(:33)。
- 货币：`ChequeCurrency.giveChequePoints`(:139)、`tryTake`(:88，全有或全无)、`balanceInInventory`(:59)。
- 主通道 `RadarAddonNetwork.PROTOCOL_VERSION = "376"`(:21)。公司包：`CompanyHallActionPacket`(Action 按序号)、`CompanyHallSyncPacket`/`OpenPacket` 带 `CompanySnapshot`。
- 炸弹爆炸汇合点：`destruction/WeaponDestruction.submitChecked`(:67)，`submitted` 后(:104-108) 已有 `CampaignCollision.blast(level,id,center,profile.power(),CampaignCombat.owner(source))`。此处 `center` 已是世界坐标(:77-83，TK-001 不变量)；同一弹主爆 id 固定(`mainBlastId`)，服务重复提交返回 false → 天然去重。
- “威力”字段 = `WarheadDestructionProfile.power`（tooltip “爆炸威力”），`he()` 封顶 40。32 威力 = 钻地弹 `TaovHeBlast.PENETRATOR_POWER`(:33)；KG540≈30.6；FAB 主爆被封顶为 40。
- 投弹归属：`CampaignCombat.owner(source)`(:319) → 玩家 / Projectile owner / NavalLoader / launch_ship 上的玩家；挂架/弹舱/诺顿散弹无 setOwner 但都打了 `launch_ship`。**集束子弹、FAB 环爆 source=null，无主**；火焰弹/毒气弹/核弹不走此路径。
- 炸弹判定：`bread/BombFallAudio.isBombClass(Entity)`(:19)。
- 城市：`campaign/CampaignCityData`（包内字段 `x,z,radius,state,seed,heights`；`BUILT=4`；仅主世界）；`CityHeights`（城区建城前地面/水面快照，内存常驻，按种子地形得来）；`CampaignCityBuild.replan(cd,slot)`(:265) 在城市线程池重规划（确定性，镇约 <1 分钟，规划器版本不符返回 null），`who(cd,slot)`(:302) 异步取城名。`CampaignSiegeData.seeds/taken`；`SiegeSeeds.fallback/unpack`、`SiegeZone.RADIUS/name()`。
- 只读已加载：`world/LoadedBlocks.chunk(level,cx,cz)`(:48)（服务端线程 `getChunkNow`；**非服务端线程会回落到会加载的调用**）；`gps/GpsObservedSampler.sample(level,chunk,i)`(:16) 取真实方块地图色+高度。
- GPS 种子：`GpsSeedSampler` 包私有、单样本约 1 ms（`CampaignCities.java:539` 注释）；城市范围内 `CityHeights` 已是种子地形快照，故照片不另跑种子采样（见 3.4）。

## 3 设计（定死）

### 3.1 新增类（全部顶层类，包 `company/strike/` 除注明）
| 类 | 职责 | 依赖 |
|---|---|---|
| `StrikeConfig` | 全部可调常量（3.6） | 无 |
| `StrikeTarget` | 目标：城位 slot、城名、区名、多边形顶点、框心、照片取景原点/边长、记录半径、种子；`contains/edgeDistance/equivRadius`；NBT/网络编解码 | nbt/buf |
| `StrikeHit` | 一次爆炸：x,z,power,tick | 无 |
| `StrikeResult` / `StrikeGrade` | 结算结果（投量、框内计量、命中比、CEP、精度、档位、金额） | 无 |
| `StrikeScoring` | 纯函数：`credit(target,hit)`、`evaluate(target,hits,timedOut)` | 无 |
| `StrikeContractData` | 挂在合同上：target、起止 tick、命中表、达量时刻、结算结果、欠款、照片状态/字节、已发照片；`record/due/settle/claim` | nbt/buf |
| `StrikeTargetPicker` | 纯函数：城心/半径/攻城区种子 → 目标（框完全落在城内 0.85r 圆盘） | 无 |
| `StrikePhotoInput` / `StrikePhotoRenderer` / `StrikeFont` | 纯 Java 渲染：地面晕渲+水面+房屋屋顶与东南向阴影+街道+已加载真实色；12 级棕褐抖动；比例尺/指北针/胶片条（印白）；红粉笔框（抖动、粗细不均、角点出头、颗粒漏笔）+箭头+手写批注 | 无 |
| `StrikePhotoCodec` | 4 bit 打包 + Deflate；解码限边长 ≤256、压缩 ≤16 KiB | 无 |
| `StrikePhotoPalette` | 索引→ARGB（棕褐+颗粒+暗角；13–15 红粉笔、12 印白），客户端与离线预览共用 | 无 |
| `StrikePhotoService` | 服务端：接单后分帧采已加载区块（每 tick ≤8 区块）→ 工作线程（单守护线程）等重规划 future(≤90 s) → 栅格化 → 渲染编码 → 主线程取回入合同、发物品；停服清空 | MC |
| `StrikeOps` | offer 生成、接单、爆炸记录、到期/达量结算、电台结算付款/扣款、补领照片、活跃目标索引 | MC |
| `StrikeHooks` | `blast(level,center,power,owner,bomb)`：无活跃轰炸合同时 O(1) 返回 | MC |
| `campaign/CampaignStrikeSites` | 战役包桥：列已建成未攻占城（slot、城心、半径、地面高、城名、区种子）、取 `CityHeights`、起 `replan` | campaign 包内 |
| `item/ReconPhotoItem` | 新物品 `radaraddon:recon_photo`（只新增 ID），NBT `StrikePhoto`；右键（客户端）开照片界面 | MC |
| `client/ReconPhotoTextures` / `client/screen/ReconPhotoScreen` | 照片解码成动态贴图并显示；客户端缓存合同照片 | 客户端 |

### 3.2 数据流
1. 电台打开/刷新 → `CompanyOps.ensureOffers` 先调 `StrikeOps.addOffers(level,p,rng)`（**不依赖 TAOV**），每日最多 `STRIKE_OFFERS` 个、不同城市；再走原 TAOV 逻辑（TAOV 不在时只有轰炸单）。
2. 接单 `acceptOffer`：BOMB 时若已有活跃轰炸合同或有未结欠款则拒绝；新建合同 `strike = StrikeContractData(target, now=overworld.getGameTime(), deadline=now+DURATION)`；`StrikePhotoService.request(...)`。
3. 照片：服务端线程按区块步进（`LoadedBlocks.chunk`，未加载跳过）→ 工作线程合成 → 回主线程写入 `strike.photo`、`photoState=READY`、给接单玩家发 `recon_photo`（不在线则下次电台同步时补发；电台可「补领照片」）。重启后 `PENDING` 自动重拍。
4. 爆炸：`WeaponDestruction.submitChecked` 在 `submitted` 后调用 `StrikeHooks.blast(level, center, profile.power(), owner, BombFallAudio.isBombClass(source))`（owner 只算一次并与 `CampaignCollision.blast` 共用）。只累加：同维度主世界、`bomb`、owner 是该公司成员、合同活跃且未到期、距框心 ≤ 记录半径。服务端线程，无每 tick 扫描。
5. 结算：`CompanyEvents` 每 20 tick 调 `StrikeOps.tick`：达量（≥ REQUIRED−TOL）后再等 `SETTLE_GRACE_TICKS` 收齐同一串炸弹，或到期 → `settle`；`tickHolds` 与 `complete` 的毫秒超时判定跳过 BOMB。
6. 领取：电台「结算」(COMPLETE) → `StrikeOps.claim`：正额按日封顶发券、加声望；负额从背包券扣（够多少扣多少），余额记欠款；欠款清零才 `claimed`。有欠款时不能接任何新合同。放弃活跃轰炸单 = 立刻按“到期”结算（已投的照算，没投按超时罚）。

### 3.3 计分（`StrikeScoring`）
- 计量 credit：框内 1.0；框外但距边 ≤ `NEAR_BAND` 0.5；更远 0。
- `hitRatio = Σcredit·P / ΣP`；CEP = 按威力加权的命中点到框心距离中位数；`R = sqrt(面积/π)`；`cepScore = clamp((2R−CEP)/(1.5R),0,1)`（CEP≤0.5R 满分，≥2R 零分）。
- `accuracy = 0.7·hitRatio + 0.3·cepScore`；`yieldFactor = min(1, ΣP/REQUIRED)`。
- 档位：ΣP=0（到期没投）→ `TIMEOUT` 罚 `PENALTY_TIMEOUT`；`hitRatio<0.5` → `FAIL` 罚 `PENALTY_FAIL`；否则 accuracy ≥0.85 S、≥0.70 A、其余 B；奖金 = `round(BONUS·倍率·yieldFactor)`，最少 1。

### 3.4 照片（`StrikePhotoRenderer`）
- 160×160 像素、1 格/像素，取景以框心为中心；输入全部是数组（地面高、水面、建筑高、街道类、已加载真实色+高），渲染纯 Java、可离线。
- 数据来源（不同步加载、不生成区块）：`CityHeights`（城区种子地形快照，免费）；`replan` 的 `CityPlan.houses/street/streetKind/quay/harbour/runway/rail`；已加载区块 `GpsObservedSampler`（有则覆盖，含弹坑）。不另跑 `GpsSeedSampler`：城区内与 `CityHeights` 同源，单样本 ~1 ms、包私有，取景框外只占边角，按 `CityHeights` 边缘延伸。
- 编码：索引 0–11 灰阶、12 印白、13–15 红粉笔，4 bit 打包 + Deflate；颗粒/暗角在客户端调色时按像素哈希加，不进数据（压缩友好）。

### 3.5 存档 / 网络
- NBT：`CompanyContract` 新可选键 `strike`（compound）；`CompanyOffer` 新可选键 `strike`；旧档无此键 → null，行为不变。`Kind` 尾部追加 `BOMB`。降级旧 jar 读到 `BOMB` 会丢弃该条合同（`valueOf` 失败已有处理），不坏档。SavedData 名不变。
- 网络：主通道 **376 → 377**。`CompanyOffer`/`CompanyContract` 尾部加 `boolean hasStrike + StrikeTarget/StrikeContractData`；`CompanySnapshot` 尾部加 `long gameTime`、`boolean withPhotos`；`CompanyHallActionPacket.Action` 尾部加 `STRIKE_PHOTO`；REFRESH intArg=2 表示“轻量同步（不带照片字节）”。**不新增包，包数不变。**
- 新注册：物品 `radaraddon:recon_photo`（模型、贴图、中英文名）。

### 3.6 可调常量（`StrikeConfig`，默认值待用户拍板）
| 常量 | 默认 | 说明 |
|---|---|---|
| `DURATION_TICKS` | 144000 | 2 小时，按主世界游戏时间：**停服不计时** |
| `REQUIRED_YIELD` | 256 | 8×32 |
| `YIELD_TOLERANCE` | 32 | 达到 224 即触发结算（少 1 颗也行） |
| `SETTLE_GRACE_TICKS` | 200 | 达量后等 10 秒收齐同一串 |
| `RECORD_RADIUS` | 192 | 距框心多远的爆炸算“这次轰炸”（更远不计） |
| `NEAR_BAND` | 6 | 框外 6 格内算半命中 |
| `BOX_HALF_MIN/MAX` | 20 / 32 | 框边长 40–64 格，随机旋转、顶点抖动 |
| `BONUS` | 3000（用户 11-09；原 48） | 基础奖金（券）= A 档；S 4500 / A 3000 / B 1500，乘 yieldFactor |
| `PENALTY_FAIL` | 1500（原 24） | 框内当量 <50% |
| `PENALTY_TIMEOUT` | 2000（原 32） | 2 小时内一颗没投 |
| `REP_S/A/B/FAIL/TIMEOUT` | +4/+3/+2/−3/−2 | 声望 |
| `OBEY_DAILY_CAP` | false（CALL-1 改；原 true） | 日封顶最高 180，放不下一单；轰炸奖金不受封顶、不占封顶，防增发改用 `DAILY_STRIKES` |
| ~~`DAILY_STRIKES`~~ | 已删（用户 11-09“不用防刷”） | 不限每日单数；只靠同时 1 单 + 2 小时 + 真投当量自然限速 |
| `COUNT_COMPANY_MEMBERS` | false（CALL-1 改） | 只算接单人本人 |
| `BOMBS_ONLY` | true | 只算炸弹类（导弹/炮弹不算） |
| `STRIKE_OFFERS` / `MAX_ACTIVE` | 2 / 1 | 每日轰炸单数 / 同时进行数 |
| `PHOTO_PX` | 160 | 照片边长（像素=格） |

### 3.7 明确不做
- HUD 目标框（可选项，下一卡）；火焰弹/毒气弹/核弹、集束子弹与 FAB 环爆（无主）不计；不改任何炸弹威力；不碰 TAOV 三类合同逻辑（但它们随新合同页一起在界面可见）。

## 4 验收（不许删改；要改先在卡上申请）
测试文件：`tools/ai/test_strike1_bomb_contract.py`（javac + 替身，编译真实生产类）。
1. 合同生成：多座城/攻城区种子 → 目标框所有顶点在城心 0.85r 内、边长 40–64、确定性（同种子同结果）→ `picker_*` 断言。
2. 计分：全部框内 → S/正额；全部框外远处 → FAIL/−24；一半框内一半远 → 命中比 0.5 边界正确；框外 6 格内半计；超时没投 → TIMEOUT/−32；超时投一半当量且准 → 奖金按 yieldFactor 缩放 → `score_*`。
3. 当量判定：223 不触发、224 触发并等 200 tick 才结算；到期强制结算；结算后再来的爆炸不计；非成员/非炸弹/超记录半径/其他维度不计 → `ledger_*`。
4. 领取：正额受日封顶；负额背包不足时记欠款、清零才 claimed；有欠款拒接新单 → `claim_*`。
5. 照片：输出 160×160、索引 ≤15、压缩 ≤16 KiB、编解码往返一致；关闭批注时红粉笔像素全部在框边 4 px 内、每条边覆盖 ≥80%；采集器只调 `LoadedBlocks.chunk`，未加载区块不触发任何加载调用 → `photo_*`。
6. NBT 与网络往返：`StrikeTarget`/`StrikeContractData`/`CompanyContract`/`CompanyOffer`（含旧档无 `strike` 键）、`CompanySnapshot` 尾部字段、`Action.STRIKE_PHOTO` 序号在尾部 → `codec_*`。
7. 协议：`PROTOCOL_VERSION` = 377 → `protocol_*`。
8. 离线预览 PNG：`docs/ai/previews/strike1/` 至少 2 张（含已加载区块与纯规划两种），供用户先看效果。
9. 回归：新功能，在基线上测试因缺 `Kind.BOMB`/新类无法编译而失败（贴输出）。
- 游戏内检查项（交整合卡清单）：开电台「05 合同」有轰炸单；接单后收到照片且右键可看；钻地弹 8 颗炸框内 → 10 秒后结算 S/A；故意炸偏 → 罚款扣券/欠款；停服重启后计时不走、照片 PENDING 会重拍；专用服打开电台不崩（客户端类不进服务端路径）。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：代码 `a264bbed`（分支 `feat/strike-bomb-contract`，基线 065ceba5）；本卡结果在其后的文档提交
- [ ] 编译通过：**未编译**。云端没有 Minecraft/Forge 依赖，`compileJava` 跑不了。纯 Java 部分（strike 包核心、CompanyContract/Offer/Snapshot、CompanyHallActionPacket、CampaignStrikeRaster、campaign/city/siege/rail）用 javac+替身全部编过；Forge 侧类（StrikeOps/StrikePhotoService/StrikeHooks/CampaignStrikeSites/物品/客户端/电台界面）只做了人工 API 核对，留给整合编译
- [x] 相关测试：`python tools/ai/test_strike1_bomb_contract.py` → `STRIKE-1 checks: 107 passed, 0 failed`（含真实城市规划：mc-river 地形 114 栋房，规划约 7 s，渲染 4–11 ms，压缩 7.3 KB）
- [x] 回归在旧代码上失败：`--root <065ceba5 工作树>` → `missing production sources: company/strike/StrikeConfig.java …`，`error: cannot find symbol … CampaignStrikeRaster`，`FAIL: javac (501 lines)`。全新功能，旧代码没有这些类、没有 `Kind.BOMB`
- [x] 无吞异常：新增 tick 的 catch 只抓 RuntimeException 并 `LOGGER.error`；工作线程异常记日志并把照片标 FAILED（电台可重拍）。静态状态：`StrikePhotoService` 任务表/完成队列与 `StrikeHooks.active` 在 `ServerStoppingEvent` 清空（代数加一，在途结果作废）；客户端贴图/缓存在 `LoggingOut` 释放
- [x] 协议 / 存档键 / 注册 ID：**改了**。主通道 376→377（只加尾部字段，不加包）；NBT 新可选键 `strike`（合同、offer）；`Kind.BOMB`、`Action.STRIKE_PHOTO` 尾部追加；新物品 ID `radaraddon:recon_photo`。旧 ID/键/SavedData 名不变
- [x] 与整合线冲突：`git merge-tree --write-tree origin/integrate-20261014(8875c01c) HEAD` 无冲突；该整合线主通道仍是 376
- [x] 技术卡不变量：TK-001 爆心用 `submitChecked` 已换算的世界坐标；TK-009 不碰破坏队列；只读已加载区块（`LoadedBlocks.chunk`）

## 6 结果（执行者填）
**做了**
- 合同：`Kind.BOMB`；电台每日给最多 2 个轰炸单（不依赖 TAOV），目标是已建成、未被攻占的战役城市里，以攻城区种子为中心的旋转四边形（边长 40–64，框在城心 0.85r 圆盘内）。接单开始游戏时间 2 小时倒计时（停服不计），并开始拍照。
- 侦察照片：服务端线程每 tick ≤8 个已加载区块采真实地图色；之后交给单个守护工作线程，等城市重规划（≤90 s）、栅格化房屋/街道/码头/跑道/铁路、渲染、4 bit+Deflate 编码。完成后发 `recon_photo` 物品（不在线就上线后补发；电台「补领照片」）。照片由 `CityHeights`（城区种子地形快照）、规划和已加载区块合成，不加载、不生成区块；预览见 `docs/ai/previews/strike1/`。
- 计分：钩子在 `WeaponDestruction.submitChecked` 提交成功后，复用 `CampaignCombat.owner`（只算一次，同时给 `CampaignCollision`）。只计主世界、炸弹类（`BombFallAudio.isBombClass`）、本公司成员、距框心 192 格内的爆炸。没有进行中的轰炸单时只读一个计数就返回。
- 结算：投到 224 当量后 10 秒，或到期，自动结算并通知成员；声望在结算时就加减。电台「结算」时，正额按日封顶发券；负额从背包扣，不够就记欠款，欠款结清前不能接任何合同。「放弃」按到期结算（没投就罚）。
- 界面：电台右侧新增「05 合同」页，显示可接合同和进行中/待结算列表。轰炸单显示照片（叠加弹着点）、框心、剩余时间、已投当量、框内占比、CEP、精度/档位、应领或欠款，并有「看大图」。该页每 2 秒轻量同步一次（不带照片字节，客户端缓存）；每个快照最多带 4 张照片。
- 第 3 段之外新增的类，用来把逻辑做成离线可测：`StrikeRules`（欠款、接单门槛、计分过滤）、`StrikeClaim`、`CampaignStrikeRaster`（规划栅格化的纯实现）、`CampaignStrikeSite`、`StrikePhotoJob`、`StrikePhotoCollector`、`StrikePhotoRaster`、`ReconPhotoDraw`/`ReconPhotoClient`/`ReconPhotoClientEvents`/`ReconPhotoTextureEntry`（均为顶层类）；图标生成脚本 `tools/ai/build_recon_photo_icon.py`。

**没做**
- HUD 目标框（可选项）。火焰/毒气/核弹、集束子弹和 FAB 环爆不计：它们无主或不走破坏路径。

**编译 / 测试 / 游戏**
- 编译：未编译（见第 5 段）。
- 测试：离线 107/107 通过。
- 游戏：全部运行待验（第 4 段清单）。

**默认值**：第 3.6 段表格全部按默认实现，待用户拍板。

### STRIKE-2 补充（用户 11-09：“不用防刷 然后轰炸的时候城区防空需要开启 但是他们命中率会降低 更多是作为氛围组”）
- 删掉每日轰炸单数上限（`DAILY_STRIKES`、`dstrk` 键都去掉；旧档里如有该键会被忽略）。
- 城防氛围火力，新类 `campaign/CampaignStrikeFlak`：
  - `StrikeOps.tick` 每秒把“有进行中轰炸合同的城位”交给它。
  - `CampaignCityFlak.refresh` 用 `CampaignStrikeFlak.mode(...)` 定每座城的开火方式：被轰炸的城只要没被攻占、有建成的炮、附近有玩家，就进入 MOOD 开火。
  - MOOD 不管是不是首都/主城、`city_siege` 开没开、有没有被炸“惹了”都开。被围攻的城保持原精度。
  - MOOD 下每发会合点随机偏开 18–45 格（`SPREAD_MIN/MAX`），约 4% 按原解算打（`ACCURATE_CHANCE`），定时引信/近炸不变：炸点在飞机周围一片，偶尔近炸。
  - 炸弹炸到炮位照样会让它停火（`city_siege` 关着时也算）。
  - 日志行尾带 `[bombing contract: atmosphere fire, scattered aim]`。
- 用户 11-10：氛围城里，目标离城镇地面（铺装层 `ey`）低于 400 格（夜里 300 格，`Level.isNight`）就按原解算打，不再偏开（`CampaignStrikeFlak.TRUE_BELOW_DAY/NIGHT`、`scatterAt`）。
- 限制：城防只在战役运行（`CampaignRuntime`）开着时 tick。战役整体关闭时，轰炸城也没有防空。
- 测试：`flak_mood_*`（偏移 18–45、不往下压、约 4% 准、引信不变、开火规则 7 种情形、城位集合在接单后开、结算后关）。`CampaignCityFlak` 本身依赖 CBC/VS，离线不能编译；开火规则抽成纯函数测。

### 实机反馈 11-09（fix/strike-photo-sync）
- “一直在冲洗中”：合同页每 2 秒的轻量同步不带照片字节，页面打开后才冲好的照片永远到不了客户端。修法：客户端发现有“已冲好但本地没有字节”的合同时，改发一次完整同步；占位文字分“冲洗中 / 已冲好取回中 / 失败”。
- 界面：「04 报纸」侧栏按钮在合同页没隐藏，盖在详情上；照片按可用高度算（含相纸边和底边），不再压住标题和按钮行；右侧文字列宽按最长一行算。
- “照片什么也没有”（只有地形和一块平的亮色已加载区）：说明这张照片没拿到城市规划（房屋、街道 0）。按现有代码，原因可能是 `replan` 返回 null（快照缺失或规划器版本不兼容），也可能目标区本来就空。
  - 新增诊断日志 `[Strike] recon photo for … ready: … ; <规划状态>; <像素统计>`，写明 slot、状态、城心、半径、快照、规划器版本与兼容性、house/street/observed 像素和颜色数。
  - 「补领照片」改为重新拍摄：用当时已加载的真实区块。玩家飞到城上空再点，即可拍到真实房屋。
  - 根因待日志确认，未定论。
- 第二张实机照片：「城市#2 · 广场」只有天然山地。城名未知说明该城没有建城快照（`who` 需要快照），而城市数据里本来就有“标了已建成却一个方块没写”的旧情况（RD-5）。
  - 修法 1：目标城必须有快照且至少写完一个区块（`CampaignStrikeSites.validTarget`）。
  - 修法 2：进行中、还没投弹的合同，若目标城不合格，自动作废，不罚款、不扣声望。
  - 修法 3：照片加一层“城镇建造日志”（`CampaignRoadJournal.placed`：城镇实际写下的每个方块，与规划器版本无关）。比地面高 3 格以上的列画成屋顶，贴地的列画成整平后的地面。
  - 图层优先级：已加载真实区块 > 建造日志 > 规划 > 地形。日志首次使用时在服务端线程读盘一次。
- “投掷了炸弹 进度怎么没有涨”：原来认不出投弹人（`CampaignCombat.owner` 为 null）的爆炸会被静默丢弃。新逻辑与原因未确认部分：
  - 修法：认不出时，接单人离爆点水平 512 格内（`FALLBACK_REACH`，用户 11-09 由 256 改为 512）就记给接单人；无 source 的子爆炸（集束子弹、重弹环爆）算炸弹类。
  - 反馈：每颗计入的弹在接单人动作栏提示「轰炸计入 +X · 框内/框边/框外 · 已投 N/256」。目标附近没计入的爆炸写日志 `[Strike] blast at x,z not counted: <原因>`（每秒最多一行）。
  - 未确认：用户截图仍是旧 jar；目标还是幻影城「城市#2」，新 jar 会把这张合同作废。实际漏计原因要看新日志。

### 用户 11-10：Xaero 地图上标出目标城
- 客户端 `StrikeTargetClient` 记住本人进行中（未结算、未结清）轰炸合同的目标：每次收到电台快照都更新，打开电台、电台操作都会触发。
- 服务端额外推一次轻量快照：登录时（有进行中轰炸单才推）、结算/作废后（`StrikeOps.pushSync`）。不加包、不改协议。
- `StrikeTargetXaeroLayer` 挂在现有 `StrikeZoneXaeroOverlay` 的 GuiMap 绘制里：目标城虚线红圈、目标框红色半透明填充加描边、框心十字、“轰炸目标 代号 / 城名·区”。
- 同一 overlay 加一个 Xaero 临时航点「§c轰炸目标 代号 城名·区」，符号「炸」、红色，结算后自动移除（与战区航点同一套增删逻辑）。
- 测试只覆盖客户端缓存和推送；Xaero 绘制/航点要整合编译后实机看。

## 7 风险与未知
- 未编译：Forge 侧 API 按 1.20.1 习惯与仓内现有用法写（`GuiGraphics.blit` 11 参、`TextureManager.release`、`CompoundTag.putLongArray`、`FriendlyByteBuf.readByteArray(int)`）。整合编译时如有签名差异，属机械修正。
- 归属：`CampaignCombat.owner` 认不出的弹（AI 投的、集束子弹、FAB 环爆）不计。FAB/GBU 主爆按封顶 40 计。玩家用钻地弹（32）最贴合“8 颗 32”。
- 经济：rep<15 时日封顶 24 券，S 档 72 券会被截到 24，而罚款不受封顶。新公司做轰炸单风险偏高，`OBEY_DAILY_CAP`、`BONUS`、`PENALTY_*` 待用户定。
- 界面：新合同页让原有 TAOV 三类合同（货运/清剿/驻守）第一次在界面上可见、可接；它们原来只有服务端逻辑。若不想开放，下一卡只过滤显示 BOMB。
- 照片里的房屋来自 `replan`。基线规划器版本不符时会返回 null，只剩地形和已加载区块；整合线 8875c01c 的 `CityPlanner.compatible` 已兼容 v38 城。首都重规划较重（工作线程上限 90 s，超时则不画房屋并记日志）。
- 同一公司同时只能有 1 个进行中的轰炸单（`MAX_ACTIVE`），爆炸会记给所有符合条件的合同。
- 交接文件已到 6086/6144 字节，本卡没往交接里加条目（不动他人条目）。共享文件登记：`RadarAddonNetwork`（只改版本号行）、`WeaponDestruction`（提交成功后加一行钩子）。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
