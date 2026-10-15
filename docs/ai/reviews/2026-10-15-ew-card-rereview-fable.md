# EW-01 / EW-02 / EW-06 复审记录（2026-10-15，Claude Fable 5.1）

- 为什么复审：三张卡由 Opus 会话写卡、审卡、再按审卡意见改卡，写与审成了同一会话；用户要求另一会话复审，通过才发给执行者。
- 对照代码：`origin/integrate-20261014@b1008b4`（卡头基线）。每条事实都用 `git show b1008b4:<路径>` 看过行号。
- 审法：按 [REVIEW](../REVIEW.md) 第 2、4 步用在卡上——第 2 段事实逐条核、第 3 段设计找真问题、第 4 段验收看能否证明设计。严重度：阻断 / 高 / 中 / 低；格式：场景 → 错误结果 → 修法。

## EW-01 构建身份 + 正式化 —— 通过，可发 Grok

第 2 段事实全部属实：9 个 SimpleChannel（主 356、EO 4、弹药 6、Ext 1、Rcws 1、DsAsset 7、DsFigurine 5、DsPolicy 11、bread_mw 1；`PhysScoreRunner.PROTOCOL` 不是网络通道，不算）；`WorldTelemetry.java:289-290` 写死 `1.5.5`/`268`；`workspace.py:139,178` 写死旧 jar 名；语言值带后缀；`.gitignore` 白名单、`libs/`/`tools/seal/` 不入库。Opus 审卡的 9 条意见都已落进卡。

额外核过一处卡里没写的风险：`mixins.radaraddon.json:6` 的 refmap 名字是写死的 `mixins.radaraddon.refmap.json`，`build.gradle` 没有按 archivesName 派生，改 jar 名不会让 Mixin 失效。

备注（执行时照做，不改验收）：
1. 低：验收 3 的"再提交一次重新构建"不要在共享 `D:/5` 的整合线上做临时提交。直接用 `ew01-identity` 分支上的两个真实提交（例如 LICENSE 一个提交、README 一个提交）各构建一次即可。
2. 低：D 段 `dirty=true` 即拒记，意味着以后**只能在干净工作树上出可部署的包**。共享 `D:/5` 常年有别人未提交的改动，这条规则会把部署卡住——这是对的，但 EW-02 必须给出专用干净目录方案（见下）。把这句写进第 7 段风险。

## EW-02 整合包构建部署 —— 驳回（卡身未改）

Opus 审卡结论是"修后开工"，列了 5 条要改；现在的卡第 3、4 段一字未动：第 2 步仍在共享 `D:/5` 里 `checkout --detach`，第 6 步仍在 detached HEAD 上提交，第 4 段验收仍写死 `main=356 eo=4`，第 4 步仍只删一个文件名、没说遇到别的旧 jar 怎么办，EW-01 验收 5 的三项游戏内核对仍无落点。状态写"草稿"是对的，但不能发给 Grok。

作者按下面改完，再给我看第 3 段即可，不用整卡复审：
1. 高（同 Opus 第 1 条，且因 EW-01 的 dirty 门禁变成必做）：第 2 步改为专用目录：`git worktree add D:/5-deploy <基线提交>`，用 `mklink /J D:\5-deploy\libs D:\5\libs` 和 `mklink /J D:\5-deploy\tools\seal D:\5\tools\seal` 挂两个不入库目录；在 `D:/5-deploy` 里构建。写死：任何目录 `git status --porcelain` 非空就停，写第 6 段；**禁止** stash / reset / `checkout -- .`。
2. 中（同 Opus 第 2 条）：第 6 步改为在 `D:/5-deploy` 里 `git switch integrate-20261014 && git pull --ff-only`，再跑 deploy-log 工具，只提交并推送 `docs/ai/deploy-log.md`。
3. 中（同 Opus 第 3 条）：第 7 步加三项：模组列表显示 Early Warning 1.0.0；旧存档照常进；F3+C 按 10 秒触发调试崩溃，崩溃报告含 `Early Warning build` 段并贴出。
4. 低（同 Opus 第 4、5 条）：验收改成"协议列与基线源码常量一致（预计 main=356 eo=4）"；第 4 步遇到任何其他 `radar-standalone-*.jar` 或多个本模组 jar 就停下报告，不自行删除。
5. 低（新）：第 3 步 `unzip -p` 在 Windows PowerShell 默认没有；改成 `python -c "import zipfile,sys;print(zipfile.ZipFile(sys.argv[1]).read('radaraddon/build.properties').decode())" <jar>` 或 `tar -xOf <jar> radaraddon/build.properties`。
6. 低（新）：第 7 段"专用服若存在"改成明确动作：部署前问用户专用服路径；拿不到就在部署日志备注列写"专用服未同步"。

## EW-06 保险刷船热修（v2）—— 修后开工

第 2 段行号全部属实（598/690/726/801/876/927/966/1004-1005/1021/1080/1099/1114/1159/1239/1301、`FullShipIO:148`、`VS2ShipOps:62-76`、`ShipDamageEvent` 字段、Ledger 停服/卸载即清）。`insureBuy` 只允许给自己库里的船投保（`:1037-1047`），所以 B 段"出库时看库主保单"与之一致。`VS2ShipOps.deleteShip` 删除成功后已经调用 `ShipDamageEvents.lost(level,id,reason)`（`:67-75`），`deleteShipById` 也走它（`:82-85`）——`InsuranceLineage` 可以直接订阅/挂在 `lost` 上，不必再往 `VS2ShipOps` 加一行；两种都行，卡里二选一写死。

v2 的方向是对的：默认拒、要正面证据才赔、理赔不删船。但"正面证据"现在只有一条"外人打碎 ≥30%"，而船从世界消失的方式不只有被打沉。两条高危：

1. **高：先让别人打 30%，再自己拆 70% 留着，船没了就全额赔。** 场景：投保 → 出库 X → 停到 AI 船（或任何非伙伴）旁边挨打，`fblk` 攒到 30%（规则 8 过）→ 自己把剩下 70% 的方块（炮、引擎、装甲）一块块拆下来放进箱子 → 最后几块用自己的炮打掉或拆光，VS 对空船自动删除（请执行者核实 VS 2.3 对零方块船的处理；即使不自动删，用自己的武器打空也能让它消失，而自己造成的破坏不计入 `fblk`）→ `presence=ABSENT`、`gone=false`（本模组没删过它）→ `ALLOW`，按冻结蓝图得到完整船体。净赚 70% 的方块，成本是保费 500–2000 和 2 天一次。卡第 7 段把它当"要靠第三方模组"的残余风险，其实原版拆方块就够。
   → 修法（写死进第 3 段）：保单再加一个键 `sblk`（自己人拆走的方块数）。新顶层类 `shipyard.InsuranceSalvageListener` 订阅 `BlockEvent.BreakEvent`（项目里已有 5 处同类订阅，照 `ServerEvents.onBreak` 写）：破坏者是自己人（同 `isOutsider` 反面）、方块所在船 id（`getShipManagingPos`）在 `insuredLive` 里 → `sblk++`。规则 8 之前加一条：`sblk > ceil(blocks × INSURE_MAX_SELF_SALVAGE)`（新常量，默认 0.10）→ `REFUSE_SELF_SALVAGE`"原船有大量方块被自行拆走"。补验收："外人打 30% 后自己拆 15% 再打空 → 拒"；"外人打 30% 后自己只拆 5% → 不因此拒"。Create 机械拆方块、活塞推走等不走 BreakEvent 的拆法仍是残余风险，写进第 7 段。
2. **高："AI 船一律算外人"把玩家自己的 AI 也算成外人。** 这个包里玩家能拥有或指挥 AI：工坊 V2 的伴随船（整合线里有 `DsCompanionGroup`、`DsRtbExchange`）、僚机、航母舰载机、AI 炮击配置（`AIArtilleryConfigPacket`）。这些船在 `worldClaims` 里没有记录（整合线上只有船坞和 `PhysAutoRemediation` 写 `worldClaims`），按 B 段就是外人。场景：投保 → 出库 X → 让自己的伴随船/僚机把 X 当敌人打（IFF 码一改即可）→ `fblk` 到 30% → 配合第 1 条拆光 → `ALLOW`。不需要任何第二个人。
   → 修法（取安全的一边）：`isOutsider` 的"攻击船 S≠0 且 `worldClaims[S]` 不在自己人里 → 外人"改成"**S 在 `worldClaims` 里且主人不是自己人 → 外人；S 不在 `worldClaims` 里（无主 AI）→ 不算**"。代价：被 TAOV 竞技场 AI、岛屿 AI 击沉的玩家船不赔，保险实际只保"被其他玩家打掉"。**用户 2026-10-15 拍板：取安全修法，无主 AI 不算外人。** 如果要保 AI 击沉，先立一张"AI 船归属表"卡（伴随船/僚机/舰载机记录主人 UUID），本卡不扩。补验收："无主 AI 船打碎 100% → `REFUSE_NO_COMBAT`"，并把验收 11 里"AI 船 → 算外人"反过来。

中：
3. **中：排障重放会白白作废保单。** `PhysAutoRemediation.java:318-320` 捕获→删→重放后已经把 `worldClaims` 和绑定迁到新 id（主人不变）。按 B 段，删的那一步让 `gone=true`，之后没有重新绑定，玩家保单就此不能赔，而排障是系统自动触发的。→ 在 `PhysAutoRemediation` 迁移 `worldClaims` 的同一处加一行：主人保单 `live == 旧id` → `live = 新id`，`gone=false`，`fblk`/`sblk` 保留。一行代码，去掉最常见的"冤"。`DsRtbExchange`、竞技场清船仍按卡上处理（作废）。
4. **更正（复审者自己的错，不是卡的问题）**：我首稿写"`ShipDamageEvents.sink` 无调用方"，复核后 `AiCombatMass.java:71` 确实调用 `sink`（SINK + lost(SUNK)），`:299` 调用 `mass`。卡第 2 段"SUNK/MASS_FRACTION 只给 TAOV AI 船用（71,299）"属实，不用改。
5. **中：验收 4 的"≥30% 后消失"要拆成两条，证明两条规则各自有效。** 现在验收 4 同时满足 `fblk` 够、`presence=ABSENT`、`gone=false`、`sblk=0`（加第 1 条后），去掉规则 8 或新加的自拆规则都可能照样过。→ 分成：4a 外人打 30%、未自拆、ABSENT → `ALLOW`；4b 同 4a 但 `fblk` 只有 29% → `REFUSE_NO_COMBAT`；4c 同 4a 但 `sblk` 11% → `REFUSE_SELF_SALVAGE`。

低：
6. `insuredLive` 索引在保单作废、消耗、过期时要移除——卡写了"顺手移除"，但过期是在 `isActive(now)` 里懒判断的（`insureBuy:1030-1033`），没有定时清理；索引里会留过期保单的 live。事件处理已经复核 `prof.insurance` 有效，功能上没问题，只是索引会慢慢变脏。→ 事件处理发现保单无效时顺手从索引删掉即可，写一句。
7. 验收 18"ALLOW 路径不调用任何删船方法"很好；再加一条"任何 `REFUSE_*` 路径不改保单字段、不消耗 `claimsLeft`、不动冷却"（规则 1 例外）。
8. 第 3 段 E"放出失败：保单不消耗"——放出失败但船体部分已生成的情况（`deployKeepItems` 中途异常）要写明处理：以 `FullShipIO` 的返回为准，返回 null 视为未放出；若它可能留下半条船，审计一行并提示管理员，不自动重试。

TK-001 不变量：本卡不碰爆炸坐标；`ShipPresence` 查全表不查缓存，符合"不用 jar/缓存状态冒充事实"的精神。

## 发放

| 卡 | 复审结论 | 下一步 |
|---|---|---|
| EW-01 | **通过** | 发 Grok 4.6（备注 2 条随卡） |
| EW-02 | **驳回（卡未改）** | 作者按 6 条改第 3、4、7 段；改完把第 3 段给我看一眼即可 |
| EW-06 | **修后开工** | 作者把 1–8 落进第 1、2、3、4、7 段；第 2 条已拍板（无主 AI 不算外人）；改完复审只看第 3、4 段 |

## 返修复审（2026-10-15，Fable 5.1）

### EW-02 —— 通过，等 EW-01 合进整合线后可发 Grok 4.6
第 3 段六条全部落实：专用 worktree + 两个联接、porcelain 非空即停且禁 stash/reset、切到整合线最新提交再记账、第 7 步加模组列表/旧存档/崩溃报告三项、协议改"与基线常量一致"、python zipfile 读身份、专用服写明未同步。作者两处与建议不同的改法都成立：同一分支不能在两个 worktree 同时检出，所以 detach 后 `push origin HEAD:integrate-20261014`、被拒就重来不强推，比 `git switch` 更稳；删除前先拆联接的警告是对的。
执行备注（不改验收）：
1. 低：第 2 步"第一次"那组命令在 `D:/5-deploy` 已存在时会报错；存在就直接走"以后复用"那行。
2. 低：F3+C 触发崩溃的时间按"按住直到游戏自己崩溃"写，原版大约 6–10 秒，不要卡"10 秒"这个数字。

### EW-06 v3 —— 通过，可开工（三条备注开工前落进第 3 段，一条补验收）
复审 1–8 全部落实：`sblk` + `REFUSE_SELF_SALVAGE`（规则 8，默认 10%）、无主 AI 不算外人（用户拍板，第 1/7 段都写了）、排障重放迁 `live`、验收 4 拆 4a/4b/4c、索引懒清理、`REFUSE_*` 不改保单、放出失败以返回值为准。删船钩子定死在 `VS2ShipOps.deleteShip` 里、不挂 Ledger，理由（Ledger 溢出/过滤丢记录）成立。
备注：
1. 中（开工前写死，否则测试会按错的行为断言——C10 的教训）：B 段"外人判定"几条子句和最后那句总结不一致。子句没覆盖"P 为空、S 有主人且主人是陌生人"（陌生人用船上武器方块开火、没有玩家实体归属）；总结句把它算成"不算"。两种都安全，但要选一种写成四行表：① P 是自己人，或 S 的主人是自己人 → 不算；② S 不在 `worldClaims`（无主 AI）→ 不算；③ P 为空且 S=0 → 不算；④ 其余（P 是陌生玩家，或 S 的主人是陌生玩家）→ 算。推荐按 ④ 算外人：`worldClaims` 给出的主人身份和 P 一样可靠，这样陌生人的船载武器打沉也能赔。验收 11 加一条 11c：P 为空、S 的主人是陌生人 → 算外人。
2. 低：`InsuranceSalvageListener` 用 `EventPriority.LOWEST` 订阅并先查 `isCanceled()`，否则别的处理器（吊舱操作中禁挖、保护区）取消的破坏也会被计数。
3. 低：`deleteShip` 里 `getShipId(ship)` 在 `try/catch Throwable ignored` 内，万一取 id 抛异常，钩子静默跳过，`gone` 不会置真。把 id 的获取挪到 `deleteLoaded` 之前、放在 try 外取一次，钩子和 `lost` 都用这个值。
4. 低：验收 11 的"陌生玩家（徒手或在他自己的船上）→ 算"保留；11c 见上。

终审（代码）仍由本会话做；交付时按 REVIEW 第 1–5 步，重点跑：去规则即失败的演示、旧档读入、`ALLOW` 零删船、`REFUSE_*` 零副作用。

