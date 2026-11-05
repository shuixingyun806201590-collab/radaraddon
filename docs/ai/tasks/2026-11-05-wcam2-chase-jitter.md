# WCAM-2 武器跟随视角来回抽搐、模型偏离准星

- 状态：待审
- 来源：紧急 bug（用户 11-05 实机，部署包 647e346c 含 WCAM-1）：B 键跟弹“来回抽搐，甚至还能改变视角朝向”；截图导弹偏画面右下。
- 执行：Claude（WCAM-1/2 会话）；审查：非本会话
- 基线：integrate-20261014@480d6d3a ｜ 分支：`fix/wcam2-chase-jitter`
- 部署：本卡不部署；不合整合线
- 相关技术卡：已查，无；经验：[跟弹](../../../工作经验/lessons/observer-weapon-cam.md)、[抽搐](../../../工作经验/lessons/weapon-cam-jitter.md)
- 不许碰：服务端、包/协议、`computeFollowCamera` 以外的 OBS-03 等价部分

## 1 目标
跟随视角镜头连续、不回跳；画出的弹（客户端实体或 WCAM-1 替身）留在准星附近；鼠标按原设计环视、松手 1 s 回正、不改航向。

## 2 已证事实 / 根因
- 证实（代码 + 帧模拟）：`computeFollowCamera` 每帧按“客户端实体与服务端外推点 >8 格”二选一，无滞回。高速弹的客户端副本本来就落后 6–10 格，镜头每几帧换一次源；跟服务端源时，画出来的是客户端副本，偏离视轴（模拟旧规则 ≥43°，与截图“偏右下”一致）。>20 格的切换还会硬跳。
- 证实（代码）：远处靠服务端位姿外推时，丢一包后 `cur-prev` 跨 2 个周期，却按 EMA 单周期（≈100 ms）求速度，外推点会前冲再回拉。
- 推测（代码路径确定，未实机复现）：`CamerashakeProcedure`（附近爆炸、BVR 等）用 `getMainCamera().getYRot()`（=Camera.setup 里玩家的视线）覆盖本帧 yaw/pitch。跟随视角下震屏期间镜头被甩回玩家航向，即“能改变视角朝向”。
- 鼠标：10-22 原设计（WT 式）是环视，松手 1 s 回正，只转相机、不改航向（chaseDir），保留。
- 离屏传感器画面（Rcws/潜望镜等）渲染时也会触发 ComputeCameraAngles，会额外推进一次跟弹 rig。

## 3 设计
- `client/WeaponChaseSource`（纯）：有客户端实体就跟它（跟随画出来的东西）；超过 64 格（卡住或丢失，10-22“视角还在原地”）立刻转服务端；在服务端源上待满 0.5 s，且连续 0.25 s <24 格才回来。实体缺失或位姿过期时不算漂移，清掉锁存。另有 `periods/nextBase`：按到达间隔判断跨了几个包周期，EMA 只吃单周期间隔。
- `WeaponChaseRig.glideOnce()`：同一枚弹换源时，>20 格也缓动过去（200 格内）。不调用它的观战/回放行为不变。
- 控制器：`SOURCE.select` + `glideOnce`；`onServerState` 中 `poseGapNs = posePeriods × poseBaseNs`；`onCameraAngles` 遇到 `CameraOwnership.feedCapturing()` 直接返回。
- `CamerashakeProcedure`：在本帧事件角度上叠加抖动（yaw/pitch/roll）。
- 未改包/协议/存档。

## 4 验收
- `tools/ai/test_weapon_cam_jitter.py`：生产类帧模拟，6 个种子，含近距、远距、飞出、回来、急转 70°/s、延迟和丢包 15%、卡住副本。新代码：源切换 ≤4、无加速度尖峰、每帧转向 ≤1.3°、无回跳、模型离视轴 ≤5.5°。旧规则同输入：切换 ≥49、离轴 ≥43°（回归在旧代码上失败）。另含滑接、鼠标回正与航向不变、滞回单测，8 个变异 + 4 个接线变异均被抓。
- 回归：`test_weapon_cam`、`test_weapon_cam_far_model`、`test_observer_weapon_chase`（等价跑法里源选择用旧规则替身，其余仍 4682 值位级一致）、观战/回放相关全过。
- 游戏内：B 跟高速导弹全程（近→远→回），镜头不抖、弹在准星附近；附近爆炸震屏时镜头仍跟弹；鼠标环视松手 1 s 回正。

## 5 自检
- [x] 已推送：见第 6 段
- [ ] 编译：本容器无 gradle，**未编译**
- [x] 测试见上；`test_legacy_blast_shield`/`test_naval_gun_reset`/`test_torpedo_airdrop` 基线同样失败
- [x] 无吞异常；协议/存档/ID 未改；新静态状态在会话开始、切弹时重置

## 6 结果
离线通过；编译待验；运行待验。

## 7 风险
- 64 格进入阈值比旧的 8 格宽：客户端副本慢慢漂移时，镜头最多偏 64 格才换源（期间跟的是画出来的弹）。
- 震屏改为叠加，会影响所有受 Camerashake 影响的镜头（吊舱、观战等），这是预期修正。
