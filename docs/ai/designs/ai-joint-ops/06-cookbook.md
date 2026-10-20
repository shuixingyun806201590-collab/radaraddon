# 06 套路库（可直接抄）

每条：玩家看到 → 今天的配置（能跑）→ 原语版（`examples/`，J0 后）→ 验收。

## A 机炮双机（今天能跑）
- 看到：两架机炮机一起进场，各自缠斗；被导弹锁就抛干扰、切向。
- 今天：蓝图两架相同；脑方块 V1 程序用 FOX2 默认（名字含 `noxes`+`fox2`）或自写：`START → CFG_SPEED 56 → CFG_YAW_RATE 8 → CFG_WEPKIND 6 → IF_INBOUND(是→CHAFF→TURN_BEAM 70→ENGAGE) → IF_GUN(是→FIRE_GUN) → IF_NEAR(是→FIRE_CLOSE 1) → ENGAGE`；`CFG_POLICY` 难度 3。V2 版见第 3 章 §3 资产文本 + `examples/pair_today.legacy.txt`。
- 原语版：`examples/pair_mutual_support.blk`（J1）。
- 验收：`s1_2v2_fighter` 10 轮，`blueKills−blueLosses` 不低于基线；加 J1 后"被咬 3 秒内反咬 ≥80%"。

## B 四机 AGM 饱和（今天近似）
- 看到：四机对一艘船先后发 AGM。
- 今天：蓝图挂 AGM 挂架（kind 7/8/18/19）≥2；V1 程序含 `IF_AGM_LOCK`（判成 AGM 角色），`CFG_LOCK_CONE 45 / CFG_LOCK_SEC 3 / CFG_TRACK_CONE 75`，`FIRE_FAR` 间隔 20；`CFG_POLICY` 难度 3（齐射 2）。目标为大船（跨度 ≥48）时预约上限 4，四机能同追。AGM 要光学锁（`eo/OpticalAiLaunches`：5000 格、40° 锥、几拍观察）。
- 原语版：`examples/salvo_saturation.blk`（J3）。
- 验收：`-w3.csv` 的 `shotsAgmGate` ≥ 机数×2；加 J3 后发射时间差 ≤40 拍。

## C 鱼雷机三机扇面（今天无）
- 原语版：`examples/torpedo_fan.blk`（J7 + J5）；蓝图：机上鱼雷管方块（不是挂架）。
- 过渡：先用航母包 `racked_torpedo` 验证鱼雷几何（玩家下令）。

## D 野鼬 + 打击机（今天无）
- 原语版：`examples/sead_weasel.blk`（反辐射挂架 kind 15）、`examples/sead_striker.blk`（JDAM kind 3/4）；依赖 J6/J7/J3。
- 过渡：`w3_sead_4v1` 场景先记基线（`targetSilentWindows` 现在应接近 0）。

## E 布雷机 / 布雷舰（今天无）
- 原语版：`examples/minelayer_air.blk`（kind 36–38）、`examples/minelayer_ship.txt`（导轨 kind 1）；依赖 J8。

## F 防空驱逐舰（今天能跑）
- 看到：敌舰开着搜索/跟踪雷达，玩家飞机进 1600 格被锁、吃 SAM；被反辐射弹盯上会关机躲。
- 今天：蓝图 = TAOV 船体与 AI 导航三方块 + 我方搜索雷达 + 跟踪雷达 + 装填的 SAM 挂架（kind 10/11/12/21）或军火核心；策略难度 3（锁 20、冷却 20、齐射 2、射程 2400）。不要装水雷导轨/反辐射挂架（会被泛用路径乱放）。
- 验收：玩家机进 1600 格 30 秒内被锁并遭 1 枚以上 SAM；`[AamSeeker] LOST` 不出现（照射持续）；被反辐射弹盯上出现 `[radar-evade] … SILENT`。

## G 反舰导弹驱逐舰（今天近似）
- 看到：敌舰对 2000 格内水面目标发反舰弹。
- 今天：舰队发射器（Harpoon/Oniks 映射 kind 5）+ 策略难度 3；目标来自船脑最近合法船；开盖延迟的 VLS 目标可能丢（第 1 章 §5，未实测）。`xgetl` 原理图走专用脑（3 发/30 秒）。
- 原语版：J2 船脑脚本化 + J3 多舰齐射窗口。
- 验收：对静止靶船 3 分钟内命中 ≥1；`firstHitTick` 记基线。

## 示例文件总表
见 [examples/README.md](examples/README.md)：8 个文件、新块清单、离线验证结果。
