# RLV-3 挂架空空弹真实冷发射（弹射下坠，不再"扔出去"）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审
- 来源：用户 11-02 看 [RLV-2](2026-11-02-rack-launch-seat.md) 的 3D 演示：“效果不太行，很容易穿帮，而且感觉非常僵硬，就好像是把导弹使劲丢出去的”；看过冷发射提案后，用户说“你直接写就行”。这改变了 RLV-2 的“初速不变”约束（仅限 AAM 冷发射）。
- 执行：Claude Opus 5.5 / 高（云会话 session_01AcTM7N3DgYzjJJZGSq8us6）
- 准入：能推送 GitHub；本容器无 libs → 编译未跑，由 Grok 4.6 补编译
- 审查：整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP（Claude Opus 5.5 / 最高）；专责验收：GPT 6 Astra（点火前弹道与初速变化，影响射程/AI 发射距离）
- 基线：`integrate-20261014@4e26958d` ｜ 分支名：`feat/rack-launch-seat`
- 部署：本卡不部署、不跑 reobfJar
- 相关技术卡：已查，无；依赖 RLV-2 的净空穿模规则（`holdForHullClearance`）
- 不许碰：点火后的推力/制导/近炸、`MissileTuning`、射程常数；Registry ID、旧 NBT 键；网络协议；AGM/反辐射/电视/激光挂架（它们不走 `AamDropSafe.markFromRack`）

## 1 目标与玩家可见结果
空空弹从飞行中的载机挂架发射时：弹从挂架座位脱钩，带着载机速度往机腹方向轻轻弹开（4 m/s），保持挂架姿态下坠约 0.5 秒，点火后再加速超出载机。不再是一离架就以相对载机 40 m/s 窜出去，也不会因为箭矢阻力减速而被载机从后面追上、互相穿过。

## 2 已证事实（基线 4e26958d）
- AAM 挂架发射（`CloseMissile1rackgo`、`Missile2rackgo`、`FarMissile1rackgo`）：`shoot(axis, 2, 0)` → `AamDropSafe.markFromRack` → `BreadMissileVsSafety.applyLaunchInertiaNow`：加载机速度、管口加速 `0.32 + min(1.8, |载机速度|×0.55)`、沿轴瞬移 0.55 格。60 m/s 载机上，点火时（10 tick）弹已在挂架前方约 21 格（RlvSim `IGNITE_REL`）。
- 冷发射期间（`tickCount ≤ ignite`）弹是 `AbstractArrow`：原版每 tick 速度 ×0.99（noPhysics 也一样），重力在 noclip 时由 `tickLaunchNoclip` 补 0.05。60 m/s 时每秒少 10 m/s 以上。
- `stabilizeFreefall` 在沿挂架轴速度 < 0.35 格/tick 时往前补；点火后 `tickSuppressFlight` 关重力（`setNoGravity(true)`），各 trail 过程前 10 tick 按 `MissileTuning.boost` 乘法加速，之后由导引头/MGS 制导。
- 演示：https://claude.ai/artifact/QNANFHL8xLJY5Bv99YXsns（“出架方式”切换）。

## 3 设计（已实现）
- 新顶层纯类 `ColdEject`：`EJECT_BPT=0.2`（4 m/s），`MIN_PLATFORM_BPT=1.0`（20 m/s），`FREEFALL_DRAG=0.998`，`IGNITE_ALIGN=0.2`；`use`、`releaseVelocity`、`freefallDragFix`、`igniteVelocity`。
- `BreadMissileVsSafety.applyColdEjectNow(entity, axis, downWorld)`：载机速度（原 `applyLaunchInertia` 的取法抽成 `platformVelocityMps`：僚机 / VS 点速度 / 缓存）≥20 m/s 时，速度 = 载机点速度 + 0.2 × 机腹方向；不加管口加速、不瞬移；照常记 `NBT_VS_SPD`（极速叠加）、`NBT_MUZZLE_D*`、`NBT_INERTIA`；新键 `radaraddon_cold_eject`。低于 20 m/s（地面挂架、停机、悬停）走原来的滑轨发射（`applyLaunchInertiaWith`，行为不变），否则弹会在点火前掉到地上。
- `AamDropSafe.markFromRack` 用 `applyColdEjectNow(missile, launchDir, RackVsLaunch.shipDownWorld(level, rackPos))` 替代 `applyLaunchInertiaNow`。
- `stabilizeFreefall`：已弹射的弹每 tick 速度 ×(0.998/0.99)，抵消箭矢阻力，不做“向前补速”；滑轨发射的弹不变。
- 点火那一 tick（`tickCount == ignite+1`）`igniteColdEject`：保持速度大小，方向向挂架轴转 20%；之后推力、制导全不变。试过 50%：载机边下沉边拉起时，弹停止随载机下沉，被载机压上（RlvSim 9 次撞本机），所以取 20%。
- `RackVsLaunch.shipDownWorld`：船体 −Y 变到世界，地面挂架为世界向下。
- 不做：AGM/反辐射/电视/激光/混装挂架（它们没有冷发射段，仍是 RLV-2 的挂架座出生 + 原初速）；组装体挂架；点火后弹道。

## 4 验收
- A1 `tools/ai/test_rack_launch_seat.py`（RlvSim 调真实 `ColdEject`）：
  - 60 m/s 平飞，点火时弹相对挂架：旧（滑轨）前方 21.4 格、下 2.8；新（弹射）下 4.2、前后 −0.3 → 要求下方 ≥2 格、前后 ≤3 格。
  - 1440 个 ≤1.2 g 场景（载机速度 0–100 m/s、升降、1.2 g 加力、±115°/s 俯仰、物理领先 0–3 tick、舰速继承 100/50/0%）：弹射 624 个，舰速读到 ≥50% 时穿模结束后 10 tick 内撞本机 = 0。
  - 单元：只在 ≥20 m/s 弹射；释放速度 = 载机速度 + 4 m/s 向下、沿挂架轴为 0；点火保持速度、转向 ≤25%。
- A2 接线：`markFromRack` 调 `applyColdEjectNow` 且不再调 `applyLaunchInertiaNow`；低速走 `applyLaunchInertiaWith`；弹射分支无 `setPos`；阻力修正只对 `radaraddon_cold_eject`；点火调 `igniteColdEject`。
- A3 变异：AAM 仍走滑轨、点火转 50%、弹射沿挂架轴推 → 全部被抓到。
- A4 旧代码（4e26958d）上该测试 FAIL 9 项。
- 游戏内检查项（交整合卡）：
  1. 战机 60–100 m/s 平飞、加力、大过载拉起/推杆时发射近/中/远空空弹：弹从挂架座脱钩下坠约 0.5 秒再点火超出；无穿过机身、无撞本机、无自爆。
  2. 地面挂架、停在跑道/甲板的飞机、悬停直升机发射：仍是原来的滑轨发射，不掉地哑弹。
  3. 对比改前：射程、命中率、AI 发射距离无明显变化（点火前约 0.5 秒少了相对 40 m/s 的前冲和管口加速；点火后加速、极速不变）。
  4. 低帧/高延迟服务器上弹的下坠是否平滑（客户端箭体 0.99 阻力、服务器每 tick 校正）。

## 5 自检
- [x] 已推送：见提交说明
- [ ] 编译 —— **编译未跑**（无 libs；`ColdEject`、`LaunchClearance`、`ShipRigidMotion`、`RackSeat` 已 javac 通过）
- [x] 相关测试：`test_rack_launch_seat` PASS（座位 18、仿真 29、接线 20、变异 14）；`launch_ctx_once`、`hull_contact_fuze`、`eo_weapons`、`game_scale_missiles`、`pbk500_lifecycle`、`munition_farflight_runtime`、`vls_gps_heading`、`naval_gun_fixes`、`ai_missile_fuze`、`munition_same_launcher` 全过；`fleet_catalog` 与基线同样失败（编译替身问题，未改）
- [x] 旧代码上失败（9 项）
- [x] 无吞异常；无静态状态
- [x] 协议 / 注册 ID / 旧存档键未改；新实体 NBT 键 `radaraddon_cold_eject`

## 6 结果
运行未验。滑轨发射路径（低速/地面）行为与改前一致；AGM 等非冷发射挂架不受影响。

## 7 风险与未知
- 客户端的箭体仍按 ×0.99 减速，服务端每 tick（updateInterval 1）校正位置；若出现下坠段轻微抖动，再考虑客户端同样修正。
- 点火后速度方向约比挂架轴低 10°，靠原有制导拉回；红外弹若导引头视场以挂架轴为准（`seekerBoresight`）应无影响，实机看是否丢锁。
- 舰速完全读不到（继承 0%）时不弹射（<20 m/s 走滑轨），所以不会出现“挂在原地被载机撞上”。
- 20 m/s 阈值对慢速直升机/螺旋桨机是否合适，实机再调。

## 8 审查结论
