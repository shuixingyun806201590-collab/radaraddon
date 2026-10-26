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
