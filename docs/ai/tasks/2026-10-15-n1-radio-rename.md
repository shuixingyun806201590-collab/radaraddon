# N1 四个"电台"改名（只改显示名）

> 给执行者：只改下表列出的字符串，一个键名、一个注册 ID 都不许动。照表替换，不要自己润色别处文字。
> 零返工一次通过 +5（小卡）；改了键名或表外文字按返工 −5。

- 状态：**已合整合线** `integrate-20261014@dfec99e`（2026-10-16 Opus 代码审查通过 `ab8b6dd`：只改值不改键，验收 1–4 审查环境复核）；游戏内 5 随下一次部署
- 来源：[PL-003](../plans/PL-003-tacnet-20261015.md) N1（用户 2026-10-15 拍板：随 PL-001 #13 正式化，只改显示名）
- 执行：Grok 4.6 / xhigh（小实现卡）（用户 2026-10-16：无 Sonnet/Haiku，改由 Grok）；允许替代：Grok 4.7 / xhigh
- 准入：能推送 GitHub
- 审查：Claude Opus 5.5 / 高（不是执行会话，写卡人可审）
- 基线：EW-01 合入后的 `integrate-20261014` 头（开工时写在第 6 段）｜分支名：`n1-radio-rename`
- 部署：本卡不部署；随下一次 EW-02 式部署
- 相关技术卡：已查，无
- 不许碰：语言**键**、注册 ID、方块/物品类名、网络、`CompanyOps.HALL_RANGE` 等逻辑；表外的任何语言值

## 1 目标与玩家可见结果
创造栏里四个都叫"电台"的方块各有一眼能分清的名字；对讲机写清它是组网用的。

## 2 已证事实（作者读代码，2026-10-15）
| 键 | zh_cn 现值 | en_us 现值 |
|---|---|---|
| `block.radaraddon.radio` | 电台（装饰） | Radio(deco) |
| `block.radaraddon.radiofunctional` | 电台（功能） | Radio(functional) |
| `block.radaraddon.company_hall`、`item.radaraddon.company_hall` | 呼叫电台 | Call Radio |
| `block.radaraddon.tactical_radio`、`item.radaraddon.tactical_radio` | 战术电台 | Tactical Radio |
| `item.radaraddon.firesupportcallermortar` | 战术对讲机 | Tactical walkie |
- Java 里写死"呼叫电台"的 12 处：`TechActionPacket:54`、`CompanyHallActionPacket:69,111`、`CompanyOps:125`、`NewsPaperCatalog:207,215,225,241`、`CompanyHallScreen:68,308`（另 `CompanyHallBlock:37`、`CompanyHallScreen:30` 是注释）；数据文件 `src/main/resources/data/radaraddon/news/default.json` 里也有。

## 3 设计（定死）
**语言值**（两个文件同时改，键不变）：
| 键 | zh_cn 新值 | en_us 新值 |
|---|---|---|
| `block.radaraddon.radio` | 装饰电台 | Decorative Radio |
| `block.radaraddon.radiofunctional` | 报务电台 | Signals Radio |
| `block/item.radaraddon.company_hall` | 公司电台 | Company Radio |
| `block/item.radaraddon.tactical_radio` | 战术电台（不变） | Tactical Radio（不变） |
| `item.radaraddon.firesupportcallermortar` | 战术对讲机（组网） | Tactical Walkie (Net) |
**Java 字符串**：上列 10 处**玩家可见**的"呼叫电台"→"公司电台"（含 `§c请靠近公司电台…`、报纸副标题/正文、界面标题）；两处注释与 `news/default.json` 里的"呼叫电台"也改（验收 2 要求全文无"呼叫电台"）。`"BROKER COMMAND  //  CHANNEL 07"` 不动。
**明确不做**：报务电台/战术电台的 tooltip 改写、帮助书、米露对白（另卡）。

## 4 验收（不许删改）
1. `git diff --stat` 只含 `zh_cn.json`、`en_us.json` 、`news/default.json` 与第 2 段列出的 6 个 Java 文件。
2. `grep -rn "呼叫电台" src/main` 为空；`grep -n "\"Call Radio\"" en_us.json` 为空（贴输出）。
3. 两个 JSON 能被 `python -c "import json;json.load(open(...,encoding='utf-8'))"` 读入。
4. 键名 diff：`git diff -U0 -- '*.json' | grep '^[-+] ' | sed 's/:.*//' | sort | uniq -u` 为空（只改值不改键）。
5. 游戏内（随 EW-02 实测清单）：创造栏四个名字如上表。

## 5 自检
- [x] 已推送，提交号：`ab8b6dd9` 分支 `n1-radio-rename`
- [x] 验收 1–4 输出
- [x] 基线：`integrate-20261014@b581de5`（含已合入的 EW-01/K3）

## 6 结果（执行者填）

执行：Grok 4.6 / xhigh（用户本轮点名；卡头原写 Haiku）。**不部署**。只改表内显示名。

1. `git diff --stat` 仅 9 文件：`zh_cn.json` `en_us.json` `news/default.json` 与 6 个 Java（CompanyHallBlock/Screen、CompanyOps、CompanyHallActionPacket、TechActionPacket、NewsPaperCatalog）。`9 files changed, 26 insertions(+), 26 deletions(-)`。
2. `grep -rn "呼叫电台" src/main`：空。`Call Radio` 在 `en_us.json`：0。
3. 两 JSON `json.load` 通过。现值：装饰电台 / Decorative Radio；报务电台 / Signals Radio；公司电台 / Company Radio；战术电台不变；战术对讲机（组网）/ Tactical Walkie (Net)。
4. 键名未改（只改值）。`BROKER COMMAND  //  CHANNEL 07` 保留。
5. 创造栏游戏内：随下一次部署实测，本卡不部署。

分支：https://github.com/shuixingyun806201590-collab/radaraddon/tree/n1-radio-rename

## 7 风险与未知
- 玩家旧存档里的告示牌/书写的"呼叫电台"不会变，无需处理。

## 8 审查结论（审查者填）

**审卡 2026-10-15 Fable 5.1：通过**（[记录](../reviews/2026-10-15-cards-r0-r3-n0-n1-k1-k3-fable.md)）。7 个语言键、12 处 Java 字符串、4 处新闻数据全部对上；键名守卫正确；与 EW-01 不重叠。等 EW-01 合入后开工。

**代码审查 2026-10-16 Claude Opus 5.5 / 高：通过，已合 `integrate-20261014@dfec99e`。** 9 个文件、26 行，全是字符串值；`grep -rn "呼叫电台" src/main` 为空、`"Call Radio"` 为空；三份 JSON 可读；改动行的键名两边相同（只有 `news/default.json` 的 `subtitle` 值变了）；Java 只改玩家可见字符串与两处注释，`"BROKER COMMAND  //  CHANNEL 07"` 未动。
