# NG 巨炮整体重置：执行记录

- 执行者：Claude Opus 5.5（执行会话 NG）｜审查：按 [REVIEW](../REVIEW.md)，待指派
- 规划：[plan 卡](2026-10-26-naval-gun-reset-plan.md)（第 7 段为用户拍板）
- 基线：`integrate-20261014@5aea2d02`｜分支 `feat/naval-gun-reset`，每块一个提交
- 文件范围：`cannon/naval/`、`munitions/big_cannon/Naval*`、`CbcSynchedData`、`NavalWarhead`、三个巨炮 CBC mixin、巨炮客户端渲染/特效、`naval_*.json`、火控巨炮专属常量、`tools/ai/test_naval_gun_reset.py`
- 测试：`python tools/ai/test_naval_gun_reset.py`（PASS）；`--old` 读 5aea2d02，必须 FAIL
- 构建：本环境无 `libs/`（gitignore），Gradle 跑不了 → 全部 **编译待验**；游戏内全部 **运行待验**

## 基线测试（5aea2d02，本容器）
`tools/ai/test_*.py` 231 个：156 过、75 不过（无 libs / 无 PIL 资源等环境原因，与巨炮无关）。名单存于会话草稿，最后全量对比只看新增失败。

## N1 反射桥 / 后坐 / 识别 / 同步数据钩子
- `cannon/naval/NavalCbcBridge`（新，顶层）：三个织进 CBC 的 mixin（开火、装填、接面）只 `Class.forName` 这一个类；三处都是失败 5 s 后重试（原先开火/装填只解析一次，失败就永久失效）。
- 后坐：`NavalCannonRecoil` Δv = J / 船质量，J = 300 N·s ×弹重系数×装药速度（格/tick，钳速前）。弹重系数 = CBC `durability_mass`/4，钳 0.5–2。6 t 小船 + 基准弹 + 满药 48 → 2.40 m/s（与旧封顶一致），60 t → 0.24；Δv 封顶 4.0 m/s。扭矩同一冲量 ×0.22（旧 = 质量×Δv×0.22，同口径）。
- `NavalCannonIds.isNavalProjectile` 改 instanceof（全仓原本无调用者，N5 钳速开始用）。
- `munitions/big_cannon/CbcSynchedData`（新）：HE/AP/核基类、实心弹、登陆舱三份 `defineSynchedData` 反射复制合一。先挂 `AbstractBigCannonProjectile`（含 TRACER；旧 HE/AP 挂的是 `AbstractCannonProjectile`，漏了 TRACER），缺的键补齐；旧兜底找 INT 质量键是错的（CBC 质量是 FLOAT），已改。
- 测试：`test_naval_gun_fixes.py` 给 ids 桩补三个弹类型（不删验收项），58 项过。

## N2 单一终端入口
- 新 `munitions/big_cannon/NavalWarhead` + 顶层枚举 `NavalWarheadKind`（HE 30 / AP_CABIN 18 / SHATTER 4）。删 `NavalBurst`；HE/AP 不再 override `detonate`，基类 `NavalFuzedShellProjectile.detonate` 统一走 NavalWarhead（原基类 `atStorage` 那条也收掉）；AP 碎裂走 SHATTER。
- 每发只做一次：beginTerminal（领地/本舰否决）→ 演出+爆音 → `WeaponDestruction.withEntityDamage`（方块+实体各一次）→ `AiCombatMass.onPercent` 一次 → `splashNearbyShips(debitAi=false)` 一次。
- **坑会不会变小**：旧 `NavalBurst.at` 先 `sphereBlast→highExplosive`，再 `withEntityDamage`，两次提交用的是同一个事件 id（`源UUID:main-blast`），服务第二次按重复丢弃 → 旧版实际只挖一次坑。所以单入口后坑体积不变，**HE power 30 不上调**，船域系数不动。真正删掉的是：目标船的双重冲量（`punchShip` + `splashNearbyShips` 各推一次，现只剩后者，目标船被推量约减半）、以及 sphereBlast 内重复的 TAOV 查船。
- trace：`TaggedBlastTrace`（destruction，顶层、有界 256）；每发巨炮弹在破坏任务结束时必打一行 `[weapon-destruction] naval-HE <id> ... crater=<破坏格数> shipCrater=<船上格数> abs=<绝对区格数> dosed=… ticks=…`，地面炸出坑也打。`-Dradaraddon.navalWarheadTrace=true` 再加一行提交记录。`WeaponDestruction.mainBlastId` 把事件 id 公式收成一处。
- 库存表 `weapon-destruction-inventory.json`：`NavalBurst.java` → `NavalWarhead.java`（54 入口不变）。

## N3 穿甲按剩余能量逐层判穿
- 新 `NavalApEnergy`（纯函数）：整发预算 = 质量×落速×2×CBC 加成（×2 = 旧 48/新 24，抵消 N5 钳速后落速减半）；每层代价 = 韧性×(1+0.25×max(0,硬度−弹穿深))/max(0.25,cos 入射角)。
- `NavalApImpact.apply` 重写：首次着靶记预算（可选 NBT `naval_ap_energy0/energy`）；够付 → 打掉这一层（剂量 ×剩余/代价，钳 1–4）、继续 PENETRATE、服务端速度 ×√(剩余/之前)；付不起 → 第一层且硬度超标判 SHATTER，否则 STOP。打不掉（保护/不可破坏/区块未就绪）也走 `stop()`：AP 弹已穿过 ≥1 层就地舱内爆，不再"塞子失败直接停死"。跳弹只在第一次着靶判（保留 forcePen 条件），跳后重记预算。
- AP 弹穿过第一层：记世界坐标舱内爆点 = 穿透点 + 弹道方向×6 格（可选 NBT `naval_ap_fuse`），6 tick 倒计时兜底；`NavalApShellProjectile.tick` → `NavalApImpact.tickFuse` 越过爆点就在爆点起爆（只定爆心，不移动弹体）。旧版 6 tick×48 格/tick ≈ 288 格后才炸，弹早飞出船外 → 这是"穿甲没坑"的直接原因之一。
- 舱内爆 power 10 → **18**（`NavalWarheadKind.AP_CABIN`；绝对破坏半径 2.2 → 4.0 格）；实心弹只穿不炸（只扣一次 AI 血）；删 `tryMagazine` 死代码。`BlastDestroyPass.breakSolid(level,pos,doseScale)` / `NavalShellBreach.punchLayer(...,doseScale)` 新重载，旧签名不变（HE/登陆舱照用）。
- 替身（假设整合包装甲 T19/硬度 15、甲板 T1、AP 弹质量 6、穿深 6.5）：落速 22 正入射穿 10/16 层（2 层主装甲带 + 6 层甲板 + 2 层堡垒甲），落速 14 少穿，斜 53° 少穿。实际装甲值以整合包 CBC 数据为准 → 运行待验。

## N5 弹速 24 格/tick + 射程不变 + 火控同步
- `cannon/naval/NavalMuzzle`：巨炮自有弹（instanceof 判定）出膛钳到 24 格/tick（480 m/s）；开火 mixin 用钳后速度 `shoot`，后坐/特效收钳前装药速度。CBC 自己的弹、巨炮里装的 CBC 弹不钳。
- 弹种 json（只改值，不改键）：HE/AP/核/实心 gravity −0.05→**−0.0129**、drag 0.01→**0.005**；登陆舱 −0.05/0.012→**−0.0129/0.006**。
- 标定（CBC 5.8.2 反编译 `AbstractCannonProjectile.tick/getDragForce`：阻力 = drag×|v|，与速度成正比）：

| 仰角 | 旧 48 / −0.05 / 0.01 | 新 24 / −0.0129 / 0.005 | 飞行时间 |
|---|---|---|---|
| 15° | 4454 格 | 4451 格 | 335 → 654 tick |
| 30° | 4123 | 4132 | 575 → 1123 |
| 45° | 3376 | 3384 | 775 → 1511 |
| 最大（≈16°） | 4458 | 4457 | — |
  纯 ×1/4、×1/2 也在 0.3% 内（连续时间下是严格相似变换），−0.0129 是 0.0001 网格上的最小二乘。登陆舱 30° 同样在 1% 内。
- `clientTrackingRange` 16→32（HE/AP/核/实心；登陆舱原本 32）。曳光：`NavalShellTrail.tracer` 弹头 END_ROD 全亮点 + 身后 3 格 4 个橙黄 dust 拖影（客户端）。
- **火控**：`MunitionProbe` 巨炮自有弹初速上限 = `NavalMuzzle.MAX_BPT`（与开火同一常量）。**发现**：`FireControlSolver` 的 `quadratic=false` 是恒定减速，`true` 才是 drag×|v|——与 CBC 实际模型错位一档（E2 卡 B1，已用 5.8.2 反编译坐实）。巨炮专属修法：`MunitionLoadout.solverQuadratic()`（NAVAL 标签且 CBC 线性 → 交 `true`），舰炮火控解算与弹道显示两处都改；其他 CBC 火控调用方不在本卡范围，列后续卡。`flightTicksNavalFc` 巨炮给 `ABS_MAX_FLIGHT_TICKS`，后者 1200→2400（45° 满射程要 1511 tick）。
- 金基线 `tools/ai/golden/naval_gun/FireControlSolverBaseline.java.txt` 是解算器算法源码快照（逐位比对优化不改结果），本卡没改积分算法，只改调用参数与 tick 上限常量 → **基线不需要也不应重生成**，`test_firecontrol_solver.py` 原样通过（网格最大 1200 tick）。新弹道的回归改由 `test_naval_gun_reset.py` N5 锁：真解算器 + 新参数，在 15/30/45° 的 CBC 模型落点上低/高弹道都解出且最近距离 < 6 格；用旧映射（恒定阻力）会偏 50 格以上。
- 注意：解算器高抛只搜 45–85°，正比阻力下 16°–45° 的"上支"它不选（选同落点的低伸弹道），旧行为，不改。

## D2/D4 表现（与 D3 同一提交：开火包同时驱动炮管后坐）
- 服务端只发一个包：`NavalGunFx` → `NavalGunFxPacket`（`radaraddon:ext`，**ext 协议 5→6**；主通道 251/256、协议 364 不动）。字段 byte kind, varint entity, double x/y/z, float dx/dy/dz, float power；船坞坐标在发包前换世界。开火发 2000 格内，落水/命中 640 格内。
- 删除：服务端同一 ogg 播三遍（48、64 音量 + 32 格 `playNotifySound`）、WEATHER 类别、96 格一刀切 `ScreenShakePacket`(56/48) + 面包 `camera_shake`(100)。
- 客户端 `NavalGunFxClient`（+ 顶层 record `NavalGunFxPending`）：
  - 开火：炮口焰 3 tick（FLASH + 锥形 FLAME，1.0/0.6/0.3）、炮口前 3 格烟环（28 粒外扩）+ 大烟、炮口 8 格内有水面则贴水冲击尘（36 粒 CLOUD+SPLASH）；仅 640 格内画。
  - 炮声：近（<128）/中（<640）/远三层只放一层，按 340 m/s（17 格/tick）延迟，类别 **BLOCKS**；没有新 ogg，近层原 `naval_cannon_fire` 音调 0.9、中层 0.7、远层 `naval_cannon_fire_far` 0.5。
  - 抖屏：随声波到达，≤20 格满强度 56，线性到 160 格为 0，时长 ≤40 tick；只走 `ClientRecoilHandler` 一套。
  - 近失落水（CBC `onImpactFluid` 首次入水、只认水）：HE 粗矮（半径 2.6、70 粒）、AP/实心细高（半径 0.9、45 粒），水声同样按距离延迟。
  - 命中：HE 火球（FLAME+LAVA 48）、AP 舱内爆火球 30 + 火花、AP 碎裂/每次穿板火花（ELECTRIC_SPARK+CRIT）；WeaponSpectacle 原有爆炸演出不变。
- 尾烟 `NavalShellTrail`：每 tick ≤12（原 ≤96）、寿命 SHORT 60 / 默认 100–119（原 280–330），镜头 96 格外个数与寿命减半。
- **需要的新音效（规格，待美术/用户提供；现在用 pitch 区分）**：`naval_cannon_fire_near`（近 0–128 格：0.4 s 尖锐冲击 + 金属回响，峰值 −1 dBFS）、`naval_cannon_fire_mid`（128–640：去掉 4 kHz 以上的闷爆 + 0.8 s 尾音）、`naval_cannon_fire_far`（>640：200 Hz 以下低频滚雷 2–3 s）、`naval_shell_splash_large/small`（HE/AP 水柱 1.5 s）、`naval_shell_whistle`（可选，飞越 1 s 掠过声）。全部单声道 ogg 44.1 kHz。

## D3 动画
- 炮管后坐复进：`NavalRecoilAnim.barrelOffset`（0.08 s 后退 0.6 格、1.4 s 平滑复位）；客户端 `NavalRecoilAnimState` 记炮座实体 id 的开火 tick；新客户端 mixin `cbc.MixinPitchOrientedRecoilAnim`（priority 1100，在 CBC 自己的 `applyLocalTransforms` mixin 之后，TAIL，require=0）沿炮口反方向平移整个炮身 contraption，炮座方块不动；只反射 `NavalCbcBridge.barrelRecoil`，5 s 重试。不改实体坐标、不改模型文件。
- 螺闩：`NavalScrewBreechRenderer` 与 Flywheel `NavalScrewBreechInstance` 同一曲线——开度前 35% 转 75°（断隔螺纹解锁），后 65% 沿轴退出 0.5 格；关闩倒放（原来是边转 360° 边退 0.25 格）。
- 运行待验：Flywheel 开/关两种渲染路径、VS 船上炮（船坞坐标里渲染）、多炮同时开火。

## P0 + N4 真多方块（**游戏待验**）
- **P0 结论（CBC 5.8.2 反编译 `MountedBigCannonContraption.assemble/collectCannonBlocks`，整合包是 5.8.3edited，差异待验）**：CBC 组装只沿炮轴收一条线的 `BigCannonBlock`（`isConnectedToCannon` 要求相邻炮方块互连），不走 Create 的 `searchMovedStructure`，胶水/附着方块一律不带；bounds 按炮长 1 格粗建。但收进 `getBlocks()` 的方块 Create 会照常整体移出世界、随实体俯仰/回转、按方块碰撞形状给实体碰撞、拆炮座时按旋转放回。→ **方案可行**：在 `assemble` 返回后把占位格塞进 `getBlocks()` 并把 bounds 外扩 1 格（无需"虚拟碰撞体"备选方案）。`fireShot`/装填/药量判定都沿炮轴按 `presentBlockEntities` 走，不读占位格。
- 新方块 `radaraddon:naval_cannon_hull`（**唯一新增注册 ID**；无物品、`noLootTable`、无状态属性）：不可见（INVISIBLE、轮廓空、不可选中），整格碰撞 → 玩家/实体/炮弹/VS 体素都按 3×3 炮身算；主人 = 截面内相邻、炮轴与偏移垂直的巨炮炮段（无属性，contraption 旋转后仍唯一）。被炸掉（非移动、非自清）给主人炮段 CBC 累伤 ⌈10×韧性/8⌉，8 格全掉 = 主人到破坏线。玩家拆不到占位（不可选中），拆主人炮段连带清环。
- 身管/叠层身管/药室/螺闩：外观盒不变（模型、贴图不改），碰撞收回 1 格；`getStateForPlacement` 截面 8 格有挡路方块就拒绝并提示 `message.radaraddon.naval_hull.blocked`（CBC 炮座等 `createbigcannons:` 方块豁免：既不铺也不拒）；落地（非移动）自动铺环；被拆（非移动）清自己的环。
- 组装：`MixinMountedBigCannonFire` 新注入 `assemble` RETURN → `NavalCbcBridge.addHulls` → `NavalHullOps.addHulls`：已有占位直接收进；**老存档没占位的炮在首次组装时就地补铺再收进**；被别的方块占着的格跳过，进"细杆兼容模式"并对 32 格内玩家提示一次（`message.radaraddon.naval_hull.thin`）。读档前就装在炮座上的老炮：开火时检查 contraption 里没有占位 → 同样提示一次，重新拆装炮座即补全。
- 炮弹/药包：**不铺 1×2 占位**（偏离卡面）——它们要被装填器沿炮轴推进炮膛，炮轴前方多一个占位会挡住装填；只把碰撞收回 1 格（外观仍是 2 格长/加粗）。
- 登陆舱 `isCannonStructure` 认占位（离膛不把炮身当障碍）。
- 运行待验清单：炮座上组装/拆装（含 90° 回转后拆）、俯仰时占位跟转、实体站上/撞上炮身、HE/AP 打占位后主人炮段裂纹→破坏、VS 船上组装（船坞坐标）、老存档细杆提示、CBC 5.8.3edited 的 `assemble` 签名与 `Contraption.bounds` 字段名。
