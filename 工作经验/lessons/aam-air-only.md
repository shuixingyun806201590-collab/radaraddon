# 机载雷达搜到地面单位、空空弹打掉 PAC/坦克（AIR-GND-1）

- 状态：离线替身已验；编译、游戏待验（2026-11-04，R2 同日）
- 适用范围：`AirborneRadarBlockEntity`、`SensorScanOps.fillAirborneDwell`、`MissileGuidanceSystem.register/join`、`IrSceneScan`；服务端
- 检索词：空空打地 地面单位 PAC 坦克 据点 机载雷达 下视 CampaignIntel.bodies applyLock AirTargetRule AirTargetCheck isAir 低飞直升机
- 来源：[任务卡](../../docs/ai/tasks/2026-11-04-airgnd1-aam-air-only.md)

## 事实与根因
- 机载雷达内核 overlay 用 `CampaignIntel.bodies` 推**全部**战役虚拟单位（PAC/雷达/TOR/猎豹/T-72/火箭炮/舰艇）；VS 船全收；`applyLock`、空空弹注册、红外场景都没有"目标在空中"判断。
- 近炸不是根因：雷达空空弹只量自己的目标，红外只炸跟踪的热源。问题全在"拿到了地面目标"。
- `getPrimaryLockedShipId()` 无雷达锁时返回 EO 锁号：吊舱锁地面后挂空空弹也会拿到地面目标。

## 修复
- 统一判定 `radar/AirTargetRule`（纯）+`AirTargetCheck`（世界）：战役种类（`PlayerAirFeel.aircraft`）> 非 VS 船体（幽灵/僚机/诱饵/未加载）按空中 > TAOV 类型（直升机算飞机）> 船底离地/海面 >6（`CampaignCiws.airborne`，T-72 同规则）。FakeLevel 按空中（旧行为）。
- 接：雷达驻留在 `CampaignIntel.observe` **之后**滤（战役地图情报不变）；锁定/跟踪掉锁/WSO 黄框/IFF 绿点；空空弹 register+join 只删目标键按无锁飞；红外场景船/生物/战役单位按规则，热焰与太阳不滤；机载挂架 true、单兵旧重载。
- 豁免：ARM 标记辐射源先绑再锁（已绑的目标不受空中闸）；吊舱 `lockEo`；僚机 `fillAirborne`；单兵/舰载/陆基防空。

## R2 用户裁决：闸只在空空链路
- 座舱雷达没有对地/对海模式，按 HUD 选中挂架：选空空弹（aamFamily 13/14/16/17/20）才滤画面/拒锁/掉锁；其他或未选 = 改前。`HudWeaponClassSync` 发 SetAirborneMode 码 13 WPN（协议 375，无新包），服务端只存内存。弹侧兜底不变。
- 升协议要同步 rcws_world_aim / rotor_sync / emals_assets 的协议号断言。

## 边界
- 玩家自建直升机离地 ≤6 格算地面；TAOV/战役直升机永远算空中（停机坪上的 TAOV 飞机也可锁）。

## 无效 / 注意
- 写法要保留 `test_airborne_iff`（`applyLock` 4 参签名、`if (ctx.isOwn(shipId) || isIffFriend` 原行）与 `test_ir_seeker_reset`（`IrSeekerFlight.cue(entity, shipId);`）的源码契约，改成 5 参重载/合并条件会让它们失败。

## 验证
`python tools/ai/test_aam_air_only.py`（`--table` 场景表，`--mutants` 17 个，`--rev 05d4ef01` 应失败）。游戏验收见任务卡第 4 段。
