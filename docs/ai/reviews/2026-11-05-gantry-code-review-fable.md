# 龙门吊代码合审（GAN-1 小车座 / GAN-2 行走座 + 重轨 / GAN-4 抬吊；顺带 RIG-9 交互）

- 审查：Claude Fable 5.1，2026-11-05，按 [REVIEW.md](../REVIEW.md) 第 1–6 步
- 对象：`feat/crane-rig@83e148030`；游戏代码范围 `git diff e609c0ba6 83e148030 -- src/main`（38 文件，+1517/−38：Java 20 个，资源 18 个）
- 卡：[GAN-1](../tasks/2026-11-05-gan1-trolley.md)、[GAN-2](../tasks/2026-11-05-gan2-gantry-base.md)、[GAN-4](../tasks/2026-11-05-gan4-tandem-lift.md)；策划 [PL-015](../plans/PL-015-gantry-crane-20261105.md)；技术卡 [TK-013](../../../工作经验/tech/TK-013-crane-flat-rig.md)
- 审查环境：本仓库 + javac 21，无 Minecraft / Forge / Create jar；Create / MC API 按 1.20.1 Forge + Create 0.5.1 凭知识核，拿不准的写在第 4 段"未核实"

**结论：修后合。** 游戏代码没有发现阻断或高严重度问题；TK-013 第 1–13 条不变量逐条成立；VS 物理线程 5 个类与 `CraneLiftOps`、`mixins.radaraddon.json` 一行未改。要修的只有两处非游戏代码（见第 6 段）：`test_crane_gantry.py` 的"新 ID 恰为两个"检查在整合线上必失败；行走座方块提示 / 消息写"任意一面给红石"与代码（正面除外）不符。修完由整合会话顺手核这两处即可，不必再过一轮。

## 1 交付物

| 卡 | 基线（卡头） | 代码提交 | `merge-base --is-ancestor` | 自检 |
|---|---|---|---|---|
| GAN-1 | `f023c49a7` | 卡改 `da28bb76c`，代码 `3d073df48` | 成立 | 勾齐，测试数与第 6 段一致 |
| GAN-2 | `3d073df48` | 卡改 `a2c326d63`，代码 `cb24ce970`，测试补强 `35b3cfe1c` | 成立 | 勾齐 |
| GAN-4 | `c53557555` | `fad2f1b99`、`35b3cfe1c` | 成立 | 勾齐；`git diff fad2f1b99^ fad2f1b99 -- src/main` 与 `35b3cfe1c^..35b3cfe1c -- src/main` 均为空（第 4 段第 2 条成立） |

- 分支已在 GitHub（`origin/feat/crane-rig`），`git log e609c0ba6..83e148030 -- src/main` 只有 `3d073df48`、`cb24ce970` 两个代码提交（`3b9d265e` 只改文档，stat 里的 src 计数为 0）。
- 三张卡第 4 段验收与我审卡时的版本逐项比对：无删改（GAN-1 第 4 段 1/8 的"审查加例"是审卡时要求补的）。

## 2 逐条验收

### GAN-1（卡第 4 段 1–9）
| 项 | 结论 | 证据 |
|---|---|---|
| 1 布局（9 格梁、座 x=3、ahead 5 / back 3；挂梁下对称 back 2；3 格长 4/2；侧面贴梁 `EMPTY_JOINT`；两端有腿少 1；贴门腿 `JOINT_TAKEN`） | 完成 | `test_crane_trolley.py:66-119`（harness 第 1 组 9 条断言）；实现 `CraneRigLayout.java:161-187`（小车分支）、`:228-283`（`trolleyLimits` / `free` / `run`） |
| 2 挂梁下吊臂头 + 吊钩；两个小车座各自限位 | 完成 | `test_crane_trolley.py:120-149`；两台小车各带钩两个 HOIST 部件（GAN-4 加例）`:135-147` |
| 3 运动学（2.5 平移、回转 90° 后沿转后方向、0 = 组装位） | 完成 | `test_crane_trolley.py:150-164`；`CraneRigKinematics.java:104-109` `case SLIDE, TROLLEY` |
| 4 伺服（[−back, ahead]、夹住、上限 4、ahead 0 → 0、旧两参构造不变） | 完成 | `test_crane_trolley.py:165-176`；`CraneRigServo.java:71-73`、`:343`、`:353`、`:363` |
| 5 驱动（同源驱动伸缩 + 小车、2.5 / 4 / 8、−RPM 往 −back、幂等） | 完成 | `test_crane_trolley.py:177-186`；`CraneRigDrive.java:48-64` |
| 6 探测（±1 / 不动不探 / 堵转复查 / 堵着反向照探；旧种类不变） | 完成 | `test_crane_trolley.py:187-197` 对纯函数 `CraneRigProbeMath.probeDir`（`:111-120`）；BE 只调它 `CraneBaseBlockEntity.java:285-293` |
| 7 部件行 `Back` 存读 | 完成（只能查源码） | `CraneRigPart.java:74-76`（非 0 才写）、`:86`（`getInt` 缺省 0）；离线无 `CompoundTag`，与卡第 6 段说明一致 |
| 8 变异 12 个（含审查加的 5 个） | 完成 | 本环境实跑全部被抓到（`test_crane_trolley` 25/25） |
| 9 源码（新 ID、classify、资源齐全、无通道 / 包 / Mixin、`sendData();` 4 处） | 完成 | `test_crane_trolley.py:283-314`；`grep -c "sendData();"` = 4；`mixins.radaraddon.json` 无 diff。注：卡第 3 段写的"镐挖标签"没加，但 `data/minecraft/tags/blocks/mineable/pickaxe.json` 里 `crane_base` 也不在、方块未设 `requiresCorrectToolForDrops`，与现有吊机方块一致，不算未做 |
| G1–G5 实机 | 待验 | 交整合卡 / Grok 4.7 |

### GAN-2（卡第 4 段 1–8）
| 项 | 结论 | 证据 |
|---|---|---|
| 1 布局（TRAVEL 根、枢轴 = 种子、F = 1 / 2、旧三参 `layout` 不变） | 完成 | `test_crane_gantry.py:84-92`；`CraneRigLayout.java:131-145`、`:217-220`、`footLength` `:262-272` |
| 2 运动学（7.5 平移不转、`restPose` 取 0、胶框不转） | 完成 | `test_crane_gantry.py:93-109`；`CraneRigKinematics.java:89-90`、`:144-147` |
| 3 伺服（[0,128]、上限 2、可堵转；回转座根仍无限回转不堵转） | 完成 | `test_crane_gantry.py:110-117`；`CraneRigServo.java:133`（只对 ROOT 不生效）、`:364` |
| 4 驱动（`source(TRAVEL) = ROOT`、128 / 2、axisSign −1 往 0、幂等、回转座不变） | 完成 | `test_crane_gantry.py:118-127`；`CraneRigDrive.java:60-62`、`:100-102` |
| 5 重轨 `railAllows`（10/1：9 可 9.01 不可；R=0 不可；往回不查） | 完成 | `test_crane_gantry.py:128-131`；`CraneRigProbeMath.java:127-129` |
| 6 面 `gantryFace`（四个 T；回转座 `face` 不变） | 完成 | `test_crane_gantry.py:132-141`；`CraneBaseFaceMath.java:248-262` |
| 7 变异 9 个 | 完成 | 本环境全部被抓到（`test_crane_gantry` 31/31） |
| 8 源码（新 ID 三个、`CraneBaseBlock` 未改、`facing()`、拆回取 0、重轨 `below().relative(T,k)` 同轴、重轨检查在 `probeStep` 内、传动座不送轴、红石不读正面、组装后扳手不转、资源 / 中英文 / 无通道 / `sendData` 4 处） | 完成 | `test_crane_gantry.py:211-269`；`CraneBaseBlockEntity.java:119-124`、`:340-344`、`:374-386`；`CraneRigAssembler.java:192-196`、`:211`；`CraneGantryBaseBlock.java:85-98`、`:368-375`；`CraneDriveBlock.java:72-74`；`git diff e609c0ba6 HEAD -- CraneBaseBlock.java` 为空 |
| G1–G5 实机 | 待验 | 交整合卡 |

### GAN-4（卡第 4 段 1–2）
| 项 | 结论 | 证据 |
|---|---|---|
| 1 `test_crane_tandem` 全过、变异被抓到；`test_crane_lift` 照旧 | 完成 | 本环境 6/6（变异体可编译且 `HARNESS fails=` 非 0，`test_crane_tandem.py:197-204` 已按审查 2 改）；`test_crane_lift` 90/90 |
| 2 不含 `src/main` 改动 | 完成 | 见第 1 段 |
| G1–G4 实机 | 待验 | 交整合卡 |

### 顺带：RIG-9 爬绳与 GAN 的交互
- `CraneRopeClimb.ropes`（`crane/CraneRopeClimb.java:155-199`）只按 `row.kind == HOIST` 取钩行，钢索顶点用 `parts.get(row.parent).pivotRel` + `parent.renderPoint`，父部件是小车（TROLLEY）或 TRAVEL 根都成立；跟随 `posed(this)` 仍在摆位之后（`CraneBaseBlockEntity.java:655`）。小车横移 / 大车行走时人随绳走，路径与 RIG-9 相同，无新交互问题。合并树上 `test_crane_rope_climb` 31/31。

## 3 反查测试
- 断言的是卡要求的行为：两张新测试的 harness 直接对照卡第 4 段逐条（坐标、数值与卡一致，见第 2 段行号）；GAN-4 断言的是物理步真实输出（停稳 / 水平 / 倾角 / 封顶）。
- 旧代码上失败（本环境实跑，worktree）：
  - `test_crane_trolley.py` 在 `da28bb76c`（`3d073df48` 之前）：harness 编译失败（无 `TROLLEY_BLOCK` / `TROLLEY`），随后源码检查 `FileNotFoundError: …/crane/rig/CraneTrolleyBlock.java`，退出码 1。
  - `test_crane_gantry.py` 在 `a2c326d63`（`cb24ce970` 之前）：`FileNotFoundError: …/crane/rig/CraneGantryBaseBlock.java`，退出码 1；同一提交上 `test_crane_trolley` 25/25（GAN-1 代码已在）。
  - 这种"失败"只说明功能不存在；真正的强度来自变异清单（12 + 9 个，本环境全部被抓到，变异体必须编译并跑完——`35b3cfe1c` 按 GAN-4 审查 2 把三份测试的判定都改成了 `"HARNESS" in out and "HARNESS OK" not in out`）。
- 旧断言未放宽：`git diff e609c0ba6 83e148030 -- tools/ai` 只新增三份测试 + `test_crane_rope_climb.py` 一行（变异判定收紧，不是放宽）。旧测试锚点全部仍唯一（`test_crane_rig_probe` 的 `growDir` 原三元子串、`test_crane_base_faces` 的 `return Direction.UP;`、`test_crane_rig_drive` 的 `clampSpeed` 原行、`test_crane_rig_kinematics` 的 `v[0] = snapSlew(slew);`、`test_crane_rig_assembly` 的两处拆回 / 组装调用文本）——HEAD 上全过即证。
- 本环境实跑（HEAD `83e148030`，19 份）：

| 测试 | 结果 |
|---|---|
| test_crane_trolley / gantry / tandem | 25/25、31/31、6/6 |
| test_crane_base_faces / cable / hook / lift | 36、65、93、90，全过 |
| test_crane_rig | 35 过 0 败（Create 交叉核对因无 `create.jar` 跳过 1 项，卡报 36 是含该项） |
| test_crane_rig_assembly / drive / fixes / kinematics / layout / lift / probe / probes | 56、26、41、18、22、43、19、42，全过 |
| test_crane_rope_climb | 31/31 |
| test_tel_gunner / test_kinetic_drive | 25/25、69/69 |

## 4 找真问题

逐一核过的分支（同一 `CraneBaseBlockEntity` 挂两种方块；TROLLEY = 4 / TRAVEL = 5 在所有按 kind 分支处）：
- `gantry()` / `facing()` / `driveFace()` / `faceRpm` / `reportDrive` 换号 / `drive()` 的 `axisSign`（BE `:119-135`、`:211-254`）：回转座路径逐项不变（`facing()` 恒 UP、`axisSign` 恒 +1、面表不变）。马达约定复核：贴后面、轴指向行走座的马达设 +v，Create `convertToDirection` 使轴速 = v·sign(T)，`d = dir·axisSign = sign(v)`，正值 = 往前；传动控制座回转通道先按 T 换号（`:213-217`）再经同一 `axisSign`，两次取反后正值 = 往前，与卡第 3 段一致。
- 探针日志 `CraneRigProbeLog.kind()`（`:183-185`）引用 `CraneRigCommands.KIND`（已含 `"trolley"`、`"travel"`）；`num()` 按 `angular` 分角度 / 长度，新种类走长度；组装行加 `back`。命令 `/joints` 夹断改 `KIND.length - 1`。
- 伺服：`reach` 对 TROLLEY 不抬到 1、对 TRAVEL 为 128；`back` 只对 TROLLEY；限位 / 硬限位 / `clampSpeed` 三处；`defaultSpeed` 默认 `TelescopicBoomMath.DEFAULT_SLEW = 2.0`，不超过 `TROLLEY_MAX = 4` / `TRAVEL_MAX = 2`（手动命令不传速度时也不会超限）；`stall()` 只排 ROOT，TRAVEL 能堵转；`wraps()` 只 ROOT。
- 驱动：`source()` / `apply` 按源 / `rate` 封顶 / `applyOne` TRAVEL 分支（写法与 ROOT 不同，锚点唯一）。
- 探测：`growDir` 原式保留、`probeDir` 纯函数、`probe()` 循环"堵转但反向"进 `plan`；旧种类 `dir == grow == stallDir`（`stall(i, v, dirs[i])` 写入的就是 grow），路径不变。重轨检查在 `probeStep` 开头（堵转复查 `:306` 也经它）。
- 探测样点不会碰到脚下重轨（这是 G1 能不能走的关键，专门核过）：沿 T 的前沿面法向 x 时，面内偏移取 `ea = y, eb = z`，样点 y = 脚格中心 ± 0.45，仍在脚格 y 范围内；`CraneRigProbe.frameBlocks` 只查样点所在格的碰撞盒（`:96-121`），重轨在下一层那格不会被查到，`SHAPE_MARGIN = 1/16` 的外扩也只作用于样点所在格。往回走到 0 时样点 x = 种子格 + 0.05 + v'，仍落在种子格（原脚格，已是空气），不需要靠"跳过回转座本格"。
- 起吊 `CraneRigLift`、拆装同步、`hangingShips` / `heldShips`、客户端 `ropeSync`：全部只认 `kind == HOIST` 行，父部件种类无关。爬绳见第 2 段。光照 `CranePartLighter` 按部件姿态，无 kind 分支。渲染器 `CraneRigRenderer` 只对 LUFF 画臂根、SLIDE 画内节、HOIST 画钢索，TROLLEY / TRAVEL 无需额外画法；`CraneBaseRenderer` 改经 `driveFace`，行走座 ROOT 面 = 后（水平轴），`getAngleForTe(be, pos, axis)` 对水平轴成立。
- 布局：小车分支 `frontComponent(nodes, partOf, owner, g, opposite(side), j)` 参数顺序为 (joint = 主梁格, cut = 离梁方向, start = 小车座)，与声明 `frontComponent(…, long joint, int cut, long start)`（`:301`）一致；半空间严格、不穿主梁格；父枢轴守卫；限位在循环后按最终 `partOf`。`footLength` 从种子沿 T 数 `partOf == 0` 且同层，守卫保证 ≥ 1。
- 存档 / 同步：`Back` 只追加，非 0 才写，读缺省 0；`Kind` 4 / 5 只追加；`CraneRigPart.save` 同一份进存档与包，客户端 `freshServo` 从同步表重建 `back`；旧存档无新种类原样读。新 Registry ID 三个只追加（`RadarAddonMod.java:792-820`），BE 类型 `crane_gantry_base` 用三参构造（两参构造写死 `CRANE_BASE_BE`，未被用到）。
- 静态状态：无新增（`CraneRopeClimb.TRACKED` 为 RIG-9 已有）。无吞异常；`railAt` 读未加载区块返回 false 而不是加载。
- 船坞坐标：`railRun` 用 `worldPosition.below()` + `level.isLoaded` / `getBlockState`，拆回用 `level.isLoaded(pivot.relative(facing, travel))`，与现有 `isLoaded(pivot)` 同一坐标系（船上吊机全在船坞坐标里算），不混用世界坐标。
- 方块状态 / 资源：`crane_trolley.json` 8 态属性名 `facing` + `vertical_direction`（`VERTICAL_DIRECTION` 的名字）；`x=180` 后 y 角已按"先 x 后 y"逐个核对（north/up → y180、east/up → y270、south/up → y0、west/up → y90 均回到正确朝向）；`crane_gantry_base.json` `facing` + `powered` 8 态；`crane_rail.json` `axis=x/z`；全部新 json 可解析；模型只引用 `create:block/{andesite_casing,bearing_top,gearbox}`、`minecraft:block/{iron_block,redstone_lamp,redstone_lamp_on,smooth_stone}`，无需新贴图；中英文键齐全（`block.*`、`*.tooltip`、三条 `message.radaraddon.crane_gantry_base.*`，`%s` 个数与调用一致）。
- 每条 TK-013 不变量：1 姿态（TRAVEL 根 anchor = 枢轴 + n·v，仍是转心格 − 0.5 的约定）✓；2 组装（流程未动；重轨 `PushReaction.BLOCK` 被胶盖到时 Create 抛 `AssemblyException`，已 catch 报失败）✓；3 伺服同步（`sendData();` 4 处）✓；4 拆回（回转座不变；TRAVEL 根取 0 是第 13 条新增规则）✓；5 驱动幂等、控制座不送轴（扩到行走座）✓；6 堵转在伺服里、不改目标 ✓；7 起吊物理线程 5 类未改（`git diff -- vs2/` 为空）✓；8 面与红石（回转座不变，行走座按第 13 条）✓；9 画面未动 ✓；10 不加通道 / 包，新键只追加 ✓；11 爬绳入口未动 ✓；12、13 本次新增，与实现一致 ✓。

### 问题清单（场景 → 错误结果 → 建议 + 严重度）
1. **`test_crane_gantry.py:243-248` 把"新增 ID 恰为 `crane_gantry_base`、`crane_rail`"锚在基线 `3d073df48`**（中，执行者修）。场景：合到 `integrate-20261014`（基线之后整合线已加 `backpack_radio` 方块 / 物品 / BE）后跑该测试 → `FAIL 8. new IDs … (['backpack_radio', 'crane_gantry_base', 'crane_rail'])`，30/31（本环境合并树实跑）。整合会话的回归会红，容易被当成代码问题。改法：改成 `{"crane_gantry_base", "crane_rail"} <= set(new)` 且 `set(old_ids) <= set(ids)`、计数照旧；或把 `BASELINE` 改为 `git merge-base`。`test_crane_trolley.py:296-300` 的同类检查是子集判断，合并树上过。
2. **行走座文案与代码不符**（低，执行者修）。`en_us.json` / `zh_cn.json` 的 `radaraddon.crane_gantry_base.tooltip` 写"A redstone signal on any face" / "任意一面给红石就组装"，`CraneGantryBaseBlock.powered()` 按审查 2 排除正面（`:368-375`）；GAN-2 卡第 1 段第 3 条也写"任意一面"。玩家把拉杆放在门架脚上会以为坏了。改成"正面以外任意一面"。
3. `railRun` 作为 `railAllows` 的实参每次 `probeStep` 都先算（`CraneBaseBlockEntity.java:341`），往回走、堵转复查时也扫最多 129 格（低）。只在大车动的 tick 发生，每 tick 一次，开销可接受；若要省，`next > from[i]` 时再算。
4. 小车限位 `free()` 只看小车部件自己的格（`CraneRigLayout.java:233-234`），挂在小车下的吊钩部件不算（低，设计内）。场景：门腿上窄下宽（A 形腿），小车层无腿格而吊钩层有 → 吊钩穿进腿里不停（探测看不见本吊机部件）。卡第 7 段"部件不互相碰撞"已写明；若要补，`trolleyLimits` 把子部件的格一并传入即可。
5. 近脚 F 只数从种子起**连续**的根格（低，设计内）。场景：两只脚都在行走座这条轨道线上、中间有空（门架顺着轨道搭）→ 远脚最多开出轨道尽头 L 格悬空（部件是实体，不会掉，只是看着不对）。卡第 1 段第 5 条就是这样定义的；若要堵，F 取"同层、同轨线上离种子最远的根格 + 1"。
6. TK-013 第 10 条新键清单未加 `Back`（第 12 条提了）（低，文档）。
7. 行走座上方 / 后方贴着的门架方块若带红石源仍会组装 / 拆回循环（低，已在卡第 7 段"红石源别放进门架"，与审查 2 同类，不另改）。

### 未核实（无 MC / Create jar，凭知识核）
- `com.simibubi.create.content.kinetics.base.HorizontalKineticBlock`、`foundation.block.IBE`（`getBlockEntityClass` / `getBlockEntityType` / `withBlockEntityDo` / `@Nullable T getBlockEntity(BlockGetter, BlockPos)`，`getTicker` 按 `getBlockEntityClass()` 是否 `SmartBlockEntity` 给 ticker、与 BE 类型无关——所以两种类型共用一个类成立）、`content.equipment.wrench.IWrenchable.onWrenched(BlockState, UseOnContext)`：与仓库里已编译过的 `CraneBaseBlock` 用法一致，`getBlockEntity(level, pos)` 是本次首次使用，按 0.5.1 源码记忆存在且可空。
- MC 1.20.1：`BlockStateProperties.VERTICAL_DIRECTION`（仓库 `LessonLaunch.java:342` 已用）、`HORIZONTAL_AXIS`、`BlockBehaviour.Properties.pushReaction(PushReaction)`（1.20 起）、`Level.getSignal(BlockPos, Direction)`、`LevelTickAccess.willTickThisTick`、`Rotation.rotate(Direction)` / `Mirror.getRotation(Direction)`：均存在。`DistExecutor` 本次未用。
- `CraneRigProbe.Result` 六参记录、`CraneRigPart` 十参构造、`CraneRigLayout.layout` 四参、`Node` 三参、`CraneBaseFaces.gantryFace` 返回 `Direction`：调用处与声明逐一对过，纯 Java 部分已由 javac 编译（测试）。
- Forge `canConnectRedstone` 的 `side` 方向约定：行走座照抄回转座（RIG-6 实机已验），只把"等于"换成"不等于"。
- 实机：临时模型样子；两台小车同轴手感；大车吊着 VS 船走；瞬间回原位覆盖到组装位新放的方块（Create `addBlocksToWorld` 掉落被占格，用户已接受）。

## 5 试合并到整合线
- `git fetch origin integrate-20261014`（头 `bd344930`，已含 `3b9d265e` 之前的全部龙门吊文档与 RIG-9）；`git merge-base HEAD origin/integrate-20261014` = `3b9d265e`。
- `git merge-tree --write-tree origin/integrate-20261014 HEAD`：唯一文字冲突 `AGENTS_HANDOFF.md`（交接行，整合会话按惯例手合）；`RadarAddonMod.java`、`RadarAddonCreativeTabs.java`、两份 lang 自动合并。
- 语义冲突：整合线自 `3b9d265e` 起对 `crane/`、`client/Crane*`、`ClientSetup`、`vs2/Crane*`、`tools/ai/test_crane*` 无改动（`git diff --stat 3b9d265e origin/integrate-20261014 -- …` 只有 `RadarAddonMod` 加 `backpack_radio` 等注册、`RadarAddonCreativeTabs`、`vs2/{NumAccessByClass,VS2ReflectionHelper,VsEntityShip,VsPhysics}`），没有改到同一函数；`VsPhysics` 的 6 行与吊机用到的 `shipAt` / `pointToWorld` 无关（自动合并干净）。
- 合并树实跑（worktree 合并、`AGENTS_HANDOFF.md` 取整合线版本）：`test_crane_trolley` 25/25、`test_crane_tandem` 6/6、`test_crane_rig_drive` 26、`test_crane_rig_probe` 19、`test_crane_rig_kinematics` 18、`test_crane_rig_layout` 22、`test_crane_rig_assembly` 56、`test_crane_base_faces` 36、`test_crane_rope_climb` 31、`test_crane_rig_fixes` 41、`test_crane_rig` 35、`test_tel_gunner` 25、`test_kinetic_drive` 69 全过；**`test_crane_gantry` 30/31**，失败项即问题 1（测试锚点，非代码）。

## 6 结论
**修后合。** 游戏代码可合；先修两处（执行者 Claude Opus 5.5，或整合会话顺手）：
1. `tools/ai/test_crane_gantry.py:243-248` 新 ID 检查改成子集判断（问题 1），改后在整合线上应 31/31；
2. `radaraddon.crane_gantry_base.tooltip`（en / zh）与 GAN-2 卡第 1 段第 3 条改为"正面以外任意一面给红石"（问题 2）。

复审只看这两处，不再整轮。问题 3–7 记入卡第 7 段 / TK-013 即可，不阻塞。编译（Grok 4.7，`reobfJar --offline` 含 sealCores）与 G1–G5 / G1–G4 实机仍待验；整合卡请带上 GAN-4 第 6 段给 Grok 的两条探针提示。

## 执行者修复（Claude Opus 5.5，11-05）
- 问题 1（中）：`test_crane_gantry.py` 新增 ID 改为子集判断（`{"crane_gantry_base", "crane_rail"} <= set(new)`，计数照旧）；在本地按整合线 `origin/integrate-20261014` 试合并的树上实跑 31/31。
- 问题 2（低）：行走座提示（en / zh）与 GAN-2 卡第 1 段第 3 条改为"正面以外任意一面"，提示里加"红石源别放在门架上"。
- 问题 3（低）：`probeStep` 先算方向，只有往前（`dir > 0`）才数重轨（`railRun`）。
- 问题 6（低）：TK-013 第 10 条新键清单补 `Back`、种类追加 `TROLLEY = 4` / `TRAVEL = 5`。
- 问题 4、5、7：设计内，按文档保留（卡第 7 段已写）。
- 全部 19 份吊机 / 驱动测试本地全过（trolley 25、gantry 31、tandem 6、rope_climb 31、base_faces 36、assembly 56、drive 26、probe 19、probes 42、kinematics 18、layout 22、lift 43、fixes 41、rig 36、cable 65、hook 93、lift(旧) 90、tel_gunner 25、kinetic_drive 69）。
