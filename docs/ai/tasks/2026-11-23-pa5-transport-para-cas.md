# PA-5 返修：运输机飞控、伞兵出门、队友机不发射

- 来源：用户 11-23 实机反馈（经整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP）；前置 [PA-4](2026-11-20-pa4-airdrop-integration.md)
- 执行：Claude（session_01AcTM7SQkLJMmo7GK6AUvEA）；审查：无（用户 token 紧）
- 分支：`fix/pa5-transport-para-cas`，基线 `integrate-20261014@952bc62c`；不部署

## 1 运输机机动鬼畜（81ac2220）
- 根因：`GaDropRun.command` 直接指向航点，返场时指令方向瞬间反转 180°，TAOV ai_flight 按战斗机角速度执行（筋斗/破 S）；高度环按机下对地高度 1/80 增益追地形，下降指令又被 `GaPlanner.guard` 前视翻成爬升，来回拉锯。
- 修：只改空投机（`p.drop != null`）。航向限速 3°/s、超前机头 ≤12°；返场走跑道（脱离后向一侧大半径回转到 2R 外的三边，过进入点后再回转上航线）；高度保持"空投点地面+DROP_AGL（遇高地抬高到离地 60）"，10 s 一阶、爬升 ≤0.08/下降 ≤0.06、限斜率。
- 验证：`tools/ai/para/test_pa5_transport_flight.py` 闭环（真类+战斗机式飞控替身+起伏地形）：旧码回转 40°/s、高度摆 15 m；新码 3°/s、0.6 m，两次过点、离场；变异 4/4。`test_pa4_drop_run.py` 仍过。
- 运行待验：坡度/转弯半径以 TAOV 实机为准（容器无 TAOV）。

## 2 伞兵"没门"（485c657d）
- 根因在蓝图，不在 PA-2/3：`default-para-transport.nbt` 货舱地板是 copycat 上半砖/倒置楼梯，`HullSnapshot` 记 `H`，`ShipCells.floor` 只认整格 → 舱内无可站格 → `ShipEntries` 为空 → `door_no_door`；机身也完全封闭。
- 修（`tools/ai/para/fix_pa5_transport_blueprint.py`，可重复跑）：舱地板 y=1、x-2..2 改整格机车金属；左舷 z-41/-40 开侧门（整格门槛、两格高、留门楣、门后沿机尾无遮挡）；门旁 (-1,6,-41..-40) 加两格钢索支线使门槛距钢索 4.03 ≤ 4.5（主线不动，PA-4 蓝图检查不变）。
- 验证：`tools/ai/para/check_pa5_transport_door.py` 用真 ParaDoors/ShipEntries/ShipRoute：门 OK、12/12 座位可达；旧蓝图 NO_DOOR。`check_pa4_blueprint`、`jar_ai_blueprint check`、72 项测试过。
- "能出门却跳不出去"：本次没有日志证据；旧飞控转弯中地速方向在船坐标里翻转会让侧门被判成尾门（`NO_CLEARANCE` 抖动），#1 后航线笔直应消失。实机仍跳不出去时要 `[PA2]`/`para` 日志行。

## 3 JF-17 队友机"没打出去"（37bd05a9）——根因未定
- 出处：`GaSupport.after`："呼叫目标这一轮没打出去"＝一轮结束时累计弹数没增加。
- 已排除（无新证据不重试）：PA-4 对 GaDriver/GaPilot/GaPlanner 的改动（只加 drop 分支）；编队（support 不进 GaFlightBook）；loadout 映射；打击点不在船上或在地下 40 m（R6 仿真照常开火）。R6 闭环仿真（真 GaSupport/GaPlanner/AirSupportOps）五型全开火 → 失败在真游戏侧：真 TAOV 飞控下的开火门（火箭 4°/炮 8° 锥）或武器生成（`GaWeapons.*` 返回 false）。
- 本次只加诊断，提示保留：回报括号里写"开火条件满足 N 刻、武器生成/瞄准失败 M 次、最近 R m、结束：…"（`GaPilot.passWhy`）。
- 下一步：实机呼叫一次，按括号判：N=0 → 开火门/航线问题（看最近距离与结束原因）；N>0 且 M≈N → 武器生成失败（查 `GaWeapons` 对应分支与 MW 实体注册）。
- 顺修：`test_r6_sim.py`/`test_r6_wingman.py` 自 PA-4 起编不过，补清单与替身；328+153 项过。

## 状态
- 编译：容器无 libs，未整编；改动 Java 已做单文件语法检查。离线测试见上。容器真游戏台（TK-017）不可用：无 TAOV/vscontrolcraft/copycats/MW jar。
- 运行待验：三项全部。不改 Registry ID/NBT 旧键/SavedData/通道。
