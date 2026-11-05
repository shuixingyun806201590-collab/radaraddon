# 城镇 fixtures 跟进：自锁不挡施工、锁不随战役开关、规划器版本

- 状态：待审
- 来源：整合会话 11-02 审 `fix/city4-fixtures` 后的三个跟进
- 执行：Claude Opus 5.5 / 高（本会话）；审查：整合会话
- 准入：推送 GitHub；离线 javac + 测试
- 基线：`integrate-20261014@56dfd255`（规划器版本已由整合会话合入）｜ 分支：`fix/city-fixtures-followup`
- 部署：本卡不部署；合并后由 Grok 4.6 构建部署（游戏代码，需重启服务端）
- 存档：`radaraddon_campaign_cities` 每区追加键 `planner`（int，旧档读当前版本）；`fixtures` 键同上一卡

## 1 改动
1. **bug：城自己的锁挡住自己施工。** `CampaignRoadGround.classify` 在可写判断前问 `CampaignProtection.locked`；fixtures 在转 BUILDING 时就登记了，fixture 格若此时还是石头/土（炮座、梁脚嵌进地形），classify → KEEP("protected")，又不是 `placedByRoads` → 永远不写，模组件缺块。修复：新顶层类 `CampaignCityLock`（锁的判断 + 拆除中标志 + "正在施工的区"），`CampaignCityBuild.build` 写块期间设 `writing = zone`（try/finally 复位），`CampaignCityData.fixture(pos, undoing, skip)` 不算该区。别区的 fixtures 照样挡。
2. **锁不随战役开关。** 原来 `locked` 先看 `active(l)`（战役开启），`/campaign disable` 后已建成的城炮件又能挖。改为：活的主世界里，城的 fixtures 只看城状态（施工中/已建成、非拆除中），与战役开关无关；`explosion()` 先剔 fixtures 再看 `active`。释放办法：`/campaign cities undo <区>`（命令发出即清空 fixtures；战役关闭时城的 tick 不跑，方块的恢复等战役重开）。据点部件"关战役后残骸可拆"的规则不变。
3. **规划器版本**（已由整合会话 cherry-pick 为 integrate@56dfd255，本分支不再含）：`CityPlanner.VERSION = 5`；每区存 `planner`，定案转 BUILDING 时写；施工中且版本不符不重规划、暂停（日志警告一次），`/campaign cities status` 提示"规划器版本不符（建城 vN，当前 vM）：暂停续建，可 undo"；已建成的城不需规划不受影响。改规划结果须 VERSION+1。

## 2 验收
- [x] `test_campaign_city_fixtures.py` 14 项 + 变异 7/7：新增"fixture 格原为泥土时仍被本城施工写入（真 `CampaignRoadGround` + 真 `write`，保护替身照真实现先问 `CampaignCityLock`），写完后锁住"，变异 self-lock（不跳过本城）抓到；规划器版本 4 项，变异 replan、planner-save 抓到
- [x] `test_campaign_city_rerun` 3/3 + once；`test_campaign_city_build` 9 + 3/3；`test_campaign_road_runtime` 21 + 3/3；villages、node_relocate 5/5、ground_campaign 126 门照过；`city_checks` 61/0、10/10
- [x] 离线 javac 改动文件只剩 MC/Forge 缺包
- [ ] 运行待验：嵌进地形的炮座/梁脚格照样放下；`/campaign disable` 后炮件仍挖不掉、炸不掉，`/campaign cities undo` 后可挖；版本不符时 status 提示且不续建

## 3 风险
- `writing` 是服务器线程上的静态标志；施工循环异常也由 finally 复位。
- 战役关闭时 undo 只立即解锁，不立即恢复地面（城 tick 随战役开关）。
