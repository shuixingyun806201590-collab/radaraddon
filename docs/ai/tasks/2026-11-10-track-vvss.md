# VV-1 谢尔曼 VVSS 重型履带（新方块）

- 状态：VV-1 + VV-2 一起在 `feat/track-bigend`（含 BE-1；叠在 `feat/reverse-brake` 上：含车轮应力减半 + RB-1 反转刹车），未合整合线；编译通过（全源码 javac，改动文件 0 错），运行待验
- 来源：用户 11-10「做一个谢尔曼 VVSS 那种悬挂，可以把导轮装在那上面」→ 选「另做 VVSS 履带方块」「物理同重型履带」；导轮 = 诱导轮（大诱导轮 / 大主动轮另做方块，见 BE-1）；追加「其实也不需要内侧的那个板子」；VV-2「VVSS 悬挂太小了，估计要比轮都大，大概 2x2x1」→「长 2 高 2 宽 1，实际碰撞是 2x1x1，轮子模型可以接到下面，和悬挂联动」
- 执行 / 审查：协调会话（Claude Opus 5.5）；用户「不需要太多审查 / 测试」→ 编译 + 关键回归
- 基线：`feat/reverse-brake@c049e32f`
- 部署：不部署；合入后由 Grok 4.6 构建
- 不许碰：已有 Registry ID / NBT 键（只新增 ID `track_heavy_vvss`，不加 NBT 键、不加包）

## 1 结果
- 新方块 **重型 VVSS 履带**（`radaraddon:track_heavy_vvss`）：`TrackBlock(…, TRACK_HEAVY, TrackStyle.VVSS)`，种类 = 重型（物理、损伤、调校、下移、液气全同重型）；只跟同种方块连成一排。
- 物理：整排强制平衡肘（`TrackBlockEntity.rowBogie` 对 VVSS 恒 true，不看存的 `TrackBogie`），配对 / 下垂 / 软限位全同 TR-6 F；扳手点顶面不切（回显 `radaraddon.track.bogie.vvss`）。两端格、奇数剩下那格照旧扭杆独立。
- 画法（组内车头格画整组，`TrackPose.vvss` = `geometry.vvss_pose` = 预览 `vvssPose`）：钢灰大支架（格界 ±4.2 px，上沿同平衡肘支架 6.4 px）+ 沙色支架帽；两臂从支架下部的销（格界 ±3.2、比静载轮心高 0.4）转到各自轮心；中间两根竖蜗卷弹簧坐在弹簧座上顶着支架帽，弹簧座随两轮相对支架平均上移 × 0.3 升降、弹簧跟着压短（至少 0.35 px）。液气支柱共用 `bogie_strut`。
- 负重轮整排换谢尔曼式辐条轮（骨骼 `vv_road`，同 CH-1 `ch_road` 做法照搬 road 姿态、road 不画）：胶胎 + 暗色凹面 + 6 根沙色辐条 + 轮毂盖，轮径同重型负重轮（接地 / 环带 / 物理不变）。
- 不画静态方块模型（用户「不需要内侧的那个板子」）：所有方块状态 → 空模型 `models/block/track_heavy_vvss.json`（只给破坏粒子贴图），方块状态 `skirt` 恒 false（默认 false，扳手拆装侧裙回显 `radaraddon.track.skirt_vvss`）。物品图标画一整组 VVSS（两个辐条轮 + 支架 / 弹簧，辐条不进图标：物品模型只许 0 / ±22.5 / ±45°）。
- 预览：「谢尔曼 VVSS（重型新方块）」按钮。

- **VV-2 改版（2x2x1）**：一组 = 两格长；方块里是大支架（钢灰铸件 12 × 13 px + 沙色法兰 + 立柱），负重轮整排挂到方块下面——VVSS 排自带负重轮下移 `TrackPose.VV_DROP`（VV-2 9 px，VV-3 改 5 px）（加在 TU-1 扳手下移上：`TrackBlockEntity.gearDrop()`，物理接地 / 环带 / 端格负重轮全按总下移，车身抬高同值），支架不随这段自带下移（玩家再加的下移整组照 TU-1 往下）。两臂从支架底部的销（格界 ±3.5、高 −0.5）斜着往下转到轮轴；两根竖蜗卷弹簧（≈ 7 px 长）露在轮子上方，弹簧座随两轮平均上移 × 0.4 升降。
- **托带轮**（支架顶上的双片小轮，半径 2.8 px，VV-3 改 3.0）进环带：`TrackLoop.circles(…, vv)` / `geometry.row_circles(…, vv)` / 预览 `rowCircles(…, vv)` 在每组车头格后加角色 `ROLLER` 的圆（格界、环带系高 VV_ROLLER_Y + VV_DROP，船体固定），不压下段、不进接地外形，上段凸包从它上面过；板数（`linkCount(…, vv)`）、静载节距（`TrackPlates.restStep(…, vv)`）、渲染缓存（`TrackLoopCache.vv`）一起带上。托带轮按负重轮地速滚。整条履带约 2 格高。
- 配对：有负重轮的格从车头两两一组（`TrackPose.vvRange` / `TrackBogie.mate(i, n, lo, hi)`）；挂着小端轮的端格不参加（诱导轮曲柄座在支架那块地方）——装了大端轮（BE-1）的端格才参加。画面按静态配对（`TrackBlockEntity.vvMate`，打坏的轮子照旧挂在组里；物理配对 `bogieMate` / 平衡肘标志同一个范围、照旧看打坏）；范围每次现读两头端格的大端轮（`vvRangeRow`）。
- VVSS 不做液气（液气目标恒 0）：支架 / 托带轮船体固定，升起来上段履带在最外侧托带轮上折得太急（导向齿互碰 0.5 px）；谢尔曼本来也没有。

- **VV-3 照 TM 9-731 图 13-6 重做**（用户「太丑了，去搜索历史照片」→「也不对，你都没参考清楚」→「简约一点」；参照 TM 图 13-6 Vertical suspension assembly
  (7520794)、晚期 VVSS 装配图 / 分解图（theshermantank.com）、Toadman's 实物照片）：
  - 负重轮原来比实车大太多（轮距只比轮径大 2 px）→ VVSS 画小一号的轮 `VV_WHEEL_R` 5.5（组内两轮再往外挪 `VV_WHEEL_DZ` 1.2，轮距 ≈ 1.73 轮径，同实车），轮心低 `VV_WHEEL_DY` 1.5，
    底边仍贴同一条履带（物理 / 环带的圆不变，小轮内切在大圆里）；滚转按小轮放大；没成组的端格扭杆臂接小轮轮心；
  - 支架：上面宽方箱（两肩斜着收）+ 往下收窄、带 3 条竖筋的腿坐在两轮之间，腿底两个臂销（格界 ±1.25、比轮心高 3.5）；
  - 两臂在轮子外侧，从销斜着往下约 27° 到轮心、轮端大螺母；用户「连接杆太小了」→ 照 TM 图 K + G：下臂（销 → 轮心那条线居中，`VV_ARM_HALF` 1.2）+ 补强筋（用户「太脏了；上面那根不是分开的、是补强，不要圆形」：一块斜块，销前比那条线高 3 px、斜着收到臂长 0.85 处并进下臂上沿，`VV_RIB_*`），整条在支架那头 ≈ 0.38 轮径高，轮心端圆眼 `VV_ARM_EYE` 1.5；两臂用素色暗钢贴图 `vv_cast`（图集最后一格，别的区域不动）；
  - 托带轮装在方箱顶后角的叉形支臂上、正好在后轮上方（`VV_ROLLER_DZ` 9，环带同步挪）；这一件（骨骼 `vv_seat`）
    左右对称、左侧再转 180°（晚期实车也是螺栓装、两边都能装），托带轮两侧都在后面；蜗卷弹簧在支架里看不见（`vv_spring` 不画）。
  - 「简约一点」：不画履带托板 / 杠杆 / 耐磨板 / 斜撑 / 底盖，只留支架（方箱 + 腿 + 3 条竖筋 + 两个臂销头）、两臂、小轮。
  - 托带轮按需画（用户「上段履带跟着两端的主动轮和诱导轮走，它们低于悬挂时才画上面那个轮子」）：环带照旧（托带轮圆一直在，上段凸包）；上段压在某组托带轮圆上（`loop_top_gap` ≤ `VV_ROLLER_TOUCH` 0.05）才画那组的托带轮 + 支臂，不然履带从上面过、两根骨骼藏起来。`geometry.vv_rollers_up` = `TrackLoop.rollerUp` = 预览 `vvRollersUp`；渲染器排尾格 `layoutLoop` 按本帧环带写 `TrackBlockEntity.vvRollerUp`，组头格 `TrackBones.of(…, vvss, vvRoller)` 藏 / 显。小端轮：托带轮压着、显；两头大端轮：上段比托带轮高、不显。
  - 「长宽比不行：整组太高太窄、支架太瘦高」→ `VV_DROP` 9 → 5（车身少抬 4 px），支架改矮宽：顶比轮心高 1.33 轮径、高宽比 ≈ 0.98（TM 1.41 / 1.10；再高的话端轮压低 2 px 时上段导向齿压到顶板），方箱 / 顶板上角 45° 倒角 `VV_BOX_CH` 1.5；托带轮 `VV_ROLLER_Y / R` 12.6 / 3.0（顶不变，2.8 时相邻导向齿在轮上互碰 0.06）。
  - 改的常数 `VV_DROP / VV_WHEEL_R / VV_WHEEL_DY / VV_WHEEL_DZ / VV_ROLLER_DZ / VV_ROLLER_Y / VV_ROLLER_R / VV_PIN_Y / VV_PIN_DZ`（Java / Python / 预览同值；轮子外挪、托带轮位置 / 半径进环带圆，物理接地 / 爬高随 VV_DROP）。

## 2 文件
`TrackStyle`（加 VVSS）/ `TrackBlock`（`vvss()`、默认不装侧裙）/ `TrackBlockEntity.rowBogie` / `TrackAdjust`（不切平衡肘、不拆装侧裙）/ `TrackPose.vvss` / `TrackBones`（`vv_*` 6 根骨骼，`of(…, vvss)`）/ `client/TrackRenderer` / `RadarAddonMod` / `MixinPartialBlockDamageManager`（CBC 不打坏完好履带按 ID 判，加新 ID）/ 语言；`art/track/{geometry,build,animcheck}.py`、`preview/template.html`；测试 `test_track_assets`（VVSS 组 + 辐条轮 Java = Python 逐值、臂接点、JS vvssPose、新方块资源）。

VV-2 另改：`TrackBogie`（mate / role 带配对范围）、`TrackLoop`（ROLLER）、`TrackLoopCache.vv`、`TrackPlates.restStep(…, vv)`、`TrackBlockEntity`（`gearDrop` / `vvssBlock` / `vvMate`、VVSS 液气目标 0）；`geometry.pose(…, drop)`（Python 补上 TU-1 下移，测试 harness 带 drop）。

## 3 验证 / 已知
- `animcheck.py --vv`：4 / 6 格 × 端轮偏移 × 减震（含组内满摆 / 下垂）× 相位 × 左右 × 液气 + 端格负重轮 / 端轮打坏，无穿模、无闪烁；`mount_sweep` VVSS 两臂远端离轮轴 0.000 px、液气支柱落在支架里。
- VV-2：`animcheck.py --vv`（4 / 6 格 × 端轮偏移 × 减震含满摆 / 下垂 × 相位 × 左右 + 端格打坏）0 穿模 0 闪烁；`mount_sweep` VVSS 两臂远端离轮轴 0.000 px（含玩家再下移 5 px）。
- 已知：端轮掉了（TR-6 H 松垂折回圆，`TrackSlackEnd`）那版环带不带托带轮；VV-1 版（支架只有轮子一半高、没托带轮）被 VV-2 取代。
- 已知（原有，非本卡）：每格液气不同（端格升满、中间格不升）且中间格全下垂时上段会压到平衡肘 / VVSS 支架；animcheck 只扫整排同液气。
- 运行待验：放一排新方块看支架 / 弹簧随减震动、辐条轮 / 托带轮转、车身抬高 5 px；两头装大端轮后三组成组；扳手点顶面 / 侧裙的回显。
