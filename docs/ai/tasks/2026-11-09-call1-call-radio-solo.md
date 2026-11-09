# CALL-1 公司电台改成“呼叫电台”：去掉公司门槛，合同按个人结算

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（已推，未编译）
- 来源：用户 11-09 看实机截图（合同板显示“先在电台成立或加入公司”，下面一片空）后的原话，由整合会话转来
- 执行：Claude Opus 5.5 / 高（本云会话）；允许替代：无
- 准入：能推送 GitHub、能跑 javac 离线替身；本机不能 compileJava（交付标【未编译】）
- 审查：Claude Fable 5.1 / 最高（碰存档迁移、经济）；不是执行会话
- 基线：integrate-20261014@0a11e3dd ｜分支名：feat/call-radio-solo
- 部署：本卡不部署 ｜ 合并整合线后由 Grok 4.6 部署
- 相关技术卡：已查，无（公司/合同无技术卡）；沿用 STRIKE-1 卡（2026-11-09-strike1-bomb-contract.md）
- 不许碰：注册 ID `radaraddon:company_hall`、类名、SavedData 名 `radaraddon_company`、已有 NBT 键

## 1 目标与玩家可见结果
用户原话：“这个公司已经是废案了，没有公司，玩家单人也能接，奖励最终发放也是发给单人的。差不多公司电台也得改名成呼叫电台。”

进游戏看：方块/物品名、界面标题都是「呼叫电台 / Call Radio」。任何玩家打开「05 合同」都有合同（轰炸单，以及 TAOV 在时的货运/清剿/驻守）。玩家可以接单、结算，奖励发给自己、罚款扣自己。合同板空时提示“今日暂无合同，明天再来（也可点「刷新合同」）”。

## 2 已证事实（基线 0a11e3dd）
- `CompanyOps.requireMember` 走 `data.byPlayer`，没有公司时返回 null。于是 `refreshOffers`/`acceptOffer` 回“先成立或加入公司”，`abandon`/`complete`/`strikePhoto` 回“没有公司”。`snapshot` 在没有公司时 `hasCompany=false`、无 offer，界面因此显示“先在电台成立或加入公司”（截图症状）。
- 声望、日封顶、合同、欠款都挂在 `CompanyProfile`；`CompanySavedData.membership` 是 玩家→档 的一对一表。
- 界面上没有成立/加入公司的按钮（`renderCompany`/`renderContracts` 无调用者，死代码）；包里仍有 CREATE/RENAME/INVITE/ACCEPT_INVITE/LEAVE。
- 显示“公司电台”的地方：zh_cn 方块/物品名、电台标题、`CompanyHallActionPacket`/`TechActionPacket` 提示、报纸默认版 `news/default.json` 与 `NewsPaperCatalog`、对话 `gal/welcome.json`（“公司方块还在”）。en_us 是 “Company Radio”。

## 3 设计（定死）
- **一人一档**：沿用 `CompanyProfile` 当个人档（不新建类，不改 SavedData 名）。`CompanySavedData.personal(uuid, name)` 取本人档，没有就建：`solo=true`，founder 与唯一成员都是本人，teamKey 为 `solo:<uuid>`。`CompanyOps.requireMember` 与 `snapshot` 改用它，永不为 null。声望、日封顶（`dayNetProfit`）、合同、欠款因此全部按个人记，`pay`/`claim` 本来就只对操作者本人发券、扣券。
- **公司操作停用**：CREATE/RENAME/INVITE/ACCEPT_INVITE/LEAVE 仍解码（协议不变），只回 `COMPANY_RETIRED` 提示，不改数据。
- **迁移** `CompanySavedData.migrateToPersonal()`：在 `load` 时跑，幂等。
  - 创始人（无创始人取第一个成员）留在原档。原档 id、合同、欠款、offer、金库都不动，改成 `solo`。
  - 其他成员各建一个个人档，继承原公司的声望、`dayId`、`dayNetProfit`（同一天不会因为拆档多出日封顶额度）。
  - 轰炸合同跟接单人走（`strike.acceptedBy`），欠款随合同；其余合同（货运/清剿/驻守，原来没有记接单人）留给创始人。
  - 原成员名单写入可选键 `exmem`（只作记录）；邀请表清空；根键 `personal=true`。
- **旧 jar 读新档**：新键（`solo`/`exmem`/`personal`）旧代码忽略。迁移后每个档恰好 1 名成员，旧 jar 当“一人公司”读，不坏档。
- **轰炸计分**：`StrikeConfig.COUNT_COMPANY_MEMBERS` 默认改为 `false`，只算接单人本人投的弹（保留为可调常量）。
- **改名**：所有显示文字“公司电台”→“呼叫电台”，en “Call Radio”；电台英文副标题 “CALL RADIO // CHANNEL 07”。注册 ID、类名、存档键不变。
- **界面**：删死代码 `renderCompany`/`renderContracts`，合同板空提示改为 `EMPTY_OFFERS`，“只算本公司成员投的炸弹”改为“只算你本人投的炸弹”。
- **网络**：包字段、注册次序都没变（`hasCompany` 照发，恒为 true）→ **主通道保持 377，不升版本**。
- **轰炸数值（用户 11-09“收益大概是 3000 券左右”）**：`BONUS` 3000（A 档满当量），S 4500 / B 1500，仍乘 yieldFactor；`PENALTY_FAIL` 1500，`PENALTY_TIMEOUT` 2000（按原比例放大）。
  - 日封顶 `MarketConfig.dailyProfitCap` 最高只有 180，会把 3000 截掉，所以 `OBEY_DAILY_CAP=false`：轰炸奖金不受封顶，也不计入 `dayNetProfit`（不挤占货运等合同的封顶）。
  - 防增发（BOUNDARIES“避免无限增发”）：原来“刷新合同”会重新生成轰炸单，不受封顶后等于无限。新增 `DAILY_STRIKES=2`，即每人每天（与合同板同一换日）最多接 2 单，计数存可选键 `dstrk`，刷新不重置。再加上同时 1 单、2 小时时限、必须真投 256 当量的炸弹，每人每天轰炸奖金上限 2×4500=9000 券；罚款无上限，欠款挡住一切接单。
  - 显示与结算同源：offer 上的数字 = `StrikeScoring.reward(A,1)`；详情页两行 `rewardLine()`/`penaltyLine()` 与结算的 `reward(g,yf)` 用同一函数。
- 明确不做：删除公司相关的类、包枚举或 NBT 键（保持兼容）；货运/清剿/驻守合同补记接单人。

## 4 验收（不许删改；要改先在卡上申请）
测试：`python tools/ai/test_call_radio_solo.py`（javac + 替身，编译真实 CompanyOps/CompanySavedData/CompanyProfile/StrikeOps/StrikePhotoService/StrikeHooks 等）。
1. 回归 `SoloRegression`（只用旧 API）：无公司玩家打开电台有合同板、有轰炸单、能接单 → 旧代码失败、新代码通过。
2. 单人轰炸：接单人本人投弹才计；照片只发给接单人；结算奖励只给本人（日封顶按本人）；声望只加本人 → `solo_*`。
3. 扣款只扣本人：罚款从本人背包扣，余额记本人欠款，只挡本人接单，结清后放开 → `solo_penalty_*`、`solo_debt_*`。
4. 原有三类：TAOV 在时单人也能拿到货运/清剿/驻守；驻守进度来自本人并付给本人 → `solo_all_four_kinds_offered`、`solo_hold_*`。
5. 迁移：旧格式三人公司（含进行中货运单、接单人为成员 M1 的轰炸欠款、邀请）→ 三个个人档；货运留创始人；轰炸单与欠款跟 M1；欠款不重复；声望/当日额度继承；邀请清空；存盘后每档 1 名成员；再读幂等；原本就是一人公司的旧档原样保留 → `migration_*`。
6. 公司操作只回提示不改数据 → `retired_*`。
7. 文字（源文件/资源检查）：zh/en 方块与物品名；注册 ID 未改；界面标题与空提示；`src/main` 的 Java/JSON 字符串里不再有“公司电台” → `text_*`。
8. STRIKE-1 原测试仍全过。
9. 数值：S/A/B = 4500/3000/1500、罚 1500/2000；offer 显示数字与 S 档结算一致；奖金不受日封顶（4500 全额到本人、`dayNetProfit` 不变）；每天第 3 单被拒且刷新不重置 → `values_*`、`solo_offer_figure_matches_settlement`、`solo_reward_to_self_only_uncapped`、`solo_daily_strike_limit_survives_refresh`、`claim_daily_strike_limit_bombs_only`。
- 游戏内检查项：新开档单人打开呼叫电台 → 合同页有单可接；老档（原多人公司）读档后，每个原成员各自能接单，原有欠款仍在原接单人身上；方块名/标题显示“呼叫电台”；用旧 jar 打开新档不报错。

## 5 自检
- [x] 已推送，提交号：见第 6 段
- [ ] 编译通过：**未编译**（云端无 Forge）；改动的服务端类都在离线替身里用真实源码编过，客户端 `CompanyHallScreen` 只改文字和删死代码
- [x] 测试：`test_call_radio_solo.py` → `CALL-1 solo regression: PASS`、`CALL-1 checks: 42 passed, 0 failed`；`test_strike1_bomb_contract.py` → `112 passed, 0 failed`
- [x] 回归在旧代码上失败：同一测试对基线源码运行 → `FAIL solo_snapshot_has_contract_board (hasCompany=false)`、`FAIL solo_gets_bomb_offer (0 offers)`、`CALL-1 solo regression: 2 failed`
- [x] 无吞异常；无新增静态状态
- [x] 协议 / 存档键 / 注册 ID：协议未改（377）；存档只加可选键 `solo`、`exmem`、`dstrk`、根键 `personal`；注册 ID 未改
- [x] 与整合线冲突：见第 6 段
- [x] 技术卡不变量：无相关

## 6 结果（执行者填）
见提交说明与第 5 段。编译：未编译；测试：离线全过；游戏：运行待验（第 4 段清单）。

## 7 风险与未知
- 货运/清剿/驻守合同原来不记接单人，迁移时一律留给创始人；原成员若正在跑这三类单，读档后要由创始人结算（或放弃）。
- 迁移按“同一天已领额度”继承 `dayNetProfit`，所以拆档当天每人的剩余日封顶 = 原公司剩余额度。之后每人各有一份日封顶，比原来一队一份多，属用户要求的“单人结算”的自然结果。
- `TechActionPacket`/科技树不依赖公司档，未改逻辑，只改了提示文字。
- 已保存在世界里的报纸不会自动改字，只有默认版改了。

## 8 审查结论（审查者填）
