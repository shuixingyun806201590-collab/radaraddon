# AI 战斗机近距不开机炮

- 状态：已改（GUN-1），源码契约过；游戏内待验
- 适用范围：`ai/FighterAirPilot`（共享旧版战斗机 AI）、`AiNoseGun`、`deadlystrike/DsGraphProgram`；2026-10-26
- 检索词：`FOX2_MIN` `foxSeenStandoff` `FOX2_PASS_OUT` `SEPARATE` `FIRE_HORIZ` `legacyVirtual` `DsMountedGuns.guns` `learnLease` `[AiGun]`
- 来源：用户 10-26 “ai机noxes（应该是所有机型）近距离不会使用机炮攻击玩家”

## 事实（四层叠加，任何一层都能让机炮哑火）
- **包线逼它跑**：机炮只在 `AiNoseGun.FIRE_HORIZ`=250 m 内出弹。FOX2 包线 85 m 内、每打 2 发红外后到 800 m 前、从没到过 450 m 外时都 SEPARATE；BVR 打完雷达弹后 SEPARATE 到 2.2 km。默认图 node 50 `<85` 也是 SEPARATE。
- **战役 noxes 没有能驱动的炮**：战役船走实物武器（`AiWeaponMode.legacyVirtual`=false），`DsMountedGuns` 只驱动 RCWS 和 TAOV 炮方块，驱动不了 noxes 的 CBC 固定炮 → `ammoAvailable` 为 false。
- **学习租约死锁**：`learnLease` 只 attach 一次。别的模块（DsShotReceipts / DsDecisionAudit / DsJointTasks / DsQueuedWeapon）先给同船 attach、`ShipLostEvent` 退役、或换了船 id → `fireLearned` 每拍 -1，而且没有日志。
- **默认程序（无图，野生 TAOV 机）**：100 m 内才算机炮，300 m 就 extend，只调 RCWS 的 `AiGunStrafe`，飞 STRAFE（偏 55°），导弹打光后直接 DRY。

## 修复
- 两个包线：`<GUN_BREAK`(25 m) 防撞，`≤250 m` 改为 FIRE_GUN，排在所有脱离规则之前；红外打完一轮只退到 450 m。IR 最小射程 `FOX2_MIN` 仍是 85。默认图 node 50 改为 25。
- 战役船没有可驱动炮座（`DsMountedGuns.guns`，每 100 tick 查一次）→ 机头/机尾炮用虚拟 CBC AP+flak 弹，导弹仍走实物。joint/V2/ACM 路径不变。
- 租约：先收养同船已有租约；失效的丢掉重挂；换 id 重挂，不再永久关火。`[AiGun] ship=… hold: …` 每机 10 s 限频一条：no learn lease / learn lease not owned / no drivable mount / learn rule held(range, lead)。
- 默认程序：250 m 内开炮；机头 45° 内目标在前就压上去，不在 300 m 处 extend；导弹打光后仍会打 250 m 内的目标；用 `gunToward`（机炮 BFM）指向目标，并调 `pulseNoseGun`。

## 验证
`python tools/ai/test_ai_close_guns.py`（`--old` 应失败）。游戏内：野生和战役 noxes 被缠斗时 250 m 内会开炮，不再一靠近就飞走；如果仍不开火，看 `latest.log` 里的 `[AiGun]`。
