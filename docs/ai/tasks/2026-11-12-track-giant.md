# GT-1 巨型履带（模块化：玩家摆部件，自动识别连上履带）

- 状态：做完（`feat/track-bigend`，叠在 IB-1 上），未合整合线；编译通过（全源码 javac，新 / 改文件 0 错），运行待验
- R3 真实地形（11-16）：树叶推土 / 残桩 / 恢复车速封顶（§8 末）；离线仿真过，运行待验
- R1（11-14）：加损伤（§6，同普通履带）；编译通过（含强制 flow 分析，新 / 改文件 0 错）、离线损伤检查 23 项全过，运行待验
- 来源：用户 11-12「还需要做一个更大的巨型履带，类似德国煤矿挖掘机」→ 看过第一版（整格装饰）后改为
  「不建议做其他装饰，玩家自己放主动轮、诱导轮、负重轮、悬挂方块，最后自动识别，履带自动连上」；选项：部件全部多方块、
  同一竖直面内随便摆、固定 4 格宽、必须有悬挂才成形、一个物品放下就占满（挖一块整个部件掉回一个物品）、极慢 / 极重 / 承载极大；
  看 3D 后「负重轮太丑」→ 改成每侧一对窄轮（共 4 片：深色轮缘 + 浅色轮盘 + 8 颗螺栓 + 轮毂 / 轮毂盖）
- 执行 / 审查：协调会话（Claude Opus 5.5）；用户「不需要太多审查 / 测试」→ 编译 + 一致性测试 + 先给用户看 3D
- 部署：不部署；合入后由 Grok 4.6 构建
- 不许碰：已有 Registry ID / NBT（只新增 4 个方块 / 物品 ID `track_giant_{sprocket,idler,road,suspension}`、3 个方块实体
  `track_giant_{sprocket,road,part}`、方块状态 `facing` + `part`；R1 新增实体 `giant_thrown_track`、NBT 键见 §6）；已有履带排逐位不变

## 1 部件（都 4 格宽；z 沿履带、y 向上；16 px = 1 格；art/track/giant.py）
| 部件 | 方块 / 方块实体 | 占格（长 × 高 × 宽） | 画法 |
|---|---|---|---|
| 主动轮 | `GiantKineticPartBlock` / `GiantSprocketBlockEntity`（轴线两头各一个，c 0 = 主块） | 3 × 3 × 4 | 履带中线半径 22，两片 18 齿齿圈 + 中间鼓 + 两头轮毂 |
| 诱导轮 | `GiantPartBlock` / `GiantPartBlockEntity` | 3 × 3 × 4 | 同大，两片光轮盘（减重孔）+ 中间鼓 |
| 负重轮 | `GiantKineticPartBlock` / `GiantRoadBlockEntity`（物理车轮） | 2 × 2 × 4 | 每侧一对窄轮，中间让导向齿；履带外表面到部件底 |
| 悬挂 | `GiantPartBlock` / `GiantPartBlockEntity` | 2 × 1 × 4 | 每只负重轮正上方；两头液压缸（静）+ 活塞杆 / 弹簧 / 轴端座（随负重轮上下）+ 顶横梁（11-14 贴到部件顶 15.9 px：原 14 px 跟上面车体留 2 px 缝；差 0.1 px 免得跟上面方块底面共面闪） |
履带板：宽 62、节距 8、厚 4。放置：点的那格 = 根格（part 0），沿玩家朝向往前、往上、往右铺开；放不下 → 动作栏提示；拆一格整件拆、根格掉一个物品（同 `LandingLensBlock`）。
整块不可见（RenderShape.INVISIBLE），由根格方块实体画（`client/GiantTrackRenderer` 读 `assets/radaraddon/giant_track/*.json`，不放 models/：
1.20 会把 models/ 下所有 json 当方块模型读）。
贴图（用户「贴图还需要添加一点像素阴影」）：网格是四边形 + 逐顶点 uv（`giant.py bake`，1 贴图像素 = 1 模型 px）——轮面（多边形柱端面）各块
**按位置**贴同一张圆图（外圈上亮下暗 + 噪点，叠在同一平面上取同一像素，不闪不出线）；普通方块面 MC 斜面阴影（上 / 左亮、下 / 右暗）+ 噪点；
轮缘 / 胎面噪点。贴图集 `textures/block/giant_track.png` 256 × 128。

## 2 识别（`GiantScan`，主动轮主块每秒看 `GiantParts.EPOCH`，变了重扫，另 10 s 兜底）
沿主动轮的履带方向前后各 64 格、上下 12 格，只看主动轮那 4 格宽最边上一列（只读已加载区块），收同一 4 格宽、同轴向的部件：
主动轮一头、离它最近的诱导轮另一头（`dir` = 诱导轮 → 主动轮）；两头之间只能是负重轮 / 悬挂（夹着别的主动轮 / 诱导轮 = 不成形），
至少一只负重轮，每只负重轮正上方必须有悬挂（同一段、底贴负重轮顶）；高低远近随便。结果 `GiantLayout`（NBT 同步客户端）。

## 3 物理（`WheelKind.TRACK_GIANT`，算履带：两侧转速差转弯、侧向抓地 0.6、变速箱牵引）
- 每只负重轮一个车轮：接地半径 1 格、行程 0.5 m、sag 0.35、阻尼 0.45 / 0.85；挂点 = 部件中心（`anchorShip` 覆盖），条带两侧各 1.9 格。
- 极慢：256 RPM = 1.5 m/s（重型 14.9）；同功率牵引力按顶速反比 → 极大（`TrackGearbox`）；承载按静载自动（弹簧 = 静载 / (sag × 行程)）。
- 极重：VS 方块质量每格 1500 kg（悬挂 1000）。
- 驱动：负重轮转速取主动轮主块（`WheelBlockEntityBase.driveRpm` 钩子），车头 = 朝诱导轮（`wheelFacing` 钩子）；主动轮两头接 Create 轴（互传比 1），
  应力 = 各负重轮应力之和记在主块（`stressNow`）。没成形的负重轮只承重不驱动。
- CBC 炮弹不打碎（`MixinPartialBlockDamageManager` 按注册名前缀 `track_giant_`）。

## 4 环带
`TrackLoop.ofCircles`（诱导轮、负重轮……、主动轮按 z 排好；= geometry.loop），负重轮按物理减震上下（`compNow − 静载`），客户端按负重轮滚动线速度积分行驶距离。

## 5 验证
- `tools/ai/test_track_giant.py`：4 种摆法 × 6 组负重轮高低，`TrackLoop.ofCircles` = `geometry.loop`（环长 + 64 点）；常量；资源 / 语言 / 注册。
- 运行待验：拿物品放下 / 放不下提示 / 拆一块整件掉一个；摆一条（诱导轮 + 4 负重轮 + 4 悬挂 + 主动轮）看履带自动连上、少一个悬挂不连；
  主动轮任一头接轴开走（极慢、很有劲）、两侧差速转向；履带板转动方向、负重轮上下；VS 船上质量。

## 6 损伤（R1，用户 11-14「这些也要加上我们之前一样的履带损坏」；规则同 TR-4 / TR-5 / TR-6 H）
- 吃什么：`TrackArmor.isTrack` 认巨型部件格 → 中弹 / 射流转 `GiantArmor`：大炮穿甲 / 机炮穿甲 / 破甲射流扣耐久，爆炸 / 破片 / 机枪弹不伤；
  部件格**永远不拆**（CBC 弹丸 tick 里 `TrackShellScope.giantBlocks`、爆炸列表剔除、本模组破坏跳过；断带 / 甩掉后也不拆：拆一格整件就没了）。
- 记在哪：主动轮主块 `GiantDamage`（NBT `GiantDmg`：`GdState / GdWheel / GdPlate / GdPhase / GdRolled`；`GiantThrown` UUID；客户端包另带
  `GiantRepairDone / GiantRepairNeed / GiantRepairKind`）；诱导轮 / 悬挂根格新键 `GiantMaster`（主块识别时挂上，挨打 / 修理按它找主块）。
- 打在哪：命中点 → 船坞坐标 → 画面坐标（`GiantLayout.toFrame`）→ 离静载环带中线 3.5 px 内 = 履带板；轮缘圆内 = 那只轮；悬挂 = 它下面那只负重轮；
  别处 = 板。同一 tick 离上一发 12 px 内 = 同一发横穿 4 格宽（每格各回调一次），不再算。
- 板按块记、跟着履带转（块数 = round(静载环长 / 8)；相位按负重轮滚动积分，服务端 / 客户端同式，开着且有受损板时每 5 s 同步一次）；分伤 / 波及同 `TrackPlates`。
- 数值：`TrackDamage.damage`（没有侧裙）÷ 耐打倍数：板 ÷ 2（大口径穿甲同一块 2 发断、机炮板心 6 发）、轮 ÷ 3（大口径 3 发打坏）。
- 后果：板到 0 / 主动轮或诱导轮打坏（断口在那只轮的弧上离命中点最近处）→ 断带：全条不驱动不刹车（另一侧 `TRACK_LIMP` 跛行）、板不再转；车再走 3 m →
  整条甩到地上（`GiantThrownTrackEntity`：沿履带方向平铺在部件下面、每块落到地面，20 分钟后自己消失）、负重轮变光轮（`TRACK_BARE`）；
  负重轮打坏 → 那只不承重（`TRACK_LOST`），画面拿掉、环带不再绕它、它上面的活塞杆垂到底；主动轮打坏 → 不驱动。
- 画面：打坏的轮子不画；受损的轮 / 板压暗（满 255 → 到 0 前 90）；到 0 的板不画（断口）；甩掉后轮上没有履带。预览 `giant.html` 有 5 个损伤按钮。
- 修：手持扳手、下车、对着任一部件格按住右键（`TrackRepairPacket` 协议 7：包不变，服务端按对着的格找主块），整条一起修：板 / 还在的轮受伤 / 断带还挂着
  = 8 s；甩掉 = 地上那条离主块 10 格内 8 s 接回去（实体消失）、找不到 16 s 现场拼、太远提示开回去；每只打坏的轮再加 8 s；车速 > 0.3 m/s 不修；
  松手进度留 30 s。提示键 / 声音 / 粒子同普通履带（`TrackDamageFx`）。
- 测试指令：`/trackbreak [belt|sprocket|idler|road|repair]` 最近的是巨型履带（主块 48 格内）就打它（road = 离执行者最近那只）。
- 没做（与普通履带的差别）：打掉的端轮飞出去（TR-6 H `ThrownWheelEntity` 只认普通履带格）、断带后逐块铺地的链条动画（TR-5 `TrackUnwind`）、
  驾驶 HUD 的履带状态（`TrackDriveState` 只读普通履带排尾格）、侧裙。
- 验证：离线 `GiantDamageCheck`（会话 scratchpad，需 MC classpath）23 项全过：2 / 6 / 3 发、部位分类、断带 → 走 3 m 甩掉、物理标志、存读、
  摆法重扫保留耐久、画面坐标往返（4 个朝向）；`test_track_giant.py` 43/43（加损伤接线源码契约）；全源码 javac 3848 = 基线（强制 flow 3849，多的 1 个在
  `GroundTurretProbe`，与本卡无关）。协议 6 → 7 的钉子同步改：`test_wheel_damage` / `test_wheel_visuals_batch` / `test_track_assets`。
- 顺手修（GT-1 留下的）：`art/track/build.py` 把 `track_giant_*` 方块状态 / 物品模型 / 战利品表当成「不再生成」（`--check` 报 13 个 STALE，
  不带 `--check` 跑会把它们删掉）→ `stale_game_files` 跳过 `track_giant_` 前缀；`test_track_assets` 632/633 → 改后 `build.py --check` OK。
  已知与本卡无关、改前就红：`test_wheel_visuals_batch` sendData 计数（TrackBlockEntity 19 处）、`test_weapon_destruction_commit` 编译（DiagThrottle / observer 桩）。
- 运行待验：大炮穿甲打巨型履带上段 2 发断带、方块不掉；开 3 m 甩到地上；扳手修好 / 接回去；HE 打它不伤不拆；`/trackbreak` 五个动作；断带后另一侧跛行。

## 7 R2（11-14 用户试玩：难放、悬挂细、悬挂动画卡、慢、爬不上、穿模、压不了建筑）
- 放置（`GiantPlacement` 一份算法，服务端 `GiantPartItem` / 客户端 `client/GiantPlacePreview` 共用）：点已有巨型部件沿履带的前 / 后端面 =
  紧挨着接上（同朝向、对齐 4 格宽；高度照标准摆法：负重轮旁接主动 / 诱导轮 +1、反过来 −1、同类同高、挨着悬挂按它下面那只负重轮）；拿悬挂点负重轮顶面 =
  正好压上去；别处照原来放。接着摆的位置被挡 = 提示放不下（不让原版退一格放歪）。手拿部件时画占格框：绿 = 放得下、红 = 挡着（船上按船的渲染位姿画）。
  物品换成 `GiantPartItem`（注册 ID 不变），提示两行新语言键 `radaraddon.track.giant.size / place_hint`。
- 悬挂模型：每侧前后两块厚导框立板（x 0.3–3.6，顶插进横梁、下沿 −21）夹住轴箱，轴箱随负重轮上下滑；减震缸 r 2.8 + 活塞杆 r 1.7 + 弹簧 r 2.75；
  横梁几乎通长、贴到方块顶 15.9 px。全在轮毂盖外（x < 3.8），下沿离负重轮压到底时的履带内面 1.8 px；相贴面错开防闪。
- 悬挂动画：负重轮画面压缩原来直接用同步值 `visComp`（收到包那一 tick 才跳）→ 改用基类客户端平滑 + 帧间插值 `renderCompression(partial)`。
- 速度：256 RPM = 8 m/s（原 1.5；重型 14.9）。
- 爬坡 / 穿模：负重轮加接地外形（同普通履带 `TrackPose.shoe`）：最前那只连诱导轮圆、最后那只连主动轮圆（履带前后斜段），中间 ±0.5 m 平段；
  端轮圆只能压到静载（再压是硬顶）；越障高度 = 端轮中心离地 × 0.9（1–2.5 格）。端轮打坏 / 履带甩掉 = 不连。
- 碾压：`TrackCrushTier`（普通 = 原常量逐位不变；巨型 = 墙 6 层、一列 8 格、车重上限 600 t，四 / 五 / 六层权重 6 / 10 / 15），巨型履带接地与带巨型履带的车体正面
  候选按巨型档判；天然地形两层以上、硬度 > 4（铁块）照样不碎。离线：5 层厚 4 格高石砖墙 472 t 2.76 m/s 起碾、6 层要更快、7 层不碾、单层 0.6 m/s 碾。
- 验证：全源码 javac 3850 = 合并后基线逐文件同（强制 flow 3851，多的 1 个仍是 `GroundTurretProbe`）；`test_track_crush` 154、`test_track_giant` 43、
  `wheel_tune` 57、`vs_wheel_sim` 126 全过；离线碾压档 11 项、放置高度 11 项全过。运行待验：接着摆 / 预览框颜色、船上预览、上 2 格台阶、撞树叶 / 墙不穿、
  碾房子、悬挂动画顺不顺、8 m/s 下的稳定性。

## 8 R3（11-15 用户试玩：框不是实际位置、能放下却说放不下、1 格台阶坡上不去）
- 放置根因：车在 VS 船上。VS 放方块时把玩家临时换到船坐标（`MixinBlockItem`），原版 `getStateForPlacement` 按船坐标朝向查空间；
  R2 的预览 / 不接着摆分支用世界朝向 → 船转过角度后框画在一处、实际查另一处。改：`GiantPlacement.plan(BlockPlaceContext, kind)` 服务端 / 预览同一份输入同一份
  计算，朝向按船坐标定，放置一律走 `GiantPlaceContext`（根格 / 朝向写死）；框红 = 不放并提示。顺带：点部件任意面都接着摆（侧面 / 顶面按点中前半 / 后半），
  拿负重轮点悬挂 = 塞到下面，不接着摆时横向以准星为中心，`fits` 也查挡着的生物 / 玩家。
- 爬坡根因：负重轮静载履带底 = 部件底（方块贴地），端轮最下一排底正好 1 格高；VS 按整格方块碰撞，1 格台阶直接顶在方块面上，台阶辅助斜坡（2.25 格）
  用不上。改：负重轮整格 + 端轮最下一排在 VS 物理里当空气（`GiantKind.noShipCollision`，经 `VsPhysics.registerBlockMass` 的 VS 方块信息提供器），
  原版实体碰撞 / 质量不变；悬挂、端轮上两排照旧碰。代价：横着蹭 2 格以下的墙时履带下半截不挡（接地剖面两侧采样仍会把车抬上去）。
- 可测性：放置算术抽到纯类 `GiantSnap`（`GiantParts.partPos` 也走它）、接地外形抽到纯类 `GiantShoe`（负重轮方块实体照用），行为不变。
- 验证：全源码 javac 3850 = 基线；`test_track_giant` 140（新增放置：4 朝向 × 前接 / 后接整条不重叠无缝对齐、叠放、横向居中、VS 碰撞格 ≥ 2 格；
  外形 / 越障）；新 `test_track_giant_sim` 23（生产求解器 + GiantShoe，VS 方块碰撞按刚性墙：改后 1 / 2 格台阶、倒车、8 m/s 冲、下坎、半格 ×4、
  26.6° / 33.7° 梯田坡上下全过且不顶墙；改前 1 格台阶 / 梯田坡卡住 = 复现）；变异：去掉端轮最下一排 → 仿真梯田坡 / 2 格卡住、放置检查 4 项红，
  高度 / 居中写反各红 4 / 16 项；`test_track_crush` 156。运行待验（船上转过角度后预览 = 实际、实地梯田坡、侧面蹭墙）。
- R3 补（用户 11-15 让补的两处）：① 负重轮打坏原为"不接地"（TRACK_LOST）。R3 起负重轮格不进 VS 碰撞，离线复现左侧 5 只全坏时那侧沉 1.96 m、
  歪 14.6°（只坏一只不沉：刚体车身由其余轮子撑住）。改成不驱动、仍接地，外形 `GiantShoe.skid`（减震只能压到静载，再压硬顶；静载时圆底 = 部件方块底）
  → 一侧全坏离地 +0.04 m、歪 0.09°、不弹。无效试法：纯硬底（caps 全 0、弹簧不出力），一侧全坏时半辆车压在硬接触上，3 Hz 上下弹 8 cm 停不下来。
  换算放在 `setGiantFlags`（`trackFlags` 照旧返回 giantFlags，R1 契约不变）。② 预览框只画右键真会用的那只手（主手拿别的东西不画副手的框）。
  `test_track_giant` 144、`test_track_giant_sim` 34。
- R3 真实地形（用户 11-16「你找 mc 里面的地形 包括树木 你模拟一下能不能运行」）：原版 1.20.1 server.jar 生成世界（种子 8675309），按群系抽 6 条
  32 × 96–144 格条带（森林 / 平原 / 针叶林 / 热带草原 / 风袭丘陵 / 草甸，带树），方块碰撞 / 硬度 / 方块实体从原版类读（`tools/ai/giant-terrain/`，
  重生成步骤见 `extract.py`）；`test_track_giant_terrain` 用生产求解器 + GiantShoe + 碾压管线开 728 t 双巨型履带车，VS 碰撞按刚性冲量近似。
  发现并修了 4 个真 bug：① 树叶把车卡死（树冠超碾压厚度、停车不采车体正面、甲板从下顶进树冠、车轮爬树叶翻车）→ 新纯类 `TrackFoliage`，
  `TrackHullSampler` 每 tick 拆车身盒 / 运动方向前方的软方块（硬度 ≤ 0.25、非地形、无方块实体、只给巨型履带车；`TrackHullShape.extent` 给车身范围）；
  ② 树叶硬度 float 0.2f > 0.2 → 阈值 0.25；③ 原木残段悬空 / 甲板下残桩顶死 → 巨型碾压 `TrackCrushPlan.fell` 拆同硬度上下连续格（各 ≤ 32）；
  ④ 碾压恢复车速棘轮（按接触点速度补到质心，森林里 5 → 13 m/s 后翻车）→ 4 参 `TrackCrush.restore` 按质心封顶，`TrackCrushService` 用它。
  结果：6 条带合计改前 18 m → 改后 743 m（森林 95、针叶林 202、热带草原 50、风袭丘陵 250、草甸 145；平原条带无 ≤ 25° 起步点）；
  棘轮变体复现超速。验证：`test_track_giant_terrain` 17、`test_track_giant` 152、`test_track_giant_sim` 34、`test_track_crush` 156、
  全源码 javac 3850 = 基线（改动文件 0 错）。遗留（运行待验）：两履带间甲板高的原木仍会顶住；陡坡（崖 11–13 m、50°）翻车；
  草甸一处车轮硬接触碾压后弹射；风袭丘陵停在废弃传送门黑曜石（合理）。
