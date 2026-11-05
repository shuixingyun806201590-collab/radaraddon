# 地面 AI：T-72 行进间射击与对战台架"训练"（GV-17）

- 状态：离线台架已验（54 场对战 + test_ground_tac）；游戏内未验
- 适用范围：`GroundPlanner`（weave / weaveNow / moveFireNow / speedCap / repair 烟幕）、`GroundTacRules` move* / weaveHp、`tools/ai/tac_train.py`、`GroundTacBench --rules= --train`；2026-11-04
- 检索词：行进间射击 边走边打 不爱动 换位 绕圈 weave 限速 稳定器 训练 参数扫描 tac_train 抢修 烟幕补放 车体重叠
- 来源：[GV-17 卡](../../docs/ai/tasks/2026-11-04-gv17-move-fire.md)

## 事实与根因
- 不爱动在战术层：到位停车、打 3 发才换位。炮控本来就能行进间开炮（稳定器，车体转速 ≤ 8°/s）。
- 第二轮"54–0"一度来自 bug（限速与"过期"计时漏到所有移动）。逐项二分查明：真正赢困难山脊的是"开往普通射击位时看得见目标也限速 4 m/s、路上开炮"（满速翻坡一炮不发），且受伤 1 发（67 %）后仍要这样打 → 做成规则 `moveFireToSpot`，血量门槛 0.6。
- 倒车换位不能限速：4 m/s 爬着走侧面朝敌，每 3 s 挨一发（tac_angle）。
- 受伤车绕圈就不再"装填退拐角"（开火时不在射击位上）→ 绕圈另设 `weaveHp` = peekHp 0.7。
- 两车 0.15 s 内同时起绕圈段：一辆原地转向车尾扫 ~4 m，另一辆 9 m 外擦过 → 车体盒重叠；20 m 内有友车不绕圈。
- 侧向行驶中断履带：抢修时 `faceThreat` 用剩下那条履带转向，16 s 挪出自己的烟幕；烟幕 16 s 散掉后才补放，空档里挨打。

## 修复与无效尝试
- 有效：抢修不转车体；抢修中烟幕将散（提前 2 s）就补放（同撤退补烟）。修车 25.4 → 20.4 s。
- 无效：倒车换位单独限速 4/6/8 m/s（与基线完全相同）；"过期"计时对所有射击位都按慢速算（城镇对射丢掉退拐角）。
- 无效：每段最长 40 m（多动 2–4 %，但击毁慢、挨打略多，不如不限）。

## 下次如何验证
`python tools/ai/tac_train.py --seeds 9 --sweep v6 --detail`（54 场，第一行是现行默认）；`python tools/ai/test_ground_tac.py`。查某场：台架 `scenarios <名> --rules=k=v;… --replay=DIR --replay-all`，回放里有 `weave` / `overlap with` 事件。

## 定位入口
`GroundPlanner.weave/weaveNow/moveFireNow/repair`、`crew()` 的 `repairRenew`；`GroundTacRules` GV-17 段；`GroundTacBench.override/fightMoveFrac`。
