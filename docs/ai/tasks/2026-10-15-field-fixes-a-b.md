# FX-01 用户实测返修：爆炸破坏（A1/A2）+ 吊舱/热像/电视弹/武器站（B2·B6·B10·B12）

> 给编译与实测执行者：代码已写好并推送，本卡只做编译、部署前检查、游戏实测、填第 6 段。
> 报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：待编译；**代码审查通过（Fable 2026-10-16 复核 `0647b95`，合前必改与两项拍板已落实；B 支 `7ebb40c` 同样通过）**，见第 8 段与[审查记录](../reviews/2026-10-15-fx01-review.md)
- 来源：用户 2026-10-15 实测反馈（EW-03/04/05 期间）；用户指定"这些问题你来修复"
- 执行（代码）：Claude Opus 5.5 / 最高｜编译与实测：Grok 4.6 / xhigh（本机 `compileJava --offline` + 进游戏）
- 审查：Claude Fable 5.1 / 最高（A 档：爆炸破坏 TK-001 第 4 轮；武器站同步/网络）；专责验收：GPT 6 Astra（B10 改了电视弹发射上下文，属导引头域，只看第 3 段 B10 一条）
- 基线：`integrate-20261014@b5f3702`｜分支：`fix-blast-20261015@f0eb12f`（A；0647b95 复核通过 + 低剂量地面日志限频 1200 tick）、`fix-eo-field-20261015@87e1afd`（B；7ebb40c + Astra B10-1 修复）
- 部署：两支分别审查，合整合线后由 Grok 4.6 按 EW-02 流程部署；分支 jar 只在复制实例里试
- 相关技术卡：[TK-001](../../../工作经验/tech/TK-001-vs-shipyard-blast.md)（不变量全部保留：世界坐标爆心、整格计剂量、船域等待上限、trace 一行）
- 不许碰：注册 ID、存档键（破坏任务 NBT 只新增 `penetration/jet/toughness/bored`，旧档读入为 0）、主通道协议号

## 1 目标与玩家可见结果
- A1：普通航空炸弹（威力 18）在铁块上炸出半径约 5 的实心坑；爆炸范围不变；其他武器按同一公式同比例变强；伤害约 1 秒内出完（原约 3 秒）。
- A2：打船时外壳先破，没破的外壳挡住舱内；导弹带聚能/半穿甲射流，能打穿机车钢板一类的板。
- B2/B3：吊舱锁定后移动鼠标不丢锁，准星跟着目标走、鼠标只做相对微调，停手 0.12 秒在新点重锁。
- B6：开热像掉帧大幅减少；装了遥远地平线（DH）时，热像里能看到 LOD 远景地形（DH 版本 API 不符时保持原样）。
- B10：电视制导挂架（`tv_guided_missile_rack`）在吊舱/挂架导引头锁定后发射，导弹自己追目标；不锁定时仍是 V 键人在回路。
- B12：武器站 F 锁定 / L 激光 / G 近炸 / 敌我码 / 弹药状态能显示；提前量黄圈出现；右侧模式格、导弹栏、视场档位能点；N 热像在画面里生效。

## 2 已证事实（读代码，2026-10-15）
- 爆心：约 38 个 bread 过程把被击中方块的整数坐标（方块最小角）传进 `WeaponDestruction`；甲板命中时这个点在甲板方块底面，炸点在船内一格；紧贴这个角的格子吃到的剂量只有正常的一小部分。
- 装甲：射线穿实心格每格只损失 CBC 硬度（几乎全为 1），所以没破的铁/钢板几乎不挡后面的伤害。
- 导弹：`mixedracklasermissile_4` 威力 6，普通全向高爆，代码里没有任何穿甲/聚能逻辑。
- 速度：破坏服务每 tick 只给 4 ms；一发威力 18 约 7 万次体素访问加几千次拆方块，分到几十个 tick。
- **铁块"一块不破"的根因未定**：按当时代码模拟，威力 18 应在铁上破到半径约 16（离散），与实测（只有裂纹）不符。推测为运行包 CBC（`5.8.3edited`）的铁块硬度/韧性与源码不同，或那一发不是重航弹（威力 7–10 的裂纹形态更像）。**未证实，不写成定论**；新 trace 行带 `peak=剂量/T韧性` 用来判定。
- AI 船血量：`AiCombatMass.onBurst` 记一笔固定质量扣减，碎块又降低真实质量，等于扣两次（本卡**未改**，属平衡决定，见第 7 段）。
- 电视弹：`EoStationRuntime.updateWeapon` 对 TV 模式总是 `context(mode,null,now)`，目标为空，导弹每 tick "保持航向"，只有 V 键能操纵。
- 吊舱：`stealMouseLook` 只要鼠标一动就清空 `followedTarget`，镜头停在固定点，目标漂出画面后重锁失败。
- 热像：`ThermalSurfaceCache.draw` 每帧在 CPU 上重发最多 10 万个四边形；FLIR 着色器靠原版深度判断天空，DH 的 LOD 在原版深度里是远平面，被涂成冷天空。
- 武器站：`RcwsStationBlockEntity.lastNetSync = Long.MIN_VALUE`，`now - MIN_VALUE` 溢出为负，`sync()` 永远提前返回，站台状态从未发给客户端；UI-002 每帧隐藏旧按钮，新画的格子没有点击；N 热像被取景拷贝抢先（ed8390d 起）。

## 3 设计（已实现，见两支提交说明）
**A（`fix-blast-20261015`）**
- `destruction/ImpactPoint`（关卡胶水）+ `ImpactGeometry`（纯几何）：整数方块角且有存活弹体在 32 格内时，爆心移到弹体来向那一面外 0.25 格（船上在船坞坐标里算，再统一转世界坐标）。
- `DestructionCell` 增加 CBC 韧性 `toughness`、射流打穿标记 `bored`；`DestructionMath.holds`：这一条射线打不碎的格子（`48(E-h) < 10T`）额外吃掉 `0.5·T·L` 能量。
- `WarheadPenetration`：对地/对舰导弹（不含空空、炸弹、鱼雷、核弹）射流预算 `4+4p`（反坦克弹至少 60），单位"韧性×格"；`DestructionJob` 在爆炸射线之前沿飞行方向追一条线，付得起的格子打穿（剂量 10T+1）并让爆炸直接穿过。
- 标定：剂量系数 20→48；衰减 `max(min(CBC硬度,3), 1.5+0.25T)`；单条射线最多给一格半个破坏线（消除远处零星单孔）；剂量不到半个裂纹等级的格子不提交。
- 服务器预算：服务器平均 tick 有余量时每 tick 最多 15 ms（原固定 4 ms），访问上限 13 万、提交上限 2048。
- trace 行新增 `jet=…` 和 `peak=剂量/T韧性`。

**B（`fix-eo-field-20261015`）**
- B10 `EoStationRuntime.updateWeapon`：TV 模式有有效跟踪且不在捕获中 → 带目标；挂架 40° 视场内再从挂架原点用 TV 观测，可见才是非 cue（用挂架这次观测），看不见或在视场外 → 吊舱指引（`withPodCue`），状态"吊舱指引／可发射，弹上待捕获"（Astra B10-1，`87e1afd`）。
- B2 `LaserPodClientController`：跟踪中鼠标增量累加为 `trackSlewYaw/Pitch`，叠在指向目标的视线上；停手 ≥0.12 s 发 TRACK；新跟踪落地后偏移清零。
- B6 `ThermalSectionMesh/ThermalSurfaceCache`：每个区段一次上传静态 `VertexBuffer`，每帧一次 draw；刷新 20→100 tick。`ThermalDhDepth`：软反射取 DH 深度纹理，挂到 FLIR 第一个 pass 的 `DhDepth`；JSON 默认 `DhDepth=scene:depth`，取不到时等同原行为。
- B12：`lastNetSync=-100`；节流改为"延后不丢"；菜单 `broadcastChanges` 每 tick 调 `serviceSync`（锁定时向操作员持续推送目标速度）；`RcwsClickZone` 顶层记录，模式格/导弹栏/视场可点；`RcwsFeedCapture.onStage` 在拷贝取景前先画热像遮罩并合成。

## 4 验收（不许删改）
1. 编译：`compileJava --offline` 两支各自通过；合并后一次 `reobfJar --offline`（含 sealCores）通过。贴末几行。
2. 测试：`test_weapon_destruction.py` ≥3162 项通过（含：撞击面、装甲遮挡〔把 `SHIELD` 改 0 后该项失败〕、射流深度、射流存读档）；`test_destruction_drops.py`、`check_destruction_inventory.py`、`test_eo_weapons.py` 通过。
3. A1 游戏内：铁块平台投一发航空炸弹（聊天先发 `FX01 A1 #n`）→ 实心坑半径约 5，10 秒内 `jobs=0`，坑在约 1 秒内出完；日志贴该发 `[weapon-destruction]` 行（若有）。再换中航弹、JDAM 各一发，坑大小按威力递增。
4. A2 游戏内：航空炸弹打 AI 船甲板 → 命中处甲板先开洞，日志 `-> ok`；`mixedracklasermissile_4` 打 `railways:white_slashed_locometal` 墙 → 打穿至少 3 层，日志 `jet=28`。
5. B10：吊舱 F 锁定移动的船，发射电视制导挂架导弹，不按 V → 导弹命中或明显追向目标；不锁定发射 → 仍可 V 键操纵。
6. B2：锁住移动的车/船后小幅移动鼠标 → 不丢锁、目标不漂出画面，停手后跟踪框落在新点。
7. B6：同一场景开关热像各记 F3 帧数（关光影、开 Oculus 各一遍），掉帧明显小于之前的约 40 帧；装 DH 时热像远景可见（截图）。
8. B12：重型武器站 F 锁定后"F 锁定"格亮、黄圈出现且锁飞机时在目标前方；L/G 格随按键变化；用鼠标点四个模式格和视场档位都生效；N 热像画面变灰度热像。
9. 日志无新异常堆栈（`workspace.py log` 摘要）。

## 5 自检（执行者勾）
- [x] 编译输出已贴 ｜ [x] 测试数已贴 ｜ [x] 游戏内 3–8 每项"已验 / 未运行（原因）"

## 6 结果（执行者填）
执行：Grok 4.6 / xhigh。独立 worktree，未改功能、未部署三包、未推送 `fx-test` / 未合 `integrate-20261014`。编译未改任何源码。

### 工作树与提交
- A：`D:/5-fx-blast` `origin/fix-blast-20261015@cae04296274ed274824badaae3b7fb491517c27a`（干净，无编译修复）
- B：先按原指令编 `7ebb40c`；卡头改为 `87e1afd`（Astra B10-1）后，`D:/5-fx-eo` 改到 `87e1afd3158b101a67fa7d7d0b04941a80f78d1f` 再编一次（干净，无编译修复）
- 测试包：`D:/5-fx-test` 本地分支 `fx-test`（不推送）。基线 `b5f3702` fast-forward A，再 merge `7ebb40c` → `cc26f80`，再 merge `87e1afd` → `ec5fd1c9fb6c9d6e0ffd34b61fad82f6af95e229`。两次 merge 均无冲突。

### 1 编译
A `D:/5-fx-blast` `./gradlew compileJava --offline` 末 20 行（javac 警告原文在 PowerShell 管道里是 GBK/UTF-16 混码；结尾 ASCII 如下）：

```
    private static void initServerLevelAccess(ClassLoader cl) {
                        ^
注: 某些输入文件使用或覆盖了已过时的 API。
注: 有关详细信息, 请使用 -Xlint:deprecation 重新编译。
注: 某些输入文件使用了未经检查或不安全的操作。
注: 有关详细信息, 请使用 -Xlint:unchecked 重新编译。
77 个警告

BUILD SUCCESSFUL in 51s
1 actionable task: 1 executed
```

B `D:/5-fx-eo@7ebb40c` 同上命令（52s）。卡头改为 `87e1afd` 后再编一次，`cmd` 重定向末行：

```
注: 某些输入文件使用或覆盖了已过时的 API。
注: 有关详细信息, 请使用 -Xlint:deprecation 重新编译。
注: 某些输入文件使用了未经检查或不安全的操作。
注: 有关详细信息, 请使用 -Xlint:unchecked 重新编译。
77 个警告

BUILD SUCCESSFUL in 50s
1 actionable task: 1 executed
```

B `D:/5-fx-eo@7ebb40c` 第一次（保留）：

```
    private static void initServerLevelAccess(ClassLoader cl) {
                        ^
注: 某些输入文件使用或覆盖了已过时的 API。
注: 有关详细信息, 请使用 -Xlint:deprecation 重新编译。
注: 某些输入文件使用了未经检查或不安全的操作。
注: 有关详细信息, 请使用 -Xlint:unchecked 重新编译。
77 个警告

BUILD SUCCESSFUL in 52s
1 actionable task: 1 executed
```

合并后 `D:/5-fx-test` `./gradlew reobfJar --offline`（含 sealCores）两次均过。第一次 `cc26f80`（A+`7ebb40c`）1m 52s；第二次 `ec5fd1c`（再合 `87e1afd`）末行：

```
> Task :reobfJar
> Task :compileSealtoolJava UP-TO-DATE
> Task :processSealtoolResources NO-SOURCE
> Task :sealtoolClasses UP-TO-DATE
> Task :sealCores
seal [D:\5-fx-test\build\libs\early-warning-1.0.0.jar]
sealed D:\5-fx-test\build\libs\early-warning-1.0.0.jar

BUILD SUCCESSFUL in 2m 36s
10 actionable tasks: 7 executed, 3 up-to-date
```

现用产物：`D:\5-fx-test\build\libs\early-warning-1.0.0.jar` 58492081 字节 SHA256 `277AD222755BE207EEC4AD6C956EF8F549FAD831B9A28A7ED54AA7BBF6BABA64`。jar 内 `radaraddon/build.properties`：

```
version=1.0.0
commit=ec5fd1c9fb6c
dirty=false
built=2026-10-15T17:55:50.959102Z
```

编译修复：无。

### 2 测试
A `python tools/ai/test_weapon_destruction.py`：`PASS 3162 actual-job/math/codec assertions; cells=1653 upper/lower=1.0144364422268852 front/back=4.32446615564503`（另有 `wall dose max=370 total=164170`）
A `python tools/ai/test_destruction_drops.py`：`PASS 6 destruction drops`
A `python tools/ai/check_destruction_inventory.py`：`PASS source migration gate: 54 entries; gameplay pending=54`
B `python tools/ai/test_eo_weapons.py`（`7ebb40c` 与 `87e1afd` 各一次）：`EO weapons: 72 checks passed` / `EO actual launch/runtime wiring: 4 checks passed`
B 额外（`87e1afd` 新增，非本卡第 2 条硬性项）：`python tools/ai/test_eo_station.py` → `EO production station assertions: 51 passed`

### 游戏实例（未启动）
复制海猴到 `D:/5-tests/FX01-instance`，只换该副本 `mods/early-warning-1.0.0.jar`（现为 `277AD222` / `commit=ec5fd1c9fb6c`）。PCL 版本名 `EW-TEST-FX01`（junction `versions/EW-TEST-FX01` → 该副本）。三包 `mods/` 未由本会话写入。复制窗口内三包被其他会话换成 SHA `2B2DABAC…` 58513006（交接记 `ac3b57a` fleet 3）；不是本测试包。本会话未还原、未覆盖。

### 3–9 游戏项
3 A1：未运行（复制实例已就绪，用户尚未启动 `EW-TEST-FX01`）
4 A2：未运行（同上）
5 B10：未运行（同上）
6 B2：未运行（同上）
7 B6：未运行（同上）
8 B12：未运行（同上）
9 日志：未运行（无 `D:/5-tests/FX01-instance/logs/latest.log`）

## 7 风险与未知
- 铁块不破的真实原因未证实；若新 trace 显示 `peak` 远低于 `10×T` 或 T 远大于 9，说明运行包的 CBC 数值与源码不同，需按 trace 重新标定（只改 `CBC_DAMAGE_PER_ENERGY` / `blastHardness`）。
- 标定只在网格模拟里验证（平地、单一材质）；船体混合材质、copycat 薄板的实际效果待实测。
- 射流只给类名命中的对地/对舰导弹；漏掉的弹种按需补进 `WarheadPenetration.SURFACE`。
- AI 船"固定扣减 + 碎块质量"双扣未改；若用户认为 AI 船太脆，改 `AiCombatMass.onBurst` 的扣减比例（另立卡）。
- DH API 名称（`DhApi$Delayed.renderProxy.getDhDepthTextureId`）按记忆写，软反射失败只记一次警告并退回原行为。
- 每 tick 15 ms 的破坏预算会在大爆炸时抬高 MSPT；服务器平均 tick 超过约 27 ms 时自动退回 4 ms。

## 8 审查结论（审查者填）

**代码审查 2026-10-15 Fable 5.1 / 最高**（[记录](../reviews/2026-10-15-fx01-review.md)）：
- **A `fix-blast-20261015@cae0429`：代码审查通过，待编译；合前必改 2 处（修后合）。** ① `WeaponDestructionService.trace` 的 `peak/peakToughness/dosed` 只遍历 `job.commits`，而 `commits` 已被 `worthCommit`（dose ≥ 0.5T）过滤：打铁时所有格都低于 4.5 的那一发会记成 `no-dose`、`peak=0`，正好把第 7 段要靠 `peak` 判定的场景记错。`peak` 改为遍历 `job.cells`，另加 `sub=<被滤掉的格数>`，7 条分类不动。② `WarheadPenetration.SURFACE` 的 `"laserguided"` 捞到激光制导火箭与激光制导迫击炮弹，`"missiletanshe"` 捞到反导拦截弹 `Portableantimissilemissiletanshe`（`AamKind` 对它返回 NONE）；删 `"laserguided"`，排除 `rocket/mortar/antimissile`。其余核实：撞击面在船坞系算完再统一转世界（TK-001 不变量 1 保住）；方向在船坐标转换之后才用速度填，`directed()` 语义不变；旧档四个新键读 0 即旧行为；copycat 薄板不会反而打不破；接触伤害路径未改；根因写的是推测。本地 3162 PASS，三个反证（`SHIELD=0`、`STANDOFF=0`、不标 `bored`）都失败。
- **B `fix-eo-field-20261015@7ebb40c`：代码审查通过，待编译；无阻塞。** 跟踪中拨杆在 ACQUIRING 与 `followBlockedUntilSeq` 前后不跳，偏移在所有退出路径清零；静态 `VertexBuffer` 四条移除路径都 close，矩阵与原 CPU 路径等价、shader 相同；DH 反射失败退回原行为；`lastNetSync=-100` 与"延后不丢"成立，船坞坐标不广播保留，操作员推送 5 包/秒；点击区与绘制坐标逐个一致。非阻塞：取景帧热像遮罩会多建一次（FLIR 监听与取景同为 LOWEST）；机炮吊舱/机枪站 tick 不调 `flushSync`；捕获失败时十字跳回旧点属预期。
- **需要用户拍板**：① `capRay=5T` 把任何威力的坑半径封顶在约 8 格（1536 射线下 d≥7.8 不足 2 条射线/格），重弹只深不宽；与 EW-08 的 `raysForRadius`（小弹头 128 射线 → 封顶约 2.3 格）相撞，两卡一起定。② 15 ms 预算按 100 拍均值放行，大爆炸几拍可到 45–50 ms；接受尖峰还是改按本拍剩余时间。

**用户拍板 2026-10-15**：① 坑半径随威力放大；② 破坏预算改按本拍剩余时间。Fable 定做法（Opus 改进 A 支，合前一起做，改完我只看这两处与新测试）：
1. **坑半径**：保留射线数 1536，把单条射线封顶随威力放大——`capRay(dose,T,power) = min(dose, 5T·max(1,(power/18)²))`。推导：距爆心 d 格的格子平均吃到 `1536/(4πd²)` 条射线，封顶 c·T 时能破的最远距离 `r_max = sqrt(1536·c/(10·4π))`，c=5 时 7.8 格；c ∝ power² 则 r_max ∝ power（威力 18 → 7.8，30 → 13，40 → 17）。威力 ≤18 的封顶不变，"远处零星单孔"的保护在普通航弹上原样保留；重弹允许单条射线在更远处破格，这是放大半径的代价，实测若重弹甲板上又出零星单孔，再换成第二种做法（`he()` 射线数 ∝ power²，上限 8192，成本随之上升）。`DestructionJob.step` 里把 `request.profile().power()` 传进 `capRay`。验收 2 加：`capRay(1000,9,18)=45`、`capRay(1000,9,36)=180`、`capRay(1000,9,6)=45`；威力 36 的平地铁坑半径 > 威力 18 的（用现有桩世界，断言破坏格最远 x 更大）。**与 EW-08**：EW-08 的 `raysForRadius` 把小半径弹头的射线数降到 128，叠上 5T 封顶会把小弹头坑半径封到约 2.3 格；EW-08 开工时以本决定为准复核 `RAY_FLOOR`（建议 ≥512）并让 F3 对比把这条测出来。
2. **预算**：`WeaponDestructionService` 在 `ServerTickEvent` START（HIGHEST）记 `tickStartNanos`，END 里 `budget = clamp(45 ms − (now − tickStartNanos), 2 ms, 15 ms)`；没记到起点（首拍）按 4 ms；删掉 `getAverageTickTime` 那条。`budgetNanos` 改成纯函数 `budgetNanos(long elapsedThisTickNanos)`，验收 2 加三点：已用 10 ms → 15 ms；已用 35 ms → 10 ms；已用 44 ms → 2 ms。`MAX_VISITS/MAX_COMMITS` 不动。


**作者修改 2026-10-16（Claude Opus 5.5）→ `fix-blast-20261015@0647b95`，请 Fable 只复核这四处与新断言：**
- A-1：`trace` 的 `peak/peakToughness` 遍历 `job.cells`（dose>0），新增 `sub=`（dose≥1 但未过 `worthCommit`）；`dosed` 与 7 条分类不动。另：地面 `dosed==0` 但 `sub>0` 时也打印（结论仍是 `no-dose`），否则"只出裂纹"那一发仍然没有行——这是打印门槛的唯一改动，请一并确认。
- A-2：删 `laserguided`；排除词加 `rocket/mortar/antimissile`。类名过滤后命中：Agm1–4、Tvguided、Antitank5/6、Arm、Cruise（含 Fleet）、Ground1–3、Missile/Missile2、Spike；Antiair/Closemissile2/Farmissile2/Ground3(SAM) 由 `isAam` 在运行时挡掉。
- 坑半径：`capRay(dose,T,power)=min(dose,5T·max(1,(p/18)²))`，`DestructionJob` 传 `profile.power()`。
- 预算：`tickStart`（HIGHEST, START）记起点；END 用纯函数 `DestructionMath.budgetNanos(已用)` = clamp(45−已用, 2, 15) ms，未记到起点 4 ms；删 `getAverageTickTime`。
- 非阻塞顺带：`ImpactPoint.refine` 加 `isLiveLevel` 守卫。
- 测试 `test_weapon_destruction.py` 3173 PASS：`capRay(1000,9,18)=45`、`(…,36)=180`、`(…,6)=45`；桩世界铁墙威力 36 比 18 更宽（r 15.6 vs 11.2）更深（x 6 vs 3）；预算 10→15、35→10、44→2、无起点→4 ms；全低剂量地面爆炸打印 `peak=4/T9.0 sub=37 … -> no-dose`，真空爆炸不打印。

**复核 2026-10-16 Fable 5.1：A 支 `0647b95` 代码审查通过，待编译。** 四处逐一对上：① `capRay(dose,T,power)=min(dose,5T·max(1,(p/18)²))`，`DestructionJob` 传 `profile.power()`；② `tickStart` HIGHEST/START 记起点，END 用 `DestructionMath.budgetNanos(start−tickStart)`，起点未记按 4 ms，`getAverageTickTime` 已删，类本身是 FORGE 总线订阅者，新 handler 会注册；③ `trace` 的 `peak/peakToughness` 遍历 `job.cells`（非空气、非流体、dose>0），`sub` 计 dose≥1 且未过 `worthCommit` 的格，`dosed` 与 7 条分类不动；④ 白名单删 `laserguided`，排除 `rocket/mortar/antimissile`。顺带的 `ImpactPoint.refine` 加 `VsPhysics.isLiveLevel` 守卫，方法存在。**打印门槛改动确认**：`!ship && (dosed==0 && sub==0 || broken>0)` 才静默——运算优先级正确，地面全低剂量那一发现在会打 `-> no-dose` 并带 `peak/sub`，真空爆炸仍不打；这正是第 7 段判铁块根因要的行。非阻塞提醒：这条新行没有限频，密集火箭/小弹打地面且一块不破时每发一行，若日志刷屏，给"地面且 `dosed==0`"这一类加 `refusal` 同款的 1200 tick 限频即可。本地复跑 3173 PASS，新增断言全部在：封顶 45/180/45、威力 36 铁坑 r 15.6/深 6 对威力 18 的 11.2/3、预算 15/10/2/4 ms、全低剂量地面行 `peak=4/T9.0 sub=37 … -> no-dose`、真空不打印。等 Grok 4.6 贴编译后合整合线。


- 2026-10-16 Opus：按 Fable 非阻塞提醒，全低剂量地面日志行限频每 1200 tick 一行（同 refusal），`f0eb12f`；3173 PASS。编译以 `f0eb12f` 为准。
