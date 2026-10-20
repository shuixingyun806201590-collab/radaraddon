# FX-01 用户实测返修：爆炸破坏（A1/A2）+ 吊舱/热像/电视弹/武器站（B2·B6·B10·B12）

> 给编译与实测执行者：代码已写好并推送，本卡只做编译、部署前检查、游戏实测、填第 6 段。
> 报告与事实不符、删验收、没推送说推送，扣分比返工重。

- 状态：**A、B 都已合整合线**：A `9532c5e` → `integrate-20261014@03d7cca`（2026-10-16 Opus 合；Fable 续审通过 + 合前两处已补，Grok 4.6 `compileJava` 通过）；B 已在 `aac08ca`。未部署三包，下一次部署后测 EW-03。
- 来源：用户 2026-10-15 实测反馈（EW-03/04/05 期间）；用户指定"这些问题你来修复"
- 执行（代码）：Claude Opus 5.5 / 最高｜编译与实测：Grok 4.6 / xhigh（本机 `compileJava --offline` + 进游戏）
- 审查：Claude Fable 5.1 / 最高（A 档：爆炸破坏 TK-001 第 4 轮；武器站同步/网络）；专责验收：GPT 6 Astra（B10 改了电视弹发射上下文，属导引头域，只看第 3 段 B10 一条）
- 基线：`integrate-20261014@cd17eec`｜分支：`fix-blast-20261015@9532c5e`（A；141a29b + 合前两处：核心洞断言、射流跳过已打通格）、`fix-eo-field-20261015@87e1afd`（B；7ebb40c + Astra B10-1 修复）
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
- [x] 编译输出已贴 ｜ [x] 测试数已贴（合后树 PASS 3235 + 协议 7；drops PASS 6）｜ [x] 游戏内 A 支各项已填（引爆未运行，见第 6 段）

## 6 结果（执行者填）
执行：Grok 4.6 / xhigh。独立 worktree，未改功能、未部署三包、未推送 `fx-test` / `integrate-*`。编译未改任何源码。

### 本轮（测试包 `ca26eac` = `cd17eec`+`114d4bb`，2026-10-16 Grok 4.6）
用户指定把 `op01-backface@114d4bb`（已含 A `9532c5e`）合到当时的 `integrate-20261014@cd17eec` 打测试包；**不推送**。Opus 随后已把 A 单独合进 `03d7cca`（见卡头）；本包仍是 `cd17eec`+`114d4bb`，只进 `EW-TEST-FX01`。

**编译（A 合整合线前最后一次）**：`D:/5-fx-blast` detach `9532c5ef9b33e798ec0b12132c8b4d840fd5b709` `./gradlew compileJava --offline --rerun-tasks`：`BUILD SUCCESSFUL in 57s`，77 警告，无编译修复。末行与下段 58s 记录同型（`initServerLevelAccess` 弃用注 + 77 警告）。

**测试包**：`D:/5-fx-test` 本地分支 `fx-test` 重置 `cd17eec` 后 merge `114d4bb` → `ca26eac9db02`（parents `cd17eec` `114d4bb`）。merge-tree 无冲突。`./gradlew reobfJar --offline` 含 `sealCores`：`BUILD SUCCESSFUL in 3m 4s`。产物 `early-warning-1.0.0.jar` 58533976 字节 SHA256 `9B1EC173DB4E090C2BE72B66845077F3C12371BB8B22951D90F484EAD69B610B`。`radaraddon/build.properties`：`version=1.0.0` `commit=ca26eac9db02` `dirty=false` `built=2026-10-16T01:29:48.816068Z`。`MunitionNetwork VERSION="7"`。已覆盖 `D:/5-tests/FX01-instance/mods/early-warning-1.0.0.jar`。三包未写。

**桩测**（合后树 `D:/5-fx-test`）：
```
PASS 3235 actual-job/math/codec assertions; cells=1653 upper/lower=1.0144364422268852 front/back=4.32446615564503
PASS munition network contract: protocol 7, message 1 = BackfaceFxPacket
PASS 6 destruction drops
```

**A 支游戏项**（`EW-TEST-FX01`，日志 `Early Warning 1.0.0 build=ca26eac9db02 dirty=false protocols main=356 eo=4 munition=7 …`，09:44:11）。铁垫/4 层墙/3 层/8 层/舱内玻璃羊毛木板铁+村民已刷（截图 `D:/5-tests/FX01-instance/screenshots/2026-10-16_09.48.57.png`、`09.50.54.png`）。`/summon radaraddon:bombtanshe`/`agm_1tanshe` 实体出现，但 `/radar_destruction status` `jobs=0 submitted=0 finished=0 applied=0`，无 `[weapon-destruction] blast` 行。命令召唤箭无 `shoot()` 速度；炸弹 `inGround` 路径 `discard` 不引爆。挂架发射未做。
- 直击外露面必留坑：未运行（召唤未产生破坏任务；墙完好）
- 坑半径随威力变大：未运行（同上）
- 厚叠层越厚越难打穿：未运行（8 层已刷，未引爆）
- 日志 `jet=`/`peak=`/`sub=`：未运行（无 blast 行）

### 上轮（A `9532c5e` 编译，2026-10-16）
- A：`D:/5-fx-blast` detach `fix-blast-20261015@9532c5ef9b33e798ec0b12132c8b4d840fd5b709`（干净，无编译修复）
- B：仍在整合线（含 `87e1afd`）。本轮未再编 B。
- 本轮指令：只 `compileJava --offline`。未重跑 destruction 测试、未打测试包、未合整合线。当时 `origin/integrate-20261014` 仍为 `cd17eec`（`9532c5e` 不是祖先）。

A `D:/5-fx-blast@9532c5e` `./gradlew compileJava --offline` 末行：

```
    private static void initServerLevelAccess(ClassLoader cl) {
                        ^
注: 某些输入文件使用或覆盖了已过时的 API。
注: 有关详细信息, 请使用 -Xlint:deprecation 重新编译。
注: 某些输入文件使用了未经检查或不安全的操作。
注: 有关详细信息, 请使用 -Xlint:unchecked 重新编译。
77 个警告

BUILD SUCCESSFUL in 58s
1 actionable task: 1 executed
```

编译修复：无。等 Opus 把 A 合进 `integrate-20261014` 后再按 EW-02 `reobfJar --offline`（含 sealCores）部署三包；部署前三包 `config` 里 `valkyrien_` 开头开关改 `false`。

### 上轮（A `141a29b`，2026-10-16）
- A：`D:/5-fx-blast` detach `fix-blast-20261015@141a29b3e75add26590cc2762c8e34acf76736a9`（干净，无编译修复）
- B：仍在 `integrate-20261014@aac08ca`（含 `87e1afd`）。本轮未再编 B。
- 本轮指令：只 `compileJava --offline`。未重跑 destruction 测试、未打测试包、未合整合线。`origin/integrate-20261014` 仍为 `aac08ca`（`141a29b` 不是祖先）。

A `D:/5-fx-blast@141a29b` `./gradlew compileJava --offline` 末行：

```
    private static void initServerLevelAccess(ClassLoader cl) {
                        ^
注: 某些输入文件使用或覆盖了已过时的 API。
注: 有关详细信息, 请使用 -Xlint:deprecation 重新编译。
注: 某些输入文件使用了未经检查或不安全的操作。
注: 有关详细信息, 请使用 -Xlint:unchecked 重新编译。
77 个警告

BUILD SUCCESSFUL in 49s
1 actionable task: 1 executed
```

编译修复：无。等 A 合进整合线后再按 EW-02 做 `reobfJar --offline`（含 sealCores）部署三包。

### 上轮（A `f0eb12f`，基线 `aac08ca`）
- A：`D:/5-fx-blast` `fix-blast-20261015@f0eb12f34aef1f920c3fba6f38f0c83ec90fa1dc`（`0647b95` + 地面日志限频；干净，无编译修复）
- B：已在 `integrate-20261014@aac08ca713f6907c43314b0b180207461069647a`（含 `87e1afd`）。本轮未再编 B。
- 测试包：`D:/5-fx-test` 本地 `fx-test` 重置到 `aac08ca` 后 merge `origin/fix-blast-20261015` → `1a3c46849860a49e050f019fddf546241b9de24b`（不推送）。无冲突。

### 1 编译
A `D:/5-fx-blast@f0eb12f` `./gradlew compileJava --offline` 末行：

```
    private static void initServerLevelAccess(ClassLoader cl) {
                        ^
注: 某些输入文件使用或覆盖了已过时的 API。
注: 有关详细信息, 请使用 -Xlint:deprecation 重新编译。
注: 某些输入文件使用了未经检查或不安全的操作。
注: 有关详细信息, 请使用 -Xlint:unchecked 重新编译。
77 个警告

BUILD SUCCESSFUL in 37s
1 actionable task: 1 executed
```

B 先前 `87e1afd`：`BUILD SUCCESSFUL in 50s`（本轮未再编）。

本轮测试包 `D:/5-fx-test` 重置 `aac08ca` 后 merge `f0eb12f`，`./gradlew reobfJar --offline`（含 sealCores）：

```
> Task :reobfJar
> Task :compileSealtoolJava UP-TO-DATE
> Task :processSealtoolResources NO-SOURCE
> Task :sealtoolClasses UP-TO-DATE
> Task :sealCores
seal [D:\5-fx-test\build\libs\early-warning-1.0.0.jar]
sealed D:\5-fx-test\build\libs\early-warning-1.0.0.jar

BUILD SUCCESSFUL in 1m 21s
10 actionable tasks: 7 executed, 3 up-to-date
```

现用产物：`D:\5-fx-test\build\libs\early-warning-1.0.0.jar` 58492556 字节 SHA256 `283F7904563FD77D9D495067AC96D340F362DDCFE2FA875C6EBA109AEC5F2AB9`。jar 内 `radaraddon/build.properties`：

```
version=1.0.0
commit=1a3c46849860
dirty=false
built=2026-10-15T18:17:55.254211600Z
```

编译修复：无。

### 2 测试
A `python tools/ai/test_weapon_destruction.py`（`f0eb12f`）：
```
wall dose max=370 total=164170
iron crater power18 r=11.180339887498949 depth=3  power36 r=15.620499351813308 depth=6
PASS 3173 actual-job/math/codec assertions; cells=1653 upper/lower=1.0144364422268852 front/back=4.32446615564503
```
先前 `cae0429` 为 PASS 3162；本轮目标 ≥3173，已达。
A 先前 `test_destruction_drops.py`：`PASS 6 destruction drops`；`check_destruction_inventory.py`：`PASS source migration gate: 54 entries; gameplay pending=54`（本轮未重跑，A 本轮指令只要求 destruction 主测）。
B 先前 `test_eo_weapons.py`：`EO weapons: 72 checks passed` / `EO actual launch/runtime wiring: 4 checks passed`。

### 游戏实例
复制海猴 `D:/5-tests/FX01-instance`，PCL 版本 `EW-TEST-FX01`。本轮只替换该副本 `mods/early-warning-1.0.0.jar` 为上述 `283F7904…` / `commit=1a3c46849860`。三包本体未写；本轮覆盖前后海猴 jar 均为 SHA `F7344625…` 58521552（其他会话产物，不是本测试包）。

### 3–9 游戏项
3 A1：未运行（jar 已换成 `1a3c468`，用户尚未在 `EW-TEST-FX01` 投弹；无 `[weapon-destruction]` 原文）
4 A2：未运行（同上）
5 B10：未运行（同上）
6 B2：未运行（同上）
7 B6：未运行（同上）
8 B12：未运行（同上）
9 日志：未运行（无 `D:/5-tests/FX01-instance/logs/latest.log`）

### 10 三包部署 2026-10-16（Grok 4.6）
`D:/5-deploy` detach `03d7cca`，`reobfJar --offline`+sealCores 过。三包 `early-warning-1.0.0.jar` **58504688** SHA256 `B1915CB34418726CD425DE58ED7BA1BFB490D4847E2BF9BC51C0859B5C9BCB07`，jar 内 `commit=03d7cca1ad48 dirty=false`。覆盖 9d85b74。海猴 bons `valkyrien_*` 16 键 false。游戏 A1/A2 **运行待验**。专用服未同步。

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

**用户 2026-10-16 追加要求（实测：导弹直击外层装甲一点坑都没有）**：直击区域除基岩类不可破坏方块外全部破坏，约半径 5 格。Opus 实现 → `af4cd2a`：爆炸射线前，对每个域里撞击点周围半径 `coreRadius=clamp(1.5+0.2p, 2, 6)`（p6≈2.7、p12≈3.9、p18≈5.1、≥22.5 为 6）的格子逐格采样，可破坏的直接打到 CBC 破坏线并标记打通（爆炸从洞里穿过）；空气、液体、不可破坏方块不动，保护过滤照常；只对有武器实体的命中生效（殉爆、接触、被拒的任务不加）。存档 `core/coreIndex`。测试 3179 PASS；关掉核心时"核心打穿 T=60 装甲"一项失败。**需 Fable 复核这一处**（新增玩法规则，A 档）。
- 实测待确认：用户这次截图用的 jar 是否已含 A 支；请 Grok 贴该发的 `[weapon-destruction]` 行。
- 用户同日修正："也不是必然碎，反正数值很高"。`2ced6c0`：核心改为叠加高剂量 `coreDose=20p·(1−0.5(d/r)²)`（中心 20p，边缘 10p），到破坏线才碎并打通；p6 中心可碎韧性 ≤12（铁 9、板 6）、边缘 ≤6；p18 为 ≤36/≤18；更硬的装甲可能扛住。测试 3183 PASS；关核心时"轻型导弹直击打穿铁"一项失败。编译与 Fable 复核以 `2ced6c0` 为准。
- 用户再修正："抗住看厚度，叠的越厚越不容易打穿，但是前面的至少会留坑"。`141a29b`：核心内每格沿弹道（弹体世界速度，所有武器命中都记录；未知时朝撞击点）往回量"前方装甲"=Σ10T×路径（不可破坏为无穷）；前方无遮挡的外露面必到破坏线（留坑，再硬也留）；更深的格得 coreDose−前方装甲。p6 打穿一层铁、第二层只裂；p18 轴线上三层；T=60 板：表面留坑、后一层扛住。测试 3184 PASS；两个反例（忽略前方装甲 / 外露面不保底）失败。编译与 Fable 复核以 `141a29b` 为准。

**续审 2026-10-16 Fable 5.1（`0647b95`…`141a29b` 五个提交）：代码审查通过，待编译；合前补两小处（修后合）。** A-1/A-2 与两项拍板逐条落实；核心阶段（直击核心、高剂量、按前方装甲扣减）结构正确，存读档、等待、不可破坏处理都对，3184 项通过，两个反证有效。合前：① 加断言"p18 打 4 层铁，轴上 x=0..2 `bored`、x=3 否"——删掉 `core()` 标 `bored` 那一行测试仍全过，而射线穿洞与 OP-01 都靠它；② `bore()` 跳过已 `bored` 的格，不重复扣射流预算。外露面无论韧性必破按 `141a29b` 提交说明视为用户第三次修正，若非本意改回只给 `coreDose`。非阻塞见[记录](../reviews/2026-10-15-fx01-review.md)续审段。
- **合前两处已补（2026-10-16 Opus，`fix-blast-20261015@9532c5e`）**：① 新断言"p18 打铁，轴上 x=0..2 `bored`、x=3 否"；② `bore()` 跳过已 `bored` 的格，新断言"核心 + 射流 28 打铁，轴上 x=0..3 打通、x=4 否"；顺手按非阻塞意见把核心标打通改为 `dose>0 && dose>=10T`。`test_weapon_destruction.py` PASS 3186（原 3184 + 2），两个反证：删 `core()` 的标记行 → 第一条失败；删 `bore()` 的跳过行 → 第二条失败。`test_destruction_drops.py` 照过。对 `integrate-20261014@cd17eec` 的 `merge-tree` 无冲突。**下一步**：Grok 4.6 在 `9532c5e` 跑 `compileJava --offline`，通过后 Opus 合整合线。**用户 2026-10-16 确认选 A：保持现状**——直击外露面无论韧性必留坑，更深的层按前方装甲扣减（`141a29b` 语义不改）。

