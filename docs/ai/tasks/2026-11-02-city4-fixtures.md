# CITY-4 复核缓解：城镇模组方块锁住、施工只写一次

- 状态：待审
- 来源：CITY-4 A 档经济复核 §8.4（`2026-11-02-city4-dense-harbour.md`）M1（必须）+ M2（建议同做）；整合会话 11-02 派发
- 执行：Claude Opus 5.5 / 高（本会话）；审查：A 档复核者或整合会话指定
- 准入：推送 GitHub；离线 javac + 测试
- 基线：`integrate-20261014@514a5d53`（含 CITY-5）｜ 分支：`fix/city4-fixtures`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署（游戏代码，需重启服务端）
- 存档：`radaraddon_campaign_cities` 每区追加键 `fixtures`（long[]，旧档读空）和 `planner`（int，旧档读当前版本）；不改旧键、Registry、协议

## 1 改动
- `CampaignCityWork.unpack`：列出 palette 非 `minecraft:` 的位置（`fixtures`，BlockPos long）。
- `CampaignCityWork.write`（M2）：撤销日志 `placed` 里已有的位置跳过——写过的永不再写，重启重跑不会把被挖的方块放回。
- `CampaignCityData`：每区 `LongOpenHashSet fixtures` + 存读键；`fixtures(zone, at)`（同一计划再来不置脏）；`fixture(pos, undoing)`：BUILDING/BUILT 且该区不在拆除中才算。
- `CampaignCityBuild`：定案转 BUILDING 时、重启后重规划完成时登记 fixtures（旧档开工的城由此补上）；`undo` 清空；`fixture(Level, BlockPos)` 给保护用。
- `CampaignProtection.locked` 加 `CampaignCityBuild.fixture`（挖、右键、活塞）；`explosion()` 的 `removeIf` 同样剔除。只在战役开启的主世界生效（与其他战役保护同）。
- 覆盖 CITY-5 海军基地的 Create 吊车（同为非 `minecraft:` 方块），无需另改；测试里确认龙门吊在 fixtures 内。
- 规划器版本（整合会话 11-02 追加）：`CityPlanner.VERSION = 5`；`CampaignCityData` 每区存 `planner`，定案转 BUILDING 时记下。保留不了旧规划器，所以版本不符的施工中城不重规划：`build` 暂停（日志警告一次），`/campaign cities status` 显示"规划器版本不符（建城 vN，当前 vM）：暂停续建，可 undo"；undo 照常（按日志）。已建成的城不需要规划，不受影响。以后改规划结果须把 VERSION 加一。

## 2 验收
- [x] `test_campaign_city_rerun.py`：3/3 过（第 3 项 HOLE 转 PASS）；新增 once 变异（去掉写一次规则）必须重现 HOLE：抓到
- [x] 新 `test_campaign_city_fixtures.py`：真实海岸计划的 fixtures 恰为非原版方块位置，含 CITY-5 坞上龙门吊；锁只在施工中/已建成、拆除中/拆除后/仅选址都不锁、非 fixture 不锁；存读往返、旧档读空、同计划不置脏；规划器版本：施工中版本不符不重规划、已建成不受影响、存读往返、旧档读当前。12 项 + 变异 6/6（collect、state、undoing、save、replan、planner-save）
- [x] `test_campaign_city_build.py`：9 项 + 3/3。新增"已是计划状态的不写不记"一项：M2 之后原 rewrite 变异不再被"重跑不重写"抓到（重跑全跳过），改由这一项抓
- [x] 离线 javac 改动文件只剩 MC/Forge 缺包；`workspace check` 过
- [x] city_checks 61/0、10/10 照过
- [ ] 运行待验：挖/右键/活塞/爆炸打港口炮件与起重机件均无效；`/campaign cities undo` 后可拆；重启后施工不补放被挖处；版本不符时 status 提示且不续建

## 3 风险 / 备注
- 锁按位置：施工因"有人的方块"跳过的 fixture 位置也会锁住那个方块；虚拟跑已把有人方块的列划出规划，实际极少。
- 战役 `/campaign disable` 后锁失效（与据点部件一致，"残骸可拆"）。
- 经验：`工作经验/lessons/campaign-city-fixtures.md`；索引因预算把"远距尾烟"一条移到 `legacy-index.md`。
