# FX-03 旧爆炸过程的范围伤害加遮挡判定（Minecraft 模组玩法机制）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 报告与事实不符、删验收、没推送说推送，扣分比返工重。
> 本卡是 Minecraft 1.20.1 Forge 模组的游戏玩法：爆炸过程对附近实体结算伤害数值时，加上"中间有没有方块挡着"的判定。所有数值都是游戏平衡用的抽象值，本卡不改数值。

- 状态：**已合整合线** `integrate-20261014@5784e79`（2026-10-16 Opus；FX-02 合入后接着合）；Grok 4.6 本地合测包 `d8f57ce3` **编译通过**；未部署；游戏内 ④⑤ / S5 S6 **未运行**（用户 10-16 取消船上实测）
- 来源：用户 2026-10-16 拍板"需要开卡修"。OP-01 地形实测（Grok，OP-01 卡第 6 段）发现：重航弹打 4 层铁顶的舱室，舱内村民全部被打死——不是背面效果，而是 `BombexplodeProcedure` 对 13.6 格内所有实体直接扣 38.8，不看墙。与"装甲挡伤害"（FX-01 核心阶段、OP-01 背面效果）方向冲突，也让 OP-01 的实体项无法实测。
- 执行：Grok 4.7 / xhigh（本机，多文件机械替换 + 进游戏）；允许替代：无
- 准入：执行者能推送 GitHub、能跑 `tools/ai/test_weapon_destruction.py`、能在 `D:/5` `compileJava --offline` 并进复制实例
- 审查：审卡 Claude Fable 5.1 / 最高；代码审查 Claude Opus 5.5 / 高（写卡人可审，不是执行会话）；专责验收：无
- 基线：`integrate-20261014` 合入 FX-02 之后的头（FX-02 未合时以 `fx02-impact-snapshot@c607866` 为基线，开工时写进第 6 段）｜分支名：`fx03-legacy-occlusion`
- 部署：本卡不部署；审查通过后合整合线，随下一次部署（Grok 4.6）
- 相关技术卡：[TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)（事件中心点经 `BlastWorldPoint.worldOrNull`；船坞坐标 ~2.8e7）。经验：[运行边界](../../../工作经验/lessons/runtime-boundaries.md)（新数据类型顶层类）
- 不许碰：任何伤害数值、半径、衰减公式（只乘遮挡系数）；`WeaponEntityBlast`（已有 `getSeenPercent`）；核弹 `Nuke_dynamite_explodeProcedure`；`MagazineCookoff`、`WariumBlastFx`、`BvrBioBurst`、`BreadMineBoom`、`RcwsShellFlight`（第 7 段另议）；FX-01/FX-02/OP-01 的破坏任务；网络协议、注册 ID、存档键

## 1 目标与玩家可见结果
旧爆炸过程（bread 包的各 `*explodeProcedure` 等）结算附近实体伤害时，**被完整方块墙挡住的实体不再受伤**；部分遮挡按可见比例减伤；没有遮挡的照旧。玩家看到：躲在厚装甲后面、地下掩体里、船舱里的人和生物不会被隔墙炸死；站在开阔处的照旧。
**方块命中路径**（`onHitBlock` 传 `getBlockPos()` 的 35 处）在船上命中时，伤害盒改在**世界坐标**的爆点周围找实体（现在按船坞坐标找，这条路径的船上命中伤不到任何实体；实体命中、trail、runtime 路径本来就用世界点，船上实体已经会被伤到）——这是行为变化，见第 7 段。

## 2 已证事实（基线 `integrate-20261014@b581de5` / `fx02-impact-snapshot@c607866`，路径相对 `src/main/java/com/yourname/radaraddon/`）
- **不看墙的盒形伤害**（`getEntitiesOfClass(... AABB(center).inflate(r))` 后逐个 `hurt`，全仓库除 `WeaponEntityBlast` 外没有任何 `getSeenPercent`/`clip` 判定）：

  | 文件 | 查询/循环/扣血行 | 半径 / 数值 | 循环内副作用 |
  |---|---|---|---|
  | `bread/procedures/BombexplodeProcedure.java` | 57 / 58 / 59 | 重航弹 `bombHurtRadius(he)`/`bombHurt(he)`，其余 20.5 / 100 | 玩家 `camera_shake` 100 |
  | `bread/procedures/LittleBombexplodeProcedure.java` | 66-67 / 68 / 69-70 | `bombHurtRadius(4)` / `bombHurt(4)` | shake 60 |
  | `bread/procedures/MediumBombexplodeProcedure.java` | 68 / 69 / 70 | `bombHurtRadius(bombHe)` / `bombHurt(bombHe)` | shake 100 |
  | `bread/procedures/GlideBombexplodeProcedure.java` | 46 / 47 / 48 | 10.5 / 35 | shake 100 |
  | `bread/procedures/FarMissileexplodeProcedure.java` | 64 / 65 / 66 | 20 / 100 | shake 50；`DsLearnHits.blast`（:67） |
  | `bread/procedures/CloseMissileexplodeProcedure.java` | 69 / 70 / 71 | 18 / 90 | shake 60；`DsLearnHits.blast` |
  | `bread/procedures/MissileexplodeProcedure.java` | 61 / 62 / 63 | 13.5 / 50 | shake 60 |
  | `bread/procedures/Missile2explodeProcedure.java` | 62 / 63 / 64 | 10.5 / 40 | shake 60 |
  | `bread/procedures/Antitankmissile1explodeProcedure.java` | 69 / 70 / 71 | 8.5 / 35 或 48 | shake 60 |
  | `bread/procedures/Rocket_explodeProcedure.java` | 67 / 68 / 69 | 8.5 / 40 | shake 60 |
  | `bread/procedures/FarRocketexplodeProcedure.java` | 60 / 61 / 62 | 20.5 / 50 | shake 60 |
  | `bread/procedures/MortarammoexplodeProcedure.java` | 64 / 65 / 66 | 9.5 / 25 | shake 60 |
  | `bread/procedures/MortarfireammoexplodeProcedure.java` | 65 / 66 / 68 | 7.5 / 20（跳过创造） | shake 60；`setSecondsOnFire(15)` 与 `swing`（:69-70） |
  | `bread/procedures/MortarairbursttrailProcedure.java` | 97 / 98 / 105 | 12 / 30（跳过创造） | 失明、饥饿、`setAirSupply(0)` |
  | `bread/procedures/FireBombexplodebyexplosionProcedure.java` | 61 / 62 / 63 | 22.5 / 30 | `setSecondsOnFire(30)`、shake 100 |
  | `bread/procedures/FireBombexplodebyhitProcedure.java` | 63 / 64 / 65 | 17.5 / 30（30% 概率） | `setSecondsOnFire(30)`、shake 100 |
  | `bread/procedures/AgmexplodeProcedure.java` `damageNearbyLiving` | 83-84 / 86 / 90-92 | ≤12，距离衰减，只 `LivingEntity` | shake 40 |
  | `bread/procedures/GroundMissileexplodeProcedure.java` `damageNearbyLiving` | 93-94 / 96 / 101-103 | 10 或 40，距离衰减 | shake 80；`DsLearnHits.blast` |
  | `bread/procedures/Agm2explodeProcedure.java` `damageConeEntities` | 107-108 / 109 / 118 | 锥 12 格 / 24°，22+30·t·对准 | shake 45 |
  | `munitions/EarthPenetratorOps.java` `hurtLiving` | 300-301 / 306-308 | 28 / 140，衰减 | 无 |
  | `torpedo/TorpedoOps.java` `hurtLiving` | 350-352 / 356-358 | 10 / 48，衰减 | shake 50 |

  执行者开工时重新核对行号（基线可能已变），写进第 6 段。
- **盒心在船上方块命中时是船坞坐标**（只对一半路径成立，Fable 审卡核对）：bread 实体里 35 处 `onHitBlock` 传 `getBlockPos()`（船上 = 船坞，约 2.8e7），这条路径直接建盒时世界里的实体一个也找不到；66 处 `onHitEntity`/tick 传 `getX()`、各 `*trailProcedure` 传实体位置、runtime `MunitionTypes :37-67` 传世界 `pos`——这些路径盒心本来就是世界点，船上实体现在就会被伤到。地形命中时盒心 `(x+.5,y+.5,z+.5)` 往往**在被击方块里面**。
- **已有看墙的实体伤害**：`destruction/WeaponEntityBlast.apply`（`:17-34`）用原版 `Explosion.getSeenPercent(center, entity)`。原版该函数用 `level.clip` 从实体包围盒采样点射向爆点，**盒心在实心方块里时所有射线都被挡**（可见比例恒 0），且是否看得见 VS 船体方块未证——所以本卡不直接用它。
- **船感知的射线**：`vs2/WorldShipRayClip.clip(Level, Vec3 from, Vec3 to, long skipShipId)`（`:126`）同时查地形与船体，返回 `WorldShipRayHit`（`miss()` 为没挡）。
- **FX-02 的命中面**：`destruction/ImpactSnapshots` 存碰撞快照（真实命中点与面），`WeaponDestruction` 取用时"取出即删"；`ImpactIncident.center` 给出面外 0.25 的中心点；没有快照时 `ImpactPoint.refine` 把整数角移到被击面外。

## 3 设计（定死）
**A. 新顶层类 `destruction/LegacyBlastShield`**（服务端，无静态可变状态）
- `static Vec3 center(ServerLevel level, Entity source, double x, double y, double z)`：本次爆炸的**世界坐标遮挡中心**。顺序：FX-02 快照（**只读不删**，见 B）给出的面外中心 → 否则 `ImpactPoint.refine(level, source, (x,y,z))` → 最后经 `BlastWorldPoint.worldOrNull` 转世界（TK-001）；转不出返回 null（调用方按"全挡"处理，不结算伤害但照常发抖屏）。
- `static float seen(ServerLevel level, Vec3 center, Entity e)`：可见比例 0..1。在 `e.getBoundingBox()` 上取采样点（每轴 `n = clamp(ceil(2·边长), 2, 3)` 个均匀点（含两端），最多 27 个），每点用 `WorldShipRayClip.clip(level, 采样点, center, 0L)` 判断，`miss()` 计为可见；返回可见数 / 总数。
- 纯函数 `static double[] samples(minX,minY,minZ,maxX,maxY,maxZ)`（返回扁平坐标数组）与 `static double scale(double amount, float seen)`（`seen ≤ 0` 返回 0，否则 `amount·seen`），方便测试。

**B. FX-02 小扩展（影子表）**：21 处里破坏入口都排在伤害循环之前（例 `Bombexplode :46 highExplosive → :57 循环`、`Agm2explode :65 coneBlast → :70`、`EarthPenetrator :140 → :145`、`Torpedo :230 → :234`），循环时快照早已被 `WeaponDestruction` 的 `take` 取走。所以：`ImpactSnapshots.take` 把取走的快照放进第二张表 `TAKEN`（`WeakHashMap`，同 `MAX_AGE` 过期）；新增 `ImpactSnapshots.peek(Entity, long now)` 先查 `STORE` 再查 `TAKEN`，都不删、过期返回 null。`WeaponDestruction` 的 `take` 语义不变（仍只给一次）。这一扩展在本卡分支上做（FX-02 已在 `a9b8cec`）。

**C. 每个第 2 段表格里的循环**（共 21 处）照同一模式改，数值、半径、排序、实体类型过滤都不动：
1. 循环前算一次 `Vec3 c = LegacyBlastShield.center(...)`，**`c` 只作射线目标**。**盒心与衰减中心 = `BlastWorldPoint.worldOrNull(原盒心)`**（世界点原样返回，船坞点转世界；为 null 时沿用原盒心，每个实体 `seen` 记 0）。这样地形命中除遮挡系数外数值严格不变，船上方块命中只是盒心从船坞换到世界。`c` 为 null 时每个实体 `seen` 记 0。
2. 每个实体 `float s = c == null ? 0 : LegacyBlastShield.seen(level, c, e)`。
3. 扣血数值 `LegacyBlastShield.scale(原数值, s)`；`s ≤ 0` 不调 `hurt`。`DsLearnHits.blast` 传实际扣的数值。
4. 点燃、失明、饥饿、`setAirSupply(0)` 只在 `s > 0` 时施加。
5. **玩家抖屏照旧**（盒内玩家无论是否被挡都抖，隔墙也能感到爆炸）。创造模式跳过照旧。
6. 衰减类（Agm / GroundMissile / Agm2 / EarthPenetrator / Torpedo）：原衰减系数不动，最后再乘 `s`。

**D. 明确不做**：不改任何数值；不动 `WeaponEntityBlast`；不处理核弹；不处理第 7 段列出的其他小伤害点；不把旧过程迁移到 `WeaponEntityBlast`（伤害曲线不同，迁移是平衡问题）。

## 4 验收（不许删改；要改先在卡上申请）
测试编译真实生产类（沿用 `test_weapon_destruction.py` 的桩做法），MC 类用桩。
1. 纯函数：`samples` 对 0.6×1.95×0.6 的盒（村民）给出 2×3×2=12 个点、1×1×1 给 2×2×2=8 个、1.4×2.7×1.4（铁傀儡）给 3×3×3=27 个（`n` 按上式），采样点向盒内缩 0.05（脚底采样点落在台阶/甲板方块边界上时会被判成从实心起射），全部落在盒内；`scale(40, 0)=0`、`scale(40, .5)=20`、`scale(40, 1)=40`。
2. `seen` 任务级（桩 `WorldShipRayClip.clip`：按桩世界的实心格做 DDA）：实体与中心之间一道完整墙 → 0；无遮挡 → 1；墙只挡住实体下半身 → 介于 0 与 1 之间。**演示**：把 `seen` 改成恒返回 1 后第一条失败。
3. `center`：桩 FX-02 快照有面 → 面外 0.25 的点（与 `ImpactIncident.center` 一致）；无快照、整数角 → 与 `ImpactPoint.refine` 相同；`peek` 不删快照（`peek` 后 `take` 仍拿得到）；过期快照 `peek` 返回 null。 **影子表**：`take` 之后同一拍 `peek` 仍拿得到同一快照；3 拍后 `peek` 为 null；`take` 仍只给一次。
4. 覆盖检查（源码契约，同 R3 先例）：第 2 段 21 处循环所在方法里都调用了 `LegacyBlastShield.seen`，且循环内的 `hurt(` 参数经过 `LegacyBlastShield.scale`；列出检查到的文件与行。 另加两条：点燃 / 失明 / 饥饿 / 断气（含 `Mortarfireammo :69-70` 的 `setSecondsOnFire(15)`）调用都在 `s>0` 分支内；盒心表达式只是在原表达式外套了 `BlastWorldPoint.worldOrNull`。
5. 原有测试：`test_weapon_destruction.py`、`test_destruction_drops.py`、`test_munition_runtime.py`、`test_munition_registry.py`、`test_munition_farflight_runtime.py`、`test_eo_weapons.py` 全过，报通过数。
6. 编译：`compileJava --offline` 末几行；对整合线 `merge-tree` 无冲突。
- 游戏内（复制实例，不碰三包；竖直投弹，出生点离目标 ≥50 格，带 `Motion`）：
  ① 地形上 9×9 铁顶 4 层的舱室，舱内与舱外开阔处各放铁傀儡，重航弹（`bombtanshe`）命中顶板：舱内铁傀儡不因旧过程掉血（只看 OP-01 背面效果是否触发，日志 `backface ... entities=` 对得上）；舱外 13 格内开阔处的照常掉血。
  ② 同场景换 `agm_1tanshe`：舱内不掉血；开阔处照常。
  ③ 半掩体：铁傀儡站在一格高矮墙后，只露上半身：掉血少于开阔处同距离的那只。
  ④ 船上（等 TEST-01/02 发射工具，或手动挂架）：炸弹命中船甲板，甲板上露天站着的生物掉血，舱内的不掉；记录与改动前的差异（改动前船上命中不伤任何实体）。
  ⑤ 盒内玩家（生存模式、隔墙）仍有抖屏，不掉血。
  ⑥ 性能：同场景、20 格盒内放 ≥20 个生物，单发与 4 连发，改前改后各 3 次，取 `/forge tps` 或 spark 的 MSPT 峰值对比（每个实体最多 27 条射线）。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：`fx03-legacy-occlusion@c927c10d9d3d5fbff5f12cdc198e8d70db203b41`（顶层 `LegacyBlastAim`；其上为 `6bb04ea`、`a42b030`）
- [x] 编译通过（命令 + 输出末几行）
- [x] 相关测试全跑，各自通过数；验收 2 的演示输出
- [x] 第 2 段 21 处逐个改完，第 6 段列出文件:行（基线若有变化，按实际行号）
- [x] 数值、半径、排序、实体过滤一处未改（diff 自查）
- [x] 抖屏、创造跳过、`DsLearnHits` 照旧
- [x] TK-001：遮挡中心经 `BlastWorldPoint.worldOrNull`
- [x] 无吞异常；新类是顶层类；协议/注册 ID/存档键未改
- [x] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-* HEAD`）

## 6 结果（执行者填）

开工基线：`fx02-impact-snapshot@a9b8cec31f8fa9db3b44da2929ffe4511727b7a2`。`a9b8cec` 不是 `origin/integrate-20261014@b581de5` 的祖先（`merge-base --is-ancestor` 退出码 1），所以分支从 FX-02 拉出，没有把整合线 merge 进来。FX-02 合进整合线之后再 merge（不 rebase）并重跑测试。提交 `a42b030`，已推送 `origin/fx03-legacy-occlusion`。未合整合线，未部署。

改完后的 `seen` / `hurt` 行（`a9b8cec` 上插入遮挡代码之后；改前行号与第 8 段核对一致，FX-02 未动这些文件）：

| 方法 | seen | hurt |
|---|---|---|
| `BombexplodeProcedure.execute` | 63 | 65 |
| `LittleBombexplodeProcedure.execute` | 73 | 75 |
| `MediumBombexplodeProcedure.execute` | 74 | 76 |
| `GlideBombexplodeProcedure.execute` | 52 | 54 |
| `FarMissileexplodeProcedure.execute` | 70 | 72 |
| `CloseMissileexplodeProcedure.execute` | 75 | 77 |
| `MissileexplodeProcedure.execute` | 67 | 69 |
| `Missile2explodeProcedure.execute` | 68 | 70 |
| `Antitankmissile1explodeProcedure.execute` | 75 | 77 |
| `Rocket_explodeProcedure.execute` | 73 | 75 |
| `FarRocketexplodeProcedure.execute` | 66 | 68 |
| `MortarammoexplodeProcedure.execute` | 70 | 72 |
| `MortarfireammoexplodeProcedure.execute` | 72 | 74（`setSecondsOnFire(15)` 在 75，同在 `s>0`） |
| `MortarairbursttrailProcedure.execute` | 104 | 111（失明 107、饥饿 109、`setAirSupply(0)` 110） |
| `FireBombexplodebyexplosionProcedure.execute` | 68 | 70（点燃 71） |
| `FireBombexplodebyhitProcedure.execute` | 70 | 72（点燃 73） |
| `AgmexplodeProcedure.damageNearbyLiving` | 94 | 95 |
| `GroundMissileexplodeProcedure.damageNearbyLiving` | 105 | 107 |
| `Agm2explodeProcedure.damageConeEntities` | 122 | 123 |
| `EarthPenetratorOps.hurtLiving` | 310 | 311 |
| `TorpedoOps.hurtLiving` | 360 | 361 |

盒心仍是原表达式，只外套 `BlastWorldPoint.worldOrNull`；`c` 只给射线。`s≤0` 不调用 `hurt`。抖屏仍在 `s>0` 外面。燃烧弹两个过程没有弹体参数，改走 `centerOfBlock`（方块中心经 `worldOrNull`，忽略格是这一格），`seen` 把首个命中等于忽略格的射线按可见计，不再调用 `center(_fxSl, null,`。燃烧迫击炮的 `swing` 仍只受创造模式跳过约束，不在 `s>0` 里。`DsLearnHits.blast` 在实际 `hurt` 之后调用，参数是 `scale` 之后的数值；没扣血就不记这一发。没有加“中心格实心则退 0.25”（第 7 段非阻塞，没有实测）。

**编译通过。** `D:\5-fx03` 上 `.\gradlew compileJava --offline`（`JAVA_TOOL_OPTIONS=-Xmx1024m`，`libs` 接到 `D:\5\libs`）。末尾：

```
注: 某些输入文件使用或覆盖了已过时的 API。
注: 有关详细信息, 请使用 -Xlint:deprecation 重新编译。
注: 某些输入文件使用了未经检查或不安全的操作。
注: 有关详细信息, 请使用 -Xlint:unchecked 重新编译。
77 个警告

BUILD SUCCESSFUL in 41s
1 actionable task: 1 executed
```

警告是原有的 mixin 目标提示和过时 API，没有错误。未跑 `reobfJar`，未部署。

**测试（桩测，不是游戏内）。** `python tools/ai/test_legacy_blast_shield.py`：`PASS 78 legacy blast shield assertions`。`seen open=1.0 fullWall=0.0 lowerWall=0.33333334`。侧面快照中心 `face center=-0.25,0.5,0.5`，与 `ImpactIncident.center` 相同。无快照整数角 `refine=0.5,1.25,0.5`，`shield` 相同。源码契约 21 处都调用 `seen`，`hurt` 都经过 `scale`，点燃/失明/饥饿/断气在 `s>0` 内，盒心参数是原表达式。

验收 2 演示（临时把 `seen` 的返回改成 `return 1f` 再跑同一条断言，生产文件未改）：

```
seen open=1.0 fullWall=1.0 lowerWall=1.0
Exception in thread "main" java.lang.AssertionError: full wall -> 0, got 1.0
	at com.yourname.radaraddon.destruction.LegacyBlastShieldTest.check(LegacyBlastShieldTest.java:11)
	at com.yourname.radaraddon.destruction.LegacyBlastShieldTest.occlusion(LegacyBlastShieldTest.java:57)
	at com.yourname.radaraddon.destruction.LegacyBlastShieldTest.main(LegacyBlastShieldTest.java:96)
```

原有测试：`test_weapon_destruction.py` PASS 3215；`test_destruction_drops.py` PASS 6；`test_munition_runtime.py` PASS 70；`test_munition_registry.py` PASS 65；`test_munition_farflight_runtime.py` PASS 17；`test_eo_weapons.py` 72 checks passed，另 actual launch/runtime wiring 4 checks passed。

**merge-tree（无冲突）。** `git merge-tree --write-tree HEAD origin/integrate-20261014` 退出码 0，树 `77adbed92f0cada0e58948fe61b45f1bd23680fa`，无冲突文件。再与 `origin/op01-backface@becb149` 试合：退出码 0，树 `8ebd36bba4089bc9b07ec45ba514128fed0c8b98`，冲突文件：无。没有把这次试合提交进分支。

**运行待验。** ①②③⑤⑥没有进游戏。Gradle userdev 的 `runServer` 不能当这次验收（VS 的生产 mixin 要 SRG 名）。没有把 jar 拷进三个整合包，也没有改 `EW-TEST-FX01`。没有另开一份可投弹的客户端，所以没有铁傀儡掉血记录，也没有 MSPT。④ 未运行：等 TEST-01/02。

**必改 1（改法①，提交 `6bb04ea`，已推送 `origin/fx03-legacy-occlusion`）。** `LegacyBlastShield.centerOfBlock` 返回方块中心（经 `worldOrNull`）和忽略格。`seen` 增加可空的忽略格参数：射线首个命中就是这一格时按可见计。`FireBombexplodebyexplosionProcedure` 与 `FireBombexplodebyhitProcedure` 改用这套方法。上表里只有这两行的行号因此后移一行。

**编译通过。** `D:\5-fx03` 上 `.\gradlew compileJava --offline`（`JAVA_TOOL_OPTIONS=-Xmx1024m`，`libs` 接到 `D:\5\libs`）。末尾：

```
注: 某些输入文件使用或覆盖了已过时的 API。
注: 有关详细信息, 请使用 -Xlint:deprecation 重新编译。
注: 某些输入文件使用了未经检查或不安全的操作。
注: 有关详细信息, 请使用 -Xlint:unchecked 重新编译。
77 个警告

BUILD SUCCESSFUL in 34s
1 actionable task: 1 executed
```

警告是原有的 mixin 目标提示和过时 API，没有错误。未跑 `reobfJar`，未部署。

**测试重跑（桩测，不是游戏内）。** `python tools/ai/test_legacy_blast_shield.py`：`PASS 83 legacy blast shield assertions`。方块还在、实体在开阔处 `open=1.0`（大于 0）；同一场景不传忽略格是 `0.0`；中间隔墙 `wall=0.0`。覆盖检查确认这两条入口没有 `center(_fxSl, null,`。验收 2 演示（临时把 `seen` 的返回改成 `return 1f`，生产文件未改）仍失败：

```
seen open=1.0 fullWall=1.0 lowerWall=1.0
Exception in thread "main" java.lang.AssertionError: full wall -> 0, got 1.0
	at com.yourname.radaraddon.destruction.LegacyBlastShieldTest.check(LegacyBlastShieldTest.java:11)
	at com.yourname.radaraddon.destruction.LegacyBlastShieldTest.occlusion(LegacyBlastShieldTest.java:57)
	at com.yourname.radaraddon.destruction.LegacyBlastShieldTest.main(LegacyBlastShieldTest.java:115)
```

原有测试：`test_weapon_destruction.py` PASS 3215；`test_destruction_drops.py` PASS 6；`test_munition_runtime.py` PASS 70；`test_munition_registry.py` PASS 65；`test_munition_farflight_runtime.py` PASS 17；`test_eo_weapons.py` 72 checks passed，另 actual launch/runtime wiring 4 checks passed。游戏内①–⑥仍是运行待验。没有合整合线，没有部署。

**小改（复看要求，提交 `c927c10`，已推送）。** `BlockCenter` 不再是 `LegacyBlastShield` 的内部 record，改成同包顶层类 `LegacyBlastAim`（字段仍是 `point`、`ignore`）。两条火焰炸弹入口改持这个类型。`python tools/ai/test_legacy_blast_shield.py` 仍是 PASS 83，演示仍失败在完整墙。`compileJava --offline`：`BUILD SUCCESSFUL in 55s`，77 个警告，没有错误。上面那六项测试按同样的通过数重跑过。未跑 `reobfJar`，未部署。游戏内仍是运行待验。

### 2026-10-16 Grok 4.6 本地合测包（用户取消船上实测）
**编译通过；运行已验=无新游戏证据；运行待验=④⑤（S5/S6）。不部署。不推送 `test-ship-20261016`。**

- 合入 FX-02 快照 API 后，测试分支把 `tools/ai/test_legacy_blast_shield.py` 的 `fromRuntime` 换成 `putRuntime(e, RuntimeImpactFreeze.freeze(...))` 并加入编译列表（只在 `test-ship-20261016@d8f57ce3`，不推送）。该夹具 **PASS 83**，demo 仍失败在 full wall。
- 同包 `reobfJar --offline` + `sealCores` 过。jar SHA256 `704483096CAFAC7C9BFA607E8550D9DB3B537385C60DAC789022BBC206D58D6A`；`build=d8f57ce30a97`。隔离 `D:\5-tests\SHIP-20261016`。未写三包。
- S5（④ 甲板露天掉血、舱内不吃旧爆炸范围伤害）/ S6（⑤ 生存隔墙有震屏不掉血）：**未运行**。原因：用户 2026-10-16 14:48「不用测了直接过」。无傀儡血量/ActiveEffects 新证据，不把取消写成 PASS。

## 7 风险与未知
- **船上方块命中的行为变化（用户 2026-10-16 已同意）**：只限方块命中路径（`onHitBlock` 传 `getBlockPos()` 的 35 处）。盒心改成世界坐标后，这条路径的船上命中第一次会伤到船上的露天人员和生物；舱内有遮挡保护。实体命中、trail、runtime 路径本来就用世界点，船上实体现在已经会被伤到（改后反而多了遮挡保护）。写卡人与审卡人都建议接受——这是"爆炸伤人看墙"的一致结果。
- `WorldShipRayClip.clip` 每个实体最多 27 条射线，大盒（20 格级）里实体多时有开销；实测⑥定是否需要降采样或给实体数设上限。
- runtime 路径传的世界命中点恰在方块面上，`BlockPos.containing` 有一半机会落进实心格，`seen` 会偏小（FX-02 有快照时不会，中心在面外 0.25）。无快照时可在 `center` 末尾加"中心格实心则朝 `source.position()` 退 0.25"，执行者按实测再定（Fable 非阻塞意见）。
- 遮挡中心落在面外 0.25 格；若被击面外紧贴另一块方块（凹角），中心可能仍在实心里，`seen` 偏小。实测发现再议。
- 本卡不处理：核弹（设计上不看墙）；`MagazineCookoff`（弹药殉爆，舱内爆炸，需单独考虑舱壁）；`WariumBlastFx`、`BvrBioBurst`、`BreadMineBoom`、`RcwsShellFlight`（小伤害点）；`FireBomb` 两个过程另有原版 `level.explode`（原版自带遮挡）与盒形伤害叠加的双重伤害——都记在这里，另开卡。
- `BombexplodeProcedure` 对非重航弹调用方（巡航弹、舰队弹等）固定用 20.5 格 / 100，不随 power 变——数值问题，不在本卡。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
**审卡 2026-10-16 Fable 5.1 / 最高：修后开工（改字 5 处，作者改后不复审；第 7 段第 1 条待用户拍板后才能开工）。**

事实核对（`b581de5`；FX-02 未动 `bread/`、`munitions/`、`torpedo/`，所以与 `c607866` 相同）：
- 第 2 段 21 行的查询/循环/扣血行号**全部核对无误**，半径与数值一致（`Bombexplode :57-59` 20.5/100、`Little :66-70`、`Medium :68-70`（变量名是 `he` 不是 `bombHe`，无碍）、`Glide :46-48` 10.5/35、`FarMissile :64-66` 20/100、`Close :69-71` 18/90、`Missile :61-63` 13.5/50、`Missile2 :62-64` 10.5/40、`Antitank :69-71` 8.5/35|48、`Rocket :67-69` 8.5/40、`FarRocket :60-62` 20.5/50、`Mortarammo :64-66` 9.5/25、`Mortarfire :65-68` 7.5/20、`Mortarairburst :97-105` 12/30、`FireBomb×2` 22.5|17.5/30、`Agm :83-92` ≤12、`GroundMissile :93-103`、`Agm2 :107-118` 锥 12/24°、`EarthPenetrator :300-308` 28/140（`:38-39`）、`Torpedo :350-358` 10/48（`:64`））。
- **没有漏掉的同类循环**：全仓 31 个"盒查询 + `hurt(`"文件，减去表内 21 个与卡头排除的 7 个，剩 `BreadSpreadFields :348-370`（火场 `inFire` 5 点）、`RcwsGuns :60-89`（枪械选目标）、`LoyalWingmanEntity :790-797`（自伤），都不是爆炸范围伤害。
- `WeaponEntityBlast :27` 是全仓唯一的 `getSeenPercent` ✓；`WorldShipRayClip.clip(Level, Vec3, Vec3, long)` 在 `:126`，= 世界 clip + 搜索盒内船的体素 DDA ✓；FX-02 的 `take`/`ImpactIncident.center`/`ImpactPoint.refine` 描述 ✓。

七个重点的结论：
1. 行号/数值见上，全对；表格漏了两处循环内副作用（改字 ④）。
2. **"船上命中盒心是船坞坐标、世界实体一个也找不到"只对一半路径成立**：bread 实体里 35 处 `onHitBlock` 传 `getBlockPos()`（船上=船坞），但 66 处 `onHitEntity`/tick 传 `getX()`、各 `*trailProcedure` 传实体位置、runtime 的 `MunitionTypes :37-67` 传世界 `pos`——这些路径的盒心本来就是世界点，船上实体**现在就会**被这部分伤到。第 2 段和第 7 段第 1 条按此改口（改字 ③），行为变化只限"方块命中路径"。
3. 不用 `getSeenPercent` 的理由成立：原版从采样点向爆心 `clip`，爆心在实心格里时每条射线都先碰到那格，可见比例恒 0；VS 是否替换 `Level.clip` 本仓库核不了。改用 `WorldShipRayClip.clip` 合理：原版 `getSeenPercent` 对玩家盒约 4×7×4≈112 条射线，本卡 ≤27 条更省；每条 = 一次世界 clip + 搜索盒内各船一次体素 DDA，`skipShipId=0` 不跳船也对。性能验法写具体：验收 ⑥ 同场景单发/4 连发，改前改后各 3 次取 `/forge tps` 或 spark 的 MSPT 峰值；20 格盒内放 ≥20 个生物。
4. **"`peek` 与 `take` 谁先谁后互不影响"不成立（改字 ①，阻断）**：21 处里破坏入口都排在伤害循环之前（`Bombexplode :46 highExplosive → :57 循环`、`Mortarammo :43 → :64`、`Agm2explode :65 coneBlast → :70 damageConeEntities`、`EarthPenetrator :140 sphereBlast → :145 hurtLiving`、`Torpedo :230 → :234`），`highExplosive`/`directed` 经 `submitChecked` 已 `take`，循环时 `peek` 永远是 null，B 段形同虚设。改法：FX-02 的 `ImpactSnapshots.take` 把取走的快照放进第二张 `TAKEN`（`WeakHashMap`，同 `MAX_AGE`），`peek` 先查 `STORE` 再查 `TAKEN`；验收 3 加"`take` 之后同拍 `peek` 仍拿得到、3 拍后为 null"。
5. C 段会改数值的地方有两处（改字 ②）：盒心换成面外 0.25 的 `c` 后，衰减类（Agm/GroundMissile/Agm2/EarthPenetrator/Torpedo）的距离最多差 0.75 格、所有盒的边缘实体会进出。改成：**盒心与衰减中心 = `BlastWorldPoint.worldOrNull(原盒心)`（世界点原样返回），`c` 只作射线目标**。这样地形命中除遮挡系数外数值严格不变，船上方块命中只是盒心从船坞换到世界。其余照卡：`scale` 的 double 转 float 不改值；点燃/失明/饥饿/断气进 `s>0` 分支；抖屏照旧。
6. 验收 2 的演示有效：`seen` 恒 1 时"完整墙 → 0"必失败；桩 DDA 测的是采样与计数逻辑，真实遮挡靠已在用的 `WorldShipRayClip`，可接受。覆盖检查用源码契约（R3 先例）可接受，但要加两条（改字 ⑤）。
7. **需要用户先确认**：改后船上方块命中会伤到甲板露天人员和生物（舱内有遮挡保护），这是新伤害来源；但范围比卡写的小（见 2：实体命中、trail、runtime 路径已经在伤）。写卡人与我都建议接受，决定权在用户，拍板前不开工。

改字：
① B 段按第 4 条改为 `TAKEN` 影子表，验收 3 加断言；FX-02 已在 `a9b8cec`，这一扩展在本卡分支上做。
② C-1 按第 5 条拆成"盒心/衰减中心经 `worldOrNull`，`c` 只作射线目标"。
③ 第 2 段"盒心在船上命中时是船坞坐标"与第 7 段第 1 条改口为"方块命中路径（`onHitBlock` 传 `getBlockPos()` 的 35 处）"，并注明实体命中/trail/runtime 路径已是世界点。
④ 表格补：`FarMissileexplodeProcedure :67` 有 `DsLearnHits.blast`；`MortarfireammoexplodeProcedure :69-70` 有 `setSecondsOnFire(15)` 与 `swing`（C-4 的点燃要覆盖它）。
⑤ 验收 4 源码契约加："点燃/失明/饥饿/断气调用在 `s>0` 分支内"、"盒心表达式只套了 `worldOrNull`"；验收 1 采样点向盒内缩 0.05（脚底采样点恰在甲板/台阶的方块边界时会被判成从实心起射）。
非阻塞：runtime 路径传的世界命中点恰在方块面上，`BlockPos.containing` 有一半机会落进实心格，`seen` 会偏小——FX-02 有快照时不会（面外 0.25），无快照时可在 `center` 末尾加"中心格实心则朝 `source.position()` 退 0.25"，执行者按第 7 段第 3 条实测再定。

**作者改字 2026-10-16 Opus 5.5**：按审卡改字 ①–⑤ 落实——B 段改为 `TAKEN` 影子表、验收 3 加影子表断言；C-1 盒心/衰减中心只套 `worldOrNull`，`c` 只作射线目标；第 1、2 段与第 7 段第 1 条改口为"方块命中路径（35 处）"；表格补 `FarMissile :67` 的 `DsLearnHits`、`Mortarfireammo :69-70` 的点燃与 `swing`；验收 1 采样点内缩 0.05、验收 4 加两条契约；验收⑥按审卡写具体性能验法；非阻塞意见记第 7 段。**开工前仍需用户对第 7 段第 1 条拍板。**

**代码审查 2026-10-16 Claude Opus 5.5 / 高（不是执行会话）：修后合，一处必改。** 对象 `fx03-legacy-occlusion@a42b030`（基线 `fx02-impact-snapshot@a9b8cec`，只审 `a9b8cec..a42b030`，25 个文件 +781/−74）。审查环境实跑：`test_legacy_blast_shield.py` PASS 78（覆盖检查列出 21 处 `seen`/`hurt` 行，演示"`seen` 恒 1 → 完整墙断言失败"复现）；`test_weapon_destruction.py` 3215、`test_destruction_drops.py` 6、`test_munition_runtime.py` 70、`test_munition_registry.py` 65、`test_munition_farflight_runtime.py` 17、`test_eo_weapons.py` 72+4，全过；对 `integrate-20261014@b581de5` 的 `merge-tree` 无冲突。
- **通过的部分**：`LegacyBlastShield` 无静态可变状态，`samples` 每轴 2..3、内缩 0.05，`scale(≤0)=0`；`seen` 用 `WorldShipRayClip.clip(采样点→中心, 0L)`，地形只看碰撞形状、液体放行（鱼雷水下不会被水挡成 0）、船体体素一起查。21 处循环逐个看过的 8 处（Bombexplode、Mortarairburst、Mortarfire、FireBomb×2、FarMissile、Agm2 锥、GroundMissile、Torpedo）都是同一模式：盒心/衰减中心 = 原表达式外套 `BlastWorldPoint.worldOrNull`（为 null 沿用原盒心且 `s=0`），`s>0` 才 `hurt`，点燃/失明/饥饿/断气在 `s>0` 分支内，抖屏与 `swing` 照旧，`DsLearnHits.blast` 传缩放后的数值。影子表：`take` 仍只给一次，取走的快照进 `TAKEN`，`peek` 先 `STORE` 后 `TAKEN`、都不删、同 `MAX_AGE` 过期，停服两表都清。
- **必改 1：火焰炸弹方块的遮挡目标在方块整数角上。** `FireBombexplodebyhitProcedure:65` 与 `FireBombexplodebyexplosionProcedure:63` 调 `LegacyBlastShield.center(level, null, x, y, z)`；入口是 `FireBombBlock.onProjectileHit/wasExploded`（`:103`、`:108`），`x,y,z` 是方块坐标。`source==null` 时没有快照，`ImpactPoint.refine` 对 `source==null` 原样返回，射线目标就成了**方块的最小角**。被抛射物命中这条路径方块还在（`explode(..., NONE)` 不拆方块），每条射线终点落在这个方块的碰撞形状边界上，`clip` 记为命中 → 所有实体 `seen=0`，原本该吃 30 点并着火的开阔处实体一点伤害都没有，违背"可见时数值严格不变"。改法（二选一，推荐前者）：① 给 `LegacyBlastShield` 加 `centerOfBlock(level, x, y, z)` 返回方块中心（经 `worldOrNull`）与"忽略格"`BlockPos(x,y,z)`，`seen` 多一个可空的忽略格参数：射线命中且 `blockPos` 等于忽略格时按可见计（中心就在这一格里，首个命中是它说明前面没挡）；两条火焰炸弹入口改用它。② 两条入口直接用 `(x+.5, y+1.25, z+.5)`（顶面外 0.25）作目标——更简单，但方块侧面、底面被挡时不准。补一条任务级测试：桩世界里方块仍在、实体在开阔处 → `seen>0`；方块与实体之间加墙 → 0；覆盖检查里这两条入口不再出现 `center(_fxSl, null,`。
- **非阻塞**：① 其他入口在没有 FX-02 快照、且 `ImpactPoint.refine` 条件不满足（来源离方块 >32 格、区块未就绪、被击格已是空气）时，目标同样会停在整数角上，偏向"多挡"。有快照的碰撞路径不受影响，先记第 7 段，游戏项①②③看实际。② 每个实体最多 27 条 `WorldShipRayClip.clip`，每条还要走船体粗筛；游戏项⑥的 MSPT 数据出来后再判断要不要降采样（例如先测盒心 1 条全通/全挡再决定是否细分）。
- 合并顺序：FX-02 先合（等 Astra 专责验收与 8① 偏航船），FX-03 改完必改项、Opus 复看、Grok 编译后接着合。

**复看 2026-10-16 Claude Opus 5.5（`a42b030..6bb04ea`）：必改 1 修对了，剩一处小改。** 两条火焰炸弹入口改用 `LegacyBlastShield.centerOfBlock`（方块中心经 `worldOrNull`，忽略格 = 方块本身），`seen` 新增可空忽略格：射线首个命中是忽略格时按可见计；船上时忽略格与 `WorldShipRayHit.blockPos` 同为船坞坐标，地形时同为世界坐标，能对上。审查环境实跑 `test_legacy_blast_shield.py` PASS 83（新增"方块还在、开阔处 `open=1.0`，不带忽略格 `withoutIgnore=0.0`；隔墙 `wall=0.0`"，正好复现并证明修掉了原问题；演示照旧失败），覆盖检查里已无 `center(_fxSl, null,`；`test_weapon_destruction.py` 3215 照过。
- **小改（合前）**：`BlockCenter` 写成了 `LegacyBlastShield` 里的内部 record。火焰炸弹入口经 `FireBombBlock.onProjectileHit` 在抛射物 tick 里调用，属于根 AGENTS"tick 所需数据类型使用顶层类"的约束范围（本卡相关经验也写了"新数据类型顶层类"）。挪成同包顶层 `destruction/LegacyBlastAim`（或同名 `BlockCenter`）即可，字段与用法不变；挪完重跑本卡测试，推送后 Opus 只核这一处，不再全量复审。


**用户拍板 2026-10-16**：同意——船上方块命中开始伤露天人员和生物（舱内有遮挡保护）。第 7 段第 1 条从"待用户确认"改为"已定"。请 Opus 按第 8 段改字 ①–⑤ 改卡（含第 2/7 段按"方块命中路径"改口），改完直接进"可开工"，不复审。

**核对 2026-10-16 Opus（`6bb04ea..c927c10`）：通过。** `BlockCenter` 挪成同包顶层 `record LegacyBlastAim(Vec3 point, BlockPos ignore)`，两条火焰炸弹入口与测试同步改名，别无改动；审查环境 `test_legacy_blast_shield.py` PASS 83、演示照旧失败。合并顺序：FX-02 修完 Astra 的 B2 并合入后，本卡接着合。

**合并注意 2026-10-16 Opus（FX-02 作者）**：FX-02 返修 `f64df87` 把 `ImpactSnapshots.fromRuntime` 换成了 `RuntimeImpactFreeze.freeze` + `ImpactSnapshots.putRuntime`（Astra B2：碰撞拍冻结）。本卡生产代码与之无冲突（`integrate` + `op01-backface@77b52d1` + `fx03-legacy-occlusion@c927c10` 合并干净，weapon_destruction 3285、farflight 22 通过），但 `tools/ai/test_legacy_blast_shield.py` 在合并树上编译失败：测试里两处 `ImpactSnapshots.fromRuntime(...)` 改成 `ImpactSnapshots.putRuntime(e, RuntimeImpactFreeze.freeze(level, v, from, to, hit, tick))`，编译清单加 `destruction/RuntimeImpactFreeze.java`。FX-02 合入后、本卡合入前由本卡执行者改，合并后重跑贴通过数。

**合入 2026-10-16 Opus**：按 FX-02 作者的合并注意，把 `test_legacy_blast_shield.py` 两处 `ImpactSnapshots.fromRuntime(...)` 改成 `ImpactSnapshots.putRuntime(e, RuntimeImpactFreeze.freeze(...))` 并把 `RuntimeImpactFreeze.java` 加入编译清单（`fx03-legacy-occlusion@9919bc1`，只改测试）。合后整合线：本卡 PASS 83（演示照旧失败）、weapon_destruction 3228、farflight 41、eo_weapons 72。
