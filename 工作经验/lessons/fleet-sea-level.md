# 舰载反舰弹远离目标入海：未加载区块无限爬升

- 状态：离线仿真已验，游戏待验（FSL-1）
- 适用范围：`fleet/FleetTerrainCourse`、`FleetTerrainAvoidance`；世界飞行倍率 2.5x/2x；2026-11-02
- 检索词：fleet-burst liquid no-dose、y=232、未加载区块、getChunkNow、0.25 爬升、过靶入海、Oniks Kh-32
- 来源：[FSL-1](../../docs/ai/tasks/2026-11-02-fleet-sea-level.md)；服务端日志 11-02（a9742c93）

## 事实与根因
结束点在目标**后方**100+ 格、比目标低 25 格，同刻弹高 y≈232：是高空过靶后 hold 下坠入海。地形前瞻 96–192 格只要有一列未加载就固定 0.25 爬升，无上限；远离玩家的航段基本全未加载，弹一路爬到 200–2000，直到离目标 24 格才允许下压。2.5x 速度下转弯半径 650–1400 格，拉不下来 → MISSED → 入海。

## 修复与无效尝试
未知列改为有界隆起（已知最高列/海面 +24，斜率仍 ≤0.25），并在目标下滑线（8°+1.5·v² 拉起距离）内不再托高。只做 12° 无速度项：Kh-32/58/31P 仍 10/256 过靶；1x 速度旧测试永远测不出（必须套 `MissileFlightScale.WORLD_DEFAULT`）。

## 下次如何验证
1. `python tools/ai/test_fleet_sea_level.py`（256 例+3 变异）。2. 游戏海上锁船发 Oniks/Kh-32，看 `[MissileRadarAim]` pos y 不再 >150。3. `[fleet-burst]` 无 shipAt=0 且 y<63。4. 远山区复查撞山风险。

## 定位入口
`fleet/FleetTerrainCourse.scan(...,targetY,...)`、`FleetTerrainAvoidance.course`；TK-002。
