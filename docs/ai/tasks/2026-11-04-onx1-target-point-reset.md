# ONX-1 舰队弹（ONIKS）飞行中目标点被重置后朝原点飞

- 状态：待审（离线测试过，未编译，实机待验）
- 来源：紧急 bug，用户 11-04“开会话修 ONIKS 目标点的问题”；约束：P-800 近距俯冲不动，鱼雷不处理
- 执行：Claude（ONX-1 会话）；审查：按 [Agent 分工](../AGENTS-ROSTER.md) 指派，不由本会话自审
- 基线：`integrate-20261014@396e8117` ｜ 分支：`fix/onx-target-point`（只推分支，不合整合线、不开 PR、不部署）
- 相关技术卡：已查 tech/INDEX，无目标点专卡；经验 [FSL-1](../../../工作经验/lessons/fleet-sea-level.md)、[SL-1](../../../工作经验/lessons/sam-blind-radar-sync.md)
- 不许碰：SpikeAttack/FleetTerrainAvoidance/FleetTerrainCourse/FleetRadarGuidance（P-800 俯冲与航线）、CampaignCombat、Registry ID、NBT 结构、协议

## 1 目标与玩家可见结果
舰队弹不会再因为目标点变成世界底层的默认点而朝原点飞、爬到上千格高。探针 aim_watch 不应再出现 `TARGET_POINT_RESET`。

## 2 已证事实
- 证据（探针 1.1.6，11-03 两份日志）：实体 5314（当时记为 P-800）、9340 飞行中目标点变成 target=(6,-64,0)，之后朝原点飞了 1094 tick，最高 y=2466 起爆。探针的判定条件是 `target_y <= -60`（`ProbeFuzeWatch.aim`）。
- 舰队弹的转向：发射后面包 trail（`CruisemissiletrailProcedure`，坐标模式下由 `BreadPnSteer.toward` 追 target_x/y/z）；MGS 接管后由 `FleetRadarGuidance.steer(impactAim)` 转向；不归 MGS 管时走 `FleetFlight.hold`。
- **缺陷 A（已确认）**：`ServerEvents.onEntityJoin` 通用分支（类名含 "cruise"，FleetCruisemissileEntity 也命中）每次 join 都会在弹**当前位置**调用 `WeaponAssignment.assignFromRadarNear`，不检查弹是否已有目标。区块重载时 join 会再触发。`assign` 会用新 shipId 覆盖 GuidanceContract，而 MGS 优先读 `contract.shipId()`（MissileGuidanceSystem `shipId = contract != null ? contract.shipId()`）。结果是飞到一半就被附近雷达/指示器/玩家的锁换了目标，可能是虚拟目标（`VirtualTargetRegistry`，ID 10..9999）。MGS 自己的 join 处理（`MissileGuidanceSystem.onEntityJoin`，`ownAim`，用户 10-20）已经有这条保护，ServerEvents 漏了。
- **缺陷 B（已确认）**：写入方 `ServerEvents.updateMissileTarget`（每 2 tick）和读取方（面包 trail、MGS 舰队分支）都不检查目标点是否合理，世界底层的点照样会写、照样会追。
- 能写出 y≈-64 的链：`DesignatorSurface.surfaceY`→`RadarSeaMask.seaLevelAt`，空柱/很低的柱会钳到 minY，再经手动指示/传给跟踪雷达变成虚拟目标，最后被缺陷 A 抢锁。
- 已排除（不会给在飞的舰队弹写目标）：ShipAimSelector.stampAim（只在发射时）、SeekerBrain（只有 Ordinance）、SonarHoming（只有鱼雷）、MissileGuidanceIntegration（只有 groundmissile）、FleetLauncherBlockEntity（只在发射请求时）、CampaignCombat（逻辑弹，世界实体已丢弃）、MunitionRuntime（舰队弹不在 catalog）。
- 读档：舰队弹的目标键都在 ForgeData，会随实体保存/读回；读回时缺键 = 0，不是 -64。真正的读档风险是 join 重新触发（缺陷 A）。
- TAOV/VS 坐标换算：ShipAimAnchor.world 在船未加载时返回 null，回退到 VsShipCache 中心点，不会产生 0/-64。

## 3 设计
- `guidance/RejoinAim`（顶层、纯函数）：`keepsOwnAim(flown, targetShip, aiTargetShip, coordMode, gpsOnly)`：已飞过（`fadongji` 或舰队 flightAge > 0）且已有目标船/坐标/GPS → 保留。ServerEvents 在 `assignFromRadarNear` 之前判断：有自己的船就重新 TRACKED+register+updateMissileTarget（同一条船，保留本舰防护）；只有坐标就直接 return。刚发射的弹（flown=0）行为不变。
- `fleet/FleetAimPoint`（顶层）：`plausible` = 有限且 y > minBuildHeight+1。`guard(entity)` 在 `FleetCruisemissileEntity.tick` 里、super.tick（面包 trail）之前执行：点合理 → 记到可选键 `radaraddon_fleet_aim_*`；不合理且有记忆 → 写回最后有效点；从没有过有效点 → 关掉坐标模式，让 `FleetFlight.hold` 按发射航向飞，再由现有包线/燃尽规则结束。日志 `[fleet-aim]`，首次和之后每 200 次各打一行。
- 写入方：`updateMissileTarget` 遇到不合理的点就不写（所有弹都适用，ship 中心不可能在世界底层）。MGS 舰队分支遇到不合理的 impactAim 走 `continueCommand`（4 tick 内的旧指令，否则 hold）。
- 失导规则为什么选“保留最后有效点 / hold”而不是 SL-1 式自毁：P-800 等反舰弹是发射后不管 + 惯导中段，现有失锁行为（MGS LOST、FleetFlight.hold、MissileBurnout 包线）本来就是继续飞；战役 ONIKS 的 ASM_BLIND_LIMIT=400 也给了很长的盲飞时间。新加自毁会改变正常的跨区块中段行为。
- 存档/协议：只新增可选 ForgeData 键，协议不变。
- 明确不做：P-800 近距俯冲、地形航线、鱼雷、战役逻辑弹、探针。

## 4 验收
- `python tools/ai/test_onx_target_point.py` 必须 PASS（真实 FleetAimPoint/RejoinAim + javac 替身）：
  - G1–G9：正常点不动；(6,-64,0) → 恢复最后有效点；从没有有效点/NaN → 退出坐标模式；超平坦 -60、VS 换算后的远点不动；无坐标模式（ARM）不动；地板跟 minBuildHeight 走。
  - F：飞行模型复现——第 200 tick 目标点被重置后，未加守卫的弹偏离 >1000；加守卫的弹仍命中（≤15）；不重置时加不加守卫轨迹一致。
  - R：飞行中重载保留自己的船/坐标/GPS；刚发射的弹仍可取附近锁。
  - W：接线检查，以及 P-800 俯冲相关 5 个文件和 CampaignCombat 未改。
  - M：13 个变异体全部被杀。
  - `--rev origin/integrate-20261014` 必须 FAIL。
- 回归：fleet_flight、fleet_sea_level、terminal_cancel_audit、own_ship_guard、ai_missile_fuze、sam_blind_radar_sync、bread_vls_guidance、radar_probe、log_spam_guards、new_fleet_weapons 必须 PASS。
- 游戏内（交整合卡）：远距（>3 km，跨未加载区块）海上锁船发 ONIKS/Kh-35U/Kh-32，带探针 1.1.6：aim_watch 不出现 TARGET_POINT_RESET，`[MissileRadarAim]` ship# 全程不变；近距 P-800 俯冲照旧。

## 5 自检
- [x] 已推送 `fix/onx-target-point`@d28023ad（代码），卡片补提交在其后
- [ ] 编译：本容器没有 gradle/MC 依赖，**未编译**；改过的文件做了 javac 语法检查，没有语法错误（符号缺失不算）
- [x] 新测试 PASS；基线 FAIL（7 项）
- [x] 回归 10 项 PASS。`test_fleet_guidance`（替身缺 S25OPhysics）、`test_fleet_runtime`（JOML 路径写死 C:/）、`test_fleet_catalog` 在基线上就失败，跟本卡无关
- [x] 没有吞异常；没有新增静态状态
- [x] 协议/注册 ID/NBT 结构未改（只加可选键）
- [x] `git merge-tree` 和整合线无冲突

## 6 结果
做了：RejoinAim（ServerEvents join）、FleetAimPoint（实体守卫 + updateMissileTarget + MGS 舰队分支）、测试、经验。编译待验、实机待验，未部署。

## 7 风险与未知
- **未知**：源码里找不到能精确写出 (6,-64,0) 的写入方（x/z 是整数，不像经过 shipImpactAim）。可能还有别的上游（例如某个方块 NBT 被 `CruisemissilegoProcedure` 原样拷贝，它会改发射点 0.5 格内任何 CruisemissiletansheEntity）。修好后如果 `[fleet-aim]` 还出现，用 ship= 和 `[MissileRadarAim] center=` 继续查。
- 缺陷 A 的修复对所有面包巡航/通用分支导弹生效：飞行中重载不再被附近锁改写目标。如果有玩法依赖“飞行中重新接锁”，会受影响（审查请确认）。
- 同期“反舰类远距打不中”：远距中段跨区块最多，缺陷 A 最容易触发，可能同源，但未证实。
