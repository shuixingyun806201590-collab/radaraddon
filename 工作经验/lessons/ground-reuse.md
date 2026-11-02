# 地面 AI：TAOV 船号复用、存蓝图丢炮塔、AI 烟看不见（GV-12）

- 状态：根因有日志证据，离线台架 / 往返测试已验；游戏内未验
- 适用范围：`GroundShipReset`、`MixinAIPoolArenaKeep`（discard RETURN）、`GroundGunRegistry`、`GroundTacTest`、`GroundTurretGraft`、`tools/ai/t72_turret_graft.py`、`SmokegrenadeexplodeProcedure`、`GroundSmokeWorld`；2026-11-03
- 检索词：第二次召唤 不瞄准 一直打烟 船号复用 pool reuse 同号 旧单位 蓝图保存 炮塔消失 no cannon block 移植 graft 烟看不见 sendParticles 32 m 空爆
- 来源：[GV-12 卡](../../docs/ai/tasks/2026-11-03-gv12-reuse-graft-smoke-urban.md)

## 事实与根因
- TAOV 回池后**同一个船号**会发给下一辆（8 号 00:50:18 回池、00:51:08 新车还是 8 号）。回池的船体仍在世界里，按 `shipById` 判"车没了"永远不成立。凡按船号存的状态（挨打、火控条目、履带排、驾驶员、测试单位）都会被新车继承：出生 6 ms 就放烟、两个 AI 开一辆车、`attach` 返回旧条目。
- 清理点放在 `AIPool.discard` 的 **RETURN**：HEAD 被战役 / 竞技场取消的不会到 RETURN，不会误清活车。
- TAOV `AISchematic.create` 只拍船上方块；炮塔组装后炮身 / 炮塔壳是装配体实体，存出来只剩炮座 + companion。启动时数据包版先载、同名文件夹版跳过；存档那一刻内存里的蓝图被换成缺炮塔版。
- TAOV 蓝图格式：`block_data` 读 `0..size-1`，`saved_be_tags` / `super_glue` 读 `element_0..count-1`，`repairAt` 只放 `y_bound` 内的层——补方块要同时改这些。`read_nbt` 的 DOUBLE 是原始 8 字节。
- `ServerLevel.sendParticles` 不带长距只发 32 m 内玩家；AI 烟在 100 m 外"一点都没有"。

## 修复与无效尝试
- 有效：回池清所有按船号的地面状态；新造好的车先删同号火控条目；误伤走廊跳过本车位置 2 m 内的"友车"（防同类重复单位）。
- 有效：随包受保护参考蓝图（`ground_ai/t72_turret_ref.nbt`）造车时补炮塔，只放空格；打包工具 add/sync 默认补。
- 有效：烟粒子逐玩家长距发；AI 烟弹炮塔顶出膛、离地 1.5 m 空爆。
- 无效：齐射 4 / 5 发（偶数中线有缝 / 墙太宽挡自己炮线），见卡第 3 段。

## 下次如何验证
`test_ground_blueprint.py`（graft:*）、`test_ground_tac.py`（unit lane_own_spot_clear）；游戏内日志 `[GV-12] ship N went back to TAOV's pool`、`grafted the reference turret`、`test tank … held 15 s without a shot — …炮 阻塞原因`。

## 定位入口
`GroundShipReset.pooled`；`GroundGunRegistry.onServerTick`（drainFinished）；`GroundTurretGraft.graft/parse`；`t72_turret_graft.graft`；`SmokegrenadeexplodeProcedure.send/puffCloud`。
