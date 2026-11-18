# VS 船 100 m/s 以上：撞“空气墙”、掉 TPS、越飞越卡

- 状态：容器已验（真 Forge + VS 2.3.0-beta.10，11-18）；用户整合包运行待验
- 适用范围：VS 2.3、Forge 1.20.1；`vs2/VsTerrainAhead`、`world/RiderChunkGate`、`world/ChunkDemand`、`ai/AiFarKeep`；2026-11-18
- 检索词：`高速船` `空气墙` `未加载=实心` `light票` `LIGHT ticket` `区块积压` `getChunk managedBlock` `PlayerTicketTracker` `addTerrainUpdates` `noNewChunksWhileFast`
- 来源：用户 11-18“通过技术升级解决，而不是限速”；任务卡 VSPEED-2（接 VSPEED-1）

## 事实与根因（三件事，缺一件都不行）
1. **撞停**：VS 只在区块开始 tick 后才把它交给物理，没交的分段在 Krunch 里当实心。船比区块加载快，就撞在“还没加载”上。
2. **掉 TPS**：船飞起来后，船上实体的每次读世界（眼睛处流体、碰撞、群系、Forge 在 `Entity.setPosRaw` 里加的那次 `getChunk`）都落在没加载的区块上，`ServerChunkCache.getChunk → managedBlock` 让主线程等生成。不只玩家自己的 tick：按玩家位置取点的刷怪器、VS 的拖拽与射线、票等级够了就开始 tick 的世界实体也一样。
3. **越飞越卡**：原版玩家票“同时 4 张、离开视野就撤”管不住高速。区块被要求完整的那一刻，生成流程自己给它挂一张 `light` 票（等级等同完整），做完光照才放——视野扫过的每块最终都会生成到底，玩家走多久都一样。单船 250 m/s 飞 40 s：`light` 票 2400 张、已加载 2.1 万块、堆 +1.5 GB，随后集中存盘（1 s 级停顿，见过一次 100 s）。

## 修复
- 物理地形先于区块：`ServerShipWorldCore.addTerrainUpdates` 接受没加载区块的更新。走廊（船体包围盒沿速度扫过的全部区块列）里 VS 还不认识的列，后台线程问世界生成器（高空：最终密度 27 个点 ≈ 2 ms；可能够到地面：对一个不属于世界的 `ProtoChunk` 跑 `fillFromNoise`），结果以“空 / 稠密”分段交给 VS；真区块 tick 时 VS 自己覆盖。不加载、不生成、不挂票。
- 被高速带着的实体不等区块：`ServerChunkCache.getChunk` 头部，区块没加载且门开着时，`create=false` 返回 null，否则返回 `EmptyLevelChunk`。门：正在 tick / 移动“快”的实体，或被问的区块在快玩家 12 区块、快船 14 区块内。
- 高速时不新生成：`DistanceManager$PlayerTicketTracker.onLevelChange(JIZZ)` 头部拦住“给票”，除非这块及周围 4 格都已存盘完整（`ChunkScanAccess.scanChunk` 只读 `Status`）；慢下来 2 s 后用原版同一个方法交还。`AiFarKeep` 三种票同一规则。

## 无效 / 踩过的坑
- 限速、走廊挂票（VSPEED-1）：生成追不上，用户不接受。
- 走廊只取中线一列：船侧在区块边界时照撞。
- 按“每 tick 位移”判快：补 tick 时位移≈0（门关上又去等区块，越等越落后）；玩家位置还会在“自己的移动包”和“带着它的东西”之间来回跳（20 m/s 的船上被判成快）。改看最近两段各 ≥0.2 s（墙钟）的净位移且同向（`RiderTrack`）：来回跳抵消，一次传送只占一段。连续计数、按步长识别传送都会在稳定高速时误关门。
- 拦票时按“离玩家多远”判断是不是快玩家的视野：原版视野中心跟的是玩家自己的移动包，高速时落后实际位置好几个区块；要用 `getLastSectionPos`，并且只问“有没有不快的玩家在看”。
- 交还票时优先级不能超过原版票等级（节流器只有 46 个队列）；别的模组的视野票（C2ME）交还要限流，一次全放等于重造积压。
- 非玩家按自身位移判快：箭、炮弹、导弹都算，它们读未加载区块会读成空气穿过地形。只认“骑乘着快的东西”，弹体被 tick 时门关。
- 向存储线程查不存在的区域会留下空 `.mca`：先看文件在不在。
- 测试陷阱：VS 只给 `PlayerList` 里的玩家附近的船保持加载（196 格外卸载），测试里没有玩家的船“停住”其实是被卸了；VS 测试船同高度对飞会顶住。

## 下次如何验证
1. `python tools/ai/test_vspeed2_ahead.py`、`python tools/ai/test_ai_terrain_tickets.py`（后者 `--old` 应失败）。
2. 游戏内 `/radar_vsahead`：给出的列数、门回答的次数、被按住 / 交还的视野区块数、查盘次数。
3. 容器真游戏：`tools/ai/vspeed2/realvs/`（方法见 TK-017）；看每秒行里的 `holders`、`light` 票数、`all` 各船速度。
4. `-Dradaraddon.vsahead.trace=true`：日志每 5 s 列出门关着时仍在等区块的调用者。

## 定位入口
`vs2/VsTerrainAhead.java`（give / ask / sweep / carries）、`vs2/VsAheadProxy.java`、`world/RiderChunkGate.java`、`world/ChunkDemand.java`、`mixin/Mixin*Rider*.java`、`mixin/MixinPlayerTicketTrackerNoNewWhileFast.java`、`ai/AiFarKeep.java` pulse。任务卡 `docs/ai/tasks/2026-11-18-vspeed2-physics-terrain-ahead.md`。
