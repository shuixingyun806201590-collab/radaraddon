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

---

# RLV-4 返修（用户 11-02 实机："感觉还是不太行，对自己做的要求高点"）

- 基线：`integrate-20261014@4dcbf036`（含 RLV-3 合并 85b27b8b，已部署海猴 D3DD3D51）｜分支 `feat/rack-launch-seat`
- 做法：独立审查代理只读代码审 RLV-2/3（不给结论），逐条在源码核实后修。

## 已核实并修复
| # | 问题（玩家看到） | 根因 | 修法 |
|---|---|---|---|
| 1 | 弹在本机旁边时，客户端里弹"卡住、没尾焰"或"凭空消失"，远处才爆 | 客户端没有发射舰 ID，`tickClientNoclip` 第 8 tick 强制 `setNoPhysics(false)`；服务端还在穿模（RLV-2 hold），客户端箭体先撞本机 → 下坠期变哑弹（本地）/ 点火后 `discard` | 客户端 `clientHullHold`：8–100 tick 内，任一已加载船 2 格内有体素就继续穿模（`ShipVoxelNear.anyShipNearClient`，同一套 `LaunchClearance` 线段） |
| 2 | 每次挂架发射，第 8 tick 弹停顿一下（冷弹射时看成载机甩开弹 3 格又跳回） | 结束穿模时在客户端 `snapOldTransform`（xo=x） | 客户端结束穿模不再重置 |
| 3 | 点火这一帧机头突然下压 10–15° | 渲染在点火 tick 从"锁挂架轴"直接切到实体朝向 | `AamMissileRender`：下坠期机头每 tick 下沉 0.5°（≤5°），点火后 6 tick smoothstep 过渡到航迹 |
| 4 | 挂架 GUI 点火延迟 ≠10 时客户端点火早/晚（朝向互拉、尾焰错时） | 客户端固定 10 tick（点火 NBT 不同步） | 客户端以服务端点火时同步的 no-gravity 标志为准（`AamDropSafe.clientLit`，tick≥3 才认，≤IGNITE_MAX+1 封顶） |
| 5 | 船速 ≥20 m/s 时舰载防空发射座的弹被弹进自己甲板；组装体挂架的弹在前 2.6 格处"悬着下坠" | `markFromRack` 被 `AntiairLauncherMountFire`、`RackMunitionLaunch` 共用 | 只有三个 AAM 挂架过程走 `markFromRackSeat`（且须 `isAamMissile`）；其余保持滑轨 |
| 6/7 | 机背/甲板挂架、倒飞、停在运动航母上的飞机：弹被弹进船体/航母/地面 | 弹射方向固定船体 −Y，无空间检查 | `ColdEject.allowed`：船体下方与世界向下夹角 ≤60°，且 `RackVsLaunch.ejectPathBlocked` 三条 5 格射线（本舰体素、世界、其他船）都空；否则滑轨 |
| 8 | 实际弹射约 9 m/s，缓存舰速过期时前后乱推 | 座位在挂架方块内，`nudgeOffLaunchHull` 额外推 0.25 格/tick | 冷弹射弹跳过 |

## 未做（需要你或专责定）
- 点火后各 trail 过程每 tick 速度 ×5^0.1（10 tick），对绝对速度做乘法：60 m/s 载机上相对加速度峰值约 40 g，"冲出去"从离架挪到点火后。改成相对载机的加法推力会动推力/射程，属 GPT 6 Astra 专责范围，未改。
- AGM/反辐射/电视/激光挂架仍是 `shoot(2)`+管口余量（相对载机约 80 m/s 出架），本卡未覆盖。
- 推测（审查第 1 条推测，未证实）：VS 客户端船体渲染插值与实体位置有时间差，冷弹射时弹与载机同速，高速下弹可能稳定显示在挂架前几格。需要实机截图：悬停、60 m/s、100 m/s 各一张；证实后在 `AamMissileRender` 里按船体渲染变换做下坠期定位。

## 验证
- 编译未跑（无 libs）；改动文件 javac 只剩缺库符号错误，无语法错误。
- `test_rack_launch_seat` PASS：仿真 30 项、接线 27 项、变异 21 个全抓到；4dcbf036 上 FAIL 17 项。
- 回归：`launch_ctx_once`、`hull_contact_fuze`、`eo_weapons`、`pbk500_lifecycle`、`munition_farflight_runtime`、`vls_gps_heading`、`naval_gun_fixes`、`ai_missile_fuze`、`munition_same_launcher`、`named_aam_damage`、`cannon_missile_contact`、`norden_bombsight` 全过；`acm_r2_*` 写死 Windows JDK 路径，基线同样跑不了。
- 运行未验。实机检查：同 RLV-3 第 4 段，另加：①载机在本机附近高速机动时弹不消失、不卡住、尾焰从点火起一直在；②第 8 tick 无停顿；③把挂架点火延迟调到 20/40 tick，尾焰与姿态变化和服务端一致；④机背挂架、倒飞、停在开动的航母上发射走滑轨，不进船体；⑤舰载防空发射座在航行中发射正常。

---

# RLV-5 画面：弹在"画出来的飞机"上脱离（用户 11-02："目前主要是视觉效果的问题，而不是数值问题"）

- 基线：`integrate-20261014@6d5aaff8`（含 RLV-4 e496baaf）｜分支 `feat/rack-launch-seat`
- 审查：整合会话；碰网络协议（ext 8→9），按 AGENTS 须双端同 jar 全退再进。

## 根因（画面层）
飞机由 VS 客户端按自己的渲染插值（renderTransform）画；弹是普通实体，按位置包 + 箭矢预测 + 实体插值画。两条时钟差 1–3 tick，60 m/s 时弹相对挂架错开 3–9 格。服务端里弹确实挂在挂架下，画面却在挂架前方/旁边——服务端数值改不掉这个。服务端在世界坐标喷的冷发射白烟同理会落在画出来的飞机前方。

## 做法（只改画面，服务端判定不变）
- 新纯类 `RackReleaseVisual`：下坠量 `drop(t)=0.2t+0.025t²`（与弹射一致）、交接权重 `realWeight`（点火前 6 tick 起 smoothstep，点火时 =1）、机头下沉、包校验。
- 新包 `network/RackReleasePacket`（ext 通道，协议 8→9，最后注册，服务端→客户端）：实体 id、船 id、座位船坞坐标、挂架轴（船坞）、点火 tick。`AamDropSafe.markFromRackSeat` 冷弹射成功且挂架在船上时记 NBT（`radaraddon_rv_ship`、`radaraddon_rv`），在 `flushLaunchDirSync`（实体已被追踪后）发出。地面挂架不发（地面和弹同一时钟）。
- 客户端 `client/RackReleaseVisualClient` + 顶层 record `RackReleaseState`：`AamMissileRender.applyPose` 里，点火前把弹画在 `VS2ReflectionHelper.shipyardPosToWorld(船, 座位 − drop)`（客户端用 renderTransform，与画出来的飞机同一变换），机头沿画出来的挂架轴、缓慢下沉；点火前 6 tick 平滑交接到实体真实位置与朝向，点火时正好在实体上（尾焰从实体位置生成）。冷发射白烟改由客户端在画出来的挂架座生成，服务端只给非弹射（滑轨）发射喷烟。VS 反射失败、船未加载 → 照旧画实体。登出时清空。
- 协议钉死的测试：`test_rcws_world_aim`、`test_ship_ai_player` 改为接受 8 或 9。

## 验证
- 编译未跑（无 libs）；改动文件 javac 无语法错误。
- `test_rack_launch_seat` PASS：新增 `RlvVisualCheck`（javac 真实 `RackReleaseVisual`）14 项——渲染延迟 0/1/2/3 tick 时，脱离那一帧弹都画在挂架座、点火时正好在实体上、每帧相对飞机位移 ≤0.093 格；对照：不做时延迟 3 tick 弹画在挂架前 9 格。接线 32 项、变异 25 个全抓到；6d5aaff8 上 FAIL 10 项。
- 回归：引用 ExtNetwork 的 `ir_seeker_r2`、`rcws_world_aim`、`ship_ai_player` 过；`arm_pilot_lock`、`kh38_network`、`naval_gun_reset`、`tel_gunner` 与基线同样失败；`launch_ctx_once`、`hull_contact_fuze`、`named_aam_damage`、`cannon_missile_contact`、`norden_bombsight`、`munition_same_launcher` 过。
- 运行未验。

## 实机检查
1. 60 / 100 m/s 平飞、加力、转弯中发射近/中/远空空弹：弹从挂架座位原地脱离、往下掉，不在挂架前方或旁边出现；白烟在挂架座。
2. 点火前约 0.3 秒弹平滑过渡（可能略向前滑），点火时尾焰从弹尾出。
3. 第三人称绕着飞机看、低帧率（30 fps）下各发几发。
4. 地面挂架、低速/停机滑轨发射：表现同 RLV-4。
5. 只升级一端时，ext 通道协议不一致会拒绝连接：须双端同 jar。

## 已知限制
- 交接段（点火前 6 tick）弹会从"画出来的位置"滑到实体位置；渲染延迟越大滑得越多（延迟 3 tick 约 9 格 / 0.3 秒）。如果实机明显，可把交接放到点火后并把尾焰也偏移，需另改 trail 过程。
- 晚进入追踪范围的玩家收不到包，照旧画实体。

---

# RLV-6 悬停/低速也冷弹射 + 点火后弧线加速（用户 11-03 实机：“还是很像直直被扔出去的”）

- 部署核对：海猴 1923475F（`1db33021`，含 RLV-4/5，ext=9）。
- 问用户确认：现象是“整段是一条硬直线”，测试条件“慢于 20 m/s / 悬停”。
- 基线：`integrate-20261014@74595090` ｜ 分支 `feat/rack-launch-seat`

## 根因
1. RLV-3 设了 20 m/s 门槛：悬停/低速走老滑轨（离架即相对 40 m/s + 管口加速 + 0.55 格瞬移），RLV-3/4/5 的冷弹射和画面贴挂架全没生效。
2. 点火后各 AAM trail 过程把速度 ×5^0.1 连乘 10 tick：第一 tick 就 +17%，且只沿当前速度方向放大 → 一条硬直线猛窜。

## 改动
- `ColdEject.allowed(downDot, pathBlocked)`：去掉速度门槛。船上挂架、船体朝下（≤60°）、下坠路径无遮挡就弹射；地面挂架/停机/甲板因路径被挡仍走滑轨（行为不变）。
- `ColdEject.slideBpt`：载机越慢，沿挂架轴滑出越快（悬停 0.6 格/tick = 12 m/s，≥20 m/s 为 0）；`releaseVelocity(..., axis, slide)`。`RackVsLaunch.ejectPathBlocked` 增加滑出路径（0/5/10/15 tick）检查。
- `ColdEject.rampFactor` / `motorStep` + `AamDropSafe.motorBoost`：三个 AAM trail 过程（近/中/远）的推力改走这里。弹射的弹：第 k tick 系数 base^(10k/55)（10 tick 总倍数与原来相同），增加的速度沿挂架轴（弹头）加，而不是放大下坠中的速度方向 → 轨迹从下坠中弧线拉起。滑轨发射的弹：严格等于原 `v × min(base, cap)`。
- `RackReleasePacket` 加 `slide` 字段（ext 协议 9→10）；客户端贴挂架画面计入滑出（`RackReleaseVisual.slide`）。

## 验证
- 编译未跑；javac 查无语法错误。
- RlvSim 悬停：滑轨=点火时已在挂架前 22.7 格；新=滑出 5.9 格、下坠 4.4 格；点火第一 tick 加速 +0.021 格/tick（原 +0.402）；推力期每 tick 转向 ≤4.1°（弧线）。
- 扫描 1440 场景全部弹射：舰速读数正确时撞本机 0；人为注入“舰速只读到 50%/0%”故障时 7 次晚期接触（本机撞击本就不算、5 s 本机爆炸取消）。
- `test_rack_launch_seat` PASS（变异 27 个）。回归 18 个相关测试：`arm_pilot_lock`、`kh38_network`、`naval_gun_reset`、`tel_gunner`、`missile_tuning`（需游戏 jar）、`heli_aim`（需 Gradle classpath）与基线同样失败，其余通过。
- 运行未验。双端须同 jar（ext=10）。

## 实机检查
1. 直升机悬停发射：弹从挂架座往前下方滑落约 0.5 秒，机头微沉，点火后先缓后快加速，轨迹从下坠中弧线拉起。
2. 20–100 m/s 飞机：同 RLV-5（贴挂架下坠）+ 点火后弧线。
3. 地面挂架、停在地面/甲板的飞机：仍是原滑轨。
4. 近/中/远三种空空弹的射程、命中与改前无明显差别（10 tick 后速度相同，前段位移略短）。
