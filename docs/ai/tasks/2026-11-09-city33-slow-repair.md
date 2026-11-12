# CITY-33 城市被炸后慢慢自己修好

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：离线过，实机待验
- 来源：用户 11-09 原话"其次城市会缓慢的修复 大概就是玩家离开之后 过了24小时就会修好（路面）被炸烂的房子会有脚手架装饰 48小时后就完全修好 拆除脚手架"
- 执行：Claude（城市会话）；审查：整合会话 / 高
- 基线：`integrate-20261014@8875c01cc`｜分支 `feat/city-slow-repair`；不部署、不合线
- 相关：[RD-3 路面弹坑修复](2026-10-30-rd3-road-trees-bridges-tunnels.md)（`CampaignRoadCraters`，8 分钟修路，同一套思路）、`CampaignScars`（节点地形复原）、[屋顶台阶修复](../../../工作经验/lessons/city-roof-stairs.md)（城日志在服务器线程外读、adopt）。技术卡已查，没有相关不变量。
- 不许碰：Registry ID；主通道；`CityPlanner.VERSION`；路网 `PLAN_VERSION`；CampaignCityData 存档键（损坏记录另存文件）；攻城的 `CampaignCitySiege`（只读 `besieged`）

## 1 目标与玩家可见结果
- 已建成的城被炸（任何会发爆炸事件的武器：原版、CBC/CBCMS 炮弹、本模组弹药）。
- 所有玩家离开这座城（城半径 + 64 格外）以后开始计时。用游戏时间：游戏里 1 小时 = 1000 tick，24 小时 = 现实 20 分钟。
- 24 小时：路面（街道、广场、码头面和底下的填土）修好；被炸的房子旁边搭起脚手架。
- 48 小时：拆掉脚手架，房子完全修好。
- 玩家在附近、或这座城正被攻城时不计时；回来再走，重新算。
- 已经到点的修理不会因为玩家回来作废。区块要加载着才动手，没加载的等玩家走近再补。
- 测试指令：`/campaign cities mend <城> streets|all` 立刻按 24 / 48 小时到点处理。`/campaign cities status` 每座城后面显示待修格数和脚手架格数。

## 2 已证事实
- 爆炸入口：`CampaignProtection.explosion`（Forge `ExplosionEvent.Detonate`，方块还没炸掉；CBC 不发事件时由 `CbcExplosionHooks` 补调）。路面弹坑 `CampaignRoadCraters.explosion` 也在这里调用（`CampaignProtection.java:41`）。
- 城的方块都在城日志里：`CampaignRoadJournal`，文件号 100+城位，`placed` 是 位置 → 方块状态 id。已建成的城日志不常驻内存，`CampaignCityRoofFix` 用 `CompletableFuture.supplyAsync(..., CampaignCityBuild.pool())` 读，读完用 `CampaignCityBuild.adopt` 当作城自己的日志。
- 已建成的城不保留规划（`CampaignCityBuild.planOf` 只在建成那次开服内有），所以分不出哪格是街、哪格是房，只能现场按地形判断。
- 玩家位置用 `CampaignIntel.playerPos`（坐在 VS 船上也对）；攻城中 `CampaignCitySiege.besieged(slot)`。

## 3 设计（定死）
- 纯规则 `campaign/city/CityRepair`：
  - `due(now, quiet, t)`：从 max(最后有人在附近的时刻, 损坏时刻) 起，满 24 小时为 CREW，满 48 小时为 MENDED。
  - `kind(world, x, y, z)`：爆炸前现场判断。满足三条算地面（GROUND），否则算建筑（BUILDING）：
    1. 头顶到柱顶全是实心；
    2. 柱顶比 5×5 范围内最低的柱顶高不超过 2；
    3. 脚下 3 格是实心。
  - `restore(recorded, placed, empty, ground)`：只往空格（空气、火、液体）里放。城日志有这格的，只在日志状态等于炸前状态时放回；日志没有的，只放回常见地面方块（土、石、沙等）。玩家自己的方块不还。
  - `scaffold(world, broken, max)`：在被炸方块的横向邻格立脚手架柱。
    - 柱子从下方第一块实心之上一直到最高破损处再高一格；碰到东西就截断。
    - 不穿过破损格，也不穿过还要放回的其他损坏格（`World.keep`）。
    - 柱与柱不相邻，高的优先；每个区块柱最多 24 根，每城最多 600 根。
- 游戏端 `campaign/CampaignCityRepair`（顶层类，服务器线程）：
  - `explosion`：记录已建成、不在拆除中的城里（半径 + 16）被炸的方块，存炸前状态 id、地面/建筑、时间。自己搭的脚手架被炸掉只从脚手架表里删，不记成损坏。
  - `tick`（`CampaignCities.build`，城镇开着时每 tick 调一次）：
    - 每秒先把到点的阶段锁存（`due` 只升不降），再看附近有没有人，有人就把 quiet 设为现在。
    - 城被拆或没了：记录丢掉，它的脚手架进孤儿表，区块加载时拆。
  - 干活：一次一座城（轮流，每秒最多挑一次），先在服务器线程外读城日志并 adopt。
    - 每 tick 最多 2000 格，只动已加载的区块，从低往高。
    - 顺序：路面放回 → 建筑旁搭脚手架（该区块及周围 8 个都加载才搭）→ 拆到点的脚手架（只拆还是脚手架的格）→ 本城没有到点的脚手架立在已加载区块里时，放回建筑。
    - 一轮在已加载区块里没活可干，就换下一座城。
  - 文件：`world/data/radaraddon_campaign_roads/city_repair.bin`（gzip，MAGIC `CRPR`，VERSION 1），存档时写，停服时 `clear`。
- 接线：
  - `CampaignProtection.explosion` 加一行，放在路面弹坑之后（已排除城件、只在战役开着时）；
  - `CampaignCities.build` 调 tick，`save` 调 save；
  - `CampaignCityBuild.clear` 调 clear；
  - `status` 每座城加待修行，`node()` 加 `mend` 指令。
- 明确不做：
  - 不走爆炸事件的破坏不记录：CBC 穿甲（`PartialBlockDamageManager`）、火烧掉的方块。
  - 被炸掉的箱子、告示牌等方块实体放回后是空的。
  - 被炸方块照原版掉落物品，城修好后可以再炸再捡，不防刷。
  - 时间不做配置项。

## 4 验收（不许删改）
- `python tools/ai/test_city_repair.py` 全过：
  - 规则 `CityRepairChecks` 38 项全过：时钟（24/48 小时边界、回访重算、新损坏从自身算起）、地面/建筑（街、街下填土、贴墙人行道、墙、屋顶、屋顶中间、屋内地板、路灯、檐下、坡道、窄桥面、19 宽桥面）、放回（城的、玩家的、被改过的、常见地面）、脚手架（落地、只占空格、不穿破损格、不相邻、贴着破损、不超高、有一根从街面立起、数量上限、不占弹坑、破窗台下止步）。
  - 规则变异 9 个全抓（no-quiet、ground-anywhere、no-gap、no-hollow、players-given-back、into-anything、through-holes、touching、in-the-crater）。
  - 游戏端接线源码检查，变异 11 个全抓（没记录、没运行、先清零再锁存、无视攻城、主线程读日志、写未加载区块、拆别人的方块、先修房再拆架、自己的脚手架记成损坏、拆除中的城也记录、不看日志就放回）。
- 回归：旧代码上没有 `CityRepair`、`CampaignCityRepair`，测试直接失败。
- 不回归：`test_city_roof_stairs`、`test_campaign_city_slots`、`test_siege_glue`、`test_campaign_scars`、`test_campaign_capture`、`test_coast_fall`、`test_road_rd12_glue`、`test_city_flak_aim` 全过。`test_campaign_cbc_damage`、`test_campaign_threat_hud` 各 1 项失败，基线 8875c01cc 上同样失败，与本卡无关。
- 类型检查：本卡文件 0 错。
- 游戏内（交整合卡清单）：
  1. 炸一座城的街和房子，`/campaign cities status` 显示待修格数；走到城外 64 格以外，等 20 分钟（或 `mend <城> streets`）→ 街面修好，房子旁有脚手架，日志 `Campaign city N mending: ground X back, scaffolding round Y ...`；
  2. 再等 20 分钟（或 `mend <城> all`）→ 脚手架拆掉，房子修好；
  3. 在城里待着不走，不修；
  4. 在城里放自己的方块再炸掉，不会被还回来；
  5. 重启后计时和脚手架都保留。

## 5 自检
- [x] 已推送，提交号：见第 6 段
- [x] 编译：纯规则 javac 过；游戏端类型检查本卡文件 0 错
- [x] 相关测试全跑，结果见第 4 段
- [x] 回归测试在旧代码上失败（类不存在）
- [x] 无吞异常：读日志、读文件失败都记 warn；新增静态状态在 `clear()` 清理
- [x] 协议、存档键、注册 ID 未改（另存文件 `city_repair.bin`）
- [x] 不违反相关不变量：扫描只读已加载区块，写块只在已加载区块

## 6 结果
- 做了：第 3 段全部。离线已验；编译只做了类型检查（没有构建游戏 jar）；实机待验。
- 11-12 升级（用户"用各种各样地形去测试"）：`test_city_blast.py` 在 13 座城上投弹修复、逐格比对；`CityRepair.kind` 换成新规则，街道判地面 71~100%→95~100%，房屋判建筑 89~97%→98~100%，24 小时路面 87~100%→98~100%。见[真实地形测试台](../../../工作经验/lessons/terrain-bench-1112.md)。

## 7 风险与未知
- 地面/建筑是按地形猜的：19 宽以上的桥面算建筑（48 小时修），陡于 1:2 的坡道算建筑。
- 修理是一座城一座城轮流做的，城日志 adopt 后常驻内存（和屋顶修复一样）。
- 被炸方块的状态 id 存在文件里，换模组列表后 id 会变，和路网日志同样的约定。
