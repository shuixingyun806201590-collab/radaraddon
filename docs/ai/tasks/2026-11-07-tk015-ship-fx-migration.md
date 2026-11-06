# TK015-MIG 船载效果迁到船锚点（TK-015 规则 1）

- 状态：待派｜来源：用户 11-06"一劳永逸"；清单由 LANCE 会话在 fix/lance-ship-beam@386077fd 交付时列出（已合 integrate 2928fb6e）
- 执行：待定（不自动派发）｜审查：整合会话
- 规则：[TK-015](../../../工作经验/tech/TK-015-ship-anchored-effects.md)——船上方块发出的效果走 shipId + 船坞坐标（`vs2/ShipAnchorPoint` / `ShipAnchorCodec` / `ShipAnchor`），客户端每帧按船渲染变换解析。
- 先做：实测一项走原版包的效果（声音/粒子落在船坞坐标时 VS2 客户端 mixin 是否自动移到船上）。会→原版包直接发船坞坐标即可；不会→改走自有包 + ShipAnchorCodec。

## 待迁（路径相对 src/main/java/com/yourname/radaraddon/）
1. CIWS 开火声 `block/entity/CiwsBlockEntity.java:456-477`（muzzleWorld :791）
2. CIWS 炮口火花/烟 `CiwsBlockEntity.java:675-677`、`:709 fireRoundShip`
3. AI CIWS 开火声 `block/entity/AiCiwsBlockEntity.java:248-269`（muzzleWorld :494）
4. AI CIWS 炮口火花/烟 `AiCiwsBlockEntity.java:379-385`
5. 舰炮开火 FX `cannon/naval/NavalCannonFireFx.java:34-37` → `NavalGunFx.java:61-80`（NavalGunFxPacket）；客户端 `client/NavalGunFxClient.java:88-117,263-266`
6. 舰炮 FX 兜底 `cannon/naval/NavalFireFxFallback.java:59-65`
7. RCWS 曳光起点 `rcws/RcwsRoundService.java:279-282`（stationMuzzle `RcwsStationBlockEntity.java:433/477/593`；RcwsShotPacket；`client/rcws/RcwsTracerRenderer.java:35-55`）
8. RCWS 开火声/炮口烟/曳光烟 `RcwsRoundService.java:100-108`、`GunPodCbc.java:135-140`、`RcwsGuns.java:41-45` → `RcwsFireFx.java:24-90`
9. RCWS 红外弹发射声 `rcws/RcwsHeatGuide.java:84`
10. 烟幕发射器 `bread/cannon/SmokeLauncherOps.java:100-105`
11. 干扰弹发射器 `bread/cannon/CountermeasureLauncherOps.java:107-114`
12. 舰空导弹发射架 `fleet/FleetLauncherBlockEntity.java:148-150,223-224` → `fleet/SamLaunchFx.java:13-24`
13. 舰队发射管 `fleet/FleetLaunch.java:34,61-62`
14. 防空发射架 `bread/cannon/AntiairLauncherMountFire.java:71-77`
15. 目标指示器 `block/TargetPointerOps.java:344-352`

次要：激光吊舱光斑 `LaserTargetingPodBlockEntity.java:569-576`；FarRocket/AGM 挂架烟 `FarRocketOps.java:534-538`、`AgmmissilemixedrackgoProcedure.java:36-38`（:54/:81 声音用 BlockPos.containing，船上落船坞）；`ai/AiMissileShip.java:411,454`；`RackLaunchFx.java:18-27`。

独立 bug：`beampd/client/BeamPdBeams.java:94` 用船坞坐标 `Vec3.atCenterOf(be.getBlockPos())`，舱盖声 :97-98、停火声 :107、击杀声兜底 :113 在船上时播在船坞里。

已跟船不用迁：BeamPd 光束本身、CIWS 曳光与 BER 炮口焰、激光吊舱光束、雷达/AESA/声呐视觉、RackReleasePacket、NavalFcPlotFxPacket。

## 验收
- 每项：船以 ≥5 格/tick 移动时，效果出在炮口/发射口，不落后；不在船上的同一方块行为不变。
- 涉及包改动的按通道协议升版本、双端同 jar。
