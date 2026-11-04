# CITY-18 港口城建筑（照片学风格）；屋顶缺一层 / 有缝

> 给执行者：这张卡就是你的提示词。第 3 段的设计已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：离线全过，实机待验
- 来源：
  - 用户 11-03（实机截图）："他们的屋顶都有问题 所有房子的屋顶都缺失一层"
  - 用户 11-04："然后是你去网上搜索一下港口城市的建筑照片学习风格搭建房子 然后我看你的3d演示"
  - 看预览时："绿色铜穹顶有点问题 上面的阁楼只剩个墙了"；"然后是这里 屋顶缺一层 有缝"
- 执行：Claude（主会话）；审查：主会话 Claude / 高
- 基线：`feat/city7-rotterdam-facades@d4f98a41`（RAIL-1 之上）｜同分支；不部署、不合线
- 不许碰：Registry ID；CampaignCityData 格式；主通道；路网 `PLAN_VERSION`
- 相关：[经验：屋顶缝](../../../工作经验/lessons/city-roofs.md)、[CITY-17/RAIL-1](2026-11-03-rail1-station-seams.md)、[CITY-15](2026-11-03-city15-interiors-trees.md)

## 1 目标
1. 照港口城的照片学风格，给 harbour 类（海岸城的码头行）加新建筑。
2. 修"屋顶缺一层 / 有缝"，再加一道门禁，以后的模板不会再出同类问题。

## 2 已证事实
- 参考照片来自 Wikimedia Commons：
  - Bergen 的 Bryggen：彩色木屋，山墙朝码头；
  - 汉堡的 Speicherstadt：红砖哥特仓库，铜屋顶，阶梯山墙，角楼；
  - 鹿特丹的 Hotel New York（荷美航运公司旧址）：钟楼，铜穹顶；
  - Hoorn / Harlingen 的码头立面：阶梯山墙、红窗板；
  - 阿姆斯特丹的 pakhuizen（运河仓库）。
- 模板只在离线时由 `city_kit.py` 生成 `rotterdam.bin`，游戏照 bin 盖房。
- 规划器版本不同的在建城会暂停（`CampaignCityBuild` STALE，可 undo）；建成的城不回头改。
- 屋顶缝的根因见经验卡：屋脊列少一块，楼梯井挖穿木板屋顶，还有几处山墙和门头没封。

## 3 设计（定死）
- **码头木屋** `wharf_house` ×10：
  - 宽 7/9，正面是竖立的去皮原木板，五种颜色；
  - 白色转角板，陡山墙上沿一道两格厚的白色封檐板；
  - 小窗内凹，窗下一格白窗台，不凸出；
  - 顶部有吊货门和吊杆，底层是店面或门。
- **仓库** `speicher` ×4：
  - 宽 13–17，6 层红砖，每层一道深色砖带；
  - 拱窗，不做凸出窗台；中间一列装卸门，两侧壁柱；
  - 铜屋顶，屋脊顺着码头；
  - 中间是阶梯山墙，后面有一段横向 2:1 铜坡顶接进主屋顶（不再是孤零零一面墙）；山墙台阶上立尖饰；
  - 角楼高出屋顶 8 格，带砖带和窗，铜顶；
  - 小铜老虎窗不碰角楼。
- **航运公司** `shipping_office` ×2：
  - 棕砖，砂岩腰线，拱心石窗，不做凸出窗台；平屋顶加檐口；
  - 5×5 钟楼：四面钟盘画出指针，铜穹顶，金顶。
- **红窗板商人屋**：`gabled(red=True)` ×6。
- **屋顶修复**：
  - 四处坡顶的屋脊列也放 top-1 整块：`gable_roof`、cornice_house、`warehouse_big`、教堂中殿；宽 ≤4 的 `gable_roof` 整体抬高一格，阁楼留 2 格净高；
  - `fix_flights` 不挖上方一两格就见天的木板；
  - 补上：公寓前山墙和后墙檐下、邮局和市政厅檐下侧墙、工厂锯齿顶下的后墙、教堂门廊顶和门头、白楼/邮局/市政厅/码头仓库的门头。
- **漏缝门** `city_kit.leaks()`，写进 `validate()`：
  - 外面的空气只穿过空气向里泛洪；
  - 进到有顶的格子、离开口 ≥4 步的算室内漏风；
  - 超过 `LEAK_MAX`=20 格报错；树冠不算顶。
- `CityPlanner.VERSION` 21→22。
- **明确不做**：已建成城的屋顶补修（要做另开卡，可仿 RD-9 补接缝）。

## 4 验收（不许删改）
1. `python tools/ai/city_kit.py --check` 通过（含漏缝门和 CITY-15 门/楼梯/房间检查）。
2. 撤掉屋脊修复后，漏缝门至少报出一个模板。
3. `python tools/ai/city_checks.py` 全过：production 全过，变异全部被抓。
4. `python tools/ai/rail_checks.py` 全过（它用城的规划器）。
5. `docs/ai/previews/city18/` 有新港口建筑的 3D 图，还有一张屋顶修复前后的对比图。
6. 不改 Registry ID、NBT、CampaignCityData 格式、主通道；改规划结果就提升 `CityPlanner.VERSION`。

## 5 自检
- city_kit：175 个模板（harbour 33→55），validate 无问题。
- 漏缝门：修前每栋坡顶房 300–1000 格室内漏风，修后只剩露天音乐亭 13 格、柱廊 8 格、电车亭。撤掉屋脊修复后 101 个模板报错。
- 渲染：码头街景（水面视角和俯视）、仓库、木屋街景、航运公司、屋顶前后对比。

## 6 结果
- city_kit --check：通过。
- rail_checks：production 90/0，变异 6/6。
- city_checks：production 434/0，变异 23/23（含 CITY-15 家具门：宽 4 的房子抬顶前有一栋只剩 3 件）。
- 预览：`docs/ai/previews/city18/`（quay-eye、quay-iso、speicher-iso、wharf-eye、office-eye、roof-compare）。
- 游戏端只改了 `CityPlanner.VERSION` 一个常量和 bin 资源，未构建游戏 jar；实机待验。

## 7 风险
- 已建成的城保留旧屋顶缝。要么 `/campaign cities undo` 后重建，要么另做补修。用 v21 开工的在建城会暂停，需要 undo。
- 木屋用去皮原木，可燃。铜块用的是涂蜡的已氧化铜，颜色不会再变。
- 仓库高约 36 格，比其他 harbour 模板高；规划器只按宽度选模板。
