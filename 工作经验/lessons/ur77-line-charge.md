# 长索武器：一条持久记录 + 纯显示事件 + 游标结算

- 状态：源码 + javac 替身 + Forge 实编（新包）已验证；整项目构建与游戏待验
- 适用范围：`linecharge/`（UR-77 排雷索），以后任何“沿线/走廊”武器；integrate-20261014；2026-10-26
- 检索词：排雷索 UR77 长索 走廊 连续起爆 去重 截断 未加载等待 WeaponSpectacle 伤害 粒子预算 种类码78
- 来源：[UR77-1 卡](../../docs/ai/tasks/2026-10-26-ur77-line-charge.md)；`tools/ai/test_ur77_line_charge.py`

## 事实与根因
- 200 m 索不能做成 200 个实体或逐点 `WeaponSpectacle.broadcast`：后者经 `WariumBlastFx.trigger` 带伤害/击退，45 个视觉点会叠 45 次伤害。做法：服务端一条 SavedData 记录（≤96 点、游标、去重集合）+ 一次纯显示包。
- 实测缺陷（已修）：结算遇未加载列“等待 60 s 后跳过”若每列重置等待，一整段未加载区块会逐列各等 60 s（替身：5000 tick 只跳 4 列）。等待只在成功读到一列时重置。

## 修复与无效尝试
- 伤害只在服务端按 16 m 段随起爆前沿查已加载实体，UUID/船 ID 进持久去重集合；存档重载从游标续算，不重放。视觉 LOD 不影响伤害。
- 方块走 `WeaponDestructionService.damageCell`（保护/战区/CBC 规则在服务内），不直接 setBlock；只读 `getChunkNow`，不默认平地、不强制加载。
- 新弹种码先查 FCR-W1 的 `FleetRackKinds`（60–77）与 `DsWeaponSlot`（50–52）；谓词先 `FleetRackKinds.base()`。

## 下次如何验证
1. `python tools/ai/test_ur77_line_charge.py`（74 项）与 `--old`（须失败）。
2. 进游戏：平地 200 m、3 格墙截断、未加载远端、存档于起爆中重进，确认同一生物只掉一次血。
3. 多索同爆看粒子上限与帧率；专用服双端同 jar。

## 定位入口
`linecharge/LineChargeRun`、`LineChargeLevelWorld`、`LineChargeServer`、`client/LineChargeFx`、`tools/ai/import_ur77.py`。
