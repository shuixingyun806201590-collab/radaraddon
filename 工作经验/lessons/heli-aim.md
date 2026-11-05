# 控制区直升机：船坞坐标与 AGM 升力指令

- 2026-10-28；HA-2；离线已验，游戏待验。
- 来源：[任务卡](../../docs/ai/tasks/2026-10-28-ha2-heli-aim.md)；`test_heli_aim.py`。
- 范围：ai/tac/Heli*、CampaignAiPilots、OpticalSeekerAdapter 专用入口。

## 已证事实
- 控制区接管到 HeliPilot，不等于普通 TAOV 直升机。先查持杆者再查武器。
- 座椅玩家 position 可达28000000量级；legalShip 用它测战区距离会剔除目标。用 CampaignIntel.playerPos，再取 VsPhysics.pointVelocity；不要把甲板瞄点刷新回船心。
- 旧普通/AGM型只选船；徒步目标漏选。炮弹沿机头，近似提前量缺真实阻力/下坠。复用 JH-1 GaBallistics，真实炮口解同时引导机头与小锥内发射。
- 旧虚拟 AGM 同时写固定 GPS 和跟船标签。GPS 拖尾读冻结点；PN 期望速度方向直接当气动弹轴，不能补偿内核每拍0.025格/tick下坠。
- 全局极速×2.5未补该弹过载；120格/s²、225格/s给出约422格转弯半径。它是放大因素，不等于必须全局加G。

## 修法与反例
- HeliWeapons 独立验证可见的指定玩家/船，绑定既有 VISIBLE 上下文；取消生成不计弹。载具继承速度不能在生成后再重置。
- 只对 HA-2 组合身份（激光弹实体、AI、host、VISIBLE）复用 FleetAimCommand 重力/升力补偿和已有截获解。失锁/过靶仍按光电规则；速度只由原飞行内核推进。
- 玩家速度仅用成功观测的位置差分，重复拍不归零；船用观测点速度。禁止读取隐藏目标真值。
- 无效：只换成普通光电 PN，低仰角仍提前数百格落地；只收紧开炮门会让错误机头永远不开火；加近炸/目标补炸会掩盖错误。

## 证据与边界
- 机炮96例目标高度平面水平误差 p90 136.649→0.097格。
- AGM36例生产内核最近接近 p90 369.601→0.497格；包含实体移动/空气阻力顺序。旧值只隔离固定点分支，不含MGS调度竞争；不是游戏命中率。
- `--before` 必须失败。入口替身覆盖VS座椅、目标刷新、开火门、绑定/取消、友军与FakeLevel。共享机型10个原文件与基线逐字不变。
- 真实VS碰撞、散布、专服异步飞行仍待验；逻辑弹药接管此弹后需重新测适配，不复用旧内核结论。

## AIR-1（11-05）：同一坑没修全——GA / 舰船 / 补位也用 `p.position()`
- HA-2 只给直升机打人加了 `legalHeliPlayer`；同文件的 `legalShip`/`legalPlayer` 与 `CampaignFront.roles` 仍用 `p.position()`，座椅玩家（船坞坐标）的载具对 jh17、直升机对空、战役舰船都"出界"，补位也看不到座椅驾驶的玩家。改用 `CampaignIntel.playerPos`。
- 教训：修一类坐标 bug 时，`grep "\.position()"` 把同类调用点逐个列出、写清"改/不改+理由"（[AIR-1 卡](../../docs/ai/tasks/2026-11-05-air1-seated-player-pos.md) 第 2 段），不要只修报告里那一条路径。
- 测试：`test_air1_seated_player.py` 切真实方法体上桩，`--rev 580b2838` 必须失败；计数/逐字钉改成按调用位置检查（`test_ai_legacy_restore` 诱饵检查）。
