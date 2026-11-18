# 十几个玩家同时 200 m/s：TPS 掉一半而 MSPT 不高；船撞“墙”后区块暴涨

- 状态：容器已验（真 Forge + VS 2.3.0-beta.10，11-18）；用户整合包运行待验
- 适用范围：Forge 1.20.1；`world/FastPlayerPlace`、`vs2/VsAheadProxy`、`vs2/VsTerrainAhead`；2026-11-18
- 检索词：`多船高速` `TPS低MSPT低` `PlayerTicketTracker` `runDistanceManagerUpdates` `waitUntilNextTick` `fillFromNoise` `backgroundExecutor` `doFill` `待算列顶上限` `fastPlayersPlacedCoarsely`
- 来源：用户 11-18“继续压测 扩大实质”；任务卡 VSPEED-2b（接 [VSPEED-2](vs-overspeed-no-new-chunks.md)）

## 事实与根因（前三条 8 艘以内看不到，12 艘一起出现）
1. **TPS 低、MSPT 不高**：时间花在 tick 之外。原版每当玩家跨区块边界就 `DistanceManager.removePlayer/addPlayer`，随后 `PlayerTicketTracker`（半径固定 32，和视距无关）重算 65×65 个区块的玩家距离。200 m/s 每人每秒十二三次；12 人时服务器线程 40 次采样有 23 次停在 `waitUntilNextTick → pollTask → runDistanceManagerUpdates`。
2. **算地形的线程在等原版**：`NoiseBasedChunkGenerator.fillFromNoise` 把 `doFill` 交给 `Util.backgroundExecutor()`，调用方只是 `join`。原版工作池忙着给玩家做区块时，自己的线程空等。
3. **擦山的列把整列算了一遍**：只需要船底到山顶两三层，却从基岩算到天顶，容器里约 0.5 s 一列，两条线程 75% 的时间耗在几十列上，几千个便宜列排不上 → 待算数顶上限 → 船撞进没算出来的列（VS 当实心）→ 速度归零、不再算“太快”→ 扣住的视野区块一次放回 → 区块 5 万、堆打满。
4. **停船一两秒再起飞，偶发卡死出不来**：船速不到 30 m/s 时 VS 把甲板上的玩家拖过区块边界，Forge 在 `setPosRaw` 里同步加载，服务器线程在 tick 外等 10 s；回来时按挂钟算的“还算快”已过期 → 没人算快 → 保护全撤。判快靠位移历史、保持只按挂钟，是两个病根。

## 修复与无效尝试
- 修 1：太快的玩家（同“不新生成”的判定）离原版记着的区块不超过 2 个区块就不报；超过才报，并放到前方 2 个区块。原版“从哪取出”一律改成真正放的那个区块；慢下来由每 tick 的 `settle` 放回。开关 `fastPlayersPlacedCoarsely`。
- 修 2：反射直接调 `doFill`（`m_224284_`），照 `fillFromNoise` 外面那几步做；找不到则退回原版并告警。
- 修 3：只给“船底那层 … 九个角都空的第一层”造 `ProtoChunk`（自定义 `LevelHeightAccessor`）。每列 0.5 s → 约 15 ms。
- 修 4：按“VS 记着的那条带着它的船此刻的速度”判（`vs2/VsCarried`）；船在动（≥2 m/s）时玩家自己的读不等区块；三个保持时间加“按 tick 数”的等价条件，两者其一成立即可。
- 审查抓到：模组里早有一个钩在同一方法开头的防护（`MixinDistanceManagerNullPlayerSet`），台架没带它；它若先执行会把“从原版以为的区块取出”直接取消，玩家留在管理器里成幽灵。改一个原版方法前先在 `mixins.radaraddon.json` 里搜同目标的 Mixin，并把它们编进台架。
- **无效**：加采样点缓存、按到期先后排队、加线程——方向对但不解决，因为线程根本不是算不过来，而是在等（2）和在算没用的（3）。先看线程在干什么，再谈容量。
- **误判过一次**：把“所有船同时归零”当成 VS 卸船；其实是测试输出里停船标记 `!` 截断了我的正则。
- 不能泛化：截掉下半段后含水层按全局海平面处理，山体内部高处的水可能缺；石头不变。飞得比真山低照样撞山（那不是墙）。

## 下次如何验证
1. TK-017 台架：`EXTRA=11 SRC=player ALT=264 ALT_STEP=4`，船速 200，去回各 40 s。
2. 成功：两程每艘 200 m/s、停 0 次、TPS ≥ 19.5、`pending` 不到 1024。
3. 停船再起飞要连跑几次（偶发）：`WATCHER=1500 EXTRA=5`，回程 TPS ≥ 19.5。
4. 掉 TPS 时先分清：MSPT 高（tick 里的事）还是 MSPT 低（tick 外，`jstack` 服务器线程看 `pollTask` 下面是谁）。
5. 船停了先看停点周围的列是“没给”（墙）还是“都给了且船被压低”（真山）。

## 定位入口
`world/FastPlayerPlace`（+`MixinChunkMapFastPlayerMove`、`MixinDistanceManagerDemandScope`）；`vs2/VsCarried`、`world/RiderChunkGate` 的 `own` / `*Tick`；`vs2/VsAheadProxy.fill / column`、`VsAheadHeights`；`/radar_vsahead` 的两行新状态；`tools/ai/test_vspeed2_place.py`。
