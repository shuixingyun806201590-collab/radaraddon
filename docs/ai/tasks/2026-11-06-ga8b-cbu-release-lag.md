# GA-8b 集束 / 高阻弹通场在服务器卡顿时投不下去

> 用户 11-06 截图 "JH17-CBU-12：呼叫目标这一轮没打出去，再进一轮" + 原话 "投不下去"，附 latest.log。

- 状态：待审
- 来源：用户直接需求（RADIO 续；机型是 [GA-8](2026-11-05-ga8-jh17-cbu.md) 的 jh17-cbu）
- 执行：Claude（RADIO 会话）；审查：按 AGENTS-ROSTER 由集成会话指派；改动落在空中 AI 负责的 `ai/tac/Ga*`，已按 [TK-014](../../../工作经验/tech/TK-014-campaign-air-ai.md) 不变量（规划器只加输入、机动台镜像同步）
- 准入：推送 GitHub；容器内无 gradle（编译/实机待验）
- 基线：`integrate-20261014@f1715861f` + CBU-AT（同分支 `feat/cbu-anti-tank`）
- 部署：本卡不部署
- 不许碰：通场飞法、高度门、平飞门、横向 5 m 门、枚数 / 间距、开罐、协议、存档

## 1 现象与证据（日志行号为用户 latest.log）
- 8447 `Ground-attack AI flies player support ship 224 (loadout 5)`（CBU 装载正确）；8502 发现目标；之后两次"这一轮没打出去"（8570、8657）、8680 呼叫 120 s 作废；全程没有"开火"里程碑。
- 紧挨着两次失败前：8568 `Can't keep up! … 2004ms or 40 ticks behind`（17:56:11.9 → 12.6 第一次失败）、8649 `2259ms`（17:57:19 → 17:57:22 第二次）；全程多次 40–56 tick 落后（8601、8677、8681）。没有异常（`GaWeapons.cluster` 失败会静默返回 false，但罐体生成路径与 KG 挂架相同、无失败迹象）。
- 通场诊断 `note()` 只进 `LOGGER.debug` 与 `/radar_ai strike show`，latest.log 看不到是哪道门挡住。

## 2 根因
- `GaPlanner` 通场投放窗口 `window = max(2, 速度/20 + 1)`：按一拍 1/20 s 算"本拍飞过的距离 + 1 m"；预测落点越过 `slot + window` 就"错过投放窗口，重新进入"。
- VS 物理线程按真实时间 60 Hz 飞（经验 [wheel-server-lag](../../../工作经验/lessons/wheel-server-lag.md)、[vs-wheels](../../../工作经验/lessons/vs-wheels.md)）；服务器一拍卡 0.3–1 s，飞机照样飞出 30–100 m，预测落点一下跳过 6 m 的窗口 → 第一枚就"错过" → 整轮 0 枚。
- 闭环复现（`test_r6_sim` 的 GA 替身 + 每 0.5 s 主线程卡 0.3 s）：7 轮里 5 轮"错过投放窗口"0 枚，整架次只投 5 枚、呼叫 209 s；不卡时每轮 8 枚。

## 3 修复（已实现）
- `GaPicture.dt`（新输入，0 = 1/20 s）：本驾驶员上一拍到这一拍的真实秒数；`GaPilot` 用 `System.nanoTime` 量，限 0.05–1 s。
- `GaPlanner` 通场：
  - 窗口改为"一真实拍的飞行距离 + 1 m"（`速度 × dt + 1`）。
  - 本串已投出第一枚后，被卡顿跳过的槽位按每拍一枚补投，直到越过最后一个槽位。
  - 第一枚仍必须落在自己的窗口里：正常拍晚进入 / 侧进照旧重进，不会一次倒空。
  - 高阻弹六枚同一分支，同样受益。
- 机动台 `tac_viewer.html` 的 ga_planner 块逐行镜像。20 TPS 下与原行为完全一致（dt=0 / 0.05）。

## 4 验收
- `tools/ai/test_ga_cbu.py` 62 项：
  - 新增 300 张卡顿局面，加上原 800 张，Java↔机动台 1087/1087 一致；
  - 卡顿拍后的第一枚放出，同一局面按 1/20 s 拍则"错过窗口"；
  - 串中被跳过的槽位补投；正常拍晚到的第一枚照旧重进；
  - 新增 4 个变异体全部被抓：窗口改回 1/20、不补投、第一枚也补、机动台窗口改回。
- `tools/ai/test_r6_sim.py` 328 项：
  - 新增 jh17-cbu 卡顿整架次（每 0.5 s 卡 0.3 s）：两串 16 枚，呼叫 38 s 完成；
  - 新增变异体"GA-8b 回退"被抓。
  - 原四机型 + jh17-cbu 整架次与自检不变。
- 回归：
  - 通过：`test_ga_planner` 202、`test_ga_flight` 28、`test_ga_aim` 29、`test_r6_wingman`（GA-8 改写表追加 GA-8b 三行，其余改动仍失败）、`test_radio_r1`、`test_cbu_anti_armor`、`test_cluster_sub_ops`；
  - `test_ga_multipass` 的 1 项失败在未改的整合线基线上逐字相同。
- 游戏内检查项：
  - ① 服务器卡（`Can't keep up`）时叫 jh17-cbu 打标记点，每轮仍投 8 枚、呼叫完成；
  - ② 不卡时与原来相同；
  - ③ jh17-bomb 六枚高阻弹同样；
  - ④ `/radar_ai strike show <船号>` 看"集束弹本轮剩 x/8"。

## 5 自检
- [x] 已推送（见交付消息）
- [ ] 编译通过：容器无 gradle；纯核心（GaPicture/GaPlanner）离线 javac 过，GaPilot 只用 `System.nanoTime` —— gradle/实机待验
- [x] 相关测试全跑（第 4 段）

## 6 风险与未知
- 卡顿后补投的几枚间隔会比 20 m 密（一拍一枚），一字带局部变短。
- 单拍卡超过 1 s 只按 1 s 算：飞过整串长度（约 140 m）时这一轮照旧重进。
- 若游戏里仍投不下，下一步要 `logs/debug.log` 里的 `Ground attack ship <船号>:` 行（通场转入 / 结束原因），或 `/radar_ai strike show <船号>` 截图。
