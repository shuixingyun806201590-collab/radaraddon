# IFF-1 友军弹被己方反导拦截

- 日期：2026-11-04；分支 `fix/iff-intercept`；卡：[IFF-1](../../docs/ai/tasks/2026-11-04-iff1-intercept-friendly.md)
- 状态：替身测试过；**未编译、实机待验**

## 根因
- `IncomingMunitionFilter.ignoreForWarnAndAps` 的 IFF/盟友判断全在 `if (ownShipId != 0L)` 里：陆基 ECS/APS/近防炮不看 IFF。IffRegistry 只按船号存，陆基没有码来源。
- CBC/TAOV 弹只有 `ShipAiFrom`（过滤器不读）；徒步玩家弹无船号。

## 要点
- 友军判断一处：`MunitionIffRule`（纯）+ `LaunchIdentity.facts`；防御方码 = 船码 → 本台码 → 陆基区域码（`StationIff`，32 格最近 IFF 设备，只读已加载 BE）。
- 码 0 永不匹配；本舰判断要求 own≠0（陆基 0==0 不能算本舰）。
- 出膛戳只写已有键 `radaraddon_launch_iff` 且只用船码；本模组弹不加区域/玩家戳——`LaserIlluminationIndex.handheldMatches` 用戳配对手持激光，乱写会让弹不跟未设码的激光。

## 续（IFF-1b / ECS-UI，[卡](../../docs/ai/tasks/2026-11-04-ecs-ui-ciws-tracers.md)）
- 对**飞机**的 IFF 同样曾只在船上判（`CiwsVsTargeting`、`EcsAirContacts`），改用同一个 `defenderCode`。
- 方块实体的客户端特效要画在 BER 的 poseStack 本地坐标里：VS 船上方块坐标是船坞远坐标，按 `BlockPos` 生成粒子会飞到船坞。

- 11-04 断线 `Invalid ECS frame`：`MissileWarningDataPacket.decode` 要求模式 ≤2，ECS-2 追加的「手动」MANUAL=3 一按就踢；天线有效射程 >3000（L 波段 5500）同样踢。解码按 `ApsMode.values()` 放宽、编码夹到 `MAX_RANGE`。教训：枚举追加值要同步改所有解码校验，编码端不得发出解码会拒绝的值。

## 无效/禁止试法
- 改 `rememberLaunchContext`：TC-1 审计钉死；补戳放 LOWEST 出膛钩子 `LaunchIffJoin`。
- 给 CBC/TAOV 弹写 launch_ship：会牵动本舰保护/碰撞透明，只写 IFF 键。

## 验证
`test_ciws_tracers.py`、`test_ecs2_screen.py`（夹具 PNG 预览）。
`python tools/ai/test_iff_intercept.py`：26 场景、25 变异体。
