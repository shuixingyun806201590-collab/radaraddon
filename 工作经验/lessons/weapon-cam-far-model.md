# B 键跟弹：飞出客户端范围后弹模型消失 → 客户端替身

- 状态：离线测试已验；编译/实机待验（2026-11-04）
- 适用范围：client/MissileChaseCamController、WeaponCamProxy*、MunitionDisplay；普通跟随视角（非 MITL）
- 检索词：武器视角、跟随视角、远弹模型消失、替身、EntityType.create、assignValues、MissileChaseStatePacket
- 来源：[WCAM-1](../../docs/ai/tasks/2026-11-04-wcam1-far-round-model.md)；前置 [跟弹](observer-weapon-cam.md)

## 事实与根因
- 弹出客户端实体追踪范围后客户端实体被移除，镜头靠 `MissileChaseStatePacket`（每 2 tick）外推继续跟，但没有任何东西在那里画弹。不是追踪范围或包的问题；不改服务端/包。
- 包 yaw/pitch 是视线约定（`atan2(-x,z)`），原版 Projectile 的 yRot/xRot 两个都取反；包 y 已含 `+0.45·bbHeight`。

## 修复与无效尝试
- `WeaponCamProxy`：无客户端活实体时用记住的 `EntityType.create`（不入世界）+ `getNonDefaultValues/assignValues` 抄外观，按镜头同一外推位姿、`AFTER_ENTITIES`、自有 buffer、`isLiveMinecraftLevel` 画。类型在 `EntityJoinLevelEvent` 就记，所以 enterFar 一开始无实体也有类型，不需要包里加字段；从未进过本机范围的弹仍无替身（要做就得改包升协议）。
- 朝向按活实体学 sign + 90° 偏置（`WeaponCamProxyRotation`），模糊样本（0°/45° 倍数、近平飞俯仰）不学。
- 不要在 `computeFollowCamera` 里加代码：OBS-03 位级等价测试按方法原文抽取它；在 `onCameraAngles` 之后另调 `publishFarProxy`。
- 和 `MunitionDisplay` 的远处代理互斥（`drawsDetached`），否则两个模型。

## 下次如何验证
1. `python tools/ai/test_weapon_cam_far_model.py`（真值表、外推==镜头公式、朝向学习、23 个变异）。
2. `test_weapon_cam.py`、`test_observer_weapon_chase.py`（位级等价）。
3. 游戏：B 跟 3 km 外目标的导弹，飞出 ~250 格后模型仍在准星处且朝向正确；回到附近不重复；命中停留/ESC 后无残留。

## 定位入口
`client/WeaponCamProxy`、`WeaponCamProxyRules`、`WeaponCamProxyRotation`、`MissileChaseCamController#publishFarProxy`。
