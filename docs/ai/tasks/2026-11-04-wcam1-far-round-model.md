# WCAM-1 武器跟随视角：弹飞出客户端范围后模型消失

- 状态：待审
- 来源：紧急 bug（用户 11-04 截图：B 键跟弹，高空十字准星和镜头还在跟，弹的模型不见）
- 执行：Claude（WCAM-1 会话）；审查：非本会话
- 准入：推送 GitHub；本容器不能 gradle，编译/实机待验
- 基线：integrate-20261014@cf3b777c ｜ 分支：`fix/wcam-far-model`
- 部署：本卡不部署；不合整合线
- 相关技术卡：已查，无；经验：[跟弹](../../../工作经验/lessons/observer-weapon-cam.md)、[补录](../../../工作经验/lessons/replay-server-feed.md)
- 不许碰：服务端弹逻辑、`MissileChaseStatePacket`/主通道、`computeFollowCamera`（OBS-03 位级等价测试抽取它）

## 1 目标
跟随视角下客户端没有该弹实体时，在服务端位姿上画同类型替身模型；实体回到追踪范围自动切回真实实体；死亡/停留/退出/MITL/位姿过期清掉。

## 2 已证事实
- `MissileChaseCamController#computeFollowCamera`：无客户端实体时镜头靠 `MissileChaseStatePacket`（每 2 tick，`MissileChaseChunkSupport:228/263`）外推 ≤0.25 s；从来没有东西在该位置画模型。
- 包 yaw/pitch 是视线约定（`atan2(-x,z)`/`atan2(-y,h)`），y 已含 `+0.45·bbHeight`；原版 Projectile 的 yRot/xRot 两个都取反。
- `MitlFlightSlot`/`Roster` 只有 entityId/uuid/label，没有类型；`MunitionDisplay` 只给目录内且已转“虚拟”的弹画远处代理。

## 3 设计
- `client/WeaponCamProxyRules`（纯）：`shouldDraw`（跟随视角 ∧ 非停留 ∧ 无客户端活实体 ∧ MunitionDisplay 未画 ∧ 有位姿且 <0.5 s ∧ 类型已知）、`deadReckon`（与镜头同公式）、`extrapolateAngle`。
- `client/WeaponCamProxyRotation`（纯，不可变）：实体 yRot/xRot = sign·视线角 + 90° 整数倍偏置；默认 Projectile(−1,−1)、其他(+1,+1)；见活实体时学，模糊/不合样本不学。
- `client/WeaponCamProxyMemory`：类型、`getNonDefaultValues()` 同步数据、朝向约定。
- `client/WeaponCamProxy`（Dist.CLIENT 订阅）：`EntityJoinLevelEvent` 起记住可跟飞弹（每 4 tick 刷同步数据，≤64）；控制器在 `onCameraAngles` 每帧 `publish`；`AFTER_ENTITIES` 用 `EntityType.create`（不入世界）+`assignValues`+自有 BufferSource 由该类型自己的渲染器画；`isLiveMinecraftLevel` 守卫；目录弹按 `MunitionVisualStyle` 补尾焰。渲染器对脱离世界的副本抛异常时记 WARN 一次并停用该类型（镜头不受影响）。
- 控制器：活实体分支 `remember`；`exit/beginLinger/beginNoSignal/bindTarget/onLogout` 都 `hide()`。`MunitionDisplay.drawsDetached(UUID)` 防重复。
- 网络：**未改包/协议**。enterFar 一开始就没实体时，只要本局该弹进过本机追踪范围（发射时在身边，常见情况）类型就已记住。
- 明确不做：从未进过本机范围的弹（远处他人/远程发射）没有替身——要覆盖需包里加类型字段（主通道升号），本卡不做；客户端实体漂移 >64 格时镜头跟服务端但模型在客户端处（原样）。

## 4 验收
- `tools/ai/test_weapon_cam_far_model.py`：实体在→不画；缺+新鲜→画；过期/停留/退出/MITL/未知类型/MunitionDisplay 已画→清；外推==镜头公式（400 组位级）；跨 ±180 角外推；6 种朝向约定学习与应用；包文件与整合线一致；14 个纯类变异 + 9 个接线变异均被抓（含“未发布”=旧代码行为）。
- 回归：`test_weapon_cam`、`test_observer_weapon_chase`（位级等价 4682 值）、`test_observer_*`、`test_replay_*` 通过。
- 游戏内：B 键跟一枚远射导弹（如 FCR/VLS 打 3 km 外）→ 飞出 ~250 格后模型仍在准星处、朝向正确；回到附近不出现两个；命中停留 1.5 s 期间无替身；ESC 退出后无残留；激光制导 Ordinance 弹分段外观和尾焰在。

## 5 自检
- [x] 已推送：见第 6 段
- [ ] 编译通过：本容器无 gradle/MC jar，**未编译**
- [x] 测试：见第 4 段；`test_eo_reset`/`test_far_lock_fixes`/`test_landing_gear_hud`/`test_munition_client_fx`/`test_observer_replay_pose`(缺 JOML) 在基线同样失败，非本改动
- [x] 无吞异常（渲染器异常记 WARN 并停用该类型）；静态状态登出清
- [x] 协议/存档/注册 ID：未改
- [x] `git merge-tree` 与整合线无冲突

## 6 结果
离线测试通过；编译待验；运行待验。

## 7 风险与未知
- 第三方弹渲染器若读 `level` 中的状态（尾焰粒子在 tick 里）可能只有模型无尾焰；目录外弹没有尾焰。
- 1.20.1 `getNonDefaultValues/assignValues` 签名按 MCP 映射写，编译时核对。
