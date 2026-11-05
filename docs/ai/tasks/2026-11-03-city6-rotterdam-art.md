# CITY-6 城镇按"鹿特丹城市样稿"移植建筑美术

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已交付待审（离线通过；游戏侧未改游戏类，只加资源与纯 Java 城镇核心；Forge 构建与运行待验）
- 来源：用户 11-03（截图 artifact "鹿特丹城市样稿"）"不对吧 是做这个的 你和他的工作好像脱节了"；"你来做 CITY-6，按样稿移植 主要是把美术资源挪过来"
- 执行：Claude（RD-2 执行会话）；允许替代：无
- 审查：主会话 Claude / 高
- 基线：`integrate-20261014@74595090`｜分支 `feat/city6-rotterdam-art`
- 部署：本卡不部署、不合线
- 相关：[PL-009](../plans/PL-009-campaign-cities-20261102.md)（"移植原型 4 版的房型与 Create/CBC 件"）、CITY-1…5 卡、原型分支 `origin/feat/campaign-cities`（289ef4c2，未合线）
- 不许碰：CampaignCityData 格式、Registry ID、主通道；城镇街道 / 港口 / 军港算法（CITY-1…5）

## 1 目标
游戏里的城镇房子就是样稿里的房子：阶梯 / 钟形 / 颈形山墙的砖砌排屋、带店面和雨篷的商店（面包 / 杂货 / 咖啡 / 书店 / 裁缝，室内按行业布置）、富商宅（抬高门廊台阶与铁栏杆）、新艺术住宅、1930 年代现代主义楼、基夫霍克工人联排、带前花园的工人小屋、公寓楼、码头仓库、港口旅馆，以及广场边的市政厅、邮局、学校、消防站、礼拜堂；每户有家具、楼梯、后院（晾衣绳、自行车、菜地）。

## 2 已证事实
- 样稿 artifact（claude.ai/artifact/FKUEahJXt6eFxhjb1BwTkq，10-31）由 `origin/feat/campaign-cities:tools/ai/city-proto/` 的 Python 原型生成：`city_proto2.py`（835 行，立面、山墙、店面、角楼、仓库、教堂、风车）、`city_proto3.py`（817 行，室内、后院、小屋、别墅、公共建筑、公园、市场）、`city_buildings4.py`（632 行，富商宅、新艺术、现代主义、基夫霍克、旅馆、礼拜堂、港口设施）、`city_proto4.py`（地块挑选 `pick(kind)`、生成检查 `postfix`）。该分支从未合入整合线。
- 整合线 `CityHouses.java`（CITY-1，226 行）只有 6 种方盒子房（排屋 / 联排 / 商店 / 仓库 / 公寓 / 塔），样稿建筑基本没移植——这就是用户看到的"黄条砖房"。
- 原型用抽象词汇 `(block, shape, facing)` 绘制（shape 见 `template.html` 的 BOX 表：stairs / stairstop 朝 f 高，plate / door / button 贴在 f 侧 → MC 的 facing 为反向，glass 为玻璃板……），局部坐标系（x 沿立面、z 由立面往里、y 地面层、正面朝北）与 `CityHouses.Local`（u, v, y，正面 v=0）完全对应。

## 3 设计（定死）
- **把原型的房子导成模板（美术资源原样搬）**：`tools/ai/city_art_export.py` 调原型自己的生成函数（`p4.pick` 五种街道性格各 24 个种子 + 6 座公共建筑），跑原型的 `postfix`，把词汇逐项翻成 MC 方块状态（材料族表：砖 / 石砖 / 深板岩瓦 / 石英 / 方解石→闪长岩形状 / 平滑石 / 磨制安山岩 / 红陶→砖 / roof_red→红树木（样稿贴图即红树木板）/ Create 切制石灰岩……；家具：床按头尾拆两格、椅=楼梯、桌=顶半砖、晾衣=旗帜、晾衣绳=绊线、盆栽、作物满龄……；Create 窗→窗格版），未覆盖的组合直接报错不出文件。
- 模板规则：正面以外不超过人行道（z ≥ −1；门廊台阶 / 前花园把房子整体往里推，地块随之加深）；联排房不越出两侧共用墙；每栋记录真实街门位置（无门的仓库 / 消防站把最靠中间的地面门扇换成同木门）；房子所在每一列从地面层到屋顶补空气（坡地不留土）。输出 `src/main/resources/radaraddon/city/rotterdam.bin`（gzip，126 个模板，210 种状态，439 KiB）。
- `CityTemplates`（纯 Java）：读资源；`turn(state, facing)` 随地块转向（facing / axis / 铁轨 shape / 绊线四向连接 / 旗帜 rotation）。
- `CityHouses`：`pick` 按街道性格选模板（主街 main、主街偶尔 cliff、中心附近支路 upper、外围支路 branch、港口 harbour 75%、广场旁 plaza 公共建筑 18%）；宽深 = 模板；`build` 盖章（落在车行道 / 广场格上的台阶、窗台、檐口跳过）；`door` 用模板门位（House.doorY = 地坪 + 门高）。`CityPlanner.lots`：放不下时再挑最多两次（样稿房子更深更宽）；`VERSION` 5→6（旧版本开工的城暂停续建，同 CITY-4 规则）。
- 玻璃板 / 栅栏 / 墙相连靠已合的 `CampaignCityWork.reshape`（RD-5 分支 bddd8d0d；本分支基于整合线，合线时一起）。
- `CityBlocks.fallback`：Create 窗格→玻璃板，切制石灰岩→方解石 / 磨制闪长岩楼梯半砖（保留朝向）/ 闪长岩墙。
- 变异 `MUT_NO_TURN`（模板不随地块转向）。
- 明确不做（后续卡）：教堂（占地 21×49 太大）、风车（Create 风车轴承 + 帆）、别墅、工厂、公园、市场、报亭 / 喷泉 / 电车站等街道家具、海崖城与商港 / 军港场景（CITY-4/5 已有自己的港口与军港）；室内灯（原型 interior_lit 只是预览上色）。

## 4 验收（不许删改）
1. `python tools/ai/city_checks.py` → 先打印 `committed templates up to date`（资源与原型现导出逐字节一致），`production: checks=80 failed=0`、`mutations caught: 11/11`（含 `no-turn`）。
2. CITY-6 门：模板 ≥100 且六种街道性格都有；每个模板有两格高的街门；无格子越过人行道；联排不越墙；方块状态转向正确；每座城每扇街门朝街；每座城 ≥4 种样稿建筑。
3. 原有门全过：密集城 60+ 户且 1/4 联排、车行道与广场上方 5 格无建筑、每扇门开向同高街道、Create/CBC 有原版替身、同种子同城。
4. 预览 `docs/ai/previews/city1/*-iso.png` 是红砖山墙城（与样稿同类）。
5. 游戏内：`/campaign roads test` 的城镇（或战役城镇）出现样稿房型：山墙、白石带、店面雨篷、窗台花箱、百叶、门灯；进门有家具和楼梯，后院有晾衣绳；商店玻璃连成片。

## 5 自检
- [x] 推送 `origin/feat/city6-rotterdam-art`（提交见 git log）
- [x] 编译：城镇核心 + 测试 javac（city_checks 内）；未改游戏侧类（CampaignCityBuild 照旧调 CityPlanner）；Forge 构建待 Grok
- [x] 测试：city_checks 80/0、11/11；city_mod_blocks 正常输出（每城约 1300 个 Create 装饰方块：窗与石灰岩，按 CITY-4 规则城在时上锁）；test_campaign_city_build / fixtures 本机缺 fastutil 跳过（SKIP）
- [x] 存档 / 协议 / 注册 ID：未改；规划器版本 5→6
- [x] 原型文件 `tools/ai/city-proto/` 原样拷入（导出脚本的来源）

## 6 结果
见第 5 段；预览图已更新。离线指标：plain 60 户 / 160 238 块，hill 32 / 103 703，coast 38 / 124 767，valley 33 / 109 152。

## 7 风险与未知
- 城镇方块量比旧版多约 15%（家具、后院、空气）；施工时间按 `city_blocks_tick` 相应变长。
- 方解石 / 石英 / 混凝土等没有原版楼梯半砖，用闪长岩 / 石英形状代替，近看色差。
- Create 窗格在无 Create 时变玻璃板；有 Create 时被 CITY-4 锁住（挖不掉）。
- 游戏内未看过实物，第 4 段第 5 条待验。

## 8 审查结论（审查者填）
