# B 键跟弹来回抽搐、弹偏离准星、震屏甩视角

- 状态：离线帧模拟已验；编译/实机待验（2026-11-05）
- 适用范围：client/MissileChaseCamController、WeaponChaseSource、WeaponChaseRig、bread/CamerashakeProcedure
- 检索词：武器视角抽搐、跟弹抖、模型偏右下、源切换、丢包外推、camera_shake
- 来源：[WCAM-2](../../docs/ai/tasks/2026-11-05-wcam2-chase-jitter.md)；前置 [跟弹](observer-weapon-cam.md)、[远弹模型](weapon-cam-far-model.md)

## 事实与根因
- 镜头每帧按“客户端副本与服务端外推点 >8 格”二选一。高速弹副本本来就落后 6–10 格，于是频繁换源；跟服务端源时，画出来的副本离准星约 30°。模拟里旧规则 49 次切换、离轴 43°。
- 丢一包后，那一对位姿跨了 2 个周期，却按单周期求速度，外推点前冲后回拉。
- 震屏用 `getMainCamera().getYRot()` 覆盖事件角度。这个值是 Camera.setup 填进去的玩家视线，不是本帧镜头的角度，所以所有自定义镜头在附近爆炸时都会被甩回玩家航向（推测为“能改朝向”的来源）。

## 修复与无效尝试
- 跟“画出来的东西”：有副本就跟副本，>64 格才转服务端，<24 格且持续一段时间才回来；换源用 `glideOnce` 缓动。
- 包周期：EMA 只吃单周期间隔，丢包按倍数算。
- 震屏一律叠加在 `event.getYaw()/getPitch()/getRoll()` 上。
- 鼠标环视是原设计（松手 1 s 回正、不改 chaseDir），别当 bug 锁死。
- 想单纯加滞回但保留 8 格阈值（我先这么做过）：抖动没了，但锁在服务端源时弹仍偏离准星。

## 下次如何验证
`test_weapon_cam_jitter.py`（帧模拟 + 变异）、`test_weapon_cam.py`、`test_observer_weapon_chase.py`（等价跑法里源选择用旧规则替身）。游戏：高速弹近→远→回全程不抖，弹在准星附近；附近爆炸时仍跟弹。

## WCAM-3 WT/WoWS 手感（11-05）
- 用户仍嫌不顺。根因：旧 rig 让镜头位置以 0.05 s 追目标，高速弹下镜头多落后约 25 格，距离随速度伸缩（模拟波动 ≥29.6 格）；跟踪点缓动在急转时偏离弹体。
- 做法：镜头刚性锁在跟踪点上；跟踪点 = 测量值 + 换源偏移（0.25 s 衰减），只有服务端源加 0.12 s 平滑；“懒”只放在航向上（0.35 s）。远处替身画在跟踪点，不画在原始外推点。
- 不要再给镜头位置加平滑，也不要在 20 格处硬跳（切弹由调用方 clearTrack）。验证：`test_weapon_cam_jitter.py`（含旧 rig 对照）。[卡](../../docs/ai/tasks/2026-11-05-wcam3-wt-chase.md)
