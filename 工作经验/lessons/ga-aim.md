# 对地机打不准：弹道各自解，别靠机头和直线提前量

- 状态：替身/机动台已验（test_ga_aim）；游戏待验
- 适用范围：`ai/tac/` GaPilot、GaWeapons、GaBallistics、GaSense，jh17 / jh17-s25（战役与 /cai spawn 同路径）；2026-10-28
- 检索词：jh17 打不准 落点 70 格 机炮沿机头 火箭下坠 S-25O 引信 deltaMovement 玩家速度 JH-1
- 来源：[JH-1 卡](../../docs/ai/tasks/2026-10-28-jh1-ga-aim.md)；`tools/ai/test_ga_aim.py`

## 事实与根因（替身按游戏代码逐 tick 飞，3000 局随机俯冲）
- 机炮沿**机头**射（AiNoseGun.spawnAlong），门限 8°。300 m 外机头追的是火箭的"扣本机速度"瞄点（rocketLaunch），jh17-s25 600 m 内追 S-25O 抬高的瞄点（heavyLead 抬 ½gt²）。浅俯冲里 1° 机头误差 ≈ 斜距×δ/sin γ 落到地上：修前机炮离目标中位 27–54 m（jh17）、50–67 m（jh17-s25，平均偏远 +61～+82 m），p90 100 m 以上。这就是"70 多格"的主体。
- 火箭弹燃尽后每 tick 掉 0.005 格（Rocket_trailProcedure CRUISE_GRAVITY），GaPlanner 注释写"无下坠"；方向从机身中心连线、弹从 20 m 外炮口出。修前 p90 26 m、偏近。
- 玩家速度取服务端 `getDeltaMovement()`：站立读 (0,-0.0784,0) 格/tick（=-1.57 m/s），走动读不到水平速度 → 每发瞄点压到地下 1.6 m/s×飞行时间，浅俯冲偏近 10–20 m。
- S-25O：heavyLead 不扣本机横向速度，且引信离地 5 格就炸（偏近）。修前 p90 62 m。
- 已排除：TAOV 原生 ai_weapon/gun（ai_air 静音后不 tickAI，只认红石，反编译 TaovAIBase/AIWeaponBlockEntity）；KinematicShipVelocity 残留（GA 机走物理）；VS 船/世界坐标混用（都是世界坐标）；打击面中心/编队偏移（打击面以目标为中心 ±25 m，僚机 lane ±20/40 m 是设计）。

## 修复与无效尝试
- GaBallistics：照游戏三种弹的逐 tick 公式（常量由测试对源码核对），牛顿法解发射方向，从真实炮口、带炮口处本机速度、按飞行时间给目标提前量；S-25O 瞄点抬 4 格对引信。
- 机炮：子弹沿解出的方向出（AiNoseGun.lay，只 GaPilot 设），离机头超过 8° 就不打；其它驾驶员不变。
- 玩家速度改由服务端位置差分（GaSense.playerVel，瞬移清零、着地无竖直分量）。
- 不做：收紧机头门限（游戏里机头跟不准，只会不开火）；在玩家处生成爆炸（作弊）。

## 下次如何验证
`python tools/ai/test_ga_aim.py`（`--old` 必须失败）；游戏内见 JH-1 卡第 4 段。

## 定位入口
`GaBallistics.solve`、`GaWeapons.rocketAt/heavy/gunLay`、`GaPilot.tick` 开火段、`GaSense.playerVel`。

多轮后打高 / 不开火（盘旋转入几何）见 [JH-2](ga-multipass.md)。
池复用、RK、JDAM/BOMB 偏投见 [HA-3/GA-B](air-strike-lifecycle.md)。
