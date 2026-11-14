# IB-1 大号交错负重轮履带（新方块，负重轮半径 12 px，玩家点一下加一层，1–4 层）

- 状态：做完（`feat/track-bigend`，叠在 VB-1 上），未合整合线；编译通过（全源码 javac，改动文件 0 错），运行待验
- 来源：用户 11-12「那就还要做一个大号的交错负重轮，玩家能自己叠几层，但不超过履带宽度，越多开的越稳」→ 选「同大端轮（半径 12 px）」
  「颠簸更小 + 更重」「就用负重轮方块点一下就行了」；看 3D 后追加「所有的大号的轮都不要内侧的板子」「这么大个轮子配这么小的扭杆悬挂太抽象了」
  「扭杆悬挂太丑，那个斑点一样的东西是什么，看历史照片」
- 执行 / 审查：协调会话（Claude Opus 5.5）；用户「不需要太多审查 / 测试」→ 编译 + 关键回归 + 先给用户看 3D
- 基线：`feat/track-bigend@e1e7e4ff`（VB-1 大号 VVSS）
- 部署：不部署；合入后由 Grok 4.6 构建
- 不许碰：已有 Registry ID / NBT 键（只新增 ID `track_heavy_interleave_big`、方块状态 `layers`，不加 NBT 键、不加包）

## 1 设计
- 新方块 `radaraddon:track_heavy_interleave_big`（`TrackIbBlock extends TrackBlock`，`TrackStyle.INTERLEAVE_BIG`，种类 = 重型）：方块状态 `layers` 1–4。
  拿同一个方块右键点它的顶 / 底 / 侧面 = 加一层（`canBeReplaced` + `getStateForPlacement` 原地 +1，同海泡菜：非创造扣 1 个、放置声）；
  点前 / 后面（沿排）或潜行照常放一格；满 4 层再点 → 动作栏「已经叠满」、不放。挖掉掉 `layers` 个（战利品表按状态 set_count）。
- 轮子：虎式大胶胎负重轮，胶胎外接圆 `IB_R` 12（同大端轮），轮心比物理轮心高 `IB_DY` 5（底边贴物理轮底），16 边形；里外两面都是沙色轮盘 + 一圈胶胎；
  外排最外那片一圈 10 颗螺栓 + 轮毂（暗沙色法兰 + 8 颗小螺栓 + 沙色轮毂盖，`IB_HUB`）。用户「白线和细细的白线是什么、中心怎么又是一格一格的贴图」→
  所有纯色多边形 `flat`（不逐块错开，整面平）、轮毂不用 `hub` 格子贴图；大端轮（BE-1）齿盘 / 轮盘 / 轮毂同样改；预览关 MSAA、2 倍超采样（见 `工作经验/lessons/zfight.md`）。自带负重轮下移 `IB_DROP` 10。不画安装板 / 侧裙（空方块模型、skirt 恒 false）、不做液气（同 VVSS）。
- 层：导向齿两边各劈 L 片（由外往里数，片间 0.1）；轮轴 k 偶数 = 外排（第 0 / 2 层）、奇数 = 内排（第 1 / 3 层），1 层只有外排。
  画面 / 环带按整排最少的层数（`TrackBlockEntity.ibLayers`）；物理按各格自己的。
- 轮轴排法（`ib_layout` = `TrackPose.ibLayout` = JS `ibLayout`，同 IL-1 R2）：两头离端轮心 ≥ IB_R + 端轮外缘 + 0.3（**只看前后距离**：端轮和大轮随不同格上下也碰不到）
  之间等距排满，轮距 ≥ `ib_min_gap` 12.95（邻轴从对面那排的层里穿过、让开轮缘），第 k 根归最近的有轮格（每格最多两根，同本格高）。
- 环带：每根画出来的轴一个大轮圆（角色 wheel，压下段、不进接地外形、上段凸包从它上面过）；有大轮的中间格不出本格小负重轮圆，
  跟大轮圆相交 / 被它包住的小 road / wheel / 接地圆不压 / 不画（`shadowed`，三端同式；圆全一样大的普通排没有这种圆）：两个相交的压履带圆、
  小圆底部从大圆下面露一点时下段包络是 大 → 小 → 大，漏斗在两者之间来回、下段乱掉（端格不画负重轮时的压地接地圆、没挂大轮那格的负重轮圆
  挨着邻格大轮；大端轮压低 2 px 的排板互碰 2–3 px）。大轮圆底边另比本格高 `IB_PEG_GAP` 0.01（底边不和小圆共线）。
  大轮骑在格界、旁边那格接地外形更高时抬到那格地面的峰上方 `IB_PEG_GAP`，峰按半径 `IB_PEG_R` 4 的小圆让开
  （不抬的话要履带同时在大轮下面、峰上面 → 无解，下段跳、相邻履带板互碰 1.3 px；只让开峰尖点时履带从大轮陡的那段直接折过峰角，
  3 格锯齿 + 大端轮偏移的排相邻板互碰 0.9 px）；抬了多少（`ib_lifts` = `TrackLoop.ibLift`）由排尾格按本帧环带写回各格画。
- 悬挂（照 tiger1.info 车体侧壁 / 扭杆 / 轮毂照片）：每根轴一套——车体侧壁上的铜色衬套圈 + 粗圆柱摇臂轴（`ib_piv_*`，只平移）+ 实心杠杆摇臂（`ib_arm_*`，
  枢轴在轴前 `IB_ARM_DZ` 8、高 `IB_PIV_Y` 2，转到指向大轮轮心并拉伸）+ 轮端圆柱轮毂座（随轮转）；素钢，不用扭杆端头的格子贴图。枢轴只随玩家再加的下移。
- 物理（越多越稳）：每格照旧一个重型负重轮；阻尼 × (1 + 0.35 × (层 − 1))（`WheelTune.damp`，`TrackBlockEntity.physicsTune` → `WheelVehicleSolver`，1 层 ×1 逐位同）；
  VS 方块质量 1000 + 400 × (层 − 1) kg（`VsPhysics.registerBlockMass` → `vs2/VsBlockMass`，按方块状态，优先级 150 高过 VS 数据包）。

## 2 文件
`TrackIbBlock`（新）/ `TrackStyle` / `TrackBlock`（`ibig`、`noSkirt`）/ `TrackAdjust` / `TrackPose`（`IB_*`、`ibLayout`、`ibDamp`、`ibMass`）/
`TrackLoop`（`OPT_IB`：层数 − 1 放在 VVSS 两位，读 VVSS 位一律 `vv(opts)` / `vvb(opts)`；`ibInsert` 抬到峰上方、`shadowed`、`ibLift`）/
`TrackBones`（`ib1a..ib4b`、`ib_arm_*`、`ib_piv_*`）/ `TrackBlockEntity`（`ibBlock`、`ibLayers`、`gearDrop`、液气 0、`loopOpts`、`ibLift`、`physicsTune`）/
`WheelTune`（`damp`）/ `WheelBlockEntityBase.physicsTune` / `WheelVehicleSolver` / `client/TrackRenderer` / `vs2/VsPhysics` + `vs2/VsBlockMass`（新）/
`RadarAddonMod` / `MixinPartialBlockDamageManager` / 语言；`art/track/{geometry,build,animcheck}.py`、`preview/template.html`（「大号交错（点一下加一层）」按钮）；
测试 `test_track_assets`（`ib_checks`：环带圆 / 排法 / 抬高 / 履带板 Java = Python = JS；TrackBones 大号交错格逐值；资源 / 接线）。

## 3 验证
- `animcheck.py --ib`：3 / 4 / 6 / 9 格 × 1–4 层 × 两头小 / 大端轮（含一头大）× 端轮偏移 × 减震 × 相位 × 左右 + 负重轮打坏：0 穿模、0 闪烁。
- 无效试法（别再试）：① 轮轴钉在格中心——挨着端格那格的大轮压进小端轮 1.4–2 px（小端轮就在端格中心），减震一动更深；
  ② 只按静止高度判端轮让不让得开——不同格上下错开时照样碰；③ 大轮只按本格高、不看接地外形——一高一低的格界处环带无解；
  ④ 只把同一格里被大圆盖着的小圆去掉、或只把大圆抬 0.01——相邻端格（大端轮压低后不画负重轮）的接地圆照样和大圆相交、漏斗退化；
  要按「跟大圆相交、且前后方向被大圆罩住（|Δz| + r ≤ R）」去掉（只按相交会把中间格挨着大轮的负重轮也去掉，履带在那格急折）；
  ⑤ 大轮只让开峰尖点——过峰角折角太大，板互碰 0.9 px，要把峰当 r 4 小圆让开；
  ⑥ 反弯圆（`_round_pegs` / `roundPegs`）的合法性检查把被大轮罩住、不画的小圆也算障碍——它底边比大轮低 0.01，进出大轮的直段处处"穿"它，
  整排一个反弯圆都做不成、过峰尖折（锯齿排板互碰 0.6 px）：shadowed 的圆不算（三端同式；普通排没有 shadowed，不变）；
  ⑦ 前一个峰上转角 ≈ 0 的反弯圆被下一个峰的反弯圆顶成左转 → 下一个峰只能尖折（约 1% 随机减震组合，车头大端轮 + 中间压缩、车尾下垂，板互碰 0.42 px）：
  大号交错排（有大轮圆）在试反弯圆时把被顶成左转的前一个反弯圆也拿掉（lows 照样查；`TrackPegTrial` / JS 同式）；普通排逐位不变（3000 排新旧比对 0 差）。
  注意 animcheck 的 random 图样种子用 `hash(tuple)`（字符串哈希每个进程不同），单跑 `--ib` 和全量跑抽到的组合不一样，要另做随机采样。
  （另有 4500 排随机环带压力测试：下段不往回走、环长不暴涨。）
- 11-14 测试提速（整合会话「track_assets 30 分钟跑不完」）：`art/track/animcheck.py` 各项检查本来互不相干，改成 fork 4 个进程按队列领（大项先发，Windows 没 fork 自动串行，`--serial` 强制串行，`ANIMCHECK_TIMES=1` 打每项耗时）；IB 那项单项 1320 s，按原遍历顺序拆成连续几段（每个格数一段 + 打坏 + 闪烁），worst 按段序严格大于才换 = 串行里第一次到最深那处，输出逐字同串行。`test_track_assets` 633/633，13 min 40 s（4 核；原串行 animcheck 约 48 min CPU）。
- 运行待验：拿方块点一下看层数 / 掉落数；两头装大端轮的 6 格排看 5 根轴；扳手调端轮看轴重排；颠簸 / 质量随层数变。
