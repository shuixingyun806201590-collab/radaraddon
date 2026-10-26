# NG-E2 巨炮重置：舰炮火控/弹道解算审计

- 状态：审计完成（只读；未改 Java、未构建、未部署）
- 执行：Claude 执行会话 NG（审计）；审查：重置主会话
- 基线：integrate-20261014@5aea2d02（工作分支 feat/naval-gun-reset）
- 范围：`navalfc/` 中巨炮专属路径、`firecontrol/FireControlSolver.java`、`MunitionProbe`/`MunitionLoadout`、`tools/ai/golden/naval_gun`、`test_firecontrol_solver.py`/`test_naval_gun_fixes.py`/`test_naval_integration.py`
- 相关技术卡：已查 `工作经验/tech/INDEX.md`、legacy-index，无 CBC 阻力/舰炮火控卡
- 并行：FCR-W1 改 `FcrWeaponActionPacket` 与火控 UI，见第 5 段重叠表

## 1 现状：火控怎么算巨炮弹道（文件:行）
- 初速：`MunitionProbe.readMounted`（`firecontrol/MunitionProbe.java:345-427`）把膛内每块药的 `getChargePower()` 相加（`:377-379`、`:404-406`）。巨炮药 `naval_powder_charge.json` 的 `strength=6`，8 包就是 48。巨炮判定：炮身 `isNavalContraption`（`:356`）或弹/药 `isNavalMunition`（`:374/380/401/407`）。上限 `cap = naval ? FireControlSolver.MAX_MUZZLE(48) : 24.0`（`:418`），`n=clamp(0.5,cap,chargeSum)` 就是 `MunitionLoadout.charge`，单位是格/tick。
- 重力/阻力：`readChargePiece`→`ballisticsOf`（`:434-447`、`:469-486`）通过 `CBCMunitionPropertiesHandlers` 读弹的 `BallisticPropertiesComponent`，也就是 json 里的 `gravity/drag/quadratic_drag`。改 json 后会自动带入火控。现值：AP/HE/核/实心弹是 g=-0.05、drag=0.01；登陆舱 drag=0.012；全部 quadratic=false。
- 观测校准：`FireControlShellTrace.onJoin0:147-151` 用出生速度调 `MunitionProbe.noteObservedMuzzle`（`:59-74`）。速度超过 `MAX_MUZZLE` 时丢弃（`:60`）。它只改全局 `lastGood`，舰炮火控走 `probeFromPoce` 不读这个值，只有 `NavalFcActions.defaultShell:573` 的 `probeNear` 会读。
- 调用：`NavalFcSlewBridgeInner.java:487-495` 调 `solveCbcOrMaxWarm(bank, muzzle, ownVel/20, target, tgtVel, load.charge(), load.gravity(), load.cd(), load.quadraticDrag(), maxT, board.highAngle)`；`maxT = load.flightTicksNavalFc()`（`:492`）。巨炮 `lifetimeTicks=0`，所以 `MunitionLoadout.java:33` 取 `MAX_FLIGHT_TICKS=400`。弧线显示 `NavalFcPlotFxServer.java:49-55` → `sampleArc`。
- 积分（`FireControlSolver.simulate:372-426`；`sampleArc:519-532` 同一套）：每 tick `F = -v̂·min(D,|v|) + (0,g,0)`，`pos += v + 0.5F; v += F`。`D = drag`，二次阻力时 `D = drag·|v|`（`:396-398`）。**非二次阻力在解算器里是恒定大小的减速**，和速度无关。`drag<1e-4` 时走远火箭欧拉（`:376`）。初速钳位 `MAX_MUZZLE=48`（`:25,:83,:146`）。g=0 时补默认值，drag≤0 时补 0.01（`:85-86,:341-342,:497-498`）。
- 金基线：`tools/ai/golden/naval_gun/FireControlSolverBaseline.java.txt` 是优化前 `FireControlSolver.java` 的原样源码，不是数据，也没有生成脚本（入库提交 d3b332be）。`test_firecontrol_solver.py:240-269` 把真解算器和改名后的基线一起用 javac 编译（Vec3 用桩），在弹药网格上逐位比对（`:84-88`，含 charge=32、ticks 1200）。本会话已跑 `python3 tools/ai/test_firecontrol_solver.py`：4148 项通过。

## 2 问题清单
| # | 严重 | 证据 | 失败场景 | 处理 |
|---|---|---|---|---|
| B1 | 高 | `FireControlSolver.java:396-398` 与 CBC `getDragForce` | 解算器的线性阻力是恒定减速。按 CBC 5.x 源码记忆，`getDragForce = min(drag·density·|v|(·|v| 若二次), |v|)`，即与速度成正比（未用 jar 核实）。按“g×1/4、drag×1/2”重置时，只有正比模型下射程不变（数值见第 3 段）；按解算器的恒定模型，射程会掉约 15-20%，原比例应是 drag×1/4。两者至少有一个与 CBC 不一致。 | **后续卡**：先在 D:/5 运行 `javap -c -classpath libs/createbigcannons-5.8.3edited.jar rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile` 核对 `getDragForce`。若确为正比，所有 CBC 调用方都偏（CampaignTankGun、CannonScope*、BallisticAssist、CcTurret），需加模式参数并同步金基线 |
| B2 | 高 | `MunitionLoadout.java:33,36-41`；`FireControlSolver.java:30-32,166-168` | 巨炮模拟上限是 400 tick。新弹道初速减半、重力 ÷4，飞行时间翻倍：正比模型下 15° 从 335 增到 672 tick，45° 约 1554 tick。超过 400 tick 的目标会报 MAX RNG 或无解，高抛基本失效。旧弹道在恒定模型下 15° 满射程也已要 489 tick。 | **小修可顺手**：见 P1。ABS_MAX 从 1200 提到 2400 只影响 >1200 的入参，金网格最大 1200，逐位一致；但单炮组每 2 tick 的模拟量会上升，须实测 TPS |
| B3 | 中 | `MunitionProbe.java:418`；`FireControlSolver.java:25,83,146`；`MunitionProbe.java:60` | 开火时初速被钳到 24 后，解算器仍按 8×6=48 算，弹会短得很远。 | **小修可顺手**：P2（只改巨炮上限，不动 `MAX_MUZZLE`，金基线不变） |
| B4 | 低 | `NavalFcWeaponIntel.java:61,99` | `"naval_ap_shell"` 含子串 `he`（在 shell 里），AP/核弹显示成“巨炮榴弹”，爆炸直径给 16。 | 小修：P3；整体由 NavalWarhead 后续卡替换 |
| B5 | 低 | `NavalFcWeaponIntel.java:76-81` | 射程包络 `v²/|g|` 是真空值，48²/0.05=46080，钳到 24000。新参数 24²/0.0125 结果相同，与阻力下实际射程（约 4.4km 或约 36km，取决于 B1）无关。仅影响显示。 | 后续卡：用 `maxRangeAlong` 的模拟结果 |
| B6 | 低 | `FireControlSolver.java:349-358` | MAX RNG 估算 `est = muzzle·ticks·cos p` 是真空近似，并受 400 tick 截断，选出的仰角偏低。新弹道下截断更早。 | 后续卡 |
| B7 | 低 | `NavalCannonIds.java:95-99` | `isNavalProjectile` 按类简名猜，全仓无调用者，是死代码。 | 接口段：改为 instanceof |
| B8 | 信息 | `test_naval_gun_fixes.py:4,165-210,514-535,352-353` | 测试硬编码 `NavalNukeShellProjectile`、beginTerminal 文本和 `MAX_SAFE_STRESS=32`。换成单一 NavalWarhead 或改药量上限后，这些测试需同步改写，不得删验收。`test_naval_integration.py` 只测水雷和资源，与本卡无关。 | 后续卡登记 |

## 3 数值（临时脚本复刻 simulate，未入库，平地落点，单位格/tick）
| 模型 | v,g,d | 15° | 30° | 45° |
|---|---|---|---|---|
| 正比(CBC?) | 48,-0.05,0.01 | 4454 m/335t | 4123/576 | 3376/775 |
| 正比 | 24,-0.0125,0.005 | 4466/672 | 4134/1154 | 3384/1554 |
| 恒定(解算器) | 48,-0.05,0.01 | 21491/489 | 34523/929 | 36618/1294 |
| 恒定 | 24,-0.0125,0.0025 | 21491/978 | 34522/1858 | 36617/2588 |
| 恒定 | 24,-0.0125,0.005 | 20016 | 29837 | 29026 |
结论：“g×(1/2)²、drag×1/2”正好是正比阻力的相似变换。解算器不需要新常量，g′、d′ 会从 json 自动传入。需要改的只有初速上限（P2）和 tick 上限（P1）；B1 核实后再决定是否改积分模型。

## 4 推荐小补丁（未应用）
- P1 `MunitionLoadout.java:36-41`
  - old：`if (label != null && label.startsWith("CBCMS")) {`
  - new：`if (label != null && label.startsWith("NAVAL")) return FireControlSolver.ABS_MAX_FLIGHT_TICKS;` 加原 if。
  - 同时 `FireControlSolver.java:32` 改为 `ABS_MAX_FLIGHT_TICKS = 2400`（金基线不改也能逐位一致，因为网格最大 1200）。
  - 注意 `FireControlPrediction.java:50` 用的是 `flightTicks()`，只影响日志。
- P2 `MunitionProbe.java:418`
  - old：`double cap = naval ? FireControlSolver.MAX_MUZZLE : 24.0;`
  - new：`double cap = naval ? FireControlSolver.NAVAL_MAX_MUZZLE : 24.0;`
  - 在 `FireControlSolver` 新增 `public static final double NAVAL_MAX_MUZZLE = 24.0;`，须与开火钳位共用同一常量。不改 `MAX_MUZZLE`，否则网格里 charge=32 会与基线不一致。
- P3 `NavalFcWeaponIntel.java:61`
  - 改为 `(low.contains("_he_") || lab.contains("榴"))`。
  - `:99` 改为 `sh.contains("_he_") || sh.contains("榴")`。
  - 若 NavalWarhead 同轮落地，这两处一并重写。

## 5 接口（给重置主会话）
- 开火钳位：在出膛处把巨炮弹速度钳到 `FireControlSolver.NAVAL_MAX_MUZZLE`（24），火控与弹体共用这一常量。出生速度要在 `EntityJoinLevel` 之前定好，否则 `noteObservedMuzzle` 记到的是 48。是否叠加 VS 船速以出膛实现为准。
- g′/d′：只改 `munition_properties/projectiles/naval_*.json`（登陆舱 drag 是 0.012，要单独定）。不要在 Java 里写第二份常数。`readChargePiece` 读不到属性时回退到 `DEFAULT_GRAVITY/DRAG`（-0.05/0.01，CBC 默认，不是巨炮值），新弹种必须注册属性。
- 单一 NavalWarhead：`NavalFcWeaponIntel.zhName/blastM`、`shellId`（标签解析 `NavalFcSlewBridgeInner.java:918-928`）和任务 `wantShell` 匹配（`:930-938`）都依赖 `naval_ap_shell` 这类方块描述名。改名或合并会让旧存档里的 Leg.shell 不再匹配，任务会停在 `WAIT <shell>`（`:470-474`）。须给旧 id 做别名或改成 ANY。另见 B8。
- isNavalProjectile：改为 `entity instanceof NavalFuzedShellProjectile || NavalApShotProjectile || NavalLandingPodProjectile`（或新基类 / NavalWarhead）。目前无调用者，可以安全改。
- 主线程：`MunitionProbe`/`NavalFc*` 都在服务端 tick 上运行；新增类型须为顶层类。

## 6 与 FCR-W1 的文件重叠
- 有引用、内容不改：`FcrWeaponActionPacket.java:91,385` 调 `navalfc.OrdinanceCicClaim`（弹道导弹，非巨炮）；`TrackingRadarBlockEntity.java:275` 调 `NavalFcSlewBridge.noteFcr`。重置不要改这两个签名。
- 无重叠：P1–P3 涉及的文件（MunitionLoadout、MunitionProbe、FireControlSolver、NavalFcWeaponIntel、NavalCannonIds）。`RadarAddonNetwork`、`NavalFcSyncPacket` 本卡不碰。

## 7 未知/待验
- B1 的 CBC 阻力公式（必须用 javap 核实），以及维度 `gravity/dragMultiplier` 的取值。
- CBC 大口径弹有无寿命：`readMaxAge` 对巨炮读到 0，飞 1500+ tick 是否会被丢弃未知。
- 运行待验：新弹道下 4km 级目标的落点误差（看 firecontrol 日志的 SPAWN/IMPACT `vsLead`）。

## 8 处理结果（NG 主会话，2026-10-26）
- **B1 已坐实**：CBC 5.8.2 反编译 `AbstractCannonProjectile.getDragForce = min(drag×密度×|v|(二次再×|v|), |v|)`，阻力与速度成正比；解算器 `quadratic=false` 是恒定减速，错一档。本卡只修巨炮：`MunitionLoadout.solverQuadratic()`（NAVAL 且 CBC 线性 → 交 `true`，即 drag×|v|），舰炮火控解算与弹道显示两处都用它；15/30/45° 在 CBC 模型落点上低/高弹道都解出、最近距离 <6 格（`test_naval_gun_reset.py` N5）。**后续卡**：CampaignTankGun、CannonScope*、BallisticAssist、CcTurret 等其他 CBC 火控调用方同样偏，需另开卡并评估金基线。
- B2/P1 已做（`flightTicksNavalFc` 巨炮给 `ABS_MAX_FLIGHT_TICKS`，后者 1200→2400）；B3/P2 已做（`MunitionProbe` 巨炮自有弹上限 = `NavalMuzzle.MAX_BPT`，与开火钳速同一常量；没在 `FireControlSolver` 里另加常量，因为金基线测试原样编译该文件）；B4/P3 已做（`isHeName`）；B7 已做（N1）。
- 金基线不重生成：它是解算器算法的源码快照，本卡没改积分算法，`test_firecontrol_solver.py` 原样通过。
- 留后续卡：B5 射程包络真空值、B6 MAX RNG 估算、旧任务 `Leg.shell` 别名（本卡未改弹种 id，不触发）。
