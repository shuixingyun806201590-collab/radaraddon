# BLAST-6 批量破坏方块：坑内部不逐块通知邻居，炸完统一通知坑边

- 状态：待审（编译通过；替身测试通过；游戏待验）
- 来源：用户 2026-10-28 看完 [BLAST-5](2026-10-28-blast5-fast-rays.md) 的三个后续选项后选了 3："做3吧"。选项原文："按区块整段写方块（FastAsyncWorldEdit 的做法），最快，但坑内部不再逐块触发沙子、流体、邻居更新，需要你同意"。
- 执行：Claude Opus（本会话）；审查：GPT 或 Fable（不是本会话）。
- 基线：`integrate-20261014@736118eb`｜分支：`fix/boom-observer-cam`（续），合入 `integrate-20261014`。
- 部署：本卡不部署；由 Grok 4.6 从整合线部署。协议、存档键、注册 ID、SavedData 格式都不变，新字段全是瞬态，只改服务端。
- 前序：[BLAST-5](2026-10-28-blast5-fast-rays.md)、[BLAST-3](2026-10-27-blast3-exact-destruction-scheduler.md)。经验：[射线与破坏开销](../../../工作经验/lessons/blast-rays.md)。

## 1 目标
- 破坏方块更快：每发爆炸炸坑时不逐块通知邻居，最后一块炸完后，只给坑边还站着的方块统一通知一次。
- 下面这些照旧：VS 船体和地形碰撞体、光照、方块实体清理（箱子内容物照常掉出）、POI、客户端同步、掉落、CBC 伤害、过期格子钩子。

## 2 为什么不直接写区块数据（FAWE 的完整做法）
直接改区块数据会绕过 `LevelChunk.setBlockState` 上的所有钩子，包括：
- VS 的船体和地形碰撞体（地形上会留下空气墙）；
- 方块实体移除（箱子内容物不掉、Create 网络不更新）；
- POI；
- 本模组的过期格子钩子 `MixinDestructionBlockRevision`。

所以改用 `setBlock` 加 flag 18（`UPDATE_CLIENTS|UPDATE_KNOWN_SHAPE`），批量清除类工具也常这样做：只去掉逐块的邻居通知和邻居形状更新。

## 3 改动
- **`DestructionBreaker`（新）：**
  - `breakBlock` 与 `Level.destroyBlock` 相同（破坏粒子和声音、掉落、留下的流体、`BLOCK_DESTROY` 游戏事件），只是 `setBlock` 的标志从 3 改为 18；
  - `settle` 补做 `Level.markAndNotifyBlock` 在标志 3 下的工作：`blockUpdated`（含 Forge 的 NeighborNotifyEvent）、旧状态的间接形状更新、新状态的邻居形状更新和间接形状更新。
- **`WeaponDestructionService`：**
  - `destroy` 改用 `breakBlock`；
  - `brokenCells` 返回本表中已碎的格子（方块已不是表里那个状态；未加载区块的格子跳过）；
  - `settle` 只处理坑边格：至少有一个已加载、非空气、且不是本发炸碎的邻居；
  - 接触伤害立即结算的单块，碎后马上 `settle`；
  - `MAX_COMMITS` 2048 → 8192，限速主要靠时间预算（每 tick 2–15 ms 不变）。
- **`DestructionJob`：** 最后一块提交之后进入坑边阶段（`settle`），每步最多 `PHASE_CELLS` 个表格，全部完成才算任务结束。游标是瞬态：重载后从头再跑一遍，重复通知不改变结果。

## 4 行为变化（用户已同意）
- 坑内部方块之间的连锁反应没有了：坑里的沙子、流体、附着方块不再随着逐块挖开而触发。
- 坑边的反应推迟到这一发最后一块炸完：沙子落下、水流进来、火把和铁轨掉落。大当量的提交可能跨几个 tick，延迟就是这几个 tick。
- 附着在坑内方块上、本身也被炸到的方块，作为爆炸格子按剂量碎（按掉落概率），不再先被邻居更新弹掉。

## 5 验证
- **Forge 编译：** `DestructionBreaker`、`DestructionJob` 0 错误；`WeaponDestructionService` 改动行 0 错误，另有 8 个是缺 CBC 包，原本就有。
- **`tools/ai/test_weapon_destruction_settle.py`（新，2111 项）：** 夹具里的 `DestructionBreaker` 记录每次破坏和通知。验证了：
  - 所有破坏都走 `breakBlock`；
  - 最后一块提交前不通知任何邻居；
  - 被通知的格子恰好等于坑边格，每格一次；
  - 坑内部和只裂未碎的格子不通知；
  - 卸载区块里的格子和邻居不算；
  - 接触伤害立即通知；
  - 坑边阶段中途存档、重载后仍全部到位。

  两个变体（不跳过坑内部、每次提交都通知）都被抓到。示例坑（he14）：碎 1636 块，通知 597 块，跳过 1039 块（63%）。
- **回归：** `test_weapon_destruction`（6213）、`_commit`（42）、`_queue`、`_backlog`、`_rays`（14 场景逐位一致）、`check_destruction_inventory`、`test_ship_damage`、`test_ai_ship_damage`、`test_campaign_kill_hud`、`test_munition_same_launcher`、`test_ur77_line_charge` 通过。
- **`test_campaign_scars`：** 原来就失败，`33bd9472` 改了条件写法后测试仍逐字匹配旧写法；已把匹配串改成现写法，行为没变，现通过。
- **计时（替身，地形按坐标生成）：** 50 发同一 tick 落地，下表是全部出坑所需 tick。

| 场景 | BLAST-5 健康 / 已卡 | 现在 健康 / 已卡 |
|---|---|---|
| he18 间距 4 | 22 / 129 | 24 / 131 |
| he18 间距 48 | 49 / 152 | **26** / 183 |
| he30 间距 6 | 48 / 230 | **31** / 224 |
| he30 间距 64 | 99 / 316 | **60** / 376 |

- **替身计时的局限：** 替身里破坏一个方块几乎不花时间，所以省掉邻居更新的收益要在游戏里才看得出。健康服务器上的提升主要来自上限放宽。已卡的几组受时间预算限制，并且多了坑边阶段，略慢一点。单 tick 偶发 25–40 ms 尖峰，GC 日志确认是夹具的 GC 停顿。

## 6 游戏验收（Grok 部署后，运行待验）
1. 炸地面：坑形与以前一致；坑上方的沙子和沙砾在爆炸结束后落下；旁边的水流进坑；坑边的火把和铁轨掉落。
2. 炸船（含停在地面上的船）：船体破口、VS 质量和碰撞随之更新，没有空气墙或幽灵方块。
3. 炸带箱子的结构：箱子内容物照常掉出；Create 机器被炸后，相连的网络正常断开。
4. 50 发 18 威力一轮：健康服务器上约 1–2 秒内全部出坑；spark 看 `WeaponDestructionService.tick` 和 `DestructionBreaker` 的占比。
5. 客户端：大齐射时没有明显卡帧；如果出现鬼方块（客户端显示与服务端不一致），记录位置。

## 7 未做 / 风险
- 游戏里破坏一个方块的真实开销仍未测；8192 的上限要等 spark 数据再调。
- 每 tick 改的方块更多，客户端区段重建负担变大（原版 TNT 连锁也是这个量级）。
- 服务器已卡时仍超过 2 秒；要再快，只能把射线放到工作线程（BLAST-5 卡第 7 段）。
- 坑边通知会调用原版的 `neighborChanged`。邻居所在区块若未加载，原版会同步加载它（逐块破坏时也一样）；这次只有坑边格会触发，次数比以前少。
