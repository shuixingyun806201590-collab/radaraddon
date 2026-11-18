# PC-7 `hookAtDoor`：VS 机舱门口真游戏（容器，11-18）

PA-2 前置 P1 的运行验证：伞兵在 VS 飞机舱门门槛上挂钩，出门、拉绳开伞、落地；另做一段对照，用普通 `hook`。

底座同 [TK-017](../../../../工作经验/tech/TK-017-real-game-test-in-container.md)，运行环境沿用钩锁炮那套带 VS 的客户端：Forge 47.2.0、VS 2.3.0-beta.10、KFF、Create、CBC。测试模组的组成：
- 伞降包的**真源码**（取自 integrate，含 `hookAtDoor`）；
- PC-7 的替身（[`../realgame/stubs/`](../realgame/README.md)，去掉其中的 `VsPhysics`）；
- 本目录的文件。

文件都带 `.txt` 后缀，用时去掉。

| 文件 | 作用 |
|---|---|
| `VsPhysics.java.txt` | 门面替身，签名同真门面。伞降包调到的方法都有；门口那条路直接调 VS 2.3 API，算法照真类：`shipAt`、`isShipyardBlock`、`pointToLocal` / `pointToWorld`、`shipId`、`entityShip`、`clearShipDrag`、`pointVelocity`。施力、施矩、区块占用这里不用，什么都不做。 |
| `Pc7DoorTest.java.txt` | 服务端驱动（`-Dpc7.door=true`），场景见下 |
| `Pc7DoorClient.java.txt` | 截图，结束后退出 |
| `Pc7TestLayers.java.txt` | 同 realgame，只是开关换成 `Pc7DoorTest.ON` |
| `RadarAddonMod.java.txt` | 同 realgame：只注册伞降包和它的两个通道 |
| `build.sh.txt` | 编译 → 打包（带 radaraddon 的 assets）→ ForgeAutoRenamingTool 改 SRG 名。`REPO=<integrate 的 worktree>` |
| `record-pc7dive.sh.txt` | 俯冲对照：`record-pc7dive.sh <jar> <标签>`，启动参数多加 `-Dpc7.dive=true`（`launch-pc7dive.sh` 由 `launch-pc7vs.sh` 加这一项得到） |
| `record-pc7vs.sh.txt` | 用 `grpsea-clean` 平海存档，在 Xvfb 下跑客户端，ffmpeg 每秒 15 帧录屏 |
| `record-pc6dive.sh.txt` | PC-6 玩家俯冲：`record-pc6dive.sh <jar> <标签>`。环境变量 `WAIT`：在门槛上挂着站几 tick 再出门，默认 10，0 表示挂钩同 tick 出门；`HOP=true`：舱内跳检查。启动参数在 `launch-pc7dive.sh` 的基础上加 `-Dpc7.player=true`，存成 `launch-pc7pdive.sh` |
| `cut_pc6.py.txt` | 按日志里的毫秒时间剪片：0.5 倍速，中文标注 |
| `record-pc7mode.sh.txt` | 按模式录：`record-pc7mode.sh <jar> <标签> "<-D 参数>"`，例如 `-Dpc7.lost=true`、`-Dpc7.cut=true`；日志另存为 `vid/pc7mode-<标签>.log` |
| `cut_pc7mode.py.txt` | 剪 `pc7mode` 录像，从删船（或拆钢索）前 2 秒到结果后 1.5 秒 |
| `pc7-door-log.txt` | 逐 tick 日志（仓库忽略 `*.log`，所以用 .txt。11-18 第 2 轮那份没进库，已用同一份代码重跑补上） |
| `video/` | 两段剪好的录像（0.5 倍速，带中文标注） |

游戏目录 `mods/` 放 VS、KFF、Create、CBC 和 `pc7vs.jar`，不放钩锁炮测试包（两者 modid 相同）。

## 场景
- 9×5×5 的空心木板舱，海面上方 70 格，做成 VS 船后设为静止。南墙 x=0 开一个 1 宽 2 高的门，下方铺石台。
- 船造好后，在船坞里补一排静力绳钢索：舱顶下、靠门那一格。
- **A（`hookAtDoor`）**：
  - 穿 T-5、戴头盔的僵尸放在门槛上（模仿 CREW 的载体把人放下）；
  - 调 `NpcParachutes.hookAtDoor(僵尸, 钢索, 门槛船坞点)`；
  - 同一 tick 把他放到门外一格（世界点，脚下是空气）；
  - 之后全由 `tickHooked` 接手。
- **B（对照）**：同一机舱、同一门槛，用普通的 `hook`，其余相同。
- 镜头：开场对着舱门；出门后在门口停 14 tick，再跟拍。客户端画实体比服务端晚两三 tick，所以跟拍瞄准点按速度往回补。

## 结果（11-18，两轮相同，`RESULT … PASS`）
- **A**：
  - 出门第 9 tick 解锁，`hooked` 变为 false、`armed` 变为 true，此时比门槛低 2.69 格，和离线测试 `test_pa2_hook_at_door.py` 算的 tick 9 一致；
  - 自由落体约 48 格后开伞；
  - 第 96 tick 落地，触发 `ParachuteLandEvent` LANDED，伤害 0。
- **B**：
  - 一直不解锁，静力绳拖着他往下掉（录像里能看到绳）；
  - 约 32 格处摘钩；
  - 不开伞，落地摔死（hp 0）。
- 运行待验：
  - 飞行中（非静止）的 VS 机身：机速继承由 `leaveAircraft` 负责，这里机舱静止，测不到；
  - CREW 载体实际交接的整条流程：属 PA-2 验收。

## 俯冲出门（11-18，`feat/pc7-dive-exit`）
PA-2 实测发现，出门那一刻飞机若开始俯冲，伞兵会摔死（`feat/para-p2-jump` 的 `tools/ai/para/logs/pa2-jump-descend-dive-on-exit.txt`）：
- 飞机比人掉得快，按船本地坐标他一直在门槛上方，静力绳不解锁；
- 飞机拉平时离地只剩 9 格才开伞。

这里复现：`-Dpc7.dive=true`。A 用 `hookAtDoor` 出门，第 2 tick（此时已按平飞继承了机速）机舱取消静止，并以 30 m/s 往下冲，没有对照组。修复前后各跑一轮：
- **修复前**（integrate cd0ff8526 的伞降源码）：
  - `below_sill` 一直为负，始终没有解锁；
  - 机舱砸到石台后，他又掉了 6 格，落地受伤 51.8，摔死。
  - 日志 `pc7-dive-before-log.txt`，录像 `video/pc7-dive-before.mp4`（11.1 秒）。
- **修复后**（`feat/pc7-dive-exit`）：
  - 第 9 tick 解锁（与平飞相同），开伞，落地伤害 0；
  - 日志 `pc7-dive-after-log.txt`，录像 `video/pc7-dive-after.mp4`（15.7 秒）。

## PC-6 玩家俯冲出门（11-18，`feat/pc6-dive-exit`）
用户 11-18 要求玩家路径（`StaticLineHooks`）照 PC-7 的修法改。本节是 `-Dpc7.dive=true -Dpc7.player=true` 的真 VS 对照。

跳的是测试账号本人：
- 生存模式，穿 T-5，站在门槛上，用玩家自己的 `StaticLineHooks.hook` 挂钩；
- 挂钩后在门槛上站 `WAIT` tick，然后放到门外一格；
- 第 2 tick 起机舱以 30 m/s 俯冲，和 PC-7 那组相同。

修复前用 integrate d492cc7e4 的伞降源码，修复后用本分支。日志都是 `pc6-dive-<组>-log.txt`。

| 组 | 修复前 | 修复后 |
|---|---|---|
| `w10`：甲板已记下（服务端看到他站在甲板上） | 出门第 10 tick 解锁；开伞，落地伤害 0 | 第 10 tick 解锁；开伞，落地伤害 0 |
| `w0`：挂钩同 tick 出门，甲板没记下 | 一直不解锁、不开伞，挂着绳落到石台（录像 `video/pc6-dive-pold-w0.mp4`）| 出门第 1 tick 记下出门高度，第 12 tick 解锁；开伞，落地伤害 0（`video/pc6-dive-pfix-w0.mp4`）|
| `hop`：进舱内两格，俯冲时起跳 3 次 | 不适用：修复前玩家路径不记出门高度 | 出门高度一次都没记，没解锁，一直挂着（`video/pc6-dive-pfix-hop.mp4`）|

为什么 `w10` 修复前也开了伞：
- VS 会把最近站过船的实体随船拖 20 tick（VS 2.3.0-beta.10 的 `EntityDraggingInformation.TICKS_TO_DRAG_ENTITIES = 20`）。
- 玩家在门槛上站过，出门后就跟着机舱往下走，按船本地坐标自己照常往下掉。所以俯冲对他相当于平飞，旧规则照常解锁。
- PC-7 那组的僵尸放上门槛后同一 tick 就被放到门外，没在船上站过一 tick，不被拖，所以修复前会摔死。PA-2 实测走的是 CREW 的载体流程，伞兵同样摔死。
- 离线测试 `test_pc6_dive_exit.py` 没模拟 VS 拖带，测的是没人拖的情形。

`w0` 修复前那组的落地伤害：
- 本轮落地后服务端没扣血；
- 11-18 第一轮同一场景（驱动旧版，挂钩同 tick 出门）摔死，`Tester fell from a high place`。
- 伞没开是确定的。玩家被 VS 拖着跳时坠落伤害怎么算，本测试不判。

`hop` 说明：VS 的 `feature.clip_replace.MixinLevel` 把 `Level.clip` 换成连船一起算（`clipIncludeShips`），所以替身的 `WorldShipRayClip.clip` 也看得到舱内地板。

运行待验：
- 多人、高延迟下的玩家；
- 真门面 `WorldShipRayClip`（这里用的是替身加 VS 的 `clip_replace`）。

## 空中失去静力绳（11-18，`fix/pc7-line-lost`；CREW 在 PA-3 发现，TK-019 7c）
飞行中删掉飞机（K4）时，钢索随船消失，还挂在绳上的人会被摘钩、不开伞。修法见 PC-7 卡 §6 "空中失去静力绳时上保险"。
- `-Dpc7.lost=true`：
  - A 用 `hookAtDoor` 出门，C 用普通 `hook` 站在舱内离门两格处；
  - A 出门 3 刻后，`deleteShip` 删掉机舱的船；
  - 跟拍 A，A、C 都跟到落地或死亡。
- `-Dpc7.cut=true`（反例）：C 站在舱内地板上挂着绳，10 刻后把钢索方块换成空气，观察 40 刻。

修复前用 integrate 09904ea42 的伞降源码，修复后用本分支。

| 组 | 修复前 | 修复后 |
|---|---|---|
| `lost`：A 已出门 | 删船后下一刻离绳，不上保险，不开伞，摔死 | 上保险，开伞，落地，活着 |
| `lost`：C 在舱内挂着 | 同上：离绳，不开伞，摔死 | 上保险，开伞，落地，活着 |
| `cut`：C 站在地板上 | 未录（修复没改这条路径） | 只离绳，没上保险，没开伞，仍站在地板上 |

日志：`pc7-lost-old-log.txt`、`pc7-lost-fix-log.txt`、`pc7-cut-fix-log.txt`。录像：`video/pc7-lost-old.mp4`、`video/pc7-lost-fix.mp4`。

## 用过的静力绳开伞后自动收回（11-18，`feat/static-line-reel`；用户选的）
- `-Dpc7.reel=true`：A 用 `hookAtDoor` 出门；镜头停在舱门外近处，对着门和用过的绳；每刻记一行钢索上的绳（`LINE trails=… reeling=…`，`reelFrom` 用反射读，旧代码上没有这个字段时当作没在收）。
- 修复前用 integrate 09904ea42 的源码，修复后用本分支。

| | 修复前 | 修复后 |
|---|---|---|
| 绳子拉出 | 出门第 9 刻 | 第 9 刻 |
| 开伞 | 第 36 刻 | 第 36 刻 |
| 开始收绳 | 不收，开伞后 300 刻仍挂在门外（`TRAIL_TICKS` 30 秒） | 第 37 刻 |
| 收完 | — | 第 77 刻（开伞后 41 刻） |

日志：`pc6-reel-old-log.txt`、`pc6-reel-fix-log.txt`。录像：`video/pc6-reel-old.mp4`、`video/pc6-reel-fix.mp4`。机舱静止，绳是垂着的；飞行中迎风飘的样子待飞行中的 VS 机身验。

## 伞在未编译区段的补画（11-18，`fix/chute-skip-draw`；CREW 探针：伞在视野里 775 帧，31 帧没画）
原版 `LevelRenderer.renderLevel` 只画所在区段已编译的实体（1.20.1 字节码：`shouldRender` → `isOutsideBuildHeight || isChunkCompiled` → `renderEntity`，`AFTER_ENTITIES` 在这个循环之后派发）。从没进过视野的天空区段要等进了视野几帧后才编译，伞在这几帧里不画。
- `Pc7DoorClient` 的探针（`-Dpc7.skip` / `-Dpc7.skip2`）：每帧对每顶伞，分发器判"该画"就计"在视野里"；同时在建筑高度内、区段未编译，就计"原版跳过"。修复类的补画数用反射读，修复前的包里没有这个类。
- `-Dpc7.skip`：A 出门，镜头朝东上方看天，开伞 8 刻后转向他。没复现：伞下落途中进过视野，区段早已编译，两组都是 0 帧跳过。日志 `pc7-skip-fix-log.txt`。
- `-Dpc7.skip2`：在东边 60 格、舱上 40 格放一个骑着圆伞的僵尸。镜头从开始就朝西，那片天空从没进过视野；20 刻后转向伞，再看 60 刻。

| | 转向后伞在视野里的帧 | 原版跳过（区段未编译） | 修复类补画 |
|---|---|---|---|
| 修复前（integrate 09904ea42） | 65 | 3（这 3 帧伞不画） | 无这个类 |
| 修复后 | 76 | 4 | 4（正好补上，不多画） |

日志：`pc7-skip2-old-log.txt`、`pc7-skip2-fix-log.txt`。构建脚本 `build.sh.txt` 在修复类存在时把它一起编进去。

## 舱内挂着绳时画出静力绳（11-18，`feat/static-line-cabin`；用户："钢索在飞机里面没渲染，但是在伞兵出去后才渲染"）
NPC 只在出门那一刻挂钩（`ParaJumps.jump` → `NpcParachutes.hookAtDoor`），舱内扣绳、站门时钢索上没有他，所以没有绳可画。改为客户端登记：调用方（`para.client.ParatrooperPoses`，扣绳/站门且骑着载体）每帧登记他，`client.StaticLineCabinHooks` 找最近的钢索格，钢索渲染器画到他的包顶。
- `-Dpc7.cabin=true`：舱内离门两格放一个僵尸（服务端不挂钩，`NpcParachutes.hooked` = false）；客户端每刻用反射调 `StaticLineCabinHooks.show(level, 他, 门槛上一格)`（修复前的包里没有这个类）；镜头在舱里对着他，第 30 刻截图。
- 修复前：没有绳（`shots/pc7-cabin-old.png`）。修复后：一根绳从舱顶钢索垂到他的包顶（`shots/pc7-cabin-fix.png`），客户端登记 40 次。日志 `pc7-cabin-old-log.txt`、`pc7-cabin-fix-log.txt`。
- 真伞兵（骑载体、扣绳/站门）那一路要在 PA-3 测试台验。

