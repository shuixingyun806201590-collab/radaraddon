# 观战/回放跟弹：锚点随弹、共用追尾镜头、录像 v3

- 状态：生产替身测试已验；游戏/真实 VS/多人未验（2026-10-26）
- 适用范围：observer/、client/observer/、WeaponChaseRig、MissileChaseCamController；观战通道 v2、录像 v3
- 检索词：跟弹、武器视角、远距导弹录不全、录像停录 96 MiB、Camera.setPosition m_90584_、clientTrackingRange
- 来源：[OBS-03](../../docs/ai/tasks/2026-10-26-observer-weapon-cam.md)

## 事实与根因
- 客户端只看得到/录得到自己跟踪范围内的实体：弹的 clientTrackingRange 16–24 区块，而观战锚点钉在船上方 16 格，远距导弹飞出后既看不到也录不到。修法是让**服务端锚点**随弹走（setPos+resetPosition+chunkSource.move，与跟船同一路径），不是客户端插值或扩大跟踪范围。
- 录像停录是估算问题：每弹每帧按 800 B 估且每帧新建弹种字符串；实际对象约 128 B，UUID/弹种可共享。

## 修复与无效尝试
- 追尾镜头抽成 `WeaponChaseRig` 后用“旧控制器方法原文 vs 新 rig”同输入逐帧位级比对锁手感；**先确认测试场景真的打到每条分支**：初版地形桩只拦下行射线，clip 回拉常数变异仍通过，改成上下都拦后才失败。
- 服务端发射归属只用唯一命中：多船包围盒重叠、从盘加载一律 0，不按“最近”猜。
- 回放消失事件只写“消失”，不写命中；v1/v2 没有速度时用相邻样本求切线，不改文件。

## 下次如何验证
1. `python tools/ai/test_observer_weapon_chase.py`：位级等价 + 回放跟弹。
2. `test_observer_network.py`（通道 v2 + 服务端跟弹）、`test_observer_replay_v3.py`（旧版 ReplayIO 写 v1/v2 再新码读）、`test_observer_recorder.py`（内存公式）。
3. 游戏：观战按 9/V 跟远距导弹全程、录像航迹完整、终点停 3 秒回船；B 键武器视角手感对比。

## 定位入口
`client/WeaponChaseRig`、`observer/ObserverServer#followMunition`、`client/observer/ReplayChase`、`replay/ReplayMunitionTrack`、`replay/ReplayIO`（v3）。

## OBS-07 F8 观战鼠标"油滑"（11-04）
- 现象：鼠标停了视角还继续转，甩快了不知道转到哪。
- 根因：`ObserverController.captureMouse` 只改目标（orbit/elevation），相机球面 `sphereYaw/spherePitch` 以 0.10 s 半衰期追目标，90° 甩动停手后还要再滑约 60°。
- 修：同一步也加到 `sphereYaw/spherePitch`（俯仰按夹紧后的实际步长），鼠标 1:1 随动随停；平滑只剩载具自身运动。武器跟弹视角（9）未改：仍有 0.05 s 位置平滑和 1 s 不动自动回正。
- 验证：`tools/ai/test_observer_mouse_follow.py`（旧逻辑停手后漂 61°，新逻辑 0°）。编译/实机待验。

## WCAM-1 远弹模型（11-04）
飞出客户端范围后模型消失 → 客户端替身：见[远弹模型](weapon-cam-far-model.md)。

## WCAM-2 抽搐（11-05）
见[抽搐/偏心/震屏](weapon-cam-jitter.md)。
