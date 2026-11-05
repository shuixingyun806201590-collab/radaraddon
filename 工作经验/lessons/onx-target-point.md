# 舰队弹目标点变 (6,-64,0) 后朝原点飞（ONX-1）

- 状态：离线测试过；**未编译、实机待验**；根因只部分确认
- 适用：`FleetCruisemissileEntity`（P-800/Kh-35U/Kh-32 等舰队弹）、`ServerEvents.onEntityJoin`；2026-11-04
- 检索词：TARGET_POINT_RESET、aim_watch、target_y=-64、重载抢锁、assignFromRadarNear、坐标模式
- 来源：[任务卡](../../docs/ai/tasks/2026-11-04-onx1-target-point-reset.md)；探针 1.1.6 日志 11-03（实体 5314、9340）

## 事实
飞行中 target_x/y/z 变成 (6,-64,0)，之后朝原点飞了 1094 tick，爬到 y=2466 才起爆。y=-64 就是世界最低高度。

## 已确认的缺陷（是否就是这一例：未确认）
1. `ServerEvents.onEntityJoin` 的通用分支不管弹有没有目标，都会在弹**当前位置**调用 `assignFromRadarNear`。区块重载时 join 事件会再触发一次，远程飞行时这几乎是常态。新的锁会覆盖 GuidanceContract，而 MGS 优先读 contract 里的 shipId，所以飞到一半就换了目标（可能是指示器或虚拟目标）。MGS 自己的 join 处理在 10-20 已经加过 ownAim 保护，这里漏了。
2. 目标点写入方和读取方都不检查目标点是否合理：落在世界底层的点照样会被面包 trail、MGS 舰队分支拿去用。

## 未知
源码里找不到能**精确**写出 (6,-64,0) 的路径。有一条链能写出 y≈-64：`DesignatorSurface`→`RadarSeaMask` 在空柱上取到 minY，再进虚拟目标，最后被 join 抢锁；但经过 shipImpactAim 后 x/z 会带小数，和日志不完全对得上。下次查 `[MissileRadarAim] ship#/center=` 和新加的 `[fleet-aim]` 日志。

## 修复
- `RejoinAim`：已经飞过（fadongji/flightAge>0）、本来就有目标船/坐标/GPS 的弹重载时保留原目标，重新登记自己的船。刚发射的弹不受影响。
- `FleetAimPoint`：目标点必须有限，且 y > minBuildHeight+1（超平坦地面 -60 仍然有效）。不合理时恢复最后一个有效点（惯导记忆）；从来没有过有效点就退出坐标模式，按发射航向 hold，最后由现有包线/燃尽规则结束。没有学 SL-1 新加自毁：反舰弹本来就是发射后不管 + 惯导。
- 写入方 `updateMissileTarget`、MGS 舰队分支不写/不追底层点；P-800 近距俯冲、地形航线没改。

## 验证
`python tools/ai/test_onx_target_point.py`（真实类 + 飞行模型，13 个变异体；`--rev` 基线必 FAIL）。实机：探针 aim_watch 不应再出现 TARGET_POINT_RESET；如果出现 `[fleet-aim]`，说明仍有上游在写底层点，记下 ship=。
